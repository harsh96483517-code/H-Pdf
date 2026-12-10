#!/usr/bin/env python3
from __future__ import annotations

import argparse
import shlex
import subprocess
from pathlib import Path

REPOSITORY_ROOT = Path(__file__).resolve().parent.parent
MODULES = {
    "app": ":app",
    "viewer": ":AndroidPdfViewer:android-pdf-viewer",
    "pdfium": ":PdfiumAndroid",
}
TASK = "testDebugUnitTest"
MODULE_CHOICES = "{" + ",".join(MODULES) + "}"


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(
        prog="tools/unit-tests.py",
        description="Run the JVM unit tests of MJ PDF Reader with Gradle. With no module, all three "
                    "modules run in one Gradle invocation.",
        epilog="Exit status: Gradle's exit status, or 2 for a usage error.",
    )
    result.add_argument("module", nargs="?", default="", metavar=MODULE_CHOICES,
                        help="app for the application, viewer for the viewer library, "
                             "pdfium for the PDFium bindings")
    result.add_argument("filter", nargs="?", default="",
                        help="test filter handed to Gradle as --tests, needs a module, "
                             "for example '*BackupCodecTest*'")
    result.add_argument("--offline", action="store_true", help="pass --offline to Gradle")
    return result


def gradle_arguments(module: str, test_filter: str, offline: bool,
                     argument_parser: argparse.ArgumentParser) -> list[str]:
    if module and module not in MODULES:
        argument_parser.error(f"unknown module {module!r}, valid modules are {', '.join(MODULES)}")
    if test_filter and not module:
        argument_parser.error(f"a filter needs a module, valid modules are {', '.join(MODULES)}")
    if module:
        arguments = [f"{MODULES[module]}:{TASK}"]
        if test_filter:
            arguments += ["--tests", test_filter]
    else:
        arguments = [f"{path}:{TASK}" for path in MODULES.values()]
    if offline:
        arguments.append("--offline")
    return arguments


def main(argv: list[str] | None = None) -> int:
    argument_parser = parser()
    options = argument_parser.parse_args(argv)
    arguments = gradle_arguments(options.module, options.filter, options.offline, argument_parser)
    print(shlex.join(["./gradlew", *arguments]), flush=True)
    try:
        return subprocess.run([str(REPOSITORY_ROOT / "gradlew"), *arguments], cwd=REPOSITORY_ROOT).returncode
    except KeyboardInterrupt:
        return 130


if __name__ == "__main__":
    raise SystemExit(main())
