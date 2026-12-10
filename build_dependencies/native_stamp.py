import hashlib
import json
import sys
from pathlib import Path

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from build_dependencies.values import ABI_CHOICES, ARCH_NAMES, FREETYPE_VERSION, LIBPNG_VERSION

PROJECT_ROOT = Path(__file__).resolve().parent.parent
STAMP_NAME = "native-build.json"
SERIES = Path("build_dependencies/patches/pdfium/series.json")
DEPENDENCY_DIR = Path("PdfiumAndroid/src/main/jni/lib")
INSTALLED_DIR = Path("PdfiumAndroid/src/main/libs")
JNI_DIR = Path("PdfiumAndroid/src/main/jni")
JNI_SOURCES = ("Android.mk", "Application.mk", "src", "include")
FIX_COMMAND = "just build-native"


def expected_fingerprint(root=PROJECT_ROOT, pdfium="from-source"):
    data = (Path(root) / SERIES).read_bytes()
    from_source = pdfium == "from-source"
    return {
        "pdfium_revision": json.loads(data)["revision"] if from_source else pdfium,
        "pdfium_series_sha256": hashlib.sha256(data).hexdigest() if from_source else pdfium,
        "libpng": LIBPNG_VERSION,
        "freetype": FREETYPE_VERSION,
    }


def jni_sources_sha256(root=PROJECT_ROOT):
    base = Path(root) / JNI_DIR
    files = []
    for name in JNI_SOURCES:
        path = base / name
        files += sorted(item for item in path.rglob("*") if item.is_file()) if path.is_dir() else [path]
    digest = hashlib.sha256()
    for path in files:
        if path.is_file():
            content = path.read_bytes()
            digest.update(f"{path.relative_to(base).as_posix()}\0{len(content)}\0".encode())
            digest.update(content)
    return digest.hexdigest()


def installed_fingerprint(dependencies, root=PROJECT_ROOT):
    return None if dependencies is None else {**dependencies, "jni_sources_sha256": jni_sources_sha256(root)}


def read_stamp(directory):
    path = Path(directory) / STAMP_NAME
    try:
        stamp = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    return stamp if isinstance(stamp, dict) else {}


def write_stamp(directory, entries):
    path = Path(directory) / STAMP_NAME
    stamp = read_stamp(directory)
    for abi, fingerprint in entries.items():
        if fingerprint is None:
            stamp.pop(abi, None)
        else:
            stamp[abi] = fingerprint
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.name + ".tmp")
    temporary.write_text(json.dumps(stamp, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    temporary.replace(path)


def stamp_dependency_libraries(arches, pdfium="from-source", root=PROJECT_ROOT):
    fingerprint = expected_fingerprint(root, pdfium)
    write_stamp(Path(root) / DEPENDENCY_DIR, {ARCH_NAMES[arch]: fingerprint for arch in arches})


def stamp_installed_libraries(arches, root=PROJECT_ROOT):
    built = read_stamp(Path(root) / DEPENDENCY_DIR)
    write_stamp(Path(root) / INSTALLED_DIR,
                {ARCH_NAMES[arch]: installed_fingerprint(built.get(ARCH_NAMES[arch]), root) for arch in arches})


def stale_abis(abis, root=PROJECT_ROOT):
    expected = installed_fingerprint(expected_fingerprint(root), root)
    installed = read_stamp(Path(root) / INSTALLED_DIR)
    return [abi for abi in abis if installed.get(abi) != expected]


def prebuilt_abis(abis, root=PROJECT_ROOT):
    prebuilt = expected_fingerprint(root, "prebuilt")
    installed = read_stamp(Path(root) / INSTALLED_DIR)
    return [abi for abi in abis
            if isinstance(installed.get(abi), dict) and prebuilt.items() <= installed[abi].items()]


def stale_message(abis):
    return (f"Native libraries for {' '.join(abis)} in {INSTALLED_DIR} were not built from the current "
            f"series.json, libpng and FreeType versions and JNI sources, run {FIX_COMMAND}.")


def prebuilt_message(abis):
    return (f"Native libraries for {' '.join(abis)} in {INSTALLED_DIR} hold the prebuilt PDFium, "
            f"which lacks the patches the app calls, run {FIX_COMMAND}.")


def check(abis, root=PROJECT_ROOT):
    prebuilt = prebuilt_abis(abis, root)
    stale = [abi for abi in stale_abis(abis, root) if abi not in prebuilt]
    return ([prebuilt_message(prebuilt)] if prebuilt else []) + ([stale_message(stale)] if stale else [])


def main(argv=None):
    abis = list(sys.argv[1:] if argv is None else argv) or list(ABI_CHOICES)
    unknown = [abi for abi in abis if abi not in ABI_CHOICES]
    if unknown:
        print(f"Unknown ABI: {' '.join(unknown)}", file=sys.stderr)
        return 2
    problems = check(abis)
    for problem in problems:
        print(problem, file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
