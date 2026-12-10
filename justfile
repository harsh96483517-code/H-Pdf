set shell := ["bash", "-euo", "pipefail", "-c"]

root := justfile_directory()
just := quote(just_executable()) + " --justfile " + quote(justfile())
gradlew := quote(root / "gradlew") + " -p " + quote(root)

# Any time: prints this list, the same as running just with no recipe.
default:
    @{{ just }} --list --unsorted

# ------------------------------------------------------------------- setup --

# Once after cloning: checks the build tools, then makes any missing test PDFs and native libraries.
setup:
    @python3 {{ quote(root / "tools/check-environment.py") }}
    @{{ just }} _require-native >/dev/null 2>&1 || {{ just }} build-native
    @[ -f {{ quote(root / "testing/fixtures/out/MANIFEST.json") }} ] || { python3 {{ quote(root / "tools/check-environment.py") }} --require-test-pdf-tools >/dev/null || { echo "The app can be built now. The test PDFs for the end to end tests need more tools, run python3 tools/check-environment.py --require-test-pdf-tools to list them." >&2; exit 1; }; {{ just }} generate-test-pdfs; }

# ------------------------------------------------------------ native build --

# After cloning or a PDFium patch change: builds PDFium and the native libraries, all ABIs or one, slow.
build-native abi="all":
    @python3 {{ quote(root / "build_dependencies.py") }} --abi {{ quote(abi) }}

# After editing the JNI sources: rebuilds only the JNI bridge on the native libraries already built.
build-jni:
    @python3 {{ quote(root / "build_dependencies.py") }} --native-only

# Before a native build: shows the NDK, PDFium revision, patches and steps it would use, changes nothing.
preview-native-build:
    @python3 {{ quote(root / "build_dependencies.py") }} --dry-run

# --------------------------------------------------------------- app build --

# To try the app on a device: builds the debug APK into app/build/outputs/apk/debug/.
build-debug: _require-native
    @{{ gradlew }} :app:assembleDebug

# For a release: builds the unsigned APKs and the Play bundle into app/build/release-staging/ with their R8 mappings and native debug symbols, checked against every native library.
build-release: _require-native-all
    @python3 {{ quote(root / "tools/release.py") }} build

# ----------------------------------------------------------------- release --

# To start a release: sets the version, the next version code, the changelog heading and an empty store notes file.
release-bump version:
    @python3 {{ quote(root / "tools/release.py") }} bump {{ quote(version) }}

# After writing the store notes: copies them to every version code Play, F-Droid and IzzyOnDroid read.
release-sync-notes:
    @python3 {{ quote(root / "tools/release.py") }} sync-notes

# Before a release build: fails when the version, changelog, README, store notes, translations or What's New disagree.
release-check:
    @python3 {{ quote(root / "tools/release.py") }} check

# Before signing: every release stage in order on the given emulators, stops at the first failure and fixes nothing.
release-gate *serials: _require-native-all
    @python3 {{ quote(root / "tools/release.py") }} gate {{ prepend("--serial ", serials) }}

# After sign-release: fails unless the signed APKs and bundle carry the release certificate, their version codes and matching symbols, then archives them in work/releases/.
release-verify:
    @python3 {{ quote(root / "tools/release.py") }} verify

# After release-verify, on the owner's go: tags, pushes the tag, creates the GitLab release and starts the Play rollout.
release-publish:
    @python3 {{ quote(root / "tools/release.py") }} publish

# Any time: updates the Play store texts, screenshots and feature graphic without a new release, a dry run without --apply.
release-listing *flags:
    @python3 {{ quote(root / "tools/release.py") }} listing {{ flags }}

# Daily after publishing: holds the Play rollout or, after 3 clean days, rolls out to everyone.
release-rollout *flags:
    @python3 {{ quote(root / "tools/release.py") }} rollout {{ flags }}

# After publishing: moves the milestone's shipped issues to Done on the board and closes them, a dry run without --apply.
release-issues *flags:
    @python3 {{ quote(root / "tools/release.py") }} issues {{ flags }}

# Any time: the version live on the GitLab release, mudlej.com, F-Droid and IzzyOnDroid; --play adds the Play tracks.
release-status *flags:
    @python3 {{ quote(root / "tools/release.py") }} status {{ flags }}

# Once, in your own terminal: encrypts the downloaded Play key with a passphrase and deletes the plain file.
[no-cd]
play-key-protect json:
    @python3 {{ quote(root / "tools/release.py") }} play-key-protect {{ quote(json) }}

# After the Play service account is set up: shows the Play tracks, uploads and listing languages, changes nothing.
[no-cd]
play-probe key="":
    @python3 {{ quote(root / "tools/release.py") }} play-probe {{ if key == "" { "" } else { "--play-key " + quote(key) } }}

# After build-release: signs the staged APKs and bundle into signed/ with your keystore and copies the mappings and native debug symbols there, asks for its password once.
[no-cd]
sign-release keystore:
    @python3 {{ quote(root / "tools/sign-release.py") }} --keystore {{ quote(keystore) }}

# Before publishing: builds the release APK and fails if any debug only test hook is left in it.
release-guard: _require-native-all
    @{{ quote(root / "testing/runner/release-guard.sh") }}

# ------------------------------------------------ tests without an emulator --

# While coding: JVM unit tests in seconds, all or one module (app, viewer, pdfium), optional filter.
unit-tests module="" filter="":
    @python3 {{ quote(root / "tools/unit-tests.py") }} {{ quote(module) }} {{ quote(filter) }}

# Before a commit: unit tests, end to end test compile, build script, tool and runner tests, no emulator.
check: unit-tests
    @{{ gradlew }} :app:compileDebugAndroidTestKotlin
    @cd {{ quote(root) }} && python3 -m unittest discover -s build_dependencies/tests
    @cd {{ quote(root) }} && python3 -m unittest discover -s tools/tests
    @cd {{ quote(root / "testing/runner") }} && python3 -m unittest discover -s tests

# ---------------------------------------------------------- end to end tests --

# Before the first end to end run or after a fixture change: writes the test PDFs to testing/fixtures/out/.
generate-test-pdfs:
    @python3 {{ quote(root / "testing/fixtures/generate.py") }}

# To check one test class or Class#method on one emulator, for example after fixing a test.
e2e-test serial class: _require-native
    @python3 {{ quote(root / "testing/runner/run.py") }} --serial {{ quote(serial) }} --class {{ quote(class) }}

# To replay one scenario that kills or restarts the app, such as ABOUT-16, on one emulator.
e2e-restart-scenario serial id: _require-native
    @python3 {{ quote(root / "testing/runner/run.py") }} --serial {{ quote(serial) }} --phase-scenario {{ quote(id) }}

# Before a release: the whole end to end suite on the given emulators, default testing/runner/fleet.local.txt.
e2e-full *serials: _require-native
    @python3 {{ quote(root / "testing/runner/fleet.py") }} --full {{ prepend("--serial ", serials) }}

# After a change that may slow the app: times lists, handle drags, the selection card, highlighted pages, the menu and Text Mode on two APKs, one emulator.
perf-compare old new serial:
    @python3 {{ quote(root / "testing/runner/perf-compare.py") }} --old {{ quote(old) }} --new {{ quote(new) }} --serial {{ quote(serial) }}

# After adding a language and its names to LANGUAGES in tools/translation-languages.py: redraws the README languages card in assets/translations/.
translation-languages:
    @python3 {{ quote(root / "tools/translation-languages.py") }}

# ---------------------------------------------------------------- screenshots --

# To refresh the screenshots: builds and installs the debug APK on one emulator, writes framed WebP files to assets/screenshots/.
[positional-arguments]
screenshots serial *options: build-debug
    @python3 {{ quote(root / "tools/screenshots/tour.py") }} --serial "$1" --apk {{ quote(root / "app/build/outputs/apk/debug/app-debug.apk") }} "${@:2}"

# To refresh the store listing images: puts the framed screenshots under a headline, writes the PNG files Play and F-Droid show to fastlane/metadata/android/en-US/images/phoneScreenshots/.
[positional-arguments]
screenshots-store *options:
    @python3 {{ quote(root / "tools/screenshots/store.py") }} "$@"

# To build the demo books shown in the screenshots: one PDF per cover image in a folder.
screenshots-library covers out:
    @python3 {{ quote(root / "tools/screenshots/library.py") }} --covers {{ quote(covers) }} --out {{ quote(out) }}

# Stops with a hint to run just build-native when no ABI has its packaged native libraries.
_require-native:
    @bash {{ quote(root / "tools/require-native.sh") }} any

# Stops with a hint to run just build-native when any ABI lacks its packaged native libraries.
_require-native-all:
    @bash {{ quote(root / "tools/require-native.sh") }} all
