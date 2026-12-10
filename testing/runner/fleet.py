#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import os
import signal
import subprocess
import sys
import threading
import time
from contextlib import contextmanager
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Iterable, Iterator

from mjpdf_runner.catalog import TestUnit, build_units, load_tests
from mjpdf_runner.coordinator import Coordinator
from mjpdf_runner.devices import DeviceDiscoveryError, DeviceInfo, LeaseManager, discover_devices
from mjpdf_runner.interactive import WizardResult
from mjpdf_runner.model import ExitCode, RunPaths
from mjpdf_runner.planner import (AssignmentPlan, ExecutionMode, automatic_plan, compatible,
                                  unit_seconds, validate_plan)
from mjpdf_runner.process import HostResourceMonitor
from mjpdf_runner.terminal import InlinePanel

FLEET_FILE_NAME = "fleet.local.txt"
FLEET_FILE_FORMAT = ("one emulator serial per line, blank lines and lines starting with # are ignored, "
                     "for example:\n  # hardware renderer emulators\n  emulator-5554\n  emulator-5556")
LEASE_TTL_SECONDS = 7200
LEASE_TASK = "MJ PDF fleet run"
BOOT_TIMEOUT_SECONDS = 120
PREFLIGHT_TIMEOUT_SECONDS = 60
HANDLED_SIGNALS = (signal.SIGINT, signal.SIGTERM)
STOPPING_VERDICTS = {
    "DEVICE/PIN FAILURE": int(ExitCode.DEVICE_OR_PIN),
    "INTERRUPTED": int(ExitCode.INTERRUPTED),
    "TERMINATED": int(ExitCode.TERMINATED),
}


class UsageError(Exception):
    pass


class FleetDeviceError(Exception):
    pass


class FleetInterrupted(Exception):
    def __init__(self, signum: int):
        super().__init__(f"stopped by signal {signum}")
        self.signum = signum


class Parser(argparse.ArgumentParser):
    def error(self, message: str) -> None:
        self.print_usage(sys.stderr)
        print(f"fleet.py: error: {message}", file=sys.stderr)
        raise SystemExit(2)


def _positive(text: str) -> int:
    try:
        value = int(text)
    except ValueError:
        raise argparse.ArgumentTypeError(f"not a whole number: {text!r}") from None
    if value < 1:
        raise argparse.ArgumentTypeError(f"must be 1 or more: {text!r}")
    return value


def parser() -> argparse.ArgumentParser:
    result = Parser(
        prog="python3 testing/runner/fleet.py",
        allow_abbrev=False,
        description="Run the MJ PDF Reader E2E suite across several leased emulators at once, "
                    "for one or more rounds.",
        epilog="Exit status: 0 every round clean or dry run; 1 a test failed or errored, an "
               "operational failure, or files left in shared storage; 2 usage; 3 device, lease or pin failure; 130 or 143 when "
               "interrupted by SIGINT or SIGTERM.",
    )
    selection = result.add_argument_group("selection, exactly one required")
    chosen = selection.add_mutually_exclusive_group(required=True)
    chosen.add_argument("--full", action="store_true",
                        help="run every catalog test once per round, spread over the fleet")
    chosen.add_argument("--class", dest="classes", action="append", metavar="SELECTOR",
                        help="FQCN or FQCN#method, repeatable")
    selection.add_argument("--copies", type=_positive, metavar="N",
                           help="with --class, run each selected test on N different emulators, "
                                "preferring different API level and renderer pairs, default 1")
    shape = result.add_argument_group("run shape")
    shape.add_argument("--rounds", type=_positive, default=1, metavar="N", help="default 1")
    shape.add_argument("--force-stop", dest="force_stop", action="append", default=[],
                       metavar="PACKAGE", help="also force stop this package before each run, repeatable")
    shape.add_argument("--status-file", type=Path, metavar="PATH",
                       help="live JSON status, default testing/runner/runs/fleet-<start time>-<pid>.json")
    shape.add_argument("--dry-run", action="store_true",
                       help="check the emulators and print the plan, claim and run nothing")
    fleet = result.add_argument_group("emulators")
    fleet.add_argument("--serial", dest="serials", action="append", default=[], metavar="SERIAL",
                       help="use exactly these emulators, repeatable, not with --fleet-file")
    fleet.add_argument("--fleet-file", type=Path, metavar="PATH",
                       help=f"emulator list used when no --serial is given, default testing/runner/{FLEET_FILE_NAME}")
    fleet.add_argument("--exclude", action="append", default=[], metavar="SERIAL",
                       help="leave this emulator, which must be in the chosen list, out of it, repeatable")
    leasing = result.add_argument_group("emulator leasing")
    leasing.add_argument("--lease-script", type=Path, metavar="PATH",
                         help="lease-an-emulator.sh to lease emulators with, "
                              "default ../Scripts/android-emulator/lease-an-emulator.sh next to the repository")
    leasing.add_argument("--lease-agent", metavar="NAME",
                         help="name to hold leases under, default EMU_AGENT or mjpdf-fleet-<pid>")
    return result


def check_options(options: argparse.Namespace) -> None:
    if options.full and options.copies is not None:
        raise UsageError("--copies only applies to --class")
    for option, values in (("--class", options.classes or []), ("--serial", options.serials),
                           ("--exclude", options.exclude), ("--force-stop", options.force_stop)):
        if any(not value.strip() for value in values):
            raise UsageError(f"{option} values must not be empty")
    if options.lease_agent is not None and not options.lease_agent.strip():
        raise UsageError("--lease-agent must not be empty")
    if options.serials and options.fleet_file is not None:
        raise UsageError("--serial and --fleet-file cannot be used together")


def read_fleet_file(path: Path) -> tuple[str, ...]:
    if not path.is_file():
        raise UsageError(f"no --serial given and the fleet file {path} does not exist. "
                         f"Pass --serial, or create it with {FLEET_FILE_FORMAT}")
    serials: list[str] = []
    for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        text = line.strip()
        if not text or text.startswith("#"):
            continue
        if len(text.split()) != 1:
            raise UsageError(f"{path}:{number}: expected one serial per line, got {text!r}")
        serials.append(text)
    return tuple(serials)


def choose_serials(options: argparse.Namespace, default_fleet_file: Path) -> tuple[str, ...]:
    if options.serials:
        listed = tuple(serial.strip() for serial in options.serials)
        source = "--serial"
    else:
        path = options.fleet_file or default_fleet_file
        listed = read_fleet_file(path)
        source = str(path)
    excluded = {serial.strip() for serial in options.exclude}
    unknown = sorted(excluded - set(listed))
    if unknown:
        raise UsageError(f"--exclude names emulators not in {source}: {', '.join(unknown)}")
    chosen = tuple(dict.fromkeys(serial for serial in listed if serial not in excluded))
    if not chosen:
        raise UsageError(f"no emulators left to use from {source}")
    return chosen


def select_units(units: tuple[TestUnit, ...], selectors: Iterable[str]) -> tuple[TestUnit, ...]:
    wanted = {selector.strip() for selector in selectors}
    matched: set[str] = set()
    keys: set[str] = set()
    for unit in units:
        for test in unit.tests:
            for key in (test.selector, test.class_name):
                if key in wanted:
                    keys.add(unit.key)
                    matched.add(key)
    missing = sorted(wanted - matched)
    if missing:
        raise UsageError("not in the test catalog: " + ", ".join(missing))
    return tuple(unit for unit in units if unit.key in keys)


def spread_plan(units: tuple[TestUnit, ...], copies: int,
                devices: tuple[DeviceInfo, ...]) -> AssignmentPlan:
    loads = {device.serial: 0.0 for device in devices}
    assigned: dict[str, list[TestUnit]] = {device.serial: [] for device in devices}
    for unit in sorted(units, key=lambda unit: (-unit_seconds(unit), unit.key)):
        choices = [device for device in devices if compatible(unit, device)]
        picked: list[DeviceInfo] = []
        while len(picked) < min(copies, len(choices)):
            used = {(device.api, device.renderer) for device in picked}
            pool = [device for device in choices if device not in picked]
            fresh = [device for device in pool if (device.api, device.renderer) not in used]
            target = min(fresh or pool, key=lambda device: (loads[device.serial], device.serial))
            picked.append(target)
            loads[target.serial] += unit_seconds(unit)
        for device in picked:
            assigned[device.serial].append(unit)
    return AssignmentPlan(ExecutionMode.EVERY,
                          {serial: tuple(value) for serial, value in assigned.items()},
                          {device.serial: () for device in devices})


def build_plan(units: tuple[TestUnit, ...], devices: tuple[DeviceInfo, ...], full: bool,
               copies: int) -> AssignmentPlan:
    if full:
        plan = automatic_plan(units, devices)
        errors = list(validate_plan(plan, units, devices))
        if plan.skipped_count:
            errors.append(f"{plan.skipped_count} test(s) fit none of the chosen emulators")
        if errors:
            raise RuntimeError("incomplete plan: " + "; ".join(errors))
        return plan
    unplaceable = [unit.display for unit in units
                   if not any(compatible(unit, device) for device in devices)]
    if unplaceable:
        raise RuntimeError("no chosen emulator can run: " + ", ".join(sorted(unplaceable)))
    return spread_plan(units, copies, devices)


def check_devices(serials: Iterable[str], devices: Iterable[DeviceInfo], require_mine: bool) -> None:
    found = {device.serial: device for device in devices}
    problems: list[str] = []
    for serial in serials:
        device = found.get(serial)
        if device is None:
            problems.append(f"{serial} is not online in adb devices")
        elif require_mine and device.lease != "mine":
            problems.append(f"{serial} is not leased to this agent ({device.lease})")
        elif not device.available:
            problems.append(f"{serial} is leased elsewhere ({device.lease})")
    if problems:
        raise FleetDeviceError("; ".join(problems))


def check_reachable(adb: str, lease_script: Path, agent: str, serials: Iterable[str]) -> None:
    listed = subprocess.run([adb, "devices"], capture_output=True, text=True, check=False,
                            timeout=PREFLIGHT_TIMEOUT_SECONDS)
    if listed.returncode:
        raise FleetDeviceError(f"could not list ADB devices: {listed.stdout.strip() or listed.stderr.strip()}")
    online = {line.split()[0] for line in listed.stdout.splitlines() if line.split()[1:] == ["device"]}
    environment = {**os.environ, "EMU_AGENT": agent}
    problems: list[str] = []
    for serial in serials:
        if serial not in online:
            problems.append(f"{serial} is not online in adb devices")
            continue
        check = subprocess.run([str(lease_script), "check", serial], capture_output=True, text=True,
                               env=environment, check=False, timeout=PREFLIGHT_TIMEOUT_SECONDS)
        state = check.stdout.strip()
        if state not in {"free", "mine"}:
            problems.append(f"{serial} is leased elsewhere ({state or 'unavailable'})")
    if problems:
        raise FleetDeviceError("; ".join(problems))


def still_leased(lease_script: Path, agent: str, serials: Iterable[str]) -> tuple[str, ...]:
    environment = {**os.environ, "EMU_AGENT": agent}
    held: list[str] = []
    for serial in serials:
        try:
            check = subprocess.run([str(lease_script), "check", serial], capture_output=True, text=True,
                                   env=environment, check=False, timeout=PREFLIGHT_TIMEOUT_SECONDS)
        except (OSError, subprocess.TimeoutExpired):
            held.append(serial)
            continue
        if check.stdout.strip() == "mine":
            held.append(serial)
    return tuple(held)


@contextmanager
def signals_blocked() -> Iterator[None]:
    previous = signal.pthread_sigmask(signal.SIG_BLOCK, HANDLED_SIGNALS)
    try:
        yield
    finally:
        signal.pthread_sigmask(signal.SIG_SETMASK, previous)


def wait_for_boot(adb: str, serials: Iterable[str],
                  timeout_seconds: float = BOOT_TIMEOUT_SECONDS) -> None:
    for serial in serials:
        deadline = time.monotonic() + timeout_seconds
        while True:
            try:
                boot = subprocess.run([adb, "-s", serial, "shell", "getprop", "sys.boot_completed"],
                                      capture_output=True, text=True, timeout=10, check=False)
                if boot.returncode == 0 and boot.stdout.strip() == "1":
                    break
            except subprocess.TimeoutExpired:
                pass
            if time.monotonic() >= deadline:
                raise FleetDeviceError(f"{serial} did not finish booting within {timeout_seconds:.0f} seconds")
            time.sleep(2)


def plan_lines(plan: AssignmentPlan, units: tuple[TestUnit, ...], devices: tuple[DeviceInfo, ...],
               rounds: int) -> list[str]:
    counts = plan.counts()
    estimates = plan.estimated_seconds(devices)
    lines = [f"Plan: {len(devices)} emulators, {len(units)} units, "
             f"{plan.execution_count} executions per round, {rounds} round(s)"]
    for device in devices:
        api = device.api if device.api is not None else "?"
        lines.append(f"  {device.serial:16} API {api!s:3} {device.renderer.value:8} "
                     f"{counts[device.serial]:5} executions, about {estimates[device.serial] / 60:.0f} min")
    return lines


@dataclass(frozen=True)
class RoundResult:
    number: int
    run_id: str
    verdict: str
    clean: bool
    exit_status: int
    counts: dict[str, int]
    not_run: int
    errors: tuple[str, ...]
    failures: tuple[dict[str, str], ...]
    duration_seconds: float

    def record(self) -> dict[str, object]:
        return {"runId": self.run_id, "clean": self.clean, "verdict": self.verdict,
                "counts": self.counts, "notRun": self.not_run, "errors": list(self.errors[:20]),
                "failures": list(self.failures), "durationSeconds": self.duration_seconds}


def round_failures(run_root: Path) -> tuple[dict[str, str], ...]:
    failures: list[dict[str, str]] = []
    for path in sorted(run_root.glob("devices/*/batches/*/summary.json")):
        serial = path.parts[-4]
        for test in json.loads(path.read_text(encoding="utf-8")).get("tests", []):
            if test["status"] not in ("PASS", "SKIP"):
                failures.append({"serial": serial, "test": f"{test['class']}#{test['name']}",
                                 "status": test["status"]})
    return tuple(failures)


def judge_round(number: int, run_root: Path, code: int) -> RoundResult:
    summary = json.loads((run_root / "summary.json").read_text(encoding="utf-8"))
    verdict = summary["verdict"]
    clean = (code == 0 and verdict == "CLEAN" and not summary["errors"]
             and summary["notRun"] == 0
             and summary["reportedResults"] == summary["expectedExecutions"])
    if verdict in STOPPING_VERDICTS:
        status = STOPPING_VERDICTS[verdict]
    elif code in (ExitCode.INTERRUPTED, ExitCode.TERMINATED):
        status = int(code)
    else:
        status = 0 if clean else 1
    return RoundResult(number, run_root.name, verdict, clean, status, dict(summary["counts"]),
                       summary["notRun"], tuple(summary["errors"]), round_failures(run_root),
                       summary["durationSeconds"])


def final_exit_status(results: Iterable[RoundResult]) -> int:
    statuses = [result.exit_status for result in results]
    if not statuses:
        return 1
    if statuses[-1] in STOPPING_VERDICTS.values():
        return statuses[-1]
    return 1 if any(statuses) else 0


class StatusFile:
    def __init__(self, path: Path, arguments: list[str]):
        self.path = path
        self.lock = threading.RLock()
        self.content: dict[str, object] = {"arguments": arguments, "runs": [], "phase": "starting"}

    def update(self, **values: object) -> None:
        with self.lock:
            self.content.update(values)
            self.save()

    def discard(self, key: str) -> None:
        with self.lock:
            self.content.pop(key, None)
            self.save()

    def save(self) -> None:
        with self.lock:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            temporary = self.path.with_name(self.path.name + ".tmp")
            temporary.write_text(json.dumps(self.content, indent=2) + "\n", encoding="utf-8")
            temporary.replace(self.path)


class QuietPanel(InlinePanel):
    def draw(self, lines: list[str]) -> None:
        pass

    def erase(self) -> None:
        pass

    def close(self, erase: bool = False) -> None:
        pass

    def print_static(self, lines: list[str]) -> None:
        pass


def live_status(coordinator: Coordinator) -> dict[str, object]:
    with coordinator._lock:
        state = coordinator.state
        counts: dict[str, int] = {}
        for item in state.results:
            counts[item.result.status.value] = counts.get(item.result.status.value, 0) + 1
        return {
            "phase": state.phase,
            "completed": len(state.results),
            "expected": state.expected_executions,
            "errors": list(state.errors),
            "counts": counts,
            "devices": {serial: {"completed": progress.completed, "total": progress.total,
                                 "verdict": progress.verdict, "current": str(progress.current)}
                        for serial, progress in state.devices.items()},
        }


def create_run_paths(runner_dir: Path) -> RunPaths:
    while True:
        run_id = datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S-%f")
        try:
            return RunPaths.create(runner_dir / "runs" / run_id)
        except FileExistsError:
            continue


def default_lease_script(repo_root: Path) -> Path:
    return repo_root.parent / "Scripts" / "android-emulator" / "lease-an-emulator.sh"


def counts_text(counts: dict[str, int]) -> str:
    return ", ".join(f"{counts.get(status, 0)} {status.lower()}"
                     for status in ("PASS", "FAIL", "ERROR", "SKIP"))


class FleetRun:
    def __init__(self, options: argparse.Namespace, repo_root: Path, runner_dir: Path,
                 serials: tuple[str, ...], units: tuple[TestUnit, ...], adb: str,
                 lease_script: Path, agent: str, status: StatusFile):
        self.options = options
        self.repo_root = repo_root
        self.runner_dir = runner_dir
        self.serials = serials
        self.units = units
        self.adb = adb
        self.lease_script = lease_script
        self.agent = agent
        self.status = status
        self.lease = LeaseManager(lease_script, agent, ttl_seconds=LEASE_TTL_SECONDS, task=LEASE_TASK)
        self.coordinator: Coordinator | None = None
        self.releasing = False
        self.signal_number: int | None = None
        self.results: list[RoundResult] = []

    def interrupted(self, signum: int, _frame: object) -> None:
        if self.signal_number is None:
            self.signal_number = signum
        if self.releasing:
            return
        if self.coordinator is not None:
            self.coordinator.interrupt(signum)
        else:
            raise FleetInterrupted(signum)

    def stop_if_interrupted(self) -> None:
        if self.signal_number is not None:
            raise FleetInterrupted(self.signal_number)

    def run(self) -> int:
        previous = {sig: signal.getsignal(sig) for sig in HANDLED_SIGNALS}
        print(f"Status file: {self.status.path}", flush=True)
        try:
            for sig in previous:
                signal.signal(sig, self.interrupted)
            with signals_blocked():
                self.lease.claim(self.serials)
            self.status.update(leasesReleased=False)
            wait_for_boot(self.adb, self.serials)
            devices = tuple(sorted(discover_devices(self.adb, self.lease_script, self.agent,
                                                    selected_serials=self.serials),
                                   key=lambda device: device.serial))
            check_devices(self.serials, devices, require_mine=True)
            plan = build_plan(self.units, devices, self.options.full, self.options.copies or 1)
            for line in plan_lines(plan, self.units, devices, self.options.rounds):
                print(line, flush=True)
            selection = WizardResult(devices, tuple(sorted({unit.area for unit in self.units})),
                                     tuple(test for unit in self.units for test in unit.tests),
                                     self.units, plan)
            self.status.update(units=len(self.units), executionsPerRound=plan.execution_count)
            for number in range(1, self.options.rounds + 1):
                self.stop_if_interrupted()
                result = self.run_round(number, selection)
                self.results.append(result)
                if result.exit_status in STOPPING_VERDICTS.values():
                    print(f"Stopping after round {number}: {result.verdict}", flush=True)
                    break
            self.stop_if_interrupted()
            self.status.update(phase="complete")
            code = final_exit_status(self.results)
        except FleetInterrupted as exc:
            self.status.update(phase="interrupted")
            print(f"fleet.py: {exc}", file=sys.stderr)
            code = 128 + exc.signum
        except (FleetDeviceError, DeviceDiscoveryError) as exc:
            self.status.update(phase="device failure", controllerError=str(exc))
            print(f"fleet.py: {exc}", file=sys.stderr)
            code = int(ExitCode.DEVICE_OR_PIN)
        except (OSError, RuntimeError, ValueError, KeyError) as exc:
            self.status.update(phase="controller blocked", controllerError=str(exc))
            print(f"fleet.py: {exc}", file=sys.stderr)
            code = int(ExitCode.FAILED)
        finally:
            self.releasing = True
            held: tuple[str, ...] = self.serials
            try:
                with signals_blocked():
                    self.lease.release()
                    held = still_leased(self.lease_script, self.agent, self.serials)
                self.status.update(leasesReleased=not held, leasesStillHeld=list(held))
            finally:
                for sig, handler in previous.items():
                    signal.signal(sig, handler)
        if held:
            print(f"fleet.py: could not release the lease on {', '.join(held)}, release it with "
                  f"{self.lease_script} release <serial> or wait for it to expire", file=sys.stderr)
            if code == 0:
                code = int(ExitCode.DEVICE_OR_PIN)
        self.print_final(code)
        return code

    def run_round(self, number: int, selection: WizardResult) -> RoundResult:
        rounds = self.options.rounds
        paths = create_run_paths(self.runner_dir)
        run_id = paths.root.name
        coordinator = Coordinator(selection, self.repo_root, self.runner_dir, paths, self.adb,
                                  QuietPanel(sys.stdout), sys.stdout,
                                  force_stop_packages=tuple(self.options.force_stop))
        self.coordinator = coordinator
        self.status.update(phase=f"round {number}", currentRun=run_id)
        print(f"Round {number} of {rounds} started: run {run_id}, "
              f"{selection.plan.execution_count} executions", flush=True)
        stop = threading.Event()

        def monitor() -> None:
            while not stop.wait(2):
                self.status.update(live=live_status(coordinator))

        thread = threading.Thread(target=monitor, name="mjpdf-fleet-status", daemon=True)
        thread.start()
        try:
            with HostResourceMonitor(paths.root / "host-resources.jsonl"):
                code = int(coordinator.run())
        finally:
            stop.set()
            thread.join(timeout=5)
            self.coordinator = None
        result = judge_round(number, paths.root, code)
        with self.status.lock:
            self.status.content["runs"].append(result.record())
            self.status.content.pop("live", None)
            self.status.save()
        print(f"Round {number} of {rounds} finished: run {run_id}, verdict {result.verdict}, "
              f"{counts_text(result.counts)}, {result.not_run} not run, "
              f"{'clean' if result.clean else 'not clean'}", flush=True)
        return result

    def print_final(self, code: int) -> None:
        clean = sum(result.clean for result in self.results)
        print(f"Fleet finished: {clean} of {len(self.results)} completed round(s) clean, "
              f"{self.options.rounds} requested, exit status {code}", flush=True)
        failures = [(result.number, failure) for result in self.results for failure in result.failures]
        if failures:
            print("Failing tests:", flush=True)
            for number, failure in failures:
                print(f"  round {number}  {failure['status']:6} {failure['serial']:16} {failure['test']}",
                      flush=True)
        for result in self.results:
            for error in result.errors[:5]:
                print(f"  round {result.number} error: {error}", flush=True)
        print(f"Status file: {self.status.path}", flush=True)


def run_fleet(options: argparse.Namespace, repo_root: Path, runner_dir: Path,
              arguments: list[str]) -> int:
    check_options(options)
    serials = choose_serials(options, runner_dir / FLEET_FILE_NAME)
    every_unit = build_units(load_tests(repo_root, runner_dir))
    units = every_unit if options.full else select_units(every_unit, options.classes)
    lease_script = options.lease_script or default_lease_script(repo_root)
    if not lease_script.is_file():
        print(f"fleet.py: emulator lease manager not found: {lease_script}. Pass --lease-script PATH",
              file=sys.stderr)
        return int(ExitCode.DEVICE_OR_PIN)
    agent = options.lease_agent or os.environ.get("EMU_AGENT", f"mjpdf-fleet-{os.getpid()}")
    adb = os.environ.get("ADB", "adb")
    try:
        check_reachable(adb, lease_script, agent, serials)
        found = tuple(sorted(discover_devices(adb, lease_script, agent, selected_serials=serials),
                             key=lambda device: device.serial))
        check_devices(serials, found, require_mine=False)
    except (FleetDeviceError, DeviceDiscoveryError, OSError, subprocess.TimeoutExpired) as exc:
        print(f"fleet.py: {exc}", file=sys.stderr)
        return int(ExitCode.DEVICE_OR_PIN)
    if options.dry_run:
        try:
            plan = build_plan(units, found, options.full, options.copies or 1)
        except (RuntimeError, ValueError) as exc:
            print(f"fleet.py: {exc}", file=sys.stderr)
            return int(ExitCode.FAILED)
        for line in plan_lines(plan, units, found, options.rounds):
            print(line)
        print("Dry run: nothing claimed, nothing run.")
        return 0
    started = datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S")
    status_path = options.status_file or runner_dir / "runs" / f"fleet-{started}-{os.getpid()}.json"
    status = StatusFile(status_path, arguments)
    status.update(catalogTests=sum(unit.count for unit in every_unit))
    return FleetRun(options, repo_root, runner_dir, serials, units, adb, lease_script, agent,
                    status).run()


def main(argv: list[str] | None = None) -> int:
    arguments = list(sys.argv[1:] if argv is None else argv)
    repo_root = Path(__file__).resolve().parents[2]
    runner_dir = repo_root / "testing" / "runner"
    argument_parser = parser()
    options = argument_parser.parse_args(arguments)
    try:
        return run_fleet(options, repo_root, runner_dir, arguments)
    except UsageError as exc:
        argument_parser.error(str(exc))
    return int(ExitCode.USAGE)


if __name__ == "__main__":
    raise SystemExit(main())
