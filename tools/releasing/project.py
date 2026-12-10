from __future__ import annotations

import re
import subprocess
from dataclasses import dataclass
from pathlib import Path

REPOSITORY_ROOT = Path(__file__).resolve().parents[2]
BUILD_GRADLE = REPOSITORY_ROOT / "app" / "build.gradle"
CHANGELOG = REPOSITORY_ROOT / "change_log.md"
README = REPOSITORY_ROOT / "README.md"
RESOURCES = REPOSITORY_ROOT / "app" / "src" / "main" / "res"
FASTLANE = REPOSITORY_ROOT / "fastlane" / "metadata" / "android"
DEFAULT_NOTES_LOCALE = "en-US"
ABI_OFFSETS = {"armeabi-v7a": 1, "arm64-v8a": 2, "x86": 3, "x86_64": 4}
FDROID_SED_TARGET = "offset * 1000 + android.defaultConfig.versionCode"
STORE_NOTES_LIMIT = 500
PACKAGE_NAME = "com.gitlab.mudlej.MjPdfReader"
PLAY_KEY = Path("~/.config/mj-pdf/play-service-account.enc")

VERSION_CODE = re.compile(r"^(\s*versionCode\s+)(\d+)\s*$", re.MULTILINE)
VERSION_NAME = re.compile(r'^(\s*versionName\s+)"([^"]+)"\s*$', re.MULTILINE)
VERSION_NAME_FORMAT = re.compile(r"^(\d+)\.(\d+)\.(\d+)$")


@dataclass(frozen=True)
class Version:
    name: str
    code: int

    @property
    def tag(self) -> str:
        return f"V{self.name}"

    @property
    def feature_line(self) -> str:
        major, minor, _ = version_parts(self.name)
        return f"{major}.{minor}"


def version_parts(name: str) -> tuple[int, int, int]:
    match = VERSION_NAME_FORMAT.match(name)
    if match is None:
        raise ValueError(f"the version {name!r} is not in the form MAJOR.MINOR.PATCH")
    return int(match.group(1)), int(match.group(2)), int(match.group(3))


def read_version(gradle_text: str) -> Version:
    codes = VERSION_CODE.findall(gradle_text)
    names = VERSION_NAME.findall(gradle_text)
    if len(codes) != 1 or len(names) != 1:
        raise ValueError("app/build.gradle must hold exactly one versionCode and one versionName line")
    return Version(name=names[0][1], code=int(codes[0][1]))


def write_version(gradle_text: str, version: Version) -> str:
    text = VERSION_CODE.sub(lambda match: f"{match.group(1)}{version.code}", gradle_text)
    return VERSION_NAME.sub(lambda match: f'{match.group(1)}"{version.name}"', text)


def current_version() -> Version:
    return read_version(BUILD_GRADLE.read_text(encoding="utf-8"))


def abi_version_code(code: int, abi: str) -> int:
    return ABI_OFFSETS[abi] * 1000 + code


def fdroid_version_codes(code: int) -> list[int]:
    return [100 * code + offset for offset in sorted(ABI_OFFSETS.values())]


def store_version_codes(code: int) -> list[int]:
    gradle = [code] + [abi_version_code(code, abi) for abi in ABI_OFFSETS]
    return sorted(set(gradle + fdroid_version_codes(code)))


def notes_path(locale: str, code: int) -> Path:
    return FASTLANE / locale / "changelogs" / f"{code}.txt"


def git(*arguments: str, check: bool = True) -> str:
    result = subprocess.run(["git", "-C", str(REPOSITORY_ROOT), *arguments],
                            capture_output=True, text=True)
    if check and result.returncode != 0:
        raise RuntimeError(f"git {' '.join(arguments)} failed: {result.stderr.strip()}")
    return result.stdout.strip()


def release_tags() -> list[str]:
    tags = git("tag", "--list", "V*").splitlines()
    versioned = []
    for tag in tags:
        try:
            versioned.append((version_parts(tag[1:]), tag))
        except ValueError:
            continue
    return [tag for _, tag in sorted(versioned)]


def previous_release_tag(version: Version) -> str | None:
    older = [tag for tag in release_tags() if version_parts(tag[1:]) < version_parts(version.name)]
    return older[-1] if older else None


def file_at(revision: str, path: Path) -> str | None:
    relative = path.relative_to(REPOSITORY_ROOT).as_posix()
    result = subprocess.run(["git", "-C", str(REPOSITORY_ROOT), "show", f"{revision}:{relative}"],
                            capture_output=True, text=True)
    return result.stdout if result.returncode == 0 else None
