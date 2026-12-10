import importlib.util
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

SCRIPT = Path(__file__).resolve().parents[1] / "sign-release.py"
spec = importlib.util.spec_from_file_location("sign_release", SCRIPT)
sign_release = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = sign_release
spec.loader.exec_module(sign_release)


def fake_sign(apksigner, keystore, password, unsigned, signed):
    signed.write_bytes(b"signed " + unsigned.read_bytes())


class SignAllTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.apk = self.root / "app-x86-release-unsigned.apk"
        self.apk.write_bytes(b"new apk")
        self.symbols = self.root / "native-debug-symbols.zip"
        self.symbols.write_bytes(b"new symbols")
        self.out = self.root / "signed"
        self.out.mkdir()
        (self.out / "mj-pdf-x86.apk").write_bytes(b"previous apk")
        (self.out / sign_release.SIGNED_SYMBOLS_NAME).write_bytes(b"previous symbols")

    def contents(self):
        return {path.name: path.read_bytes() for path in self.out.iterdir()}

    def sign_all(self):
        return sign_release.sign_all(Path("apksigner"), Path("keystore"), "password",
                                     [self.apk], self.symbols, self.out)

    def test_replaces_the_apks_and_the_symbols_zip_together(self):
        with mock.patch.object(sign_release, "sign", side_effect=fake_sign):
            signed = self.sign_all()
        self.assertEqual([path.name for path in signed], ["mj-pdf-x86.apk", sign_release.SIGNED_SYMBOLS_NAME])
        self.assertEqual(self.contents(), {
            "mj-pdf-x86.apk": b"signed new apk",
            sign_release.SIGNED_SYMBOLS_NAME: b"new symbols",
        })

    def test_symbols_copy_failure_keeps_the_previous_release_together(self):
        def fail_copy(source, target, *args, **kwargs):
            Path(target).write_bytes(b"partial")
            raise OSError("No space left on device")

        before = self.contents()
        with (
            mock.patch.object(sign_release, "sign", side_effect=fake_sign),
            mock.patch.object(shutil, "copyfile", side_effect=fail_copy),
        ):
            with self.assertRaises(OSError):
                self.sign_all()
        self.assertEqual(self.contents(), before)


if __name__ == "__main__":
    unittest.main()
