# M6 fault injection

`tools/fault_injector.py` runs local Docker Compose scenarios against the existing
booking and mock-payment configuration. Use it only with this project's disposable
development stack: F1/F2 recreate the active API containers, F2 reserves a seat,
and F3/F4 restart or kill containers.

The script uses Python's standard library and Docker Compose v2. Commands work from
PowerShell and Linux shells:

```text
python tools/fault_injector.py --dry-run f1 --payment-failure-rate 1.0
python tools/fault_injector.py f1 --payment-failure-rate 1.0
python tools/fault_injector.py f2 --hold-duration PT5S --sweeper-interval-ms 1000
python tools/fault_injector.py f3
python tools/fault_injector.py f4 --service api1
python tools/fault_injector.py smoke
```

`smoke` is a short, read-only dependency check: it probes API health and
database-backed stats, Redis `PING`, and PostgreSQL `SELECT 1`; it does not inject
a fault. Run it only when the Compose stack and local API are already up. The
`--dry-run` option executes no Docker commands or HTTP requests.

## Scenarios and measurements

- **F1 — payment failures:** sets `MOCK_PAYMENT_FAILURE_RATE` for all currently
  running API services through Compose's existing Spring configuration, recreates
  them, reserves one available seat, and confirms it. At rate `1.0` a payment
  failure (HTTP 402) is expected. Other probabilities apply per payment attempt,
  so one attempt is not a statistical validation of the configured rate.
- **F2 — abandoned hold:** sets `BOOKING_HOLD_DURATION` and
  `BOOKING_SWEEPER_INTERVAL_MS`, recreates active APIs, and reserves without
  confirming. It measures the number of that booking's expired, still-locked
  seats and the time after expiry until the sweeper releases them. The default
  five-second hold and one-second sweep interval keep this scenario short.
- **F3 — Redis restart:** restarts the Compose `redis` service and reports elapsed
  time until both Redis `PING` and API `/health` succeed.
- **F4 — API process loss:** sends Docker Compose `SIGKILL` to the selected API
  service, starts it again, and reports elapsed time until API `/health` succeeds.
- **Smoke:** checks local API, database, and Redis availability without mutation.

F1/F2 keep their configured values in the recreated containers. To restore the
Compose defaults after an experiment, recreate the API with
`MOCK_PAYMENT_FAILURE_RATE=0.0`, `BOOKING_HOLD_DURATION=PT5M`, and
`BOOKING_SWEEPER_INTERVAL_MS=30000` set in the shell or `.env`. F4 is intended for
the default single-API stack; in a multi-API profile, `/health` may be served by a
healthy peer while the selected service is restarting.

The script is restricted to loopback API URLs and known `api1`–`api3` Compose
services. Hold counts query PostgreSQL directly and are scoped to the test seat
IDs. Recovery times are observational measurements, not service-level guarantees.
