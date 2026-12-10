#!/usr/bin/env python3
import argparse
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))

import frame
import scenes
from device import PACKAGE, Device, NotFound

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_BOOK = ROOT / "testing/fixtures/assets/TLCL-25.12A.pdf"
DEVICE_LIBRARY = "/storage/emulated/0/Books"
SCREEN_DENSITY = 480
SAVED_SETTINGS = (
    ("system", "accelerometer_rotation"),
    ("system", "user_rotation"),
    ("global", "sysui_demo_allowed"),
)
DEMO_COMMANDS = [
    "enter",
    "clock -e hhmm 0930",
    "battery -e level 100 -e plugged false",
    "network -e wifi show -e level 4 -e fully true",
    "network -e mobile hide",
    "notifications -e visible false",
]


class Tour:
    def __init__(self, device, raw, out, with_frame, theme=None):
        self.d = device
        self.theme = theme
        self.raw = raw
        self.out = out
        self.with_frame = with_frame
        self.book = f"{DEVICE_LIBRARY}/{scenes.BOOK_FILE}"
        self.written = []
        self.prefix = ""

    def shot(self, name, settle=0.8):
        self.d.wait(settle)
        capture = self.d.screenshot(self.raw / f"{self.prefix}{name}.png")
        target = frame.write(capture, self.out / f"{self.prefix}{name}.webp", frame=self.with_frame)
        self.written.append(target)
        print(f"  wrote {target.relative_to(ROOT) if target.is_relative_to(ROOT) else target}"
              f"  {target.stat().st_size // 1024} KB")

    def state(self, key=None, fresh=False):
        if fresh:
            self.d.forget()
        description = self.d.find(id="pdfView").desc
        values = dict(part.split("=", 1) for part in description.split(";") if "=" in part)
        return values if key is None else values.get(key)

    def wait_reader(self, timeout=40):
        deadline = time.time() + timeout
        while time.time() < deadline:
            self.d.forget()
            self.dismiss_interruptions()
            try:
                values = self.state()
                if values.get("loadState") == "Loaded" and values.get("render") == "idle":
                    return values
            except NotFound:
                pass
            time.sleep(0.5)
        raise NotFound("The reader did not finish loading")

    def dismiss_interruptions(self):
        titles = {node.text for node in self.d.find_all(id="alertTitle")}
        if "Restore unsaved highlights?" in titles:
            self.d.tap(text="Discard")
        elif "Send Anonymous Crash Report?" in titles:
            self.d.tap(text="No")

    def home(self, tab="Library"):
        self.d.stop_app()
        self.d.launch()
        self.dismiss_interruptions()
        self.d.find(id="homeTabs", timeout=20)
        self.d.tap(text=tab, settle=1.5)

    def reader(self, page=None, file=None):
        self.d.stop_app()
        self.d.view_pdf(file or self.book)
        values = self.wait_reader()
        if page and values.get("page") != str(page - 1):
            self.goto(page)
        return self

    def menu(self, label):
        self.d.tap_fixed(id="readerActionsOption", settle=1.0)
        if self.d.exists(id="moreActionsButton"):
            self.d.tap_fixed(id="moreActionsButton", settle=1.0)
        if not self.d.exists(desc=label):
            self.d.swipe(self.d.width / 2, self.d.height * 0.8, self.d.width / 2, self.d.height * 0.3)
        self.d.tap(desc=label, settle=1.5)

    def open_menu(self, expanded=False):
        self.d.tap_fixed(id="readerActionsOption", settle=1.0)
        if expanded:
            self.d.tap_fixed(id="moreActionsButton", settle=1.0)

    def goto(self, page):
        self.menu("Go To Page")
        self.d.tap_fixed(id="editText")
        self.d.type(str(page))
        self.d.tap_fixed(id="button1", settle=1.5)
        self.wait_reader()
        self.dismiss_snackbar()

    def dismiss_snackbar(self):
        if self.d.exists(id="snackbar_action"):
            self.d.tap(id="snackbar_action")

    def select(self, start, end):
        view = self.d.find(id="pdfView")
        self.d.long_press(*start)
        handle_x, handle_y = map(float, self.state("selEndHandle").split(","))
        self.d.swipe(view.left + handle_x, view.top + handle_y + 20, end[0], end[1] + 40, ms=1500, settle=1.0)

    def clear_selection(self):
        if self.d.exists(id="textSelectionDiscardButton"):
            self.d.tap(id="textSelectionDiscardButton")
        elif self.d.exists(id="textSelectionActionCard"):
            self.d.back()

    def reveal(self, view_id):
        if not self.d.exists(id=view_id):
            self.d.tap(self.d.width / 2, self.d.height / 2, settle=0.8)
        return self.d.find(id=view_id)

    def tap_scrolling(self, text, attempts=4):
        for _ in range(attempts):
            if self.d.exists(text=text):
                self.d.tap(text=text, settle=1.5)
                return
            self.d.swipe(self.d.width / 2, self.d.height * 0.75, self.d.width / 2, self.d.height * 0.35, ms=600)
        raise NotFound(f"No entry named {text}")

    def settings(self, *path):
        self.reader()
        self.menu("Settings")
        for title in path:
            self.tap_scrolling(title)

    def color_theme(self, name=None):
        name = name or self.theme
        self.d.set_preference("colorTheme", name.upper().replace(" ", "_") if name else None)

    def sign(self):
        pad = self.d.find(id="signatureView")
        for stroke in scenes.SIGNATURE:
            self.d.draw([(pad.left + x * pad.width, pad.top + y * pad.height) for x, y in stroke], settle=0.3)

    def night(self, on):
        self.d.shell(f"cmd uimode night {'yes' if on else 'no'}")
        time.sleep(1.5)

    def save_annotations(self, timeout=120):
        self.d.tap(id="saveAnnotationsFab", settle=1.0)
        self.d.tap(text="Update the same file", settle=1.0)
        self.d.wait_gone(id="saveAnnotationsFab", timeout=timeout)
        self.wait_reader()


class Environment:
    def __init__(self, device):
        self.d = device
        self.saved = {}

    def enter(self):
        d = self.d
        size = d.shell("wm size")
        density = d.shell("wm density")
        self.saved["size"] = size.split("Override size: ")[1].split()[0] if "Override size" in size else None
        self.saved["density"] = density.split("Override density: ")[1].split()[0] if "Override density" in density else None
        self.saved["night"] = d.shell("cmd uimode night").split(":")[-1].strip().lower() or "no"
        overlays = d.shell("cmd overlay list")
        self.saved["navigation"] = next(
            (line.split()[-1] for line in overlays.splitlines()
             if line.startswith("[x]") and "systemui.navbar." in line and "transparent" not in line),
            None,
        )
        for namespace, key in SAVED_SETTINGS:
            self.saved[key] = d.shell(f"settings get {namespace} {key}").strip()
        d.shell("settings put system accelerometer_rotation 0")
        d.shell("settings put system user_rotation 0")
        d.shell(f"wm size {frame.SCREEN_WIDTH}x{frame.SCREEN_HEIGHT}")
        d.shell(f"wm density {SCREEN_DENSITY}")
        d.shell("cmd uimode night no")
        d.shell("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
        d.shell("settings put global sysui_demo_allowed 1")
        for command in DEMO_COMMANDS:
            d.shell(f"am broadcast -a com.android.systemui.demo -e command {command}")
        d.width, d.height = frame.SCREEN_WIDTH, frame.SCREEN_HEIGHT
        time.sleep(3)

    def exit(self):
        d = self.d
        d.shell("am broadcast -a com.android.systemui.demo -e command exit", check=False)
        for namespace, key in SAVED_SETTINGS:
            value = self.saved.get(key)
            if value is None:
                continue
            if value in ("", "null"):
                d.shell(f"settings delete {namespace} {key}", check=False)
            else:
                d.shell(f"settings put {namespace} {key} {value}", check=False)
        if self.saved.get("navigation"):
            d.shell(f"cmd overlay enable-exclusive --category {self.saved['navigation']}", check=False)
        d.shell(f"cmd uimode night {self.saved.get('night', 'no')}", check=False)
        d.shell(f"wm size {self.saved.get('size') or 'reset'}", check=False)
        d.shell(f"wm density {self.saved.get('density') or 'reset'}", check=False)


def push_library(device, library, form, photo=None):
    device.shell(f"rm -rf {DEVICE_LIBRARY} && mkdir -p {DEVICE_LIBRARY}")
    books = sorted(library.glob("*.pdf")) if library else []
    for book in books:
        device.push(book, f"{DEVICE_LIBRARY}/{book.name}")
    if not any(book.name == scenes.BOOK_FILE for book in books):
        device.push(DEFAULT_BOOK, f"{DEVICE_LIBRARY}/{scenes.BOOK_FILE}")
    form = form or ROOT / scenes.FORM_SOURCE
    if form.exists():
        folder = scenes.FORM_FILE.rsplit("/", 1)[0]
        device.shell(f"mkdir -p {folder}")
        device.push(form, scenes.FORM_FILE)
    else:
        print(f"no form at {form}: run just generate-test-pdfs or pass --form, fill_form will fail")
    if photo and photo.exists():
        device.shell(f"mkdir -p '{scenes.PHOTO_BOOK.rsplit('/', 1)[0]}'")
        device.push(photo, scenes.PHOTO_BOOK)
    else:
        print(f"no photo page at {photo}: run library.py with --photo-page, dark_photos will fail")


def reset_app(device):
    device.stop_app()
    device.shell(f"pm clear {PACKAGE}")
    device.shell(f"appops set --uid {PACKAGE} MANAGE_EXTERNAL_STORAGE allow")


def main():
    parser = argparse.ArgumentParser(description="Takes the MJ PDF screenshots on one emulator.")
    parser.add_argument("--serial", help="adb serial of the emulator")
    parser.add_argument("--library", type=Path, help="folder of PDFs shown in the library")
    parser.add_argument("--apk", type=Path, help="APK to install before the run")
    parser.add_argument("--form", type=Path, help="PDF form used by the fill_form scene")
    parser.add_argument("--photo-page", type=Path, help="PDF from library.py --photo-page, used by the dark_photos scene")
    parser.add_argument("--out", type=Path, default=ROOT / "assets/screenshots")
    parser.add_argument("--raw", type=Path, default=ROOT / "reports/screenshots/raw")
    parser.add_argument("--only", help="comma separated scene names")
    parser.add_argument("--keep-state", action="store_true", help="skip the app reset and the prepare steps")
    parser.add_argument("--no-frame", action="store_true", help="write the bare screen without the phone frame")
    parser.add_argument("--leave-environment", action="store_true",
                        help="leave the demo status bar, gesture navigation and display size on")
    parser.add_argument("--color-theme", default="MJ PDF",
                        help="app Color Theme for every screen, such as MJ PDF or Dynamic; store slides keep their own")
    parser.add_argument("--pace", type=float, default=0.35,
                        help="multiplies every fixed wait, raise it when screens are taken before they settle")
    parser.add_argument("--list", action="store_true", help="print the scene names and stop")
    arguments = parser.parse_args()

    if arguments.list:
        for step in scenes.STEPS:
            print(("prepare  " if step.prepare else "scene    ") + step.name)
        return 0

    if not arguments.serial:
        parser.error("--serial is required")
    wanted = set(arguments.only.split(",")) if arguments.only else None
    unknown = (wanted or set()) - {step.name for step in scenes.STEPS}
    if unknown:
        parser.error(f"unknown scenes: {', '.join(sorted(unknown))}")

    device = Device(arguments.serial)
    if not device.reader:
        print("uiautomator2 is not installed, so every screen read takes about 2 s. pip install uiautomator2")
    device.pace = arguments.pace
    environment = Environment(device)
    tour = Tour(device, arguments.raw, arguments.out, not arguments.no_frame, arguments.color_theme)
    failures = []
    try:
        environment.enter()
        if arguments.apk:
            device.adb("install", "-r", str(arguments.apk), timeout=600)
        if not arguments.keep_state:
            push_library(device, arguments.library, arguments.form, arguments.photo_page)
            reset_app(device)
        tour.color_theme()
        for step in scenes.STEPS:
            chosen = wanted is None or step.name in wanted
            if arguments.keep_state and not (chosen and (wanted is not None or not step.prepare)):
                continue
            if not arguments.keep_state and not (chosen or step.prepare):
                continue
            print(step.name, flush=True)
            started = time.time()
            try:
                step.run(tour)
            except Exception:
                failures.append(step.name)
                traceback.print_exc()
                try:
                    device.screenshot(arguments.raw / f"FAILED-{step.name}.png")
                except Exception:
                    traceback.print_exc()
                try:
                    (arguments.raw / f"FAILED-{step.name}.txt").write_text(device.describe())
                except Exception:
                    traceback.print_exc()
            print(f"  {time.time() - started:.0f} s", flush=True)
    finally:
        try:
            device.stop_app()
            device.close()
        finally:
            if not arguments.leave_environment:
                environment.exit()
    for kind, (seconds, calls) in device.spent.items():
        print(f"{kind}: {calls} took {seconds:.0f} s")
    print(f"{len(tour.written)} screenshots written, {len(failures)} steps failed")
    if failures:
        print("failed: " + ", ".join(failures))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
