from __future__ import annotations

import importlib.util
import re
import textwrap
import xml.etree.ElementTree as ElementTree
from collections import Counter
from pathlib import Path

from releasing import project
from releasing.project import Version

PLACEHOLDER = re.compile(r"%(?:(\d+)\$)?[-#+0,(]*\d*(?:\.\d+)?([a-zA-Z%])")
README_BADGE = re.compile(r"badge/Version-([0-9.]+)-")
README_FEATURE_HEADING = re.compile(r"^## What's new in ([0-9.]+)\s*$", re.MULTILINE)
CHANGELOG_HEADING = re.compile(r"^\* ([0-9]+\.[0-9]+\.[0-9]+)\s*$", re.MULTILINE)
WHATS_NEW_PREFIX = "whats_new_"
WHATS_NEW_ACTIVITY = (project.REPOSITORY_ROOT / "app" / "src" / "main" / "java" / "com" / "gitlab" / "mudlej"
                      / "MjPdfReader" / "ui" / "about" / "WhatsNewActivity.kt")


def check_versions(version: Version, gradle_text: str, changelog_text: str, readme_text: str) -> list[str]:
    problems = []
    headings = CHANGELOG_HEADING.findall(changelog_text)
    if not headings or headings[0] != version.name:
        found = headings[0] if headings else "none"
        problems.append(f"change_log.md starts with version {found}, not {version.name}")
    badges = README_BADGE.findall(readme_text)
    if badges != [version.name]:
        problems.append(f"README.md version badge shows {', '.join(badges) or 'nothing'}, not {version.name}")
    feature_headings = README_FEATURE_HEADING.findall(readme_text)
    if feature_headings != [version.feature_line]:
        problems.append(f"README.md has What's new in {', '.join(feature_headings) or 'nothing'}, "
                        f"not What's new in {version.feature_line}")
    if project.FDROID_SED_TARGET not in gradle_text:
        problems.append(f"app/build.gradle lost the text {project.FDROID_SED_TARGET!r} that the F-Droid recipe "
                        f"replaces, so F-Droid would build every ABI with the same version code")
    return problems


def changelog_entry(changelog_text: str, name: str) -> str:
    lines = changelog_text.splitlines()
    try:
        start = next(index for index, line in enumerate(lines) if line.rstrip() == f"* {name}")
    except StopIteration:
        return ""
    entry = []
    for line in lines[start + 1:]:
        if CHANGELOG_HEADING.match(line):
            break
        entry.append(line)
    return textwrap.dedent("\n".join(entry)).strip()


def check_changelog_entry(version: Version, changelog_text: str) -> list[str]:
    if not changelog_entry(changelog_text, version.name):
        return [f"change_log.md has no entry under * {version.name}"]
    return []


def check_store_notes(version: Version, fastlane: Path) -> list[str]:
    problems = []
    source = fastlane / project.DEFAULT_NOTES_LOCALE / "changelogs" / f"{version.code}.txt"
    if not source.is_file() or not source.read_text(encoding="utf-8").strip():
        problems.append(f"no store notes in {source.relative_to(fastlane.parents[2])}")
    for locale_directory in sorted(path for path in fastlane.iterdir() if path.is_dir()):
        notes = locale_directory / "changelogs" / f"{version.code}.txt"
        if not notes.is_file():
            continue
        text = notes.read_text(encoding="utf-8")
        if len(text.strip()) > project.STORE_NOTES_LIMIT:
            problems.append(f"{locale_directory.name} store notes are {len(text.strip())} characters, "
                            f"over the {project.STORE_NOTES_LIMIT} Play and F-Droid allow")
        for code in project.store_version_codes(version.code):
            copy = locale_directory / "changelogs" / f"{code}.txt"
            if not copy.is_file() or copy.read_text(encoding="utf-8") != text:
                problems.append(f"{locale_directory.name} store notes for version code {code} are missing or "
                                f"differ from {version.code}.txt, run release.py sync-notes")
    return problems


def placeholders(text: str) -> Counter:
    keys = Counter()
    position = 0
    for index, conversion in PLACEHOLDER.findall(text):
        if conversion == "%":
            continue
        position += 1
        keys[(int(index) if index else position, conversion.lower())] += 1
    return keys


def text_of(element: ElementTree.Element) -> str:
    return "".join(element.itertext())


def resources(directory: Path) -> dict[str, tuple[str, str | None]]:
    found = {}
    for path in sorted(directory.glob("*.xml")):
        try:
            root = ElementTree.parse(path).getroot()
        except ElementTree.ParseError as error:
            raise ValueError(f"{path.relative_to(directory.parents[1])} does not parse: {error}") from error
        if root.tag != "resources":
            continue
        for element in root:
            if element.tag not in ("string", "plurals", "string-array") or "name" not in element.attrib:
                continue
            if element.get("translatable") == "false":
                found[f"{element.tag}/{element.get('name')}"] = ("untranslatable", None)
                continue
            found[f"{element.tag}/{element.get('name')}"] = ("translatable", resource_text(element))
    return found


def resource_text(element: ElementTree.Element):
    if element.tag == "string":
        return text_of(element)
    if element.tag == "plurals":
        return {item.get("quantity"): text_of(item) for item in element.iter("item")}
    return [text_of(item) for item in element.iter("item")]


def placeholder_problems(locale: str, key: str, english, translated) -> list[str]:
    where = f"{locale} {key}"
    if isinstance(english, str):
        if placeholders(english) != placeholders(translated or ""):
            return [f"{where} has placeholders that differ from English"]
        return []
    if isinstance(english, dict):
        allowed = set(placeholders(english.get("other") or next(iter(english.values()), "")))
        return [f"{where} {quantity} uses placeholders English's other form does not have"
                for quantity, text in (translated or {}).items() if not set(placeholders(text)) <= allowed]
    if len(english) != len(translated or []):
        return [f"{where} has {len(translated or [])} items, English has {len(english)}"]
    return [f"{where} item {index + 1} has placeholders that differ from English"
            for index, (source, text) in enumerate(zip(english, translated)) if placeholders(source) != placeholders(text)]


def locale_directories(resources_root: Path) -> list[Path]:
    return sorted(path for path in resources_root.glob("values-*")
                  if path.is_dir() and (path / "strings.xml").is_file())


def check_strings(resources_root: Path) -> list[str]:
    try:
        default = resources(resources_root / "values")
    except ValueError as error:
        return [str(error)]
    problems = []
    for directory in locale_directories(resources_root):
        locale = directory.name[len("values-"):]
        try:
            translated = resources(directory)
        except ValueError as error:
            problems.append(str(error))
            continue
        for key, (kind, text) in default.items():
            if kind != "untranslatable" and key in translated:
                problems += placeholder_problems(locale, key, text, translated[key][1])
        for key in translated:
            if key not in default:
                problems.append(f"{locale} has {key}, which English no longer has")
            elif default[key][0] == "untranslatable":
                problems.append(f"{locale} translates {key}, which is marked not translatable")
    return problems


def string_value(path: Path, name: str, text: str | None = None) -> str | None:
    try:
        root = ElementTree.fromstring(text) if text is not None else ElementTree.parse(path).getroot()
    except (ElementTree.ParseError, OSError):
        return None
    for element in root.iter("string"):
        if element.get("name") == name:
            return text_of(element)
    return None


def whats_new_strings(text: str) -> dict[str, str]:
    try:
        root = ElementTree.fromstring(text)
    except ElementTree.ParseError:
        return {}
    return {element.get("name"): text_of(element) for element in root.iter("string")
            if element.get("name", "").startswith(WHATS_NEW_PREFIX)}


def check_whats_new(version: Version, previous_tag: str | None, resources_root: Path, previous_text,
                    activity_text: str) -> list[str]:
    problems = []
    page = f"v{version.feature_line}.0-release"
    linked = re.search(r'CURRENT_RELEASE_URL\s*=\s*"([^"]*)"', activity_text)
    if linked is None or not linked.group(1).rstrip("/").endswith(page):
        problems.append(f"WhatsNewActivity.kt does not link the {page} page")
    if previous_tag is None:
        return problems
    strings = resources_root / "values" / "strings.xml"
    old_text = previous_text(strings)
    if old_text is not None and whats_new_strings(old_text) == whats_new_strings(strings.read_text(encoding="utf-8")):
        problems.append(f"the What's New strings are unchanged since {previous_tag}, "
                        f"What's New still describes the last release")
    return problems


def release_order_problems(version: Version, tags: list[str], previous: str | None, publishing: bool) -> list[str]:
    problems = []
    if previous is None:
        problems.append(f"no release tag older than {version.tag}")
    newest = tags[-1] if tags else None
    if newest is not None and project.version_parts(newest[1:]) > project.version_parts(version.name):
        problems.append(f"{version.tag} is older than the newest release tag {newest}")
    if version.tag in tags and not publishing:
        problems.append(f"the tag {version.tag} already exists, bump the version")
    return problems


def check_native_libraries(root: Path = project.REPOSITORY_ROOT) -> list[str]:
    script = project.REPOSITORY_ROOT / "build_dependencies" / "native_stamp.py"
    spec = importlib.util.spec_from_file_location("native_stamp", script)
    stamp = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(stamp)
    return stamp.check(stamp.ABI_CHOICES, root)


def run_all(publishing: bool = False) -> list[str]:
    version = project.current_version()
    gradle = project.BUILD_GRADLE.read_text(encoding="utf-8")
    changelog = project.CHANGELOG.read_text(encoding="utf-8")
    readme = project.README.read_text(encoding="utf-8")
    previous = project.previous_release_tag(version)
    problems = release_order_problems(version, project.release_tags(), previous, publishing)
    problems += check_versions(version, gradle, changelog, readme)
    problems += check_changelog_entry(version, changelog)
    problems += check_store_notes(version, project.FASTLANE)
    problems += check_strings(project.RESOURCES)
    problems += check_whats_new(version, previous, project.RESOURCES,
                                lambda path: project.file_at(previous, path) if previous else None,
                                WHATS_NEW_ACTIVITY.read_text(encoding="utf-8"))
    problems += check_native_libraries()
    return problems
