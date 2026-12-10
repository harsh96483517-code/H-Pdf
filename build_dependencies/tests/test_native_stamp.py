import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from build_dependencies import native_stamp
from build_dependencies.values import ABI_CHOICES, ALL_ARCHES, Arch, FREETYPE_VERSION, LIBPNG_VERSION

REVISION = "1f02bc7d908ab301fa2a2babd87226a19311ff38"
SCRIPT = Path(native_stamp.__file__)


class NativeStampTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="native-stamp-test-")
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.write_series({"revision": REVISION, "patches": []})

    def write_series(self, content):
        series = self.root / native_stamp.SERIES
        series.parent.mkdir(parents=True, exist_ok=True)
        series.write_text(json.dumps(content))
        return series.read_bytes()

    def build_all(self, pdfium="from-source"):
        native_stamp.stamp_dependency_libraries(ALL_ARCHES, pdfium=pdfium, root=self.root)
        native_stamp.stamp_installed_libraries(ALL_ARCHES, root=self.root)

    def test_fingerprint_holds_the_revision_series_hash_and_dependency_versions(self):
        data = (self.root / native_stamp.SERIES).read_bytes()
        self.assertEqual(native_stamp.expected_fingerprint(self.root), {
            "pdfium_revision": REVISION,
            "pdfium_series_sha256": hashlib.sha256(data).hexdigest(),
            "libpng": LIBPNG_VERSION,
            "freetype": FREETYPE_VERSION,
        })

    def test_a_series_edit_changes_the_fingerprint(self):
        before = native_stamp.expected_fingerprint(self.root)
        self.write_series({"revision": REVISION, "patches": [{"file": "new.patch", "sha256": "0" * 64}]})
        self.assertNotEqual(native_stamp.expected_fingerprint(self.root), before)

    def test_libraries_built_from_the_current_tree_pass(self):
        self.build_all()
        self.assertEqual(native_stamp.check(ABI_CHOICES, self.root), [])

    def test_missing_stamp_fails_with_the_fix_command(self):
        problems = native_stamp.check(ABI_CHOICES, self.root)
        self.assertEqual(len(problems), 1)
        self.assertIn(native_stamp.FIX_COMMAND, problems[0])
        self.assertNotIn("\n", problems[0])
        for abi in ABI_CHOICES:
            self.assertIn(abi, problems[0])

    def test_libraries_built_before_a_series_change_fail(self):
        self.build_all()
        self.write_series({"revision": REVISION, "patches": [{"file": "new.patch", "sha256": "0" * 64}]})
        self.assertEqual(native_stamp.stale_abis(ABI_CHOICES, self.root), list(ABI_CHOICES))

    def test_prebuilt_pdfium_never_passes(self):
        self.build_all(pdfium="prebuilt")
        self.assertEqual(native_stamp.stale_abis(ABI_CHOICES, self.root), list(ABI_CHOICES))

    def test_prebuilt_pdfium_is_named_as_the_reason(self):
        self.build_all(pdfium="prebuilt")
        problems = native_stamp.check(ABI_CHOICES, self.root)
        self.assertEqual(len(problems), 1)
        self.assertIn("prebuilt PDFium", problems[0])
        self.assertIn(native_stamp.FIX_COMMAND, problems[0])

    def test_one_abi_rebuilt_leaves_the_others_stale(self):
        self.build_all()
        self.write_series({"revision": REVISION, "patches": [{"file": "new.patch", "sha256": "0" * 64}]})
        native_stamp.stamp_dependency_libraries([Arch.x86_64], root=self.root)
        native_stamp.stamp_installed_libraries([Arch.x86_64], root=self.root)
        self.assertEqual(native_stamp.stale_abis(ABI_CHOICES, self.root), ["arm64-v8a", "armeabi-v7a", "x86"])

    def test_a_jni_only_install_carries_the_dependency_stamp_over(self):
        native_stamp.stamp_dependency_libraries([Arch.arm64], root=self.root)
        native_stamp.stamp_installed_libraries([Arch.arm64, Arch.x86], root=self.root)
        self.assertEqual(native_stamp.stale_abis(["arm64-v8a", "x86"], self.root), ["x86"])

    def test_a_jni_only_install_without_dependency_stamp_clears_the_installed_entry(self):
        self.build_all()
        (self.root / native_stamp.DEPENDENCY_DIR / native_stamp.STAMP_NAME).unlink()
        native_stamp.stamp_installed_libraries([Arch.x86], root=self.root)
        self.assertEqual(native_stamp.stale_abis(ABI_CHOICES, self.root), ["x86"])

    def write_jni_source(self, text):
        source = self.root / native_stamp.JNI_DIR / "src" / "jni_notes.cpp"
        source.parent.mkdir(parents=True, exist_ok=True)
        source.write_text(text)

    def test_a_jni_source_edit_after_the_install_makes_every_abi_stale(self):
        self.write_jni_source("int before;")
        self.build_all()
        self.assertEqual(native_stamp.check(ABI_CHOICES, self.root), [])
        self.write_jni_source("int after;")
        self.assertEqual(native_stamp.stale_abis(ABI_CHOICES, self.root), list(ABI_CHOICES))
        self.assertIn("JNI sources", native_stamp.check(ABI_CHOICES, self.root)[0])

    def test_a_new_jni_header_makes_every_abi_stale(self):
        self.build_all()
        header = self.root / native_stamp.JNI_DIR / "include" / "utils" / "new.h"
        header.parent.mkdir(parents=True)
        header.write_text("")
        self.assertEqual(native_stamp.stale_abis(ABI_CHOICES, self.root), list(ABI_CHOICES))

    def test_a_jni_rebuild_after_a_source_edit_passes_again(self):
        self.build_all()
        self.write_jni_source("int after;")
        native_stamp.stamp_installed_libraries(ALL_ARCHES, root=self.root)
        self.assertEqual(native_stamp.check(ABI_CHOICES, self.root), [])

    def test_the_built_libraries_under_the_jni_folder_do_not_change_the_fingerprint(self):
        before = native_stamp.jni_sources_sha256(self.root)
        native_stamp.stamp_dependency_libraries(ALL_ARCHES, root=self.root)
        self.assertEqual(native_stamp.jni_sources_sha256(self.root), before)

    def test_an_unreadable_stamp_counts_as_missing(self):
        installed = self.root / native_stamp.INSTALLED_DIR
        installed.mkdir(parents=True)
        (installed / native_stamp.STAMP_NAME).write_text("not json")
        self.assertEqual(native_stamp.stale_abis(["x86"], self.root), ["x86"])

    def test_the_script_runs_standalone_and_rejects_unknown_abis(self):
        result = subprocess.run([sys.executable, str(SCRIPT), "mips"], capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)
        self.assertIn("mips", result.stderr)


if __name__ == "__main__":
    unittest.main()
