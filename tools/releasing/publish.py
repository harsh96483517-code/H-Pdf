from __future__ import annotations

import json
import shutil
import subprocess
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

from releasing import archive, checks, project, screenshots, verify
from releasing.project import Version
from releasing.stores import GITLAB_PROJECT

GITLAB_URL = f"git@gitlab.com:{GITLAB_PROJECT}.git"
ASSET_LABELS = {
    "mj-pdf-arm64.apk": "APK (ARM 64, supports 99% of phones)",
    "mj-pdf-universal.apk": "APK (Universal, supports all phones)",
    "mj-pdf-x86_64.apk": "APK (x86-64)",
    "mj-pdf-armeabi-v7a.apk": "APK (armeabi-v7a)",
    "mj-pdf-x86.apk": "APK (x86)",
}
DEFAULT_ROLLOUT_FRACTION = 0.2
PLAY_LANGUAGES = frozenset("""
af am ar az-AZ be bg bn-BD ca cs-CZ da-DK de-DE el-GR en-AU en-CA en-GB en-IN en-SG en-US en-ZA es-419 es-ES
es-US et eu-ES fa fa-AE fa-AF fa-IR fi-FI fil fr-CA fr-FR gl-ES gu hi-IN hr hu-HU hy-AM id is-IS it-IT iw-IL
ja-JP ka-GE kk km-KH kn-IN ko-KR ky-KG lo-LA lt lv mk-MK ml-IN mn-MN mr-IN ms ms-MY my-MM ne-NP nl-NL no-NO pa
pl-PL pt-BR pt-PT rm ro ru-RU si-LK sk sl sq sr sv-SE sw ta-IN te-IN th tr-TR uk ur vi zh-CN zh-HK zh-TW zu
""".split())
LISTING_LIMITS = {"title.txt": 30, "short_description.txt": 80, "full_description.txt": 4000}


@dataclass(frozen=True)
class Listing:
    language: str
    title: str
    short: str
    full: str


def release_name(version: Version) -> str:
    return f"What is new in MJ PDF v{version.name}"


def asset_arguments(version: Version, signed: Path) -> list[str]:
    return [f"{signed / name}#MJ PDF v{version.name} {label}#package" for name, label in ASSET_LABELS.items()]


def remote_commit(reference: str) -> str | None:
    output = project.git("ls-remote", GITLAB_URL, reference, f"{reference}^{{}}")
    return peeled_commit(output, reference)


def peeled_commit(ls_remote: str, reference: str) -> str | None:
    refs = dict(reversed(line.split()) for line in ls_remote.splitlines() if line.strip())
    return refs.get(f"{reference}^{{}}") or refs.get(reference)


def store_notes(version: Version, fastlane: Path = project.FASTLANE) -> dict[str, str]:
    notes = {}
    for directory in sorted(path for path in fastlane.iterdir() if path.is_dir()):
        path = directory / "changelogs" / f"{version.code}.txt"
        if path.is_file():
            notes[directory.name] = path.read_text(encoding="utf-8").strip()
    return notes


def listing_texts(directory: Path, fastlane: Path) -> dict[str, str]:
    texts = {name: (directory / name).read_text(encoding="utf-8").strip()
             for name in LISTING_LIMITS if (directory / name).is_file()}
    default_title = fastlane / project.DEFAULT_NOTES_LOCALE / "title.txt"
    if "title.txt" not in texts and len(texts) == len(LISTING_LIMITS) - 1 and default_title.is_file():
        texts["title.txt"] = default_title.read_text(encoding="utf-8").strip()
    return texts


def store_listings(fastlane: Path = project.FASTLANE) -> list[Listing]:
    listings = []
    for directory in sorted(path for path in fastlane.iterdir() if path.is_dir()):
        texts = listing_texts(directory, fastlane)
        if len(texts) == len(LISTING_LIMITS):
            listings.append(Listing(directory.name, texts["title.txt"], texts["short_description.txt"],
                                    texts["full_description.txt"]))
    return listings


def store_text_problems(version: Version, fastlane: Path = project.FASTLANE) -> list[str]:
    problems = []
    for directory in sorted(path for path in fastlane.iterdir() if path.is_dir()):
        if directory.name not in PLAY_LANGUAGES:
            problems.append(f"fastlane/metadata/android/{directory.name} is not a Play language code such as de-DE")
        present = [name for name in LISTING_LIMITS if (directory / name).is_file()]
        if present and len(listing_texts(directory, fastlane)) != len(LISTING_LIMITS):
            problems.append(f"{directory.name} has only {', '.join(present)}, a Play listing needs "
                            f"short_description.txt and full_description.txt, and title.txt unless en-US has one")
        for name in present:
            text = (directory / name).read_text(encoding="utf-8").strip()
            if not text or len(text) > LISTING_LIMITS[name]:
                problems.append(f"{directory.name} {name} is {len(text)} characters, Play allows 1 to "
                                f"{LISTING_LIMITS[name]}")
    if project.DEFAULT_NOTES_LOCALE not in store_notes(version, fastlane):
        problems.append(f"no {project.DEFAULT_NOTES_LOCALE} store notes for version code {version.code}")
    listed = {listing.language for listing in store_listings(fastlane)} | {project.DEFAULT_NOTES_LOCALE}
    problems += screenshots.screenshot_problems(fastlane, listed)
    return problems


def glab_problems() -> list[str]:
    if shutil.which("glab") is None:
        return ["glab is not installed, and it creates the GitLab release: rebuild the box from distrobox.ini"]
    status = subprocess.run(["glab", "auth", "status", "--hostname", "gitlab.com"], capture_output=True, text=True)
    if status.returncode != 0:
        return ["glab is not logged in to gitlab.com, run glab auth login with a token that has the api scope"]
    return []


def preconditions(version: Version, signed: Path, key_path: Path) -> list[str]:
    problems = glab_problems()
    if not key_path.expanduser().is_file():
        problems.append(f"no encrypted Play key at {key_path.expanduser()}, run just play-key-protect first")
    if project.git("status", "--porcelain"):
        problems.append("the working tree has changes, the tag would not match what was built")
    head = project.git("rev-parse", "HEAD")
    main = remote_commit("refs/heads/main")
    if main != head:
        problems.append(f"HEAD {head[:8]} is not GitLab main {main[:8] if main else 'unknown'}, "
                        f"release only what is merged")
    problems += checks.run_all(publishing=True)
    problems += store_text_problems(version)
    problems += verify.verify(signed)
    problems += archive.archive_problems(version, signed)
    return problems


def tag_and_push(version: Version) -> list[str]:
    done = []
    head = project.git("rev-parse", "HEAD")
    local = project.git("rev-parse", "--verify", "--quiet", f"refs/tags/{version.tag}^{{commit}}", check=False)
    if local and local != head:
        raise RuntimeError(f"the local tag {version.tag} points at {local[:8]}, not HEAD {head[:8]}")
    if not local:
        project.git("tag", version.tag, head)
        done.append(f"tagged {head[:8]} as {version.tag}")
    remote = remote_commit(f"refs/tags/{version.tag}")
    if remote and remote != head:
        raise RuntimeError(f"GitLab already has {version.tag} at {remote[:8]}, a published tag is never moved")
    if not remote:
        project.git("push", GITLAB_URL, f"refs/tags/{version.tag}")
        done.append(f"pushed {version.tag} to GitLab")
    return done


def gitlab_release_exists(version: Version) -> bool:
    result = subprocess.run(["glab", "release", "view", version.tag, "-R", GITLAB_PROJECT],
                            capture_output=True, text=True)
    return result.returncode == 0


def create_gitlab_release(version: Version, signed: Path, notes: Path) -> list[str]:
    if gitlab_release_exists(version):
        return [f"the GitLab release {version.tag} already exists, left as it is"]
    command = ["glab", "release", "create", version.tag, *asset_arguments(version, signed),
               "--name", release_name(version), "--notes-file", str(notes), "--no-update", "-R", GITLAB_PROJECT]
    result = subprocess.run(command, capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError(f"glab could not create the GitLab release: {result.stderr.strip()}")
    return [f"created the GitLab release {version.tag} with {len(ASSET_LABELS)} APKs"]


LIVE_STATUSES = ("inProgress", "completed", "halted")


def play_release_exists(edit, version: Version, bundle: Path) -> bool:
    from releasing import build, play
    name = play.release_name(version.name, version.code)
    release = play.version_release(edit.track("production"), name, version.code)
    if release is None:
        return False
    uploaded = next((item for item in edit.bundles() if int(item.get("versionCode", -1)) == version.code), None)
    if uploaded is None or uploaded.get("sha256") != build.sha256(bundle):
        raise RuntimeError(f"Play production already has {release.get('name')} with version code {version.code}, "
                           f"but its bundle is not {bundle.name}, so version code {version.code} belongs to another "
                           f"build: bump the version")
    if release.get("versionCodes") != [str(version.code)]:
        raise RuntimeError(f"Play production has {release.get('name')} with version codes "
                           f"{release.get('versionCodes')}, not only {version.code}, sort it out in Play Console")
    if release.get("status") not in LIVE_STATUSES:
        raise RuntimeError(f"Play production has {release.get('name')} as a {release.get('status')} release, which "
                           f"serves no one, remove it in Play Console before publishing")
    return True


def update_listings(edit, apply: bool = True) -> list[str]:
    done = []
    for listing in store_listings():
        current = edit.listing(listing.language) or {}
        if (current.get("title"), current.get("shortDescription"), current.get("fullDescription")) != \
                (listing.title, listing.short, listing.full):
            if apply:
                edit.set_listing(listing.language, listing.title, listing.short, listing.full)
            done.append(f"updated the {listing.language} store listing")
    for directory in sorted(path for path in project.FASTLANE.iterdir() if path.is_dir()):
        paths = screenshots.screenshot_paths(directory)
        if paths and screenshots.changed(paths, edit.images(directory.name, screenshots.PHONE_SCREENSHOTS)):
            if apply:
                edit.replace_images(directory.name, screenshots.PHONE_SCREENSHOTS, paths)
            done.append(f"replaced the {directory.name} phone screenshots with {len(paths)} new ones")
        graphic = screenshots.feature_graphic_path(directory)
        if graphic and screenshots.changed([graphic], edit.images(directory.name, screenshots.FEATURE_GRAPHIC)):
            if apply:
                edit.replace_images(directory.name, screenshots.FEATURE_GRAPHIC, [graphic])
            done.append(f"replaced the {directory.name} feature graphic with {graphic.name}")
    return done


def update_store_listing(key_path: Path, apply: bool) -> list[str]:
    from releasing import play
    session = play.session(key_path)
    session.headers()
    with play.Edit(session) as edit:
        done = update_listings(edit, apply)
        if not done:
            return ["the Play store listing already matches fastlane/metadata, nothing to change"]
        if not apply:
            return [line.replace("updated", "would update").replace("replaced", "would replace") for line in done] + \
                ["dry run, nothing changed on Play; run again with --apply"]
        edit.commit()
    return done + ["committed the Play edit, the store listing changes without a new release"]


def prepare_play(edit, version: Version, signed: Path, fraction: float) -> list[str]:
    from releasing import play
    code = edit.upload_bundle(signed / verify.BUNDLE_NAME)
    if code != version.code:
        raise RuntimeError(f"Play read version code {code} from {verify.BUNDLE_NAME}, not {version.code}")
    edit.upload_deobfuscation(code, "nativeCode", signed / verify.SYMBOLS_NAME)
    edit.upload_deobfuscation(code, "proguard", signed / verify.BUNDLE_MAPPING_NAME)
    done = [f"uploaded the bundle, its native debug symbols and its R8 mapping for version code {code}"]
    done += update_listings(edit)
    notes = store_notes(version)
    release = play.release_body(play.release_name(version.name, code), [code], notes, fraction)
    edit.set_track("production", play.track_releases(edit.track("production"), release))
    done.append(f"set production to {release['name']} at {fraction:.0%} with notes in {len(notes)} languages")
    return done


def publish(signed: Path, key_path: Path, fraction: float, notes: Path | None) -> list[str]:
    from releasing import play
    version = project.current_version()
    problems = preconditions(version, signed, key_path)
    if problems:
        raise RuntimeError("not publishing:\n  " + "\n  ".join(problems))
    session = play.session(key_path)
    session.headers()
    release_notes = notes or write_release_notes(version)
    done = []
    with play.Edit(session) as edit:
        pending = not play_release_exists(edit, version, signed / verify.BUNDLE_NAME)
        if pending:
            done += prepare_play(edit, version, signed, fraction)
        else:
            done.append(f"Play production already has {play.release_name(version.name, version.code)}")
        done += tag_and_push(version)
        done += create_gitlab_release(version, signed, release_notes)
        if pending:
            edit.commit()
            record_rollout_start(version, fraction)
            done.append(f"committed the Play release, production now rolls out {version.name} to {fraction:.0%}")
        elif not rollout_record(version).is_file():
            record_rollout_start(version, fraction)
            done.append(f"no record of when the {version.name} Play rollout started, the 3 day wait starts now")
    return done


def rollout_record(version: Version) -> Path:
    return archive.directory_for(version) / archive.ROLLOUT_RECORD


def record_rollout_start(version: Version, fraction: float, now: datetime | None = None) -> Path:
    path = rollout_record(version)
    started = (now or datetime.now(timezone.utc)).isoformat()
    path.write_text(json.dumps({"started_at": started, "fraction": fraction}, indent=2) + "\n", encoding="utf-8")
    return path


def rollout_start(version: Version) -> datetime:
    path = rollout_record(version)
    if not path.is_file():
        raise RuntimeError(f"no record of when the {version.name} Play rollout started at {path}, it is written "
                           f"when release.py publish commits the Play release")
    return datetime.fromisoformat(json.loads(path.read_text(encoding="utf-8"))["started_at"])


def write_release_notes(version: Version) -> Path:
    entry = checks.changelog_entry(project.CHANGELOG.read_text(encoding="utf-8"), version.name)
    path = project.REPOSITORY_ROOT / "work" / f"release-{version.name}" / "release-page.md"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(entry + "\n", encoding="utf-8")
    return path
