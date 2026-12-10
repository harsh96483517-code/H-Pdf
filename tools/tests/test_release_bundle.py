import importlib.util
import json
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))

from releasing import archive, build, verify  # noqa: E402
from releasing.project import Version  # noqa: E402

spec = importlib.util.spec_from_file_location("sign_release", TOOLS / "sign-release.py")
sign_release = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = sign_release
spec.loader.exec_module(sign_release)

VERSION = Version("3.2.0", 59)


def varint(value: int) -> bytes:
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        out.append(byte | (0x80 if value else 0))
        if not value:
            return bytes(out)


def field(number: int, payload: bytes) -> bytes:
    return varint(number << 3 | 2) + varint(len(payload)) + payload


def attribute(name: str, value: str) -> bytes:
    return field(4, field(1, b"http://schemas.android.com/apk/res/android") + field(2, name.encode())
                 + field(3, value.encode()) + varint(5 << 3) + varint(16843291))


def manifest(code: str = "59", name: str = "3.2.0", package: str = "com.gitlab.mudlej.MjPdfReader") -> bytes:
    element = field(3, b"manifest") + attribute("versionCode", code) + attribute("versionName", name) \
        + field(4, field(2, b"package") + field(3, package.encode())) + field(5, field(1, field(3, b"application")))
    return field(1, element)


class BundleManifestTest(unittest.TestCase):
    def test_reads_package_and_version_from_the_proto_manifest(self):
        attributes = verify.manifest_attributes(manifest())
        self.assertEqual(attributes["versionCode"], "59")
        self.assertEqual(attributes["versionName"], "3.2.0")
        self.assertEqual(verify.bundle_manifest_problems("b.aab", attributes, VERSION), [])

    def test_wrong_version_code_name_or_package_fail(self):
        attributes = verify.manifest_attributes(manifest("58", "3.1.0", "other"))
        self.assertEqual(len(verify.bundle_manifest_problems("b.aab", attributes, VERSION)), 3)

    def test_truncated_manifest_is_refused(self):
        with self.assertRaises(ValueError):
            verify.manifest_attributes(manifest()[:-3])


@unittest.skipUnless(sign_release.shutil.which("keytool") and sign_release.shutil.which("jarsigner"), "no JDK")
class BundleSigningTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.keystore = self.root / "test.jks"
        self.password = "test password 123"
        subprocess.run(["keytool", "-genkeypair", "-keystore", str(self.keystore), "-alias", "release",
                        "-keyalg", "RSA", "-keysize", "2048", "-validity", "2", "-dname", "CN=Test",
                        "-storepass", self.password, "-keypass", self.password], check=True, capture_output=True)
        self.bundle = self.root / "app-release.aab"
        with zipfile.ZipFile(self.bundle, "w") as package:
            package.writestr("base/manifest/AndroidManifest.xml", manifest())
            package.writestr("base/dex/classes.dex", b"dex")

    def test_signs_with_the_password_on_standard_input_and_reads_one_certificate(self):
        keytool = sign_release.find_java_tool("keytool")
        jarsigner = sign_release.find_java_tool("jarsigner")
        alias = sign_release.key_alias(keytool, self.keystore, self.password)
        self.assertEqual(alias, "release")
        signed = self.root / "mj-pdf.aab"
        sign_release.sign_bundle(jarsigner, self.keystore, self.password, alias, self.bundle, signed)
        digests = verify.bundle_certificate_digests(signed)
        self.assertEqual(len(digests), 1)
        self.assertNotEqual(digests[0], verify.RELEASE_CERTIFICATE_SHA256)

    def test_wrong_password_is_refused(self):
        with self.assertRaises(RuntimeError):
            sign_release.key_alias(sign_release.find_java_tool("keytool"), self.keystore, "wrong password")

    def signed_bundle(self) -> Path:
        signed = self.root / "mj-pdf.aab"
        sign_release.sign_bundle(sign_release.find_java_tool("jarsigner"), self.keystore, self.password, "release",
                                 self.bundle, signed)
        return signed

    def rewrite(self, source: Path, target: Path, changes: dict[str, bytes]) -> Path:
        with zipfile.ZipFile(source) as original, zipfile.ZipFile(target, "w") as copy:
            for item in original.infolist():
                copy.writestr(item, changes.pop(item.filename, original.read(item.filename)))
            for name, data in changes.items():
                copy.writestr(name, data)
        return target

    def test_a_signed_bundle_verifies(self):
        self.assertEqual(verify.bundle_signature_problems(self.signed_bundle()), [])

    def test_changed_content_with_the_signature_kept_fails(self):
        tampered = self.rewrite(self.signed_bundle(), self.root / "tampered.aab", {"base/dex/classes.dex": b"evil"})
        self.assertEqual(len(verify.bundle_certificate_digests(tampered)), 1)
        self.assertEqual(len(verify.bundle_signature_problems(tampered)), 1)

    def test_added_unsigned_content_and_unsigned_bundles_fail(self):
        added = self.rewrite(self.signed_bundle(), self.root / "added.aab", {"base/dex/classes2.dex": b"extra"})
        self.assertEqual(len(verify.bundle_signature_problems(added)), 1)
        self.assertEqual(len(verify.bundle_signature_problems(self.bundle)), 1)


class StagedBuildTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.staging = Path(directory.name)
        (self.staging / "apk").mkdir()
        (self.staging / "apk" / "app.apk").write_bytes(b"apk")
        for patch in (mock.patch.object(build, "STAGING", self.staging),
                      mock.patch.object(build, "MANIFEST", self.staging / "manifest.json"),
                      mock.patch.object(build.project, "current_version", return_value=VERSION),
                      mock.patch.object(build.project, "git", return_value="a" * 40)):
            patch.start()
            self.addCleanup(patch.stop)

    def write_manifest(self, commit: str, clean: bool) -> None:
        manifest = {"version": "3.2.0", "version_code": 59, "commit": commit, "tree_clean": clean,
                    "files": {"apk/app.apk": {"sha256": build.sha256(self.staging / "apk" / "app.apk")}}}
        (self.staging / "manifest.json").write_text(json.dumps(manifest))

    def test_a_clean_build_of_head_is_accepted(self):
        self.write_manifest("a" * 40, True)
        self.assertEqual(build.staged_manifest()["commit"], "a" * 40)

    def test_a_build_of_another_commit_or_with_uncommitted_changes_is_refused(self):
        self.write_manifest("b" * 40, True)
        with self.assertRaises(RuntimeError):
            build.staged_manifest()
        self.write_manifest("a" * 40, False)
        with self.assertRaises(RuntimeError):
            build.staged_manifest()


class ArchiveTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.signed = self.root / "signed"
        self.signed.mkdir()
        for name in archive.ARCHIVED:
            (self.signed / name).write_bytes(name.encode())
        self.manifest = self.root / "manifest.json"
        self.manifest.write_text("{}")
        patches = [
            mock.patch.object(archive, "RELEASES", self.root / "releases"),
            mock.patch.object(archive.project, "current_version", return_value=VERSION),
            mock.patch.object(archive.build, "staged_manifest", return_value={"commit": "abc"}),
            mock.patch.object(archive.build, "MANIFEST", self.manifest),
        ]
        for patch in patches:
            patch.start()
            self.addCleanup(patch.stop)

    def test_archive_keeps_every_file_and_matches_the_signed_set(self):
        target = archive.archive(self.signed)
        self.assertEqual(target, self.root / "releases" / "3.2.0")
        record = json.loads((target / archive.RECORD).read_text())
        self.assertEqual(sorted(record["files"]), sorted(archive.ARCHIVED))
        self.assertEqual(archive.archive_problems(VERSION, self.signed), [])

    def test_the_play_rollout_start_is_recorded_and_survives_a_new_archive(self):
        from datetime import datetime, timezone
        from releasing import publish
        archive.archive(self.signed)
        with self.assertRaises(RuntimeError):
            publish.rollout_start(VERSION)
        started = datetime(2026, 12, 1, 9, 30, tzinfo=timezone.utc)
        publish.record_rollout_start(VERSION, 0.2, started)
        archive.archive(self.signed)
        self.assertEqual(publish.rollout_start(VERSION), started)

    def test_a_changed_signed_or_archived_file_or_no_archive_fails(self):
        self.assertEqual(len(archive.archive_problems(VERSION, self.signed)), 1)
        target = archive.archive(self.signed)
        (self.signed / verify.BUNDLE_NAME).write_bytes(b"rebuilt")
        (target / verify.SYMBOLS_NAME).write_bytes(b"damaged")
        problems = archive.archive_problems(VERSION, self.signed)
        self.assertEqual(len(problems), 2, problems)


if __name__ == "__main__":
    unittest.main()
