#!/usr/bin/env python3
import argparse
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).parent))

import frame

BACKGROUND = (32, 38, 42)
TITLE = (255, 255, 255)
LABEL = (190, 200, 206)
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"


def framed(path, height):
    image = frame.framed(path)
    return image.resize((round(image.width * height / image.height), height), Image.LANCZOS)


def pair_image(before, after, title, labels, height, inner_gap):
    left, right = framed(before, height), framed(after, height)
    title_font = ImageFont.truetype(FONT, round(height * 0.042))
    label_font = ImageFont.truetype(FONT, round(height * 0.028))
    title_h, label_h = round(height * 0.07), round(height * 0.05)
    width = left.width + inner_gap + right.width
    image = Image.new("RGBA", (width, title_h + label_h + height), BACKGROUND + (255,))
    draw = ImageDraw.Draw(image)
    draw.text((width / 2, title_h / 2), title, font=title_font, fill=TITLE, anchor="mm")
    for x, phone, label in ((0, left, labels[0]), (left.width + inner_gap, right, labels[1])):
        draw.text((x + phone.width / 2, title_h + label_h / 2), label, font=label_font, fill=LABEL, anchor="mm")
        image.alpha_composite(phone, (x, title_h + label_h))
    return image


def compose(pairs, columns, gap, border):
    rows = [pairs[index:index + columns] for index in range(0, len(pairs), columns)]
    row_images = []
    for row in rows:
        width = sum(image.width for image in row) + gap * (len(row) - 1)
        height = max(image.height for image in row)
        canvas = Image.new("RGBA", (width, height), BACKGROUND + (255,))
        x = 0
        for image in row:
            canvas.alpha_composite(image, (x, 0))
            x += image.width + gap
        row_images.append(canvas)
    width = max(image.width for image in row_images) + 2 * border
    height = sum(image.height for image in row_images) + gap * (len(row_images) - 1) + 2 * border
    canvas = Image.new("RGBA", (width, height), BACKGROUND + (255,))
    y = border
    for image in row_images:
        canvas.alpha_composite(image, ((width - image.width) // 2, y))
        y += image.height + gap
    return canvas.convert("RGB")


def main():
    parser = argparse.ArgumentParser(description="Before and after pictures from two folders of raw captures")
    parser.add_argument("--before", type=Path, required=True)
    parser.add_argument("--after", type=Path, required=True)
    parser.add_argument("--labels", nargs=2, default=["Before", "After"])
    parser.add_argument("--pair", action="append", required=True,
                        help="file name and title, such as 1-library.png:Library; repeat for each pair")
    parser.add_argument("--columns", type=int, default=3)
    parser.add_argument("--height", type=int, default=900, help="height of each phone in pixels")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--quality", type=int, default=86)
    arguments = parser.parse_args()
    height = arguments.height
    pairs = []
    for spec in arguments.pair:
        name, title = spec.split(":", 1)
        pairs.append(pair_image(arguments.before / name, arguments.after / name, title, arguments.labels,
                                height, round(height * 0.04)))
    image = compose(pairs, arguments.columns, round(height * 0.09), round(height * 0.05))
    arguments.out.parent.mkdir(parents=True, exist_ok=True)
    if arguments.out.suffix == ".webp":
        image.save(arguments.out, "WEBP", quality=arguments.quality, method=6)
    else:
        image.save(arguments.out, optimize=True)
    print(f"{arguments.out}  {image.width}x{image.height}  {arguments.out.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
