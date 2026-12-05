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
- Verified under H3 below: periodic every-second auditor mode wrote 60 records in 60 seconds with no reported violations.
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

## M7 Strategy Selector and E4 Trace

Status: written; V6 selector decision/fallback path verified, full E4 integration not verified

- Added an external Python FastAPI selector/telemetry collector in `selector/`. Spring booking requests publish latency, response status, API instance, path, and selected strategy to Redis stream `telemetry:requests`.
- The selector aggregates request windows and publishes decisions to Redis key `beslutning`. Implemented policies: P0 fixed S4/CONSTRAINT; P1 threshold; P2a observed-mean baseline; P2b Ridge regression; P2c explicit not-implemented stub; P3 contextual LinUCB; and uniform random switching.
- The reward is implemented as `0.45 * normalized successful 2xx/second + 0.35 * normalized inverse P95 latency + 0.20 * (1 - 5xx rate)`. HTTP 409 is tracked as a conflict, not a server error. This is a chosen implementation formula, not a reported experiment result.
- Minimum dwell and minimum score delta are configurable. API instances cache Redis decisions for 250 ms and fall back to S4 when the decision is absent, invalid, older than 3 seconds, or Redis is unavailable.
- Added Compose selector service, environment configuration in README, `backend/load/e4_five_phase.js`, and `tools/hindsight_oracle.py`.
- Added dependency-free policy unit tests under `selector/tests/`.
- V6 live smoke: P1 published an OPTIMISTIC decision from observed telemetry; after the selector was stopped, the API confirmed fallback to CONSTRAINT/S4 within 2.045 s (`results/V6/run.json`). The basic Redis Stream telemetry and fallback path are verified, but this single check is not full M7/E4 validation.
- Not verified: full E4 k6 run, policy behavior across all conditions, hindsight-oracle output on captured load data, or switching/model performance. No full M7 metrics or paper conclusions are claimed.
- Paper E4 requires P2a Ridge, P2b Random Forest, and P2c XGBoost; the current code does not match those model assignments (P2a is observed mean, P2b is Ridge, and P2c is a stub). This must be corrected and validated before E4 execution.
- E4's P0-S2 through P0-S6 are five separate fixed-strategy baseline conditions. They are not the selector service's current single P0/S4 behavior.

## M6 Fault Injection

Status: F1-F4 standalone fault checks verified with Docker; E3 runner orchestration not verified

- Added `tools/fault_injector.py` for F1 mock-payment failure probability, F2 abandoned holds, F3 Redis restart, and F4 API SIGKILL/restart.
- Added a read-only short Compose/API/Redis/PostgreSQL smoke scenario and a Docker-free `--dry-run`.
- F2 reports expired orphan holds for the test seat(s), remaining expired holds, and post-expiry release time. F3/F4 report recovery time to successful health probes.
- Wired Compose API services to the application's existing `MOCK_PAYMENT_FAILURE_RATE`, `BOOKING_HOLD_DURATION`, and `BOOKING_SWEEPER_INTERVAL_MS` settings.
- Verified on 2026-12-05: F1-F4 each completed with 60 periodic-auditor records, zero reported violations, and zero orphan holds. F1 forced payment failure returned HTTP 402; F2 hold release after expiry took 0.45 s; F3 Redis/API recovery took 0.97 s; F4 API restart-to-health took 15.62 s. Raw results and logs are under `results/V5/`.
- Not verified: integration of these fault scenarios into the E3 experiment runner or execution of the full E3 matrix.

## M4 Load Experiment Harness

Status: harness, corrected V4 smoke, and V4 pilot verified; full paper experiments not run

- `tools/k6_arrival.js` uses an open-model `ramping-arrival-rate` executor with a 10-second ramp-up, configurable steady period, and 10-second ramp-down. It selects seats uniformly or from a seeded Zipf distribution, retries HTTP 409 with a different seat, and keeps the same idempotency key for timeout/5xx retries. Payment delay is left to the server's configured mock-payment range.
- `BookingArrivalOrderFilter` attaches a server-side monotonic arrival timestamp and API instance to reserve responses. k6 retains those samples; `fcfs_fidelity` compares the earliest successful response with the earliest server-arriving attempt for each contested seat. This order is meaningful for the local Compose containers sharing one host clock.
- `tools/experiment_runner.py` randomizes run order deterministically from the batch seed, records the Git HEAD and dirty-worktree flag in each run manifest, resets/seeds and applies index policy, starts the independent auditor, and retains k6/auditor output and logs. The V4 pilot also switches between one- and three-instance Compose profiles before each randomized run.
- The runner emits the exact paper `summary.csv` columns: `run_id, exp, strategy, policy, seed, users, venue_size, skew, instances, fault, violations, throughput, hold_p50, hold_p95, hold_p99, rejected_p50, rejected_p95, rejected_p99, count_409, count_5xx, timeouts, fcfs_fidelity, recovery_time, orphaned_holds, git_commit, start_time`. Throughput is k6's measured successful-reservation rate; latency fields separate successful and rejected holds. New no-fault rows record `recovery_time` as `n/a`.
- Dry-run matrix counts verified: E1=320, E2=125, E3=120, E4=100, plus TRAIN=150. E4 is ten conditions repeated ten times: P0-S2, P0-S3, P0-S4, P0-S5, P0-S6, P1, P2A, P2B, P2C, and P3. With `--exclude-s6`, E1/E2/E3/E4 plan 280/100/100/90 runs.
- E4 plans use the unique-index setting on, three API instances, Zipf exponent 1.0, a shifting hot set, phase users 10/100/300/100/10, and unique evaluation seeds in a reserved range separate from training seeds. These are configurable defaults, not paper-specified values.
- TRAIN plans 150 randomized-switching runs: 100/500/1000 load levels x Zipf exponents 0.5/1.5 x 25 repetitions. E2's 2500/5000 load levels and E4's Zipf exponent 1.0 are held out by default. These training/evaluation split values are configurable defaults and must be recorded with the results.
- E2 defaults to 100, 500, 1000, 2500, and 5000 arrivals/second based on the stated 100-5000 range; confirm those exact levels against the final paper table before a research batch.
- Short live smoke verified and stored in `results/E1/summary.csv` with raw output under `results/E1/20261205T133337Z-aed723e9/`: S4/CONSTRAINT, index on, 3 API instances, 2 arrivals/second, 10 seats, uniform selection, 5-second steady period. It completed with 10 successful reservations, 94 HTTP 409s, 0 HTTP 5xx, 0 timeouts, throughput 0.397745 successful reservations/second, successful-hold p50/p95/p99 of 20.02155/26.1024/26.29032 ms, rejected-hold p50/p95/p99 of 14.7304/18.370025/25.010314 ms, server-side FCFS fidelity 1.0, 30 auditor records, 0 observed violations, and 0 expired orphan holds. No fault was injected; recovery time is not applicable.
- The first 100-arrivals/second attempt under `results/E1/20261205T140820Z-6c506687/` was a load-model mismatch, not V4 acceptance: S4/CONSTRAINT, index on, one API instance, 1000 seats, uniform selection; 837 successful reservations, 1990 x 409, 1 x 5xx, 23 counted timeouts, 158 dropped iterations, and 0 auditor violations. One HTTP 500 was tagged to `release`; API logs contained duplicate-key errors, but causality is unconfirmed.
- Diagnostic rerun with bounded failure details is preserved under `results/E1/20261205T141346Z-85c4443d/`. It had 897 successful reservations, 2605 x 409, 0 x 5xx, 5 counted timeouts, 157 dropped iterations, FCFS fidelity 0.976978, 35 auditor records with 0 violations, and 0 orphan holds. The k6 stderr records 1230 status-0 transport failures, including 1225 `EOF` failures; these are not counted by `request_timeouts`, which only recognizes timeout text. The original release 500 did not recur, and the available logs do not establish its cause. API remained running without restart/OOM; no matching nginx error line was found.
- Corrected V4 smoke: `results/E1/20261205T141818Z-912d90a8/` ran S4/CONSTRAINT with the index on, one API instance, 100 concurrent VUs, 1000 seats, uniform selection, and 10-second ramp, steady, and ramp-down stages. It completed with 955 successful reservations, 4063 x 409, 0 x 5xx, 0 counted timeouts, 31.721251 successful reservations/second, FCFS fidelity 0.995249, 35 auditor records with 0 violations, and 0 expired orphan holds. All k6 checks passed. This is a smoke, not a paper result.
- V4 pilot completed 80 randomized runs: S0/S1 x one/three instances x uniform/Zipf x 10 repetitions, with 100 VUs, 1000 seats, the unique index off, and short 10-second ramp-up/1-second steady/10-second ramp-down stages. S0 oversold in 9/10 (uniform) and 8/10 (Zipf) one-instance runs, and 8/10 (uniform) and 10/10 (Zipf) three-instance runs: 35/40 overall (87.5%). S1 oversold in 0/10 for each one-instance skew and 3/10 for each three-instance skew: 0/20 with one instance and 6/20 with three. This matches the expected pilot pattern. The auditor wrote 30 lines per completed run; 41/80 runs had at least one reported violation, and no expired orphan holds were recorded. The 80 summary rows have the exact 26-column schema and no blank cells. Five HTTP 5xx responses occurred in five S0 runs, and 12 request timeouts occurred across the pilot; retain these as observed outcomes, not clean reliability claims.
- One profile health check failed before load began with `Remote end closed connection without response` (S0, one instance, uniform, seed 2029; `results/V4-PILOT/20261205T145057Z-fc2e09a7/`). The failed attempt was preserved; an exact-condition rerun completed as `results/V4-PILOT/20261205T160148Z-7aca22cd/`, so all 80 conditions have completed summary rows. The batch has 81 run directories: 80 completed and one preserved setup failure. The run manifests use HEAD `4a0c63e2acf9923f2e60abc3fd91dbf6c465a39` with a dirty worktree, so these results are diagnostic/pilot evidence, not clean, reproducible paper data.
- The runner's dry-run matrices are implemented, but E4 and TRAIN execution are deliberately blocked until selector-policy execution, the seeded five-phase workload, and persisted training/evaluation splits are integrated. The P2 model assignments do not yet match the paper, S6 is not implemented, and E3 F1-F4 injection is not orchestrated by the load runner. No full E1-E3 batch or full E4 evaluation was run.

## V2 Index-Off Safety Gate (2026-12-05)

Status: H7/H8, V4 pilot, V5 standalone faults, V6 selector fallback, and V7 pilot analysis verified; full paper batches not run

- The initial H7 failure exposed a JVM_LOCAL correctness bug: after acquiring its in-process lock it did not re-read database seat status. The fix adds that status check and a regression test for the sequential locked-seat case.
- Maven passed 16 tests after the fix; latest Python validation passed 19 `tools` tests and 5 selector tests. V1 one- and three-instance nginx/API health checks passed with rebuilt images.
- H7 passed all 60 repeats with the unique index disabled and one API instance: S1, S2, and S3 each ran 20 contests of 50 simultaneous requests. Every contest returned exactly 1 x 201, 49 x 409, 0 x 5xx, and 0 auditor violations.
- H8 passed with the periodic auditor running during a real NAIVE/S0 race: an auditor record with a violation appeared within 1.031 seconds. The race returned 4 x 201 and 46 x 409.
- V3 dry-run counts now match: E1/E2/E3/E4 = 320/125/120/100, with 150 TRAIN runs; reduced no-S6 counts are 280/100/100/90.
- H7 failure evidence is retained in `results/V2/h7-index-off-20261205T134746Z-9f331d79.jsonl` and its auditor JSONL. Passing H7 evidence is in `results/V2/h7-index-off-20261205T135512Z-fcec156e.jsonl` and its auditor JSONL. Correct H8 evidence is in `results/V2/h8-s0-auditor-20261205T135717Z-12a6bb48.jsonl` and its result JSON.
- H8 intentionally left four active claims for seat 71151 with the unique index disabled; the authorized V4 reset cleared those rows after the JSONL evidence was verified present. The rate-model diagnostic runs, corrected 100-VU smoke, and V4 pilot are recorded above. The original release 500 in the earlier rate-model diagnostic remains unexplained.

## M8 Results Analysis

Status: implemented; verified against the synthetic fixture and V4 pilot CSV

- `tools/analyze_results.py` reads `results/summary.csv` by default and writes summary statistics, pairwise tests, phase regret, and plots under `results/analysis/`.
- Input schema (one independent replicate observation per row): `dataset_type,run_id,phase,strategy,replicate,throughput_rps,p95_latency_ms,unexpected_failure_rate`.
  - `dataset_type` must be uniformly `experimental` or `synthetic_fixture`; fixture and experimental observations cannot be mixed.
  - `run_id`, `phase`, `strategy`, and `replicate` identify an observation. Require at least two replicate rows per phase and strategy.
  - `throughput_rps` and `p95_latency_ms` are nonnegative; `unexpected_failure_rate` is a fraction in `[0,1]`.
- Reports include means and medians with percentile 95% bootstrap confidence intervals (10,000 resamples by default; deterministic seed), two-sided Mann–Whitney U tests with Holm-adjusted p-values across all phase/metric comparisons, and Cliff's delta oriented as strategy A versus B.
- Phase regret uses each strategy's replicate median against the best median in the same phase and metric. Throughput is maximized; P95 latency and unexpected-failure rate are minimized. Both absolute and relative regret are reported; relative regret is blank when the best value is zero.
- Three per-metric PNG charts plot strategy medians and bootstrap median confidence intervals by phase. The dataset type is printed and included in plot titles.
- `results/fixtures/synthetic_summary.csv` is explicitly synthetic and uses placeholder strategy names; it is only a software fixture, not benchmark or paper data.
- `python -m unittest discover -s tools -p "test_analyze_results.py"` passed 4 focused tests, including runner-CSV ingestion.
- Ran `python tools/analyze_results.py --input results/V4-PILOT/summary.csv --output-dir results/V4-PILOT/analysis`. All 80 completed pilot rows were analyzed as experimental observations; output contains 24 summary-statistic rows, 12 pairwise tests, 24 regret rows, and three PNG plots.
- Runner-CSV failure rate is computed from k6's failed-response count after subtracting the expected HTTP 409 conflicts. The analysis is exploratory because the V4 pilot had five HTTP 5xx responses and 12 timeouts; it is not a full paper dataset and supports no paper conclusions.
