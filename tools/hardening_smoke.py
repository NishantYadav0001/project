#!/usr/bin/env python3
import json
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor


BASE = "http://localhost:8080"


def request(method, path, payload=None, strategy=None, key=None):
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    if strategy:
        headers["X-Lock-Strategy"] = strategy
    if key:
        headers["Idempotency-Key"] = key
    req = urllib.request.Request(
        BASE + path,
        data=data,
        headers=headers,
        method=method,
    )
    try:
        with urllib.request.urlopen(req, timeout=15) as response:
            return response.status, json.loads(response.read() or "{}")
    except urllib.error.HTTPError as error:
        body = error.read().decode("utf-8", "replace")
        return error.code, body


def reset(seats, seed):
    start = time.perf_counter()
    status, body = request("POST", f"/api/admin/reset?seats={seats}&seed={seed}")
    elapsed_ms = (time.perf_counter() - start) * 1000
    return status, body, elapsed_ms


def set_index(enabled):
    return request("POST", f"/api/admin/experiment/index?enabled={str(enabled).lower()}")


def first_seat_id():
    status, body = request("GET", "/api/events/1/seats")
    if status != 200:
        return None
    return body[0]["id"]


def reserve(seat_id, strategy, key):
    return request(
        "POST",
        "/api/bookings/reserve",
        {"showId": 1, "seatIds": [seat_id], "userId": key},
        strategy,
        key,
    )


def concurrent_contest(seats, strategy, repeats=1):
    outcomes = []
    for repeat in range(repeats):
        reset(seats, 1000 + repeat)
        set_index(False)
        seat_id = first_seat_id()
        with ThreadPoolExecutor(max_workers=50) as pool:
            futures = [
                pool.submit(
                    reserve,
                    seat_id,
                    strategy,
                    f"{strategy.lower()}-{repeat}-{index}",
                )
                for index in range(50)
            ]
            statuses = [future.result()[0] for future in futures]
        outcomes.append({
            "repeat": repeat + 1,
            "status_201": statuses.count(201),
            "status_409": statuses.count(409),
            "status_5xx": sum(1 for status in statuses if status >= 500),
        })
    return outcomes


def main():
    report = {}

    _, _, reset_1000_ms = reset(1000, 1000)
    status_1000, body_1000, _ = reset(1000, 1001)
    report["seed_1000"] = {
        "status": status_1000,
        "total": body_1000.get("total"),
        "elapsed_ms": round(reset_1000_ms, 3),
    }

    _, _, reset_10000_ms = reset(10000, 10000)
    status_10000, body_10000, _ = reset(10000, 10001)
    report["seed_10000"] = {
        "status": status_10000,
        "total": body_10000.get("total"),
        "elapsed_ms": round(reset_10000_ms, 3),
    }

    reset(10, 2000)
    set_index(False)
    seat_id = first_seat_id()
    first = reserve(seat_id, "NAIVE", "s0-sequential-a")
    second = reserve(seat_id, "NAIVE", "s0-sequential-b")
    report["s0_sequential"] = {
        "first_status": first[0],
        "second_status": second[0],
    }

    race = concurrent_contest(10, "NAIVE", 20)
    report["s0_race_20"] = {
        "repeats": race,
        "repeats_with_more_than_one_success": sum(
            1 for result in race if result["status_201"] > 1
        ),
    }

    report["index_on_50_thread"] = {}
    for strategy in ("PESSIMISTIC", "OPTIMISTIC", "CONSTRAINT", "REDIS"):
        reset(10, 3000)
        set_index(True)
        seat_id = first_seat_id()
        with ThreadPoolExecutor(max_workers=50) as pool:
            futures = [
                pool.submit(
                    reserve,
                    seat_id,
                    strategy,
                    f"{strategy.lower()}-{index}",
                )
                for index in range(50)
            ]
            statuses = [future.result()[0] for future in futures]
        report["index_on_50_thread"][strategy] = {
            "status_201": statuses.count(201),
            "status_409": statuses.count(409),
            "status_5xx": sum(1 for status in statuses if status >= 500),
        }

    set_index(False)
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
