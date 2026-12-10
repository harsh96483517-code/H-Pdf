import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import bump, checks, project  # noqa: E402
from releasing.project import Version  # noqa: E402

GRADLE = """android {
    defaultConfig {
        versionCode 58
        versionName "3.1.0"
    }
}
output.versionCode.set(offset * 1000 + android.defaultConfig.versionCode)
"""

README = """[![Version](https://img.shields.io/badge/Version-3.2.0-2ea44f.svg)](change_log.md)
## What's new in 3.2
"""

CHANGELOG = """* 3.2.0
  * Dynamic colors are the default.
* 3.1.0
  * A correctness release.
"""


def write(path: Path, text: str) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    return path


class VersionTest(unittest.TestCase):
    def test_reads_and_writes_the_version(self):
        version = project.read_version(GRADLE)
        self.assertEqual(version, Version("3.1.0", 58))
        written = project.write_version(GRADLE, Version("3.2.0", 59))
        self.assertEqual(project.read_version(written), Version("3.2.0", 59))
        self.assertIn(project.FDROID_SED_TARGET, written)

    def test_bump_takes_the_next_code_and_refuses_an_older_name(self):
        self.assertEqual(bump.bumped(Version("3.1.0", 58), "3.2.0"), Version("3.2.0", 59))
        with self.assertRaises(ValueError):
            bump.bumped(Version("3.1.0", 58), "3.1.0")
        with self.assertRaises(ValueError):
            bump.bumped(Version("3.1.0", 58), "3.2")

    def test_store_codes_cover_gradle_abis_and_fdroid(self):
        self.assertEqual(project.store_version_codes(59),
                         [59, 1059, 2059, 3059, 4059, 5901, 5902, 5903, 5904])

    def test_changelog_heading_is_added_once(self):
        self.assertEqual(bump.changelog_with_heading(CHANGELOG, "3.2.0"), CHANGELOG)
        self.assertTrue(bump.changelog_with_heading(CHANGELOG, "3.3.0").startswith("* 3.3.0\n* 3.2.0"))


class VersionChecksTest(unittest.TestCase):
    def test_consistent_content_passes(self):
        gradle = project.write_version(GRADLE, Version("3.2.0", 59))
        self.assertEqual(checks.check_versions(Version("3.2.0", 59), gradle, CHANGELOG, README), [])
        self.assertEqual(checks.check_changelog_entry(Version("3.2.0", 59), CHANGELOG), [])

    def test_stale_readme_and_changelog_fail(self):
        problems = checks.check_versions(Version("3.3.0", 60), GRADLE, CHANGELOG, README)
        self.assertEqual(len(problems), 3)

    def test_lost_fdroid_sed_target_fails(self):
        gradle = GRADLE.replace(project.FDROID_SED_TARGET, "offset * 1000 + versionCode")
        problems = checks.check_versions(Version("3.2.0", 59), gradle, CHANGELOG, README)
        self.assertTrue(any("F-Droid" in problem for problem in problems))

    def test_empty_changelog_entry_fails(self):
        self.assertEqual(len(checks.check_changelog_entry(Version("3.2.0", 59), "* 3.2.0\n* 3.1.0\n  * x\n")), 1)


class StoreNotesTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.fastlane = Path(directory.name) / "fastlane" / "metadata" / "android"
        self.version = Version("3.2.0", 59)

    def notes(self, locale: str, code: int, text: str) -> Path:
        return write(self.fastlane / locale / "changelogs" / f"{code}.txt", text)

    def test_missing_notes_fail(self):
        (self.fastlane / "en-US").mkdir(parents=True)
        self.assertEqual(len(checks.check_store_notes(self.version, self.fastlane)), 1)

    def test_every_store_code_needs_the_same_notes(self):
        for code in project.store_version_codes(59):
            self.notes("en-US", code, "New colors")
        self.assertEqual(checks.check_store_notes(self.version, self.fastlane), [])
        self.notes("en-US", 5902, "Old colors")
        self.assertEqual(len(checks.check_store_notes(self.version, self.fastlane)), 1)

    def test_long_notes_fail(self):
        for code in project.store_version_codes(59):
            self.notes("ar", code, "x" * 501)
            self.notes("en-US", code, "ok")
        problems = checks.check_store_notes(self.version, self.fastlane)
        self.assertEqual(len(problems), 1)
        self.assertIn("501", problems[0])


class StringsTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.res = Path(directory.name) / "res"
        write(self.res / "values" / "strings.xml", """<resources xmlns:tools="http://schemas.android.com/tools">
    <string name="app" translatable="false">MJ PDF</string>
    <string name="pages">%1$d of %2$d pages</string>
    <string name="percent">100%% done</string>
    <string name="beta" tools:ignore="MissingTranslation">Beta</string>
    <plurals name="books"><item quantity="one">One book</item><item quantity="other">%d books</item></plurals>
</resources>""")

    def translation(self, body: str) -> None:
        write(self.res / "values-ar" / "strings.xml", f"<resources>{body}</resources>")

    def test_complete_translation_passes(self):
        self.translation('<string name="pages">%2$d من %1$d صفحة</string><string name="percent">100%% تم</string>'
                         '<plurals name="books"><item quantity="other">%d كتب</item></plurals>')
        self.assertEqual(checks.check_strings(self.res), [])

    def test_missing_strings_pass(self):
        self.translation('<string name="pages">%2$d من %1$d صفحة</string>')
        self.assertEqual(checks.check_strings(self.res), [])

    def test_extra_and_untranslatable_strings_fail(self):
        self.translation('<string name="pages">%1$d of %2$d</string><string name="app">MJ</string>'
                         '<string name="gone">x</string>')
        problems = checks.check_strings(self.res)
        self.assertEqual(sorted(problems), sorted([
            "ar translates string/app, which is marked not translatable",
            "ar has string/gone, which English no longer has",
        ]))

    def test_changed_placeholders_fail(self):
        self.translation('<string name="pages">%1$s of %2$d</string><string name="percent">100%% done</string>'
                         '<plurals name="books"><item quantity="other">%d</item></plurals>')
        self.assertEqual(checks.check_strings(self.res), ["ar string/pages has placeholders that differ from English"])

    def test_broken_xml_fails(self):
        self.translation('<string name="pages">')
        self.assertEqual(len(checks.check_strings(self.res)), 1)


class WhatsNewTest(unittest.TestCase):
    OLD = '<resources><string name="whats_new_home_title">Old</string></resources>'
    LINKED = 'const val CURRENT_RELEASE_URL = "https://mudlej.com/projects/mj-pdf/supplements/v3.2.0-release/"'

    def problems(self, name: str, current: str, activity: str = LINKED) -> list[str]:
        with tempfile.TemporaryDirectory() as directory:
            res = Path(directory) / "res"
            write(res / "values" / "strings.xml", current)
            return checks.check_whats_new(Version(name, 59), "V3.1.0", res, lambda path: self.OLD, activity)

    def test_unchanged_strings_since_the_last_tag_fail_a_minor_release(self):
        problems = self.problems("3.2.0", self.OLD)
        self.assertEqual(len(problems), 1)
        self.assertIn("unchanged since V3.1.0", problems[0])

    def test_changed_strings_pass(self):
        self.assertEqual(self.problems("3.2.0", self.OLD.replace("Old", "New")), [])

    def test_a_patch_release_needs_its_own_strings_too(self):
        problems = self.problems("3.2.1", self.OLD)
        self.assertEqual(len(problems), 1)
        self.assertIn("unchanged since V3.1.0", problems[0])

    def test_the_release_page_link_must_name_the_feature_release(self):
        problems = self.problems("3.3.0", self.OLD.replace("Old", "New"))
        self.assertEqual(problems, ["WhatsNewActivity.kt does not link the v3.3.0-release page"])

    def test_the_page_named_only_outside_the_release_url_fails(self):
        activity = self.LINKED + '\nval note = "v3.3.0-release"'
        problems = self.problems("3.3.0", self.OLD.replace("Old", "New"), activity)
        self.assertEqual(problems, ["WhatsNewActivity.kt does not link the v3.3.0-release page"])


if __name__ == "__main__":
    unittest.main()
