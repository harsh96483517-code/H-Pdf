import importlib.util
import struct
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "check-native-symbols.py"
spec = importlib.util.spec_from_file_location("check_native_symbols", SCRIPT)
check_native_symbols = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = check_native_symbols
spec.loader.exec_module(check_native_symbols)


def elf(build_id: bytes, symbols: bool, wide: bool = True) -> bytes:
    names = [".shstrtab", ".note.gnu.build-id"] + ([".symtab", ".debug_line"] if symbols else [])
    table = b"\0"
    offsets = []
    for name in names:
        offsets.append(len(table))
        table += name.encode() + b"\0"
    note = struct.pack("<III", 4, len(build_id), 3) + b"GNU\0" + build_id
    header_size = 64 if wide else 52
    entry_size = 64 if wide else 40
    body = table + note
    section_offset = header_size + len(body)
    sections = [(0, 0, 0, 0)]
    sections.append((offsets[0], 3, header_size, len(table)))
    sections.append((offsets[1], 7, header_size + len(table), len(note)))
    if symbols:
        sections.append((offsets[2], 2, 0, 0))
        sections.append((offsets[3], 1, 0, 0))
    if wide:
        header = b"\x7fELF\x02\x01" + bytes(0x28 - 6) + struct.pack("<Q", section_offset)
        header += bytes(0x3A - len(header)) + struct.pack("<HHH", entry_size, len(sections), 1)
        layout = "<IIQQQQIIQQ"
    else:
        header = b"\x7fELF\x01\x01" + bytes(0x20 - 6) + struct.pack("<I", section_offset)
        header += bytes(0x2E - len(header)) + struct.pack("<HHH", entry_size, len(sections), 1)
        layout = "<IIIIIIIIII"
    header += bytes(header_size - len(header))
    table_entries = b"".join(struct.pack(layout, name, kind, 0, 0, offset, size, 0, 0, 0, 0)
                             for name, kind, offset, size in sections)
    return header + body + table_entries


class CheckNativeSymbolsTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)

    def write(self, name, entries):
        path = self.root / name
        with zipfile.ZipFile(path, "w") as archive:
            for entry, data in entries.items():
                archive.writestr(entry, data)
        return path

    def test_parses_build_id_and_sections_of_64_and_32_bit_libraries(self):
        for wide in (True, False):
            with self.subTest(wide=wide):
                self.assertEqual(check_native_symbols.parse_elf(elf(b"\xab\xcd", True, wide)),
                                 ("abcd", {"symtab", "line tables"}))
                self.assertEqual(check_native_symbols.parse_elf(elf(b"\xab\xcd", False, wide)),
                                 ("abcd", set()))

    def test_matching_stripped_libraries_and_symbols_pass(self):
        apk = self.write("app-arm64-v8a-release-unsigned.apk", {
            "lib/arm64-v8a/libmodpdfium.so": elf(b"\x01\x02", False),
            "lib/armeabi-v7a/libmodpng.so": elf(b"\x03\x04", False, wide=False),
        })
        symbols = self.write("native-debug-symbols.zip", {
            "arm64-v8a/libmodpdfium.so.dbg": elf(b"\x01\x02", True),
            "armeabi-v7a/libmodpng.so.dbg": elf(b"\x03\x04", True, wide=False),
        })
        self.assertEqual(check_native_symbols.check([apk], symbols), [])

    def test_reports_each_mismatch(self):
        apk = self.write("app-universal-release-unsigned.apk", {
            "lib/arm64-v8a/libmodpdfium.so": elf(b"\x01\x02", False),
            "lib/arm64-v8a/libmodft2.so": elf(b"\x05\x06", True),
            "lib/arm64-v8a/libmodpng.so": elf(b"\x07\x08", False),
            "lib/arm64-v8a/libjniPdfium.so": elf(b"\x09\x0a", False),
        })
        symbols = self.write("native-debug-symbols.zip", {
            "arm64-v8a/libmodpdfium.so.dbg": elf(b"\xff\xff", True),
            "arm64-v8a/libmodft2.so.dbg": elf(b"\x05\x06", True),
            "arm64-v8a/libjniPdfium.so.dbg": elf(b"\x09\x0a", False),
        })
        problems = check_native_symbols.check([apk], symbols)
        self.assertEqual(len(problems), 4, problems)
        self.assertTrue(any("libmodpdfium.so" in p and "does not match" in p for p in problems))
        self.assertTrue(any("libmodft2.so" in p and "is not stripped" in p for p in problems))
        self.assertTrue(any("libmodpng.so" in p and "has no symbols" in p for p in problems))
        self.assertTrue(any("libjniPdfium.so" in p and "no symbol table" in p for p in problems))

    def bundle(self, embedded: dict, mapping: bool = True):
        entries = {
            "base/lib/arm64-v8a/libmodpdfium.so": elf(b"\x01\x02", False),
            "base/lib/x86/libmodpng.so": elf(b"\x03\x04", False, wide=False),
            "base/dex/classes.dex": b"dex",
        }
        entries.update({check_native_symbols.BUNDLE_SYMBOLS_PREFIX + name: data for name, data in embedded.items()})
        if mapping:
            entries[check_native_symbols.BUNDLE_MAPPING] = b"com.example -> a:"
        return self.write("app-release.aab", entries)

    def symbols_zip(self):
        return self.write("native-debug-symbols.zip", {
            "arm64-v8a/libmodpdfium.so.dbg": elf(b"\x01\x02", True),
            "x86/libmodpng.so.dbg": elf(b"\x03\x04", True, wide=False),
        })

    def test_bundle_with_matching_zip_embedded_symbols_and_mapping_passes(self):
        bundle = self.bundle({"arm64-v8a/libmodpdfium.so.dbg": elf(b"\x01\x02", True),
                              "x86/libmodpng.so.dbg": elf(b"\x03\x04", True, wide=False)})
        self.assertEqual(check_native_symbols.check_bundle(bundle, self.symbols_zip()), [])

    def test_bundle_missing_or_stale_embedded_symbols_or_mapping_fails(self):
        stale = self.bundle({"arm64-v8a/libmodpdfium.so.dbg": elf(b"\xff\xff", True)}, mapping=False)
        problems = check_native_symbols.check_bundle(stale, self.symbols_zip())
        self.assertEqual(len(problems), 3, problems)
        self.assertTrue(any("libmodpdfium.so" in p and "does not match" in p for p in problems))
        self.assertTrue(any("libmodpng.so" in p and "BUNDLE-METADATA has no symbols" in p for p in problems))
        self.assertTrue(any("R8 mapping" in p for p in problems))
        bare = self.bundle({})
        self.assertTrue(any("carries no native debug symbols" in p
                            for p in check_native_symbols.check_bundle(bare, self.symbols_zip())))

    def test_missing_files_exit_with_usage_status(self):
        missing = self.root / "missing.zip"
        apk = self.write("app.apk", {"lib/x86/libmodpng.so": elf(b"\x01", False, wide=False)})
        self.assertEqual(check_native_symbols.main(["--apk", str(apk), "--symbols", str(missing)]), 2)


if __name__ == "__main__":
    unittest.main()
