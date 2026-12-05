import argparse
import json
import tempfile
import unittest
from pathlib import Path

import experiment_runner


def runner_args(exp):
    return argparse.Namespace(
        exp=exp,
        load_levels=None,
        users=1000,
        seed=42,
        venue_size=1000,
        strategy=None,
        policy=None,
        skew=None,
        instances=None,
        fault=None,
        reps=None,
        exclude_s6=False,
        training_load_levels="100,500,1000",
        training_zipf_exponents="0.5,1.5",
        zipf_exponent=1.0,
        e4_phase_users="10,100,300,100,10",
        load_model="arrival-rate",
    )


class ExperimentRunnerTests(unittest.TestCase):
    def test_paper_matrix_run_counts(self):
        self.assertEqual(len(experiment_runner.planned_runs(runner_args("E1"))), 320)
        self.assertEqual(len(experiment_runner.planned_runs(runner_args("E2"))), 125)
        self.assertEqual(len(experiment_runner.planned_runs(runner_args("E3"))), 120)
        self.assertEqual(len(experiment_runner.planned_runs(runner_args("E4"))), 100)
        self.assertEqual(len(experiment_runner.planned_runs(runner_args("TRAIN"))), 150)
        self.assertEqual(
            len(experiment_runner.planned_runs(runner_args("V4-PILOT"))), 80
        )

    def test_v4_pilot_is_randomized_index_off_s0_s1_vu_matrix(self):
        args = runner_args("V4-PILOT")
        first = experiment_runner.planned_runs(args)
        second = experiment_runner.planned_runs(runner_args("V4-PILOT"))

        self.assertEqual(first, second)
        self.assertEqual(
            {
                (run["strategy"], run["instances"], run["skew"])
                for run in first
            },
            {
                (strategy, instances, skew)
                for strategy in ("S0", "S1")
                for instances in (1, 3)
                for skew in ("uniform", "zipf")
            },
        )
        self.assertTrue(all(run["policy"] == "index-off" for run in first))
        self.assertTrue(all(run["load_model"] == "vus" for run in first))
        self.assertTrue(
            all(
                sum(
                    (run["strategy"], run["instances"], run["skew"]) == condition
                    for run in first
                )
                == 10
                for condition in {
                    (run["strategy"], run["instances"], run["skew"])
                    for run in first
                }
            )
        )

    def test_reduced_matrices_omit_only_s6(self):
        args_by_exp = {}
        for exp in ("E1", "E2", "E3", "E4"):
            args = runner_args(exp)
            args.exclude_s6 = True
            args_by_exp[exp] = experiment_runner.planned_runs(args)

        self.assertEqual(len(args_by_exp["E1"]), 280)
        self.assertEqual(len(args_by_exp["E2"]), 100)
        self.assertEqual(len(args_by_exp["E3"]), 100)
        self.assertEqual(len(args_by_exp["E4"]), 90)
        self.assertFalse(any(run["strategy"] == "P0-S6" for run in args_by_exp["E4"]))

    def test_e4_uses_held_out_unique_seeds_and_configured_defaults(self):
        runs = experiment_runner.planned_runs(runner_args("E4"))
        self.assertEqual(
            {run["strategy"] for run in runs},
            {
                "P0-S2", "P0-S3", "P0-S4", "P0-S5", "P0-S6",
                "P1", "P2A", "P2B", "P2C", "P3",
            },
        )
        self.assertTrue(
            all(
                sum(run["strategy"] == condition for run in runs) == 10
                for condition in {run["strategy"] for run in runs}
            )
        )
        self.assertEqual(len({run["seed"] for run in runs}), 100)
        self.assertTrue(all(run["seed"] >= experiment_runner.E4_HELD_OUT_SEED_OFFSET for run in runs))
        self.assertTrue(all(run["seed_split"] == "held-out" for run in runs))
        self.assertTrue(all(run["policy"] == "index-on" for run in runs))
        self.assertTrue(all(run["instances"] == 3 for run in runs))
        self.assertTrue(all(run["skew"] == "zipf" for run in runs))
        self.assertTrue(all(run["zipf_exponent"] == 1.0 for run in runs))
        self.assertTrue(all(run["phase_users"] == (10, 100, 300, 100, 10) for run in runs))
        self.assertTrue(all(run["hot_set_shift"] for run in runs))

    def test_e4_requires_five_positive_phase_user_counts(self):
        args = runner_args("E4")
        args.e4_phase_users = "10,100,300"
        with self.assertRaisesRegex(ValueError, "--e4-phase-users"):
            experiment_runner.planned_runs(args)

    def test_training_is_random_policy_with_disjoint_workload_seeds(self):
        training_runs = experiment_runner.planned_runs(runner_args("TRAIN"))
        evaluation_runs = experiment_runner.planned_runs(runner_args("E4"))
        self.assertEqual(len(training_runs), 150)
        self.assertEqual(len({run["seed"] for run in training_runs}), 150)
        self.assertFalse(
            {run["seed"] for run in training_runs}
            & {run["seed"] for run in evaluation_runs}
        )
        self.assertTrue(all(run["selector_policy"] == "RANDOM" for run in training_runs))
        self.assertTrue(all(run["seed_split"] == "training" for run in training_runs))

    def test_randomized_order_is_repeatable_from_batch_seed(self):
        first = experiment_runner.planned_runs(runner_args("E1"))
        second = experiment_runner.planned_runs(runner_args("E1"))
        self.assertEqual(first, second)
        self.assertEqual(len({run["strategy"] for run in first}), 8)

    def test_vu_load_model_is_recorded_for_e1_runs(self):
        args = runner_args("E1")
        args.load_model = "vus"
        runs = experiment_runner.planned_runs(args)
        self.assertTrue(all(run["load_model"] == "vus" for run in runs))

    def test_e4_randomized_order_is_repeatable_from_batch_seed(self):
        first = experiment_runner.planned_runs(runner_args("E4"))
        second = experiment_runner.planned_runs(runner_args("E4"))
        self.assertEqual(first, second)

    def test_summary_schema_matches_paper_columns(self):
        self.assertEqual(
            experiment_runner.SUMMARY_COLUMNS,
            (
                "run_id", "exp", "strategy", "policy", "seed", "users",
                "venue_size", "skew", "instances", "fault", "violations",
                "throughput", "hold_p50", "hold_p95", "hold_p99",
                "rejected_p50", "rejected_p95", "rejected_p99", "count_409",
                "count_5xx", "timeouts", "fcfs_fidelity", "recovery_time",
                "orphaned_holds", "git_commit", "start_time",
            ),
        )

    def test_summary_marks_recovery_time_not_applicable_without_fault(self):
        run = {
            "exp": "E1",
            "strategy": "S4",
            "policy": "index-on",
            "seed": 42,
            "users": 10,
            "venue_size": 10,
            "skew": "uniform",
            "instances": 1,
            "fault": "none",
        }
        with tempfile.TemporaryDirectory() as directory:
            summary_path = Path(directory) / "summary.json"
            output_path = Path(directory) / "k6-output.json"
            summary_path.write_text(json.dumps({"metrics": {}}), encoding="utf-8")
            output_path.write_text("", encoding="utf-8")
            row = experiment_runner.summarize(
                summary_path,
                output_path,
                run,
                "run-1",
                "2026-01-01T00:00:00Z",
                1.0,
                0,
                0,
                "commit",
            )
        self.assertEqual(row["recovery_time"], "n/a")
        self.assertEqual(tuple(row), experiment_runner.SUMMARY_COLUMNS)

    def test_k6_summary_metrics_use_flat_values(self):
        summary = {
            "metrics": {
                "successful_reservations": {"count": 10, "rate": 0.4},
                "successful_hold_latency": {
                    "med": 5.0,
                    "p(95)": 8.0,
                    "p(99)": 9.0,
                },
            }
        }
        self.assertEqual(
            experiment_runner.metric_count(summary, "successful_reservations"),
            10,
        )
        self.assertEqual(
            experiment_runner.metric_value(
                summary, "successful_reservations", "rate"
            ),
            0.4,
        )
        self.assertEqual(
            experiment_runner.percentile(summary, "successful_hold_latency", "50"),
            5.0,
        )
        self.assertEqual(
            experiment_runner.percentile(summary, "successful_hold_latency", "95"),
            8.0,
        )

    def test_fcfs_uses_server_arrival_order_for_each_contested_seat(self):
        points = [
            ("seat-a", "201", 100),
            ("seat-a", "409", 200),
            ("seat-b", "409", 300),
            ("seat-b", "201", 400),
        ]
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "k6-output.json"
            with output.open("w", encoding="utf-8") as handle:
                for seat_id, outcome, value in points:
                    handle.write(
                        json.dumps(
                            {
                                "metric": "fcfs_server_arrival_nanos",
                                "data": {
                                    "value": value,
                                    "tags": {
                                        "seat_id": seat_id,
                                        "outcome": outcome,
                                    },
                                },
                            }
                        )
                        + "\n"
                    )
            self.assertEqual(experiment_runner.fcfs_fidelity(output), 0.5)

    def test_s6_and_e4_strategy_header_resolution_and_split_manifest(self):
        self.assertEqual(
            experiment_runner.resolve_run_strategy_header({"lock_strategy": "S6"}),
            "QUEUE_SERIALIZED",
        )
        self.assertEqual(
            experiment_runner.resolve_run_strategy_header({"lock_strategy": None}),
            "",
        )
        e4_runs = experiment_runner.planned_runs(runner_args("E4"))
        with tempfile.TemporaryDirectory() as directory:
            exp_dir = Path(directory) / "E4"
            experiment_runner.persist_split_manifest(exp_dir, e4_runs, "E4")
            manifest = json.loads((exp_dir / "split_manifest.json").read_text(encoding="utf-8"))
        self.assertEqual(manifest["exp"], "E4")
        self.assertEqual(manifest["run_count"], 100)
        self.assertEqual(manifest["seed_split"], "held-out")
        self.assertGreaterEqual(manifest["min_seed"], experiment_runner.E4_HELD_OUT_SEED_OFFSET)


if __name__ == "__main__":
    unittest.main()
