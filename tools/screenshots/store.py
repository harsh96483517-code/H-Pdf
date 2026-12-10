#!/usr/bin/env python3
import argparse
import sys
import tomllib
from pathlib import Path

from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
FONTS = ROOT / "app/src/main/res/font"
TITLE_FONT = FONTS / "roboto_medium.ttf"
SUBTITLE_FONT = FONTS / "roboto_regular.ttf"

TITLE_TOP = 0.05
TITLE_SIZE = 0.086
TITLE_LINE = 1.14
SUBTITLE_GAP = 0.5
SUBTITLE_SIZE = 0.039
SUBTITLE_LINE = 1.3
PHONE_GAP = 0.065
PHONE_WIDTH = 0.82
BOTTOM_MARGIN = 0.035
SIDE_MARGIN = 0.07
SHADOW_BLUR = 0.028
SHADOW_DROP = 0.02
SMALL = 8


def rgb(value):
    value = value.lstrip("#")
    return tuple(int(value[index:index + 2], 16) for index in (0, 2, 4))


def background(style):
    width, height = style["width"], style["height"]
    column = Image.linear_gradient("L").resize((width, height))
    top = Image.new("RGB", (width, height), rgb(style["background_top"]))
    bottom = Image.new("RGB", (width, height), rgb(style["background_bottom"]))
    return Image.composite(bottom, top, column)


def glow(style, centre_y):
    width, height = style["width"], style["height"]
    small = Image.new("L", (width // SMALL, height // SMALL), 0)
    radius_x, radius_y = width * 0.62 / SMALL, width * 0.75 / SMALL
    centre_x, centre_y = width / 2 / SMALL, centre_y / SMALL
    ImageDraw.Draw(small).ellipse(
        [centre_x - radius_x, centre_y - radius_y, centre_x + radius_x, centre_y + radius_y],
        fill=style.get("glow_strength", 100),
    )
    small = small.filter(ImageFilter.GaussianBlur(width * 0.2 / SMALL))
    return small.resize((width, height), Image.BICUBIC)


def fitted(text, path, size, limit, direction=None):
    while True:
        font = ImageFont.truetype(str(path), size)
        if max(font.getlength(line, direction=direction) for line in text.split("\n")) <= limit or size <= 12:
            return font
        size -= 2


def centred(draw, text, font, top, width, line_height, fill, direction=None):
    for line in text.split("\n"):
        draw.text((width / 2, top), line, font=font, fill=fill, anchor="ma", direction=direction)
        top += line_height


def boosted(image, contrast, saturation):
    alpha = image.getchannel("A")
    colours = ImageEnhance.Contrast(image.convert("RGB")).enhance(contrast)
    colours = ImageEnhance.Color(colours).enhance(saturation)
    colours.putalpha(alpha)
    return colours


def compose(style, source):
    width, height = style["width"], style["height"]
    limit = width * (1 - 2 * SIDE_MARGIN)
    canvas = background(style)

    title, subtitle = style["title"], style.get("subtitle", "")
    direction = style.get("direction")
    title_font = fitted(title, style.get("title_font", TITLE_FONT), round(width * TITLE_SIZE), limit, direction)
    subtitle_font = fitted(subtitle, style.get("subtitle_font", SUBTITLE_FONT), round(width * SUBTITLE_SIZE), limit,
                           direction)
    title_top = height * TITLE_TOP
    title_line = title_font.size * TITLE_LINE
    subtitle_line = subtitle_font.size * SUBTITLE_LINE
    subtitle_top = title_top + title_line * len(title.split("\n")) + subtitle_font.size * SUBTITLE_GAP
    bottom = subtitle_top + (subtitle_line * len(subtitle.split("\n")) if subtitle else 0)

    phone = boosted(Image.open(source).convert("RGBA"), style.get("contrast", 1), style.get("saturation", 1))
    top = round(bottom + width * PHONE_GAP)
    room = height * (1 - BOTTOM_MARGIN) - top
    scale = min(width * PHONE_WIDTH / phone.width, room / phone.height)
    phone = phone.resize((round(phone.width * scale), round(phone.height * scale)), Image.LANCZOS)
    left = (width - phone.width) // 2

    if style.get("glow"):
        light = Image.new("RGB", (width, height), rgb(style["glow"]))
        canvas = Image.composite(light, canvas, glow(style, top + phone.height * 0.45))
    draw = ImageDraw.Draw(canvas)
    centred(draw, title, title_font, title_top, width, title_line, rgb(style["title_color"]), direction)
    if subtitle:
        centred(draw, subtitle, subtitle_font, subtitle_top, width, subtitle_line, rgb(style["subtitle_color"]),
                direction)

    strength = style.get("shadow_strength", 110)
    shadow = Image.new("L", (width, height), 0)
    shadow.paste(phone.getchannel("A").point(lambda value: value * strength // 255),
                 (left, top + round(width * SHADOW_DROP)))
    shadow = shadow.filter(ImageFilter.GaussianBlur(width * SHADOW_BLUR))
    canvas = Image.composite(Image.new("RGB", (width, height), rgb(style.get("shadow", "#000000"))), canvas, shadow)
    canvas.paste(phone, (left, top), phone)
    return canvas


def overview(slides, target, columns=4, tile_width=359, gap=21, quality=86):
    tiles = [Image.open(path).convert("RGB") for path in slides]
    tile_height = round(tiles[0].height * tile_width / tiles[0].width)
    rows = (len(tiles) + columns - 1) // columns
    sheet = Image.new("RGB", (columns * tile_width + (columns - 1) * gap, rows * tile_height + (rows - 1) * gap),
                      "white")
    for index, tile in enumerate(tiles):
        row, column = divmod(index, columns)
        sheet.paste(tile.resize((tile_width, tile_height), Image.LANCZOS),
                    (column * (tile_width + gap), row * (tile_height + gap)))
    target.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(target, "WEBP", quality=quality, method=6)
    print(f"wrote {target}  {sheet.width}x{sheet.height}  {target.stat().st_size // 1024} KB")


def main():
    parser = argparse.ArgumentParser(description="Composes the store screenshots from the framed screenshots.")
    parser.add_argument("--from", dest="source", type=Path, default=ROOT / "assets/screenshots/store",
                        help="folder of the themed screenshots that tour.py writes for the store scene")
    parser.add_argument("--out", type=Path, default=ROOT / "fastlane/metadata/android/en-US/images/phoneScreenshots",
                        help="folder the store uploads, its other PNG files are removed on a full run")
    parser.add_argument("--slides", type=Path, default=Path(__file__).with_name("store.toml"))
    parser.add_argument("--only", help="comma separated screenshot names")
    parser.add_argument("--captions", type=Path,
                        help="TOML with the slide texts in another language, such as store.ar.toml")
    parser.add_argument("--fonts", type=Path,
                        help="folder of the fonts a --captions file names, such as the site's @fontsource/tajawal/files")
    parser.add_argument("--overview", type=Path, help="also write all slides as one 4x2 webp picture")
    arguments = parser.parse_args()

    style = tomllib.loads(arguments.slides.read_text())
    if arguments.captions:
        captions = tomllib.loads(arguments.captions.read_text())
        texts = captions.pop("caption")
        for key in ("title_font", "subtitle_font"):
            if key in captions:
                captions[key] = (arguments.fonts or arguments.captions.parent) / captions[key]
        style.update(captions)
        for slide in style["slide"]:
            slide.update(texts[slide["shot"]])
    wanted = set(arguments.only.split(",")) if arguments.only else None
    arguments.out.mkdir(parents=True, exist_ok=True)
    missing = []
    written = set()
    for number, slide in enumerate(style["slide"], start=1):
        if wanted and slide["shot"] not in wanted:
            continue
        source = arguments.source / f"{slide['shot']}.webp"
        if not source.exists():
            missing.append(source.name)
            continue
        target = arguments.out / f"{number:02d}_{slide['shot']}.png"
        compose({**style, **slide}, source).convert("RGB").save(target, optimize=True)
        written.add(target.name)
        print(f"wrote {target.relative_to(ROOT) if target.is_relative_to(ROOT) else target}"
              f"  {target.stat().st_size // 1024} KB")
    if arguments.overview and not missing:
        overview(sorted(arguments.out / name for name in written), arguments.overview)
    if missing:
        print("missing: " + ", ".join(missing))
    elif not wanted:
        for stale in arguments.out.glob("*.png"):
            if stale.name not in written:
                stale.unlink()
                print(f"removed {stale.name}")
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main())
