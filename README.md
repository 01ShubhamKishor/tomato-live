# Tomato Live - Order Dispatch & Live Tracking Backend
Spring Boot + MySQL + JWT + SSE

## Run Locally
mvn spring-boot:run - App on http://localhost:8080/docs

## APIs
POST /api/auth/register, /api/auth/login
POST /api/orders (Idempotency-Key header) - creates PLACED order
POST /api/orders/{id}/status - PLACED->ACCEPTED->READY->PICKED_UP->DELIVERED
POST /api/riders/{id}/location - ping every 5s
GET /api/riders/{id}/offers
POST /api/riders/{id}/offers/{offerId}/accept
GET /api/orders/{id}
GET /api/orders/{id}/track (SSE)
POST /api/payments/webhook - HMAC verified, idempotent
POST /api/support/ask - grounded answer from real DB
POST /api/eval/actors - test hook, enabled via EVAL_ENABLED=true

## Env Vars
DATABASE_URL, DB_USER, DB_PASS, JWT_SECRET, WEBHOOK_SECRET=whsec_aiopen_r2_test, EVAL_ENABLED=true, PORT