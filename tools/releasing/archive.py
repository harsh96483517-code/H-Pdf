from __future__ import annotations

import json
import shutil
from pathlib import Path

from releasing import build, project, verify
from releasing.project import Version

RELEASES = project.REPOSITORY_ROOT / "work" / "releases"
RECORD = "ARCHIVE.json"
ROLLOUT_RECORD = "PLAY-ROLLOUT.json"
ARCHIVED = (*verify.SIGNED_APKS, verify.BUNDLE_NAME, verify.SYMBOLS_NAME, verify.APK_MAPPING_NAME,
            verify.BUNDLE_MAPPING_NAME)


def directory_for(version: Version) -> Path:
    return RELEASES / version.name


def archive(signed: Path) -> Path:
    version = project.current_version()
    manifest = build.staged_manifest()
    target = directory_for(version)
    partial = target.with_name(f".{target.name}.partial")
    shutil.rmtree(partial, ignore_errors=True)
    partial.mkdir(parents=True)
    files = {}
    for name in ARCHIVED:
        shutil.copyfile(signed / name, partial / name)
        files[name] = build.sha256(partial / name)
    shutil.copyfile(build.MANIFEST, partial / "build-manifest.json")
    record = {"version": version.name, "version_code": version.code, "commit": manifest["commit"],
              "certificate_sha256": verify.RELEASE_CERTIFICATE_SHA256, "files": files}
    (partial / RECORD).write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    if (target / ROLLOUT_RECORD).is_file():
        shutil.copyfile(target / ROLLOUT_RECORD, partial / ROLLOUT_RECORD)
    shutil.rmtree(target, ignore_errors=True)
    partial.rename(target)
    return target


def archive_problems(version: Version, signed: Path) -> list[str]:
    record_path = directory_for(version) / RECORD
    if not record_path.is_file():
        return [f"no archive of {version.name} in {directory_for(version)}, run just release-verify"]
    record = json.loads(record_path.read_text(encoding="utf-8"))
    problems = []
    for name in ARCHIVED:
        archived = directory_for(version) / name
        if record["files"].get(name) is None or not archived.is_file() \
                or build.sha256(archived) != record["files"][name]:
            problems.append(f"the archived {name} is missing or changed, run just release-verify")
        elif build.sha256(signed / name) != record["files"][name]:
            problems.append(f"signed/{name} differs from the archived copy, run just release-verify")
    return problems
