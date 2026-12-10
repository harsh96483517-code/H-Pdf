import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import project, publish  # noqa: E402
from releasing.project import Version  # noqa: E402

VERSION = Version("3.2.0", 59)
HEAD = "a" * 40


class FakeEdit:
    def __init__(self, order: list[str], released: bool = False):
        self.order = order
        self.released = released

    def __enter__(self):
        return self

    def __exit__(self, *exception):
        self.order.append("edit closed")

    def track(self, name):
        releases = [{"name": "MJ PDF v3.2.0 (59)", "status": "inProgress", "versionCodes": ["59"]}] if self.released else []
        return {"track": name, "releases": releases}

    def commit(self):
        self.order.append("commit")


class PublishTest(unittest.TestCase):
    def run_publish(self, edit: FakeEdit, prepare=None, preconditions=(), recorded=False):
        order = edit.order
        record = mock.Mock()
        record.is_file.return_value = recorded
        with (
            mock.patch.object(publish, "rollout_record", return_value=record),
            mock.patch.object(publish, "play_release_exists", side_effect=lambda e, v, b: e.released),
            mock.patch.object(project, "current_version", return_value=VERSION),
            mock.patch.object(publish, "preconditions", return_value=list(preconditions)),
            mock.patch.object(publish, "write_release_notes", return_value=Path("notes.md")),
            mock.patch.object(publish, "prepare_play",
                              side_effect=prepare or (lambda *a: order.append("prepare") or [])),
            mock.patch.object(publish, "tag_and_push", side_effect=lambda v: order.append("tag") or []),
            mock.patch.object(publish, "create_gitlab_release",
                              side_effect=lambda *a: order.append("gitlab") or []),
            mock.patch.object(publish, "record_rollout_start", side_effect=lambda *a: order.append("record")),
            mock.patch("releasing.play.session", return_value=mock.Mock()),
            mock.patch("releasing.play.Edit", return_value=edit),
        ):
            return publish.publish(Path("signed"), Path("key.enc"), 0.2, None)

    def test_failed_preconditions_publish_nothing(self):
        order = []
        with self.assertRaises(RuntimeError):
            self.run_publish(FakeEdit(order), preconditions=["the working tree has changes"])
        self.assertEqual(order, [])

    def test_play_checks_everything_before_the_tag_and_commits_last(self):
        order = []
        self.run_publish(FakeEdit(order))
        self.assertEqual(order, ["prepare", "tag", "gitlab", "commit", "record", "edit closed"])

    def test_a_play_rejection_tags_nothing_and_commits_nothing(self):
        order = []

        def reject(*arguments):
            raise RuntimeError("Play rejected the bundle")

        with self.assertRaises(RuntimeError):
            self.run_publish(FakeEdit(order), prepare=reject)
        self.assertEqual(order, ["edit closed"])

    def test_a_resumed_publish_skips_play_once_the_release_is_there(self):
        order = []
        done = self.run_publish(FakeEdit(order, released=True), recorded=True)
        self.assertEqual(order, ["tag", "gitlab", "edit closed"])
        self.assertTrue(any("already has" in line for line in done))

    def test_a_live_release_without_a_rollout_record_restarts_the_wait(self):
        order = []
        done = self.run_publish(FakeEdit(order, released=True), recorded=False)
        self.assertEqual(order, ["tag", "gitlab", "record", "edit closed"])
        self.assertTrue(any("3 day wait starts now" in line for line in done))


class StoreTextTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.fastlane = Path(directory.name)

    def write(self, relative: str, text: str) -> None:
        path = self.fastlane / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")

    def listing(self, language: str, title: str = "MJ PDF") -> None:
        self.write(f"{language}/title.txt", title)
        self.write(f"{language}/short_description.txt", "A PDF reader")
        self.write(f"{language}/full_description.txt", "Reads PDFs")

    def test_valid_listings_and_notes_pass_and_are_collected(self):
        self.listing("en-US")
        self.listing("ar")
        self.write("en-US/changelogs/59.txt", " New colors \n")
        self.write("de-DE/changelogs/59.txt", "Neue Farben")
        self.assertEqual(publish.store_text_problems(VERSION, self.fastlane), [])
        self.assertEqual(publish.store_notes(VERSION, self.fastlane), {"de-DE": "Neue Farben", "en-US": "New colors"})
        self.assertEqual([listing.language for listing in publish.store_listings(self.fastlane)], ["ar", "en-US"])

    def test_bad_language_partial_listing_long_title_and_no_english_notes_fail(self):
        self.write("it/short_description.txt", "Un lettore PDF")
        self.listing("fr-FR", title="x" * 31)
        problems = publish.store_text_problems(VERSION, self.fastlane)
        self.assertEqual(len(problems), 4, problems)
        self.assertTrue(any("it is not a Play language code" in problem for problem in problems))

    def git(self, local_tag: str):
        def run(*arguments, check=True):
            if arguments[:2] == ("rev-parse", "HEAD"):
                return HEAD
            if arguments[:3] == ("rev-parse", "--verify", "--quiet"):
                return local_tag
            return ""
        return run

    def test_a_published_tag_elsewhere_is_never_moved(self):
        with (
            mock.patch.object(project, "git", side_effect=self.git(HEAD)) as git,
            mock.patch.object(publish, "remote_commit", return_value="b" * 40),
        ):
            with self.assertRaises(RuntimeError):
                publish.tag_and_push(VERSION)
        self.assertFalse(any("push" in call.args for call in git.call_args_list))

    def test_a_local_tag_elsewhere_stops_before_pushing(self):
        with (
            mock.patch.object(project, "git", side_effect=self.git("c" * 40)),
            mock.patch.object(publish, "remote_commit") as remote_commit,
        ):
            with self.assertRaises(RuntimeError):
                publish.tag_and_push(VERSION)
        remote_commit.assert_not_called()

    def test_a_finished_tag_is_skipped_on_resume(self):
        with (
            mock.patch.object(project, "git", side_effect=self.git(HEAD)) as git,
            mock.patch.object(publish, "remote_commit", return_value=HEAD),
        ):
            self.assertEqual(publish.tag_and_push(VERSION), [])
        self.assertFalse(any("push" in call.args or "tag" == call.args[0] for call in git.call_args_list))

    def test_asset_labels_match_the_last_release(self):
        assets = publish.asset_arguments(VERSION, Path("/signed"))
        self.assertIn("/signed/mj-pdf-arm64.apk#MJ PDF v3.2.0 APK (ARM 64, supports 99% of phones)#package", assets)
        self.assertEqual(len(assets), 5)




class GlabProblemsTest(unittest.TestCase):
    def test_a_missing_glab_is_a_problem(self):
        with mock.patch.object(publish.shutil, "which", return_value=None):
            self.assertEqual(len(publish.glab_problems()), 1)
            self.assertIn("not installed", publish.glab_problems()[0])

    def test_a_logged_out_glab_is_a_problem(self):
        with (
            mock.patch.object(publish.shutil, "which", return_value="/usr/local/bin/glab"),
            mock.patch.object(publish.subprocess, "run", return_value=mock.Mock(returncode=1)),
        ):
            self.assertIn("not logged in", publish.glab_problems()[0])

    def test_a_logged_in_glab_is_no_problem(self):
        with (
            mock.patch.object(publish.shutil, "which", return_value="/usr/local/bin/glab"),
            mock.patch.object(publish.subprocess, "run", return_value=mock.Mock(returncode=0)) as run,
        ):
            self.assertEqual(publish.glab_problems(), [])
        self.assertEqual(run.call_args.args[0], ["glab", "auth", "status", "--hostname", "gitlab.com"])


if __name__ == "__main__":
    unittest.main()
