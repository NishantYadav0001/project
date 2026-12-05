import csv
import json
import tempfile
import unittest
from pathlib import Path

from analyze_results import holm_adjust, load_summary, make_analyses


FIXTURE = Path(__file__).resolve().parents[1] / "results" / "fixtures" / "synthetic_summary.csv"


class AnalyzeResultsFixtureTest(unittest.TestCase):
    def test_synthetic_fixture_analysis_outputs_expected_groups(self):
        rows, dataset_type = load_summary(FIXTURE)
        statistics, comparisons, regret = make_analyses(rows, resamples=10_000, seed=7)

        self.assertEqual(dataset_type, "synthetic_fixture")
        self.assertEqual(len(rows), 24)
        self.assertEqual(len(statistics), 18)
        self.assertEqual(len(comparisons), 18)
        self.assertEqual(len(regret), 18)
        self.assertTrue(all(result["n"] == 4 for result in statistics))
        self.assertTrue(all(0 <= result["holm_adjusted_p_value"] <= 1 for result in comparisons))
        self.assertTrue(all(result["absolute_regret"] >= 0 for result in regret))

    def test_bootstrap_results_are_repeatable(self):
        rows, _ = load_summary(FIXTURE)
        first = make_analyses(rows, resamples=500, seed=19)
        second = make_analyses(rows, resamples=500, seed=19)
        self.assertEqual(first, second)

    def test_holm_step_down_is_monotone_in_sorted_order(self):
        adjusted = holm_adjust([0.03, 0.01, 0.2])
        self.assertEqual(adjusted, [0.06, 0.03, 0.2])

    def test_runner_csv_uses_run_summaries_and_groups_matching_conditions(self):
        columns = (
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
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            input_path = root / "summary.csv"
            observations = []
            for strategy in ("S0", "S1"):
                for replicate in (1, 2):
                    run_id = f"{strategy}-{replicate}"
                    observations.append(
                        {
                            "exp": "V4-PILOT",
                            "run_id": run_id,
                            "strategy": strategy,
                            "policy": "index-off",
                            "seed": str(replicate),
                            "users": "100",
                            "venue_size": "1000",
                            "skew": "uniform",
                            "instances": "1",
                            "fault": "none",
                            "throughput": "12.5",
                            "hold_p95": "30",
                            "count_409": "8",
                        }
                    )
                    run_directory = root / run_id
                    run_directory.mkdir()
                    (run_directory / "k6-summary.json").write_text(
                        json.dumps(
                            {
                                "metrics": {
                                    "http_req_failed": {"passes": 10},
                                    "http_reqs": {"count": 100},
                                }
                            }
                        ),
                        encoding="utf-8",
                    )
            with input_path.open("w", newline="", encoding="utf-8") as file:
                writer = csv.DictWriter(file, fieldnames=columns)
                writer.writeheader()
                writer.writerows(observations)

            rows, dataset_type = load_summary(input_path)

        self.assertEqual(dataset_type, "experimental")
        self.assertEqual(len(rows), 4)
        self.assertEqual(len({row["phase"] for row in rows}), 1)
        self.assertEqual(
            {row["unexpected_failure_rate"] for row in rows},
            {0.02},
        )
        self.assertEqual(len(make_analyses(rows, resamples=20, seed=3)[0]), 6)


if __name__ == "__main__":
    unittest.main()
