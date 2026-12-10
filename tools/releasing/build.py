from __future__ import annotations

import hashlib
import importlib.util
import json
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

from releasing import project

ROOT = project.REPOSITORY_ROOT
OUTPUTS = ROOT / "app" / "build" / "outputs"
APK_OUTPUTS = OUTPUTS / "apk" / "release"
BUNDLE_OUTPUT = OUTPUTS / "bundle" / "release" / "app-release.aab"
MAPPING_OUTPUT = OUTPUTS / "mapping" / "release" / "mapping.txt"
SYMBOLS_OUTPUT = OUTPUTS / "native-debug-symbols" / "release" / "native-debug-symbols.zip"
STAGING = ROOT / "app" / "build" / "release-staging"
APK_STAGING = STAGING / "apk"
BUNDLE_STAGING = STAGING / "bundle"
MANIFEST = STAGING / "manifest.json"
MAPPING_NAME = "mapping.txt"
SYMBOLS_NAME = "native-debug-symbols.zip"
BUNDLE_NAME = "app-release.aab"
UNSIGNED_SUFFIX = "-release-unsigned.apk"


def load_symbols_checker():
    path = ROOT / "tools" / "check-native-symbols.py"
    spec = importlib.util.spec_from_file_location("check_native_symbols", path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def gradle(task: str) -> None:
    command = [str(ROOT / "gradlew"), "-p", str(ROOT), task]
    if subprocess.run(command, cwd=ROOT).returncode != 0:
        raise RuntimeError(f"{task} failed")


def fresh_directory(directory: Path) -> Path:
    shutil.rmtree(directory, ignore_errors=True)
    directory.mkdir(parents=True)
    return directory


def stage(sources: list[Path], directory: Path) -> list[Path]:
    staged = []
    for source in sources:
        if not source.is_file():
            raise RuntimeError(f"the build did not write {source.relative_to(ROOT)}")
        target = directory / source.name
        shutil.copyfile(source, target)
        staged.append(target)
    return staged


def library_build_ids(package: Path, checker) -> dict[str, str]:
    found = {}
    with zipfile.ZipFile(package) as archive:
        for name, abi, library in checker.native_libraries(archive.namelist()):
            build_id, _ = checker.parse_elf(archive.read(name))
            found[f"{abi}/{library}"] = build_id
    return found


def describe(paths: list[Path], checker) -> dict:
    files = {}
    for path in paths:
        entry = {"sha256": sha256(path), "bytes": path.stat().st_size}
        if path.suffix in (".apk", ".aab"):
            entry["native_build_ids"] = library_build_ids(path, checker)
        files[path.relative_to(STAGING).as_posix()] = entry
    return files


def build_apks(checker) -> list[Path]:
    for stale in (APK_OUTPUTS, MAPPING_OUTPUT.parent, SYMBOLS_OUTPUT.parent):
        shutil.rmtree(stale, ignore_errors=True)
    gradle(":app:assembleRelease")
    apks = sorted(APK_OUTPUTS.glob(f"*{UNSIGNED_SUFFIX}"))
    if len(apks) != len(project.ABI_OFFSETS) + 1:
        raise RuntimeError(f"expected {len(project.ABI_OFFSETS) + 1} release APKs, the build wrote {len(apks)}")
    staged = stage([*apks, MAPPING_OUTPUT, SYMBOLS_OUTPUT], fresh_directory(APK_STAGING))
    problems = checker.check([path for path in staged if path.suffix == ".apk"], APK_STAGING / SYMBOLS_NAME)
    if problems:
        raise RuntimeError("the APK native debug symbols do not match:\n  " + "\n  ".join(problems))
    return staged


def build_bundle(checker) -> list[Path]:
    for stale in (BUNDLE_OUTPUT.parent, MAPPING_OUTPUT.parent):
        shutil.rmtree(stale, ignore_errors=True)
    gradle(":app:bundleRelease")
    staged = stage([BUNDLE_OUTPUT, MAPPING_OUTPUT], fresh_directory(BUNDLE_STAGING))
    problems = checker.check_bundle(BUNDLE_STAGING / BUNDLE_NAME, APK_STAGING / SYMBOLS_NAME)
    if problems:
        raise RuntimeError("the bundle native debug symbols or mapping do not match:\n  " + "\n  ".join(problems))
    return staged


def build() -> dict:
    version = project.current_version()
    checker = load_symbols_checker()
    STAGING.mkdir(parents=True, exist_ok=True)
    MANIFEST.unlink(missing_ok=True)
    staged = build_apks(checker) + build_bundle(checker)
    manifest = {
        "version": version.name,
        "version_code": version.code,
        "commit": project.git("rev-parse", "HEAD"),
        "tree_clean": not project.git("status", "--porcelain"),
        "same_mapping": sha256(APK_STAGING / MAPPING_NAME) == sha256(BUNDLE_STAGING / MAPPING_NAME),
        "files": describe(staged, checker),
    }
    MANIFEST.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    return manifest


def staged_manifest() -> dict:
    if not MANIFEST.is_file():
        raise RuntimeError("no staged release build, run just build-release")
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    version = project.current_version()
    if manifest.get("version") != version.name or manifest.get("version_code") != version.code:
        raise RuntimeError(f"the staged build is {manifest.get('version')}, not {version.name}, "
                           f"run just build-release")
    for relative, entry in manifest["files"].items():
        path = STAGING / relative
        if not path.is_file() or sha256(path) != entry["sha256"]:
            raise RuntimeError(f"the staged {relative} changed after the build, run just build-release")
    if not manifest.get("tree_clean"):
        raise RuntimeError("the staged build had uncommitted changes, commit them and run just build-release")
    head = project.git("rev-parse", "HEAD")
    if manifest.get("commit") != head:
        raise RuntimeError(f"the staged build is from {str(manifest.get('commit'))[:8]}, not HEAD {head[:8]}, "
                           f"run just build-release")
    return manifest
