# Tomato Live

Order dispatch and live tracking backend. When food is ready, the nearest
free rider gets an offer within seconds. No order goes to two riders, no
rider takes more than their capacity, and customers watch the rider move
live with an ETA.

## Tech stack

- Java 17, Spring Boot 3
- MySQL for orders, users, payments, offers
- Redis GEO for rider locations (high frequency writes stay out of MySQL)
- JWT auth with roles: CUSTOMER, RESTAURANT, RIDER, ADMIN
- SSE (Server-Sent Events) for live tracking
- OpenAPI docs at `/docs`

## How to run locally

You need MySQL and Redis running locally.

```bash
./mvnw spring-boot:run
```

App starts on `http://localhost:8080`, docs at `http://localhost:8080/docs`.

### Environment variables (for deployment)

| Variable | Meaning | Local default |
| --- | --- | --- |
| `DB_URL` | MySQL JDBC url | `jdbc:mysql://localhost:3306/tomato_db...` |
| `DB_USERNAME` | DB user | `root` |
| `DB_PASSWORD` | DB password | local password |
| `REDIS_HOST` | Redis host | `localhost` |
| `REDIS_PORT` | Redis port | `6379` |
| `REDIS_PASSWORD` | Redis password | empty |
| `JWT_SECRET` | JWT signing secret | dev secret |
| `WEBHOOK_SECRET` | Payment webhook secret | `whsec_aiopen_r2_test` |
| `EVAL_ENABLED` | Enable test hook `/api/eval/actors` | `true` |
| `PORT` | Server port | `8080` |

## Architecture

One deployable, clear modules:

- **Order API** - create order, change status, get order
- **Dispatch worker** - a queue (`DispatchWorker`) plus a scheduler.
  When an order becomes READY it goes into the queue, never dispatched
  inside the HTTP request. A background thread picks it up and offers it
  to the nearest online rider. A scheduler expires offers after 30
  seconds and moves the order to the next rider, and retries READY
  orders that got no rider.
- **Location ingestion** - riders ping every 5 seconds, stored in Redis
  GEO (`riders:geo`) with a last-seen timestamp. No DB write per ping.
  Silent for 60 seconds means OFFLINE.
- **Realtime gateway** - SSE endpoint streams rider location, status,
  distance and ETA every 5 seconds until DELIVERED or CANCELLED.

## API

All errors use one format: `{"error": "message"}`.
Send JWT as `Authorization: Bearer <token>`.

| Method | Path | Who | Purpose |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | anyone | Register customer / restaurant / rider |
| POST | `/api/auth/login` | anyone | Login, get JWT |
| POST | `/api/orders` | CUSTOMER | Create order, `Idempotency-Key` header required |
| POST | `/api/orders/{id}/status` | RESTAURANT / RIDER | Move order status |
| GET | `/api/orders/{id}` | owner roles | Get order (id, status, total) |
| GET | `/api/orders/{id}/track` | owner roles | SSE live tracking with ETA |
| POST | `/api/riders/{id}/location` | RIDER | Location ping |
| GET | `/api/riders/{id}/location` | owner roles | Rider location |
| GET | `/api/riders/{id}/offers` | RIDER | Pending offers `{"offers": [{"offer_id", "order_id"}]}` |
| POST | `/api/riders/{id}/offers/{offerId}/accept` | RIDER | Accept offer |
| POST | `/api/payments/webhook` | payment provider | Signed payment webhook |
| POST | `/api/support/ask` | owner roles | Ask "where is my order?" |
| POST | `/api/eval/actors` | test hook | Create actors with tokens |

### Order state machine

```
PLACED -> ACCEPTED -> READY -> PICKED_UP -> DELIVERED
   \          \          \
    -------- CANCELLED (rules per role, never after pickup for customer)
```

Illegal transitions are rejected with 409. An order is ACCEPTED only
after payment succeeds.

### Create order example

```http
POST /api/orders
Authorization: Bearer <customer token>
Idempotency-Key: my-unique-key-1

{
  "restaurantId": 1,
  "itemsJson": "[{\"name\":\"Pizza\",\"qty\":1}]",
  "totalAmount": 499,
  "deliveryLat": 13.01,
  "deliveryLng": 77.01,
  "deliveryAddress": "MG Road"
}
```

Same `Idempotency-Key` again returns the same order, never a duplicate.

### Payment webhook

```http
POST /api/payments/webhook
X-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256(secret, "<t>.<raw body>")>

{"id": "evt_1", "type": "payment.succeeded", "data": {"order_id": 1, "amount": 499}}
```

Signature is verified on the raw body with constant-time comparison.
Forged webhooks get 401. Replayed events (same `id`) are processed once.
Amount must match the order total. `payment.succeeded` accepts the
order, `payment.failed` cancels it.

### Live tracking (SSE)

```http
GET /api/orders/{id}/track
Authorization: Bearer <token>
Accept: text/event-stream
```

Events named `location` arrive every 5 seconds:

```json
{"orderId": 1, "status": "PICKED_UP", "riderId": 2, "riderLat": 13.0,
 "riderLng": 77.0, "riderStatus": "ONLINE", "distanceKm": 1.2,
 "etaMinutes": 2.4}
```

ETA uses haversine distance at an assumed 30 km/h. Before pickup the
ETA is to the restaurant, after pickup to the customer.

### AI support

```http
POST /api/support/ask
{"orderId": 1, "question": "why is it late?"}
```

Answers come only from real order data through tool calls
(order from DB, rider location from Redis, delay classification from
real timestamps). The status is never invented. Delay reasons include
`PAYMENT_PENDING`, `RESTAURANT_DELAY`, `NO_RIDER_AVAILABLE`,
`RIDER_DELAY`, `ON_TIME`.

### Eval test hook

```http
POST /api/eval/actors
{"riders": 5, "restaurants": 2, "customers": 3,
 "near": {"lat": 13.0, "lng": 77.0}, "rider_capacity": 2}
```

Returns riders, restaurants and customers with `id` and `token`
(riders also with `capacity`). Enabled with `EVAL_ENABLED=true`.

## Concurrency safety

- **Never two riders for one order:** assignment is one atomic UPDATE
  that only succeeds while `rider_id IS NULL`. Under parallel accepts
  exactly one request updates 1 row, the rest get 409.
- **Never more than capacity:** the rider row is locked
  (`SELECT ... FOR UPDATE`) while counting active orders plus pending
  offers, so parallel accepts cannot cross capacity.
- **Offer timeout:** offers expire in 30 seconds. Accepting after
  expiry returns 409, and the scheduler has already moved the order to
  the next nearest rider who has not tried it yet.
- **Location writes scale:** pings go to Redis GEO only, one `GEOADD`
  plus one last-seen key. MySQL never sees ping traffic. Nearest-rider
  search is a Redis GEO radius query, nearest first, skipping offline
  riders (no ping in 60 seconds) and full riders.

## Tests

```bash
./mvnw test
```