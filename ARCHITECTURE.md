# Architecture
Order API -> MySQL (Order, User, Offer)
Dispatch: BlockingQueue + Single Worker Thread (never in HTTP request). On READY, enqueue. Worker picks nearest available rider (Haversine + 60s offline + capacity check).
Double Assignment Prevention: synchronized accept + UNIQUE constraint on Offer.orderId + check order.riderId==null + capacity check. One order -> one rider guaranteed.
Location: MySQL lat/lng + lastPing, Haversine for nearest. 60s silent = offline. Scales via indexed riderId + batched writes in prod would use Redis GEO.
Tracking: SSE emitters, broadcast on status/location change, ETA = distance/40kmh.
Payments: Verify HMAC-SHA256(t.rawBody), replay via seen payment ids, only then PLACED->ACCEPTED.
AI Support: Reads real Order from DB, never invents status, classifies delay.