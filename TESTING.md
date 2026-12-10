# Testing MJ PDF

MJ PDF is tested end to end on real Android, not mocked. The suite drives the actual app on emulators the way a person does: it taps, scrolls, rotates the screen, kills the process mid-task, swaps files underneath the reader, and then checks what ended up on screen, in the database and on disk.

## End to end tests

**1,721 end to end tests** in 385 classes, covering all 14 areas of the app:

| Area | Tests | Area | Tests |
|---|--:|---|--:|
| History, settings and backup | 229 | Privacy and security | 110 |
| Reader display and gestures | 201 | Reader navigation | 108 |
| Text mode and selection | 178 | App entry and onboarding | 98 |
| Home and library | 171 | Rendering and performance | 70 |
| Annotations and forms | 150 | Document intake | 63 |
| Saving and produced artifacts | 122 | Localization and layout | 59 |
| Reliability and resource use | 110 | Search | 52 |

- **Android 9 to the newest release:** the suite runs on emulators at API 28, 33, 34, 35, 36 and 37, with both GPU and software rendering.
- **Generated fixtures:** 218 fixtures come from scripts, byte for byte identical on every run. They range from malformed, encrypted and hostile files to Arabic text, huge documents and a 100,000-file library. One real book, [The Linux Command Line](https://linuxcommand.org/tlcl.php), anchors the rendering baselines.
- **Pixel checked rendering:** pages are compared against 62 reviewed golden screenshots.
- **Process death and restarts:** 11 multi-process scenarios kill the app mid-task, revoke storage access between runs or force a cold start, and check what survives.
- **A purpose built runner** in Python. It shards the suite across many emulators in parallel, balances them by test duration, and pins screen size, density, locale and time zone. It isolates every test with Android Test Orchestrator and fails a run that leaves files behind in shared storage.

In November 2026, the full suite passed five times in a row on ten emulators, with zero failures.

## Unit tests

**2,019 JVM unit tests** underneath the screens, running in seconds without an emulator: 1,528 for the app, 457 for the viewer library and 34 for the PDFium bindings. They pin the decisions the end to end suite cannot reach one input at a time: page layout and coordinate math, the tile cache and render queue, crop margin detection, the backup codec and import validation, document identity hashing, search snippets, text mode reflow, reader history, settings search and the Arabic text normalization. 57 of them document suspected bugs that await a decision and are skipped until then. See [testing/jvm-tests.md](testing/jvm-tests.md).

## More layers

- 19 macrobenchmarks for startup, scrolling and the library, checked against budgets in every release gate.
- A timing of the last release against the new build on one emulator, also in the release gate: `just perf-compare <old.apk> <new.apk> <serial>`.
- 46 PDFium C++ tests for MJ PDF's own engine patches.
- 512 tests for the runner, the build and the release tooling.

## Running the tests

```sh
python3 testing/fixtures/generate.py
python3 testing/runner/run.py
```

The second command opens an interactive setup for picking emulators and areas. See [testing/runner/README.md](testing/runner/README.md) for running single classes, multi-process scenarios and every option. `just unit-tests` runs the JVM unit tests.
