import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from releasing import verify  # noqa: E402
from releasing.project import Version  # noqa: E402

PINNED = verify.RELEASE_CERTIFICATE_SHA256
VERSION = Version("3.2.0", 59)


def apksigner_output(*digests: str, v2: bool = True) -> str:
    lines = [f"Verified using v2 scheme (APK Signature Scheme v2): {'true' if v2 else 'false'}"]
    lines += [f"Signer #{index} certificate SHA-256 digest: {digest}" for index, digest in enumerate(digests, 1)]
    return "\n".join(lines)


def badging(code: int, name: str = "3.2.0", abis: str = "'arm64-v8a'",
            package: str = "com.gitlab.mudlej.MjPdfReader") -> str:
    return (f"package: name='{package}' versionCode='{code}' versionName='{name}' platformBuildVersionName='16'\n"
            f"native-code: {abis}\n")


class SignerTest(unittest.TestCase):
    def test_release_certificate_passes(self):
        self.assertEqual(verify.signer_problems("a.apk", apksigner_output(PINNED)), [])

    def test_other_certificate_second_signer_and_missing_v2_fail(self):
        self.assertEqual(len(verify.signer_problems("a.apk", apksigner_output("ab" * 32))), 1)
        self.assertEqual(len(verify.signer_problems("a.apk", apksigner_output(PINNED, PINNED))), 1)
        self.assertEqual(len(verify.signer_problems("a.apk", apksigner_output(PINNED, v2=False))), 1)

    def test_build_tools_37_signer_lines_pass(self):
        output = ("Verified using v2 scheme (APK Signature Scheme v2): true\n"
                  f"V3.0 Signer: certificate SHA-256 digest: {PINNED}")
        self.assertEqual(verify.signer_problems("a.apk", output), [])


class BadgingTest(unittest.TestCase):
    def test_abi_apk_with_its_code_passes(self):
        self.assertEqual(verify.badging_problems("mj-pdf-arm64.apk", badging(2059), VERSION, "arm64-v8a"), [])

    def test_universal_apk_holds_every_abi_with_the_base_code(self):
        every = "'arm64-v8a' 'armeabi-v7a' 'x86' 'x86_64'"
        self.assertEqual(verify.badging_problems("u.apk", badging(59, abis=every), VERSION, None), [])
        self.assertEqual(len(verify.badging_problems("u.apk", badging(59), VERSION, None)), 1)

    def test_wrong_code_name_and_package_fail(self):
        problems = verify.badging_problems("a.apk", badging(2058, name="3.1.0", package="other"), VERSION,
                                           "arm64-v8a")
        self.assertEqual(len(problems), 3)


if __name__ == "__main__":
    unittest.main()
