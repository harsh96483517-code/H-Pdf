from __future__ import annotations

import importlib.util
import os
import re
import shutil
import subprocess
import sys
import zipfile
from dataclasses import dataclass
from pathlib import Path

from releasing import project
from releasing.project import Version

RELEASE_CERTIFICATE_SHA256 = "af92a1a81b45b9d6a5d9f1637fd6be98fd889b48128c009da9afd7ba0fc2f089"
SIGNED_DIRECTORY = project.REPOSITORY_ROOT / "signed"
SIGNED_APKS = {
    "mj-pdf-armeabi-v7a.apk": "armeabi-v7a",
    "mj-pdf-arm64.apk": "arm64-v8a",
    "mj-pdf-x86.apk": "x86",
    "mj-pdf-x86_64.apk": "x86_64",
    "mj-pdf-universal.apk": None,
}
SYMBOLS_NAME = "mj-pdf-native-debug-symbols.zip"
BUNDLE_NAME = "mj-pdf.aab"
APK_MAPPING_NAME = "mj-pdf-mapping.txt"
BUNDLE_MAPPING_NAME = "mj-pdf-bundle-mapping.txt"
CERTIFICATE_DIGEST = re.compile(r"^(Signer #\d+|V[\d.]+ Signer:) certificate SHA-256 digest: ([0-9a-f]+)$", re.MULTILINE)
V2_VERIFIED = re.compile(r"^Verified using v2 scheme \(APK Signature Scheme v2\): true$", re.MULTILINE)
BADGING_PACKAGE = re.compile(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", re.MULTILINE)
BADGING_NATIVE = re.compile(r"^native-code: (.+)$", re.MULTILINE)


@dataclass(frozen=True)
class Tools:
    apksigner: Path
    aapt2: Path


def load_tool(file_name: str, module_name: str):
    path = project.REPOSITORY_ROOT / "tools" / file_name
    spec = importlib.util.spec_from_file_location(module_name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


def build_tools() -> Tools:
    sign_release = load_tool("sign-release.py", "sign_release")
    apksigner = sign_release.find_apksigner()
    aapt2 = apksigner.parent / "aapt2"
    if not aapt2.is_file():
        raise RuntimeError(f"no aapt2 next to {apksigner}")
    return Tools(apksigner=apksigner, aapt2=aapt2)


def expected_code(version: Version, abi: str | None) -> int:
    return version.code if abi is None else project.abi_version_code(version.code, abi)


def signer_problems(name: str, apksigner_output: str) -> list[str]:
    digests = CERTIFICATE_DIGEST.findall(apksigner_output)
    if len(digests) != 1:
        return [f"{name} has {len(digests)} signers, a release has exactly one"]
    problems = []
    if digests[0][1] != RELEASE_CERTIFICATE_SHA256:
        problems.append(f"{name} is signed with certificate {digests[0][1]}, not the MJ PDF release certificate "
                        f"{RELEASE_CERTIFICATE_SHA256}")
    if not V2_VERIFIED.search(apksigner_output):
        problems.append(f"{name} has no verified APK Signature Scheme v2 signature")
    return problems


def badging_problems(name: str, badging: str, version: Version, abi: str | None) -> list[str]:
    match = BADGING_PACKAGE.search(badging)
    if match is None:
        return [f"{name} has no package line in its badging"]
    package, code, version_name = match.group(1), int(match.group(2)), match.group(3)
    problems = []
    if package != "com.gitlab.mudlej.MjPdfReader":
        problems.append(f"{name} is package {package}")
    if version_name != version.name:
        problems.append(f"{name} is version {version_name}, not {version.name}")
    if code != expected_code(version, abi):
        problems.append(f"{name} has version code {code}, not {expected_code(version, abi)}")
    native = BADGING_NATIVE.search(badging)
    found = sorted(re.findall(r"'([^']+)'", native.group(1))) if native else []
    wanted = sorted(project.ABI_OFFSETS) if abi is None else [abi]
    if found != wanted:
        problems.append(f"{name} holds native code for {', '.join(found) or 'nothing'}, not {', '.join(wanted)}")
    return problems


def run(command: list[str]) -> tuple[int, str]:
    result = subprocess.run(command, capture_output=True, text=True)
    return result.returncode, result.stdout + result.stderr


def verify(directory: Path = SIGNED_DIRECTORY) -> list[str]:
    version = project.current_version()
    tools = build_tools()
    problems = []
    apks = []
    for name, abi in SIGNED_APKS.items():
        path = directory / name
        if not path.is_file():
            problems.append(f"{name} is missing from {directory}, run just sign-release")
            continue
        apks.append(path)
        status, output = run([str(tools.apksigner), "verify", "--verbose", "--print-certs", str(path)])
        if status != 0:
            problems.append(f"apksigner does not verify {name}: {output.strip()[:300]}")
            continue
        problems += signer_problems(name, output)
        status, badging = run([str(tools.aapt2), "dump", "badging", str(path)])
        if status != 0:
            problems.append(f"aapt2 cannot read {name}")
            continue
        problems += badging_problems(name, badging, version, abi)
    checker = load_tool("check-native-symbols.py", "check_native_symbols")
    symbols = directory / SYMBOLS_NAME
    if not symbols.is_file():
        problems.append(f"{SYMBOLS_NAME} is missing from {directory}, run just sign-release")
    elif apks:
        problems += checker.check(apks, symbols)
    problems += verify_bundle(directory, version, checker)
    for name in (APK_MAPPING_NAME, BUNDLE_MAPPING_NAME):
        if not (directory / name).is_file():
            problems.append(f"{name} is missing from {directory}, run just sign-release")
    if not problems:
        problems += staged_build_problems(directory, checker)
    return problems


def java_tool(name: str) -> Path:
    java_home = os.environ.get("JAVA_HOME")
    if java_home and (Path(java_home) / "bin" / name).is_file():
        return Path(java_home) / "bin" / name
    found = shutil.which(name)
    if found is None:
        raise RuntimeError(f"no {name} in JAVA_HOME or on PATH, it comes with the JDK")
    return Path(found)


def bundle_signature_problems(bundle: Path) -> list[str]:
    status, output = run([str(java_tool("jarsigner")), "-verify", "-verbose", str(bundle)])
    if status != 0 or "jar verified." not in output:
        return [f"jarsigner does not verify {bundle.name}: {output.strip()[-300:]}"]
    if "unsigned entries" in output or "jar is unsigned" in output:
        return [f"{bundle.name} has entries that are not covered by its signature"]
    return []


def bundle_certificate_digests(bundle: Path) -> list[str]:
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.serialization import pkcs7
    digests = []
    with zipfile.ZipFile(bundle) as archive:
        for name in archive.namelist():
            if re.fullmatch(r"META-INF/[^/]+\.(RSA|DSA|EC)", name):
                for certificate in pkcs7.load_der_pkcs7_certificates(archive.read(name)):
                    digests.append(certificate.fingerprint(hashes.SHA256()).hex())
    return digests


def protobuf_fields(data: bytes) -> list[tuple[int, int | bytes]]:
    fields = []
    index = 0
    while index < len(data):
        key, index = varint(data, index)
        number, kind = key >> 3, key & 7
        if kind == 0:
            value, index = varint(data, index)
        elif kind == 2:
            length, index = varint(data, index)
            value, index = data[index:index + length], index + length
            if index > len(data):
                raise ValueError("truncated length delimited field")
        elif kind == 1:
            value, index = data[index:index + 8], index + 8
        elif kind == 5:
            value, index = data[index:index + 4], index + 4
        else:
            raise ValueError(f"unsupported protobuf wire type {kind}")
        fields.append((number, value))
    return fields


def varint(data: bytes, index: int) -> tuple[int, int]:
    result = 0
    shift = 0
    while True:
        if index >= len(data):
            raise ValueError("truncated varint")
        byte = data[index]
        index += 1
        result |= (byte & 0x7F) << shift
        if byte < 0x80:
            return result, index
        shift += 7


def manifest_attributes(manifest: bytes) -> dict[str, str]:
    element = next((value for number, value in protobuf_fields(manifest) if number == 1), None)
    if not isinstance(element, bytes):
        raise ValueError("the bundle manifest has no root element")
    attributes = {}
    for number, value in protobuf_fields(element):
        if number != 4 or not isinstance(value, bytes):
            continue
        fields = dict((field, content) for field, content in protobuf_fields(value) if field in (2, 3))
        name, text = fields.get(2), fields.get(3)
        if isinstance(name, bytes) and isinstance(text, bytes):
            attributes[name.decode("utf-8")] = text.decode("utf-8")
    return attributes


def bundle_manifest_problems(name: str, attributes: dict[str, str], version: Version) -> list[str]:
    problems = []
    if attributes.get("package") != project.PACKAGE_NAME:
        problems.append(f"{name} is package {attributes.get('package')}")
    if attributes.get("versionName") != version.name:
        problems.append(f"{name} is version {attributes.get('versionName')}, not {version.name}")
    if attributes.get("versionCode") != str(version.code):
        problems.append(f"{name} has version code {attributes.get('versionCode')}, not {version.code}")
    return problems


def verify_bundle(directory: Path, version: Version, checker) -> list[str]:
    bundle = directory / BUNDLE_NAME
    symbols = directory / SYMBOLS_NAME
    if not bundle.is_file() or not symbols.is_file():
        return [f"{BUNDLE_NAME} or {SYMBOLS_NAME} is missing from {directory}, run just sign-release"]
    problems = bundle_signature_problems(bundle)
    if problems:
        return problems
    digests = bundle_certificate_digests(bundle)
    if digests != [RELEASE_CERTIFICATE_SHA256]:
        problems.append(f"{BUNDLE_NAME} is signed with {', '.join(digests) or 'no certificate'}, not only the Play "
                        f"upload certificate {RELEASE_CERTIFICATE_SHA256}")
    with zipfile.ZipFile(bundle) as archive:
        try:
            attributes = manifest_attributes(archive.read("base/manifest/AndroidManifest.xml"))
        except (KeyError, ValueError) as error:
            return problems + [f"{BUNDLE_NAME} has no readable manifest: {error}"]
    problems += bundle_manifest_problems(BUNDLE_NAME, attributes, version)
    problems += checker.check_bundle(bundle, symbols)
    return problems


SIGNATURE_ENTRY = re.compile(r"^META-INF/([^/]+\.(SF|RSA|DSA|EC)|MANIFEST\.MF)$", re.IGNORECASE)


def payload(package: Path) -> dict[str, tuple[int, int]]:
    with zipfile.ZipFile(package) as archive:
        return {item.filename: (item.CRC, item.file_size) for item in archive.infolist()
                if not item.is_dir() and not SIGNATURE_ENTRY.match(item.filename)}


def payload_differences(unsigned: Path, signed: Path) -> list[str]:
    before, after = payload(unsigned), payload(signed)
    return sorted(name for name in before.keys() | after.keys() if before.get(name) != after.get(name))


def staged_build_problems(directory: Path, checker) -> list[str]:
    from releasing import build
    try:
        manifest = build.staged_manifest()
    except RuntimeError as error:
        return [str(error)]
    staged = manifest["files"]
    pairs = {f"apk/app-{abi}-release-unsigned.apk" if abi else "apk/app-universal-release-unsigned.apk": name
             for name, abi in SIGNED_APKS.items()}
    pairs[f"bundle/{build.BUNDLE_NAME}"] = BUNDLE_NAME
    problems = []
    for relative, name in pairs.items():
        if relative not in staged:
            problems.append(f"the staged build has no {relative}")
            continue
        differences = payload_differences(build.STAGING / relative, directory / name)
        if differences:
            problems.append(f"{name} is not the staged {relative} signed: {', '.join(differences[:5])} differ, "
                            f"sign again")
    copies = {"apk/" + build.MAPPING_NAME: APK_MAPPING_NAME, "apk/" + build.SYMBOLS_NAME: SYMBOLS_NAME,
              "bundle/" + build.MAPPING_NAME: BUNDLE_MAPPING_NAME}
    for relative, name in copies.items():
        if build.sha256(directory / name) != staged[relative]["sha256"]:
            problems.append(f"{name} is not the staged build's {relative}, sign again")
    return problems
