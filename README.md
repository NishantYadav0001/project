# Concurrent Online Ticket Booking System

A Java 17 / Spring Boot 3 backend for demonstrating seat-booking contention with PostgreSQL optimistic locking, pessimistic row locks, and Redisson distributed locks. The repository also contains an existing React/Vite application and a small standalone booking demo served by Spring Boot.

## What’s included

- Two-phase booking: hold available seats for five minutes, then confirm with an idempotency key.
- Three selectable lock strategies: `OPTIMISTIC`, `PESSIMISTIC`, and `REDIS`.
- Ascending seat-ID acquisition order to reduce deadlock risk.
- Scheduled expiry cleanup every 10 seconds.
- Admin reset and seat statistics endpoints for repeatable benchmarks.
- A 50-seat browser demo and a Grafana k6 contention test.

## Requirements

- Java 17 or newer
- Maven 3.9+
- Docker with Docker Compose
- Grafana k6 to run load tests
- Node.js and npm only if you want to run the existing Vite/React frontend

## Start the application

From the repository root, start PostgreSQL 16 and Redis 7:

```powershell
docker compose up -d
docker compose ps
```

Run the backend tests and start Spring Boot:

```powershell
mvn -f backend\pom.xml clean test
mvn -f backend\pom.xml spring-boot:run
```

On startup, Spring initializes the PostgreSQL schema and seeds Event 1 with 50 seats. The API and booking demo are available at `http://localhost:8080`; open that URL to use the seat grid.

The root-level React/Vite app is separate from the booking demo. To run it:

```powershell
npm ci
npm run dev
```

For the Vite frontend, use `npm run build` to create a production build and `npm run lint` to run Oxlint.

## Project structure

```text
backend/
  load/                              k6 benchmark script
  src/main/java/com/ticketbooking/
    api/                              REST controllers, DTOs, error handling
    application/service/              Booking, seat-query, expiry, and admin services
    application/strategy/             Lock strategy interface, factory, implementations
    config/                           Redisson configuration
    domain/                           Entities, statuses, exceptions, transitions
    infrastructure/                   Repositories, seeding, scheduled cleanup
  src/main/resources/
    schema.sql                        PostgreSQL schema
    static/index.html                 Standalone booking demo
src/                                  Existing React/Vite frontend
docker-compose.yml                    Local PostgreSQL and Redis
```

## Configuration

The defaults are intended for local development. Override them with environment variables:

| Variable | Default | Description |
| --- | --- | --- |
| `SERVER_PORT` | `8080` | Spring Boot HTTP port |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/ticketing` | PostgreSQL JDBC URL |
| `DATABASE_USERNAME` | `ticket_app` | PostgreSQL username |
| `DATABASE_PASSWORD` | `ticket_dev_password` | PostgreSQL password |
| `REDIS_URL` | `redis://localhost:6379` | Redis address used by Redisson |
| `BOOKING_HOLD_DURATION` | `PT5M` | Seat-hold duration |
| `BOOKING_CHECKOUT_DELAY` | `200ms` | Simulated confirmation delay |

Schema DDL is in `backend/src/main/resources/schema.sql`; Hibernate validates entity mappings against it. Docker Compose stores database and Redis data in named volumes.

## Booking and locking behavior

All strategies use the same request contract. A successful lock creates a booking, returns its ID and lock token, and changes the requested seats from `AVAILABLE` to `LOCKED`.

- **OPTIMISTIC** — JPA `@Version` detects concurrent updates; a conflict returns HTTP 409.
- **PESSIMISTIC** — JPA `PESSIMISTIC_WRITE` locks requested rows in ascending ID order.
- **REDIS** — Redisson `RLock`s are acquired by ascending seat ID with a five-minute lease. The database transaction runs after lock acquisition; Redis locks are released after it returns.

Confirmation validates the booking token and hold expiry, serializes idempotency-key claims, waits for the configured checkout delay, then changes seats to `BOOKED`. Repeated confirmation using the same idempotency key and booking returns the existing confirmation. Expired holds are returned to `AVAILABLE` by the scheduled cleanup.

## HTTP API

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/events/{eventId}/seats` | List seat IDs, labels, and statuses |
| `POST` | `/api/bookings/lock?strategy=OPTIMISTIC` | Lock seats; strategy may also be `PESSIMISTIC` or `REDIS` |
| `POST` | `/api/bookings/confirm` | Confirm a hold; requires `Idempotency-Key` |
| `POST` | `/api/admin/reset` | Reset benchmark data and Event 1 seats |
| `GET` | `/api/admin/stats` | Return available, locked, booked, and total counts |

Example lock request:

```powershell
$lock = Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/bookings/lock?strategy=OPTIMISTIC" `
  -ContentType "application/json" `
  -Body '{"eventId":1,"seatIds":[1,2]}'
$lock
```

Confirm that hold:

```powershell
$body = @{
  bookingId = $lock.bookingId
  lockToken = $lock.lockToken
} | ConvertTo-Json

Invoke-RestMethod `
  -Method Post `
  -Uri "http://localhost:8080/api/bookings/confirm" `
  -Headers @{ "Idempotency-Key" = [guid]::NewGuid().ToString() } `
  -ContentType "application/json" `
  -Body $body
```

The reset endpoint deletes booking rows and resets Event 1 for benchmarks. It is intentionally unauthenticated for local demonstration; do not expose it or the development credentials in a production environment.

## Load testing with k6

Start the backend and its PostgreSQL/Redis services, then run:

```powershell
k6 run backend\load\stress_test.js
```

The default test resets Event 1 and runs all three strategies concurrently with 100 VUs each (300 total) for 60 seconds, contending for the same 50 seeded seats. Since the strategies share those seats in this mode, use isolated runs for direct per-strategy comparisons. Each invocation resets the benchmark data:

```powershell
$env:STRATEGY = "OPTIMISTIC"
k6 run --summary-export=optimistic.json backend\load\stress_test.js

$env:STRATEGY = "PESSIMISTIC"
k6 run --summary-export=pessimistic.json backend\load\stress_test.js

$env:STRATEGY = "REDIS"
k6 run --summary-export=redis.json backend\load\stress_test.js

Remove-Item Env:STRATEGY
```

The k6 summary reports throughput (`http_reqs`), P95 latency (`http_req_duration`), and the custom `unexpected_failure_rate`. Expected HTTP 409 seat conflicts are counted separately as `seat_lock_conflicts`. At teardown, the script checks that seat status counts reconcile and that no more than 50 seats are booked.

Optional environment settings:

| Variable | Default | Description |
| --- | --- | --- |
| `BASE_URL` | `http://localhost:8080` | Backend base URL |
| `STRATEGY` | all three | Run one isolated strategy |
| `VUS_PER_STRATEGY` | `100` in mixed mode; `300` in isolated mode | VUs assigned to each scenario; total must be 300–500 |
| `DURATION` | `60s` | Duration of each scenario |
| `SEATS_PER_ATTEMPT` | `1` | Seats requested by each booking attempt |
| `EVENT_ID` | `1` | Event to benchmark |
| `FIRST_SEAT_ID` | `1` | First of the 50 consecutive seeded seat IDs |

## Stop local services

```powershell
docker compose down
```

This stops the containers but preserves their named volumes. `docker compose down -v` also deletes the local database and Redis data.
