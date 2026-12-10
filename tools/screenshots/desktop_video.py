#!/usr/bin/env python3
import argparse
import re
import subprocess
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

WIDTH, HEIGHT = 1920, 1080
ROW_GAP = 22
PHONE_HEIGHT = 458
LABEL = 46
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

DEVICES = [
    ("emulator-5570", "pixel_2", "Pixel 2", "Android 9", 145.7),
    ("emulator-5556", "pixel_3a", "Pixel 3a", "Android 11", 151.3),
    ("emulator-5574", "pixel_4", "Pixel 4", "Android 12", 147.1),
    ("emulator-5576", "pixel_5", "Pixel 5", "Android 12L", 144.7),
    ("emulator-5578", "pixel_6", "Pixel 6", "Android 13", 158.6),
    ("emulator-5580", "pixel_6_pro", "Pixel 6 Pro", "Android 14", 163.9),
    ("emulator-5582", "pixel_7a", "Pixel 7a", "Android 15", 152.0),
    ("emulator-5584", "pixel_8", "Pixel 8", "Android 16", 150.5),
    ("emulator-5566", "pixel_9a", "Pixel 9a", "Android 17", 154.7),
    ("emulator-5568", "pixel_10_pro_xl", "Pixel 10 Pro XL", "Android 17 (16 KB)", 162.8),
]


def layout(art):
    text = (art / "layout").read_text()
    display = re.search(r"display\s*\{[^}]*width (\d+)[^}]*height (\d+)", text)
    place = re.search(r"name device\s*x (-?\d+)\s*y (-?\d+)", text)
    background = re.search(r"background\s*\{\s*image (\S+)", text).group(1)
    return (int(display.group(1)), int(display.group(2)),
            int(place.group(1)), int(place.group(2)), art / background)


def wallpaper():
    base = Image.new("RGB", (WIDTH, HEIGHT))
    draw = ImageDraw.Draw(base)
    for y in range(HEIGHT):
        t = y / HEIGHT
        draw.line([(0, y), (WIDTH, y)], fill=(int(18 + 20 * t), int(32 + 22 * t), int(58 + 30 * t)))
    glow = Image.new("RGB", (WIDTH, HEIGHT), (0, 0, 0))
    glow_draw = ImageDraw.Draw(glow)
    glow_draw.ellipse([-300, -200, 900, 700], fill=(40, 110, 120))
    glow_draw.ellipse([1200, 500, 2300, 1400], fill=(90, 60, 140))
    glow = glow.filter(ImageFilter.GaussianBlur(220))
    return Image.blend(base, glow, 0.45).convert("RGBA")


def place_devices(art_root, recordings):
    devices = []
    for serial, model, name, android, height_mm in DEVICES:
        art = art_root / model
        screen_w, screen_h, screen_x, screen_y, back = layout(art)
        frame = Image.open(back).convert("RGBA")
        devices.append(dict(serial=serial, name=name, android=android, height_mm=height_mm,
                            screen=(screen_w, screen_h, screen_x, screen_y), frame=frame,
                            recording=recordings / f"{serial}.mp4"))
    tallest = max(device["height_mm"] for device in devices)
    for device in devices:
        scale = PHONE_HEIGHT * device["height_mm"] / tallest / device["frame"].height
        device["scale"] = scale
        device["size"] = (round(device["frame"].width * scale), round(device["frame"].height * scale))
    columns = 5
    cell_w = WIDTH // columns
    cell_h = PHONE_HEIGHT + LABEL
    rows_top = (HEIGHT - 2 * cell_h - ROW_GAP) // 2
    for index, device in enumerate(devices):
        row, column = divmod(index, columns)
        phone_w, phone_h = device["size"]
        top = rows_top + row * (cell_h + ROW_GAP)
        device["cell"] = (column * cell_w, top, cell_w)
        device["phone"] = (column * cell_w + (cell_w - phone_w) // 2, top + PHONE_HEIGHT - phone_h)
    return devices


def scene(devices):
    background = wallpaper()
    shadow = Image.new("RGBA", background.size, (0, 0, 0, 0))
    for device in devices:
        alpha = device["frame"].resize(device["size"], Image.LANCZOS).getchannel("A")
        blob = Image.new("RGBA", device["size"], (0, 0, 0, 150))
        blob.putalpha(alpha.point(lambda value: value * 150 // 255))
        shadow.alpha_composite(blob, (device["phone"][0] + 6, device["phone"][1] + 12))
    background = Image.alpha_composite(background, shadow.filter(ImageFilter.GaussianBlur(14)))
    draw = ImageDraw.Draw(background)
    name_font = ImageFont.truetype(BOLD, 15)
    version_font = ImageFont.truetype(FONT, 13)
    for device in devices:
        left, top, width = device["cell"]
        centre = left + width / 2
        draw.text((centre, top + PHONE_HEIGHT + 16), device["name"], font=name_font, fill=(236, 238, 242), anchor="mm")
        draw.text((centre, top + PHONE_HEIGHT + 35), device["android"], font=version_font, fill=(190, 198, 210), anchor="mm")
    frames = Image.new("RGBA", background.size, (0, 0, 0, 0))
    for device in devices:
        frame = device["frame"].resize(device["size"], Image.LANCZOS)
        frames.alpha_composite(frame, device["phone"])
    return background, frames


def render(devices, background, frames, work, out, speed, seconds, start):
    work.mkdir(parents=True, exist_ok=True)
    background_path = work / "background.png"
    frames_path = work / "frames.png"
    screens = ImageDraw.Draw(background)
    for device in devices:
        screen_w, screen_h, screen_x, screen_y = device["screen"]
        scale = device["scale"]
        left = device["phone"][0] + round(screen_x * scale)
        top = device["phone"][1] + round(screen_y * scale)
        screens.rectangle([left, top, left + round(screen_w * scale), top + round(screen_h * scale)], fill=(0, 0, 0, 255))
    background.convert("RGB").save(background_path)
    frames.save(frames_path)
    command = ["ffmpeg", "-y", "-loglevel", "error", "-loop", "1", "-i", str(background_path)]
    for device in devices:
        command += ["-ss", str(start), "-i", str(device["recording"])]
    command += ["-loop", "1", "-i", str(frames_path)]
    chains = []
    last = "0:v"
    for index, device in enumerate(devices, start=1):
        screen_w, screen_h, screen_x, screen_y = device["screen"]
        scale = device["scale"]
        box_w, box_h = round(screen_w * scale), round(screen_h * scale)
        x = device["phone"][0] + round(screen_x * scale)
        y = device["phone"][1] + round(screen_y * scale)
        chains.append(
            f"[{index}:v]setpts=PTS/{speed},fps=30,"
            f"scale={box_w}:{box_h}:force_original_aspect_ratio=decrease:flags=lanczos:eval=frame[s{index}]"
        )
        chains.append(f"[{last}][s{index}]overlay=x='{x}+({box_w}-w)/2':y='{y}+({box_h}-h)/2'"
                      f":eval=frame:shortest=0[b{index}]")
        last = f"b{index}"
    chains.append(f"[{last}][{len(devices) + 1}:v]overlay=0:0,format=yuv420p[out]")
    command += ["-filter_complex", ";".join(chains), "-map", "[out]", "-t", str(seconds),
                "-r", "30", "-c:v", "libx264", "-preset", "slow", "-crf", "27",
                "-movflags", "+faststart", "-an", str(out)]
    subprocess.run(command, check=True)
    poster = out.with_suffix(".webp")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-ss", "20", "-i", str(out),
                    "-frames:v", "1", "-quality", "85", str(poster)], check=True)
    return out, poster


def main():
    parser = argparse.ArgumentParser(description="Ten emulator recordings, each in its device frame, on a desktop")
    parser.add_argument("--recordings", type=Path, required=True, help="folder with <serial>.mp4 files")
    parser.add_argument("--device-art", type=Path, required=True,
                        help="Android Studio device-art-resources folder with the ten models")
    parser.add_argument("--out", type=Path, required=True, help="output mp4")
    parser.add_argument("--speed", type=float, default=2.0)
    parser.add_argument("--seconds", type=float, default=85, help="output length")
    parser.add_argument("--start", type=float, default=2, help="seconds skipped at the start of each recording")
    parser.add_argument("--still", action="store_true", help="write only the still scene, for checking the layout")
    arguments = parser.parse_args()
    devices = place_devices(arguments.device_art, arguments.recordings)
    background, frames = scene(devices)
    if arguments.still:
        still = Image.alpha_composite(background, frames)
        still.convert("RGB").save(arguments.out.with_suffix(".png"))
        print(arguments.out.with_suffix(".png"))
        return
    for path in render(devices, background, frames, arguments.out.parent / "desktop-video-work",
                       arguments.out, arguments.speed, arguments.seconds, arguments.start):
        print(f"{path}  {path.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
