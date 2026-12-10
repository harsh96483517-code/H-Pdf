from __future__ import annotations

import hashlib
import struct
from pathlib import Path

PHONE_SCREENSHOTS = "phoneScreenshots"
FEATURE_GRAPHIC = "featureGraphic"
FEATURE_GRAPHIC_FILES = ("featureGraphic.png", "feature_graphic.png")
MINIMUM_COUNT = 2
MAXIMUM_COUNT = 8
MINIMUM_SIDE = 320
MAXIMUM_SIDE = 3840
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
PNG_ALPHA_COLOR_TYPES = (4, 6)
JPEG_FRAMES = {0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF}


def screenshot_paths(directory: Path) -> list[Path]:
    folder = directory / "images" / PHONE_SCREENSHOTS
    if not folder.is_dir():
        return []
    return sorted(path for path in folder.iterdir() if path.is_file() and not path.name.startswith("."))


def image_size(data: bytes) -> tuple[str, int, int, bool]:
    if data.startswith(PNG_SIGNATURE) and data[12:16] == b"IHDR":
        width, height, _, color_type = struct.unpack(">IIBB", data[16:26])
        return "png", width, height, color_type in PNG_ALPHA_COLOR_TYPES
    if data[:2] == b"\xff\xd8":
        index = 2
        while index + 9 < len(data):
            if data[index] != 0xFF:
                index += 1
                continue
            marker = data[index + 1]
            length = struct.unpack(">H", data[index + 2:index + 4])[0]
            if marker in JPEG_FRAMES:
                height, width = struct.unpack(">HH", data[index + 5:index + 9])
                return "jpeg", width, height, False
            index += 2 + length
    raise ValueError("not a PNG or JPEG image")


def image_problems(path: Path) -> list[str]:
    where = f"{path.parent.parent.parent.name} {path.name}"
    try:
        kind, width, height, alpha = image_size(path.read_bytes()[:1 << 20])
    except (ValueError, struct.error) as error:
        return [f"{where}: {error}, Play takes PNG or JPEG"]
    problems = []
    if alpha:
        problems.append(f"{where}: has transparency, Play takes PNG without an alpha channel")
    if min(width, height) < MINIMUM_SIDE or max(width, height) > MAXIMUM_SIDE:
        problems.append(f"{where}: is {width}x{height}, Play wants each side from {MINIMUM_SIDE} to {MAXIMUM_SIDE}")
    if max(width, height) > 2 * min(width, height):
        problems.append(f"{where}: is {width}x{height}, Play wants the long side at most twice the short one")
    return problems


def screenshot_problems(fastlane: Path, listing_languages: set[str]) -> list[str]:
    problems = []
    for directory in sorted(path for path in fastlane.iterdir() if path.is_dir()):
        paths = screenshot_paths(directory)
        if not paths:
            continue
        if directory.name not in listing_languages:
            problems.append(f"{directory.name} has phone screenshots but no store listing to show them in")
        if not MINIMUM_COUNT <= len(paths) <= MAXIMUM_COUNT:
            problems.append(f"{directory.name} has {len(paths)} phone screenshots, Play takes {MINIMUM_COUNT} to "
                            f"{MAXIMUM_COUNT}")
        for path in paths:
            problems += image_problems(path)
    return problems


def feature_graphic_path(directory: Path) -> Path | None:
    return next((directory / "images" / name for name in FEATURE_GRAPHIC_FILES
                 if (directory / "images" / name).is_file()), None)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def changed(paths: list[Path], uploaded: list[dict]) -> bool:
    return [sha256(path) for path in paths] != [image.get("sha256") for image in uploaded]
