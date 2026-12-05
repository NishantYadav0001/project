# ASAS Final Report

## Overall Status

The project is **not ready to claim completed paper experiments**. Core correctness gates and short live checks have passed, including the V4 pilot, standalone V5 faults, the V6 selector fallback check, and V7 analysis of the pilot CSV. The complete E1-E4/TRAIN experiment matrices have not run, and the pilot has reliability anomalies that must remain visible.

| Area | Status | What the evidence establishes |
|---|---|---|
| H1-H8 correctness and safety | PASS | Sequential/race checks, index-on/off concurrency, periodic auditing, unsafe-strategy gate, seeding, and S5/S5-nb comparison checks ran. |
| V1 deployment and V3 planning | PASS | One-/three-instance health checks passed; dry-run matrix counts match. This does not mean experiment batches ran. |
| V4 smoke and pilot | PILOT COMPLETE, NOT PAPER-READY | Corrected 100-VU smoke and all 80 pilot conditions completed; 5 HTTP 5xx, 12 timeouts, and one preserved setup failure/retry were observed. |
| V5 standalone F1-F4 | PASS | All four short fault checks ran with 60 auditor records each, zero reported violations, and zero orphan holds. E3 runner orchestration remains undone. |
| V6 selector fallback | PASS FOR THE SHORT CHECK | P1 selected OPTIMISTIC; after stopping the selector, the API confirmed S4 fallback in 2.045 seconds. Full E4 policy evaluation remains undone. |
| V7 pilot analysis | PASS FOR PILOT DATA | The 80-row V4 pilot produced analysis tables and plots. It is not a full paper dataset or a basis for paper conclusions. |
| Full E1-E4 and TRAIN batches | NOT RUN | The configured full plan is 320 + 125 + 120 + 100 + 150 = 815 runs; E4/TRAIN also have implementation blockers. |
| Reproducible paper release | NOT READY | Worktree is dirty; full environment record, clean commit, archived full results, checksum, and tag are still needed. |

## 1. COMPLETED

- M1 experiment foundations: configurable seat count, hold TTL, sweeper interval, payment range/failure rate, reset with seats/seed, experiment-only index policy, and independent auditor.
- M2 missing strategies: S0 NAIVE, S1 JVM_LOCAL, S4 CONSTRAINT, and S5-nb REDIS_NO_BACKSTOP registered behind `X-Lock-Strategy`; focused 50-thread local-lock tests added.
- Hardening H1-H6: S0 sequential/race behavior, index-on 50-thread contention, 60-second periodic auditor, unsafe-strategy gate, 1000/10000-seat reset, and S5/S5-nb comparability.
- M4 harness: E1-E4 and training run plans, deterministic randomized run order, the exact paper CSV header, independent auditing, server-side arrival timestamps, a corrected 100-VU smoke, and the randomized 80-run V4 pilot. Full E4/training execution remains blocked pending selector-policy integration, a seeded five-phase workload, and persisted training/evaluation splits. Full paper batches also remain blocked by missing S6 and E3 fault orchestration.
- M8 analysis tooling: schema-validated CSV input, descriptive statistics and bootstrap intervals, Mann–Whitney U with Holm correction, Cliff's delta, phase regret, and plots. Verified against both the synthetic fixture and the real V4 pilot CSV; the pilot analysis is diagnostic, not paper evidence.

## 2. VERIFIED

- `git --no-pager status --short`: showed only pre-existing README/static/frontend changes plus new milestone files before milestone commits.
- `mvn -f backend/pom.xml test`: baseline 11 tests passed before edits.
- `mvn -f backend/pom.xml test`: 13 tests passed after M1/M2 changes.
- `mvn -f backend/pom.xml test`: 15 tests passed after hardening changes.
- `mvn -f backend/pom.xml -Dtest=MissingSeatLockStrategiesTest test`: 2 focused missing-strategy tests passed.
- `mvn -f backend/pom.xml clean package`: 15 backend tests passed and the updated JAR built.
- After the telemetry-stream fix, `mvn -f backend/pom.xml test` passed 17 tests.
- `python -m unittest discover -s tools -p "test_experiment_runner.py"`: 5 runner tests passed.
- After the S1 fix, `mvn -f backend/pom.xml test`: 16 tests passed; the focused JVM_LOCAL regression test passed.
- Latest Python validation (2026-12-05): `python -m unittest discover -s tools` passed 19 tests; `python -m unittest discover -s selector/tests` passed 5 tests.
- `k6 inspect tools/k6_arrival.js`: workload configuration parsed successfully.
- Dry-runs planned E1/E2/E3/E4/TRAIN counts of 320/125/120/100/150 (815 total). With `--exclude-s6`, E1/E2/E3/E4 planned 280/100/100/90 runs. These are plans only; no full batch was started.
- Docker Compose built and restarted all three API instances; nginx health returned HTTP 200 after normal application startup.
- Real short k6 smoke, saved in `results/E1/summary.csv` and `results/E1/20261205T133337Z-aed723e9/`: S4/CONSTRAINT, index on, 3 API instances, 2 arrivals/second, 10 seats, uniform selection, 5-second steady period. It completed with 10 successful reservations, 94 HTTP 409s, 0 HTTP 5xx, 0 timeouts, 0.397745 successful reservations/second, successful-hold p50/p95/p99 20.02155/26.1024/26.29032 ms, rejected-hold p50/p95/p99 14.7304/18.370025/25.010314 ms, FCFS fidelity 1.0, 30 auditor records with 0 violations, and 0 expired orphan holds.
- The first 100-arrivals/second attempt, saved under `results/E1/20261205T140820Z-6c506687/`, was a load-model mismatch, not V4 acceptance: S4/CONSTRAINT, index on, one API instance, 1000 seats, uniform selection; 837 successes, 1990 x 409, 1 x 5xx, 23 counted timeouts, and 158 dropped iterations. The 500 was tagged to `release`; API logs showed duplicate-key errors, but causality is unconfirmed.
- Diagnostic rerun with failure details, saved under `results/E1/20261205T141346Z-85c4443d/`: 897 successes, 2605 x 409, 0 x 5xx, 5 counted timeouts, 157 dropped iterations, FCFS fidelity 0.976978, 35 auditor records with 0 violations, and 0 expired orphan holds. The k6 stderr contains 1230 status-0 transport errors, including 1225 `EOF` failures. The `request_timeouts` metric only counts errors whose text contains “timeout”, so it omits EOFs. The original release 500 did not recur; existing app logs do not establish its cause. The API container remained running without restart/OOM and no matching nginx error line was found.
- Corrected V4 smoke, saved under `results/E1/20261205T141818Z-912d90a8/`: S4/CONSTRAINT, index on, one API instance, 100 concurrent VUs, 1000 seats, uniform selection, 10-second ramp/steady/ramp-down. It completed with 955 successful reservations, 4063 x 409, 0 x 5xx, 0 timeouts, 31.721251 successful reservations/second, FCFS fidelity 0.995249, 35 auditor records with 0 violations, and 0 expired orphan holds. All k6 checks passed. This is a smoke, not a paper result.
- V4 pilot: 80 randomized conditions completed across S0/S1, one/three instances, uniform/Zipf, 10 repeats each; 100 VUs, 1000 seats, index off, and 10-second ramp/1-second steady/10-second ramp-down. S0 oversold 9/10 and 8/10 runs at one instance, and 8/10 and 10/10 at three instances (35/40, 87.5%). S1 oversold 0/10 for both one-instance skews and 3/10 for both three-instance skews (0/20 with one instance; 6/20 with three). The expected pilot pattern was observed. Each completed run had 30 auditor records; 41/80 had violations, with 0 expired orphan holds. The 80-row CSV matches the 26-column schema and has no blank fields. Five HTTP 5xx responses occurred in five S0 runs and 12 timeouts occurred; these remain explicit pilot findings.
- One setup attempt failed before load during a profile health check (`Remote end closed connection without response`), for S0/one-instance/uniform/seed 2029. Its evidence is retained at `results/V4-PILOT/20261205T145057Z-fc2e09a7/`; the same condition was rerun successfully at `results/V4-PILOT/20261205T160148Z-7aca22cd/`. Thus there are 81 preserved run directories: 80 completed and one setup failure/retry record. The worktree was dirty at HEAD `4a0c63e2acf9923f2e60abc3fd91dbf6c465a39`; do not present these pilot measurements as clean, reproducible paper results.
- The smoke manifest records base commit `4a0c63e2acf9923f2e60abc3fd91dbf6c465a39f` and `git_dirty: true`; this is not a clean reproducible experiment commit and the smoke values are not paper findings.
- `python --version`: Python 3.13.14 available.
- `python -m py_compile tools/independent_auditor.py`: auditor syntax passed.
- `python tools/analyze_results.py --input results/fixtures/synthetic_summary.csv --output-dir results/fixtures/analysis-smoke`: fixture-only CLI smoke produced CSV reports and plots; outputs are synthetic and not paper results.
- `python -m unittest discover -s tools -p "test_analyze_results.py"`: 4 focused analyzer tests passed, including runner-CSV ingestion and failure-rate calculation.
- `python tools/analyze_results.py --input results/V4-PILOT/summary.csv --output-dir results/V4-PILOT/analysis`: analyzed all 80 completed pilot rows as `experimental`; produced 24 summary-statistic rows, 12 pairwise-test rows, 24 regret rows, and three PNG plots. Unexpected-failure rate excludes expected HTTP 409s using each run's k6 summary. This is diagnostic pilot analysis, not paper-ready evidence.
- V5 fault checks F1-F4 each completed with 60 periodic-auditor records, zero reported violations, and zero orphaned holds. F1's forced payment failure returned HTTP 402; F2 released the expired hold in 0.45 s; F3 recovered Redis/API in 0.97 s; F4 returned API health 15.62 s after restart.
- V6 live selector check: P1 published an OPTIMISTIC decision; after stopping the selector, the API confirmed fallback to CONSTRAINT/S4 in 2.045 s. Evidence is in `results/V6/run.json`.
- `python -m pip install -r tools/requirements.txt`: psycopg 3.3.9 and binary installed.
- `docker --version`: Docker 29.5.2 available.
- `docker compose up -d postgres redis`: PostgreSQL 16 and Redis 7 started and both reported healthy.
- `mvn -f backend/pom.xml spring-boot:run` with `EXPERIMENT_MODE=true`: backend started on port 8080 with PostgreSQL and Redis.
- `POST /api/admin/reset?seats=10&seed=123`: reset returned available=10, locked=0, booked=0, total=10.
- `POST /api/admin/experiment/index?enabled=false`: index policy endpoint returned disabled.
- Two `NAIVE` reservations on seat 921: both returned HTTP 201.
- Final-only auditor: reported 1 violation for show 1/seat 921 with booking IDs 15 and 16.
- After reset and index re-enable, first `CONSTRAINT` reservation on seat 931 returned 201 and the second returned 409.
- Final-only auditor after the S4 smoke: reported 0 violations.
- S0 sequential smoke: first NAIVE reservation returned 201 and the second returned 409.
- S0 race smoke repeated 20 times with the index off: every repeat had more than one success; success counts ranged from 8 to 10.
- PESSIMISTIC, OPTIMISTIC, CONSTRAINT, and REDIS each produced exactly 1 x 201 and 49 x 409 in 50-thread index-on smoke; final auditor reported 0 violations.
- Periodic auditor: 60 JSONL lines in 60 seconds; 0 lines had violations.
- Live unsafe-strategy gate outside experiment mode: NAIVE, JVM_LOCAL, and REDIS_NO_BACKSTOP all returned HTTP 400.
- Clean rerun 1000-seat reset: 1000 seats in 137.053 ms.
- Clean rerun 10000-seat reset: 10000 seats in 185.735 ms.
- Corrected 3-digit LPAD seat formatting to 5 digits to prevent 1000/10000 seat collisions.
- V1 passed after rebuilding: one-instance API1/nginx and three-instance API1/API2/API3/nginx health checks succeeded.
- H7 passed 60/60 index-off contests: S1/S2/S3, 20 repeats each, 50 simultaneous same-seat requests, exactly 1 x 201 and 49 x 409 per contest, and 0 auditor violations. The initial S1 defect was fixed by checking DB seat status after the JVM-local lock; the sequential regression test confirms a second request returns 409.
- H8 passed: the periodic auditor detected a violation during the real S0/NAIVE race within 1.031 seconds; result was 4 x 201 and 46 x 409.
- The V3 dry-run count gate now passes. E4 is ten policy conditions x ten repetitions; training is 150 randomized-switching runs, with fixed-strategy E2 sweeps retained as the other training source.
- E4 defaults in the plan: 3 API instances, Zipf exponent 1.0, phase users 10/100/300/100/10, hot-set shift enabled, index on, and unique held-out evaluation seeds. Training defaults to levels 100/500/1000 x Zipf exponents 0.5/1.5 x 25 repetitions; levels 2500/5000 and exponent 1.0 are held out. These are configurable decisions, not values reported by the paper.
- Actual E4 and TRAIN executions are intentionally blocked by the runner until selector policy execution, the seeded five-phase workload, and persisted training/evaluation splits are integrated. The paper requires P2a Ridge, P2b Random Forest, and P2c XGBoost; current code has different/incomplete assignments.

## 3. REMAINING LIMITATIONS AND UNVERIFIED ITEMS

- V5's standalone F1-F4 checks, V6 selector fallback, and V7 analysis of the V4 pilot CSV are verified. These checks do not constitute full E3 fault-matrix orchestration, full M7/E4 validation, or paper-result analysis.
- Full E1-E4 and training experiments have not been run. In particular, E4/Train planning is verified, but their execution is explicitly guarded until the workload/policy/training integration gaps are closed. S6 is not implemented and E3 F1-F4 injection is not connected to the runner.
- The H8 race intentionally left four active claims on seat 71151 with the unique index disabled; after user authorization, the V4 run reset the database. The H8 JSONL evidence remains under `results/V2/`.
- The basic V6 selector decision, telemetry, and stale-selector fallback path are verified. Full M7/E4 policy behavior, the paper's P2 model assignments, five-phase E4 k6 trace, and offline hindsight-oracle output on captured load data remain unverified; see `docs/PROGRESS.md`.
- The five E2 load values must be confirmed against the final paper table before a research batch.
- The V4 pilot matched the expected S0/S1 oversell pattern but recorded five HTTP 5xx responses, 12 timeouts, and one setup health-probe failure that was rerun. The earlier 100-arrivals/s diagnostic's release 500 remains unexplained. Do not treat these pilot/smoke runs as clean reliability or paper results.
- Smoke verified server-arrival collection and FCFS calculation only for one low-load S4 run; it does not establish E4 performance or general FCFS behavior.
- M9 remains unimplemented or unverified.
- M8 has been run on the V4 pilot CSV, but not on a complete paper experiment dataset. Pilot analysis is exploratory; correctness and performance conclusions for the paper remain unverified.
- The S5-nb implementation has Redis locking but no JPA/DB state backstop; no real cross-instance smoke was run.
- Every 1000/10000-seat and 100-5000-user paper configuration was not benchmarked.

## 4. REMAINING WORK AND COMPLETION PLAN

The safest way to finish is to close specification and implementation gaps first, then run a small validation, then launch the frozen experiment matrix. Do not start a full batch while a correctness or data-integrity gate is failing.

1. **Resolve the pilot anomalies.** Inspect the preserved V4 run logs and k6 summaries for the five HTTP 5xx responses and 12 timeouts, and the separate failed profile health check. The failed setup attempt and exact-condition retry are already retained. Investigate the earlier release HTTP 500/EOF diagnostic separately; its cause is not established. Do not delete, edit, or silently omit these observations.
2. **Confirm paper-specific inputs.** Check the paper for the exact five E2 arrival rates, S6 behavior, P2a/P2b/P2c model definitions and features, E4 phase/workload parameters, and training/evaluation split rules. Current E2 defaults (100, 500, 1000, 2500, 5000 arrivals/second) and training split values are implementation interpretations, not confirmed paper values. If the paper is not in the repository, provide the relevant pages or exact specifications before those details are implemented.
3. **Close implementation blockers.** Implement the paper's P2a Ridge, P2b Random Forest, and P2c XGBoost policies; connect the selector to the seeded five-phase shifting-hot-set workload; persist and validate disjoint training/evaluation splits; implement S6; and connect safe, timed F1-F4 injection to the E3 runner. Keep the existing standalone V5 fault results separate from claims about full E3 orchestration.
4. **Re-run acceptance gates.** Run backend and Python tests, V1 health checks, H7/H8, E4 server-side FCFS checks, selector-stop fallback, and E1-E4/TRAIN dry-runs. Require complete summary rows and expected auditor outcomes before proceeding.
5. **Pilot the final configuration on the intended machine.** Record CPU, RAM, OS/build, Java, Maven, PostgreSQL, Redis, Docker, k6, Python, and dependency versions. Time representative runs and estimate total runtime before committing to the full batch.
6. **Choose and execute the experiment schedule.** The current full plan is E1/E2/E3/E4/TRAIN = 320/125/120/100/150 runs. A previously requested reduced schedule was E1/E2/E3 = 160/75/72 and E4 = 50+80 runs; the meaning and runner mapping for the two E4 groups must be confirmed. This is not the same as the current `--exclude-s6` dry-run plan (280/100/100/90). Randomize run order, preserve every crash and rerun, and do not replace failed data.
7. **Freeze and analyze the data.** From a clean source commit, retain all raw CSVs/auditor logs/manifests, record the environment, archive `results/`, create a checksum and git tag, then run the analyzer on the complete dataset. Verify table values against raw output before writing paper claims.

### Work I can do in this repository

- Implement the missing selector/model, S6, and E3 runner integrations once the paper-specific specifications are confirmed.
- Add focused tests and run the acceptance gates and dry-runs; investigate and document the preserved V4 failure evidence.
- Run the configured experiment batches and analysis when the intended machine, schedule, and run time are agreed. I cannot infer missing paper parameters or manufacture results for unrun conditions.
- Help create the environment manifest, archive, checksum, and tag after the source and results are frozen. The current dirty worktree should not be represented as the reproducible experiment commit.

## 5. DIFFERENCES FROM THE PAPER

- Java version is 17, not Java 21.
- Existing state names are `LOCKED`/`BOOKED`, while the paper may describe held/confirmed states.
- The UI is an existing vanilla JavaScript static UI plus the React/Vite frontend, not a React-only implementation.
- S5 uses Redisson plus PostgreSQL/JPA backstop.
- Full paper execution is not yet possible: S6 and E3 fault orchestration are outstanding; M7 is only partially verified through the V6 live check, and M9 still needs verification.

## 6. DECISIONS AND OPEN QUESTIONS

- Unique-index disabling is permitted only when `EXPERIMENT_MODE=true`; the index is enabled by migration/default behavior otherwise.
- Seed values are accepted and stored in `experiment_config`; M4 uses seeded uniform/Zipf seat selection.
- S1 serializes only within one JVM; cross-instance overselling requires the M3 multi-instance deployment to demonstrate the expected behavior.
- S5-nb uses Redis locks and the direct NAIVE-style JDBC state update without JPA optimistic/version checks.
- E4 has ten conditions x ten repetitions: fixed P0 baselines S2/S3/S4/S5/S6, then P1, P2a, P2b, P2c, and P3. RANDOM is training-only, not an E4 evaluation condition.
- E4 defaults: 3 API instances; Zipf exponent 1.0; hot set shifts in the hot-seat-shift phase; phase virtual users 10/100/300/100/10; unique index on. All are configurable because the paper does not specify those values.
- Training defaults: randomized switching at 100/500/1000 load levels, Zipf exponents 0.5/1.5, 25 repetitions per combination (150 runs). E2 levels 2500/5000 and E4 Zipf exponent 1.0 are held out by default. These split values are implementation decisions, not paper-specified results.
- E4 workload seeds use a reserved range beginning at 1,000,000,000; training seeds use the ordinary batch seed range. The runner verifies disjoint planned seeds, but execution and persisted split validation are still pending.
- S0/S1 unsafe strategies and S5-nb are restricted to `EXPERIMENT_MODE=true`.
- The student must decide the final paper wording for Java/UI/state-name differences before submission.
