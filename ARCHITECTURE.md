# Architecture

## Overview

One deployable Spring Boot service with clear modules. Dispatch never
happens inside an HTTP request: when an order becomes READY it is put
on a queue and the request returns immediately, even if no rider is
free yet.
flowchart LR
    C[Customer] --> API[Order API]
    R[Restaurant] --> API
    API --> DB[(MySQL)]
    API -->|READY: enqueue orderId| Q[BlockingQueue]
    Q --> W[Dispatch worker thread]
    W -->|nearest free rider| DB
    W -->|offer with 30s expiry| DB
    RD[Rider] -->|ping every 5s| API
    RD -->|accept / reject| API
    API -->|SSE location + ETA| C
    PG[Payment gateway] -->|signed webhook| API
## Modules

- *Order API* - create order (idempotent), change status, get order.
  Owns the state machine and per-role ownership checks. Illegal
  transitions return 409.
- *Dispatch worker* - a `BlockingQueue` plus a single worker thread
  (`DispatchWorker`). On READY the order id is enqueued, never
  dispatched inside the HTTP request. The worker picks the nearest
  online rider with free capacity who has not already been offered
  this order, and creates an offer expiring in 30 seconds.
- *Scheduler* - expires stale offers and re-queues the order for the
  next rider, retries READY orders that found no rider, and treats a
  rider silent for 60 seconds as OFFLINE.
- *Location ingestion* - riders ping every 5 seconds. Latest lat/lng
  and last-ping time are stored on the rider profile in MySQL. Nearest
  rider is a haversine scan over online riders, skipping full riders.
- *Realtime gateway* - SSE per order. Pushes rider location, order
  status, distance and ETA every 5 seconds, and closes on DELIVERED or
  CANCELLED.
- *Payments* - webhook verified by HMAC-SHA256 over
  `"<timestamp>.<raw body>"` with constant-time comparison. Event ids
  are stored, so a replay is acknowledged but not processed twice.
  Amount must equal the order total. An order can move to ACCEPTED
  only after `payment.succeeded`.
- *AI support* - answers from real data only: order row, rider
  location, real timestamps. Delay is classified as
  `PAYMENT_PENDING`, `RESTAURANT_DELAY`, `NO_RIDER_AVAILABLE`,
  `RIDER_DELAY` or `ON_TIME`. The status is never generated.

## Order state machine
PLACED -> ACCEPTED -> READY -> PICKED_UP -> DELIVERED
   \          \          \
    -------- CANCELLED (rules per role, never after pickup for customer)
Every transition checks both the current state and who is asking:
only the owning restaurant accepts and marks ready, only the assigned
rider picks up and delivers.

## The two hard guarantees

*One order, one rider.* Accept runs in a synchronized block that
re-checks `order.riderId == null` before assigning, and the offer
table has a unique constraint on `orderId`, so two live offers for one
order cannot exist. Two riders accepting in parallel: exactly one
wins, the other gets 409.

*Never over capacity.* Inside the same lock, the rider's active
orders plus pending offers are counted against capacity before
assigning, so two parallel accepts for the same rider cannot both
pass the capacity check.

I know `synchronized` only guards one JVM. With multiple instances I
would move the guard into the database: one atomic
`UPDATE ... WHERE rider_id IS NULL` for assignment, and
`SELECT ... FOR UPDATE` on the rider row for capacity. The unique
constraint already holds across instances.

## ETA

Haversine distance at an assumed 40 km/h. Before pickup the ETA is
rider to restaurant, after pickup rider to customer, because that is
the leg the customer is waiting on.

## Failure handling

- No rider free: order stays READY, scheduler retries. It is never
  dropped and never assigned twice.
- Rider goes silent mid-delivery: marked OFFLINE after 60 seconds,
  support reports the delay from the real last-ping time.
- Webhook forgery: 401. Replay: acknowledged, not reprocessed. Wrong
  amount: rejected, order untouched.
- Duplicate order submit: same `Idempotency-Key` returns the original
  order instead of creating a second one.
- Offer ignored: expires in 30 seconds and moves to the next nearest
  rider who has not tried it yet.

## Scaling

50,000 orders a day is under 1 order a second on average, peaking
maybe 10x at dinner. The heavy traffic is location pings: one per
rider every 5 seconds. Today those are indexed row updates in MySQL,
which is fine at this size. The first bottlenecks at 10x riders would
be ping writes and the nearest-rider scan; both move to Redis GEO
(`GEOADD` for pings, radius search for nearest), keeping MySQL for
orders and payments. The in-memory dispatch queue would move to Redis
or SQS so multiple instances can share it.