#!/usr/bin/env python3
"""Analyze repeated benchmark summaries without treating fixtures as paper data."""

from __future__ import annotations

import argparse
import csv
import itertools
import json
import math
from pathlib import Path
from typing import Any

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
from scipy.stats import mannwhitneyu


SCHEMA = (
    "dataset_type",
    "run_id",
    "phase",
    "strategy",
    "replicate",
    "throughput_rps",
    "p95_latency_ms",
    "unexpected_failure_rate",
)
RUNNER_REQUIRED_COLUMNS = (
    "exp",
    "run_id",
    "strategy",
    "policy",
    "seed",
    "users",
    "venue_size",
    "skew",
    "instances",
    "fault",
    "throughput",
    "hold_p95",
    "count_409",
)
METRICS = {
    "throughput_rps": "higher",
    "p95_latency_ms": "lower",
    "unexpected_failure_rate": "lower",
}
BOOTSTRAP_RESAMPLES = 10_000
CONFIDENCE_LEVEL = 0.95
DATASET_TYPES = {"experimental", "synthetic_fixture"}


def load_summary(path: Path) -> tuple[list[dict[str, Any]], str]:
    """Load and validate one row per strategy/phase/replicate observation."""
    with path.open(newline="", encoding="utf-8-sig") as file:
        reader = csv.DictReader(file)
        if reader.fieldnames is None:
            raise ValueError(f"{path} is empty; expected columns: {', '.join(SCHEMA)}")
        if set(SCHEMA).issubset(reader.fieldnames):
            rows, dataset_types = _load_analysis_rows(reader)
        elif set(RUNNER_REQUIRED_COLUMNS).issubset(reader.fieldnames):
            rows = _load_runner_rows(path, reader)
            dataset_types = {"experimental"}
        else:
            missing = [column for column in SCHEMA if column not in reader.fieldnames]
            raise ValueError(f"Missing required columns: {', '.join(missing)}")

    if not rows:
        raise ValueError(f"{path} contains a header but no observations")
    if len(dataset_types) != 1:
        raise ValueError("A summary file must contain only one dataset_type; do not mix fixture and experimental data")
    for (phase, strategy), group in group_observations(rows).items():
        if len(group) < 2:
            raise ValueError(f"Need at least 2 replicates for phase={phase}, strategy={strategy}")
    return rows, next(iter(dataset_types))


def _load_analysis_rows(
    reader: csv.DictReader,
) -> tuple[list[dict[str, Any]], set[str]]:
    rows: list[dict[str, Any]] = []
    dataset_types: set[str] = set()
    seen: set[tuple[str, str, str, str]] = set()
    for line_number, raw in enumerate(reader, start=2):
        dataset_type = raw["dataset_type"].strip()
        if dataset_type not in DATASET_TYPES:
            raise ValueError(
                f"Line {line_number}: dataset_type must be one of "
                f"{', '.join(sorted(DATASET_TYPES))}"
            )
        dataset_types.add(dataset_type)
        row: dict[str, Any] = {
            key: raw[key].strip() for key in ("run_id", "phase", "strategy", "replicate")
        }
        if any(not value for value in row.values()):
            raise ValueError(
                f"Line {line_number}: run_id, phase, strategy, and replicate are required"
            )
        row["dataset_type"] = dataset_type
        unique_key = (row["run_id"], row["phase"], row["strategy"], row["replicate"])
        if unique_key in seen:
            raise ValueError(f"Line {line_number}: duplicate observation {unique_key}")
        seen.add(unique_key)
        for metric in METRICS:
            row[metric] = _parse_metric(raw[metric], metric, line_number)
        rows.append(row)
    return rows, dataset_types


def _load_runner_rows(path: Path, reader: csv.DictReader) -> list[dict[str, Any]]:
    rows: list[dict[str, Any]] = []
    seen: set[tuple[str, str, str, str]] = set()
    for line_number, raw in enumerate(reader, start=2):
        run_id = raw["run_id"].strip()
        strategy = raw["strategy"].strip()
        replicate = raw["seed"].strip()
        if not run_id or not strategy or not replicate:
            raise ValueError(f"Line {line_number}: run_id, strategy, and seed are required")
        phase = "|".join(
            f"{column}={raw[column].strip()}"
            for column in (
                "exp",
                "policy",
                "users",
                "venue_size",
                "skew",
                "instances",
                "fault",
            )
        )
        unique_key = (run_id, phase, strategy, replicate)
        if unique_key in seen:
            raise ValueError(f"Line {line_number}: duplicate observation {unique_key}")
        seen.add(unique_key)

        run_directory = path.parent / run_id
        if run_directory.resolve().parent != path.parent.resolve():
            raise ValueError(f"Line {line_number}: invalid run_id path {run_id!r}")
        summary_path = run_directory / "k6-summary.json"
        try:
            k6_summary = json.loads(summary_path.read_text(encoding="utf-8"))
            metrics = k6_summary["metrics"]
            # k6 Rate "passes" counts samples with value 1 (failed HTTP responses).
            failed_responses = int(metrics["http_req_failed"]["passes"])
            total_requests = int(metrics["http_reqs"]["count"])
            expected_conflicts = int(raw["count_409"])
        except (OSError, json.JSONDecodeError, KeyError, TypeError, ValueError) as error:
            raise ValueError(
                f"Line {line_number}: cannot read failure-rate metrics for {run_id} "
                f"from {summary_path}: {error}"
            ) from error
        if total_requests < 1:
            raise ValueError(f"Line {line_number}: {run_id} has no HTTP requests")
        unexpected_failures = failed_responses - expected_conflicts
        if unexpected_failures < 0:
            raise ValueError(
                f"Line {line_number}: k6 failed-response count is smaller than HTTP 409 "
                f"count for {run_id}"
            )
        rows.append(
            {
                "dataset_type": "experimental",
                "run_id": run_id,
                "phase": phase,
                "strategy": strategy,
                "replicate": replicate,
                "throughput_rps": _parse_metric(
                    raw["throughput"], "throughput_rps", line_number
                ),
                "p95_latency_ms": _parse_metric(
                    raw["hold_p95"], "p95_latency_ms", line_number
                ),
                "unexpected_failure_rate": _parse_metric(
                    unexpected_failures / total_requests,
                    "unexpected_failure_rate",
                    line_number,
                ),
            }
        )
    return rows


def _parse_metric(raw_value: Any, metric: str, line_number: int) -> float:
    try:
        value = float(raw_value)
    except (TypeError, ValueError):
        raise ValueError(f"Line {line_number}: {metric} must be numeric") from None
    if not math.isfinite(value):
        raise ValueError(f"Line {line_number}: {metric} must be finite")
    if metric in {"throughput_rps", "p95_latency_ms"} and value < 0:
        raise ValueError(f"Line {line_number}: {metric} cannot be negative")
    if metric == "unexpected_failure_rate" and not 0 <= value <= 1:
        raise ValueError(f"Line {line_number}: unexpected_failure_rate must be in [0, 1]")
    return value


def group_observations(rows: list[dict[str, Any]]) -> dict[tuple[str, str], list[dict[str, Any]]]:
    groups: dict[tuple[str, str], list[dict[str, Any]]] = {}
    for row in rows:
        groups.setdefault((row["phase"], row["strategy"]), []).append(row)
    return groups


def bootstrap_intervals(
    values: list[float], rng: np.random.Generator, resamples: int
) -> dict[str, float]:
    samples = np.asarray(values, dtype=float)
    bootstrap = rng.choice(samples, size=(resamples, len(samples)), replace=True)
    alpha = (1 - CONFIDENCE_LEVEL) / 2
    mean_low, mean_high = np.quantile(bootstrap.mean(axis=1), [alpha, 1 - alpha])
    median_low, median_high = np.quantile(np.median(bootstrap, axis=1), [alpha, 1 - alpha])
    return {
        "mean": float(samples.mean()),
        "mean_ci_lower": float(mean_low),
        "mean_ci_upper": float(mean_high),
        "median": float(np.median(samples)),
        "median_ci_lower": float(median_low),
        "median_ci_upper": float(median_high),
    }


def holm_adjust(p_values: list[float]) -> list[float]:
    """Return Holm step-down adjusted p-values in their original order."""
    order = sorted(range(len(p_values)), key=p_values.__getitem__)
    adjusted = [0.0] * len(p_values)
    running_max = 0.0
    count = len(p_values)
    for rank, index in enumerate(order):
        running_max = max(running_max, min(1.0, (count - rank) * p_values[index]))
        adjusted[index] = running_max
    return adjusted


def make_analyses(
    rows: list[dict[str, Any]], resamples: int, seed: int
) -> tuple[list[dict[str, Any]], list[dict[str, Any]], list[dict[str, Any]]]:
    rng = np.random.default_rng(seed)
    grouped = group_observations(rows)
    statistics: list[dict[str, Any]] = []
    comparison_inputs: list[tuple[dict[str, Any], list[float], list[float]]] = []

    for phase, strategy in sorted(grouped):
        group = grouped[(phase, strategy)]
        for metric in METRICS:
            values = [row[metric] for row in group]
            statistics.append(
                {
                    "phase": phase,
                    "strategy": strategy,
                    "metric": metric,
                    "n": len(values),
                    **bootstrap_intervals(values, rng, resamples),
                }
            )

    phases = sorted({row["phase"] for row in rows})
    for phase in phases:
        strategies = sorted({strategy for row_phase, strategy in grouped if row_phase == phase})
        for metric in METRICS:
            for strategy_a, strategy_b in itertools.combinations(strategies, 2):
                values_a = [row[metric] for row in grouped[(phase, strategy_a)]]
                values_b = [row[metric] for row in grouped[(phase, strategy_b)]]
                test = mannwhitneyu(values_a, values_b, alternative="two-sided", method="auto")
                # U for sample A is P(A > B) + half ties, so this is Cliff's delta A vs B.
                delta = 2 * float(test.statistic) / (len(values_a) * len(values_b)) - 1
                comparison_inputs.append(
                    (
                        {
                            "phase": phase,
                            "metric": metric,
                            "strategy_a": strategy_a,
                            "strategy_b": strategy_b,
                            "n_a": len(values_a),
                            "n_b": len(values_b),
                            "mann_whitney_u": float(test.statistic),
                            "p_value": float(test.pvalue),
                            "cliffs_delta_a_vs_b": delta,
                        },
                        values_a,
                        values_b,
                    )
                )

    adjusted = holm_adjust([item[0]["p_value"] for item in comparison_inputs])
    comparisons: list[dict[str, Any]] = []
    for (result, _, _), p_adjusted in zip(comparison_inputs, adjusted):
        comparisons.append({**result, "holm_adjusted_p_value": p_adjusted})

    regret: list[dict[str, Any]] = []
    for phase in phases:
        phase_groups = {strategy: group for (group_phase, strategy), group in grouped.items() if group_phase == phase}
        for metric, direction in METRICS.items():
            medians = {
                strategy: float(np.median([row[metric] for row in group]))
                for strategy, group in phase_groups.items()
            }
            best_strategy = (max if direction == "higher" else min)(medians, key=medians.get)
            best_value = medians[best_strategy]
            for strategy, value in sorted(medians.items()):
                absolute_regret = (best_value - value) if direction == "higher" else (value - best_value)
                relative_regret = (
                    100 * absolute_regret / abs(best_value) if best_value != 0 else None
                )
                regret.append(
                    {
                        "phase": phase,
                        "strategy": strategy,
                        "metric": metric,
                        "median_value": value,
                        "best_strategy": best_strategy,
                        "best_median_value": best_value,
                        "absolute_regret": absolute_regret,
                        "relative_regret_percent": relative_regret,
                    }
                )
    return statistics, comparisons, regret


def write_csv(path: Path, rows: list[dict[str, Any]]) -> None:
    if not rows:
        return
    with path.open("w", newline="", encoding="utf-8") as file:
        writer = csv.DictWriter(file, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)


def plot_statistics(
    statistics: list[dict[str, Any]], output_dir: Path, dataset_type: str
) -> list[Path]:
    created: list[Path] = []
    phases = sorted({row["phase"] for row in statistics})
    strategies = sorted({row["strategy"] for row in statistics})
    for metric, direction in METRICS.items():
        figure, axes = plt.subplots(1, len(phases), figsize=(max(6, 5 * len(phases)), 4), squeeze=False)
        for axis, phase in zip(axes[0], phases):
            subset = {
                row["strategy"]: row
                for row in statistics
                if row["phase"] == phase and row["metric"] == metric
            }
            present = [strategy for strategy in strategies if strategy in subset]
            medians = [subset[strategy]["median"] for strategy in present]
            lower = [subset[strategy]["median_ci_lower"] for strategy in present]
            upper = [subset[strategy]["median_ci_upper"] for strategy in present]
            errors = [
                [max(0, median - lo) for median, lo in zip(medians, lower)],
                [max(0, hi - median) for median, hi in zip(medians, upper)],
            ]
            axis.errorbar(present, medians, yerr=errors, fmt="o", capsize=4)
            axis.set_title(phase)
            axis.tick_params(axis="x", labelrotation=35)
            axis.set_ylabel(metric)
            axis.grid(axis="y", alpha=0.25)
        figure.suptitle(f"{metric}: median and 95% bootstrap CI ({dataset_type})")
        figure.tight_layout()
        output_path = output_dir / f"{metric}_by_phase.png"
        figure.savefig(output_path, dpi=160, bbox_inches="tight")
        plt.close(figure)
        created.append(output_path)
    return created


def analyze(input_path: Path, output_dir: Path, resamples: int, seed: int) -> None:
    if resamples < 1:
        raise ValueError("--resamples must be positive")
    rows, dataset_type = load_summary(input_path)
    output_dir.mkdir(parents=True, exist_ok=True)
    statistics, comparisons, regret = make_analyses(rows, resamples, seed)
    write_csv(output_dir / "summary_statistics.csv", statistics)
    write_csv(output_dir / "pairwise_tests.csv", comparisons)
    write_csv(output_dir / "phase_regret.csv", regret)
    plots = plot_statistics(statistics, output_dir, dataset_type)
    print(f"Dataset type: {dataset_type}")
    if dataset_type == "synthetic_fixture":
        print("SYNTHETIC FIXTURE ONLY — not experimental or paper results.")
    print(f"Observations: {len(rows)}; bootstrap resamples: {resamples}; seed: {seed}")
    print(f"Wrote {len(statistics)} summary rows, {len(comparisons)} pairwise tests, {len(regret)} regret rows.")
    print(f"Output directory: {output_dir}")
    print(f"Plots: {', '.join(path.name for path in plots)}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, default=Path("results/summary.csv"))
    parser.add_argument("--output-dir", type=Path, default=Path("results/analysis"))
    parser.add_argument("--resamples", type=int, default=BOOTSTRAP_RESAMPLES)
    parser.add_argument("--seed", type=int, default=20261205)
    args = parser.parse_args()
    try:
        analyze(args.input, args.output_dir, args.resamples, args.seed)
    except (OSError, ValueError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
