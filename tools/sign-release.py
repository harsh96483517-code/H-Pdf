#!/usr/bin/env python3
from __future__ import annotations

import argparse
import getpass
import importlib.util
import re
import shutil
import subprocess
import sys
from pathlib import Path

REPOSITORY_ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPOSITORY_ROOT / "tools"))

from releasing import build, verify  # noqa: E402

UNSIGNED_SUFFIX = build.UNSIGNED_SUFFIX
DEFAULT_OUT_DIRECTORY = REPOSITORY_ROOT / "signed"
SIGNED_SYMBOLS_NAME = "mj-pdf-native-debug-symbols.zip"
SIGNED_BUNDLE_NAME = "mj-pdf.aab"
SIGNED_ABI_NAMES = {"arm64-v8a": "arm64"}
EXTRAS = (
    (build.APK_STAGING / build.MAPPING_NAME, "mj-pdf-mapping.txt"),
    (build.BUNDLE_STAGING / build.MAPPING_NAME, "mj-pdf-bundle-mapping.txt"),
)
PRIVATE_KEY_ENTRY = re.compile(r"^([^,\n]+), [^\n]+, PrivateKeyEntry,[ \t]*$", re.MULTILINE)


def load_tool(file_name: str, module_name: str):
    path = Path(__file__).resolve().parent / file_name
    spec = importlib.util.spec_from_file_location(module_name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


def load_check_environment():
    return load_tool("check-environment.py", "check_environment")


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(
        prog="tools/sign-release.py",
        description="Sign the release APKs staged by tools/release.py build with apksigner from the newest SDK "
                    "build tools and the Play bundle with jarsigner, verify each signed copy, then copy both "
                    "builds' R8 mappings and native debug symbols next to them. The staged build must be unchanged "
                    "since it was built. The signed files replace the previous ones only when every file signed "
                    "and verified. The keystore password is asked for once and never stored.",
        epilog="Exit status: 0 when every file is signed and verified, 1 on a signing or environment "
               "problem, 2 usage.",
    )
    result.add_argument("--keystore", required=True, type=Path, metavar="PATH",
                        help="release keystore to sign with")
    result.add_argument("--out", type=Path, default=DEFAULT_OUT_DIRECTORY, metavar="DIR",
                        help="directory for the signed files, default signed/ in the repository")
    return result


def unsigned_apks() -> list[Path]:
    return sorted(build.APK_STAGING.glob(f"*{UNSIGNED_SUFFIX}"))


def signed_name(unsigned: Path) -> str:
    stem = unsigned.name[:-len(UNSIGNED_SUFFIX)]
    if not stem.startswith("app-"):
        return "mj-pdf.apk"
    abi = stem[len("app-"):]
    return f"mj-pdf-{SIGNED_ABI_NAMES.get(abi, abi)}.apk"


def version_key(directory: Path) -> tuple[int, ...]:
    return tuple(int(number) for number in re.findall(r"\d+", directory.name))


def find_apksigner() -> Path:
    sdk_text, source = load_check_environment().resolve_sdk()
    if sdk_text is None:
        raise RuntimeError("no Android SDK found in sdk.dir in local.properties, ANDROID_HOME or ANDROID_SDK_ROOT")
    build_tools = Path(sdk_text) / "build-tools"
    candidates = [directory / "apksigner" for directory in build_tools.glob("*")
                  if (directory / "apksigner").is_file()]
    if not candidates:
        raise RuntimeError(f"no apksigner under {build_tools}, the SDK from {source}")
    return max(candidates, key=lambda candidate: version_key(candidate.parent))


def find_java_tool(name: str) -> Path:
    return verify.java_tool(name)


def key_alias(keytool: Path, keystore: Path, password: str) -> str:
    result = subprocess.run([str(keytool), "-list", "-keystore", str(keystore)], input=password + "\n",
                            capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError("keytool could not open the keystore, check the password")
    aliases = PRIVATE_KEY_ENTRY.findall(result.stdout)
    if len(aliases) != 1:
        raise RuntimeError(f"the keystore holds {len(aliases)} private keys, signing needs exactly one")
    return aliases[0]


def sign(apksigner: Path, keystore: Path, password: str, unsigned: Path, signed: Path) -> None:
    command = [str(apksigner), "sign", "--ks", str(keystore), "--ks-pass", "stdin",
               "--out", str(signed), str(unsigned)]
    if subprocess.run(command, input=password + "\n", text=True).returncode != 0:
        raise RuntimeError(f"apksigner could not sign {unsigned.name}")
    if subprocess.run([str(apksigner), "verify", str(signed)]).returncode != 0:
        raise RuntimeError(f"apksigner could not verify the signed copy of {unsigned.name}")


def sign_bundle(jarsigner: Path, keystore: Path, password: str, alias: str, unsigned: Path, signed: Path) -> None:
    command = [str(jarsigner), "-keystore", str(keystore), "-sigalg", "SHA256withRSA", "-digestalg", "SHA-256",
               "-signedjar", str(signed), str(unsigned), alias]
    result = subprocess.run(command, input=f"{password}\n{password}\n", capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError(f"jarsigner could not sign {unsigned.name}: {result.stdout.strip()[-300:]}")
    verified = subprocess.run([str(jarsigner), "-verify", str(signed)], capture_output=True, text=True)
    if verified.returncode != 0 or "jar verified." not in verified.stdout:
        raise RuntimeError(f"jarsigner could not verify the signed copy of {unsigned.name}")


def temporary_name(final: Path) -> Path:
    return final.with_name(f".{final.stem}.unverified{final.suffix}")


def remove_temporary(temporary: Path) -> None:
    temporary.unlink(missing_ok=True)
    temporary.with_name(temporary.name + ".idsig").unlink(missing_ok=True)


def sign_all(apksigner: Path, keystore: Path, password: str, apks: list[Path], symbols: Path,
             out: Path, bundle: tuple[Path, Path, str] | None = None,
             extras: tuple[tuple[Path, str], ...] = ()) -> list[Path]:
    pending: list[tuple[Path, Path]] = []
    try:
        for unsigned in apks:
            final = out / signed_name(unsigned)
            pending.append((temporary_name(final), final))
            sign(apksigner, keystore, password, unsigned, pending[-1][0])
        if bundle is not None:
            jarsigner, unsigned_bundle, alias = bundle
            final = out / SIGNED_BUNDLE_NAME
            pending.append((temporary_name(final), final))
            sign_bundle(jarsigner, keystore, password, alias, unsigned_bundle, pending[-1][0])
        for source, name in ((symbols, SIGNED_SYMBOLS_NAME), *extras):
            final = out / name
            pending.append((final.with_name(f".{final.name}.partial"), final))
            shutil.copyfile(source, pending[-1][0])
    except BaseException:
        for temporary, _ in pending:
            remove_temporary(temporary)
        raise
    for temporary, final in pending:
        temporary.replace(final)
        remove_temporary(temporary)
    return [final for _, final in pending]


def main(argv: list[str] | None = None) -> int:
    argument_parser = parser()
    options = argument_parser.parse_args(argv)
    keystore = options.keystore.expanduser().resolve()
    if not keystore.is_file():
        argument_parser.error(f"the keystore {keystore} does not exist")
    try:
        build.staged_manifest()
        apksigner = find_apksigner()
        jarsigner = find_java_tool("jarsigner")
        keytool = find_java_tool("keytool")
    except RuntimeError as error:
        print(f"sign-release.py: {error}", file=sys.stderr)
        return 1
    apks = unsigned_apks()
    bundle = build.BUNDLE_STAGING / build.BUNDLE_NAME
    out = options.out.expanduser().resolve()
    print(f"Signing {len(apks)} APKs with {apksigner} and the bundle with {jarsigner}")
    try:
        password = getpass.getpass(f"Password for {keystore}: ")
    except (EOFError, KeyboardInterrupt):
        print(file=sys.stderr)
        return 1
    try:
        alias = key_alias(keytool, keystore, password)
        out.mkdir(parents=True, exist_ok=True)
        signed_paths = sign_all(apksigner, keystore, password, apks, build.APK_STAGING / build.SYMBOLS_NAME, out,
                                (jarsigner, bundle, alias), EXTRAS)
    except RuntimeError as error:
        print(f"sign-release.py: {error}, the signed files in {out} are unchanged", file=sys.stderr)
        return 1
    except OSError as error:
        print(f"sign-release.py: {error}", file=sys.stderr)
        return 1
    print("Signed and verified, with both builds' R8 mappings and native debug symbols:")
    for signed in signed_paths:
        print(f"  {signed}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
