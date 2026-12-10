from __future__ import annotations

import io
import json
import signal
import subprocess
import sys
import tempfile
import threading
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from unittest.mock import patch

RUNNER_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(RUNNER_DIR))

import fleet
from mjpdf_runner.catalog import TestSpec, TestUnit
from mjpdf_runner.devices import DeviceDiscoveryError, DeviceInfo
from mjpdf_runner.model import RendererLane
from mjpdf_runner.planner import compatible


def device(serial: str, api: int = 35, lane: RendererLane = RendererLane.HARDWARE,
           lease: str = "free") -> DeviceInfo:
    return DeviceInfo(serial, serial, "15", api, "x86_64", "1080x2400", "440", 4096, lane,
                      lane.value, lease in {"free", "mine"}, lease)


def unit(name: str, count: int = 1, software: bool = False,
         min_api: int | None = None) -> TestUnit:
    tests = tuple(TestSpec(
        selector=f"example.{name}#test{index}", class_name=f"example.{name}",
        method=f"test{index}", package="example", area="entry", ignored=False,
        hostile=False, software_only=software, atomic_key=name, min_api=min_api,
    ) for index in range(count))
    return TestUnit(name, "entry", tests[0].class_name if count > 1 else tests[0].selector,
                    tests, software, False, None, None, min_api, None)


def options(*args: str):
    return fleet.parser().parse_args(list(args))


class FleetFileTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name) / "fleet.local.txt"

    def test_comments_and_blank_lines_are_ignored(self) -> None:
        self.path.write_text("# hardware\nemulator-5554\n\n   \n  emulator-5556  \n# emulator-5558\n")
        self.assertEqual(("emulator-5554", "emulator-5556"), fleet.read_fleet_file(self.path))

    def test_a_line_with_two_words_is_rejected(self) -> None:
        self.path.write_text("emulator-5554 emulator-5556\n")
        with self.assertRaisesRegex(fleet.UsageError, ":1: expected one serial"):
            fleet.read_fleet_file(self.path)

    def test_a_missing_file_names_the_file_and_shows_the_format(self) -> None:
        with self.assertRaises(fleet.UsageError) as raised:
            fleet.read_fleet_file(self.path)
        message = str(raised.exception)
        self.assertIn(str(self.path), message)
        self.assertIn("one emulator serial per line", message)
        self.assertIn("--serial", message)


class SerialChoiceTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.default = Path(self.temp.name) / "fleet.local.txt"
        self.default.write_text("emulator-5554\nemulator-5556\nemulator-5558\n")

    def test_the_default_fleet_file_is_used_without_serial(self) -> None:
        self.assertEqual(("emulator-5554", "emulator-5556", "emulator-5558"),
                         fleet.choose_serials(options("--full"), self.default))

    def test_serial_wins_over_the_fleet_file(self) -> None:
        chosen = fleet.choose_serials(options("--full", "--serial", "emulator-5560",
                                              "--serial", "emulator-5562"), self.default)
        self.assertEqual(("emulator-5560", "emulator-5562"), chosen)

    def test_a_given_fleet_file_replaces_the_default(self) -> None:
        other = Path(self.temp.name) / "other.txt"
        other.write_text("emulator-5570\n")
        self.assertEqual(("emulator-5570",),
                         fleet.choose_serials(options("--full", "--fleet-file", str(other)), self.default))

    def test_exclude_drops_serials_from_the_file(self) -> None:
        chosen = fleet.choose_serials(options("--full", "--exclude", "emulator-5556"), self.default)
        self.assertEqual(("emulator-5554", "emulator-5558"), chosen)

    def test_exclude_drops_serials_from_serial(self) -> None:
        chosen = fleet.choose_serials(options("--full", "--serial", "emulator-5560",
                                              "--serial", "emulator-5562",
                                              "--exclude", "emulator-5560"), self.default)
        self.assertEqual(("emulator-5562",), chosen)

    def test_duplicates_are_kept_once(self) -> None:
        chosen = fleet.choose_serials(options("--full", "--serial", "emulator-5560",
                                              "--serial", "emulator-5560"), self.default)
        self.assertEqual(("emulator-5560",), chosen)

    def test_excluding_an_emulator_that_is_not_listed_is_a_usage_error(self) -> None:
        with self.assertRaisesRegex(fleet.UsageError, "--exclude names emulators not in .*: emulator-5599"):
            fleet.choose_serials(options("--full", "--exclude", "emulator-5554",
                                         "--exclude", "emulator-5599"), self.default)
        with self.assertRaisesRegex(fleet.UsageError, "not in --serial: emulator-5554"):
            fleet.choose_serials(options("--full", "--serial", "emulator-5560",
                                         "--exclude", "emulator-5554"), self.default)

    def test_excluding_everything_is_a_usage_error(self) -> None:
        with self.assertRaisesRegex(fleet.UsageError, "no emulators left"):
            fleet.choose_serials(options("--full", "--serial", "emulator-5560",
                                         "--exclude", "emulator-5560"), self.default)

    def test_a_missing_default_file_without_serial_is_a_usage_error(self) -> None:
        self.default.unlink()
        with self.assertRaisesRegex(fleet.UsageError, "fleet.local.txt"):
            fleet.choose_serials(options("--full"), self.default)


class ArgumentTests(unittest.TestCase):
    def parse_fails(self, *args: str) -> str:
        stderr = io.StringIO()
        with redirect_stderr(stderr), self.assertRaises(SystemExit) as raised:
            fleet.parser().parse_args(list(args))
        self.assertEqual(2, raised.exception.code)
        return stderr.getvalue()

    def test_a_selection_is_required(self) -> None:
        self.assertIn("--full", self.parse_fails("--serial", "emulator-5554"))

    def test_full_and_class_together_are_rejected(self) -> None:
        self.assertIn("not allowed", self.parse_fails("--full", "--class", "example.A"))

    def test_rounds_and_copies_must_be_positive(self) -> None:
        self.parse_fails("--full", "--rounds", "0")
        self.parse_fails("--class", "example.A", "--copies", "0")
        self.parse_fails("--class", "example.A", "--copies", "two")

    def test_copies_with_full_is_rejected(self) -> None:
        with self.assertRaisesRegex(fleet.UsageError, "--copies"):
            fleet.check_options(options("--full", "--copies", "2"))

    def test_empty_values_are_rejected(self) -> None:
        with self.assertRaisesRegex(fleet.UsageError, "--serial"):
            fleet.check_options(options("--full", "--serial", " "))
        with self.assertRaisesRegex(fleet.UsageError, "--lease-agent"):
            fleet.check_options(options("--full", "--lease-agent", ""))

    def test_serial_with_an_explicit_fleet_file_is_rejected(self) -> None:
        with self.assertRaisesRegex(fleet.UsageError, "--serial and --fleet-file"):
            fleet.check_options(options("--full", "--serial", "emulator-5554",
                                        "--fleet-file", "fleet.local.txt"))

    def test_class_with_copies_is_accepted(self) -> None:
        parsed = options("--class", "example.A", "--class", "example.B#test0", "--copies", "3")
        fleet.check_options(parsed)
        self.assertEqual(["example.A", "example.B#test0"], parsed.classes)
        self.assertEqual(3, parsed.copies)

    def test_main_turns_usage_errors_into_exit_status_2(self) -> None:
        with tempfile.TemporaryDirectory() as temp, redirect_stderr(io.StringIO()) as stderr, \
                self.assertRaises(SystemExit) as raised:
            fleet.main(["--full", "--fleet-file", str(Path(temp) / "missing.txt")])
        self.assertEqual(2, raised.exception.code)
        self.assertIn("missing.txt", stderr.getvalue())


class SelectionTests(unittest.TestCase):
    def setUp(self) -> None:
        self.units = (unit("Alpha", 3), unit("Beta"), unit("Gamma"))

    def test_a_class_selects_its_unit(self) -> None:
        self.assertEqual(("Alpha",), tuple(u.key for u in fleet.select_units(self.units, ["example.Alpha"])))

    def test_a_method_selects_its_unit(self) -> None:
        selected = fleet.select_units(self.units, ["example.Beta#test0", "example.Gamma"])
        self.assertEqual(("Beta", "Gamma"), tuple(u.key for u in selected))

    def test_unknown_selectors_are_rejected_by_name(self) -> None:
        with self.assertRaises(fleet.UsageError) as raised:
            fleet.select_units(self.units, ["example.Alpha", "example.Missing", "example.Beta#nope"])
        self.assertIn("example.Missing", str(raised.exception))
        self.assertIn("example.Beta#nope", str(raised.exception))
        self.assertNotIn("example.Alpha,", str(raised.exception))


class SpreadPlanTests(unittest.TestCase):
    def test_copies_prefer_distinct_api_and_renderer_pairs(self) -> None:
        devices = (device("emulator-5554", 35), device("emulator-5556", 35),
                   device("emulator-5558", 28), device("emulator-5560", 35, RendererLane.SOFTWARE))
        plan = fleet.spread_plan((unit("Alpha"),), 3, devices)
        picked = [d for d in devices if plan.assignments[d.serial]]
        self.assertEqual(3, len(picked))
        self.assertEqual(3, len({(d.api, d.renderer) for d in picked}))
        self.assertEqual(3, plan.execution_count)

    def test_copies_never_exceed_compatible_emulators(self) -> None:
        devices = (device("emulator-5554", 35), device("emulator-5556", 35, RendererLane.SOFTWARE),
                   device("emulator-5558", 28, RendererLane.SOFTWARE))
        software = unit("Soft", software=True)
        recent = unit("Recent", min_api=30)
        plan = fleet.spread_plan((software, recent), 5, devices)
        for serial, assigned in plan.assignments.items():
            target = next(d for d in devices if d.serial == serial)
            for item in assigned:
                self.assertTrue(compatible(item, target))
        self.assertEqual(2, sum(software in units for units in plan.assignments.values()))
        self.assertEqual(2, sum(recent in units for units in plan.assignments.values()))

    def test_one_copy_spreads_load(self) -> None:
        devices = (device("emulator-5554"), device("emulator-5556"))
        plan = fleet.spread_plan((unit("A"), unit("B")), 1, devices)
        self.assertEqual({"emulator-5554": 1, "emulator-5556": 1}, plan.counts())
        self.assertEqual({"emulator-5554": (), "emulator-5556": ()}, plan.skipped)

    def test_a_unit_no_emulator_can_run_stops_the_plan(self) -> None:
        with self.assertRaisesRegex(RuntimeError, "Soft"):
            fleet.build_plan((unit("Soft", software=True),), (device("emulator-5554"),), False, 1)

    def test_a_full_plan_that_skips_tests_is_an_error(self) -> None:
        with self.assertRaisesRegex(RuntimeError, "incomplete plan"):
            fleet.build_plan((unit("A"), unit("Soft", software=True)), (device("emulator-5554"),), True, 1)

    def test_a_full_plan_assigns_every_unit_once(self) -> None:
        devices = (device("emulator-5554"), device("emulator-5556", lane=RendererLane.SOFTWARE))
        plan = fleet.build_plan((unit("A"), unit("B", 2), unit("Soft", software=True)), devices, True, 1)
        self.assertEqual(4, plan.execution_count)


class DeviceCheckTests(unittest.TestCase):
    def test_free_and_own_emulators_pass(self) -> None:
        fleet.check_devices(["emulator-5554", "emulator-5556"],
                            [device("emulator-5554"), device("emulator-5556", lease="mine")], False)

    def test_offline_and_foreign_emulators_are_named(self) -> None:
        with self.assertRaises(fleet.FleetDeviceError) as raised:
            fleet.check_devices(["emulator-5554", "emulator-5556", "emulator-5558"],
                                [device("emulator-5554"), device("emulator-5556", lease="leased by other")],
                                False)
        message = str(raised.exception)
        self.assertIn("emulator-5556 is leased elsewhere", message)
        self.assertIn("emulator-5558 is not online", message)
        self.assertNotIn("emulator-5554", message)

    def test_after_claiming_every_emulator_must_be_mine(self) -> None:
        with self.assertRaisesRegex(fleet.FleetDeviceError, "emulator-5554 is not leased to this agent"):
            fleet.check_devices(["emulator-5554"], [device("emulator-5554")], True)


class ReachabilityTests(unittest.TestCase):
    def setUp(self) -> None:
        self.calls: list[list[str]] = []
        self.leases = {"emulator-5554": "free", "emulator-5558": "leased by other-agent"}

    def fake_run(self, argv, **_kwargs):
        self.calls.append(list(argv))
        if argv[1:] == ["devices"]:
            output = ("List of devices attached\nemulator-5554\tdevice\nemulator-5556\toffline\n"
                      "emulator-5558\tdevice\n")
        else:
            output = self.leases[argv[2]] + "\n"
        return subprocess.CompletedProcess(argv, 0, output, "")

    def test_only_adb_devices_and_lease_checks_run_before_claiming(self) -> None:
        with patch("fleet.subprocess.run", self.fake_run), \
                self.assertRaises(fleet.FleetDeviceError) as raised:
            fleet.check_reachable("adb", Path("lease.sh"), "tester",
                                  ["emulator-5554", "emulator-5556", "emulator-5558"])
        message = str(raised.exception)
        self.assertIn("emulator-5556 is not online", message)
        self.assertIn("emulator-5558 is leased elsewhere (leased by other-agent)", message)
        self.assertNotIn("emulator-5554", message)
        self.assertEqual([["adb", "devices"]], [call for call in self.calls if call[0] == "adb"])
        self.assertEqual(["emulator-5554", "emulator-5558"],
                         [call[2] for call in self.calls if call[0] == "lease.sh"])

    def test_free_and_own_emulators_are_reachable(self) -> None:
        self.leases["emulator-5558"] = "mine"
        with patch("fleet.subprocess.run", self.fake_run):
            fleet.check_reachable("adb", Path("lease.sh"), "tester", ["emulator-5554", "emulator-5558"])


def write_round(root: Path, verdict: str = "CLEAN", fail: bool = False, not_run: int = 0,
                errors: tuple[str, ...] = ()) -> None:
    root.mkdir(parents=True, exist_ok=True)
    expected = 2
    (root / "summary.json").write_text(json.dumps({
        "verdict": verdict, "errors": list(errors), "notRun": not_run,
        "reportedResults": expected - not_run, "expectedExecutions": expected,
        "counts": {"PASS": 1 if fail else 2, "FAIL": 1 if fail else 0, "ERROR": 0, "SKIP": 0},
        "durationSeconds": 12.5,
    }))
    batch = root / "devices" / "emulator-5554" / "batches" / "001-ordinary"
    batch.mkdir(parents=True)
    (batch / "summary.json").write_text(json.dumps({"tests": [
        {"class": "example.A", "name": "test0", "status": "PASS"},
        {"class": "example.A", "name": "test1", "status": "FAIL" if fail else "PASS"},
    ]}))


class VerdictTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / "run"

    def test_a_clean_round_exits_0(self) -> None:
        write_round(self.root)
        result = fleet.judge_round(1, self.root, 0)
        self.assertTrue(result.clean)
        self.assertEqual(0, result.exit_status)
        self.assertEqual((), result.failures)

    def test_a_failing_test_exits_1_and_is_listed(self) -> None:
        write_round(self.root, "FAILED", fail=True)
        result = fleet.judge_round(1, self.root, 1)
        self.assertEqual(1, result.exit_status)
        self.assertEqual(({"serial": "emulator-5554", "test": "example.A#test1", "status": "FAIL"},),
                         result.failures)

    def test_a_clean_verdict_with_tests_not_run_is_not_clean(self) -> None:
        write_round(self.root, not_run=1)
        self.assertEqual(1, fleet.judge_round(1, self.root, 0).exit_status)

    def test_operational_failure_and_leftovers_exit_1(self) -> None:
        write_round(self.root, "OPERATIONAL FAILURE", errors=("emulator-5554: broke",))
        self.assertEqual(1, fleet.judge_round(1, self.root, 1).exit_status)
        other = Path(self.temp.name) / "leftovers"
        write_round(other, "LEFTOVERS")
        self.assertEqual(1, fleet.judge_round(2, other, 4).exit_status)

    def test_device_or_pin_failure_exits_3(self) -> None:
        write_round(self.root, "DEVICE/PIN FAILURE")
        self.assertEqual(3, fleet.judge_round(1, self.root, 3).exit_status)

    def test_interruption_keeps_the_signal_status(self) -> None:
        write_round(self.root, "INTERRUPTED")
        self.assertEqual(130, fleet.judge_round(1, self.root, 130).exit_status)

    def test_final_status_over_rounds(self) -> None:
        def result(status: int) -> fleet.RoundResult:
            return fleet.RoundResult(1, "id", "X", status == 0, status, {}, 0, (), (), 0.0)
        self.assertEqual(0, fleet.final_exit_status([result(0), result(0)]))
        self.assertEqual(1, fleet.final_exit_status([result(1), result(0)]))
        self.assertEqual(3, fleet.final_exit_status([result(1), result(3)]))
        self.assertEqual(143, fleet.final_exit_status([result(0), result(143)]))


def blocked_signals() -> set[int]:
    return set(signal.pthread_sigmask(signal.SIG_BLOCK, []))


def interrupt_main_thread(signum: int) -> None:
    signal.pthread_kill(threading.main_thread().ident, signum)


class FakeLeaseManager:
    instances: list["FakeLeaseManager"] = []
    during_claim = None
    during_release = None

    def __init__(self, script: Path, agent: str, ttl_seconds: int = 7200, task: str = "") -> None:
        self.agent = agent
        self.claimed: tuple[str, ...] = ()
        self.released = False
        self.blocked_during_claim: set[int] = set()
        self.blocked_during_release: set[int] = set()
        FakeLeaseManager.instances.append(self)

    def claim(self, serials) -> None:
        if FakeLeaseManager.during_claim is not None:
            FakeLeaseManager.during_claim()
        self.blocked_during_claim = blocked_signals()
        self.claimed = tuple(serials)

    def release(self) -> None:
        if FakeLeaseManager.during_release is not None:
            FakeLeaseManager.during_release()
        self.blocked_during_release = blocked_signals()
        self.released = True


class FakeCoordinator:
    verdicts: list[str] = []
    raise_error: Exception | None = None
    created: list["FakeCoordinator"] = []
    during_run = None

    def __init__(self, selection, repo_root, runner_dir, paths, adb, panel, stream,
                 force_stop_packages=()) -> None:
        self.paths = paths
        self.force_stop_packages = force_stop_packages
        self.selection = selection
        FakeCoordinator.created.append(self)

    def run(self) -> int:
        if FakeCoordinator.raise_error is not None:
            raise FakeCoordinator.raise_error
        if FakeCoordinator.during_run is not None:
            FakeCoordinator.during_run()
        verdict = FakeCoordinator.verdicts.pop(0)
        write_round(self.paths.root, verdict, fail=verdict == "FAILED")
        return {"CLEAN": 0, "FAILED": 1, "DEVICE/PIN FAILURE": 3}[verdict]

    def interrupt(self, signum: int) -> None:
        pass


class FleetRunTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        root = Path(self.temp.name)
        self.repo_root = root / "repo"
        self.runner_dir = self.repo_root / "testing" / "runner"
        self.runner_dir.mkdir(parents=True)
        self.lease_script = root / "lease.sh"
        self.lease_script.write_text("")
        self.units = (unit("Alpha", 2), unit("Beta"))
        self.devices = [device("emulator-5554"), device("emulator-5556", 28)]
        FakeLeaseManager.instances = []
        FakeLeaseManager.during_claim = None
        FakeLeaseManager.during_release = None
        FakeCoordinator.verdicts = []
        FakeCoordinator.raise_error = None
        FakeCoordinator.created = []
        FakeCoordinator.during_run = None
        self.discovered: list[list[str]] = []
        self.device_work: list[str] = []
        for target, value in (
            ("fleet.load_tests", None), ("fleet.build_units", self.units),
            ("fleet.wait_for_boot", None), ("fleet.HostResourceMonitor", None),
            ("fleet.still_leased", ()),
        ):
            patcher = patch(target, return_value=value) if value is not None else patch(target)
            patcher.start()
            self.addCleanup(patcher.stop)
        for target, replacement in (("fleet.LeaseManager", FakeLeaseManager),
                                    ("fleet.Coordinator", FakeCoordinator),
                                    ("fleet.discover_devices", self.discover),
                                    ("fleet.check_reachable", self.reachable)):
            patcher = patch(target, replacement)
            patcher.start()
            self.addCleanup(patcher.stop)

    def reachable(self, adb, lease_script, agent, serials) -> None:
        self.device_work.append("check reachable")

    def discover(self, adb, lease_script, agent, selected_serials=None):
        self.device_work.append("discover")
        self.discovered.append(list(selected_serials))
        claimed = FakeLeaseManager.instances[-1].claimed if FakeLeaseManager.instances else ()
        return tuple(
            device(d.serial, d.api, d.renderer, "mine" if d.serial in claimed else d.lease)
            for d in self.devices if d.serial in set(selected_serials)
        )

    def run_fleet(self, *args: str) -> tuple[int, str, str]:
        arguments = [*args, "--lease-script", str(self.lease_script), "--lease-agent", "tester",
                     "--serial", "emulator-5554", "--serial", "emulator-5556"]
        stdout, stderr = io.StringIO(), io.StringIO()
        with redirect_stdout(stdout), redirect_stderr(stderr):
            code = fleet.run_fleet(options(*arguments), self.repo_root, self.runner_dir, arguments)
        return code, stdout.getvalue(), stderr.getvalue()

    def status(self) -> dict:
        files = list((self.runner_dir / "runs").glob("fleet-*.json"))
        self.assertEqual(1, len(files))
        return json.loads(files[0].read_text())

    def test_clean_rounds_exit_0_and_release_leases(self) -> None:
        FakeCoordinator.verdicts = ["CLEAN", "CLEAN"]
        code, stdout, _ = self.run_fleet("--full", "--rounds", "2", "--force-stop", "com.example.other")
        self.assertEqual(0, code)
        lease = FakeLeaseManager.instances[-1]
        self.assertEqual("tester", lease.agent)
        self.assertEqual(("emulator-5554", "emulator-5556"), lease.claimed)
        self.assertTrue(lease.released)
        self.assertEqual(2, stdout.count("started: run"))
        self.assertIn("verdict CLEAN", stdout)
        self.assertEqual(("com.example.other",), FakeCoordinator.created[0].force_stop_packages)
        status = self.status()
        self.assertEqual("complete", status["phase"])
        self.assertTrue(status["leasesReleased"])
        self.assertEqual([True, True], [run["clean"] for run in status["runs"]])

    def test_a_lease_that_stays_held_is_reported_and_exits_3(self) -> None:
        FakeCoordinator.verdicts = ["CLEAN"]
        with patch("fleet.still_leased", return_value=("emulator-5556",)):
            code, _, stderr = self.run_fleet("--full")
        self.assertEqual(3, code)
        self.assertIn("could not release the lease on emulator-5556", stderr)
        status = self.status()
        self.assertFalse(status["leasesReleased"])
        self.assertEqual(["emulator-5556"], status["leasesStillHeld"])

    def test_a_lease_that_stays_held_keeps_a_failing_exit_status(self) -> None:
        FakeCoordinator.verdicts = ["FAILED"]
        with patch("fleet.still_leased", return_value=("emulator-5556",)):
            code, _, _ = self.run_fleet("--full")
        self.assertEqual(1, code)
        self.assertFalse(self.status()["leasesReleased"])

    def test_a_failing_round_exits_1_and_lists_the_test(self) -> None:
        FakeCoordinator.verdicts = ["FAILED", "CLEAN"]
        code, stdout, _ = self.run_fleet("--class", "example.Alpha", "--rounds", "2")
        self.assertEqual(1, code)
        self.assertIn("Failing tests:", stdout)
        self.assertIn("example.A#test1", stdout)
        self.assertEqual(2, len(FakeCoordinator.created))

    def test_a_device_failure_stops_further_rounds_with_exit_3(self) -> None:
        FakeCoordinator.verdicts = ["DEVICE/PIN FAILURE", "CLEAN"]
        code, stdout, _ = self.run_fleet("--full", "--rounds", "2")
        self.assertEqual(3, code)
        self.assertEqual(1, len(FakeCoordinator.created))
        self.assertIn("Stopping after round 1", stdout)
        self.assertTrue(FakeLeaseManager.instances[-1].released)

    def test_leases_are_released_when_the_run_raises(self) -> None:
        FakeCoordinator.raise_error = RuntimeError("coordinator broke")
        code, _, stderr = self.run_fleet("--full")
        self.assertEqual(1, code)
        self.assertIn("coordinator broke", stderr)
        self.assertTrue(FakeLeaseManager.instances[-1].released)
        status = self.status()
        self.assertEqual("controller blocked", status["phase"])
        self.assertTrue(status["leasesReleased"])

    def test_leases_are_released_when_an_unexpected_error_escapes(self) -> None:
        FakeCoordinator.raise_error = TypeError("unexpected")
        with self.assertRaises(TypeError):
            self.run_fleet("--full")
        self.assertTrue(FakeLeaseManager.instances[-1].released)

    def test_leases_are_released_when_interrupted_while_waiting_for_boot(self) -> None:
        with patch("fleet.wait_for_boot", side_effect=fleet.FleetInterrupted(15)):
            code, _, _ = self.run_fleet("--full")
        self.assertEqual(143, code)
        self.assertTrue(FakeLeaseManager.instances[-1].released)
        self.assertEqual("interrupted", self.status()["phase"])

    def test_a_signal_after_a_round_finished_stops_before_the_next_round(self) -> None:
        FakeCoordinator.verdicts = ["CLEAN", "CLEAN"]
        FakeCoordinator.during_run = lambda: signal.getsignal(signal.SIGTERM)(signal.SIGTERM, None)
        code, stdout, stderr = self.run_fleet("--full", "--rounds", "2")
        self.assertEqual(143, code)
        self.assertEqual(1, len(FakeCoordinator.created))
        self.assertEqual(1, stdout.count("started: run"))
        self.assertIn("stopped by signal 15", stderr)
        self.assertTrue(FakeLeaseManager.instances[-1].released)
        status = self.status()
        self.assertEqual("interrupted", status["phase"])
        self.assertEqual(1, len(status["runs"]))
        self.assertTrue(status["leasesReleased"])

    def test_a_signal_during_the_claim_waits_for_the_claim_and_then_releases(self) -> None:
        FakeLeaseManager.during_claim = lambda: interrupt_main_thread(signal.SIGINT)
        code, _, stderr = self.run_fleet("--full")
        self.assertEqual(130, code)
        lease = FakeLeaseManager.instances[-1]
        self.assertEqual(("emulator-5554", "emulator-5556"), lease.claimed)
        self.assertTrue(lease.released)
        self.assertLessEqual({signal.SIGINT, signal.SIGTERM}, lease.blocked_during_claim)
        self.assertEqual([], FakeCoordinator.created)
        self.assertIn("stopped by signal 2", stderr)
        self.assertEqual("interrupted", self.status()["phase"])

    def test_a_signal_during_the_release_does_not_stop_it(self) -> None:
        FakeCoordinator.verdicts = ["CLEAN"]
        FakeLeaseManager.during_release = lambda: interrupt_main_thread(signal.SIGINT)
        code, _, _ = self.run_fleet("--full")
        self.assertEqual(0, code)
        lease = FakeLeaseManager.instances[-1]
        self.assertTrue(lease.released)
        self.assertLessEqual({signal.SIGINT, signal.SIGTERM}, lease.blocked_during_release)
        self.assertTrue(self.status()["leasesReleased"])
        self.assertNotIn(signal.SIGINT, blocked_signals())

    def test_the_signal_handlers_are_restored_after_the_run(self) -> None:
        before = {sig: signal.getsignal(sig) for sig in (signal.SIGINT, signal.SIGTERM)}
        FakeCoordinator.verdicts = ["CLEAN"]
        self.run_fleet("--full")
        self.assertEqual(before, {sig: signal.getsignal(sig) for sig in (signal.SIGINT, signal.SIGTERM)})

    def test_reachability_is_checked_before_any_discovery(self) -> None:
        FakeCoordinator.verdicts = ["CLEAN"]
        self.run_fleet("--full")
        self.assertEqual(["check reachable", "discover", "discover"], self.device_work)

    def test_an_offline_emulator_stops_before_claiming(self) -> None:
        self.devices = [device("emulator-5554")]
        code, _, stderr = self.run_fleet("--full")
        self.assertEqual(3, code)
        self.assertIn("emulator-5556 is not online", stderr)
        self.assertEqual([], FakeLeaseManager.instances)
        self.assertEqual([], FakeCoordinator.created)

    def test_an_emulator_leased_elsewhere_stops_before_claiming(self) -> None:
        self.devices = [device("emulator-5554"), device("emulator-5556", lease="other-agent")]
        code, _, stderr = self.run_fleet("--full")
        self.assertEqual(3, code)
        self.assertIn("emulator-5556 is leased elsewhere (other-agent)", stderr)
        self.assertEqual([], FakeLeaseManager.instances)

    def test_only_chosen_emulators_are_discovered(self) -> None:
        self.devices.append(device("emulator-5558"))
        FakeCoordinator.verdicts = ["CLEAN"]
        self.run_fleet("--full")
        self.assertTrue(all(set(found) == {"emulator-5554", "emulator-5556"} for found in self.discovered))
        self.assertEqual({"emulator-5554", "emulator-5556"},
                         {d.serial for d in FakeCoordinator.created[0].selection.devices})

    def test_a_discovery_error_during_the_run_exits_3_and_releases(self) -> None:
        def broken(*_args, **_kwargs):
            if FakeLeaseManager.instances:
                raise DeviceDiscoveryError("lease script failed")
            return tuple(self.devices)
        with patch("fleet.discover_devices", broken):
            code, _, stderr = self.run_fleet("--full")
        self.assertEqual(3, code)
        self.assertIn("lease script failed", stderr)
        self.assertTrue(FakeLeaseManager.instances[-1].released)

    def test_dry_run_prints_the_plan_and_claims_nothing(self) -> None:
        code, stdout, _ = self.run_fleet("--class", "example.Alpha", "--copies", "2", "--dry-run")
        self.assertEqual(0, code)
        self.assertIn("Plan: 2 emulators, 1 units, 4 executions per round", stdout)
        self.assertIn("emulator-5556", stdout)
        self.assertIn("nothing claimed", stdout)
        self.assertEqual([], FakeLeaseManager.instances)
        self.assertEqual([], FakeCoordinator.created)
        self.assertFalse((self.runner_dir / "runs").exists())

    def test_unknown_selectors_are_a_usage_error_before_any_device_work(self) -> None:
        with self.assertRaises(fleet.UsageError):
            self.run_fleet("--class", "example.Missing")
        self.assertEqual([], self.discovered)

    def test_a_missing_lease_script_exits_3(self) -> None:
        self.lease_script.unlink()
        code, _, stderr = self.run_fleet("--full")
        self.assertEqual(3, code)
        self.assertIn("lease manager not found", stderr)

    def test_the_status_file_option_is_honoured(self) -> None:
        FakeCoordinator.verdicts = ["CLEAN"]
        target = Path(self.temp.name) / "status" / "live.json"
        self.run_fleet("--full", "--status-file", str(target))
        self.assertEqual("complete", json.loads(target.read_text())["phase"])


if __name__ == "__main__":
    unittest.main()
