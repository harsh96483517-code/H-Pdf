from __future__ import annotations

from pathlib import Path

from releasing import project
from releasing.project import Version


def bumped(current: Version, name: str) -> Version:
    if project.version_parts(name) <= project.version_parts(current.name):
        raise ValueError(f"{name} is not newer than the current version {current.name}")
    return Version(name=name, code=current.code + 1)


def changelog_with_heading(text: str, name: str) -> str:
    heading = f"* {name}"
    if any(line.rstrip() == heading for line in text.splitlines()):
        return text
    return f"{heading}\n{text}"


def bump(name: str) -> list[Path]:
    if project.git("status", "--porcelain"):
        raise RuntimeError("the working tree has changes, commit or stash them before a version bump")
    current = project.current_version()
    version = bumped(current, name)
    changed = []
    gradle = project.BUILD_GRADLE.read_text(encoding="utf-8")
    project.BUILD_GRADLE.write_text(project.write_version(gradle, version), encoding="utf-8")
    changed.append(project.BUILD_GRADLE)
    changelog = project.CHANGELOG.read_text(encoding="utf-8")
    updated = changelog_with_heading(changelog, version.name)
    if updated != changelog:
        project.CHANGELOG.write_text(updated, encoding="utf-8")
        changed.append(project.CHANGELOG)
    notes = project.notes_path(project.DEFAULT_NOTES_LOCALE, version.code)
    if not notes.exists():
        notes.parent.mkdir(parents=True, exist_ok=True)
        notes.write_text("", encoding="utf-8")
        changed.append(notes)
    return changed


def sync_store_notes(version: Version) -> list[Path]:
    written = []
    for locale_directory in sorted(project.FASTLANE.iterdir()):
        source = project.notes_path(locale_directory.name, version.code)
        if not source.is_file():
            continue
        text = source.read_text(encoding="utf-8")
        for code in project.store_version_codes(version.code):
            target = project.notes_path(locale_directory.name, code)
            if target == source or (target.is_file() and target.read_text(encoding="utf-8") == text):
                continue
            target.write_text(text, encoding="utf-8")
            written.append(target)
    return written
