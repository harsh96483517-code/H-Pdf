import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import fdroid, issues, project  # noqa: E402
from releasing.issues import Issue  # noqa: E402


class IssuePlanTest(unittest.TestCase):
    def test_shipped_issues_move_to_done_and_open_ones_close(self):
        planned = [Issue(5, "Crash", open=True, shipped=True), Issue(3, "Theme", open=False, shipped=True)]
        actions, notes = issues.plan(planned, {3: "item-3", 5: "item-5"})
        self.assertEqual(actions, ["move #3 to Done on the board", "move #5 to Done on the board",
                                   "close #5: Crash"])
        self.assertEqual(notes, [])

    def test_unshipped_open_issues_and_issues_off_the_board_are_reported_not_touched(self):
        planned = [Issue(87, "Weblate", open=True, shipped=False), Issue(9, "Old", open=False, shipped=True)]
        actions, notes = issues.plan(planned, {})
        self.assertEqual(actions, [])
        self.assertEqual(len(notes), 2)
        self.assertTrue(any("#87 is open" in note for note in notes))


class FdroidRecipeTest(unittest.TestCase):
    def test_version_codes_follow_the_recipe(self):
        self.assertEqual(fdroid.fdroid_version_code(59), 5902)
        self.assertEqual(fdroid.fdroid_version_code(58, "x86_64"), 5804)

    def test_the_recipe_edit_replaces_the_per_abi_formula_once(self):
        with tempfile.TemporaryDirectory() as directory:
            gradle = Path(directory) / "build.gradle"
            gradle.write_text(f"output.versionCode.set({project.FDROID_SED_TARGET})\n")
            fdroid.apply_recipe_edit(gradle, 59)
            self.assertEqual(gradle.read_text(), "output.versionCode.set(5902)\n")
            with self.assertRaises(RuntimeError):
                fdroid.apply_recipe_edit(gradle, 59)


if __name__ == "__main__":
    unittest.main()
