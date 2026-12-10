import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import gate  # noqa: E402
from releasing.project import Version  # noqa: E402

VERSION = Version("3.2.2", 61)


class PerformanceStagesTest(unittest.TestCase):
    def stages(self, options):
        with mock.patch.object(gate.project, "current_version", return_value=VERSION):
            return gate.stages(options)

    def test_both_stages_follow_the_size_check_and_use_the_first_serial(self):
        stages = self.stages(gate.Options(["emulator-5554", "emulator-5556"], Path("/lease.sh"), "agent"))
        names = [stage.name for stage in stages]
        size = names.index("APK size against the last release")
        self.assertEqual(["performance against the last release", "macrobenchmarks against their budgets"],
                         names[size + 1:size + 3])
        for stage, command in zip(stages[size + 1:size + 3], ("perf-compare", "perf-budgets")):
            expected = [command, "--serial", "emulator-5554", "--lease-script", "/lease.sh",
                        "--lease-agent", "agent"]
            if command == "perf-budgets":
                expected += ["--class-timeout", "900"]
            self.assertEqual(expected, stage.command[2:])

    def test_without_a_serial_the_stages_leave_the_choice_to_the_fleet_file(self):
        stages = self.stages(gate.Options([], None, None))
        commands = [stage.command for stage in stages if stage.name.startswith(("performance", "macrobenchmarks"))]
        self.assertEqual([["perf-compare"], ["perf-budgets", "--class-timeout", "900"]],
                         [command[2:] for command in commands])

    def test_gate_passes_the_requested_class_timeout(self):
        stages = self.stages(gate.Options([], None, None, 42))
        stage = next(stage for stage in stages if stage.name == "macrobenchmarks against their budgets")
        self.assertEqual(["--class-timeout", "42"], stage.command[-2:])


class PreviousReleaseApkTest(unittest.TestCase):
    def apk(self, names):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "3.2.1").mkdir()
            for name in names:
                (root / "3.2.1" / name).write_bytes(b"apk")
            with mock.patch.object(gate, "RELEASES", root), \
                    mock.patch.object(gate.project, "previous_release_tag", return_value="V3.2.1"):
                return gate.previous_release_apk(VERSION).name

    def test_the_universal_apk_is_preferred(self):
        self.assertEqual("mj-pdf-universal.apk", self.apk(["mj-pdf-x86_64.apk", "mj-pdf-universal.apk"]))

    def test_an_x86_64_only_archive_is_used(self):
        self.assertEqual("mj-pdf-x86_64.apk", self.apk(["mj-pdf-x86_64.apk"]))

    def test_an_archive_without_an_installable_apk_is_an_error(self):
        with self.assertRaisesRegex(RuntimeError, "holds neither"):
            self.apk(["mj-pdf-arm64.apk"])


class InstrumentationOutputTest(unittest.TestCase):
    def test_ok_has_no_problems(self):
        self.assertEqual([], gate.instrumentation_problems("Time: 900\n\nOK (15 tests)\n"))

    def test_failures_are_named(self):
        output = "There was 1 failure:\n1) warmStartOfHome(com.x.StartupBenchmark)\njava.lang.AssertionError\n" \
                 "\nFAILURES!!!\nTests run: 15,  Failures: 1\n"
        self.assertEqual(["the macrobenchmark warmStartOfHome(com.x.StartupBenchmark) failed"],
                         gate.instrumentation_problems(output))

    def test_a_crashed_run_is_a_problem(self):
        self.assertEqual(["the macrobenchmark run did not report OK"],
                         gate.instrumentation_problems("INSTRUMENTATION_FAILED: com.x/androidx.test.runner\n"))


class BenchmarkClassTimeLimitTest(unittest.TestCase):
    def test_a_class_with_no_result_is_stopped_and_reported(self):
        expired = gate.subprocess.TimeoutExpired(["adb"], 5)
        with mock.patch.object(gate.subprocess, "run", side_effect=expired), \
                mock.patch.object(gate, "adb") as adb:
            self.assertIsNone(gate.run_macrobenchmark_class("emulator-5554", "ScrollBenchmark", 5))
        stopped = [call.args[4] for call in adb.call_args_list if call.args[1:4] == ("shell", "am", "force-stop")]
        self.assertEqual([gate.MACROBENCHMARK_PACKAGE, gate.APP_PACKAGE, gate.ORCHESTRATOR_PACKAGE], stopped)

    def test_a_finished_class_returns_its_output(self):
        finished = mock.Mock(stdout="OK (3 tests)\n")
        with mock.patch.object(gate.subprocess, "run", return_value=finished) as run:
            self.assertEqual("OK (3 tests)\n", gate.run_macrobenchmark_class("emulator-5554", "ScrollBenchmark", 5))
        self.assertEqual(5, run.call_args.kwargs["timeout"])

    def test_a_timeout_is_reported_and_the_next_class_runs(self):
        with tempfile.TemporaryDirectory() as directory, \
                mock.patch.object(gate.Path, "is_file", return_value=True), \
                mock.patch.object(gate, "adb", return_value=""), \
                mock.patch.object(gate, "macrobenchmark_classes", return_value=["ScrollBenchmark", "HomeBenchmark"]), \
                mock.patch.object(gate, "run_macrobenchmark_class", side_effect=[None, "OK (0 tests)\n"]) as run:
            problems = gate.run_macrobenchmarks("emulator-5554", Path(directory), 5)
        self.assertEqual(["ScrollBenchmark: no result after 5 seconds, stopped"], problems)
        self.assertEqual(["ScrollBenchmark", "HomeBenchmark"], [call.args[1] for call in run.call_args_list])

    def test_reports_of_an_earlier_run_are_removed_before_the_classes_run(self):
        with tempfile.TemporaryDirectory() as directory, \
                mock.patch.object(gate, "MACROBENCHMARK_FIXTURES", ()), \
                mock.patch.object(gate, "adb", return_value=""), \
                mock.patch.object(gate.time, "sleep"), \
                mock.patch.object(gate, "macrobenchmark_classes", return_value=["HomeBenchmark"]), \
                mock.patch.object(gate, "run_macrobenchmark_class", return_value="OK (0 tests)\n"):
            output = Path(directory)
            (output / "ScrollBenchmark-old-benchmarkData.json").write_text("{}")
            (output / "ScrollBenchmark-instrumentation.log").write_text("old")
            (output / "notes.txt").write_text("kept")
            gate.run_macrobenchmarks("emulator-5554", output, 5)
            self.assertEqual(["HomeBenchmark-instrumentation.log", "notes.txt"],
                             sorted(path.name for path in output.iterdir()))


if __name__ == "__main__":
    unittest.main()
