"""Strategy selection policies matching the paper's P0-P3 definitions."""

from __future__ import annotations

import math
import os
import random
from collections import defaultdict
from pathlib import Path
from typing import Any, Dict, Iterable, List, Mapping, Optional, Sequence, Tuple

try:
    import joblib
    import numpy as np
    from sklearn.ensemble import RandomForestRegressor as SkRandomForestRegressor
    from sklearn.linear_model import Ridge as SkRidge
except ImportError:  # pragma: no cover - fallback when optional ML libs are absent
    joblib = None
    np = None
    SkRandomForestRegressor = None
    SkRidge = None

try:
    from xgboost import XGBRegressor as SkXGBRegressor
except ImportError:  # pragma: no cover - fallback when optional ML libs are absent
    SkXGBRegressor = None


SAFE_STRATEGIES = (
    "OPTIMISTIC",
    "PESSIMISTIC",
    "CONSTRAINT",
    "REDIS",
    "QUEUE_SERIALIZED",
)
FALLBACK_STRATEGY = "CONSTRAINT"
FEATURE_DIMENSION = 9 + len(SAFE_STRATEGIES)


def reward(
    p99_ms: float,
    server_error_rate: float,
    slo_ms: float = 500.0,
    lambda_err: float = 2.0,
) -> float:
    """Paper Section IV-B reward: -(p99 / SLO) - lambda * error_rate clipped to [-2, 0]."""
    raw = -(max(p99_ms, 0.0) / max(slo_ms, 1e-9)) - lambda_err * min(
        max(server_error_rate, 0.0), 1.0
    )
    return max(-2.0, min(0.0, raw))


def seat_skew_metrics(seat_counts: Mapping[str, int]) -> Tuple[float, float]:
    """Return (top_1pct_share, normalized_entropy) from seat request counts."""
    counts = [count for count in seat_counts.values() if count > 0]
    total = sum(counts)
    if total <= 0:
        return 0.0, 0.0
    counts.sort(reverse=True)
    top_k = max(1, math.ceil(0.01 * len(counts)))
    top1_share = sum(counts[:top_k]) / total
    if len(counts) <= 1:
        return top1_share, 0.0
    entropy = -sum((count / total) * math.log2(count / total) for count in counts)
    normalized_entropy = entropy / math.log2(len(counts))
    return min(max(top1_share, 0.0), 1.0), min(max(normalized_entropy, 0.0), 1.0)


def feature_vector(context: Mapping[str, Any]) -> Tuple[float, ...]:
    """Paper Section IV-B context vector (arrival rate, 5s delta, skew, 409, avail, locks, prev p99, strategy)."""
    target_rps = max(float(context.get("target_rps", 100.0)), 1e-9)
    latency_cap_ms = max(float(context.get("latency_cap_ms", 5000.0)), 1e-9)
    request_rate = max(float(context.get("request_rate", 0.0)), 0.0)
    prev_request_rate = max(float(context.get("prev_request_rate", request_rate)), 0.0)
    delta_5s = max(-1.0, min(1.0, (request_rate - prev_request_rate) / target_rps))
    current_strategy = str(context.get("current_strategy", "")).upper()

    base = [
        1.0,
        min(request_rate / target_rps, 1.0),
        delta_5s,
        min(max(float(context.get("top1_seat_share", 0.0)), 0.0), 1.0),
        min(max(float(context.get("seat_entropy", 0.0)), 0.0), 1.0),
        min(max(float(context.get("conflict_rate", 0.0)), 0.0), 1.0),
        min(max(float(context.get("available_fraction", 1.0)), 0.0), 1.0),
        min(max(float(context.get("db_lock_waits", 0.0)) / 50.0, 0.0), 1.0),
        min(max(float(context.get("prev_p99_ms", 0.0)) / latency_cap_ms, 0.0), 1.0),
    ]
    strategy_one_hot = [1.0 if arm == current_strategy else 0.0 for arm in SAFE_STRATEGIES]
    return tuple(base + strategy_one_hot)


def model_input_row(features: Sequence[float], candidate_strategy: str) -> List[float]:
    arm_one_hot = [1.0 if arm == candidate_strategy else 0.0 for arm in SAFE_STRATEGIES]
    return [float(value) for value in features] + arm_one_hot


def _solve(matrix: Sequence[Sequence[float]], vector: Sequence[float]) -> List[float]:
    """Solve a small dense linear system with pivoted Gauss-Jordan elimination."""
    size = len(vector)
    augmented = [list(matrix[row]) + [vector[row]] for row in range(size)]
    for column in range(size):
        pivot = max(range(column, size), key=lambda row: abs(augmented[row][column]))
        if abs(augmented[pivot][column]) < 1e-12:
            return [0.0] * size
        augmented[column], augmented[pivot] = augmented[pivot], augmented[column]
        scale = augmented[column][column]
        augmented[column] = [value / scale for value in augmented[column]]
        for row in range(size):
            if row == column:
                continue
            scale = augmented[row][column]
            augmented[row] = [
                value - scale * pivot_value
                for value, pivot_value in zip(augmented[row], augmented[column])
            ]
    return [augmented[row][-1] for row in range(size)]


def _inverse(matrix: Sequence[Sequence[float]]) -> List[List[float]]:
    size = len(matrix)
    columns = [
        _solve(matrix, [1.0 if row == column else 0.0 for row in range(size)])
        for column in range(size)
    ]
    return [[columns[column][row] for column in range(size)] for row in range(size)]


class LinUCB:
    """Contextual bandit over SAFE_STRATEGIES with paper clipped [-2, 0] rewards."""

    def __init__(self, alpha: float = 0.5, ridge: float = 1.0) -> None:
        self.alpha = alpha
        self.ridge = ridge
        self.dimension = FEATURE_DIMENSION
        self.samples: Dict[str, List[Tuple[Tuple[float, ...], float]]] = defaultdict(list)

    def update(self, arm: str, features: Sequence[float], value: float) -> None:
        clipped = max(-2.0, min(0.0, float(value)))
        self.samples[arm].append((tuple(float(v) for v in features), clipped))

    def scores(self, features: Sequence[float]) -> Dict[str, float]:
        scores: Dict[str, float] = {}
        for arm in SAFE_STRATEGIES:
            matrix = [
                [self.ridge if row == col else 0.0 for col in range(self.dimension)]
                for row in range(self.dimension)
            ]
            target = [0.0] * self.dimension
            for sample, value in self.samples[arm]:
                for row in range(self.dimension):
                    target[row] += value * sample[row]
                    for col in range(self.dimension):
                        matrix[row][col] += sample[row] * sample[col]
            inverse = _inverse(matrix)
            theta = _solve(matrix, target)
            mean = sum(theta[index] * features[index] for index in range(self.dimension))
            variance = sum(
                features[row] * inverse[row][col] * features[col]
                for row in range(self.dimension)
                for col in range(self.dimension)
            )
            scores[arm] = mean + self.alpha * math.sqrt(max(variance, 0.0))
        return scores


class _PureRidgePredictor:
    def __init__(self, alpha: float = 1.0) -> None:
        self.alpha = alpha
        self.weights: Optional[List[float]] = None

    def fit(self, rows: Sequence[Sequence[float]], targets: Sequence[float]) -> None:
        dimension = len(rows[0])
        matrix = [
            [self.alpha if row == col else 0.0 for col in range(dimension)]
            for row in range(dimension)
        ]
        rhs = [0.0] * dimension
        for row_vals, y in zip(rows, targets):
            for i in range(dimension):
                rhs[i] += y * row_vals[i]
                for j in range(dimension):
                    matrix[i][j] += row_vals[i] * row_vals[j]
        self.weights = _solve(matrix, rhs)

    def predict(self, row: Sequence[float]) -> float:
        if not self.weights:
            return 0.0
        return sum(w * x for w, x in zip(self.weights, row))


class _DecisionStump:
    def __init__(self) -> None:
        self.feature_idx = 0
        self.threshold = 0.0
        self.left_value = 0.0
        self.right_value = 0.0

    def fit(self, rows: Sequence[Sequence[float]], targets: Sequence[float]) -> None:
        best_loss = float("inf")
        mean_all = sum(targets) / max(len(targets), 1)
        self.left_value = mean_all
        self.right_value = mean_all
        num_features = len(rows[0])
        for feat_idx in range(num_features):
            thresholds = sorted({row[feat_idx] for row in rows})
            for threshold in thresholds:
                left = [y for r, y in zip(rows, targets) if r[feat_idx] <= threshold]
                right = [y for r, y in zip(rows, targets) if r[feat_idx] > threshold]
                if not left or not right:
                    continue
                left_mean = sum(left) / len(left)
                right_mean = sum(right) / len(right)
                loss = sum((y - left_mean) ** 2 for y in left) + sum(
                    (y - right_mean) ** 2 for y in right
                )
                if loss < best_loss:
                    best_loss = loss
                    self.feature_idx = feat_idx
                    self.threshold = threshold
                    self.left_value = left_mean
                    self.right_value = right_mean

    def predict(self, row: Sequence[float]) -> float:
        return (
            self.left_value
            if row[self.feature_idx] <= self.threshold
            else self.right_value
        )


class _PureBaggedStumpsPredictor:
    def __init__(self, n_estimators: int = 12, seed: int = 17) -> None:
        self.n_estimators = n_estimators
        self.rng = random.Random(seed)
        self.stumps: List[_DecisionStump] = []

    def fit(self, rows: Sequence[Sequence[float]], targets: Sequence[float]) -> None:
        self.stumps = []
        n = len(rows)
        for _ in range(self.n_estimators):
            indices = [self.rng.randrange(n) for _ in range(n)]
            sample_rows = [rows[idx] for idx in indices]
            sample_targets = [targets[idx] for idx in indices]
            stump = _DecisionStump()
            stump.fit(sample_rows, sample_targets)
            self.stumps.append(stump)

    def predict(self, row: Sequence[float]) -> float:
        if not self.stumps:
            return 0.0
        return sum(stump.predict(row) for stump in self.stumps) / len(self.stumps)


class _PureBoostedStumpsPredictor:
    def __init__(self, n_estimators: int = 20, learning_rate: float = 0.2) -> None:
        self.n_estimators = n_estimators
        self.learning_rate = learning_rate
        self.base_score = 0.0
        self.stumps: List[_DecisionStump] = []

    def fit(self, rows: Sequence[Sequence[float]], targets: Sequence[float]) -> None:
        self.base_score = sum(targets) / max(len(targets), 1)
        preds = [self.base_score] * len(targets)
        self.stumps = []
        for _ in range(self.n_estimators):
            residuals = [y - p for y, p in zip(targets, preds)]
            stump = _DecisionStump()
            stump.fit(rows, residuals)
            self.stumps.append(stump)
            preds = [
                p + self.learning_rate * stump.predict(row)
                for p, row in zip(preds, rows)
            ]

    def predict(self, row: Sequence[float]) -> float:
        score = self.base_score
        for stump in self.stumps:
            score += self.learning_rate * stump.predict(row)
        return score


class P2LatencyModel:
    """Predicts log10(next-window p99) per candidate strategy; lowest prediction wins."""

    def __init__(self, model_kind: str, ridge: float = 1.0) -> None:
        self.model_kind = model_kind.upper()
        self.ridge = ridge
        self.rows: List[List[float]] = []
        self.targets: List[float] = []
        self.observed_strategies: set[str] = set()
        self.estimator: Any = None
        self.pretrained: bool = False

    def load_estimator(self, estimator: Any) -> None:
        self.estimator = estimator
        self.pretrained = True

    def observe(
        self, features: Sequence[float], strategy: str, next_p99_ms: float
    ) -> None:
        if self.pretrained or strategy not in SAFE_STRATEGIES:
            return
        self.rows.append(model_input_row(features, strategy))
        self.targets.append(math.log10(max(float(next_p99_ms), 1.0)))
        self.observed_strategies.add(strategy)
        self._fit_online()

    def _fit_online(self) -> None:
        if len(self.rows) < 2:
            return
        if self.model_kind == "RIDGE":
            if SkRidge is not None and np is not None:
                model = SkRidge(alpha=self.ridge)
                model.fit(np.asarray(self.rows, dtype=float), np.asarray(self.targets, dtype=float))
                self.estimator = model
            else:
                model = _PureRidgePredictor(alpha=self.ridge)
                model.fit(self.rows, self.targets)
                self.estimator = model
        elif self.model_kind == "RF":
            if SkRandomForestRegressor is not None and np is not None:
                model = SkRandomForestRegressor(
                    n_estimators=40, max_depth=8, random_state=42
                )
                model.fit(np.asarray(self.rows, dtype=float), np.asarray(self.targets, dtype=float))
                self.estimator = model
            else:
                model = _PureBaggedStumpsPredictor()
                model.fit(self.rows, self.targets)
                self.estimator = model
        elif self.model_kind == "XGB":
            if SkXGBRegressor is not None and np is not None:
                model = SkXGBRegressor(
                    n_estimators=40,
                    max_depth=4,
                    learning_rate=0.1,
                    subsample=0.9,
                    random_state=42,
                    verbosity=0,
                )
                model.fit(np.asarray(self.rows, dtype=float), np.asarray(self.targets, dtype=float))
                self.estimator = model
            else:
                model = _PureBoostedStumpsPredictor()
                model.fit(self.rows, self.targets)
                self.estimator = model
        else:
            raise ValueError(f"Unsupported P2 model kind: {self.model_kind}")

    def has_model(self) -> bool:
        return self.estimator is not None

    def scores(self, features: Sequence[float]) -> Dict[str, float]:
        """Return -predicted_log10(p99) scores so higher score = lower predicted p99."""
        if self.estimator is None:
            return {arm: 0.0 for arm in SAFE_STRATEGIES}
        candidates = (
            SAFE_STRATEGIES
            if self.pretrained or not self.observed_strategies
            else tuple(arm for arm in SAFE_STRATEGIES if arm in self.observed_strategies)
        )
        scores: Dict[str, float] = {}
        for arm in candidates:
            row = model_input_row(features, arm)
            if np is not None and hasattr(self.estimator, "predict") and not isinstance(
                self.estimator,
                (_PureRidgePredictor, _PureBaggedStumpsPredictor, _PureBoostedStumpsPredictor),
            ):
                pred_log_p99 = float(
                    self.estimator.predict(np.asarray([row], dtype=float))[0]
                )
            else:
                pred_log_p99 = float(self.estimator.predict(row))
            scores[arm] = -pred_log_p99
        return scores


class PolicyEngine:
    def __init__(
        self,
        alpha: float = 0.5,
        ridge: float = 1.0,
        random_source: Optional[random.Random] = None,
        fixed_strategy: str = FALLBACK_STRATEGY,
        model_dir: Optional[Path] = None,
    ) -> None:
        self.fixed_strategy = (
            fixed_strategy if fixed_strategy in SAFE_STRATEGIES else FALLBACK_STRATEGY
        )
        self.linucb = LinUCB(alpha=alpha, ridge=ridge)
        self.p2a_ridge = P2LatencyModel("RIDGE", ridge=ridge)
        self.p2b_rf = P2LatencyModel("RF")
        self.p2c_xgb = P2LatencyModel("XGB")
        self.random = random_source or random.Random()
        if model_dir is not None:
            self.load_models(model_dir)

    def load_models(self, model_dir: Path) -> None:
        if joblib is None or not model_dir.exists():
            return
        mapping = (
            ("p2a_ridge.joblib", self.p2a_ridge),
            ("p2b_rf.joblib", self.p2b_rf),
            ("p2c_xgb.joblib", self.p2c_xgb),
        )
        for filename, target_model in mapping:
            path = model_dir / filename
            if path.exists():
                target_model.load_estimator(joblib.load(path))

    def observe(
        self,
        arm: str,
        features: Sequence[float],
        reward_value: float,
        p99_ms: Optional[float] = None,
    ) -> None:
        if arm not in SAFE_STRATEGIES:
            return
        self.linucb.update(arm, features, reward_value)
        if p99_ms is not None:
            self.p2a_ridge.observe(features, arm, p99_ms)
            self.p2b_rf.observe(features, arm, p99_ms)
            self.p2c_xgb.observe(features, arm, p99_ms)

    def recommend(
        self,
        policy: str,
        context: Mapping[str, Any],
    ) -> Tuple[str, Dict[str, float], str]:
        policy = policy.upper()
        if policy == "P0":
            return self.fixed_strategy, {self.fixed_strategy: 1.0}, "fixed-safe-baseline"
        if policy == "P1":
            high_load = (
                context.get("request_rate", 0.0) >= context.get("threshold_rps", 50.0)
                or context.get("p95_ms", 0.0) >= context.get("threshold_p95_ms", 500.0)
                or context.get("conflict_rate", 0.0)
                >= context.get("threshold_conflict_rate", 0.25)
            )
            scores = {"OPTIMISTIC": 1.0, "REDIS": 0.0}
            if high_load:
                scores["OPTIMISTIC"], scores["REDIS"] = 0.0, 1.0
            return ("REDIS" if high_load else "OPTIMISTIC"), scores, "threshold"

        features = feature_vector(context)
        if policy == "P2A":
            if not self.p2a_ridge.has_model():
                return FALLBACK_STRATEGY, {FALLBACK_STRATEGY: 0.0}, "ridge-no-observations"
            scores = self.p2a_ridge.scores(features)
            return max(scores, key=scores.get), scores, "ridge-log-p99"
        if policy == "P2B":
            if not self.p2b_rf.has_model():
                return FALLBACK_STRATEGY, {FALLBACK_STRATEGY: 0.0}, "rf-no-observations"
            scores = self.p2b_rf.scores(features)
            return max(scores, key=scores.get), scores, "random-forest-log-p99"
        if policy == "P2C":
            if not self.p2c_xgb.has_model():
                return FALLBACK_STRATEGY, {FALLBACK_STRATEGY: 0.0}, "xgb-no-observations"
            scores = self.p2c_xgb.scores(features)
            return max(scores, key=scores.get), scores, "xgboost-log-p99"
        if policy == "P3":
            if not any(self.linucb.samples.values()):
                return FALLBACK_STRATEGY, {FALLBACK_STRATEGY: 0.0}, "linucb-no-observations"
            scores = self.linucb.scores(features)
            return max(scores, key=scores.get), scores, "linucb"
        if policy == "RANDOM":
            arm = self.random.choice(SAFE_STRATEGIES)
            return arm, {arm: 1.0}, "uniform-random"
        raise ValueError(f"Unknown policy: {policy}")


def switch_decision(
    recommendation: str,
    scores: Mapping[str, float],
    current: Optional[str],
    current_since: float,
    now: float,
    minimum_dwell_seconds: float,
    minimum_delta: float,
) -> Tuple[str, bool, float]:
    if current not in SAFE_STRATEGIES:
        return recommendation, recommendation != current, float("inf")
    if recommendation == current:
        return current, False, 0.0
    margin = scores.get(recommendation, 0.0) - scores.get(current, 0.0)
    if now - current_since < minimum_dwell_seconds or margin < minimum_delta:
        return current, False, margin
    return recommendation, True, margin


def empirical_quantile(values: Iterable[float], quantile: float) -> float:
    ordered = sorted(values)
    if not ordered:
        return 0.0
    index = min(max(math.ceil(quantile * len(ordered)) - 1, 0), len(ordered) - 1)
    return ordered[index]
