#!/usr/bin/env python3
"""Train paper P2a (Ridge), P2b (Random Forest), and P2c (XGBoost) latency models on TRAIN telemetry."""

from __future__ import annotations

import argparse
import json
import math
import sys
from collections import Counter, defaultdict
from pathlib import Path
from typing import Any, Dict, List, Tuple

import joblib
import numpy as np
from sklearn.ensemble import RandomForestRegressor
from sklearn.linear_model import Ridge
from sklearn.model_selection import GroupKFold
from xgboost import XGBRegressor

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "selector"))
from policies import (
    SAFE_STRATEGIES,
    empirical_quantile,
    feature_vector,
    model_input_row,
    seat_skew_metrics,
)


def extract_windows(
    events: List[Dict[str, Any]],
    run_id: str,
    window_seconds: float,
    target_rps: float,
    latency_cap_ms: float,
) -> List[Tuple[List[float], float, str, str]]:
    """Build (X_row, log10_next_p99, group_id, strategy) samples from one run's telemetry."""
    valid = []
    for event in events:
        arm = str(event.get("strategy", "")).upper()
        if arm not in SAFE_STRATEGIES:
            continue
        try:
            ts = float(event["timestamp_epoch_ms"])
            latency = max(0.0, float(event["latency_ms"]))
            status = int(event["status"])
        except (KeyError, TypeError, ValueError):
            continue
        valid.append(
            {
                "strategy": arm,
                "ts_ms": ts,
                "latency_ms": latency,
                "status": status,
                "seat_ids": str(event.get("seat_ids", "")),
            }
        )
    if not valid:
        return []

    valid.sort(key=lambda item: item["ts_ms"])
    origin = valid[0]["ts_ms"]
    window_ms = window_seconds * 1000.0
    buckets: Dict[int, List[Dict[str, Any]]] = defaultdict(list)
    for item in valid:
        buckets[math.floor((item["ts_ms"] - origin) / window_ms)].append(item)

    sorted_indices = sorted(buckets)
    prev_rate = 0.0
    prev_p99 = 0.0
    window_summaries: List[Tuple[int, Tuple[float, ...], str, float]] = []
    for idx in sorted_indices:
        rows = buckets[idx]
        latencies = [item["latency_ms"] for item in rows]
        conflicts = sum(1 for item in rows if item["status"] == 409)
        seat_counts: Counter = Counter()
        for item in rows:
            for seat_id in item["seat_ids"].split(","):
                cleaned = seat_id.strip()
                if cleaned:
                    seat_counts[cleaned] += 1
        top1_share, entropy = seat_skew_metrics(seat_counts)
        rate = len(rows) / max(window_seconds, 1e-9)
        p99 = empirical_quantile(latencies, 0.99)
        dominant_arm = Counter(item["strategy"] for item in rows).most_common(1)[0][0]
        context = {
            "request_rate": rate,
            "prev_request_rate": prev_rate,
            "top1_seat_share": top1_share,
            "seat_entropy": entropy,
            "conflict_rate": conflicts / max(len(rows), 1),
            "available_fraction": 1.0,
            "db_lock_waits": 0.0,
            "prev_p99_ms": prev_p99,
            "current_strategy": dominant_arm,
            "target_rps": target_rps,
            "latency_cap_ms": latency_cap_ms,
        }
        window_summaries.append((idx, feature_vector(context), dominant_arm, p99))
        prev_rate = rate
        prev_p99 = p99

    samples: List[Tuple[List[float], float, str, str]] = []
    for pos in range(len(window_summaries) - 1):
        idx_now, features_now, _, _ = window_summaries[pos]
        idx_next, _, next_arm, next_p99 = window_summaries[pos + 1]
        if idx_next != idx_now + 1:
            continue
        samples.append(
            (
                model_input_row(features_now, next_arm),
                math.log10(max(next_p99, 1.0)),
                run_id,
                next_arm,
            )
        )
    return samples


def load_training_dataset(
    train_dir: Path,
    window_seconds: float,
    target_rps: float,
    latency_cap_ms: float,
) -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    all_rows: List[List[float]] = []
    all_targets: List[float] = []
    all_groups: List[str] = []
    for run_dir in sorted(train_dir.iterdir()):
        telemetry_path = run_dir / "telemetry.json"
        if not run_dir.is_dir() or not telemetry_path.exists():
            continue
        payload = json.loads(telemetry_path.read_text(encoding="utf-8"))
        events = payload.get("events", []) if isinstance(payload, dict) else payload
        for row, target, group_id, _ in extract_windows(
            events, run_dir.name, window_seconds, target_rps, latency_cap_ms
        ):
            all_rows.append(row)
            all_targets.append(target)
            all_groups.append(group_id)
    if not all_rows:
        raise RuntimeError(f"No training telemetry samples found under {train_dir}")
    return (
        np.asarray(all_rows, dtype=float),
        np.asarray(all_targets, dtype=float),
        np.asarray(all_groups),
    )


def evaluate_cv(
    x: np.ndarray, y: np.ndarray, groups: np.ndarray, builder
) -> float:
    unique_groups = np.unique(groups)
    if len(unique_groups) < 2:
        model = builder()
        model.fit(x, y)
        preds = model.predict(x)
        return float(np.mean(np.abs(y - preds)))
    splitter = GroupKFold(n_splits=min(5, len(unique_groups)))
    maes = []
    for train_idx, val_idx in splitter.split(x, y, groups):
        model = builder()
        model.fit(x[train_idx], y[train_idx])
        preds = model.predict(x[val_idx])
        maes.append(float(np.mean(np.abs(y[val_idx] - preds))))
    return float(np.mean(maes))


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--train-dir", type=Path, default=ROOT / "results" / "TRAIN")
    parser.add_argument("--output-dir", type=Path, default=ROOT / "selector" / "models")
    parser.add_argument("--window-seconds", type=float, default=1.0)
    parser.add_argument("--target-rps", type=float, default=100.0)
    parser.add_argument("--latency-cap-ms", type=float, default=5000.0)
    args = parser.parse_args()

    x, y, groups = load_training_dataset(
        args.train_dir, args.window_seconds, args.target_rps, args.latency_cap_ms
    )
    builders = {
        "p2a_ridge": lambda: Ridge(alpha=1.0),
        "p2b_rf": lambda: RandomForestRegressor(
            n_estimators=120, max_depth=10, min_samples_leaf=2, random_state=42, n_jobs=-1
        ),
        "p2c_xgb": lambda: XGBRegressor(
            n_estimators=150,
            max_depth=5,
            learning_rate=0.08,
            subsample=0.85,
            colsample_bytree=0.85,
            random_state=42,
            verbosity=0,
        ),
    }

    args.output_dir.mkdir(parents=True, exist_ok=True)
    report: Dict[str, Any] = {
        "samples": int(len(y)),
        "runs": int(len(np.unique(groups))),
        "models": {},
    }
    for name, builder in builders.items():
        cv_mae = evaluate_cv(x, y, groups, builder)
        fitted = builder()
        fitted.fit(x, y)
        artifact = args.output_dir / f"{name}.joblib"
        joblib.dump(fitted, artifact)
        report["models"][name] = {
            "cv_mae_log10_p99": round(cv_mae, 6),
            "artifact": str(artifact),
        }

    (args.output_dir / "training_report.json").write_text(
        json.dumps(report, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(report, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
