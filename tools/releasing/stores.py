from __future__ import annotations

import json
import re
import subprocess
from dataclasses import dataclass
from pathlib import Path

import requests

from releasing import project
from releasing.project import PACKAGE_NAME, Version

GITLAB_PROJECT = "mudlej_android/mj_pdf_reader"
GITLAB_PROJECT_ID = "38392439"
FDROID_API = f"https://f-droid.org/api/v1/packages/{PACKAGE_NAME}"
IZZY_API = f"https://apt.izzysoft.de/fdroid/api/v1/packages/{PACKAGE_NAME}"
SITE_APK_LINK = "https://mudlej.com/mj-pdf.apk"
TIMEOUT_SECONDS = 30
RELEASE_VERSION = re.compile(r"v(\d+\.\d+\.\d+)")


@dataclass(frozen=True)
class Channel:
    name: str
    version: str | None
    detail: str
    checked: bool = True


def repository_versions(name: str, url: str) -> Channel:
    response = requests.get(url, timeout=TIMEOUT_SECONDS)
    if response.status_code == 404:
        return Channel(name, None, "not listed")
    response.raise_for_status()
    body = response.json()
    packages = body.get("packages", [])
    suggested = str(body.get("suggestedVersionCode"))
    current = next((package for package in packages if str(package["versionCode"]) == suggested), None)
    codes = ", ".join(str(package["versionCode"]) for package in packages)
    return Channel(name, current["versionName"] if current else None, f"version codes {codes}")


def gitlab_latest_release() -> dict:
    result = subprocess.run(["glab", "api", f"projects/{GITLAB_PROJECT_ID}/releases/permalink/latest"],
                            capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError(f"glab could not read the latest GitLab release: {result.stderr.strip()}")
    return json.loads(result.stdout)


def gitlab_channel(release: dict) -> Channel:
    tag = release.get("tag_name", "")
    links = release.get("assets", {}).get("links", [])
    return Channel("GitLab release", tag[1:] if tag.startswith("V") else tag, f"{len(links)} APK links")


def site_channel(release: dict) -> Channel:
    response = requests.head(SITE_APK_LINK, allow_redirects=False, timeout=TIMEOUT_SECONDS)
    target = response.headers.get("Location", "")
    links = {link.get("url"): link.get("name") for link in release.get("assets", {}).get("links", [])}
    tag = release.get("tag_name", "")
    if target in links:
        return Channel("mudlej.com/mj-pdf.apk", tag[1:], f"points at {links[target]}")
    return Channel("mudlej.com/mj-pdf.apk", None, f"points at {target or 'nothing'}, not an APK of {tag}")


def play_channels(key_path: Path, version: Version) -> list[Channel]:
    from releasing import play
    session = play.session(key_path)
    session.headers()
    with play.Edit(session) as edit:
        tracks = {track["track"]: track for track in edit.tracks()}
    production = tracks.pop("production", {"track": "production", "releases": []})
    channels = [Channel("Play production", track_version(production, version),
                        "; ".join(play.describe_track(production)))]
    for name, track in sorted(tracks.items()):
        if track.get("releases"):
            channels.append(Channel(f"Play {name}", track_version(track, version),
                                    "; ".join(play.describe_track(track)), checked=False))
    return channels


def track_version(track: dict, version: Version) -> str | None:
    def newest_code(release: dict) -> int:
        return max((int(code) for code in release.get("versionCodes", [])), default=-1)

    releases = [release for release in track.get("releases", []) if release.get("versionCodes")]
    if any(str(version.code) in release["versionCodes"] for release in releases):
        return version.name
    if not releases:
        return None
    match = RELEASE_VERSION.search(max(releases, key=newest_code).get("name", ""))
    return match.group(1) if match else None


def all_current(channels: list[Channel], version: str) -> bool:
    return all(channel.version == version for channel in channels if channel.checked)


def status(key_path: Path | None) -> list[Channel]:
    channels = []
    release = gitlab_latest_release()
    channels.append(gitlab_channel(release))
    channels.append(site_channel(release))
    channels.append(repository_versions("F-Droid", FDROID_API))
    channels.append(repository_versions("IzzyOnDroid", IZZY_API))
    if key_path is not None:
        channels += play_channels(key_path, project.current_version())
    else:
        channels.append(Channel("Play", None, "not checked, run with --play in your terminal", checked=False))
    return channels
