#!/usr/bin/env python3
"""Randomize and run the paper matrices and validation pilot."""

import argparse
import csv
import datetime as dt
import json
import os
import random
import shutil
import subprocess
import sys
import time
import uuid
from collections import defaultdict
from http.client import HTTPException
from pathlib import Path
from typing import Any
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen


ROOT = Path(__file__).resolve().parents[1]
K6_SCRIPT = ROOT / "tools" / "k6_arrival.js"
AUDITOR_SCRIPT = ROOT / "tools" / "independent_auditor.py"
RESULTS = ROOT / "results"
STRATEGY_CODES = {
    "S0": "NAIVE",
    "S1": "JVM_LOCAL",
    "S2": "PESSIMISTIC",
    "S3": "OPTIMISTIC",
    "S4": "CONSTRAINT",
    "S5": "REDIS",
    "S5-NB": "REDIS_NO_BACKSTOP",
    "S6": "QUEUE_SERIALIZED",
}
SUMMARY_COLUMNS = (
    "run_id",
    "exp",
    "strategy",
    "policy",
    "seed",
    "users",
    "venue_size",
    "skew",
    "instances",
    "fault",
    "violations",
    "throughput",
    "hold_p50",
    "hold_p95",
    "hold_p99",
    "rejected_p50",
    "rejected_p95",
    "rejected_p99",
    "count_409",
    "count_5xx",
    "timeouts",
    "fcfs_fidelity",
    "recovery_time",
    "orphaned_holds",
    "git_commit",
    "start_time",
)
E2_LOAD_LEVELS = (100, 500, 1000, 2500, 5000)
E4_PHASES = ("warm-up", "ramp", "flash-spike", "hot-seat-shift", "decay")
E4_PHASE_USERS = (10, 100, 300, 100, 10)
E4_HELD_OUT_SEED_OFFSET = 1_000_000_000
TRAINING_LOAD_LEVELS = (100, 500, 1000)
TRAINING_ZIPF_EXPONENTS = (0.5, 1.5)
PAPER_REPETITIONS = {
    "E1": 10,
    "E2": 5,
    "E3": 5,
    "E4": 10,
    "TRAIN": 25,
    "V4-PILOT": 10,
}


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Randomize, reset, and run the paper matrices and validation pilot."
    )
    parser.add_argument(
        "--exp",
        required=True,
        choices=("E1", "E2", "E3", "E4", "TRAIN", "V4-PILOT"),
    )
    parser.add_argument("--strategy", help="Run only this strategy or policy condition")
    parser.add_argument("--policy", choices=("index-on", "index-off"))
    parser.add_argument("--seed", type=int, default=2026)
    parser.add_argument(
        "--load-model",
        choices=("arrival-rate", "vus"),
        default="arrival-rate",
        help="Use an open arrival-rate model or a ramping concurrent-VU model",
    )
    parser.add_argument(
        "--users",
        type=int,
        default=1000,
        help="Target arrivals/second; E2 uses its five fixed load levels unless overridden",
    )
    parser.add_argument("--load-levels", help="Comma-separated E2 arrival rates")
    parser.add_argument(
        "--training-load-levels",
        default=",".join(str(level) for level in TRAINING_LOAD_LEVELS),
        help="Training-only load levels; remaining E2 levels are reserved for evaluation",
    )
    parser.add_argument(
        "--training-zipf-exponents",
        default=",".join(str(value) for value in TRAINING_ZIPF_EXPONENTS),
        help="Comma-separated Zipf exponents used only for training",
    )
    parser.add_argument("--zipf-exponent", type=float, default=1.0)
    parser.add_argument(
        "--e4-phase-users",
        default=",".join(str(users) for users in E4_PHASE_USERS),
        help="Five comma-separated virtual-user counts, one per E4 phase",
    )
    parser.add_argument("--venue-size", type=int, default=1000)
    parser.add_argument("--skew", choices=("uniform", "zipf"))
    parser.add_argument("--instances", type=int, choices=(1, 3))
    parser.add_argument("--fault", choices=("none", "F1", "F2", "F3", "F4"))
    parser.add_argument(
        "--exclude-s6",
        action="store_true",
        help="Plan the reduced matrices when S6 is not implemented",
    )
    parser.add_argument(
        "--reps",
        type=int,
        help="Override fixed paper repetitions (10 for E1, 5 for E2/E3)",
    )
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--selector-url", default="http://localhost:8090")
    parser.add_argument("--request-timeout", default="10s")
    parser.add_argument("--hold-seconds", type=int, default=60)
    parser.add_argument("--max-retries", type=int, default=2)
    parser.add_argument("--pay-rate", type=float, default=1.0)
    parser.add_argument("--dry-run", action="store_true")
    return parser.parse_args()


def _strategy_code(value: str) -> str:
    normalized = value.strip().upper().replace("_", "-")
    for code, enum_name in STRATEGY_CODES.items():
        enum_normalized = enum_name.replace("_", "-") if enum_name else None
        if normalized in (code, code.replace("-", ""), enum_normalized):
            return code
    raise ValueError(f"Unsupported strategy: {value}")


def experiment_matrix(exp: str, args: argparse.Namespace) -> list[dict[str, Any]]:
    strategies = tuple(
        strategy
        for strategy in STRATEGY_CODES
        if not args.exclude_s6 or strategy != "S6"
    )
    if exp == "E1":
        return [
            {
                "strategy": strategy,
                "lock_strategy": strategy,
                "policy": "index-on",
                "skew": skew,
                "instances": instances,
                "users": args.users,
                "load_model": args.load_model,
                "fault": "none",
            }
            for strategy in strategies
            for instances in (1, 3)
            for skew in ("uniform", "zipf")
        ]
    if exp == "V4-PILOT":
        return [
            {
                "strategy": strategy,
                "lock_strategy": strategy,
                "policy": "index-off",
                "skew": skew,
                "instances": instances,
                "users": args.users,
                "load_model": "vus",
                "fault": "none",
            }
            for strategy in ("S0", "S1")
            for instances in (1, 3)
            for skew in ("uniform", "zipf")
        ]
    if exp == "E2":
        load_levels = (
            tuple(int(value.strip()) for value in args.load_levels.split(","))
            if args.load_levels
            else E2_LOAD_LEVELS
        )
        return [
            {
                "strategy": strategy,
                "lock_strategy": strategy,
                "policy": "index-on",
                "skew": "zipf",
                "instances": 3,
                "users": users,
                "load_model": "arrival-rate",
                "fault": "none",
            }
            for strategy in ("S2", "S3", "S4", "S5", "S6")
            if strategy in strategies
            for users in load_levels
        ]
    if exp == "E3":
        return [
            {
                "strategy": strategy,
                "lock_strategy": strategy,
                "policy": "index-on",
                "skew": "zipf",
                "instances": 3,
                "users": args.users,
                "load_model": "arrival-rate",
                "fault": fault,
            }
            for strategy in ("S2", "S3", "S4", "S5", "S6", "S5-NB")
            if strategy in strategies
            for fault in ("F1", "F2", "F3", "F4")
        ]
    if exp == "E4":
        conditions = [
            {
                "strategy": f"P0-{strategy}",
                "lock_strategy": strategy,
                "selector_policy": "P0",
            }
            for strategy in ("S2", "S3", "S4", "S5", "S6")
            if strategy in strategies
        ]
        conditions.extend(
            {
                "strategy": policy,
                "lock_strategy": None,
                "selector_policy": policy,
            }
            for policy in ("P1", "P2A", "P2B", "P2C", "P3")
        )
        try:
            phase_users = tuple(int(value.strip()) for value in args.e4_phase_users.split(","))
        except ValueError as error:
            raise ValueError("--e4-phase-users must contain five positive integers") from error
        if len(phase_users) != len(E4_PHASES) or any(value < 1 for value in phase_users):
            raise ValueError("--e4-phase-users must contain five positive integers")
        return [
            {
                **condition,
                "policy": "index-on",
                "skew": args.skew or "zipf",
                "zipf_exponent": args.zipf_exponent,
                "load_model": "five-phase",
                "instances": args.instances or 3,
                "users": max(phase_users),
                "phase_users": phase_users,
                "phases": E4_PHASES,
                "hot_set_shift": True,
                "fault": "none",
                "seed_split": "held-out",
            }
            for condition in conditions
        ]

    try:
        training_load_levels = tuple(
            int(value.strip()) for value in args.training_load_levels.split(",")
        )
        training_exponents = tuple(
            float(value.strip()) for value in args.training_zipf_exponents.split(",")
        )
    except ValueError as error:
        raise ValueError(
            "Training load levels and Zipf exponents must be comma-separated numbers"
        ) from error
    if (
        not training_load_levels
        or any(level < 1 for level in training_load_levels)
        or not training_exponents
        or any(value <= 0 for value in training_exponents)
    ):
        raise ValueError(
            "Training load levels and Zipf exponents must contain positive values"
        )
    return [
        {
            "strategy": "RANDOM",
            "lock_strategy": None,
            "selector_policy": "RANDOM",
            "policy": "index-on",
            "skew": "zipf",
            "zipf_exponent": exponent,
            "load_model": "arrival-rate",
            "instances": args.instances or 3,
            "users": users,
            "fault": "none",
            "seed_split": "training",
        }
        for users in training_load_levels
        for exponent in training_exponents
    ]


def planned_runs(args: argparse.Namespace) -> list[dict[str, Any]]:
    variants = experiment_matrix(args.exp, args)
    if args.strategy:
        selected = args.strategy.strip().upper().replace("_", "-")
        if args.exp in ("E4", "TRAIN"):
            variants = [
                item
                for item in variants
                if selected
                in {
                    item["strategy"].upper(),
                    (item.get("lock_strategy") or "").upper(),
                    (item.get("selector_policy") or "").upper(),
                }
            ]
        else:
            selected_strategy = _strategy_code(args.strategy)
            variants = [item for item in variants if item["strategy"] == selected_strategy]
    if args.policy:
        for variant in variants:
            variant["policy"] = args.policy
    if args.skew:
        variants = [item for item in variants if item["skew"] == args.skew]
    if args.instances:
        variants = [item for item in variants if item["instances"] == args.instances]
    if args.fault:
        selected_fault = "none" if args.fault.lower() == "none" else args.fault
        variants = [item for item in variants if item["fault"] == selected_fault]

    repetitions = args.reps or PAPER_REPETITIONS[args.exp]
    runs = []
    for repetition in range(repetitions):
        for variant_index, variant in enumerate(variants):
            if args.exp == "E4":
                workload_seed = (
                    E4_HELD_OUT_SEED_OFFSET
                    + args.seed
                    + repetition * len(variants)
                    + variant_index
                )
            elif args.exp == "TRAIN":
                workload_seed = args.seed + repetition * len(variants) + variant_index
            else:
                workload_seed = args.seed + repetition
            runs.append(
                {
                    **variant,
                    "exp": args.exp,
                    "seed": workload_seed,
                    "venue_size": args.venue_size,
                    "repetition": repetition + 1,
                }
            )
    random.Random(args.seed).shuffle(runs)
    return runs


def request_json(base_url: str, method: str, path: str) -> tuple[int, Any]:
    request = Request(f"{base_url.rstrip('/')}{path}", method=method)
    try:
        with urlopen(request, timeout=20) as response:
            payload = response.read()
            return response.status, json.loads(payload) if payload else {}
    except HTTPError as error:
        payload = error.read().decode("utf-8", "replace")
        return error.code, payload
    except (URLError, HTTPException, OSError) as error:
        raise RuntimeError(f"API request failed: {error}") from error


def reset_and_seed(base_url: str, run: dict[str, Any]) -> None:
    query = urlencode({"seats": run["venue_size"], "seed": run["seed"]})
    status, body = request_json(base_url, "POST", f"/api/admin/reset?{query}")
    if status != 200:
        raise RuntimeError(f"reset returned HTTP {status}: {body}")

    enabled = str(run["policy"] == "index-on").lower()
    status, body = request_json(
        base_url,
        "POST",
        f"/api/admin/experiment/index?enabled={enabled}",
    )
    if status != 200:
        raise RuntimeError(f"index policy returned HTTP {status}: {body}")


def metric_value(summary: dict[str, Any], name: str, key: str) -> Any:
    metric = summary.get("metrics", {}).get(name, {})
    values = metric.get("values", metric)
    return values.get(key, "")


def metric_count(summary: dict[str, Any], name: str) -> int:
    value = metric_value(summary, name, "count")
    return int(value) if value != "" else 0


def percentile(summary: dict[str, Any], metric: str, percentile_name: str) -> Any:
    key = "med" if percentile_name == "50" else f"p({percentile_name})"
    return metric_value(summary, metric, key)


def auditor_violations(path: Path) -> int:
    if not path.exists():
        raise RuntimeError("Independent auditor produced no JSONL output")
    maximum = 0
    with path.open(encoding="utf-8") as records:
        for line_number, line in enumerate(records, 1):
            try:
                record = json.loads(line)
                maximum = max(maximum, int(record["violation_count"]))
            except (json.JSONDecodeError, KeyError, TypeError, ValueError) as error:
                raise RuntimeError(
                    f"Invalid auditor record on line {line_number}: {error}"
                ) from error
    return maximum


def fcfs_fidelity(path: Path) -> float | str:
    attempts: dict[str, list[tuple[float, str]]] = defaultdict(list)
    if not path.exists():
        return ""
    with path.open(encoding="utf-8") as records:
        for line in records:
            try:
                point = json.loads(line)
            except json.JSONDecodeError:
                continue
            if point.get("metric") != "fcfs_server_arrival_nanos":
                continue
            data = point.get("data", {})
            tags = data.get("tags", {})
            seat_id = tags.get("seat_id")
            outcome = tags.get("outcome")
            value = data.get("value")
            if seat_id is not None and outcome is not None and isinstance(value, (int, float)):
                attempts[str(seat_id)].append((float(value), str(outcome)))

    comparable = []
    for seat_attempts in attempts.values():
        if len(seat_attempts) < 2:
            continue
        first_arrival = min(seat_attempts, key=lambda attempt: attempt[0])
        successful = [attempt for attempt in seat_attempts if attempt[1] == "201"]
        if successful:
            first_success = min(successful, key=lambda attempt: attempt[0])
            comparable.append(first_success[0] == first_arrival[0])
    if not comparable:
        return ""
    return round(sum(comparable) / len(comparable), 6)


def git_revision() -> tuple[str, bool]:
    result = subprocess.run(
        ["git", "rev-parse", "HEAD"],
        cwd=ROOT,
        check=False,
        capture_output=True,
        text=True,
    )
    if result.returncode:
        raise RuntimeError(f"Could not identify git commit: {result.stderr.strip()}")
    dirty_result = subprocess.run(
        ["git", "status", "--porcelain"],
        cwd=ROOT,
        check=False,
        capture_output=True,
        text=True,
    )
    if dirty_result.returncode:
        raise RuntimeError(f"Could not inspect git worktree: {dirty_result.stderr.strip()}")
    return result.stdout.strip(), bool(dirty_result.stdout.strip())


def orphaned_hold_count() -> int:
    query = (
        "SELECT COUNT(*) FROM seats "
        "WHERE status = 'LOCKED' AND hold_expires_at <= CURRENT_TIMESTAMP;"
    )
    result = subprocess.run(
        [
            "docker",
            "compose",
            "exec",
            "-T",
            "postgres",
            "psql",
            "-U",
            "ticket_app",
            "-d",
            "ticketing",
            "-Atc",
            query,
        ],
        cwd=ROOT,
        check=False,
        capture_output=True,
        text=True,
        timeout=20,
    )
    if result.returncode:
        raise RuntimeError(f"Could not query expired orphan holds: {result.stderr.strip()}")
    try:
        return int(result.stdout.strip())
    except ValueError as error:
        raise RuntimeError(f"Invalid orphan-hold query result: {result.stdout!r}") from error


def summarize(
    summary_path: Path,
    k6_output_path: Path,
    run: dict[str, Any],
    run_id: str,
    start_time: str,
    duration_s: float,
    violations: int,
    orphaned_holds: int,
    commit: str,
    recovery_time: float | str = "n/a",
) -> dict[str, Any]:
    summary = json.loads(summary_path.read_text(encoding="utf-8"))
    successes = metric_count(summary, "successful_reservations")
    measured_throughput = metric_value(
        summary, "successful_reservations", "rate"
    )
    if measured_throughput == "" and duration_s > 0:
        measured_throughput = successes / duration_s
    row: dict[str, Any] = {
        "run_id": run_id,
        "exp": run["exp"],
        "strategy": run["strategy"],
        "policy": run["policy"],
        "seed": run["seed"],
        "users": run["users"],
        "venue_size": run["venue_size"],
        "skew": run["skew"],
        "instances": run["instances"],
        "fault": run["fault"],
        "violations": violations,
        "throughput": round(measured_throughput, 6)
        if measured_throughput != ""
        else "",
        "hold_p50": percentile(summary, "successful_hold_latency", "50"),
        "hold_p95": percentile(summary, "successful_hold_latency", "95"),
        "hold_p99": percentile(summary, "successful_hold_latency", "99"),
        "rejected_p50": percentile(summary, "rejected_hold_latency", "50"),
        "rejected_p95": percentile(summary, "rejected_hold_latency", "95"),
        "rejected_p99": percentile(summary, "rejected_hold_latency", "99"),
        "count_409": metric_count(summary, "http_409"),
        "count_5xx": metric_count(summary, "http_5xx"),
        "timeouts": metric_count(summary, "request_timeouts"),
        "fcfs_fidelity": fcfs_fidelity(k6_output_path),
        "recovery_time": recovery_time,
        "orphaned_holds": orphaned_holds,
        "git_commit": commit,
        "start_time": start_time,
    }
    if tuple(row) != SUMMARY_COLUMNS:
        raise RuntimeError("Summary row columns do not match the paper schema")
    return row


def append_summary(exp_dir: Path, row: dict[str, Any]) -> None:
    path = exp_dir / "summary.csv"
    needs_header = not path.exists() or path.stat().st_size == 0
    if not needs_header:
        with path.open(encoding="utf-8", newline="") as existing:
            header = next(csv.reader(existing), [])
        if tuple(header) != SUMMARY_COLUMNS:
            raise RuntimeError(
                f"Existing {path} has a different schema; refusing to append mixed rows"
            )
    with path.open("a", encoding="utf-8", newline="") as output:
        writer = csv.DictWriter(output, fieldnames=SUMMARY_COLUMNS)
        if needs_header:
            writer.writeheader()
        writer.writerow(row)


def run_auditor(run_dir: Path, duration: float) -> tuple[subprocess.Popen[bytes], Any]:
    output_path = run_dir / "auditor.jsonl"
    log = (run_dir / "auditor.log").open("wb")
    process = subprocess.Popen(
        [
            sys.executable,
            str(AUDITOR_SCRIPT),
            "--interval",
            "1",
            "--duration",
            str(duration),
            "--output",
            str(output_path),
        ],
        cwd=ROOT,
        stdout=subprocess.DEVNULL,
        stderr=log,
    )
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        if output_path.exists() and output_path.stat().st_size:
            return process, log
        if process.poll() is not None:
            log.close()
            raise RuntimeError(f"Independent auditor exited early; see {run_dir / 'auditor.log'}")
        time.sleep(0.1)
    process.terminate()
    process.wait(timeout=5)
    log.close()
    raise RuntimeError("Independent auditor did not start writing records within 15 seconds")


def check_running_instances(requested: int) -> None:
    result = subprocess.run(
        [
            "docker",
            "compose",
            "ps",
            "--services",
            "--filter",
            "status=running",
        ],
        cwd=ROOT,
        check=False,
        capture_output=True,
        text=True,
        timeout=20,
    )
    if result.returncode:
        raise RuntimeError(f"Could not inspect Compose services: {result.stderr.strip()}")
    active = {
        line.strip()
        for line in result.stdout.splitlines()
        if line.strip() in {"api1", "api2", "api3"}
    }
    if len(active) != requested:
        raise RuntimeError(
            f"Run requests {requested} API instance(s), but Compose has "
            f"{len(active)} active ({', '.join(sorted(active)) or 'none'})."
        )


def ensure_instance_profile(requested: int, base_url: str) -> None:
    if requested == 1:
        commands = (
            ["docker", "compose", "stop", "nginx-three", "api2", "api3"],
            ["docker", "compose", "up", "-d", "api1", "nginx"],
        )
    else:
        commands = (
            ["docker", "compose", "stop", "nginx"],
            [
                "docker",
                "compose",
                "--profile",
                "three",
                "up",
                "-d",
                "api1",
                "api2",
                "api3",
                "nginx-three",
            ],
        )

    for command in commands:
        result = subprocess.run(
            command,
            cwd=ROOT,
            check=False,
            capture_output=True,
            text=True,
            timeout=180,
        )
        if result.returncode:
            raise RuntimeError(
                f"Could not configure {requested}-instance Compose profile: "
                f"{result.stderr.strip()}"
            )

    deadline = time.monotonic() + 90
    last_result = "health endpoint has not responded"
    consecutive_ok = 0
    while time.monotonic() < deadline:
        try:
            status, body = request_json(base_url, "GET", "/health")
        except RuntimeError as error:
            consecutive_ok = 0
            last_result = str(error)
        else:
            if status == 200:
                consecutive_ok += 1
                if consecutive_ok >= 2:
                    return
            else:
                consecutive_ok = 0
            last_result = f"HTTP {status}: {body}"
        time.sleep(1)
    raise RuntimeError(
        f"{requested}-instance Compose profile did not become healthy within 90 "
        f"seconds; last result: {last_result}"
    )


def configure_selector_service(
    selector_policy: str,
    fixed_strategy: str,
    selector_url: str,
) -> None:
    env = os.environ.copy()
    env.update(
        {
            "SELECTOR_POLICY": selector_policy,
            "SELECTOR_FIXED_STRATEGY": fixed_strategy,
        }
    )
    result = subprocess.run(
        ["docker", "compose", "up", "-d", "--no-build", "selector"],
        cwd=ROOT,
        env=env,
        check=False,
        capture_output=True,
        text=True,
        timeout=90,
    )
    if result.returncode:
        raise RuntimeError(
            f"Could not configure selector for {selector_policy}: {result.stderr.strip()}"
        )
    deadline = time.monotonic() + 60
    last_error = "selector health has not responded"
    while time.monotonic() < deadline:
        try:
            status, body = request_json(selector_url, "GET", "/health")
        except RuntimeError as error:
            last_error = str(error)
        else:
            if status == 200:
                return
            last_error = f"HTTP {status}: {body}"
        time.sleep(0.5)
    raise RuntimeError(
        f"Selector service did not become healthy for {selector_policy}: {last_error}"
    )


def configure_api_fault_env(
    instances: int,
    base_url: str,
    hold_duration: str,
    sweeper_interval_ms: str,
) -> None:
    env = os.environ.copy()
    env.update(
        {
            "BOOKING_HOLD_DURATION": hold_duration,
            "BOOKING_SWEEPER_INTERVAL_MS": sweeper_interval_ms,
        }
    )
    services = ["api1"] if instances == 1 else ["api1", "api2", "api3"]
    command = ["docker", "compose"]
    if instances == 3:
        command.extend(["--profile", "three"])
    command.extend(["up", "-d", "--no-build", *services])
    result = subprocess.run(
        command,
        cwd=ROOT,
        env=env,
        check=False,
        capture_output=True,
        text=True,
        timeout=120,
    )
    if result.returncode:
        raise RuntimeError(f"Could not configure fault env on API: {result.stderr.strip()}")
    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        try:
            status, _ = request_json(base_url, "GET", "/health")
            if status == 200:
                return
        except RuntimeError:
            pass
        time.sleep(1)
    raise RuntimeError("API did not become healthy after fault-env reconfiguration")


def wait_for_redis_and_api_recovery(base_url: str, timeout_s: float = 90.0) -> float:
    started = time.monotonic()
    deadline = started + timeout_s
    while time.monotonic() < deadline:
        ping = subprocess.run(
            ["docker", "compose", "exec", "-T", "redis", "redis-cli", "ping"],
            cwd=ROOT,
            check=False,
            capture_output=True,
            text=True,
            timeout=5,
        )
        if ping.returncode == 0 and "PONG" in ping.stdout:
            try:
                status, _ = request_json(base_url, "GET", "/health")
                if status == 200:
                    return round(time.monotonic() - started, 3)
            except RuntimeError:
                pass
        time.sleep(0.5)
    raise RuntimeError("Redis/API did not recover within timeout")


def wait_for_api_recovery(base_url: str, timeout_s: float = 90.0) -> float:
    started = time.monotonic()
    deadline = started + timeout_s
    while time.monotonic() < deadline:
        try:
            status, _ = request_json(base_url, "GET", "/health")
            if status == 200:
                return round(time.monotonic() - started, 3)
        except RuntimeError:
            pass
        time.sleep(0.5)
    raise RuntimeError("API did not recover within timeout")


def capture_selector_telemetry(selector_url: str, destination: Path) -> None:
    try:
        status, body = request_json(selector_url, "GET", "/telemetry/events?limit=10000")
        if status == 200:
            destination.write_text(json.dumps(body, indent=2) + "\n", encoding="utf-8")
    except RuntimeError:
        pass


def persist_split_manifest(exp_dir: Path, runs: list[dict[str, Any]], exp: str) -> None:
    exp_dir.mkdir(parents=True, exist_ok=True)
    manifest = {
        "exp": exp,
        "run_count": len(runs),
        "seed_split": runs[0].get("seed_split", "standard") if runs else "standard",
        "min_seed": min(run["seed"] for run in runs) if runs else None,
        "max_seed": max(run["seed"] for run in runs) if runs else None,
        "seeds": sorted({run["seed"] for run in runs}),
    }
    (exp_dir / "split_manifest.json").write_text(
        json.dumps(manifest, indent=2) + "\n", encoding="utf-8"
    )


def resolve_run_strategy_header(run: dict[str, Any]) -> str:
    lock_code = run.get("lock_strategy")
    if lock_code is None:
        return ""
    strategy_enum = STRATEGY_CODES[lock_code]
    if strategy_enum is None:
        raise RuntimeError(f"Strategy {lock_code} is not mapped to a backend enum.")
    return strategy_enum


def execute_run(
    args: argparse.Namespace,
    run: dict[str, Any],
    commit: str,
    dirty_worktree: bool,
) -> bool:
    run_id = (
        dt.datetime.now(dt.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
        + "-"
        + uuid.uuid4().hex[:8]
    )
    exp_dir = RESULTS / run["exp"]
    run_dir = exp_dir / run_id
    run_dir.mkdir(parents=True, exist_ok=False)
    start_time = dt.datetime.now(dt.timezone.utc).isoformat()
    manifest = {
        **run,
        "run_id": run_id,
        "started_at": start_time,
        "git_commit": commit,
        "git_dirty": dirty_worktree,
        "base_url": args.base_url,
        "server_arrival_order": "System.nanoTime at reserve-filter ingress",
    }
    (run_dir / "run.json").write_text(
        json.dumps(manifest, indent=2) + "\n", encoding="utf-8"
    )

    auditor_process = None
    auditor_log = None
    k6_duration_s = 0.0
    recovery_time: float | str = "n/a"
    status = "setup_failed"
    selector_url = getattr(args, "selector_url", "http://localhost:8090")
    request_timeout = getattr(args, "request_timeout", "10s")
    fault = run["fault"]
    try:
        strategy_enum = resolve_run_strategy_header(run)
        if run["exp"] == "V4-PILOT":
            ensure_instance_profile(run["instances"], args.base_url)
        check_running_instances(run["instances"])

        if run.get("selector_policy") and not strategy_enum:
            fixed = STRATEGY_CODES.get(run.get("lock_strategy") or "S4", "CONSTRAINT")
            configure_selector_service(run["selector_policy"], fixed, selector_url)

        if fault == "F2":
            configure_api_fault_env(run["instances"], args.base_url, "PT30S", "5000")

        reset_and_seed(args.base_url, run)
        auditor_duration = max(30, args.hold_seconds + 35)
        auditor_process, auditor_log = run_auditor(run_dir, auditor_duration)

        command = [
            shutil.which("k6") or "k6",
            "run",
            "--summary-export",
            str(run_dir / "k6-summary.json"),
            "--out",
            f"json={run_dir / 'k6-output.json'}",
            str(K6_SCRIPT),
        ]
        child_environment = os.environ.copy()
        phase_users = run.get("phase_users")
        child_environment.update(
            {
                "BASE_URL": args.base_url,
                "SEED": str(run["seed"]),
                "USERS": str(run["users"]),
                "VENUE_SIZE": str(run["venue_size"]),
                "SKEW": run["skew"],
                "ZIPF_EXPONENT": str(run.get("zipf_exponent", args.zipf_exponent)),
                "STRATEGY": strategy_enum,
                "HOLD_SECONDS": str(args.hold_seconds),
                "MAX_RETRIES": str(args.max_retries),
                "PAY_RATE": str(args.pay_rate),
                "PAYMENT_FAILURE_RATE": "0.2" if fault == "F1" else "0",
                "ABANDON_RATE": "0.3" if fault == "F2" else "0",
                "SHOW_ID": "1",
                "LOAD_MODEL": run.get("load_model", "arrival-rate"),
                "REQUEST_TIMEOUT": request_timeout,
                "HOT_SET_SHIFT": str(bool(run.get("hot_set_shift", False))).lower(),
                "PHASE_USERS": (
                    ",".join(str(v) for v in phase_users)
                    if phase_users
                    else "10,100,300,100,10"
                ),
            }
        )
        k6_started = time.monotonic()
        with (run_dir / "k6-stdout.log").open("w", encoding="utf-8") as stdout, (
            run_dir / "k6-stderr.log"
        ).open("w", encoding="utf-8") as stderr:
            if fault in ("F3", "F4"):
                k6_proc = subprocess.Popen(
                    command,
                    cwd=ROOT,
                    env=child_environment,
                    stdout=stdout,
                    stderr=stderr,
                )
                time.sleep(max(3.0, args.hold_seconds / 2.0))
                if fault == "F3":
                    subprocess.run(
                        ["docker", "compose", "restart", "redis"],
                        cwd=ROOT,
                        check=True,
                        capture_output=True,
                        text=True,
                        timeout=60,
                    )
                    recovery_time = wait_for_redis_and_api_recovery(args.base_url)
                else:
                    subprocess.run(
                        ["docker", "compose", "kill", "-s", "SIGKILL", "api1"],
                        cwd=ROOT,
                        check=True,
                        capture_output=True,
                        text=True,
                        timeout=30,
                    )
                    subprocess.run(
                        ["docker", "compose", "start", "api1"],
                        cwd=ROOT,
                        check=True,
                        capture_output=True,
                        text=True,
                        timeout=60,
                    )
                    recovery_time = wait_for_api_recovery(args.base_url)
                returncode = k6_proc.wait()
            else:
                completed = subprocess.run(
                    command,
                    cwd=ROOT,
                    env=child_environment,
                    stdout=stdout,
                    stderr=stderr,
                    check=False,
                )
                returncode = completed.returncode
        k6_duration_s = time.monotonic() - k6_started

        if fault == "F1":
            recovery_time = 0.0
        elif fault == "F2":
            drain_started = time.monotonic()
            drain_deadline = drain_started + 45.0
            while time.monotonic() < drain_deadline:
                if orphaned_hold_count() == 0:
                    break
                time.sleep(1.0)
            recovery_time = round(time.monotonic() - drain_started, 3)

        if run["exp"] == "TRAIN":
            capture_selector_telemetry(selector_url, run_dir / "telemetry.json")

        status = "completed" if returncode == 0 else "k6_failed"
    except (OSError, RuntimeError, subprocess.SubprocessError) as error:
        (run_dir / "runner-error.txt").write_text(f"{error}\n", encoding="utf-8")
        print(f"{run_id}: {error}", file=sys.stderr)
    finally:
        if fault == "F2":
            try:
                configure_api_fault_env(run["instances"], args.base_url, "PT5M", "30000")
            except RuntimeError:
                pass
        if auditor_process is not None:
            try:
                auditor_process.wait(timeout=max(30, args.hold_seconds + 45))
            except subprocess.TimeoutExpired:
                auditor_process.terminate()
                auditor_process.wait(timeout=5)
                status = "auditor_timeout"
            if auditor_log is not None:
                auditor_log.close()

    manifest["finished_at"] = dt.datetime.now(dt.timezone.utc).isoformat()
    manifest["run_status"] = status
    manifest["k6_duration_s"] = round(k6_duration_s, 3)
    manifest["recovery_time"] = recovery_time
    (run_dir / "run.json").write_text(
        json.dumps(manifest, indent=2) + "\n", encoding="utf-8"
    )
    if status in ("completed", "k6_failed") and (run_dir / "k6-summary.json").exists():
        row = summarize(
            run_dir / "k6-summary.json",
            run_dir / "k6-output.json",
            run,
            run_id,
            start_time,
            k6_duration_s,
            auditor_violations(run_dir / "auditor.jsonl"),
            orphaned_hold_count(),
            commit,
            recovery_time=recovery_time,
        )
        append_summary(exp_dir, row)
    print(f"{run_id}: {status}; raw output: {run_dir}")
    return status == "completed"


def main() -> int:
    args = parse_args()
    if args.reps is not None and args.reps < 1:
        print("--reps must be positive", file=sys.stderr)
        return 2
    if args.users < 1 or args.venue_size < 1 or args.hold_seconds < 1:
        print("--users, --venue-size, and --hold-seconds must be positive", file=sys.stderr)
        return 2
    if args.max_retries < 0:
        print("--max-retries must be nonnegative", file=sys.stderr)
        return 2
    if not 0 <= args.pay_rate <= 1:
        print("--pay-rate must be between 0 and 1", file=sys.stderr)
        return 2
    if args.zipf_exponent <= 0:
        print("--zipf-exponent must be positive", file=sys.stderr)
        return 2
    if args.exp not in ("E1", "V4-PILOT") and args.load_model != "arrival-rate":
        print(
            "The VU load model is currently available only for E1 and V4-PILOT runs.",
            file=sys.stderr,
        )
        return 2
    if args.exp == "V4-PILOT" and args.policy not in (None, "index-off"):
        print("V4-PILOT requires --policy index-off.", file=sys.stderr)
        return 2
    if args.exp in ("E4", "TRAIN") and args.policy not in (None, "index-on"):
        print("E4 and training runs require --policy index-on.", file=sys.stderr)
        return 2
    if args.load_levels:
        try:
            levels = [int(value.strip()) for value in args.load_levels.split(",")]
        except ValueError:
            print("--load-levels must be comma-separated positive integers", file=sys.stderr)
            return 2
        if not levels or any(value < 1 for value in levels):
            print("--load-levels must contain positive integers", file=sys.stderr)
            return 2
    if args.training_load_levels:
        try:
            training_levels = [
                int(value.strip()) for value in args.training_load_levels.split(",")
            ]
        except ValueError:
            print(
                "--training-load-levels must be comma-separated positive integers",
                file=sys.stderr,
            )
            return 2
        if not training_levels or any(value < 1 for value in training_levels):
            print("--training-load-levels must contain positive integers", file=sys.stderr)
            return 2
    if args.training_zipf_exponents:
        try:
            exponents = [
                float(value.strip()) for value in args.training_zipf_exponents.split(",")
            ]
        except ValueError:
            print(
                "--training-zipf-exponents must be comma-separated positive numbers",
                file=sys.stderr,
            )
            return 2
        if not exponents or any(value <= 0 for value in exponents):
            print("--training-zipf-exponents must contain positive numbers", file=sys.stderr)
            return 2

    try:
        runs = planned_runs(args)
    except ValueError as error:
        print(error, file=sys.stderr)
        return 2
    for index, run in enumerate(runs, 1):
        print(
            f"{index}/{len(runs)} {run['exp']} strategy={run['strategy']} "
            f"selector_policy={run.get('selector_policy', '')} "
            f"policy={run['policy']} users={run['users']} venue={run['venue_size']} "
            f"load_model={run.get('load_model', 'arrival-rate')} "
            f"skew={run['skew']} instances={run['instances']} fault={run['fault']} "
            f"zipf_exponent={run.get('zipf_exponent', args.zipf_exponent)} "
            f"seed={run['seed']} split={run.get('seed_split', 'standard')}"
        )
    if not runs:
        print("No runs matched the requested matrix filters.", file=sys.stderr)
        return 2
    if args.dry_run:
        print(f"Dry run: {len(runs)} runs planned; no services or result files changed.")
        return 0
    if shutil.which("k6") is None:
        print("k6 is not installed or is not on PATH; no experiment was started.", file=sys.stderr)
        return 2

    if args.exp in ("E4", "TRAIN"):
        persist_split_manifest(RESULTS / args.exp, runs, args.exp)

    commit, dirty_worktree = git_revision()
    successes = sum(
        execute_run(args, run, commit, dirty_worktree) for run in runs
    )
    return 0 if successes == len(runs) else 1


if __name__ == "__main__":
    raise SystemExit(main())
