#!/usr/bin/env python3
"""Run local, Docker Compose-based booking fault-injection scenarios."""

import argparse
import datetime as dt
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence, Tuple


ROOT = Path(__file__).resolve().parents[1]
API_SERVICES = {"api1", "api2", "api3"}


class FaultInjectorError(RuntimeError):
    pass


def run_compose(
    arguments: Sequence[str],
    env: Optional[Dict[str, str]] = None,
    timeout: int = 60,
) -> str:
    command = ["docker", "compose"] + list(arguments)
    try:
        result = subprocess.run(
            command,
            cwd=str(ROOT),
            env=env,
            check=False,
            capture_output=True,
            text=True,
            timeout=timeout,
        )
    except (OSError, subprocess.TimeoutExpired) as exc:
        raise FaultInjectorError("Could not run {}: {}".format(command[0], exc)) from exc
    if result.returncode:
        detail = result.stderr.strip() or result.stdout.strip()
        raise FaultInjectorError(
            "Command failed ({}): {}{}".format(
                result.returncode,
                " ".join(command),
                "\n" + detail if detail else "",
            )
        )
    return result.stdout.strip()


def running_api_services() -> List[str]:
    services = run_compose(["ps", "--services", "--filter", "status=running"])
    return sorted(service for service in services.splitlines() if service in API_SERVICES)


def compose_environment(**settings: str) -> Dict[str, str]:
    environment = os.environ.copy()
    environment.update(settings)
    return environment


def local_base_url(value: str) -> str:
    parsed = urllib.parse.urlparse(value)
    if parsed.scheme not in ("http", "https") or parsed.hostname not in (
        "localhost",
        "127.0.0.1",
        "::1",
    ):
        raise FaultInjectorError(
            "Fault scenarios are restricted to a local URL (localhost, 127.0.0.1, or ::1)."
        )
    return value.rstrip("/")


def http_request(
    base_url: str,
    path: str,
    method: str = "GET",
    body: Optional[Dict[str, Any]] = None,
    headers: Optional[Dict[str, str]] = None,
    timeout: float = 3.0,
) -> Tuple[int, Any]:
    request_headers = {"Accept": "application/json"}
    request_headers.update(headers or {})
    payload = None
    if body is not None:
        payload = json.dumps(body).encode("utf-8")
        request_headers["Content-Type"] = "application/json"
    request = urllib.request.Request(
        base_url + path,
        data=payload,
        headers=request_headers,
        method=method,
    )
    try:
        response = urllib.request.urlopen(request, timeout=timeout)
    except urllib.error.HTTPError as error:
        response = error
    except (OSError, urllib.error.URLError, TimeoutError):
        return 0, None
    try:
        raw = response.read().decode("utf-8")
        if not raw:
            return response.status, None
        try:
            return response.status, json.loads(raw)
        except json.JSONDecodeError:
            return response.status, raw
    finally:
        response.close()


def wait_for_health(base_url: str, timeout_seconds: float) -> float:
    started = time.monotonic()
    deadline = started + timeout_seconds
    while time.monotonic() < deadline:
        status, _ = http_request(base_url, "/health", timeout=1.5)
        if status == 200:
            return time.monotonic() - started
        time.sleep(0.25)
    raise FaultInjectorError(
        "Health endpoint did not recover within {:.1f}s: {}/health".format(
            timeout_seconds, base_url
        )
    )


def health_is_up(base_url: str) -> bool:
    status, _ = http_request(base_url, "/health", timeout=1.5)
    return status == 200


def discover_available_seat(base_url: str) -> Tuple[int, int]:
    status, events = http_request(base_url, "/api/events")
    if status != 200 or not isinstance(events, list):
        raise FaultInjectorError("Could not load events (HTTP {}).".format(status))
    for event in events:
        for show in event.get("shows", []):
            show_id = show.get("id")
            if show_id is None:
                continue
            seat_status, seats = http_request(
                base_url, "/api/shows/{}/seats".format(show_id)
            )
            if seat_status == 200 and isinstance(seats, list):
                for seat in seats:
                    if seat.get("status") == "AVAILABLE":
                        return int(show_id), int(seat["id"])
    raise FaultInjectorError("No available seat was found; no data was reset.")


def reserve_one_seat(base_url: str, scenario: str) -> Tuple[Dict[str, Any], str]:
    show_id, seat_id = discover_available_seat(base_url)
    user_id = "fault-{}-{}".format(scenario, uuid.uuid4().hex[:12])
    key = "fault-{}-reserve-{}".format(scenario, uuid.uuid4().hex)
    status, reservation = http_request(
        base_url,
        "/api/bookings/reserve",
        method="POST",
        body={"showId": show_id, "seatIds": [seat_id], "userId": user_id},
        headers={"Idempotency-Key": key, "X-Lock-Strategy": "REDIS"},
        timeout=10,
    )
    if status != 201 or not isinstance(reservation, dict):
        raise FaultInjectorError("Reservation failed (HTTP {}).".format(status))
    reservation["faultUserId"] = user_id
    return reservation, key


def configure_apis(settings: Dict[str, str]) -> List[str]:
    services = running_api_services()
    if not services:
        raise FaultInjectorError(
            "No running API services found. Start the Compose stack before injecting faults."
        )
    run_compose(
        ["up", "-d", "--force-recreate"] + services,
        env=compose_environment(**settings),
        timeout=300,
    )
    print("Recreated API services: {}".format(", ".join(services)))
    return services


def scenario_f1(args: argparse.Namespace) -> None:
    base_url = local_base_url(args.base_url)
    rate = args.payment_failure_rate
    configure_apis({"MOCK_PAYMENT_FAILURE_RATE": str(rate)})
    wait_for_health(base_url, args.recovery_timeout)
    reservation, _ = reserve_one_seat(base_url, "f1")
    booking_id = reservation["bookingId"]
    user_id = reservation["faultUserId"]
    status, result = http_request(
        base_url,
        "/api/bookings/{}/confirm".format(booking_id),
        method="POST",
        body={"userId": user_id, "simulateDelayMs": 0, "simulateFailure": False},
        headers={"Idempotency-Key": "fault-f1-confirm-{}".format(uuid.uuid4().hex)},
        timeout=30,
    )
    if status not in (200, 402) or not isinstance(result, dict):
        raise FaultInjectorError("Confirmation probe failed (HTTP {}).".format(status))
    print(
        "F1 payment probe: configured failure rate {:.3f}; confirmation HTTP {}; "
        "booking status {}.".format(rate, status, result.get("status"))
    )
    if rate == 1 and status != 402:
        raise FaultInjectorError("A 100% failure rate did not produce HTTP 402.")
    if status == 402:
        release_status, _ = http_request(
            base_url,
            "/api/bookings/{}/release".format(booking_id),
            method="POST",
            body={"userId": user_id},
            timeout=10,
        )
        if release_status not in (200, 409):
            print("Note: failed-payment hold release returned HTTP {}.".format(release_status))


def expired_hold_count(seat_ids: Sequence[int]) -> int:
    ids = ",".join(str(int(seat_id)) for seat_id in seat_ids)
    query = (
        "SELECT COUNT(*) FROM seats WHERE id IN ({}) "
        "AND status = 'LOCKED' AND hold_expires_at <= CURRENT_TIMESTAMP;".format(ids)
    )
    output = run_compose(
        ["exec", "-T", "postgres", "psql", "-U", "ticket_app", "-d", "ticketing",
         "-Atc", query],
        timeout=15,
    )
    try:
        return int(output)
    except ValueError as exc:
        raise FaultInjectorError("Could not parse expired-hold count: {!r}".format(output)) from exc


def scenario_f2(args: argparse.Namespace) -> None:
    base_url = local_base_url(args.base_url)
    configure_apis(
        {
            "BOOKING_HOLD_DURATION": args.hold_duration,
            "BOOKING_SWEEPER_INTERVAL_MS": str(args.sweeper_interval_ms),
        }
    )
    wait_for_health(base_url, args.recovery_timeout)
    reservation, _ = reserve_one_seat(base_url, "f2")
    seat_ids = reservation.get("seatIds", [])
    if not seat_ids:
        raise FaultInjectorError("Reservation response did not contain seat IDs.")
    expires_at = dt.datetime.fromisoformat(
        reservation["expiresAt"].replace("Z", "+00:00")
    )
    seconds_to_expiry = max(0.0, (expires_at - dt.datetime.now(dt.timezone.utc)).total_seconds())
    print(
        "F2 abandoned booking {} on seat(s) {}; waiting {:.1f}s until hold expiry.".format(
            reservation["bookingId"], seat_ids, seconds_to_expiry
        )
    )
    time.sleep(seconds_to_expiry)
    recovery_started = time.monotonic()
    first_expired_count = None
    deadline = recovery_started + args.recovery_timeout
    while time.monotonic() < deadline:
        count = expired_hold_count(seat_ids)
        if first_expired_count is None:
            first_expired_count = count
        if count == 0:
            break
        time.sleep(0.5)
    remaining = expired_hold_count(seat_ids)
    if first_expired_count is None:
        first_expired_count = remaining
    recovered_in = time.monotonic() - recovery_started
    print(
        "F2 expired orphan holds observed: {}; remaining: {}; recovery after expiry: "
        "{:.2f}s.".format(first_expired_count, remaining, recovered_in)
    )
    if remaining:
        raise FaultInjectorError(
            "Expired hold(s) remain after {:.1f}s; increase --recovery-timeout.".format(
                args.recovery_timeout
            )
        )


def redis_is_ready() -> bool:
    try:
        return run_compose(
            ["exec", "-T", "redis", "redis-cli", "ping"], timeout=5
        ).strip() == "PONG"
    except FaultInjectorError:
        return False


def scenario_f3(args: argparse.Namespace) -> None:
    base_url = local_base_url(args.base_url)
    started = time.monotonic()
    run_compose(["restart", "redis"], timeout=120)
    deadline = time.monotonic() + args.recovery_timeout
    while time.monotonic() < deadline:
        if redis_is_ready() and health_is_up(base_url):
            elapsed = time.monotonic() - started
            print("F3 Redis and API recovered in {:.2f}s.".format(elapsed))
            return
        time.sleep(0.5)
    raise FaultInjectorError("Redis and API did not recover within the configured timeout.")


def scenario_f4(args: argparse.Namespace) -> None:
    base_url = local_base_url(args.base_url)
    service = args.service
    if service not in API_SERVICES:
        raise FaultInjectorError("--service must be one of: api1, api2, api3.")
    active_services = running_api_services()
    if service not in active_services:
        raise FaultInjectorError(
            "{} is not running. Active API services: {}.".format(
                service, ", ".join(active_services) or "(none)"
            )
        )
    started = time.monotonic()
    run_compose(["kill", "--signal", "SIGKILL", service])
    run_compose(["up", "-d", "--no-deps", service], timeout=300)
    elapsed = wait_for_health(base_url, args.recovery_timeout)
    print(
        "F4 killed and restarted {}; API health returned in {:.2f}s "
        "(restart-to-health elapsed {:.2f}s).".format(
            service, elapsed, time.monotonic() - started
        )
    )


def scenario_smoke(args: argparse.Namespace) -> None:
    base_url = local_base_url(args.base_url)
    services = running_api_services()
    if not services:
        raise FaultInjectorError("No running API service found.")
    if not health_is_up(base_url):
        raise FaultInjectorError("API /health is not responding at {}.".format(base_url))
    status, stats = http_request(base_url, "/api/admin/stats")
    if status != 200 or not isinstance(stats, dict):
        raise FaultInjectorError("API database-backed stats probe failed (HTTP {}).".format(status))
    if not redis_is_ready():
        raise FaultInjectorError("Redis PING failed.")
    postgres = run_compose(
        ["exec", "-T", "postgres", "psql", "-U", "ticket_app", "-d", "ticketing",
         "-Atc", "SELECT 1;"],
        timeout=10,
    )
    if postgres.strip() != "1":
        raise FaultInjectorError("PostgreSQL SELECT 1 probe failed.")
    print(
        "Smoke checks passed (API health/stats, Redis PING, PostgreSQL SELECT 1); "
        "active API services: {}. No fault was injected.".format(", ".join(services))
    )


def print_dry_run(args: argparse.Namespace) -> None:
    if args.scenario == "f1":
        steps = [
            "set MOCK_PAYMENT_FAILURE_RATE={} for active API services and recreate them".format(
                args.payment_failure_rate
            ),
            "reserve one available seat, confirm once, report the HTTP result",
        ]
    elif args.scenario == "f2":
        steps = [
            "set BOOKING_HOLD_DURATION={} and BOOKING_SWEEPER_INTERVAL_MS={} and recreate active APIs".format(
                args.hold_duration, args.sweeper_interval_ms
            ),
            "reserve one seat without confirming; measure expired locked seats until released",
        ]
    elif args.scenario == "f3":
        steps = [
            "restart the Compose redis service",
            "measure elapsed time until Redis PING and API /health both recover",
        ]
    elif args.scenario == "f4":
        steps = [
            "send SIGKILL to Compose service {}; start it again".format(args.service),
            "measure elapsed time until API /health responds",
        ]
    else:
        steps = [
            "check active API /health and database-backed /api/admin/stats",
            "check Redis PING and PostgreSQL SELECT 1; inject no fault",
        ]
    print("Dry run for {} (base URL {}):".format(args.scenario, args.base_url))
    for index, step in enumerate(steps, 1):
        print("{}. {}".format(index, step))
    print("No Docker commands or HTTP requests were executed.")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--dry-run",
        action="store_true",
        dest="global_dry_run",
        help="print the plan without Docker or HTTP actions",
    )
    subparsers = parser.add_subparsers(dest="scenario", required=True)
    for name in ("f1", "f2", "f3", "f4", "smoke"):
        scenario = subparsers.add_parser(name)
        scenario.add_argument(
            "--dry-run",
            action="store_true",
            dest="sub_dry_run",
            help="print the plan without Docker or HTTP actions",
        )
        scenario.add_argument("--base-url", default="http://localhost:8080")
        scenario.add_argument("--recovery-timeout", type=float, default=90.0)
    subparsers.choices["f1"].add_argument(
        "--payment-failure-rate", type=float, default=1.0
    )
    subparsers.choices["f2"].add_argument(
        "--hold-duration", default="PT5S",
        help="ISO-8601 duration, e.g. PT5S or PT5M (default: PT5S)",
    )
    subparsers.choices["f2"].add_argument("--sweeper-interval-ms", type=int, default=1000)
    subparsers.choices["f4"].add_argument("--service", default="api1")
    args = parser.parse_args()
    args.dry_run = args.global_dry_run or getattr(args, "sub_dry_run", False)
    if args.recovery_timeout <= 0:
        parser.error("--recovery-timeout must be positive")
    if args.scenario == "f1" and not 0 <= args.payment_failure_rate <= 1:
        parser.error("--payment-failure-rate must be between 0 and 1")
    if args.scenario == "f2":
        if not re.fullmatch(r"PT(?:(?:\d+(?:\.\d+)?)H)?(?:(?:\d+(?:\.\d+)?)M)?(?:(?:\d+(?:\.\d+)?)S)?", args.hold_duration):
            parser.error("--hold-duration must be an ISO-8601 time duration such as PT5S")
        if args.sweeper_interval_ms < 100:
            parser.error("--sweeper-interval-ms must be at least 100")
    return args


def main() -> int:
    args = parse_args()
    if args.dry_run:
        print_dry_run(args)
        return 0
    try:
        if args.scenario == "f1":
            scenario_f1(args)
        elif args.scenario == "f2":
            scenario_f2(args)
        elif args.scenario == "f3":
            scenario_f3(args)
        elif args.scenario == "f4":
            scenario_f4(args)
        else:
            scenario_smoke(args)
        return 0
    except FaultInjectorError as exc:
        print("Fault injection failed: {}".format(exc), file=sys.stderr)
        return 1
    except (KeyError, ValueError, TypeError) as exc:
        print("Unexpected API response: {}".format(exc), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
