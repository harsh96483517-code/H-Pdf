import importlib.util
import tempfile
import unittest
from pathlib import Path

RUNNER_DIR = Path(__file__).resolve().parents[1]


def load(name):
    spec = importlib.util.spec_from_file_location(name.replace("-", "_"), RUNNER_DIR / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class PerfCompareVerdictTests(unittest.TestCase):
    compare = load("perf-compare")

    def verdict(self, old, new, slack=10.0):
        return self.compare.verdict(old, new, slack, 1.15, 1.5)[0]

    def test_a_median_within_the_warn_limit_passes(self):
        self.assertEqual("pass", self.verdict([100, 100, 100], [110, 114, 300]))

    def test_a_median_above_the_warn_limit_warns(self):
        self.assertEqual("WARN", self.verdict([100, 100, 100], [126, 126, 126]))

    def test_a_median_above_the_fail_limit_fails(self):
        self.assertEqual("FAIL", self.verdict([100, 100, 100], [161, 161, 161]))

    def test_a_side_that_could_not_run_is_not_judged(self):
        self.assertEqual("not judged", self.verdict([], [100]))
        self.assertEqual("not judged", self.verdict([100], []))

    def test_a_warning_does_not_fail_the_whole_table(self):
        metrics = [(key, label, unit, 0.0) for key, label, unit, _ in self.compare.METRICS]
        old = {key: [100.0] for key, _, _, _ in metrics}
        warned = dict(old, menu_open=[120.0])
        original = self.compare.METRICS
        self.compare.METRICS = metrics
        try:
            _, overall = self.compare.report("a.apk 1", old, "b.apk 2", warned, 1.15, 1.5)
            self.assertTrue(overall.startswith("WARN"))
            _, overall = self.compare.report("a.apk 1", old, "b.apk 2", dict(old, menu_open=[200.0]), 1.15, 1.5)
            self.assertTrue(overall.startswith("FAIL"))
        finally:
            self.compare.METRICS = original

    def test_a_burst_runs_from_its_first_frame_to_its_last_frame_drawn(self):
        frames = [(1_000_000_000, 1_008_000_000), (1_016_000_000, 1_031_000_000)]
        self.assertEqual(31.0, self.compare.burst_span(frames))

    def test_a_frame_long_after_the_first_is_not_part_of_the_burst(self):
        frames = [(1_000_000_000, 1_008_000_000), (1_300_000_000, 1_302_000_000)]
        self.assertEqual(8.0, self.compare.burst_span(frames))

    def test_no_frame_gives_no_burst(self):
        self.assertIsNone(self.compare.burst_span([]))

    def test_the_first_touch_screen_is_chosen_whatever_order_they_are_listed_in(self):
        listing = (
            'add device 1: /dev/input/event12\n  name:     "virtio_input_multi_touch_11"\n'
            "    ABS_MT_POSITION_X     : value 0, min 0, max 32767, fuzz 0\n"
            "    ABS_MT_POSITION_Y     : value 0, min 0, max 16383, fuzz 0\n"
            'add device 2: /dev/input/event2\n  name:     "virtio_input_multi_touch_1"\n'
            "    ABS_MT_POSITION_X     : value 0, min 0, max 1079, fuzz 0\n"
            "    ABS_MT_POSITION_Y     : value 0, min 0, max 2399, fuzz 0\n"
            'add device 3: /dev/input/event0\n  name:     "Power Button"\n'
        )

        class Listing:
            def shell(self, *arguments):
                return listing

        self.assertEqual(("/dev/input/event2", 1079, 2399), self.compare.touch_screen(Listing()))

    def test_a_device_without_a_touch_screen_has_none(self):
        class Listing:
            def shell(self, *arguments):
                return 'add device 1: /dev/input/event0\n  name:     "Power Button"\n'

        self.assertIsNone(self.compare.touch_screen(Listing()))

    def test_a_pinch_puts_two_fingers_down_moves_them_apart_and_lifts_both(self):
        commands = self.compare.pinch_commands(("/dev/input/event2", 1000, 2000), (500, 1000), (250, 500), 100, 200, 2)
        events = [command.split()[2:] for command in commands.split("; ") if command.startswith("sendevent")]
        self.assertEqual(["3", "54", "800"], events[3])
        self.assertEqual(["3", "54", "1200"], events[8])
        moves = [int(event[2]) for event in events if event[:2] == ["3", "54"]]
        self.assertEqual([800, 1200, 700, 1300, 600, 1400], moves)
        self.assertEqual(2, sum(1 for event in events if event == ["3", "57", "-1"]))
        self.assertEqual(["1", "330", "0"], events[-2])

    def test_the_total_time_is_read_from_the_start_report(self):
        self.assertEqual(412.0, self.compare.total_time("Status: ok\nTotalTime: 412\nWaitTime: 430\n"))
        self.assertIsNone(self.compare.total_time("Error: Activity class does not exist"))

    def test_every_metric_belongs_to_exactly_one_action(self):
        owners = [action for key, _, _, _ in self.compare.METRICS
                  for action, keys in self.compare.ACTION_METRICS.items() if key in keys]
        self.assertEqual(len(self.compare.METRICS), len(owners))
        self.assertEqual({name for name, _ in self.compare.ACTIONS}, set(self.compare.ACTION_METRICS))

    def test_the_header_names_both_files_and_versions(self):
        empty = {key: [] for key, _, _, _ in self.compare.METRICS}
        table, overall = self.compare.report("old.apk 3.2.1", empty, "new.apk 3.2.2", empty, 1.15, 1.5)
        self.assertIn("Old: old.apk 3.2.1", table)
        self.assertIn("New: new.apk 3.2.2", table)
        self.assertTrue(overall.startswith("FAIL"))


class BudgetCheckerIgnoredTests(unittest.TestCase):
    checker = load("check-perf-budgets")

    def test_ignored_benchmarks_are_read_with_their_reason(self):
        source = '''
    @Test
    @Ignore("Needs a seeded database")
    @PerfTest("PERF-37")
    fun gridScrolls() {
    }

    @Test
    @PerfTest("PERF-01")
    fun coldStart() {
    }
'''
        with tempfile.TemporaryDirectory() as directory:
            (Path(directory) / "Home.kt").write_text(source, encoding="utf-8")
            self.assertEqual({"gridScrolls": "Needs a seeded database"},
                             self.checker.ignored_benchmarks(directory))

    def test_a_missing_ignored_benchmark_is_skipped_and_any_other_is_a_problem(self):
        report = self.checker.Report({"gridScrolls": "Needs a seeded database"})
        report.missing("gridScrolls")
        report.missing("coldStart")
        self.assertEqual([("gridScrolls", "Needs a seeded database")], report.skipped)
        self.assertEqual(["coldStart: no result in the benchmark report"], report.problems)


class BudgetCheckerStartupTests(unittest.TestCase):
    checker = load("check-perf-budgets")

    def problems_for(self, on_create_ms):
        budgets = self.checker.load_budgets(self.checker.BUDGETS_SOURCE)
        entry = {"metrics": {"timeToInitialDisplayMs": {"median": 470.9},
                             "App.onCreateFirstMs": {"median": on_create_ms}}}
        report = self.checker.Report()
        self.checker.check_absolute(report, {"applicationOnCreateDoesNotDominateStartup": entry}, budgets)
        return [problem for problem in report.problems if "applicationOnCreateDoesNotDominateStartup" in problem]

    def test_the_app_on_create_budget_is_held_against_the_app_on_create_section(self):
        self.assertEqual([], self.problems_for(0.9))

    def test_a_slow_app_on_create_section_exceeds_its_budget(self):
        self.assertEqual(1, len(self.problems_for(500.0)))


if __name__ == "__main__":
    unittest.main()
