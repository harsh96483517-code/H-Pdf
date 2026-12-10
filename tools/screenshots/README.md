# Screenshots

Two sets. The first is every app screen inside the phone frame as WebP. The second puts some of them under a headline for the store listings.

Needs Python 3.11 or newer and Pillow (`pip install pillow`).

```bash
just generate-test-pdfs                                   # once, for the form used by fill_form
just screenshots-library ~/covers ~/books                 # demo books, one per cover image
just screenshots emulator-5566 --library ~/books          # every screen, into assets/screenshots/
just screenshots emulator-5566 --keep-state --only about  # one scene again, app data untouched
just screenshots-store                                    # store images, into fastlane/metadata/android/en-US/images/phoneScreenshots/
python3 tools/screenshots/tour.py --list                  # scene names
```

## Screens

- `pip install uiautomator2` first. Each screen read then takes 0.1 s instead of 2 s, and a full run about a fifth of the time.

- Any emulator works. The run sets the display to 1344x2992, the size of the frame opening, and puts it back after.
- `--library` is a folder of PDFs for the Library tab. File names are the titles shown. Without it only the bundled book is there.
- `--form` replaces the form PDF, `--out` the output folder, `--no-frame` writes the bare screen.
- `--color-theme` sets the app Color Theme for every screen, `MJ PDF` by default, so the shots do not follow the emulator wallpaper. The store slides keep their own.
- A run without `--keep-state` clears the app data and replaces `/sdcard/Books` on the emulator.
- `--pace` multiplies every fixed wait. Raise it when a screen is taken before it settles.
- The `dictionary` scene downloads the offline dictionary, so the emulator needs a connection.
- The status bar clock and gesture navigation are set for the run and put back after it.

## Demo books

- `just screenshots-library <covers> <out>` writes `Title.pdf` for each `Title.jpg`, the cover as page 1 and filler pages after it.
- A `Title.pdf` beside the image keeps its own pages and gets the cover as page 1. This needs `pypdf`.
- Name one book `The Linux Command Line`, the reader scenes open it. Its PDF is `testing/fixtures/assets/TLCL-25.12A.pdf`.
- Cover images are not in the repo. Keep them outside it.
- `--photo-page <pdf>` also writes a one page PDF with text and a photo, `--photo <image>` picks the photo. Pass it to `tour.py --photo-page` for the `dark_photos` scene.

## Store images

- The `store` scene retakes each slide's screen in that slide's app Color Theme, into `assets/screenshots/store/`.
- `just screenshots-store` puts each one under its headline on a background in the same colours, into `fastlane/metadata/android/en-US/images/phoneScreenshots/`, where Play and F-Droid read them. A full run deletes the other PNG files in that folder.
- `store.toml` has one `[[slide]]` per image: screen, Color Theme, background, text colours, title and subtitle.
- `contrast` and `saturation` at the top of `store.toml` brighten the phone screens, `1` keeps the app colours exact.
- Output is 1440x2560 PNG without transparency, numbered in slide order. Play takes 2 to 8, in file name order.
- `--overview <webp>` also writes all slides as one 4x2 picture.
- `--captions store.ar.toml --fonts <folder>` writes the slides with Arabic titles. The fonts are the Tajawal files in mudlej.com's `node_modules/@fontsource/tajawal/files`.

## Before and after

- `compare.py --before <dir> --after <dir> --labels v3.1.0 v3.2.0 --pair 1-library.png:Library ...` puts matching raw screenshots side by side in frames, three pairs per row.

## Test suite video

- `desktop_video.py --recordings <dir> --device-art <dir> --out test-suite.mp4` puts ten `screenrecord` clips, named `<serial>.mp4`, into their Pixel frames on a wallpaper, at double speed. `--still` writes only the layout.
- The frames are Android Studio's device art (Apache 2.0), `artwork/resources/device-art-resources` in `platform/tools/adt/idea`. The serials, models and Android versions are in `DEVICES`.

## Changing a screenshot

- `scenes.py` has one function per screenshot. The constants at the top are the book, pages and tap positions.
- A new screenshot is a new `@scene("name")` function ending in `t.shot("name")`.
- A failed step leaves `FAILED-<name>.png` and `.txt` in `reports/screenshots/raw/` and the run carries on.
- `frame.png` is the phone frame. `frame.py` holds the position of its screen opening.
