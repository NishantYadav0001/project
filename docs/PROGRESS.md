# ASAS Progress

## Baseline

- Repository uses Java 17, Spring Boot 3.5.0, PostgreSQL 16, and Redis 7.
- Baseline Maven test result before milestone edits: 11 tests passed, 0 failures.
- Existing worktree changes were preserved; README/static UI and frontend changes were not rewritten.

## M1 Experiment Foundations

Status: done/verified

- Seat count is configurable through `app.seat-count` / `SEAT_COUNT`.
- Hold TTL is configurable through `BOOKING_HOLD_DURATION`.
- Sweeper interval is configurable through `BOOKING_SWEEPER_INTERVAL_MS`.
- Mock payment minimum/maximum latency and failure rate are configurable.
- Reset and seed accepts `seats` and `seed` query parameters and records both in `experiment_config`.
- Unique index policy is protected by `EXPERIMENT_MODE=true`.
- Independent auditor: `tools/independent_auditor.py`.
- Verified: PostgreSQL 16 and Redis 7 started with Docker Compose.
- Verified: reset with `seats=10&seed=123`, experiment index disable, and final auditor smoke.
- Verified: auditor detected seat 921 with booking IDs 15 and 16 and a violation count of 1.
- Not verified: periodic every-second auditor mode; final-only mode was verified.
- Not verified: 1000/10000-seat seed distributions beyond the reset-size smoke.

## M2 Missing Strategies

Status: done/verified

- Added enum and strategy registrations for NAIVE, JVM_LOCAL, CONSTRAINT, and REDIS_NO_BACKSTOP.
- Existing OPTIMISTIC, PESSIMISTIC, and REDIS strategies are retained.
- Verified: 13 Maven tests pass, including 50-thread JVM-local serialization test.
- Verified: S4 with the index on allowed the first reserve (201) and rejected the second (409).
- Verified: final auditor found no violations after the S4 smoke.

## H1 S0 Correctness

Status: done/verified

- S0 sequential test: first NAIVE reservation returned 201; the following reservation for the same seat returned 409.
- S0 50-thread race test repeated 20 times with the unique index disabled:
  - Every repeat had more than one 201.
  - Successful request count per repeat ranged from 8 to 10.
  - Repeats with more than one success: 20/20.
- The live smoke script is `tools/hardening_smoke.py`.

## H2 Index-On Concurrency

Status: done/verified

- With the unique index enabled and 50 simultaneous requests on one seat:
  - PESSIMISTIC/S2: 1 x 201, 49 x 409, 0 x 5xx.
  - OPTIMISTIC/S3: 1 x 201, 49 x 409, 0 x 5xx.
  - CONSTRAINT/S4: 1 x 201, 49 x 409, 0 x 5xx.
  - REDIS/S5: 1 x 201, 49 x 409, 0 x 5xx.
- Final independent auditor result: 0 violations.

## H3 Periodic Auditor

Status: done/verified

- `tools/independent_auditor.py --interval 1 --duration 60` wrote 60 JSONL lines.
- 60-second load: 600 PESSIMISTIC requests, with 1 x 201 and 599 x 409.
- 0 lines reported a nonzero violation count.
- The 60-line result is stored outside the repository under the session-state auditor output file.

## H4 Unsafe-Strategy Gate

Status: done/verified

- Unit test `BookingControllerExperimentGateTest`: 2 tests passed.
- Live non-experiment-mode check: NAIVE, JVM_LOCAL, and REDIS_NO_BACKSTOP each returned HTTP 400.
- Unsafe strategy errors are clear and state that `EXPERIMENT_MODE=true` is required.

## H5 Seeding

Status: done/verified

- 1,000-seat reset: 1000 available seats, elapsed 137.053 ms.
- 10,000-seat reset: 10000 available seats, elapsed 185.735 ms.
- Fixed seat-number formatting to 5-digit padding; the previous 3-digit padding could truncate/truncate-collide 1000 and 10000.

## H6 S5 and S5-nb Comparability

Status: done/verified

- S5 and S5-nb share the same Redisson seat-lock key, sorted-lock acquisition order, wait time, and lease time.
- The only intended behavioral difference is the database backstop:
  - S5 calls the reservation transaction in `OPTIMISTIC` mode and retains JPA/DB backstop checks.
  - S5-nb calls the reservation transaction in `NONE` mode and performs direct seat/claim writes without the JPA optimistic/database state backstop.
