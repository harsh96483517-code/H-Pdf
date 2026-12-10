from __future__ import annotations

import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from releasing import project, verify

FDROID_ABI = "arm64-v8a"
NDK_VERSION = "28.2.13676358"
SOURCE_CACHE = Path("build_dependencies") / "pdfium_source"
DEPOT_TOOLS = Path("build_dependencies") / "depot_tools"


def fdroid_version_code(code: int, abi: str = FDROID_ABI) -> int:
    return 100 * code + project.ABI_OFFSETS[abi]


def apply_recipe_edit(gradle: Path, code: int) -> None:
    text = gradle.read_text(encoding="utf-8")
    if text.count(project.FDROID_SED_TARGET) != 1:
        raise RuntimeError(f"app/build.gradle must hold {project.FDROID_SED_TARGET!r} once for the F-Droid recipe")
    gradle.write_text(text.replace(project.FDROID_SED_TARGET, str(fdroid_version_code(code))), encoding="utf-8")


def matching_cache() -> Path | None:
    series = json.loads((project.REPOSITORY_ROOT / "build_dependencies" / "patches" / "pdfium" / "series.json")
                        .read_text(encoding="utf-8"))
    caches = project.REPOSITORY_ROOT / SOURCE_CACHE
    if not caches.is_dir():
        return None
    found = [path for path in caches.iterdir() if path.is_dir() and path.name.startswith(series["revision"] + "-")]
    return found[0] if len(found) == 1 else None


def copy_tree(source: Path, target: Path) -> None:
    target.parent.mkdir(parents=True, exist_ok=True)
    if subprocess.run(["cp", "-a", "--reflink=auto", str(source), str(target)]).returncode != 0:
        raise RuntimeError(f"could not copy {source}")


def run(command: list[str], cwd: Path, environment: dict) -> None:
    print("$ " + " ".join(command), flush=True)
    if subprocess.run(command, cwd=cwd, env=environment).returncode != 0:
        raise RuntimeError(f"{' '.join(command[:3])} failed in the F-Droid style build")


def sdk_directory() -> Path:
    check_environment = verify.load_tool("check-environment.py", "check_environment")
    sdk_text, _ = check_environment.resolve_sdk()
    if sdk_text is None:
        raise RuntimeError("no Android SDK for the F-Droid style build")
    return Path(sdk_text)


def apk_problems(apk: Path, code: int) -> list[str]:
    tools = verify.build_tools()
    result = subprocess.run([str(tools.aapt2), "dump", "badging", str(apk)], capture_output=True, text=True)
    if result.returncode != 0:
        return [f"aapt2 cannot read {apk.name}"]
    match = verify.BADGING_PACKAGE.search(result.stdout)
    native = verify.BADGING_NATIVE.search(result.stdout)
    problems = []
    if match is None or int(match.group(2)) != fdroid_version_code(code):
        problems.append(f"the F-Droid style APK has version code {match.group(2) if match else 'none'}, "
                        f"not {fdroid_version_code(code)}")
    if native is None or native.group(1).strip() != f"'{FDROID_ABI}'":
        problems.append(f"the F-Droid style APK holds native code {native.group(1) if native else 'none'}, "
                        f"not only {FDROID_ABI}")
    return problems


def build(keep: bool = False) -> list[str]:
    version = project.current_version()
    head = project.git("rev-parse", "HEAD")
    sdk = sdk_directory()
    ndk = sdk / "ndk" / NDK_VERSION
    if not ndk.is_dir():
        raise RuntimeError(f"no NDK {NDK_VERSION} in {sdk}, the version the F-Droid recipe pins")
    workspace = Path(tempfile.mkdtemp(prefix="mj-pdf-fdroid-"))
    clone = workspace / "mj_pdf_reader"
    lines = [f"F-Droid style build of {head[:8]} in {clone}"]
    try:
        project.git("clone", "--quiet", "--shared", "--no-checkout", str(project.REPOSITORY_ROOT), str(clone))
        subprocess.run(["git", "-C", str(clone), "checkout", "--quiet", "--detach", head], check=True)
        cache = matching_cache()
        if cache is not None:
            copy_tree(cache, clone / SOURCE_CACHE / cache.name)
            lines.append(f"reused the PDFium source cache {cache.name}")
        else:
            lines.append("no matching PDFium source cache, fetching PDFium from source as F-Droid does")
        if (project.REPOSITORY_ROOT / DEPOT_TOOLS).is_dir():
            copy_tree(project.REPOSITORY_ROOT / DEPOT_TOOLS, clone / DEPOT_TOOLS)
        apply_recipe_edit(clone / "app" / "build.gradle", version.code)
        environment = {**os.environ, "ANDROID_NDK": str(ndk), "ANDROID_NDK_ROOT": str(ndk),
                       "ANDROID_HOME": str(sdk), "ANDROID_SDK_ROOT": str(sdk)}
        run([sys.executable, "build_dependencies.py", "--pdfium", "from-source", "--abi", FDROID_ABI], clone,
            environment)
        run(["./gradlew", "-p", ".", ":app:assembleRelease", f"-PfdroidAbi={FDROID_ABI}"], clone, environment)
        apk = clone / "app" / "build" / "outputs" / "apk" / "release" / f"app-{FDROID_ABI}-release-unsigned.apk"
        if not apk.is_file():
            raise RuntimeError(f"the F-Droid style build wrote no {apk.name}")
        problems = apk_problems(apk, version.code)
        if problems:
            raise RuntimeError("\n  ".join(["the F-Droid style APK is wrong:", *problems]))
        lines.append(f"{apk.name}: version code {fdroid_version_code(version.code)}, only {FDROID_ABI} native code")
        return lines
    finally:
        if keep:
            print(f"kept {workspace}", flush=True)
        else:
            shutil.rmtree(workspace, ignore_errors=True)
