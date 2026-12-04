# Concurrent Online Ticket Booking System

High-contention ticket booking system built with **Java 17+**, **Spring Boot 3.5**, **PostgreSQL 16**, **Redis (Redisson)**, **Grafana k6**, and a single-page live UI (`backend/src/main/resources/static/index.html`).

## Running the System

1. Start PostgreSQL 16 and Redis 7:

```powershell
docker compose up -d
```

2. Run the Spring Boot backend (serves both the REST API and the live UI on port `8080`):

```powershell
mvn -f backend\pom.xml spring-boot:run
```

3. Open the live booking UI in two browser windows (e.g., Edge and Brave) at:

```text
http://localhost:8080/
```

## API Endpoints

- `GET /api/events/{eventId}/seats` — Returns ordered seat inventory (`SeatView`: `id`, `seatNumber`, `status`).
- `POST /api/bookings/lock?strategy=REDIS|PESSIMISTIC|OPTIMISTIC` — Phase 1 seat lock (`{ eventId, seatIds }`).
- `POST /api/bookings/confirm` — Phase 2 booking confirmation (`{ bookingId, lockToken }` + `Idempotency-Key` header).
- `POST /api/admin/reset` — Resets Event 1's 50 seats to `AVAILABLE` and clears bookings.
- `GET /api/admin/stats` — Returns `{ available, locked, booked, total }` counts.

## Load Test (Grafana k6)

Install Grafana k6, start PostgreSQL/Redis and the Spring Boot backend, then run from the repository root:

```powershell
k6 run backend\load\stress_test.js
```

For isolated per-strategy comparisons (each run resets Event 1):

```powershell
$env:STRATEGY = "OPTIMISTIC"; k6 run --summary-export=optimistic.json backend\load\stress_test.js
$env:STRATEGY = "PESSIMISTIC"; k6 run --summary-export=pessimistic.json backend\load\stress_test.js
$env:STRATEGY = "REDIS"; k6 run --summary-export=redis.json backend\load\stress_test.js
Remove-Item Env:STRATEGY
```

Use the k6 summary for request throughput (`http_reqs`), P95 latency (`http_req_duration`), and `unexpected_failure_rate`. Expected HTTP `409` conflicts are tracked as `seat_lock_conflicts`.

## Database schema

Flyway manages schema changes under `backend/src/main/resources/db/migration`. Fresh databases run the legacy baseline followed by the event/show and booking-claims migration. Existing databases without Flyway history are baselined at version 1 and upgraded without deleting the current event or seat rows. The model is `events → shows → seats` with `bookings`, `booking_seats`, and `idempotency_keys`; an active-claim unique index prevents one seat from having multiple unreleased booking claims.
