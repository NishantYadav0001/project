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

- `GET /api/events` — Event and show metadata cached in Redis.
- `GET /api/shows/{showId}/seats` — Fresh seat status for the selected show.
- `GET /api/events/{eventId}/seats` — Returns ordered seat inventory (`SeatView`: `id`, `seatNumber`, `status`).
- `GET /api/events/{eventId}/stream` — Server-Sent Events stream; state changes are delivered asynchronously after commit.
- `POST /api/bookings/reserve` — Reserves seats for five minutes and creates a pending booking. Requires an `Idempotency-Key`; optionally accepts `X-Lock-Strategy: OPTIMISTIC|PESSIMISTIC|REDIS`.
- `POST /api/bookings/{bookingId}/confirm` — Confirms a reservation; requires an `Idempotency-Key` and `{ "userId": "buyer-1" }`. Optional body flags are `simulateDelayMs` and `simulateFailure`.
- `POST /api/bookings/{bookingId}/release` — Cancels a pending booking and releases its held seats (`{ "userId": "buyer-1" }`).
- `POST /api/bookings/lock?strategy=REDIS|PESSIMISTIC|OPTIMISTIC` and `POST /api/bookings/confirm` — Legacy compatibility routes.
- `POST /api/admin/reset` — Resets Event 1's 50 seats to `AVAILABLE` and clears bookings.
- `GET /api/admin/stats` — Returns `{ available, locked, booked, total }` counts.

The default strategy is configured by `BOOKING_LOCK_STRATEGY` (default `REDIS`). Redis locks are acquired before the database transaction and released after it completes; PostgreSQL row/version checks remain authoritative. The mock payment defaults to a 200 ms delay, and the expiry sweeper runs every 30 seconds. A successful payment that arrives after a hold expires returns `409` and records `REFUND_REQUIRED`.

Event catalog and SSE settings can be adjusted with `EVENT_CATALOG_CACHE_TTL` (default `PT5M`), `SSE_EMITTER_TIMEOUT` (default `PT30M`), and `SSE_HEARTBEAT_INTERVAL` (default `15000` milliseconds).

Example reserve and confirm requests:

```powershell
curl.exe -X POST http://localhost:8080/api/bookings/reserve `
  -H "Content-Type: application/json" `
  -H "Idempotency-Key: reserve-001" `
  -H "X-Lock-Strategy: REDIS" `
  -d '{ "showId": 1, "seatIds": [1, 2], "userId": "buyer-1" }'

curl.exe -X POST http://localhost:8080/api/bookings/1/confirm `
  -H "Content-Type: application/json" `
  -H "Idempotency-Key: confirm-001" `
  -d '{ "userId": "buyer-1" }'
```

Replace `1` in the confirmation URL with the `bookingId` returned by the reserve request.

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

## Verification Examples (PowerShell)

Run the reserve request twice with the same key and body; both responses must have the same `bookingId`. Then confirm and replay with the same confirmation key and body:

```powershell
$reserveBody = '{"showId":1,"seatIds":[1],"userId":"buyer-happy"}'
$reservation = curl.exe -sS -X POST http://localhost:8080/api/bookings/reserve `
  -H "Content-Type: application/json" `
  -H "Idempotency-Key: happy-reserve-001" `
  -H "X-Lock-Strategy: REDIS" `
  --data-raw $reserveBody | ConvertFrom-Json
$replay = curl.exe -sS -X POST http://localhost:8080/api/bookings/reserve `
  -H "Content-Type: application/json" `
  -H "Idempotency-Key: happy-reserve-001" `
  -H "X-Lock-Strategy: REDIS" `
  --data-raw $reserveBody | ConvertFrom-Json
$bookingId = $reservation.bookingId
$confirmBody = '{"userId":"buyer-happy","simulateDelayMs":0,"simulateFailure":false}'
curl.exe -i -X POST "http://localhost:8080/api/bookings/$bookingId/confirm" `
  -H "Content-Type: application/json" `
  -H "Idempotency-Key: happy-confirm-001" `
  --data-raw $confirmBody
curl.exe -i -X POST "http://localhost:8080/api/bookings/$bookingId/confirm" `
  -H "Content-Type: application/json" `
  -H "Idempotency-Key: happy-confirm-001" `
  --data-raw $confirmBody
$reservation.bookingId -eq $replay.bookingId
```

To contend for the same seat concurrently, run both requests from one PowerShell session. Exactly one should return `201`; the other should return `409`:

```powershell
$raceBodyA = '{"showId":1,"seatIds":[2],"userId":"buyer-race-a"}'
$raceBodyB = '{"showId":1,"seatIds":[2],"userId":"buyer-race-b"}'
$jobA = Start-Job -ArgumentList $raceBodyA -ScriptBlock {
  param($body)
  curl.exe -sS -w "`nHTTP=%{http_code}`n" -X POST http://localhost:8080/api/bookings/reserve `
    -H "Content-Type: application/json" -H "Idempotency-Key: race-a" `
    -H "X-Lock-Strategy: PESSIMISTIC" --data-raw $body
}
$jobB = Start-Job -ArgumentList $raceBodyB -ScriptBlock {
  param($body)
  curl.exe -sS -w "`nHTTP=%{http_code}`n" -X POST http://localhost:8080/api/bookings/reserve `
    -H "Content-Type: application/json" -H "Idempotency-Key: race-b" `
    -H "X-Lock-Strategy: PESSIMISTIC" --data-raw $body
}
Receive-Job -Wait $jobA, $jobB
Remove-Job $jobA, $jobB
```

To exercise late-payment recovery, start the backend with a short hold (`$env:BOOKING_HOLD_DURATION='PT2S'`) and reserve a different seat. Confirm with a delay longer than the hold; expect HTTP `409` and `"status":"REFUND_REQUIRED"`:

```powershell
$lateReservation = curl.exe -sS -X POST http://localhost:8080/api/bookings/reserve `
  -H "Content-Type: application/json" -H "Idempotency-Key: late-reserve-001" `
  -H "X-Lock-Strategy: REDIS" `
  --data-raw '{"showId":1,"seatIds":[3],"userId":"buyer-late"}' | ConvertFrom-Json
$lateBookingId = $lateReservation.bookingId
curl.exe -i -X POST "http://localhost:8080/api/bookings/$lateBookingId/confirm" `
  -H "Content-Type: application/json" -H "Idempotency-Key: late-confirm-001" `
  --data-raw '{"userId":"buyer-late","simulateDelayMs":3000,"simulateFailure":false}'
curl.exe http://localhost:8080/api/admin/stats
```

## Database schema

Flyway manages schema changes under `backend/src/main/resources/db/migration`. Fresh databases run the legacy baseline followed by the event/show and booking-claims migration. Existing databases without Flyway history are baselined at version 1 and upgraded without deleting the current event or seat rows. The model is `events → shows → seats` with `bookings`, `booking_seats`, and `idempotency_keys`; an active-claim unique index prevents one seat from having multiple unreleased booking claims.
