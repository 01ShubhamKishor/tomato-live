# Tomato Live

Order dispatch and live tracking backend. When food is ready, the nearest
free rider gets an offer within seconds. No order goes to two riders, no
rider takes more than their capacity, and customers watch the rider move
live with an ETA.

Live: https://tomato-live-production-a51aa368.up.railway.app/docs

## Tech stack

- Java 17, Spring Boot 3
- MySQL for orders, users, payments, offers, rider locations
- JWT auth with roles: CUSTOMER, RESTAURANT, RIDER, ADMIN
- SSE (Server-Sent Events) for live tracking
- OpenAPI docs at `/docs`

## How to run locally

You need MySQL running locally.
./mvnw spring-boot:run
App starts on `http://localhost:8080`, docs at `http://localhost:8080/docs`.

### Environment variables (for deployment)
Variable | Meaning | Local default
`DB_URL` | MySQL JDBC url | `jdbc:mysql://localhost:3306/tomato_db...`
`DB_USERNAME` | DB user | `root`
`DB_PASSWORD` | DB password | local password
`JWT_SECRET` | JWT signing secret | dev secret
`WEBHOOK_SECRET` | Payment webhook secret | `whsec_aiopen_r2_test`
`EVAL_ENABLED` | Enable test hook `/api/eval/actors` | `true`
`PORT` | Server port | `8080`
## Architecture

One deployable, clear modules. Full design in
[ARCHITECTURE.md](ARCHITECTURE.md).

- *Order API* - create order, change status, get order
- *Dispatch worker* - a queue (`DispatchWorker`) plus a scheduler.
  When an order becomes READY it goes into the queue, never dispatched
  inside the HTTP request. A background thread picks it up and offers it
  to the nearest online rider. A scheduler expires offers after 30
  seconds and moves the order to the next rider, and retries READY
  orders that got no rider.
- *Location ingestion* - riders ping every 5 seconds. Latest lat/lng
  and last-ping time are stored on the rider profile. Silent for 60
  seconds means OFFLINE. Nearest rider is a haversine scan over online
  riders.
- *Realtime gateway* - SSE endpoint streams rider location, status,
  distance and ETA every 5 seconds until DELIVERED or CANCELLED.

## API

All errors use one format: `{"error": "message"}`.
Send JWT as `Authorization: Bearer <token>`.
Method | Path | Who | Purpose
POST | `/api/auth/register` | anyone | Register customer / restaurant / rider
POST | `/api/auth/login` | anyone | Login, get JWT
POST | `/api/orders` | CUSTOMER | Create order, `Idempotency-Key` header required
POST | `/api/orders/{id}/status` | RESTAURANT / RIDER | Move order status
GET | `/api/orders/{id}` | owner roles | Get order (id, status, total)
GET | `/api/orders/{id}/track` | owner roles | SSE live tracking with ETA
POST | `/api/riders/{id}/location` | RIDER | Location ping
GET | `/api/riders/{id}/location` | owner roles | Rider location
GET | `/api/riders/{id}/offers` | RIDER | Pending offers `{"offers": [{"offer_id", "order_id"}]}`
POST | `/api/riders/{id}/offers/{offerId}/accept` | RIDER | Accept offer
POST | `/api/riders/{id}/offers/{offerId}/reject` | RIDER | Reject offer
POST | `/api/payments/webhook` | payment provider | Signed payment webhook
POST | `/api/support/ask` | owner roles | Ask "where is my order?"
POST | `/api/eval/actors` | test hook | Create actors with tokens
### Order state machine
PLACED -> ACCEPTED -> READY -> PICKED_UP -> DELIVERED
   \          \          \
    -------- CANCELLED (rules per role, never after pickup for customer)
Illegal transitions are rejected with 409. An order is ACCEPTED only
after payment succeeds.

### Create order example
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
Same `Idempotency-Key` again returns the same order, never a duplicate.

### Payment webhook
POST /api/payments/webhook
X-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256(secret, "<t>.<raw body>")>

{"id": "evt_1", "type": "payment.succeeded", "data": {"order_id": 1, "amount": 499}}
Signature is verified on the raw body with constant-time comparison.
Forged webhooks get 401. Replayed events (same `id`) are processed once.
Amount must match the order total. `payment.succeeded` marks the order
paid, after which the restaurant can accept it.

### Live tracking (SSE)
GET /api/orders/{id}/track
Authorization: Bearer <token>
Accept: text/event-stream
Events named `location` arrive every 5 seconds:
{"orderId": 1, "status": "PICKED_UP", "riderId": 2, "riderLat": 13.0,
 "riderLng": 77.0, "riderStatus": "ONLINE", "distanceKm": 1.2,
 "etaMinutes": 2.4}
ETA uses haversine distance at an assumed 40 km/h. Before pickup the
ETA is to the restaurant, after pickup to the customer.

### AI support
POST /api/support/ask
{"orderId": 1, "question": "why is it late?"}
Answers come only from real order data through tool calls
(order from DB, rider location, delay classification from real
timestamps). The status is never invented. Delay reasons include
`PAYMENT_PENDING`, `RESTAURANT_DELAY`, `NO_RIDER_AVAILABLE`,
`RIDER_DELAY`, `ON_TIME`.

### Eval test hook
POST /api/eval/actors
{"riders": 5, "restaurants": 2, "customers": 3,
 "near": {"lat": 13.0, "lng": 77.0}, "rider_capacity": 2}
Returns riders, restaurants and customers with `id` and `token`
(riders also with `capacity`). Enabled with `EVAL_ENABLED=true`.

## Concurrency safety

- *Never two riders for one order:* accept runs in a synchronized
  block that re-checks the order still has no rider before assigning,
  and the offer table has a unique constraint on `orderId`. Under
  parallel accepts exactly one wins, the rest get 409.
- *Never more than capacity:* inside the same lock, active orders
  plus pending offers are counted against the rider's capacity before
  assigning, so parallel accepts cannot cross capacity.
- *Offer timeout:* offers expire in 30 seconds. Accepting after
  expiry returns 409, and the scheduler has already moved the order to
  the next nearest rider who has not tried it yet.
- *Location writes:* pings update one indexed rider row with lat,
  lng and last-ping time. At larger rider counts this moves to Redis
  GEO, keeping MySQL for orders and payments.

## Tests
./mvnw test