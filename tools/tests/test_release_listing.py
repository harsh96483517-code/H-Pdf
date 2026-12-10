import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import project, publish, screenshots  # noqa: E402


class ListingEdit:
    def __init__(self, uploaded: dict[str, list[str]]):
        self.uploaded = uploaded
        self.replaced = []
        self.committed = False

    def __enter__(self):
        return self

    def __exit__(self, *exception):
        pass

    def listing(self, language):
        return None

    def images(self, language, kind):
        return [{"sha256": value} for value in self.uploaded.get(kind, [])]

    def replace_images(self, language, kind, paths):
        self.replaced.append((language, kind, [path.name for path in paths]))

    def commit(self):
        self.committed = True


class ListingTest(unittest.TestCase):
    def fastlane(self, root: Path) -> Path:
        images = root / "en-US" / "images"
        (images / "phoneScreenshots").mkdir(parents=True)
        (images / "phoneScreenshots" / "01.png").write_bytes(b"one")
        (images / "feature_graphic.png").write_bytes(b"graphic")
        return root

    def run_listing(self, uploaded, apply):
        edit = ListingEdit(uploaded)
        with tempfile.TemporaryDirectory() as folder:
            fastlane = self.fastlane(Path(folder))
            sums = {"one": screenshots.sha256(fastlane / "en-US/images/phoneScreenshots/01.png"),
                    "graphic": screenshots.sha256(fastlane / "en-US/images/feature_graphic.png")}
            uploaded.update({kind: [sums[value] for value in values] for kind, values in uploaded.items()})
            with (
                mock.patch.object(project, "FASTLANE", fastlane),
                mock.patch.object(publish, "store_listings", return_value=[]),
                mock.patch("releasing.play.session", return_value=mock.Mock()),
                mock.patch("releasing.play.Edit", return_value=edit),
            ):
                lines = publish.update_store_listing(Path("key"), apply)
        return edit, lines

    def test_a_changed_feature_graphic_is_replaced_and_committed(self):
        edit, lines = self.run_listing({"phoneScreenshots": ["one"]}, apply=True)
        self.assertEqual(edit.replaced, [("en-US", "featureGraphic", ["feature_graphic.png"])])
        self.assertTrue(edit.committed)
        self.assertIn("replaced the en-US feature graphic with feature_graphic.png", lines)

    def test_a_dry_run_changes_nothing(self):
        edit, lines = self.run_listing({"phoneScreenshots": ["one"]}, apply=False)
        self.assertEqual(edit.replaced, [])
        self.assertFalse(edit.committed)
        self.assertIn("would replace the en-US feature graphic with feature_graphic.png", lines)

    def test_a_matching_listing_commits_nothing(self):
        edit, lines = self.run_listing({"phoneScreenshots": ["one"], "featureGraphic": ["graphic"]}, apply=True)
        self.assertEqual(edit.replaced, [])
        self.assertFalse(edit.committed)
        self.assertEqual(lines, ["the Play store listing already matches fastlane/metadata, nothing to change"])


if __name__ == "__main__":
    unittest.main()
