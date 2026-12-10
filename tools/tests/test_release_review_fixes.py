import json
import sys
import tempfile
import unittest
import zipfile
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import checks, gate, play, publish, rollout, stores, verify  # noqa: E402
from releasing.project import Version  # noqa: E402
from releasing.rollout import Rate  # noqa: E402

VERSION = Version("3.2.0", 59)


def publish_sha256(path: Path) -> str:
    from releasing import build
    return build.sha256(path)


def write(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


class CompositePlaceholderTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.res = Path(directory.name)
        write(self.res / "values" / "strings.xml", """<resources>
    <plurals name="delete"><item quantity="one">Delete this book?</item>
        <item quantity="other">Delete %1$d books?</item></plurals>
    <string-array name="units"><item>%d page</item><item>All</item></string-array>
</resources>""")

    def check(self, body: str) -> list[str]:
        write(self.res / "values-ar" / "strings.xml", f"<resources>{body}</resources>")
        return checks.check_strings(self.res)

    def test_forms_without_or_with_the_english_placeholder_pass(self):
        self.assertEqual(self.check(
            '<plurals name="delete"><item quantity="zero">لا شيء</item><item quantity="few">حذف %1$d كتب؟</item>'
            '</plurals><string-array name="units"><item>%d صفحة</item><item>الكل</item></string-array>'), [])

    def test_a_changed_conversion_in_a_plural_or_array_item_fails(self):
        problems = self.check(
            '<plurals name="delete"><item quantity="many">حذف %1$f كتاب؟</item></plurals>'
            '<string-array name="units"><item>%s صفحة</item><item>الكل</item></string-array>')
        self.assertEqual(len(problems), 2, problems)

    def test_an_array_with_a_different_length_fails(self):
        problems = self.check('<plurals name="delete"><item quantity="other">%1$d</item></plurals>'
                              '<string-array name="units"><item>%d صفحة</item></string-array>')
        self.assertEqual(problems, ["ar string-array/units has 1 items, English has 2"])


class ReleaseOrderTest(unittest.TestCase):
    def test_a_version_older_than_the_newest_tag_fails(self):
        problems = checks.release_order_problems(Version("3.1.5", 59), ["V3.0.0", "V3.1.0", "V3.2.0"], "V3.1.0", False)
        self.assertTrue(any("older than the newest release tag V3.2.0" in problem for problem in problems))

    def test_the_own_tag_is_allowed_only_when_publishing(self):
        tags = ["V3.1.0", "V3.2.0"]
        self.assertEqual(checks.release_order_problems(VERSION, tags, "V3.1.0", True), [])
        self.assertEqual(len(checks.release_order_problems(VERSION, tags, "V3.1.0", False)), 1)


class GateLaunchTest(unittest.TestCase):
    def test_a_stage_that_cannot_start_fails_the_report_and_replaces_an_old_pass(self):
        with tempfile.TemporaryDirectory() as directory:
            report = Path(directory) / "REPORT.md"
            report.write_text("Verdict: PASS\n")
            with (
                mock.patch.object(gate, "report_directory", return_value=Path(directory)),
                mock.patch.object(gate, "stages", return_value=[gate.Stage("missing tool", ["/no/such/tool"])]),
                mock.patch.object(gate.project, "current_version", return_value=VERSION),
                mock.patch.object(gate.project, "git", return_value="a" * 40),
            ):
                passed, path = gate.run(gate.Options([], None, None))
            self.assertFalse(passed)
            self.assertIn("Verdict: FAIL", path.read_text())
            self.assertIn("could not start", (Path(directory) / "01-missing-tool.log").read_text())


class ErrorMessageTest(unittest.TestCase):
    def response(self, body):
        response = mock.Mock()
        response.json.return_value = body
        response.text = json.dumps(body)
        return response

    def test_oauth_and_publisher_error_shapes(self):
        self.assertEqual(play.error_message(self.response({"error": "invalid_grant", "error_description": "Bad"})),
                         "invalid_grant: Bad")
        self.assertEqual(play.error_message(self.response({"error": {"message": "No access"}})), "No access")
        self.assertEqual(play.error_message(self.response(["odd"])), '["odd"]')


class RemoteTagTest(unittest.TestCase):
    def test_an_annotated_tag_resolves_to_its_commit(self):
        output = "t" * 40 + "\trefs/tags/V3.2.0\n" + "c" * 40 + "\trefs/tags/V3.2.0^{}\n"
        self.assertEqual(publish.peeled_commit(output, "refs/tags/V3.2.0"), "c" * 40)
        self.assertEqual(publish.peeled_commit("c" * 40 + "\trefs/tags/V3.2.0\n", "refs/tags/V3.2.0"), "c" * 40)
        self.assertIsNone(publish.peeled_commit("", "refs/tags/V3.2.0"))


class PlayReleaseStateTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.bundle = Path(directory.name) / "mj-pdf.aab"
        self.bundle.write_bytes(b"signed bundle")
        self.ours = [{"versionCode": 59, "sha256": publish_sha256(self.bundle)}]

    def edit(self, *releases, bundles=None):
        edit = mock.Mock()
        edit.track.return_value = {"track": "production", "releases": list(releases)}
        edit.bundles.return_value = self.ours if bundles is None else bundles
        return edit

    def exists(self, edit):
        return publish.play_release_exists(edit, VERSION, self.bundle)

    def test_a_version_code_used_by_another_bundle_stops_publishing(self):
        old = {"name": "MJ PDF v3.1.0 (59)", "status": "completed", "versionCodes": ["59"]}
        with self.assertRaises(RuntimeError) as raised:
            self.exists(self.edit(old, bundles=[{"versionCode": 59, "sha256": "0" * 64}]))
        self.assertIn("bump the version", str(raised.exception))
        with self.assertRaises(RuntimeError):
            self.exists(self.edit(old, bundles=[]))

    def test_live_releases_count_and_drafts_or_other_codes_stop_publishing(self):
        live = {"name": "MJ PDF v3.2.0 (59)", "status": "inProgress", "versionCodes": ["59"]}
        self.assertTrue(self.exists(self.edit(live)))
        self.assertFalse(self.exists(
            self.edit({"name": "MJ PDF v3.1.0 (58)", "status": "completed", "versionCodes": ["58"]})))
        with self.assertRaises(RuntimeError):
            self.exists(self.edit({**live, "status": "draft"}))
        with self.assertRaises(RuntimeError):
            self.exists(self.edit({**live, "versionCodes": ["59", "60"]}))

    def test_publish_rollout_and_halt_find_a_release_renamed_in_play_console(self):
        renamed = {"name": "Spring update", "status": "inProgress", "versionCodes": ["59"], "userFraction": 0.2}
        old = {"name": "MJ PDF v3.1.0 (58)", "status": "completed", "versionCodes": ["58"]}
        edit = self.edit(old, renamed)
        self.assertTrue(self.exists(edit))
        self.assertEqual(rollout.production_release(edit, VERSION)[1], renamed)
        halted = play.track_releases(edit.track.return_value, {**renamed, "status": "halted"})
        self.assertEqual(halted, [old, {**renamed, "status": "halted"}])

    def test_halting_keeps_a_completed_release_that_shares_the_name(self):
        old = {"name": "Production", "status": "completed", "versionCodes": ["58"]}
        staged = {"name": "Production", "status": "inProgress", "versionCodes": ["59"], "userFraction": 0.2}
        halted = play.track_releases({"releases": [old, staged]}, {**staged, "status": "halted"})
        self.assertEqual(halted, [old, {**staged, "status": "halted"}])


class VitalsTest(unittest.TestCase):
    def test_version_codes_come_from_int64_or_string_values(self):
        self.assertEqual(rollout.dimension_code({"dimension": "versionCode", "int64Value": "59"}), 59)
        self.assertEqual(rollout.dimension_code({"dimension": "versionCode", "stringValue": "59"}), 59)
        self.assertIsNone(rollout.dimension_code({"dimension": "versionCode"}))

    def test_a_measured_zero_baseline_still_holds_a_clear_rise(self):
        self.assertEqual(len(rollout.decide("crash", Rate(0.005, 500), Rate(0.0, 9000), 0.0109)), 1)
        self.assertEqual(rollout.decide("crash", Rate(0.0004, 500), Rate(0.0, 9000), 0.0109), [])

    def evaluate(self, crash_end: date, anr_end: date | None = None):
        started = datetime(2026, 12, 1, 18, 0, tzinfo=timezone.utc)
        ends = {"crashRateMetricSet": crash_end, "anrRateMetricSet": anr_end or crash_end}
        queried = []

        def query(session, metric_set, metric, start, end):
            queried.append((metric_set, start, end))
            return {59: Rate(0.001, 900), 58: Rate(0.001, 9000)}

        with (
            mock.patch.object(rollout, "rollout_started", return_value=started),
            mock.patch.object(rollout, "latest_daily_end", side_effect=lambda session, metric_set: ends[metric_set]),
            mock.patch.object(rollout, "query", side_effect=query),
        ):
            return rollout.evaluate(VERSION, mock.Mock(), started + timedelta(days=4))[0], queried

    def test_the_exclusive_vitals_end_must_leave_three_whole_days_for_both_metrics(self):
        self.assertFalse(self.evaluate(date(2026, 12, 3))[0].promote)
        decision, queried = self.evaluate(date(2026, 12, 4))
        self.assertTrue(decision.promote)
        self.assertEqual(queried[0][1:], (date(2026, 12, 1), date(2026, 12, 4)))
        self.assertFalse(self.evaluate(date(2026, 12, 4), anr_end=date(2026, 12, 3))[0].promote)

    def test_an_empty_vitals_window_is_not_queried(self):
        decision, queried = self.evaluate(date(2026, 12, 1))
        self.assertFalse(decision.promote)
        self.assertEqual(queried, [])


class PlayStatusTest(unittest.TestCase):
    def test_the_newest_release_gives_the_version_and_other_tracks_are_not_counted(self):
        track = {"track": "production", "releases": [
            {"name": "MJ PDF v3.1.0 (58)", "status": "completed", "versionCodes": ["58"]},
            {"name": "MJ PDF v3.2.0 (59)", "status": "inProgress", "versionCodes": ["59"]}]}
        self.assertEqual(stores.track_version(track, VERSION), "3.2.0")
        self.assertEqual(stores.track_version(track, Version("3.3.0", 60)), "3.2.0")
        self.assertIsNone(stores.track_version({"track": "beta", "releases": [{"name": "Remove old bundle"}]}, VERSION))

    def test_a_renamed_current_release_is_current_and_an_empty_production_is_checked(self):
        renamed = {"track": "production", "releases": [{"name": "Spring update", "versionCodes": ["59"]}]}
        self.assertEqual(stores.track_version(renamed, VERSION), "3.2.0")
        session = mock.Mock()
        edit = mock.MagicMock()
        edit.__enter__.return_value.tracks.return_value = [
            {"track": "beta", "releases": [{"name": "Old", "versionCodes": ["30"]}]}]
        with mock.patch("releasing.play.session", return_value=session), mock.patch("releasing.play.Edit",
                                                                                    return_value=edit):
            channels = stores.play_channels(Path("key.enc"), VERSION)
        self.assertEqual([(c.name, c.version, c.checked) for c in channels],
                         [("Play production", None, True), ("Play beta", None, False)])
        self.assertFalse(stores.all_current(channels, "3.2.0"))


class PayloadTest(unittest.TestCase):
    def test_signature_files_are_ignored_and_any_other_change_is_found(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)

            def package(name, entries):
                path = root / name
                with zipfile.ZipFile(path, "w") as archive:
                    for entry, data in entries.items():
                        archive.writestr(entry, data)
                return path

            unsigned = package("unsigned.apk", {"classes.dex": b"dex", "res/a.xml": b"a", "META-INF/x.version": b"1"})
            signed = package("signed.apk", {"classes.dex": b"dex", "res/a.xml": b"a", "META-INF/x.version": b"1",
                                            "META-INF/CERT.SF": b"s", "META-INF/CERT.RSA": b"r",
                                            "META-INF/MANIFEST.MF": b"m"})
            other = package("other.apk", {"classes.dex": b"dex", "res/a.xml": b"b", "META-INF/x.version": b"1"})
            self.assertEqual(verify.payload_differences(unsigned, signed), [])
            self.assertEqual(verify.payload_differences(unsigned, other), ["res/a.xml"])


if __name__ == "__main__":
    unittest.main()
