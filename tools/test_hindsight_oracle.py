import unittest

from hindsight_oracle import evaluate


class HindsightOracleTests(unittest.TestCase):
    def test_computes_only_from_supplied_events(self):
        events = [
            {
                "strategy": "REDIS",
                "status": 201,
                "latency_ms": 100,
                "timestamp_epoch_ms": 1000,
            },
            {
                "strategy": "CONSTRAINT",
                "status": 500,
                "latency_ms": 5000,
                "timestamp_epoch_ms": 1200,
            },
        ]
        result = evaluate(events, window_seconds=5, target_rps=1, latency_cap_ms=5000)
        self.assertEqual(result["event_count"], 2)
        self.assertEqual(result["window_count"], 1)
        self.assertEqual(result["windows"][0]["hindsight_best_observed_arm"], "REDIS")
        self.assertEqual(result["oracle_action_counts"], {"REDIS": 1})

    def test_empty_input_reports_no_result_instead_of_fabricating_scores(self):
        result = evaluate([], window_seconds=5, target_rps=100, latency_cap_ms=5000)
        self.assertEqual(result["event_count"], 0)
        self.assertIsNone(result["mean_hindsight_reward"])
        self.assertEqual(result["windows"], [])


if __name__ == "__main__":
    unittest.main()
