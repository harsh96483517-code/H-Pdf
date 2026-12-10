#!/usr/bin/env python3
from __future__ import annotations

import argparse
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from releasing import bump, checks, project  # noqa: E402


def display(path: Path) -> str:
    try:
        return str(path.relative_to(project.REPOSITORY_ROOT))
    except ValueError:
        return str(path)


def report(problems: list[str], success: str) -> int:
    for problem in problems:
        print(f"release.py: {problem}", file=sys.stderr)
    if problems:
        print(f"release.py: {len(problems)} problem(s), the release is not ready", file=sys.stderr)
        return 1
    print(success)
    return 0


def command_bump(options: argparse.Namespace) -> int:
    changed = bump.bump(options.version)
    version = project.current_version()
    print(f"Version {version.name}, code {version.code}. Changed:")
    for path in changed:
        print(f"  {display(path)}")
    print(f"Write the store notes in {display(project.notes_path(project.DEFAULT_NOTES_LOCALE, version.code))}, "
          f"then run release.py sync-notes")
    return 0


def command_sync_notes(options: argparse.Namespace) -> int:
    written = bump.sync_store_notes(project.current_version())
    print(f"Wrote {len(written)} store notes copies")
    for path in written:
        print(f"  {display(path)}")
    return 0


def command_check(options: argparse.Namespace) -> int:
    from releasing import publish
    version = project.current_version()
    return report(checks.run_all() + publish.store_text_problems(version),
                  f"Version {version.name}, code {version.code}: the release content is consistent")


def command_build(options: argparse.Namespace) -> int:
    from releasing import build
    manifest = build.build()
    print(f"Version {manifest['version']}, code {manifest['version_code']}, commit {manifest['commit'][:8]}"
          f"{'' if manifest['tree_clean'] else ', with uncommitted changes'}. Staged in "
          f"{display(build.STAGING)}:")
    for relative, entry in manifest["files"].items():
        print(f"  {relative}  {entry['bytes'] / 1e6:.2f} MB")
    print("The APK and bundle builds wrote " + ("the same R8 mapping" if manifest["same_mapping"] else
                                                 "different R8 mappings, both are kept"))
    print("Every native library matches its debug symbols in the APKs and the bundle")
    return 0


def command_verify(options: argparse.Namespace) -> int:
    from releasing import archive, verify
    version = project.current_version()
    signed = options.signed.expanduser().resolve()
    status = report(verify.verify(signed),
                    f"Version {version.name}: every signed APK and the bundle carry the release certificate, the "
                    f"right version and version codes, the staged build's native libraries and matching native "
                    f"debug symbols and R8 mappings")
    if status == 0:
        print(f"Archived the signed files, symbols, mappings and build manifest in {display(archive.archive(signed))}")
    return status


def command_status(options: argparse.Namespace) -> int:
    from releasing import stores
    version = project.current_version()
    channels = stores.status(options.play_key if options.play else None)
    width = max(len(channel.name) for channel in channels)
    for channel in channels:
        mark = "    " if not channel.checked else "ok  " if channel.version == version.name else "old "
        print(f"{mark}{channel.name.ljust(width)}  {channel.version or 'unknown'}  {channel.detail}")
    return 0 if stores.all_current(channels, version.name) else 1


def command_publish(options: argparse.Namespace) -> int:
    from releasing import publish
    if not 0 < options.fraction <= 1:
        print("release.py: --fraction must be above 0 and at most 1", file=sys.stderr)
        return 2
    done = publish.publish(options.signed.expanduser().resolve(), options.play_key, options.fraction,
                           options.notes.expanduser().resolve() if options.notes else None)
    for line in done:
        print(line)
    return 0


def command_listing(options: argparse.Namespace) -> int:
    from releasing import publish
    for line in publish.update_store_listing(options.play_key, options.apply):
        print(line)
    return 0


def command_rollout(options: argparse.Namespace) -> int:
    from releasing import rollout
    if options.halt:
        lines, ready = rollout.halt(options.play_key), True
    else:
        ready, lines = rollout.rollout(options.play_key, options.apply)
    for line in lines:
        print(line)
    return 0 if ready else 1


def command_issues(options: argparse.Namespace) -> int:
    from releasing import issues
    for line in issues.run(project.current_version(), options.apply):
        print(line)
    return 0


def command_fdroid_build(options: argparse.Namespace) -> int:
    from releasing import fdroid
    for line in fdroid.build(keep=options.keep):
        print(line)
    return 0


def command_size_check(options: argparse.Namespace) -> int:
    from releasing import gate
    problems, detail = gate.size_check()
    return report(problems, detail)


def command_perf_compare(options: argparse.Namespace) -> int:
    from releasing import gate
    return gate.perf_compare(options.serial, options.lease_script, options.lease_agent, options.runs)


def command_perf_budgets(options: argparse.Namespace) -> int:
    from releasing import gate
    return gate.perf_budgets(options.serial, options.lease_script, options.lease_agent, options.output,
                             options.report_only, options.class_timeout)


def positive_int(value: str) -> int:
    number = int(value)
    if number <= 0:
        raise argparse.ArgumentTypeError("must be positive")
    return number


def add_emulator(command: argparse.ArgumentParser) -> None:
    command.add_argument("--serial", metavar="SERIAL", help="emulator to lease and run on, default the first in "
                                                             "testing/runner/fleet.local.txt")
    command.add_argument("--lease-script", type=Path, metavar="PATH",
                         help="lease-an-emulator.sh, default ../Scripts/android-emulator next to the repository")
    command.add_argument("--lease-agent", metavar="NAME", help="name to hold the lease under, default mjpdf-gate-<pid>")


def command_gate(options: argparse.Namespace) -> int:
    from releasing import gate
    passed, summary = gate.run(gate.Options(serials=options.serial, lease_script=options.lease_script,
                                            lease_agent=options.lease_agent, class_timeout=options.class_timeout))
    print(f"{'PASS' if passed else 'FAIL'}, report in {display(summary)}")
    return 0 if passed else 1


def command_play_probe(options: argparse.Namespace) -> int:
    from releasing import play
    for line in play.probe(play.session(options.play_key)):
        print(line)
    return 0


def command_play_key_protect(options: argparse.Namespace) -> int:
    from releasing import play
    target = play.protect_key(options.key, options.play_key)
    print(f"Encrypted the Play key into {target} and deleted {options.key.expanduser()}. "
          f"Empty the trash too if the file was ever moved there.")
    return 0


def add_play_key(command: argparse.ArgumentParser) -> None:
    command.add_argument("--play-key", type=Path, default=project.PLAY_KEY, metavar="PATH",
                         help=f"encrypted Google Play service account key, default {project.PLAY_KEY}; "
                              f"its passphrase is asked for on the terminal")


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(
        prog="tools/release.py",
        description="Release steps for MJ PDF that must run the same way every time.",
        epilog="Exit status: 0 on success, 1 when a step or check fails, 2 usage.",
    )
    commands = result.add_subparsers(dest="command", required=True, metavar="COMMAND")

    bump_parser = commands.add_parser(
        "bump", help="set the new versionName, the next versionCode, the changelog heading and an empty store "
                     "notes file, on a clean working tree")
    bump_parser.add_argument("version", metavar="VERSION", help="new version, such as 3.2.0")
    bump_parser.set_defaults(handler=command_bump)

    sync_parser = commands.add_parser(
        "sync-notes", help="copy each language's store notes to every version code Play, F-Droid and "
                           "IzzyOnDroid read")
    sync_parser.set_defaults(handler=command_sync_notes)

    check_parser = commands.add_parser(
        "check", help="fail when the version, changelog, README, store notes, translations or What's New "
                      "disagree or are left from the last release")
    check_parser.set_defaults(handler=command_check)

    build_parser = commands.add_parser(
        "build", help="build the release APKs, stage them with their R8 mapping and native debug symbols, then "
                      "build the Play bundle and stage it with its own; fail unless every native library matches "
                      "its symbols and the bundle carries its symbols and mapping")
    build_parser.set_defaults(handler=command_build)

    issues_parser = commands.add_parser(
        "issues", help="for the version's GitHub milestone: show which issues with the done label would move to "
                       "Done on the board and close, and whether the milestone closes; changes nothing without "
                       "--apply")
    issues_parser.add_argument("--apply", action="store_true", help="move, close and close the milestone")
    issues_parser.set_defaults(handler=command_issues)

    fdroid_parser = commands.add_parser(
        "fdroid-build", help="build HEAD the way the F-Droid recipe does, in a fresh clone: its version code edit, "
                             "PDFium from source for arm64-v8a and the single ABI release build; fail unless the "
                             "APK has F-Droid's version code and only arm64-v8a native code")
    fdroid_parser.add_argument("--keep", action="store_true", help="keep the clone for inspection")
    fdroid_parser.set_defaults(handler=command_fdroid_build)

    size_parser = commands.add_parser(
        "size-check", help="fail when the built arm64 APK is more than 15%% larger or smaller than the last "
                           "release's")
    size_parser.set_defaults(handler=command_size_check)

    perf_compare_parser = commands.add_parser(
        "perf-compare", help="build the benchmark APK and time list opens, handle drags, the selection card, the "
                             "reader menu and Text Mode against the last release's archived APK; fail above 1.5 "
                             "times the old median, warn above 1.15")
    add_emulator(perf_compare_parser)
    perf_compare_parser.add_argument("--runs", type=positive_int, default=5, help="measured repeats per action, default 5")
    perf_compare_parser.set_defaults(handler=command_perf_compare)

    perf_budgets_parser = commands.add_parser(
        "perf-budgets", help="build the benchmark and macrobenchmark APKs, run the macrobenchmarks on one emulator "
                             "and fail when a result breaks a budget in PerfBudgets.kt")
    add_emulator(perf_budgets_parser)
    perf_budgets_parser.add_argument("--output", type=Path, metavar="DIRECTORY",
                                     help="where to keep benchmarkData.json, default the gate report directory")
    perf_budgets_parser.add_argument("--report-only", action="store_true",
                                     help="print the comparison and exit zero on a breach, for calibration")
    perf_budgets_parser.add_argument("--class-timeout", type=positive_int, default=900, metavar="SECONDS",
                                     help="stop a benchmark class with no result after this long, default 900")
    perf_budgets_parser.set_defaults(handler=command_perf_budgets)

    gate_parser = commands.add_parser(
        "gate", help="run every release stage in order: content check, unit tests, lint, release build, debug "
                     "hook guard, APK size, performance against the last release, macrobenchmark budgets, "
                     "screenshot baselines audit, full end to end run; stop at the first failure and fix nothing")
    gate_parser.add_argument("--serial", action="append", default=[], metavar="SERIAL",
                             help="emulator for the end to end run, repeatable, default the fleet file; the "
                                  "performance stages use the first")
    gate_parser.add_argument("--lease-script", type=Path, metavar="PATH",
                             help="passed on to fleet.py and the performance stages")
    gate_parser.add_argument("--lease-agent", metavar="NAME", help="passed on to fleet.py and the performance stages")
    gate_parser.add_argument("--class-timeout", type=positive_int, default=900, metavar="SECONDS",
                             help="time limit per macrobenchmark class, default 900")
    gate_parser.set_defaults(handler=command_gate)

    verify_parser = commands.add_parser(
        "verify", help="after signing: fail unless every signed APK has one signer with the pinned release "
                       "certificate, the version and version code of its ABI, its native code and matching "
                       "native debug symbols")
    verify_parser.add_argument("--signed", type=Path, default=project.REPOSITORY_ROOT / "signed", metavar="DIR",
                               help="directory with the signed APKs, default signed/ in the repository")
    verify_parser.set_defaults(handler=command_verify)

    publish_parser = commands.add_parser(
        "publish", help="after release.py verify: tag HEAD, push the tag to GitLab, create the GitLab release with "
                        "the five APKs, and start the staged Play production rollout; refuses unless HEAD is "
                        "GitLab main, the tree is clean and every check passes; a second run resumes")
    publish_parser.add_argument("--signed", type=Path, default=project.REPOSITORY_ROOT / "signed", metavar="DIR",
                                help="directory with the signed APKs, default signed/ in the repository")
    publish_parser.add_argument("--notes", type=Path, metavar="FILE",
                                help="GitLab release page text, default the version's change_log.md entry")
    publish_parser.add_argument("--fraction", type=float, default=0.2, metavar="SHARE",
                                help="share of Play users the rollout starts with, default 0.2")
    add_play_key(publish_parser)
    publish_parser.set_defaults(handler=command_publish)

    listing_parser = commands.add_parser(
        "listing", help="update the Play store texts, phone screenshots and feature graphic from fastlane/metadata "
                        "without a new release; a dry run without --apply")
    listing_parser.add_argument("--apply", action="store_true", help="commit the changes to Play")
    add_play_key(listing_parser)
    listing_parser.set_defaults(handler=command_listing)
    rollout_parser = commands.add_parser(
        "rollout", help="read Play vitals for the version rolling out; exit 0 when 3 days have passed and its "
                        "user perceived crash and ANR rates are under Play's bad behavior limits and at most "
                        "twice the previous version's, 1 while holding")
    action = rollout_parser.add_mutually_exclusive_group()
    action.add_argument("--apply", action="store_true", help="when ready, roll out to everyone")
    action.add_argument("--halt", action="store_true", help="halt the rollout in progress")
    add_play_key(rollout_parser)
    rollout_parser.set_defaults(handler=command_rollout)

    status_parser = commands.add_parser(
        "status", help="show the version live on the GitLab release, the mudlej.com download link, F-Droid, "
                       "IzzyOnDroid and each Play track; exit 0 only when all serve the current version")
    status_parser.add_argument("--play", action="store_true",
                               help="also read the Play tracks, which asks for the Play key passphrase")
    add_play_key(status_parser)
    status_parser.set_defaults(handler=command_status)

    protect_parser = commands.add_parser(
        "play-key-protect", help="encrypt a downloaded Play service account key with a passphrase typed on the "
                                 "terminal, then delete the plain file; every Play command asks for the "
                                 "passphrase on the terminal")
    protect_parser.add_argument("key", type=Path, metavar="JSON", help="the downloaded service account key")
    add_play_key(protect_parser)
    protect_parser.set_defaults(handler=command_play_key_protect)

    probe_parser = commands.add_parser(
        "play-probe", help="sign in to Google Play and show the tracks, the uploaded APKs and bundles, the "
                           "store listing languages and the vitals data, changing nothing")
    add_play_key(probe_parser)
    probe_parser.set_defaults(handler=command_play_probe)
    return result


def main(argv: list[str] | None = None) -> int:
    options = parser().parse_args(argv)
    try:
        return options.handler(options)
    except ModuleNotFoundError as error:
        module = (error.name or "unknown").split(".")[0]
        print(f"release.py: the Python module {module} is missing for {sys.executable}. Install it with "
              f"sudo pacman -S python-{module} on Arch, sudo apt install python3-{module} on Debian, or run "
              f"inside the mj-pdf distrobox", file=sys.stderr)
        return 1
    except (RuntimeError, ValueError, OSError) as error:
        print(f"release.py: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
