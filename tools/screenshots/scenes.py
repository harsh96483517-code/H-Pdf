import time
import tomllib
from dataclasses import dataclass
from pathlib import Path
from typing import Callable

BOOK_FILE = "The Linux Command Line.pdf"
BOOK_TITLE = "The Linux Command Line"
FORM_SOURCE = "testing/fixtures/out/forms_all_field_types.pdf"
FORM_FILE = "/storage/emulated/0/Forms/form.pdf"
FORM_FIELD = (720, 592)
FORM_VALUE = "Ada Lovelace"

CHAPTER_PAGE = 117
CLEAN_PAGE = 137
COVER_PAGE = 1
TEXT_PAGE = 19
STORE_SLIDES = Path(__file__).with_name("store.toml")
HIGHLIGHTS = [
    ("Highlight pink-red", (270, 863), (1240, 913)),
    ("Highlight green", (270, 1343), (1240, 1421)),
    ("Highlight yellow", (270, 1425), (1240, 1552)),
]
CHAPTER_PART = "Part 1 – Learning the Shell"
CHAPTER_TITLE = "9 – Permissions"
SENTENCE_START = (270, 1425)
SENTENCE_END = (1240, 1552)
PARAGRAPH_START = (270, 1160)
PARAGRAPH_END = (1240, 1330)
NOTE_TEXT = "Why multi-user design still matters on a phone."
BOOKMARK_PAGES = [26, 68, 117, 205]
SEARCH_QUERY = "permissions"
MARGIN_PAGE = 137
SELECTION_START = (270, 925)
SELECTION_END = (1240, 1050)
DICTIONARY_WORD = (1055, 963)
DICTIONARY_SETTING = "Offline English dictionary"
SIGNATURE = [
    [(0.12, 0.70), (0.16, 0.42), (0.21, 0.24), (0.25, 0.40), (0.24, 0.66), (0.28, 0.44), (0.33, 0.28),
     (0.37, 0.46), (0.37, 0.70), (0.42, 0.50), (0.47, 0.44), (0.50, 0.58), (0.47, 0.70), (0.52, 0.56),
     (0.57, 0.36), (0.60, 0.20), (0.59, 0.52), (0.60, 0.72), (0.66, 0.56), (0.72, 0.50), (0.76, 0.62),
     (0.82, 0.54), (0.90, 0.46)],
    [(0.10, 0.84), (0.30, 0.80), (0.55, 0.82), (0.78, 0.78), (0.92, 0.80)],
]


@dataclass
class Step:
    name: str
    run: Callable
    prepare: bool


STEPS = []


def scene(name):
    def register(function):
        STEPS.append(Step(name, function, False))
        return function
    return register


def prepare(name):
    def register(function):
        STEPS.append(Step(name, function, True))
        return function
    return register


@prepare("first launch")
def first_launch(t):
    t.d.launch(settle=4)
    t.d.tap(id="skipButton", settle=2.5)
    t.d.find(id="versionChip")
    t.d.back(settle=2)
    t.d.tap(id="homeMenuOption", settle=1.5)
    t.d.tap(text="Scan for PDFs", settle=1.5)
    t.d.tap(text="Scan selected locations")
    t.d.tap(text="OK", settle=1.5)
    t.d.tap(text="Storage", settle=1.5)
    books = t.d.find(text="Books")
    box = t.d.find(id="locationCheckBox")
    t.d.tap(box.center[0], books.center[1])
    t.shot("scan-folders")
    t.d.tap(id="saveLocationsButton", settle=3)
    t.d.tap(id="homeMenuOption", settle=1.5)
    t.d.tap(text="Scan for PDFs", settle=1.5)
    t.d.tap(text="Full rescan", settle=3)
    t.d.find(id="coverCard", timeout=60)
    time.sleep(6)


@prepare("reading progress")
def reading_progress(t):
    t.home("Library")
    covers = len(t.d.find_all(id="coverCard"))
    for index in range(min(covers, 5)):
        t.home("Library")
        cover = t.d.find(id="coverCard", index=index)
        t.d.tap(*cover.center, settle=2)
        pages = int(t.wait_reader().get("pageCount", "1"))
        t.goto(max(1, pages * (index + 2) // 9))
        time.sleep(1.5)


@prepare("highlights and notes")
def highlights_and_notes(t):
    t.reader(CHAPTER_PAGE)
    for colour, start, end in HIGHLIGHTS:
        t.select(start, end)
        t.d.tap(desc=colour, settle=1.2)
        t.clear_selection()
    t.select(PARAGRAPH_START, PARAGRAPH_END)
    t.d.tap(id="textSelectionNoteButton", settle=1.2)
    t.d.tap(id="noteEditor")
    t.d.type(NOTE_TEXT)
    t.d.tap(id="button1", settle=1.5)
    t.clear_selection()
    t.save_annotations()
    for page in BOOKMARK_PAGES:
        t.goto(page)
        t.menu("Bookmark Page")


@scene("store")
def store(t):
    scenes = {step.name: step.run for step in STEPS}
    slides = tomllib.loads(STORE_SLIDES.read_text())["slide"]
    t.prefix = "store/"
    try:
        for slide in slides:
            t.color_theme(slide.get("theme"))
            scenes[slide["shot"]](t)
    finally:
        t.prefix = ""
        t.color_theme()


@scene("home_library")
def home_library(t):
    t.home("Library")
    t.shot("home_library")


@scene("home_recent")
def home_recent(t):
    t.home("Recent")
    t.shot("home_recent")


@scene("home_folders")
def home_folders(t):
    t.home("Folders")
    t.shot("home_folders")


@scene("reader_light")
def reader_light(t):
    t.reader(COVER_PAGE)
    t.shot("reader_light")


@scene("reader_menu")
def reader_menu(t):
    t.reader(CLEAN_PAGE)
    t.open_menu(expanded=True)
    t.shot("reader_menu")


@scene("go_to_page_dialog")
def go_to_page_dialog(t):
    t.reader(CLEAN_PAGE)
    t.menu("Go To Page")
    t.shot("go_to_page_dialog")


@scene("go_to_page_page")
def go_to_page_page(t):
    t.reader(CLEAN_PAGE)
    t.menu("Go To Page")
    t.d.tap(id="button3", settle=3)
    t.shot("go_to_page_page")


@scene("table_of_contents")
def table_of_contents(t):
    t.reader(CLEAN_PAGE)
    t.menu("Table of Contents")
    part = t.d.find(text=CHAPTER_PART)
    toggle = t.d.find(id="toggleButton")
    t.d.tap(toggle.center[0], part.center[1], settle=1.5)
    t.shot("table_of_contents")


@scene("selection_highlight")
def selection_highlight(t):
    t.reader(CHAPTER_PAGE)
    t.select(SELECTION_START, SELECTION_END)
    t.shot("selection_highlight")


@scene("add_note")
def add_note(t):
    t.reader(CHAPTER_PAGE)
    t.select(SELECTION_START, SELECTION_END)
    t.d.tap(id="textSelectionNoteButton", settle=1.5)
    t.shot("add_note")
    t.d.tap(id="button2")
    t.clear_selection()


@scene("quote_share")
def quote_share(t):
    t.reader(CHAPTER_PAGE)
    t.select(SENTENCE_START, SENTENCE_END)
    t.d.tap(id="textSelectionShareButton", settle=2.5)
    t.shot("quote_share")
    t.d.tap(id="button2")


@scene("my_highlights")
def my_highlights(t):
    t.reader(CHAPTER_PAGE)
    t.menu("My Highlights")
    t.shot("my_highlights", settle=1.5)


@scene("my_notes")
def my_notes(t):
    t.reader(CHAPTER_PAGE)
    t.menu("My Notes")
    t.shot("my_notes", settle=1.5)


@scene("my_bookmarks")
def my_bookmarks(t):
    t.reader(CHAPTER_PAGE)
    t.menu("My Bookmarks")
    t.shot("my_bookmarks", settle=1.5)


@scene("navigation_history")
def navigation_history(t):
    t.reader(CLEAN_PAGE)
    for page in (205, 26, CLEAN_PAGE):
        t.goto(page)
    t.menu("Navigation History")
    t.d.tap(id="historyListButton", settle=1.5)
    t.shot("navigation_history")


@scene("search_snack_bar")
def search_snack_bar(t):
    t.reader(CHAPTER_PAGE)
    t.menu("Search")
    t.d.tap(id="editText")
    t.d.type(SEARCH_QUERY)
    t.d.tap(id="button1", settle=2)
    t.d.find(id="searchCounter", timeout=60)
    t.wait_reader()
    t.shot("search_snack_bar")


@scene("reader_dark")
def reader_dark(t):
    saved = t.d.preferences()
    t.night(True)
    try:
        t.reader(TEXT_PAGE)
        t.menu("Dark Mode")
        t.wait_reader()
        t.shot("reader_dark", settle=2)
        t.menu("Light Mode")
    except Exception:
        t.d.write_preferences(saved)
        raise
    finally:
        t.night(False)


@scene("reader_cropped")
def reader_cropped(t):
    t.reader(MARGIN_PAGE)
    t.shot("reader_uncropped")
    t.menu("Hide Margins")
    try:
        t.d.wait_gone(contains="Analyzing margins", timeout=180)
        t.wait_reader()
        t.shot("reader_cropped", settle=2)
    finally:
        t.menu("Show Margins")


@scene("dual_page")
def dual_page(t):
    t.settings("Reading", "Reading Mode", "Dual Page")
    try:
        t.reader(CLEAN_PAGE)
        t.shot("dual_page", settle=2)
    finally:
        t.settings("Reading", "Reading Mode", "Continuous")


@scene("text_mode")
def text_mode(t):
    t.reader(TEXT_PAGE)
    t.menu("Text Mode")
    t.reveal("readerControlsCard")
    t.shot("text_mode")
    t.reveal("backToPdfButton")
    t.d.tap(id="backToPdfButton", settle=1.5)


@scene("reader_fullscreen_buttons")
def reader_fullscreen_buttons(t):
    t.reader(CLEAN_PAGE)
    t.menu("Full Screen")
    if t.d.exists(text="Don't show again"):
        t.d.tap(text="Don't show again", settle=1.2)
    t.reveal("exitFullScreenButton")
    t.shot("reader_fullscreen_buttons", settle=0.3)
    t.reveal("exitFullScreenButton")
    t.d.tap(id="exitFullScreenButton")


@scene("configure_fullscreen_buttons")
def configure_fullscreen_buttons(t):
    t.settings("Customize Controls", "Fullscreen Buttons")
    t.shot("configure_fullscreen_buttons")


@scene("settings")
def settings(t):
    t.settings()
    t.shot("settings")


@scene("translation_settings")
def translation_settings(t):
    t.settings("Translation & Dictionary")
    t.shot("translation_settings")


@scene("history_and_privacy")
def history_and_privacy(t):
    t.settings("History and Privacy")
    t.shot("history_and_privacy")


@scene("backup_and_restore")
def backup_and_restore(t):
    t.settings("Backup and Restore")
    t.shot("backup_and_restore")


@scene("incognito")
def incognito(t):
    t.reader(CLEAN_PAGE)
    t.menu("Incognito")
    try:
        t.dismiss_snackbar()
        t.d.find(id="actionbarIncognitoIcon")
        t.shot("incognito", settle=3)
    finally:
        t.menu("Exit Incognito")


@scene("reading_direction")
def reading_direction(t):
    t.settings("Reading", "Reading Mode", "Horizontal")
    try:
        t.reader(CLEAN_PAGE)
        t.menu("Reading Direction")
        t.shot("reading_direction")
        t.d.tap(id="button2")
    finally:
        t.settings("Reading", "Reading Mode", "Continuous")


@scene("dictionary")
def dictionary(t):
    t.settings("Translation & Dictionary")
    if not any(node.text.startswith("Installed,") for node in t.d.find_all(id="summary")):
        t.tap_scrolling(DICTIONARY_SETTING)
        t.d.tap(id="button1", settle=2)
        t.d.find(contains="Tap to remove", timeout=180)
    t.reader(CHAPTER_PAGE)
    t.d.long_press(*DICTIONARY_WORD)
    t.d.tap(id="textSelectionTranslateButton", settle=2)
    t.d.find(id="dictionaryWordTitle")
    t.shot("dictionary")
    t.d.back()
    t.clear_selection()


@scene("signature")
def signature(t):
    t.reader(CLEAN_PAGE)
    t.menu("Add signature")
    t.d.tap(id="button3")
    t.shot("add_signature")
    t.sign()
    t.shot("signature")
    t.d.tap(id="button1", settle=2)
    t.shot("place_signature")
    t.d.tap(id="discardAnnotationsFab", settle=1.2)
    t.d.tap(text="Discard", settle=1.2)


@scene("fill_form")
def fill_form(t):
    t.reader(file=FORM_FILE)
    t.d.tap(*FORM_FIELD, settle=1.5)
    t.d.find(id="formFieldInput")
    t.d.type(FORM_VALUE)
    t.shot("fill_form")
    t.d.tap(id="button2")


@scene("home_menu")
def home_menu(t):
    t.home("Library")
    t.d.tap(id="homeMenuOption", settle=1.5)
    t.shot("home_menu")


@scene("about")
def about(t):
    t.home("Library")
    t.d.tap(id="homeMenuOption", settle=1.5)
    t.d.tap(id="aboutRow", settle=2)
    t.shot("about")
    t.d.tap(text="What's New", settle=2)
    t.shot("whats_new")


FIGURE_PAGE = 125
FIGURE_TAP = (672, 1500)
STICKY_NOTE = "Check umask on the shared server before Friday."
KEEP_IMAGE_COLORS = "Keep Image Colors in Dark Pages"
PHOTO_BOOK = "/storage/emulated/0/Documents/Demo/Reading in the Dark.pdf"
RENAME_COVER = 0


def set_boolean(t, key, value):
    lines = [line for line in t.d.preferences().splitlines() if f'name="{key}"' not in line]
    lines.insert(len(lines) - 1, f'    <boolean name="{key}" value="{str(value).lower()}" />')
    t.d.write_preferences("\n".join(lines) + "\n")


def record(t, name, seconds=6):
    device_path = "/data/local/tmp/mjpdf-clip.mp4"
    t.d.shell(f"screenrecord --size 672x1496 --bit-rate 8000000 --time-limit {seconds} {device_path}")
    target = t.raw / f"{name}.mp4"
    target.parent.mkdir(parents=True, exist_ok=True)
    t.d.adb("pull", device_path, str(target))
    t.d.shell(f"rm -f {device_path}")
    return target


@scene("color_theme")
def color_theme(t):
    t.settings("Appearance", "Color Theme")
    t.shot("color_theme", settle=1.2)


@scene("background_around_pages")
def background_around_pages(t):
    t.settings("Appearance", "Background Around Pages")
    t.d.tap(text="Custom color", settle=1.0)
    t.shot("background_around_pages")


@scene("reading_mode")
def reading_mode(t):
    saved = t.d.shell("settings get global animator_duration_scale").strip()
    t.d.shell("settings put global animator_duration_scale 1")
    try:
        t.settings("Reading", "Reading Mode")
        t.shot("reading_mode", settle=1.5)
        clip = record(t, "reading_mode", seconds=8)
    finally:
        if saved in ("", "null"):
            t.d.shell("settings delete global animator_duration_scale")
        else:
            t.d.shell(f"settings put global animator_duration_scale {saved}")
    if t.with_frame:
        import frame
        frame.video(clip, t.out / "reading_mode.mp4")


@scene("reader_menu_short")
def reader_menu_short(t):
    t.reader(CLEAN_PAGE)
    t.open_menu()
    t.shot("reader_menu_short", settle=1.2)


@scene("reader_menu_actions")
def reader_menu_actions(t):
    t.settings("Customize Controls", "Reader Menu Actions")
    t.shot("reader_menu_actions", settle=1.2)


@scene("sticky_note")
def sticky_note(t):
    t.reader(CHAPTER_PAGE)
    t.menu("Add note")
    t.d.tap(id="noteEditor")
    t.d.type(STICKY_NOTE)
    t.d.tap(id="button1", settle=1.5)
    t.d.wait_gone(id="snackbar_text", timeout=15)
    t.shot("sticky_note", settle=0.5)
    t.d.tap(id="textSelectionNoteButton", settle=1.5)
    t.shot("sticky_note_open")
    t.d.tap(id="button2", settle=1.0)
    t.d.tap(id="discardAnnotationsFab", settle=1.2)
    t.d.tap(text="Discard", settle=1.2)


@scene("underline")
def underline(t):
    t.reader(CHAPTER_PAGE)
    t.select(SELECTION_START, SELECTION_END)
    if not t.d.exists(desc="Underline Blue"):
        t.d.tap(id="textSelectionStyleButton", settle=1.0)
    t.shot("underline_card")
    t.d.tap(desc="Underline Blue", settle=1.2)
    t.clear_selection()
    t.shot("underline", settle=1.0)
    t.d.tap(id="discardAnnotationsFab", settle=1.2)
    t.d.tap(text="Discard", settle=1.2)


@scene("highlight_colors")
def highlight_colors(t):
    t.settings("Highlighting", "Highlight Colors")
    t.shot("highlight_colors", settle=1.2)
    t.d.tap(text="Add custom color", settle=1.5)
    t.shot("custom_highlight_color")
    t.d.back(settle=1.0)


@scene("sort_filter")
def sort_filter(t):
    t.home("Library")
    t.d.tap(id="homeMenuOption", settle=1.5)
    t.d.tap(id="sortDropdown", settle=1.2)
    t.shot("sort_by")
    t.d.tap(text="Progress", settle=1.2)
    t.d.tap(id="libraryFilterDropdown", settle=1.2)
    t.shot("filter_by")
    t.d.tap(text="None", index=1, settle=1.2)
    t.d.tap(text="List View", settle=1.2)
    t.d.back(settle=1.5)
    t.shot("library_by_progress")
    t.d.tap(id="homeMenuOption", settle=1.5)
    t.d.tap(text="Grid View", settle=1.0)
    t.d.tap(id="sortDropdown", settle=1.2)
    t.d.tap(*t.d.find_all(text="Name")[-1].center, settle=1.2)
    t.d.back(settle=1.0)


@scene("library_options")
def library_options(t):
    t.home("Library")
    t.d.tap(id="optionsButton", index=RENAME_COVER, settle=1.5)
    t.shot("library_options")
    t.d.tap(text="Rename", settle=1.5)
    t.shot("rename")
    t.d.tap(id="button2", settle=1.0)


@scene("text_mode_images")
def text_mode_images(t):
    t.reader(FIGURE_PAGE)
    t.menu("Text Mode")
    t.d.wait(2.5)
    t.d.swipe(t.d.width / 2, t.d.height * 0.6, t.d.width / 2, t.d.height * 0.2, ms=1200, settle=2.0)
    t.shot("text_mode_images")
    t.d.tap(*FIGURE_TAP, settle=2.0)
    if t.d.exists(id="figureZoomView"):
        t.shot("text_mode_figure")
        t.d.back(settle=1.5)


@scene("dark_photos")
def dark_photos(t):
    t.reader(file=PHOTO_BOOK)
    t.menu("Dark Mode")
    t.wait_reader()
    t.shot("dark_photos_on", settle=2)
    t.settings("Appearance", KEEP_IMAGE_COLORS)
    try:
        t.reader(file=PHOTO_BOOK)
        t.shot("dark_photos_off", settle=2)
    finally:
        t.settings("Appearance", KEEP_IMAGE_COLORS)
        t.reader(file=PHOTO_BOOK)
        t.menu("Light Mode")


@scene("file_properties")
def file_properties(t):
    t.reader(CLEAN_PAGE)
    t.menu("File Properties")
    t.shot("file_properties", settle=1.2)


@scene("web_search_engine")
def web_search_engine(t):
    t.settings("Text and Search", "Web Search Engine")
    t.shot("web_search_engine", settle=1.2)


@scene("translation_app")
def translation_app(t):
    t.settings("Translation & Dictionary", "Translation app")
    t.shot("translation_app", settle=1.2)
