#!/usr/bin/env python3
from __future__ import annotations

import argparse
import ctypes.util
import hashlib
import importlib
import io
import os
import re
import shlex
import shutil
import subprocess
import sys
from contextlib import redirect_stdout
from dataclasses import dataclass
from pathlib import Path

REPOSITORY_ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPOSITORY_ROOT))

from build_dependencies import common
from build_dependencies.values import PINNED_NDK_VERSION

FIXTURES_ROOT = REPOSITORY_ROOT / "testing" / "fixtures"
NATIVE_LIBRARY_ROOT = REPOSITORY_ROOT / "PdfiumAndroid" / "src" / "main" / "libs"
TEST_PDF_MANIFEST = FIXTURES_ROOT / "out" / "MANIFEST.json"
MINIMUM_JAVA_VERSION = 17
ANDROID_PLATFORM = "android-36"
BUILD_TOOLS_VERSION = "36.0.0"
ABIS = ("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
NATIVE_LIBRARIES = ("libc++_shared.so", "libjniPdfium.so", "libmodft2.so", "libmodpdfium.so", "libmodpng.so")
SDK_VARIABLES = ("ANDROID_HOME", "ANDROID_SDK_ROOT")
SDK_PLACEHOLDER = "/path/to/android-sdk"
JAVA_FIX = "sudo apt install openjdk-17-jdk-headless"
TEST_PDF_FONT_PACKAGE = "fonts-dejavu-core"
TEST_PDF_LIBRARIES = (
    ("cairo", "libcairo2"),
    ("pangocairo-1.0", "libpangocairo-1.0-0"),
    ("pangoft2-1.0", "libpangoft2-1.0-0"),
    ("pango-1.0", "libpango-1.0-0"),
    ("fontconfig", "libfontconfig1"),
    ("gobject-2.0", "libglib2.0-0"),
    ("glib-2.0", "libglib2.0-0"),
    ("harfbuzz", "libharfbuzz0b"),
    ("freetype", "libfreetype6"),
    ("fribidi", "libfribidi0"),
    ("pixman-1", "libpixman-1-0"),
    ("z", "zlib1g"),
)


@dataclass(frozen=True)
class Item:
    name: str
    present: bool
    detail: str
    fix: str = ""
    required: bool = True

    def line(self) -> str:
        label = self.name if self.required else f"{self.name} (not required)"
        if self.present:
            return f"OK       {label}: {self.detail}"
        return f"MISSING  {label}: {self.detail}, fix: {self.fix}"


def java_major_version(version: str) -> int | None:
    numbers = [int(number) for number in re.findall(r"\d+", version)]
    if not numbers:
        return None
    if numbers[0] == 1 and len(numbers) > 1:
        return numbers[1]
    return numbers[0]


def java_item() -> Item:
    name = f"Java {MINIMUM_JAVA_VERSION} or newer"
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        java = Path(java_home) / "bin" / "java"
        if not java.is_file():
            return Item(name, False, f"JAVA_HOME is {java_home} but {java} does not exist", JAVA_FIX)
        command = str(java)
    else:
        found = shutil.which("java")
        if found is None:
            return Item(name, False, "java is not on PATH and JAVA_HOME is not set", JAVA_FIX)
        command = found
    try:
        output = subprocess.run([command, "-version"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                text=True, timeout=60).stdout
    except (OSError, subprocess.SubprocessError) as error:
        return Item(name, False, f"{command} -version failed: {error}", JAVA_FIX)
    match = re.search(r'version "([^"]+)"', output)
    major = java_major_version(match.group(1)) if match else None
    if match is None or major is None:
        return Item(name, False, f"cannot read the version printed by {command} -version", JAVA_FIX)
    if major < MINIMUM_JAVA_VERSION:
        return Item(name, False, f"{command} is version {match.group(1)}", JAVA_FIX)
    return Item(name, True, f"{match.group(1)} at {command}")


def skipped_sdk_dir() -> str | None:
    sdk_dir = common.local_properties_sdk_dir()
    if sdk_dir and not Path(sdk_dir).is_dir():
        return sdk_dir
    return None


def resolve_sdk() -> tuple[str | None, str]:
    sdk_dir = common.local_properties_sdk_dir()
    if sdk_dir and Path(sdk_dir).is_dir():
        return sdk_dir, common.LOCAL_PROPERTIES_SDK_SOURCE
    for variable in SDK_VARIABLES:
        value = os.environ.get(variable)
        if value:
            return value, variable
    return None, ""


def sdk_item(sdk: str | None, source: str) -> Item:
    name = "Android SDK"
    fix = f"export {SDK_VARIABLES[0]}={SDK_PLACEHOLDER}"
    skipped = skipped_sdk_dir()
    note = (f", note: sdk.dir in local.properties names {skipped}, which does not exist, so it is skipped"
            if skipped else "")
    if sdk is None:
        return Item(name, False, f"not found in sdk.dir in local.properties, {' or '.join(SDK_VARIABLES)}{note}",
                    fix)
    if not Path(sdk).is_dir():
        return Item(name, False, f"{sdk} from {source} is not a directory{note}", fix)
    return Item(name, True, f"{sdk} from {source}{note}")


def sdkmanager_command(sdk: Path | None) -> str:
    if sdk is not None:
        for candidate in (sdk / "cmdline-tools" / "latest" / "bin" / "sdkmanager",
                          sdk / "cmdline-tools" / "bin" / "sdkmanager"):
            if candidate.is_file():
                return shlex.quote(str(candidate))
    return "sdkmanager"


def sdk_package_fix(sdk: Path | None, package: str) -> str:
    return (f"{sdkmanager_command(sdk)} --sdk_root={shlex.quote(str(sdk) if sdk else SDK_PLACEHOLDER)} "
            f"{shlex.quote(package)}")


def sdk_part_item(name: str, sdk: Path | None, relative_path: str, package: str) -> Item:
    fix = sdk_package_fix(sdk, package)
    if sdk is None:
        return Item(name, False, "needs the Android SDK", fix)
    path = sdk / relative_path
    if not path.is_dir():
        return Item(name, False, f"{path} does not exist", fix)
    return Item(name, True, str(path))


def ndk_revision(path: str) -> str | None:
    try:
        text = (Path(path) / "source.properties").read_text(encoding="utf-8")
    except OSError:
        return None
    match = re.search(r"^\s*Pkg\.Revision\s*=\s*(\S+)", text, re.MULTILINE)
    return match.group(1) if match else None


def ndk_item(sdk: Path | None) -> Item:
    name = "Android NDK"
    output = io.StringIO()
    try:
        with redirect_stdout(output):
            path, source = common.resolve_ndk()
    except SystemExit:
        message = output.getvalue().strip().removeprefix("* Error !!! ")
        return Item(name, False, message,
                    f"point {common.NDK_ENVIRONMENT_VARIABLE} at an NDK, or unset it to use the pinned one")
    if path is None:
        return Item(name, False, f"{common.NDK_ENVIRONMENT_VARIABLE} is not set and NDK {PINNED_NDK_VERSION} "
                                 f"is not under the SDK", sdk_package_fix(sdk, f"ndk;{PINNED_NDK_VERSION}"))
    revision = ndk_revision(path)
    detail = f"{revision or 'unknown version'} at {path} from {source}"
    if revision != PINNED_NDK_VERSION:
        detail += f", note: the pinned version is {PINNED_NDK_VERSION}"
    return Item(name, True, detail)


def python_module_item(module_name: str, package: str, required: bool = True, purpose: str = "") -> Item:
    name = f"Python module {module_name}{purpose}"
    try:
        module = importlib.import_module(module_name)
    except ImportError:
        return Item(name, False, f"not importable by {sys.executable}", f"sudo apt install {package}",
                    required=required)
    return Item(name, True, f"{getattr(module, '__version__', 'unknown version')} for {sys.executable}",
                required=required)


def requests_item() -> Item:
    return python_module_item("requests", "python3-requests")


def cryptography_item() -> Item:
    return python_module_item("cryptography", "python3-cryptography", required=False,
                              purpose=" for publishing to Play")


def jarsigner_item() -> Item:
    name = "jarsigner for signing the Play bundle"
    java_home = os.environ.get("JAVA_HOME")
    found = Path(java_home) / "bin" / "jarsigner" if java_home else None
    if found is None or not found.is_file():
        located = shutil.which("jarsigner")
        found = Path(located) if located else None
    if found is None:
        return Item(name, False, "not in JAVA_HOME or on PATH", "install a full JDK, not only a JRE", required=False)
    return Item(name, True, str(found), required=False)


def command_item(command: str) -> Item:
    found = shutil.which(command)
    if found is None:
        return Item(command, False, "not on PATH", f"sudo apt install {command}")
    return Item(command, True, found)


def native_library_item(abi: str) -> Item:
    directory = NATIVE_LIBRARY_ROOT / abi
    missing = [library for library in NATIVE_LIBRARIES if not (directory / library).is_file()]
    shown = directory.relative_to(REPOSITORY_ROOT)
    name = f"Native libraries for {abi}"
    if missing:
        return Item(name, False, f"{shown} lacks {', '.join(missing)}", f"just build-native {abi}", required=False)
    return Item(name, True, str(shown), required=False)


def test_pdf_fonts() -> dict[str, str]:
    sys.path.insert(0, str(FIXTURES_ROOT))
    try:
        from lib.doc import FONT_SHA256
    finally:
        sys.path.remove(str(FIXTURES_ROOT))
    return FONT_SHA256


def test_pdf_font_item(required: bool) -> Item:
    fonts = test_pdf_fonts()
    problems = []
    for path, expected in fonts.items():
        font = Path(path)
        if not font.is_file():
            problems.append(f"{font.name} is missing")
        elif hashlib.sha256(font.read_bytes()).hexdigest() != expected:
            problems.append(f"{font.name} differs from the pinned SHA-256")
    name = "DejaVu fonts for the test PDFs"
    directory = Path(next(iter(fonts))).parent
    if problems:
        return Item(name, False, f"in {directory}, {', '.join(problems)}",
                    f"sudo apt install {TEST_PDF_FONT_PACKAGE}", required=required)
    return Item(name, True, f"{len(fonts)} pinned fonts in {directory}", required=required)


def test_pdf_library_item(library: str, package: str, required: bool) -> Item:
    name = f"Library {library} for the test PDFs"
    found = ctypes.util.find_library(library)
    if found is None:
        return Item(name, False, "not found by ctypes.util.find_library", f"sudo apt install {package}",
                    required=required)
    return Item(name, True, found, required=required)


def test_pdf_item() -> Item:
    shown = TEST_PDF_MANIFEST.relative_to(REPOSITORY_ROOT)
    if not TEST_PDF_MANIFEST.is_file():
        return Item("Test PDFs", False, f"{shown} does not exist", "just generate-test-pdfs", required=False)
    return Item("Test PDFs", True, str(shown.parent), required=False)


def collect_items(require_test_pdf_tools: bool = False) -> list[Item]:
    sdk_text, source = resolve_sdk()
    sdk_entry = sdk_item(sdk_text, source)
    sdk = Path(sdk_text) if sdk_entry.present and sdk_text else None
    return [
        java_item(),
        sdk_entry,
        sdk_part_item(f"Android platform {ANDROID_PLATFORM}", sdk, f"platforms/{ANDROID_PLATFORM}",
                      f"platforms;{ANDROID_PLATFORM}"),
        sdk_part_item(f"Android build tools {BUILD_TOOLS_VERSION}", sdk, f"build-tools/{BUILD_TOOLS_VERSION}",
                      f"build-tools;{BUILD_TOOLS_VERSION}"),
        ndk_item(sdk),
        sdk_part_item(f"Android NDK {PINNED_NDK_VERSION} for Gradle", sdk, f"ndk/{PINNED_NDK_VERSION}",
                      f"ndk;{PINNED_NDK_VERSION}"),
        requests_item(),
        cryptography_item(),
        jarsigner_item(),
        command_item("git"),
        command_item("cmake"),
        *(native_library_item(abi) for abi in ABIS),
        test_pdf_font_item(require_test_pdf_tools),
        *(test_pdf_library_item(library, package, require_test_pdf_tools)
          for library, package in TEST_PDF_LIBRARIES),
        test_pdf_item(),
    ]


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(
        prog="tools/check-environment.py",
        description="Check that this machine can build MJ PDF Reader. Prints one line per item, "
                    "each MISSING line ending with the command that fixes it.",
        epilog="Exit status: 0 when every required item is present, 1 otherwise, 2 usage.",
    )
    result.add_argument("--require-test-pdf-tools", action="store_true",
                        help="also require the fonts and libraries that just generate-test-pdfs loads")
    return result


def main() -> int:
    options = parser().parse_args()
    items = collect_items(options.require_test_pdf_tools)
    for item in items:
        print(item.line())
    missing = sum(1 for item in items if item.required and not item.present)
    if missing == 0:
        print("All required items are present.")
        return 0
    print(f"{missing} required {'item is' if missing == 1 else 'items are'} missing.")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
