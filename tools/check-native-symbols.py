#!/usr/bin/env python3
from __future__ import annotations

import argparse
import struct
import sys
import zipfile
from pathlib import Path

REPOSITORY_ROOT = Path(__file__).resolve().parent.parent
RELEASE_APK_DIRECTORY = REPOSITORY_ROOT / "app" / "build" / "outputs" / "apk" / "release"
SYMBOLS_ZIP = REPOSITORY_ROOT / "app" / "build" / "outputs" / "native-debug-symbols" / "release" / \
    "native-debug-symbols.zip"
RELEASE_BUNDLE = REPOSITORY_ROOT / "app" / "build" / "outputs" / "bundle" / "release" / "app-release.aab"
SYMBOL_SUFFIXES = (".dbg", ".sym", "")
BUNDLE_METADATA = "BUNDLE-METADATA"
BUNDLE_SYMBOLS_PREFIX = f"{BUNDLE_METADATA}/com.android.tools.build.debugsymbols/"
BUNDLE_MAPPING = f"{BUNDLE_METADATA}/com.android.tools.build.obfuscation/proguard.map"
SHT_SYMTAB = 2
SHT_NOTE = 7
NT_GNU_BUILD_ID = 3


class ElfError(Exception):
    pass


def parse_elf(data: bytes) -> tuple[str | None, set[str]]:
    if data[:4] != b"\x7fELF":
        raise ElfError("not an ELF file")
    if data[4] not in (1, 2) or data[5] != 1:
        raise ElfError("not a little endian 32 or 64 bit ELF file")
    wide = data[4] == 2
    try:
        if wide:
            section_offset, = struct.unpack_from("<Q", data, 0x28)
            entry_size, count, names_index = struct.unpack_from("<HHH", data, 0x3A)
            layout = "<IIQQQQIIQQ"
        else:
            section_offset, = struct.unpack_from("<I", data, 0x20)
            entry_size, count, names_index = struct.unpack_from("<HHH", data, 0x2E)
            layout = "<IIIIIIIIII"
        sections = [struct.unpack_from(layout, data, section_offset + index * entry_size)
                    for index in range(count)]
        names = sections[names_index]
    except (struct.error, IndexError) as failure:
        raise ElfError("truncated section table") from failure

    def section_name(section) -> str:
        start = names[4] + section[0]
        return data[start:data.index(b"\0", start)].decode("ascii", "replace")

    build_id = None
    kinds = set()
    for section in sections:
        kind, offset, size = section[1], section[4], section[5]
        name = section_name(section)
        if kind == SHT_SYMTAB:
            kinds.add("symtab")
        if name.startswith(".debug_line"):
            kinds.add("line tables")
        if kind == SHT_NOTE and build_id is None:
            build_id = _note_build_id(data[offset:offset + size])
    return build_id, kinds


def _note_build_id(notes: bytes) -> str | None:
    position = 0
    while position + 12 <= len(notes):
        name_size, description_size, kind = struct.unpack_from("<III", notes, position)
        name_start = position + 12
        description_start = name_start + (name_size + 3) // 4 * 4
        if kind == NT_GNU_BUILD_ID and notes[name_start:name_start + name_size] == b"GNU\0":
            return notes[description_start:description_start + description_size].hex()
        position = description_start + (description_size + 3) // 4 * 4
    return None


def symbol_entry(names: set[str], abi: str, library: str, prefix: str = "") -> str | None:
    for suffix in SYMBOL_SUFFIXES:
        name = f"{prefix}{abi}/{library}{suffix}"
        if name in names:
            return name
    return None


def native_libraries(names: list[str]) -> list[tuple[str, str, str]]:
    found = []
    for name in names:
        parts = name.split("/")
        if not name.endswith(".so"):
            continue
        if len(parts) == 3 and parts[0] == "lib":
            found.append((name, parts[1], parts[2]))
        elif len(parts) == 4 and parts[1] == "lib" and parts[0] != BUNDLE_METADATA:
            found.append((name, parts[2], parts[3]))
    return found


def check(apks: list[Path], symbols_zip: Path, symbols_prefix: str = "") -> list[str]:
    problems = []
    source = symbols_zip.name if not symbols_prefix else f"{symbols_zip.name} {BUNDLE_METADATA}"
    with zipfile.ZipFile(symbols_zip) as symbols:
        names = set(symbols.namelist())
        checked = {}
        for apk in apks:
            with zipfile.ZipFile(apk) as package:
                libraries = native_libraries(package.namelist())
                if not libraries:
                    problems.append(f"{apk.name}: has no native libraries")
                for name, abi, library in libraries:
                    where = f"{apk.name} {abi}/{library}"
                    try:
                        packaged_id, packaged_kinds = parse_elf(package.read(name))
                    except ElfError as failure:
                        problems.append(f"{where}: {failure}")
                        continue
                    if packaged_id is None:
                        problems.append(f"{where}: has no build ID")
                        continue
                    if packaged_kinds:
                        problems.append(f"{where}: is not stripped, it still has "
                                        + " and ".join(sorted(packaged_kinds)))
                    entry = symbol_entry(names, abi, library, symbols_prefix)
                    if entry is None:
                        problems.append(f"{where}: {source} has no symbols for it")
                        continue
                    if entry not in checked:
                        try:
                            checked[entry] = parse_elf(symbols.read(entry))
                        except ElfError as failure:
                            checked[entry] = failure
                    result = checked[entry]
                    if isinstance(result, ElfError):
                        problems.append(f"{entry} in {symbols_zip.name}: {result}")
                        continue
                    symbol_id, symbol_kinds = result
                    if symbol_id != packaged_id:
                        problems.append(f"{where}: build ID {packaged_id} does not match {entry} "
                                        f"in {symbols_zip.name}, which has {symbol_id}")
                    if "symtab" not in symbol_kinds:
                        problems.append(f"{entry} in {symbols_zip.name}: has no symbol table")
    return problems


def check_bundle(bundle: Path, symbols_zip: Path) -> list[str]:
    problems = check([bundle], symbols_zip)
    with zipfile.ZipFile(bundle) as package:
        names = package.namelist()
    if any(name.startswith(BUNDLE_SYMBOLS_PREFIX) for name in names):
        problems += check([bundle], bundle, BUNDLE_SYMBOLS_PREFIX)
    else:
        problems.append(f"{bundle.name}: carries no native debug symbols under {BUNDLE_SYMBOLS_PREFIX}")
    if BUNDLE_MAPPING not in names:
        problems.append(f"{bundle.name}: carries no R8 mapping at {BUNDLE_MAPPING}")
    return problems


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(
        prog="tools/check-native-symbols.py",
        description="Check that every native library in the release APKs is stripped and that the "
                    "native debug symbols zip for Play Console has an unstripped library with the "
                    "same build ID and a symbol table for each of them.",
        epilog="Exit status: 0 when every library matches, 1 when one does not, 2 when an APK or "
               "the zip is missing.",
    )
    result.add_argument("--apk", type=Path, action="append", metavar="PATH",
                        help="APK to check, can repeat, default every APK in "
                             "app/build/outputs/apk/release")
    result.add_argument("--symbols", type=Path, default=SYMBOLS_ZIP, metavar="PATH",
                        help="native debug symbols zip, default the one the release build writes")
    return result


def main(argv: list[str] | None = None) -> int:
    args = parser().parse_args(argv)
    apks = args.apk or sorted(RELEASE_APK_DIRECTORY.glob("*.apk"))
    if not apks:
        print(f"No release APK in {RELEASE_APK_DIRECTORY}, run just build-release first.", file=sys.stderr)
        return 2
    missing = [path for path in [*apks, args.symbols] if not path.is_file()]
    if missing:
        for path in missing:
            print(f"Missing {path}", file=sys.stderr)
        if args.symbols in missing:
            print("Gradle writes the symbols zip only when it finds the pinned NDK under its SDK, "
                  "run python3 tools/check-environment.py", file=sys.stderr)
        return 2
    problems = check(apks, args.symbols)
    for problem in problems:
        print(problem, file=sys.stderr)
    if problems:
        return 1
    print(f"Native debug symbols for Play Console: {args.symbols}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
