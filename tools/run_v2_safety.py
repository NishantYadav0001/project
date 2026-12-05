#!/usr/bin/env python3
"""Verify S1-S3 reject 50-way same-seat contention with the index disabled."""

import concurrent.futures
import datetime as dt
import json
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
BASE_URL = "http://localhost:8080"
REPEATS = 20
REQUESTS = 50
STRATEGIES = ("JVM_LOCAL", "PESSIMISTIC", "OPTIMISTIC")


def request(method, path, payload=None, strategy=None, key=None):
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    if strategy:
        headers["X-Lock-Strategy"] = strategy
    if key:
        headers["Idempotency-Key"] = key
    req = urllib.request.Request(
        BASE_URL + path,
        data=data,
        headers=headers,
        method=method,
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as response:
            response.read()
            return response.status
    except urllib.error.HTTPError as error:
        error.read()
        return error.code


def set_index(enabled):
    status = request(
        "POST",
        f"/api/admin/experiment/index?enabled={str(enabled).lower()}",
    )
    if status != 200:
        raise RuntimeError(f"index policy returned HTTP {status}")


def ready_seat():
    status = request("GET", "/health")
    if status != 200:
        raise RuntimeError(f"health returned HTTP {status}")
    request_status = request("GET", "/api/events/1/seats")
    if request_status != 200:
        raise RuntimeError(f"seat listing returned HTTP {request_status}")
    req = urllib.request.Request(BASE_URL + "/api/events/1/seats")
    with urllib.request.urlopen(req, timeout=15) as response:
        seats = json.loads(response.read())
    if not seats:
        raise RuntimeError("seat listing was empty")
    return seats[0]["id"]


def reserve_after_barrier(barrier, seat_id, strategy, repeat, index):
    barrier.wait(timeout=30)
    key = f"v2-{strategy.lower()}-{repeat}-{index}-{uuid.uuid4().hex}"
    return request(
        "POST",
        "/api/bookings/reserve",
        {"showId": 1, "seatIds": [seat_id], "userId": key},
        strategy,
        key,
    )


def audit(output_path):
    import subprocess

    completed = subprocess.run(
        [
            sys.executable,
            str(ROOT / "tools" / "independent_auditor.py"),
            "--final-only",
            "--output",
            str(output_path),
        ],
        cwd=ROOT,
        check=False,
        capture_output=True,
        text=True,
        timeout=30,
    )
    if completed.returncode:
        raise RuntimeError(
            "independent auditor failed: "
            + (completed.stderr.strip() or completed.stdout.strip())
        )
    try:
        return json.loads(completed.stdout)["violation_count"]
    except (json.JSONDecodeError, KeyError) as error:
        raise RuntimeError(f"invalid auditor response: {completed.stdout!r}") from error


def append_record(path, record):
    with path.open("a", encoding="utf-8") as output:
        output.write(json.dumps(record) + "\n")


def main():
    output_dir = ROOT / "results" / "V2"
    output_dir.mkdir(parents=True, exist_ok=True)
    run_id = dt.datetime.now(dt.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    output_path = output_dir / f"h7-index-off-{run_id}-{uuid.uuid4().hex[:8]}.jsonl"
    auditor_path = output_dir / f"{output_path.stem}-auditor.jsonl"

    total_started = time.monotonic()
    try:
        seat_id = ready_seat()
        for strategy in STRATEGIES:
            for repeat in range(1, REPEATS + 1):
                reset_status = request(
                    "POST",
                    f"/api/admin/reset?seats=10&seed={10000 + repeat}",
                )
                if reset_status != 200:
                    raise RuntimeError(f"reset returned HTTP {reset_status}")
                set_index(False)
                seat_id = ready_seat()
                barrier = threading.Barrier(REQUESTS)
                started = time.monotonic()
                with concurrent.futures.ThreadPoolExecutor(
                    max_workers=REQUESTS
                ) as pool:
                    futures = [
                        pool.submit(
                            reserve_after_barrier,
                            barrier,
                            seat_id,
                            strategy,
                            repeat,
                            index,
                        )
                        for index in range(REQUESTS)
                    ]
                    statuses = [future.result() for future in futures]
                duration_s = time.monotonic() - started
                violations = audit(auditor_path)
                record = {
                    "strategy": strategy,
                    "repeat": repeat,
                    "seat_id": seat_id,
                    "requests": REQUESTS,
                    "status_201": statuses.count(201),
                    "status_409": statuses.count(409),
                    "status_5xx": sum(status >= 500 for status in statuses),
                    "other_statuses": sorted(
                        status for status in set(statuses) if status not in (201, 409)
                    ),
                    "violations": violations,
                    "duration_s": round(duration_s, 3),
                    "passed": (
                        statuses.count(201) == 1
                        and statuses.count(409) == REQUESTS - 1
                        and not any(status >= 500 for status in statuses)
                        and all(status in (201, 409) for status in statuses)
                        and violations == 0
                    ),
                }
                append_record(output_path, record)
                print(json.dumps(record), flush=True)
                if not record["passed"]:
                    print(
                        f"FAIL: stopping at {strategy} repeat {repeat}; "
                        f"evidence: {output_path}",
                        file=sys.stderr,
                    )
                    return 1

        set_index(True)
        print(
            json.dumps(
                {
                    "result": "PASS",
                    "completed_repeats": len(STRATEGIES) * REPEATS,
                    "elapsed_s": round(time.monotonic() - total_started, 3),
                    "evidence": str(output_path),
                    "auditor": str(auditor_path),
                }
            )
        )
        return 0
    except Exception as error:
        append_record(
            output_path,
            {"result": "ERROR", "error": str(error), "timestamp": dt.datetime.now(dt.timezone.utc).isoformat()},
        )
        print(f"ERROR: {error}; evidence: {output_path}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
