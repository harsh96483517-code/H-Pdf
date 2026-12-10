from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import time
from contextlib import contextmanager
from dataclasses import dataclass
from pathlib import Path

import requests

from releasing import project
from releasing.project import Version
from releasing.stores import GITLAB_PROJECT_ID

ROOT = project.REPOSITORY_ROOT
UNSIGNED_ARM64 = ROOT / "app" / "build" / "release-staging" / "apk" / "app-arm64-v8a-release-unsigned.apk"
UNSIGNED_UNIVERSAL = UNSIGNED_ARM64.with_name("app-universal-release-unsigned.apk")
SIZE_TOLERANCE = 0.15
RUNNER = ROOT / "testing" / "runner"
RELEASES = ROOT / "work" / "releases"
RELEASE_APKS = ("mj-pdf-universal.apk", "mj-pdf-x86_64.apk")
BENCHMARK_APK = ROOT / "app" / "build" / "outputs" / "apk" / "benchmark" / "app-benchmark.apk"
MACROBENCHMARK_APK = ROOT / "macrobenchmark" / "build" / "outputs" / "apk" / "benchmark" / "macrobenchmark-benchmark.apk"
APP_PACKAGE = "com.gitlab.mudlej.MjPdfReader"
APP_LAUNCHER = f"{APP_PACKAGE}.Launcher"
MACROBENCHMARK_PACKAGE = f"{APP_PACKAGE}.macrobenchmark"
ORCHESTRATOR_PACKAGE = "androidx.test.orchestrator"
MACROBENCHMARK_RUNNER = f"{MACROBENCHMARK_PACKAGE}/androidx.test.runner.AndroidJUnitRunner"
MACROBENCHMARK_OUTPUT = f"/sdcard/Android/media/{MACROBENCHMARK_PACKAGE}"
MACROBENCHMARK_SOURCES = ROOT / "macrobenchmark" / "src" / "main" / "java" / "com" / "gitlab" / "mudlej" / "MjPdfReader" / "macrobenchmark"
MACROBENCHMARK_FIXTURES = ("perf-small.pdf", "perf-scanned-40.pdf", "perf-500p.pdf",
                           "perf-500-highlights-one-page.pdf")
MACROBENCHMARK_FIXTURE_DIRECTORY = "/sdcard/Download"
MACROBENCHMARK_SUPPRESSED_ERRORS = "EMULATOR,DEBUGGABLE,UNLOCKED,LOW-BATTERY"
MACROBENCHMARK_CLASS_TIMEOUT = 900
FIRST_LAUNCH_SECONDS = 5
FIRST_LAUNCH_SCREENS = ("intro", "what is new")
LEASE_TASK = "MJ PDF release gate performance"


@dataclass(frozen=True)
class Stage:
    name: str
    command: list[str]


@dataclass(frozen=True)
class Options:
    serials: list[str]
    lease_script: Path | None
    lease_agent: str | None
    class_timeout: int = MACROBENCHMARK_CLASS_TIMEOUT


def device_arguments(options: Options) -> list[str]:
    arguments = ["--serial", options.serials[0]] if options.serials else []
    if options.lease_script:
        arguments += ["--lease-script", str(options.lease_script)]
    if options.lease_agent:
        arguments += ["--lease-agent", options.lease_agent]
    return arguments


def stages(options: Options) -> list[Stage]:
    gradlew = str(ROOT / "gradlew")
    release = [sys.executable, str(ROOT / "tools" / "release.py")]
    fleet = [sys.executable, str(ROOT / "testing" / "runner" / "fleet.py"), "--full",
             "--status-file", str(report_directory(project.current_version()) / "fleet-status.json")]
    for serial in options.serials:
        fleet += ["--serial", serial]
    if options.lease_script:
        fleet += ["--lease-script", str(options.lease_script)]
    if options.lease_agent:
        fleet += ["--lease-agent", options.lease_agent]
    return [
        Stage("release content check", [sys.executable, str(ROOT / "tools" / "release.py"), "check"]),
        Stage("unit tests and test compile", ["just", "--justfile", str(ROOT / "justfile"), "check"]),
        Stage("lint", [gradlew, "-p", str(ROOT), ":app:lintRelease"]),
        Stage("release build", ["just", "--justfile", str(ROOT / "justfile"), "build-release"]),
        Stage("debug hook guard", [str(ROOT / "testing" / "runner" / "release-guard.sh"), "--apk",
                                   str(UNSIGNED_UNIVERSAL)]),
        Stage("F-Droid recipe build", [sys.executable, str(ROOT / "tools" / "release.py"), "fdroid-build"]),
        Stage("APK size against the last release", [sys.executable, str(ROOT / "tools" / "release.py"),
                                                    "size-check"]),
        Stage("performance against the last release", [*release, "perf-compare", *device_arguments(options)]),
        Stage("macrobenchmarks against their budgets", [*release, "perf-budgets", *device_arguments(options),
                                                        "--class-timeout", str(options.class_timeout)]),
        Stage("screenshot baselines audit", [sys.executable, str(ROOT / "testing" / "goldens" / "tools" / "check.py")]),
        Stage("full end to end run", fleet),
    ]


def report_directory(version: Version) -> Path:
    return ROOT / "work" / f"release-{version.name}" / "gate"


def previous_arm64_size(version: Version) -> tuple[str, int]:
    tag = project.previous_release_tag(version)
    if tag is None:
        raise RuntimeError(f"no release before {version.tag} to compare the APK size with")
    result = subprocess.run(["glab", "api", f"projects/{GITLAB_PROJECT_ID}/releases/{tag}"],
                            capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError(f"glab could not read the GitLab release {tag}")
    links = json.loads(result.stdout).get("assets", {}).get("links", [])
    link = next((link for link in links if link.get("url", "").endswith("/mj-pdf-arm64.apk")), None)
    if link is None:
        raise RuntimeError(f"the GitLab release {tag} has no mj-pdf-arm64.apk")
    response = requests.head(link["url"], allow_redirects=True, timeout=60)
    if response.status_code != 200 or "Content-Length" not in response.headers:
        raise RuntimeError(f"could not read the size of the {tag} arm64 APK")
    return tag, int(response.headers["Content-Length"])


def size_problems(new_size: int, old_size: int, tag: str) -> list[str]:
    change = (new_size - old_size) / old_size
    if abs(change) > SIZE_TOLERANCE:
        return [f"the arm64 APK is {new_size / 1e6:.1f} MB, {change:+.0%} against {old_size / 1e6:.1f} MB in {tag}, "
                f"more than {SIZE_TOLERANCE:.0%}"]
    return []


def size_check() -> tuple[list[str], str]:
    version = project.current_version()
    if not UNSIGNED_ARM64.is_file():
        return [f"no {UNSIGNED_ARM64.name}, run just build-release"], ""
    tag, old_size = previous_arm64_size(version)
    new_size = UNSIGNED_ARM64.stat().st_size
    return size_problems(new_size, old_size, tag), f"arm64 APK {new_size / 1e6:.1f} MB, {tag} {old_size / 1e6:.1f} MB"


def run(options: Options) -> tuple[bool, Path]:
    version = project.current_version()
    directory = report_directory(version)
    directory.mkdir(parents=True, exist_ok=True)
    (directory / "REPORT.md").unlink(missing_ok=True)
    summary = [f"# Release gate for {version.name}", "", f"Commit {project.git('rev-parse', 'HEAD')}", ""]
    passed = True
    for index, stage in enumerate(stages(options), 1):
        log = directory / f"{index:02d}-{stage.name.replace(' ', '-')}.log"
        print(f"[{index}] {stage.name}", flush=True)
        started = time.monotonic()
        with log.open("w", encoding="utf-8") as output:
            try:
                status = subprocess.run(stage.command, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT).returncode
            except OSError as error:
                output.write(f"could not start {stage.command[0]}: {error}\n")
                status = 127
        minutes = (time.monotonic() - started) / 60
        result = "pass" if status == 0 else f"FAIL, exit {status}"
        summary.append(f"- {stage.name}: {result}, {minutes:.1f} min, log {log.name}")
        print(f"    {result}, {minutes:.1f} min", flush=True)
        if status != 0:
            passed = False
            summary += ["", f"Stopped at {stage.name}. Nothing was fixed or retried."]
            break
    summary += ["", "Verdict: " + ("PASS" if passed else "FAIL")]
    report = directory / "REPORT.md"
    report.write_text("\n".join(summary) + "\n", encoding="utf-8")
    return passed, report


def previous_release_apk(version: Version) -> Path:
    tag = project.previous_release_tag(version)
    if tag is None:
        raise RuntimeError(f"no release before {version.tag} to compare the performance with")
    directory = RELEASES / tag.removeprefix("V")
    for name in RELEASE_APKS:
        if (directory / name).is_file():
            return directory / name
    raise RuntimeError(f"{directory} holds neither {' nor '.join(RELEASE_APKS)}")


def gradle(*tasks: str) -> None:
    status = subprocess.run([str(ROOT / "gradlew"), "-p", str(ROOT), *tasks], cwd=ROOT).returncode
    if status != 0:
        raise RuntimeError(f"gradle {' '.join(tasks)} failed with exit {status}")


@contextmanager
def leased_emulator(serial: str | None, lease_script: Path | None, lease_agent: str | None):
    if str(RUNNER) not in sys.path:
        sys.path.insert(0, str(RUNNER))
    import fleet
    from mjpdf_runner.devices import LeaseManager

    if serial is None:
        listed = fleet.read_fleet_file(RUNNER / fleet.FLEET_FILE_NAME)
        if not listed:
            raise RuntimeError(f"no --serial given and {fleet.FLEET_FILE_NAME} lists no emulator")
        serial = listed[0]
    manager = LeaseManager(lease_script or fleet.default_lease_script(ROOT),
                           lease_agent or f"mjpdf-gate-{os.getpid()}", task=LEASE_TASK)
    manager.claim((serial,))
    try:
        yield serial
    finally:
        manager.release()


def adb(serial: str, *arguments: str, check: bool = True) -> str:
    result = subprocess.run(["adb", "-s", serial, *arguments], capture_output=True, text=True)
    if check and result.returncode != 0:
        raise RuntimeError(f"adb {' '.join(arguments)} failed: {(result.stderr or result.stdout).strip()}")
    return result.stdout


def perf_compare(serial: str | None, lease_script: Path | None, lease_agent: str | None, runs: int) -> int:
    version = project.current_version()
    old = previous_release_apk(version)
    gradle(":app:assembleBenchmark")
    report = report_directory(version) / "perf-compare.md"
    report.parent.mkdir(parents=True, exist_ok=True)
    with leased_emulator(serial, lease_script, lease_agent) as chosen:
        return subprocess.run([sys.executable, str(RUNNER / "perf-compare.py"), "--old", str(old),
                               "--new", str(BENCHMARK_APK), "--serial", chosen, "--runs", str(runs),
                               "--report", str(report)], cwd=ROOT).returncode


def instrumentation_problems(output: str) -> list[str]:
    if re.search(r"^OK \(\d+ tests?\)", output, re.MULTILINE):
        return []
    failures = re.findall(r"^\d+\) (\S+)", output, re.MULTILINE)
    if failures:
        return [f"the macrobenchmark {name} failed" for name in failures]
    return ["the macrobenchmark run did not report OK"]


def macrobenchmark_classes() -> list[str]:
    found = []
    for source in sorted(MACROBENCHMARK_SOURCES.glob("*.kt")):
        text = source.read_text(encoding="utf-8")
        if "@Test" in text:
            found += re.findall(r"^class (\w+)", text, re.MULTILINE)
    return found


def run_macrobenchmark_class(serial: str, benchmark: str, class_timeout: int) -> str | None:
    command = ["adb", "-s", serial, "shell", "am", "instrument", "-w", "-e", "class",
               f"{MACROBENCHMARK_PACKAGE}.{benchmark}", "-e", "androidx.benchmark.suppressErrors",
               MACROBENCHMARK_SUPPRESSED_ERRORS, MACROBENCHMARK_RUNNER]
    try:
        return subprocess.run(command, capture_output=True, text=True, timeout=class_timeout).stdout
    except subprocess.TimeoutExpired:
        for package in (MACROBENCHMARK_PACKAGE, APP_PACKAGE, ORCHESTRATOR_PACKAGE):
            adb(serial, "shell", "am", "force-stop", package, check=False)
        return None


def run_macrobenchmarks(serial: str, output: Path, class_timeout: int = MACROBENCHMARK_CLASS_TIMEOUT) -> list[str]:
    fixtures = ROOT / "testing" / "fixtures" / "out"
    missing = [name for name in MACROBENCHMARK_FIXTURES if not (fixtures / name).is_file()]
    if missing:
        return [f"{', '.join(missing)} missing from {fixtures}, run just generate-test-pdfs"]
    pushed = []
    try:
        for name in MACROBENCHMARK_FIXTURES:
            adb(serial, "push", str(fixtures / name), f"{MACROBENCHMARK_FIXTURE_DIRECTORY}/{name}")
            pushed.append(f"{MACROBENCHMARK_FIXTURE_DIRECTORY}/{name}")
        adb(serial, "uninstall", APP_PACKAGE, check=False)
        adb(serial, "uninstall", MACROBENCHMARK_PACKAGE, check=False)
        adb(serial, "install", "-g", str(BENCHMARK_APK))
        adb(serial, "shell", "appops", "set", "--uid", APP_PACKAGE, "MANAGE_EXTERNAL_STORAGE", "allow")
        adb(serial, "install", "-g", str(MACROBENCHMARK_APK))
        for _ in FIRST_LAUNCH_SCREENS:
            adb(serial, "shell", "am", "start", "-W", "-n", f"{APP_PACKAGE}/{APP_LAUNCHER}")
            time.sleep(FIRST_LAUNCH_SECONDS)
            adb(serial, "shell", "am", "force-stop", APP_PACKAGE)
        output.mkdir(parents=True, exist_ok=True)
        for stale in [*output.glob("*benchmarkData.json"), *output.glob("*-instrumentation.log")]:
            stale.unlink()
        problems = []
        for benchmark in macrobenchmark_classes():
            adb(serial, "shell", "rm", "-rf", MACROBENCHMARK_OUTPUT)
            log = run_macrobenchmark_class(serial, benchmark, class_timeout)
            if log is None:
                problems.append(f"{benchmark}: no result after {class_timeout} seconds, stopped")
                continue
            (output / f"{benchmark}-instrumentation.log").write_text(log, encoding="utf-8")
            problems += [f"{benchmark}: {problem}" for problem in instrumentation_problems(log)]
            listing = adb(serial, "shell", "ls", MACROBENCHMARK_OUTPUT, check=False).split()
            reports = [name for name in listing if name.endswith("benchmarkData.json")]
            for name in reports:
                adb(serial, "pull", f"{MACROBENCHMARK_OUTPUT}/{name}", str(output / f"{benchmark}-{name}"))
            if not reports and not re.search(r"^OK \(0 tests\)", log, re.MULTILINE):
                problems.append(f"{benchmark}: no benchmarkData.json under {MACROBENCHMARK_OUTPUT}")
        return problems
    finally:
        adb(serial, "shell", "rm", "-rf", MACROBENCHMARK_OUTPUT, check=False)
        if pushed:
            adb(serial, "shell", "rm", "-f", *pushed, check=False)
        adb(serial, "uninstall", MACROBENCHMARK_PACKAGE, check=False)
        adb(serial, "uninstall", APP_PACKAGE, check=False)


def perf_budgets(serial: str | None, lease_script: Path | None, lease_agent: str | None,
                 output: Path | None, report_only: bool,
                 class_timeout: int = MACROBENCHMARK_CLASS_TIMEOUT) -> int:
    version = project.current_version()
    output = output or report_directory(version) / "macrobenchmark"
    gradle(":app:assembleBenchmark", ":macrobenchmark:assembleBenchmark")
    with leased_emulator(serial, lease_script, lease_agent) as chosen:
        problems = run_macrobenchmarks(chosen, output, class_timeout)
    for problem in problems:
        print(f"release.py: {problem}", file=sys.stderr)
    if not list(output.glob("*benchmarkData.json")):
        return 1
    command = [sys.executable, str(RUNNER / "check-perf-budgets.py"), str(output)]
    if report_only:
        command.append("--report-only")
    status = subprocess.run(command, cwd=ROOT).returncode
    return 1 if problems else status
