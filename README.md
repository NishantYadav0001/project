# React + Vite

This template provides a minimal setup to get React working in Vite with HMR and some Oxlint rules.

Currently, two official plugins are available:

- [@vitejs/plugin-react](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react) uses [Oxc](https://oxc.rs)
- [@vitejs/plugin-react-swc](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react-swc) uses [SWC](https://swc.rs/)

## React Compiler

The React Compiler is not enabled on this template because of its impact on dev & build performances. To add it, see [this documentation](https://react.dev/learn/react-compiler/installation).

## Expanding the Oxlint configuration

If you are developing a production application, we recommend using TypeScript with type-aware lint rules enabled. Check out the [TS template](https://github.com/vitejs/vite/tree/main/packages/create-vite/template-react-ts) for information on how to integrate TypeScript and Oxlint's TypeScript related rules in your project.

## Java booking backend

The Spring Boot API is in `backend/` and requires Java 17+ and Maven. Start PostgreSQL and Redis, then run the backend from the repository root:

```powershell
docker compose up -d
mvn -f backend\pom.xml spring-boot:run
```

The API listens on port 8080 by default. Booking endpoints are `POST /api/bookings/lock?strategy=OPTIMISTIC|PESSIMISTIC|REDIS` and `POST /api/bookings/confirm` (the latter requires an `Idempotency-Key` header). Benchmark data can be reset with `POST /api/admin/reset` and inspected with `GET /api/admin/stats`.

### Load test

Install Grafana k6, start the backend and its PostgreSQL/Redis services, then run this from the repository root. The default run resets Event 1 and starts 100 VUs per strategy (300 total) for one minute against the same 50 seeded seat IDs:

```powershell
k6 run backend\load\stress_test.js
```

For isolated comparisons, run once per strategy; each run resets the benchmark data:

```powershell
$env:STRATEGY = "OPTIMISTIC"; k6 run --summary-export=optimistic.json backend\load\stress_test.js
$env:STRATEGY = "PESSIMISTIC"; k6 run --summary-export=pessimistic.json backend\load\stress_test.js
$env:STRATEGY = "REDIS"; k6 run --summary-export=redis.json backend\load\stress_test.js
Remove-Item Env:STRATEGY
```

Use the k6 summary for request throughput (`http_reqs`), P95 latency (`http_req_duration`), and `unexpected_failure_rate`. Expected HTTP 409 seat conflicts are counted separately as `seat_lock_conflicts`. The test prints final seat counts and fails if counts do not reconcile or more than 50 seats are booked. Set `DURATION`, `SEATS_PER_ATTEMPT`, and `VUS_PER_STRATEGY` to adjust the run; total VUs must remain between 300 and 500. For isolated runs, `FIRST_SEAT_ID` can override the first seeded seat ID if the database's seeded IDs are not 1–50.
