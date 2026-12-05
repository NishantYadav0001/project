# ASAS Final Report

## 1. COMPLETED

- M1 experiment foundations: configurable seat count, hold TTL, sweeper interval, payment range/failure rate, reset with seats/seed, experiment-only index policy, and independent auditor.
- M2 missing strategies: S0 NAIVE, S1 JVM_LOCAL, S4 CONSTRAINT, and S5-nb REDIS_NO_BACKSTOP registered behind `X-Lock-Strategy`; focused 50-thread local-lock tests added.
- Hardening H1-H6: S0 sequential/race behavior, index-on 50-thread contention, 60-second periodic auditor, unsafe-strategy gate, 1000/10000-seat reset, and S5/S5-nb comparability.

## 2. VERIFIED

- `git --no-pager status --short`: showed only pre-existing README/static/frontend changes plus new milestone files before milestone commits.
- `mvn -f backend/pom.xml test`: baseline 11 tests passed before edits.
- `mvn -f backend/pom.xml test`: 13 tests passed after M1/M2 changes.
- `mvn -f backend/pom.xml test`: 15 tests passed after hardening changes.
- `mvn -f backend/pom.xml -Dtest=MissingSeatLockStrategiesTest test`: 2 focused missing-strategy tests passed.
- `python --version`: Python 3.13.14 available.
- `python -m py_compile tools/independent_auditor.py`: auditor syntax passed.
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

## 3. WRITTEN BUT NOT VERIFIED

- Docker Compose multi-instance and nginx deployment remain outside M1/M2.
- Full k6 load experiments, Zipf distributions, fault injection, ASAS, M8 analysis, and M9 remain unimplemented.
- The S5-nb implementation has Redis locking but no JPA/DB state backstop; no real cross-instance smoke was run.
- Every 1000/10000-seat and 100-5000-user paper configuration was not benchmarked.

## 4. LEFT FOR YOU TO DO

1. Start Docker Desktop and run `docker compose up -d postgres redis`; correct result: both services become healthy. Estimated time: 5 minutes.
2. Run `mvn -f backend/pom.xml test`; correct result: all tests pass. Estimated time: 2 minutes.
3. Start the backend with `EXPERIMENT_MODE=true mvn -f backend/pom.xml spring-boot:run`; correct result: Tomcat starts on port 8080. Estimated time: 2 minutes.
4. Run the M3-M9 implementation milestones in order using `docs/PROGRESS.md` as the milestone checklist. Estimated time: several work sessions.
5. Run full E1-E4 experiments only on your own machine: use the commands and scripts to be added in M4/M7, retain raw results, and never substitute this smoke data for paper results.
6. Record CPU model/count, RAM, OS/build, Java, Maven, PostgreSQL, Redis, Docker, k6, Python, and library versions for every machine. Estimated time: 30 minutes.
7. Test the repository from a clean clone and publish the repository link. Estimated time: 30-60 minutes.
8. Compare the implementation against the paper text and confirm the strategies, names, hold TTL, sampling, metrics, and experiment matrices match. Estimated time: 2-4 hours.

## 5. DIFFERENCES FROM THE PAPER

- Java version is 17, not Java 21.
- Existing state names are `LOCKED`/`BOOKED`, while the paper may describe held/confirmed states.
- The UI is an existing vanilla JavaScript static UI plus the React/Vite frontend, not a React-only implementation.
- S5 uses Redisson plus PostgreSQL/JPA backstop.
- The paper's full ASAS and experiment harness are not yet implemented in this M1/M2 scope.

## 6. DECISIONS AND OPEN QUESTIONS

- Unique-index disabling is permitted only when `EXPERIMENT_MODE=true`; the index is enabled by migration/default behavior otherwise.
- Seed values are accepted and stored in `experiment_config`, while workload popularity selection remains for M4.
- S1 serializes only within one JVM; cross-instance overselling requires the M3 multi-instance deployment to demonstrate the expected behavior.
- S5-nb uses Redis locks and the direct NAIVE-style JDBC state update without JPA optimistic/version checks.
- The student must decide whether S0/S1 should remain exposed in normal deployments or be restricted to experiment mode.
- The student must decide the final paper wording for Java/UI/state-name differences before submission.
