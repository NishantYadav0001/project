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
