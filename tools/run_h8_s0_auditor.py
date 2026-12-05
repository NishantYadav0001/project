#!/usr/bin/env python3
"""Verify the periodic auditor detects an S0 same-seat race within two seconds."""

import concurrent.futures
import datetime as dt
import json
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
BASE_URL = "http://localhost:8080"
REQUESTS = 50


def request(method, path, payload=None, key=None, strategy=None):
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    if key:
        headers["Idempotency-Key"] = key
    if strategy:
        headers["X-Lock-Strategy"] = strategy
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


def reserve_after_barrier(barrier, seat_id, index):
    barrier.wait(timeout=30)
    key = f"h8-s0-{index}-{uuid.uuid4().hex}"
    return request(
        "POST",
        "/api/bookings/reserve",
        {"showId": 1, "seatIds": [seat_id], "userId": key},
        key,
        "NAIVE",
    )


def auditor_records(path):
    if not path.exists():
        return []
    records = []
    for line in path.read_text(encoding="utf-8").splitlines():
        records.append(json.loads(line))
    return records


def main():
    output_dir = ROOT / "results" / "V2"
    output_dir.mkdir(parents=True, exist_ok=True)
    run_id = dt.datetime.now(dt.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    suffix = uuid.uuid4().hex[:8]
    audit_path = output_dir / f"h8-s0-auditor-{run_id}-{suffix}.jsonl"
    result_path = output_dir / f"h8-s0-result-{run_id}-{suffix}.json"
    log_path = output_dir / f"h8-s0-auditor-{run_id}-{suffix}.log"

    try:
        if request("GET", "/health") != 200:
            raise RuntimeError("nginx health check failed")
        if request("POST", "/api/admin/reset?seats=10&seed=8200") != 200:
            raise RuntimeError("reset failed")
        if request("POST", "/api/admin/experiment/index?enabled=false") != 200:
            raise RuntimeError("could not disable unique index")
        with urllib.request.urlopen(
            BASE_URL + "/api/events/1/seats", timeout=15
        ) as response:
            seats = json.loads(response.read())
        if not seats:
            raise RuntimeError("no seats returned after reset")
        seat_id = seats[0]["id"]

        with log_path.open("wb") as auditor_log:
            auditor = subprocess.Popen(
                [
                    sys.executable,
                    str(ROOT / "tools" / "independent_auditor.py"),
                    "--interval",
                    "1",
                    "--duration",
                    "8",
                    "--output",
                    str(audit_path),
                ],
                cwd=ROOT,
                stdout=subprocess.DEVNULL,
                stderr=auditor_log,
            )
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                if auditor.poll() is not None:
                    raise RuntimeError("periodic auditor exited before writing")
                if auditor_records(audit_path):
                    break
                time.sleep(0.05)
            else:
                auditor.terminate()
                auditor.wait(timeout=5)
                raise RuntimeError("periodic auditor did not start")

            barrier = threading.Barrier(REQUESTS)
            pool = concurrent.futures.ThreadPoolExecutor(max_workers=REQUESTS)
            futures = [
                pool.submit(reserve_after_barrier, barrier, seat_id, index)
                for index in range(REQUESTS)
            ]
            race_started = time.monotonic()
            detected_after_s = None
            while time.monotonic() - race_started <= 2:
                if any(
                    record["violation_count"] > 0
                    for record in auditor_records(audit_path)
                ):
                    detected_after_s = time.monotonic() - race_started
                    break
                time.sleep(0.05)
            statuses = [future.result() for future in futures]
            pool.shutdown(wait=True)
            if auditor.poll() is None:
                auditor.terminate()
            auditor.wait(timeout=5)

        records = auditor_records(audit_path)
        detected_record = next(
            (record for record in records if record["violation_count"] > 0),
            None,
        )
        result = {
            "strategy": "NAIVE",
            "status_201": statuses.count(201),
            "status_409": statuses.count(409),
            "status_5xx": sum(status >= 500 for status in statuses),
            "seat_id": seat_id,
            "auditor_lines": len(records),
            "violation_record": detected_record,
            "detected_after_s": (
                round(detected_after_s, 3) if detected_after_s is not None else None
            ),
            "passed": detected_record is not None and detected_after_s is not None,
            "auditor_file": str(audit_path),
        }
        result_path.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
        print(json.dumps(result))
        return 0 if result["passed"] else 1
    except Exception as error:
        result = {"passed": False, "error": str(error)}
        result_path.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
        print(f"FAIL: {error}; evidence: {result_path}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
