import importlib.util
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import checks, project  # noqa: E402

STAMP = "native-build.json"
ABIS = ("arm64-v8a", "armeabi-v7a", "x86_64", "x86")


class NativeLibrariesCheckTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="native-libraries-check-")
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        series = self.root / "build_dependencies" / "patches" / "pdfium" / "series.json"
        series.parent.mkdir(parents=True)
        series.write_bytes((project.REPOSITORY_ROOT / "build_dependencies" / "patches" / "pdfium"
                            / "series.json").read_bytes())
        self.libs = self.root / "PdfiumAndroid" / "src" / "main" / "libs"
        self.libs.mkdir(parents=True)

    def expected(self):
        script = project.REPOSITORY_ROOT / "build_dependencies" / "native_stamp.py"
        spec = importlib.util.spec_from_file_location("native_stamp_for_test", script)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        return module.installed_fingerprint(module.expected_fingerprint(self.root), self.root)

    def test_missing_stamp_is_a_release_problem(self):
        problems = checks.check_native_libraries(self.root)
        self.assertEqual(len(problems), 1)
        self.assertIn("just build-native", problems[0])

    def test_matching_stamp_passes(self):
        (self.libs / STAMP).write_text(json.dumps({abi: self.expected() for abi in ABIS}))
        self.assertEqual(checks.check_native_libraries(self.root), [])

    def test_one_stale_abi_is_named(self):
        stamp = {abi: self.expected() for abi in ABIS}
        stamp["x86"] = dict(stamp["x86"], pdfium_series_sha256="0" * 64)
        (self.libs / STAMP).write_text(json.dumps(stamp))
        problems = checks.check_native_libraries(self.root)
        self.assertEqual(len(problems), 1)
        self.assertIn("x86 ", problems[0])
        self.assertNotIn("arm64-v8a", problems[0])


if __name__ == "__main__":
    unittest.main()
