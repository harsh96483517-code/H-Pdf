from __future__ import annotations

import argparse
import sys
from html import escape
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from releasing import checks, project  # noqa: E402

OUTPUT = project.REPOSITORY_ROOT / "assets" / "translations" / "languages.svg"

LANGUAGES = {
    "ar": ("Arabic", "العربية"),
    "cs": ("Czech", "Čeština"),
    "de": ("German", "Deutsch"),
    "es": ("Spanish", "Español"),
    "fa": ("Persian", "فارسی"),
    "fr": ("French", "Français"),
    "hi": ("Hindi", "हिन्दी"),
    "it": ("Italian", "Italiano"),
    "ja": ("Japanese", "日本語"),
    "ko": ("Korean", "한국어"),
    "nl": ("Dutch", "Nederlands"),
    "pl": ("Polish", "Polski"),
    "pt-rBR": ("Portuguese (Brazil)", "Português (BR)"),
    "ru": ("Russian", "Русский"),
    "tr": ("Turkish", "Türkçe"),
    "uk": ("Ukrainian", "Українська"),
    "zh-rCN": ("Chinese (Simplified)", "简体中文"),
    "zh-rTW": ("Chinese (Traditional)", "繁體中文"),
}

WIDTH = 640
COLUMNS = 6
MARGIN = 16
GAP = 6
HEADER_HEIGHT = 40
CHIP_HEIGHT = 26
SANS = "system-ui, -apple-system, Segoe UI, Roboto, Noto Sans, Helvetica, Arial, sans-serif"

STYLE = """
.card { fill: #ffffff; stroke: #d0d7de; }
.title { fill: #1f2328; }
.link { fill: #0969da; }
.chip { fill: #f6f8fa; stroke: #d0d7de; }
.name { fill: #1f2328; }
@media (prefers-color-scheme: dark) {
  .card { fill: #0d1117; stroke: #30363d; }
  .title, .name { fill: #e6edf3; }
  .link { fill: #4493f8; }
  .chip { fill: #161b22; stroke: #30363d; }
}
"""


def languages(resources_root: Path) -> list[str]:
    codes = [directory.name.removeprefix("values-") for directory in checks.locale_directories(resources_root)]
    unnamed = [code for code in codes if code not in LANGUAGES]
    if unnamed:
        raise ValueError(f"add {', '.join(unnamed)} to LANGUAGES in tools/translation-languages.py "
                         f"with its English and native names")
    return ["English"] + [native for _, native in sorted(LANGUAGES[code] for code in codes)]


def render(names: list[str]) -> str:
    chip_width = (WIDTH - 2 * MARGIN - (COLUMNS - 1) * GAP) / COLUMNS
    rows = -(-len(names) // COLUMNS)
    height = HEADER_HEIGHT + rows * (CHIP_HEIGHT + GAP) - GAP + MARGIN
    parts = [
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{WIDTH}" height="{height}" viewBox="0 0 {WIDTH} {height}" '
        f'role="img" aria-label="MJ PDF is available in {len(names)} languages">',
        f"<style>{STYLE}</style>",
        f'<rect class="card" x="0.5" y="0.5" width="{WIDTH - 1}" height="{height - 1}" rx="10"/>',
        f'<text class="title" font-family="{SANS}" font-size="14" font-weight="600" x="{MARGIN}" y="27">'
        f"Available in {len(names)} languages</text>",
        f'<text class="link" font-family="{SANS}" font-size="13" x="{WIDTH - MARGIN}" y="27" text-anchor="end">'
        f"Help translate on Crowdin</text>",
    ]
    for index, name in enumerate(names):
        row, column = divmod(index, COLUMNS)
        x = MARGIN + column * (chip_width + GAP)
        y = HEADER_HEIGHT + row * (CHIP_HEIGHT + GAP)
        parts += [
            f'<rect class="chip" x="{x:.1f}" y="{y}" width="{chip_width:.1f}" height="{CHIP_HEIGHT}" rx="{CHIP_HEIGHT / 2}"/>',
            f'<text class="name" font-family="{SANS}" font-size="12" x="{x + chip_width / 2:.1f}" y="{y + 17}" '
            f'text-anchor="middle">{escape(name)}</text>',
        ]
    parts.append("</svg>")
    return "\n".join(parts) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="Draw the README languages card from the string resources.")
    parser.add_argument("--output", type=Path, default=OUTPUT)
    arguments = parser.parse_args()
    try:
        names = languages(project.RESOURCES)
    except ValueError as error:
        print(error, file=sys.stderr)
        return 1
    arguments.output.parent.mkdir(parents=True, exist_ok=True)
    arguments.output.write_text(render(names), encoding="utf-8")
    print(arguments.output)
    return 0


if __name__ == "__main__":
    sys.exit(main())
