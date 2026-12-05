#!/usr/bin/env python3
"""Compute a descriptive, per-window hindsight upper bound from raw telemetry."""

import argparse
import json
import math
import sys
from collections import Counter, defaultdict
from pathlib import Path
from typing import Any, Dict, Iterable, List

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "selector"))
from policies import SAFE_STRATEGIES, empirical_quantile, reward


def load_events(path: Path) -> List[Dict[str, Any]]:
    text = path.read_text(encoding="utf-8-sig")
    try:
        payload = json.loads(text)
    except json.JSONDecodeError:
        return [json.loads(line) for line in text.splitlines() if line.strip()]
    if isinstance(payload, list):
        return payload
    if isinstance(payload, dict) and isinstance(payload.get("events"), list):
        return payload["events"]
    raise ValueError("Input must be JSONL or JSON containing an events array.")


def evaluate(
    events: Iterable[Dict[str, Any]],
    window_seconds: float,
    target_rps: float,
    latency_cap_ms: float,
) -> Dict[str, Any]:
    valid: List[Dict[str, Any]] = []
    for event in events:
        try:
            arm = str(event["strategy"]).upper()
            status = int(event["status"])
            latency = max(0.0, float(event["latency_ms"]))
            timestamp_ms = float(event["timestamp_epoch_ms"])
            if arm not in SAFE_STRATEGIES:
                continue
            valid.append(
                {
                    "strategy": arm,
                    "status": status,
                    "latency_ms": latency,
                    "timestamp_epoch_ms": timestamp_ms,
                }
            )
        except (KeyError, TypeError, ValueError):
            continue

    if not valid:
        return {
            "event_count": 0,
            "window_count": 0,
            "mean_hindsight_reward": None,
            "mean_observed_mixed_reward": None,
            "hindsight_gap": None,
            "oracle_action_counts": {},
            "windows": [],
        }

    valid.sort(key=lambda event: event["timestamp_epoch_ms"])
    origin_ms = valid[0]["timestamp_epoch_ms"]
    windows: Dict[int, List[Dict[str, Any]]] = defaultdict(list)
    window_ms = window_seconds * 1000.0
    for event in valid:
        index = math.floor((event["timestamp_epoch_ms"] - origin_ms) / window_ms)
        windows[index].append(event)

    results = []
    oracle_counts: Counter = Counter()
    for index in sorted(windows):
        window_events = windows[index]
        arms: Dict[str, List[Dict[str, Any]]] = defaultdict(list)
        for event in window_events:
            arms[event["strategy"]].append(event)

        per_arm: Dict[str, Dict[str, Any]] = {}
        for arm, observations in arms.items():
            successes = sum(200 <= event["status"] < 300 for event in observations)
            server_errors = sum(event["status"] >= 500 for event in observations)
            p95_ms = empirical_quantile(
                (event["latency_ms"] for event in observations), 0.95
            )
            p99_ms = empirical_quantile(
                (event["latency_ms"] for event in observations), 0.99
            )
            arm_reward = reward(
                p99_ms,
                server_errors / len(observations),
                slo_ms=500.0,
                lambda_err=2.0,
            )
            per_arm[arm] = {
                "requests": len(observations),
                "successful_requests": successes,
                "p95_ms": p95_ms,
                "p99_ms": p99_ms,
                "server_error_rate": server_errors / len(observations),
                "reward": arm_reward,
            }

        oracle_arm = max(per_arm, key=lambda arm: per_arm[arm]["reward"])
        oracle_reward = per_arm[oracle_arm]["reward"]
        mixed_reward = sum(
            result["reward"] * result["requests"] for result in per_arm.values()
        ) / len(window_events)
        oracle_counts[oracle_arm] += 1
        results.append(
            {
                "window": index,
                "request_count": len(window_events),
                "hindsight_best_observed_arm": oracle_arm,
                "hindsight_reward": oracle_reward,
                "observed_mixed_reward": mixed_reward,
                "descriptive_gap": oracle_reward - mixed_reward,
                "arms": per_arm,
            }
        )

    return {
        "event_count": len(valid),
        "window_count": len(results),
        "mean_hindsight_reward": sum(row["hindsight_reward"] for row in results) / len(results),
        "mean_observed_mixed_reward": sum(row["observed_mixed_reward"] for row in results) / len(results),
        "hindsight_gap": sum(row["descriptive_gap"] for row in results) / len(results),
        "oracle_action_counts": dict(oracle_counts),
        "windows": results,
        "interpretation": (
            "Descriptive hindsight upper bound over observed arms, not a causal "
            "counterfactual or a measured online-policy result."
        ),
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path, help="Raw telemetry JSONL or JSON events export")
    parser.add_argument("--window-seconds", type=float, default=5.0)
    parser.add_argument("--target-rps", type=float, default=100.0)
    parser.add_argument("--latency-cap-ms", type=float, default=5000.0)
    parser.add_argument("--output", type=Path, help="Optional JSON output path")
    args = parser.parse_args()
    if args.window_seconds <= 0 or args.target_rps <= 0 or args.latency_cap_ms <= 0:
        parser.error("window, target RPS, and latency cap must be positive.")
    report = evaluate(
        load_events(args.input),
        args.window_seconds,
        args.target_rps,
        args.latency_cap_ms,
    )
    serialized = json.dumps(report, indent=2)
    if args.output:
        args.output.write_text(serialized + "\n", encoding="utf-8")
    else:
        print(serialized)


if __name__ == "__main__":
    main()
