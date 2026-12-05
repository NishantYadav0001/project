import random
import unittest

from selector.policies import (
    FALLBACK_STRATEGY,
    FEATURE_DIMENSION,
    LinUCB,
    PolicyEngine,
    empirical_quantile,
    feature_vector,
    reward,
    seat_skew_metrics,
    switch_decision,
)


class PolicyTests(unittest.TestCase):
    def test_paper_reward_is_clipped_to_minus_two_zero(self):
        self.assertAlmostEqual(reward(0.0, 0.0, slo_ms=500.0, lambda_err=2.0), 0.0)
        self.assertAlmostEqual(reward(250.0, 0.0, slo_ms=500.0, lambda_err=2.0), -0.5)
        self.assertAlmostEqual(reward(2000.0, 1.0, slo_ms=500.0, lambda_err=2.0), -2.0)

    def test_seat_skew_and_feature_vector_dimensions(self):
        top1_uniform, entropy_uniform = seat_skew_metrics({"1": 10, "2": 10, "3": 10, "4": 10})
        top1_skewed, entropy_skewed = seat_skew_metrics({"1": 97, "2": 1, "3": 1, "4": 1})
        self.assertGreater(top1_skewed, top1_uniform)
        self.assertLess(entropy_skewed, entropy_uniform)
        features = feature_vector(
            {
                "request_rate": 50,
                "prev_request_rate": 25,
                "top1_seat_share": top1_skewed,
                "seat_entropy": entropy_skewed,
                "conflict_rate": 0.2,
                "available_fraction": 0.7,
                "db_lock_waits": 4,
                "prev_p99_ms": 120,
                "current_strategy": "REDIS",
            }
        )
        self.assertEqual(len(features), FEATURE_DIMENSION)

    def test_policies_p0_p1_p2abc_and_random(self):
        engine = PolicyEngine(random_source=random.Random(3), fixed_strategy="PESSIMISTIC")
        low = {"request_rate": 1, "p95_ms": 10, "conflict_rate": 0, "current_strategy": "OPTIMISTIC"}
        high = {"request_rate": 100, "p95_ms": 1000, "conflict_rate": 0.5, "current_strategy": "OPTIMISTIC"}
        self.assertEqual(engine.recommend("P0", low)[0], "PESSIMISTIC")
        self.assertEqual(engine.recommend("P1", low)[0], "OPTIMISTIC")
        self.assertEqual(engine.recommend("P1", high)[0], "REDIS")
        self.assertEqual(engine.recommend("P2A", high)[0], FALLBACK_STRATEGY)
        self.assertEqual(engine.recommend("P2B", high)[0], FALLBACK_STRATEGY)
        self.assertEqual(engine.recommend("P2C", high)[0], FALLBACK_STRATEGY)

        # Feed observations where REDIS has lower p99 than OPTIMISTIC
        features = feature_vector(high)
        engine.observe("OPTIMISTIC", features, -1.5, p99_ms=900.0)
        engine.observe("OPTIMISTIC", features, -1.6, p99_ms=950.0)
        engine.observe("REDIS", features, -0.2, p99_ms=90.0)
        engine.observe("REDIS", features, -0.2, p99_ms=100.0)
        self.assertEqual(engine.recommend("P2A", high)[0], "REDIS")
        self.assertEqual(engine.recommend("P2B", high)[0], "REDIS")
        self.assertEqual(engine.recommend("P2C", high)[0], "REDIS")
        self.assertIn(
            engine.recommend("RANDOM", low)[0],
            {"OPTIMISTIC", "PESSIMISTIC", "CONSTRAINT", "REDIS", "QUEUE_SERIALIZED"},
        )

    def test_linucb_scores_and_updates_each_arm(self):
        model = LinUCB(alpha=0.2)
        features = feature_vector({"request_rate": 20, "prev_p99_ms": 100, "current_strategy": "REDIS"})
        before = model.scores(features)
        model.update("REDIS", features, -0.1)
        model.update("OPTIMISTIC", features, -1.8)
        after = model.scores(features)
        self.assertGreater(after["REDIS"], after["OPTIMISTIC"])
        self.assertNotEqual(after["REDIS"], before["REDIS"])

    def test_hysteresis_enforces_minimum_dwell_and_delta(self):
        self.assertEqual(
            switch_decision("REDIS", {"REDIS": 1, "CONSTRAINT": 0}, "CONSTRAINT", 10, 15, 10, 0.05),
            ("CONSTRAINT", False, 1),
        )
        self.assertEqual(
            switch_decision("REDIS", {"REDIS": 0.04, "CONSTRAINT": 0}, "CONSTRAINT", 10, 30, 10, 0.05),
            ("CONSTRAINT", False, 0.04),
        )
        self.assertEqual(
            switch_decision("REDIS", {"REDIS": 0.1, "CONSTRAINT": 0}, "CONSTRAINT", 10, 30, 10, 0.05),
            ("REDIS", True, 0.1),
        )

    def test_empirical_quantile(self):
        self.assertEqual(empirical_quantile([4, 1, 3, 2], 0.95), 4)


if __name__ == "__main__":
    unittest.main()
