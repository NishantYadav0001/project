from __future__ import annotations

import asyncio
import json
import logging
import os
import time
from collections import Counter, defaultdict, deque
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Any, Deque, Dict, List, Optional, Tuple

from fastapi import FastAPI, HTTPException, Query
from redis.asyncio import Redis

from policies import (
    FALLBACK_STRATEGY,
    SAFE_STRATEGIES,
    PolicyEngine,
    empirical_quantile,
    feature_vector,
    reward,
    seat_skew_metrics,
    switch_decision,
)

logging.basicConfig(level=os.getenv("LOG_LEVEL", "INFO"))
LOGGER = logging.getLogger("selector")

REDIS_URL = os.getenv("REDIS_URL", "redis://localhost:6379/0")
DECISION_KEY = "beslutning"
TELEMETRY_STREAM = "telemetry:requests"
DB_METRICS_KEY = "telemetry:db_metrics"
POLICY = os.getenv("SELECTOR_POLICY", "P0").upper()
FIXED_STRATEGY = os.getenv("SELECTOR_FIXED_STRATEGY", FALLBACK_STRATEGY).upper()
MODEL_DIR = Path(os.getenv("SELECTOR_MODEL_DIR", "/app/models"))
WINDOW_SECONDS = float(os.getenv("SELECTOR_WINDOW_SECONDS", "1"))
DECISION_TTL_SECONDS = int(os.getenv("SELECTOR_DECISION_TTL_SECONDS", "10"))
MINIMUM_DWELL_SECONDS = float(os.getenv("SELECTOR_MINIMUM_DWELL_SECONDS", "10"))
MINIMUM_DELTA = float(os.getenv("SELECTOR_MINIMUM_DELTA", "0.05"))
TARGET_RPS = float(os.getenv("SELECTOR_TARGET_RPS", "100"))
LATENCY_CAP_MS = float(os.getenv("SELECTOR_LATENCY_CAP_MS", "5000"))
SLO_MS = float(os.getenv("SELECTOR_SLO_MS", "500"))
REWARD_LAMBDA = float(os.getenv("SELECTOR_REWARD_LAMBDA", "2.0"))
THRESHOLD_RPS = float(os.getenv("SELECTOR_THRESHOLD_RPS", "50"))
THRESHOLD_P95_MS = float(os.getenv("SELECTOR_THRESHOLD_P95_MS", "500"))
THRESHOLD_CONFLICT_RATE = float(os.getenv("SELECTOR_THRESHOLD_CONFLICT_RATE", "0.25"))
LINUCB_ALPHA = float(os.getenv("SELECTOR_LINUCB_ALPHA", "0.5"))
RIDGE_LAMBDA = float(os.getenv("SELECTOR_RIDGE_LAMBDA", "1.0"))

if POLICY not in {"P0", "P1", "P2A", "P2B", "P2C", "P3", "RANDOM"}:
    raise ValueError("SELECTOR_POLICY must be P0, P1, P2A, P2B, P2C, P3, or RANDOM.")
if WINDOW_SECONDS <= 0 or DECISION_TTL_SECONDS <= 3:
    raise ValueError("Selector window must be positive and decision TTL must exceed 3 seconds.")

engine = PolicyEngine(
    alpha=LINUCB_ALPHA,
    ridge=RIDGE_LAMBDA,
    fixed_strategy=FIXED_STRATEGY,
    model_dir=MODEL_DIR,
)
state: Dict[str, Any] = {
    "strategy": FIXED_STRATEGY if POLICY == "P0" else FALLBACK_STRATEGY,
    "policy": POLICY,
    "updated_at_epoch_s": 0.0,
    "telemetry": {"request_count": 0},
    "scores": {},
    "reason": "starting",
    "redis_ok": False,
}
switch_history: Deque[Dict[str, Any]] = deque(maxlen=500)


def decode_fields(fields: Dict[Any, Any]) -> Dict[str, str]:
    return {
        (key.decode() if isinstance(key, bytes) else str(key)):
        (value.decode() if isinstance(value, bytes) else str(value))
        for key, value in fields.items()
    }


def summarize_window(
    events: List[Dict[str, Any]],
    elapsed: float,
    prev_request_rate: float,
    prev_p99_ms: float,
    current_strategy: str,
    db_metrics: Dict[str, float],
) -> Tuple[Dict[str, Any], Dict[str, Any]]:
    latencies = [float(event["latency_ms"]) for event in events]
    errors = [event for event in events if int(event["status"]) >= 500]
    conflicts = [event for event in events if int(event["status"]) == 409]
    seat_counts: Counter = Counter()
    for event in events:
        raw_seats = event.get("seat_ids", "")
        if raw_seats:
            for seat_id in str(raw_seats).split(","):
                cleaned = seat_id.strip()
                if cleaned:
                    seat_counts[cleaned] += 1
    top1_share, seat_entropy = seat_skew_metrics(seat_counts)

    request_rate = len(events) / max(elapsed, 1e-9)
    p95_ms = empirical_quantile(latencies, 0.95)
    p99_ms = empirical_quantile(latencies, 0.99)
    context: Dict[str, Any] = {
        "request_rate": request_rate,
        "prev_request_rate": prev_request_rate,
        "top1_seat_share": top1_share,
        "seat_entropy": seat_entropy,
        "p95_ms": p95_ms,
        "p99_ms": p99_ms,
        "prev_p99_ms": prev_p99_ms,
        "server_error_rate": len(errors) / max(len(events), 1),
        "conflict_rate": len(conflicts) / max(len(events), 1),
        "available_fraction": db_metrics.get("available_fraction", 1.0),
        "db_lock_waits": db_metrics.get("db_lock_waits", 0.0),
        "current_strategy": current_strategy,
        "target_rps": TARGET_RPS,
        "latency_cap_ms": LATENCY_CAP_MS,
        "threshold_rps": THRESHOLD_RPS,
        "threshold_p95_ms": THRESHOLD_P95_MS,
        "threshold_conflict_rate": THRESHOLD_CONFLICT_RATE,
    }
    per_arm: Dict[str, List[Dict[str, Any]]] = defaultdict(list)
    for event in events:
        arm = event.get("strategy", "")
        if arm in SAFE_STRATEGIES:
            per_arm[arm].append(event)

    arm_results: Dict[str, Dict[str, Any]] = {}
    features = feature_vector(context)
    for arm, observations in per_arm.items():
        successful = sum(200 <= int(event["status"]) < 300 for event in observations)
        arm_errors = sum(int(event["status"]) >= 500 for event in observations)
        arm_p95 = empirical_quantile(
            (float(event["latency_ms"]) for event in observations), 0.95
        )
        arm_p99 = empirical_quantile(
            (float(event["latency_ms"]) for event in observations), 0.99
        )
        arm_reward = reward(
            arm_p99,
            arm_errors / len(observations),
            SLO_MS,
            REWARD_LAMBDA,
        )
        engine.observe(arm, features, arm_reward, p99_ms=arm_p99)
        arm_results[arm] = {
            "requests": len(observations),
            "successful_requests": successful,
            "p95_ms": arm_p95,
            "p99_ms": arm_p99,
            "server_error_rate": arm_errors / len(observations),
            "reward": arm_reward,
        }
    return {
        "request_count": len(events),
        "request_rate": request_rate,
        "prev_request_rate": prev_request_rate,
        "top1_seat_share": top1_share,
        "seat_entropy": seat_entropy,
        "p95_ms": p95_ms,
        "p99_ms": p99_ms,
        "available_fraction": context["available_fraction"],
        "db_lock_waits": context["db_lock_waits"],
        "server_error_rate": context["server_error_rate"],
        "conflict_rate": context["conflict_rate"],
        "arms": arm_results,
    }, context


async def read_db_metrics(client: Redis) -> Dict[str, float]:
    try:
        raw = await client.get(DB_METRICS_KEY)
        if not raw:
            return {"available_fraction": 1.0, "db_lock_waits": 0.0}
        parsed = json.loads(raw)
        return {
            "available_fraction": float(parsed.get("available_fraction", 1.0)),
            "db_lock_waits": float(parsed.get("db_lock_waits", 0.0)),
        }
    except Exception:
        return {"available_fraction": 1.0, "db_lock_waits": 0.0}


async def collector_loop() -> None:
    client = Redis.from_url(REDIS_URL, decode_responses=True)
    last_id = "0-0"
    events: List[Dict[str, Any]] = []
    interval_started = time.monotonic()
    next_decision = interval_started
    entries_since_trim = 0
    current: Optional[str] = FIXED_STRATEGY if POLICY == "P0" else FALLBACK_STRATEGY
    current_since = interval_started
    rate_history: Deque[Tuple[float, float]] = deque(maxlen=32)
    prev_p99_ms = 0.0
    last_telemetry: Dict[str, Any] = {"request_count": 0}
    try:
        while True:
            try:
                batches = await client.xread(
                    {TELEMETRY_STREAM: last_id},
                    count=1000,
                    block=max(100, int(min(WINDOW_SECONDS, 1.0) * 1000)),
                )
                for _, entries in batches:
                    for entry_id, fields in entries:
                        last_id = entry_id
                        entries_since_trim += 1
                        try:
                            event = decode_fields(fields)
                            if event.get("strategy") in SAFE_STRATEGIES:
                                event["latency_ms"] = max(0.0, float(event["latency_ms"]))
                                event["status"] = int(event["status"])
                                events.append(event)
                        except (KeyError, TypeError, ValueError):
                            LOGGER.warning("Discarding malformed telemetry entry %s", entry_id)
                now = time.monotonic()
                if entries_since_trim >= 5000:
                    await client.xtrim(TELEMETRY_STREAM, maxlen=50000, approximate=True)
                    entries_since_trim = 0
                if now >= next_decision:
                    db_metrics = await read_db_metrics(client)
                    if events:
                        elapsed = max(now - interval_started, 1e-9)
                        prev_rate = 0.0
                        for ts, past_rate in rate_history:
                            if now - ts <= 5.5:
                                prev_rate = past_rate
                                break
                        last_telemetry, context = summarize_window(
                            events,
                            elapsed,
                            prev_rate,
                            prev_p99_ms,
                            current or FALLBACK_STRATEGY,
                            db_metrics,
                        )
                        rate_history.append((now, context["request_rate"]))
                        prev_p99_ms = context["p99_ms"]
                        candidate, scores, model = engine.recommend(POLICY, context)
                        if POLICY == "P0" or POLICY == "RANDOM":
                            changed = candidate != current
                            current = candidate
                            margin = 0.0
                        elif current is None:
                            current, changed, margin = candidate, True, float("inf")
                        else:
                            previous = current
                            current, changed, margin = switch_decision(
                                candidate,
                                scores,
                                current,
                                current_since,
                                now,
                                MINIMUM_DWELL_SECONDS,
                                MINIMUM_DELTA,
                            )
                            if changed:
                                switch_record = {
                                    "timestamp_epoch_s": time.time(),
                                    "policy": POLICY,
                                    "from_strategy": previous,
                                    "to_strategy": current,
                                    "margin": margin,
                                    "reason": model,
                                    "p99_ms": prev_p99_ms,
                                    "request_rate": context["request_rate"],
                                }
                                switch_history.append(switch_record)
                                LOGGER.info("Selector switch: %s", json.dumps(switch_record))
                        if changed:
                            current_since = now
                        state.update(
                            {
                                "strategy": current,
                                "policy": POLICY,
                                "updated_at_epoch_s": time.time(),
                                "telemetry": last_telemetry,
                                "scores": scores,
                                "reason": model,
                                "switch_margin": margin,
                                "redis_ok": True,
                            }
                        )
                    elif POLICY == "P0":
                        state["strategy"] = FIXED_STRATEGY
                        state["updated_at_epoch_s"] = time.time()
                    try:
                        await client.set(
                            DECISION_KEY,
                            json.dumps(state, separators=(",", ":")),
                            ex=DECISION_TTL_SECONDS,
                        )
                        state["redis_ok"] = True
                    except Exception:
                        state["redis_ok"] = False
                        LOGGER.exception("Unable to publish selector decision")
                    events.clear()
                    interval_started = now
                    next_decision = now + WINDOW_SECONDS
            except asyncio.CancelledError:
                raise
            except Exception:
                state["redis_ok"] = False
                LOGGER.exception("Telemetry collection failed; retrying")
                await asyncio.sleep(1)
    finally:
        await client.aclose()


@asynccontextmanager
async def lifespan(_: FastAPI):
    task = asyncio.create_task(collector_loop())
    try:
        yield
    finally:
        task.cancel()
        try:
            await task
        except asyncio.CancelledError:
            pass


app = FastAPI(title="Strategy Selector", version="1.0.0", lifespan=lifespan)


@app.get("/health")
async def health() -> Dict[str, Any]:
    if not state["redis_ok"]:
        raise HTTPException(status_code=503, detail="Redis selector pipeline unavailable")
    return {"status": "UP", "redis": "UP", "policy": POLICY}


@app.get("/decision")
async def decision() -> Dict[str, Any]:
    return dict(state)


@app.get("/switches")
async def switches() -> Dict[str, Any]:
    return {"policy": POLICY, "switches": list(switch_history)}


@app.post("/reload-models")
async def reload_models() -> Dict[str, Any]:
    engine.load_models(MODEL_DIR)
    return {
        "status": "reloaded",
        "model_dir": str(MODEL_DIR),
        "p2a_ready": engine.p2a_ridge.has_model(),
        "p2b_ready": engine.p2b_rf.has_model(),
        "p2c_ready": engine.p2c_xgb.has_model(),
    }


@app.get("/telemetry")
async def telemetry() -> Dict[str, Any]:
    return {
        "window_seconds": WINDOW_SECONDS,
        "policy": POLICY,
        "metrics": state["telemetry"],
    }


@app.get("/telemetry/events")
async def telemetry_events(
    limit: int = Query(1000, ge=1, le=10000),
    start_id: str = Query("-", min_length=1),
) -> Dict[str, Any]:
    client = Redis.from_url(REDIS_URL, decode_responses=True)
    try:
        rows = await client.xrange(
            TELEMETRY_STREAM,
            min=start_id,
            max="+",
            count=limit,
        )
        return {
            "events": [
                {"id": entry_id, **decode_fields(fields)}
                for entry_id, fields in rows
            ],
            "next_start_id": rows[-1][0] if rows else None,
        }
    except Exception as error:
        raise HTTPException(status_code=503, detail="Unable to read telemetry stream") from error
    finally:
        await client.aclose()
