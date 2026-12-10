from contextlib import redirect_stdout
import io
import os
from pathlib import Path
import tempfile
import unittest
from unittest import mock

from build_dependencies import common
from build_dependencies.values import PINNED_NDK_VERSION


def make_ndk(path):
    path.mkdir(parents=True)
    (path / "ndk-build").write_text("#!/bin/sh\n")
    return path


class NdkResolutionTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="ndk-test-")
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name).resolve()
        self.project = self.root / "project"
        self.project.mkdir()
        self.enterContext(mock.patch.object(common, "PROJECT_ROOT", self.project))
        self.enterContext(mock.patch.object(common, "selected_ndk_path", None))
        self.stdout = self.enterContext(redirect_stdout(io.StringIO()))
        self.option_ndk = make_ndk(self.root / "option-ndk")
        self.environment_ndk = make_ndk(self.root / "environment-ndk")

    def pinned(self, sdk_name):
        return make_ndk(self.root / sdk_name / "ndk" / PINNED_NDK_VERSION)

    def write_local_properties(self, text):
        (self.project / "local.properties").write_text(text)

    def assert_exits_with(self, call, *fragments):
        self.stdout.seek(0)
        self.stdout.truncate()
        with self.assertRaises(SystemExit) as raised:
            call()
        self.assertEqual(raised.exception.code, 1)
        for fragment in fragments:
            self.assertIn(fragment, self.stdout.getvalue())

    def test_option_wins_over_environment_and_pinned_sdk(self):
        sdk = self.root / "sdk"
        self.pinned("sdk")
        path, source = common.resolve_ndk(str(self.option_ndk), {
            "ANDROID_NDK": str(self.environment_ndk), "ANDROID_SDK_ROOT": str(sdk),
        })
        self.assertEqual(path, str(self.option_ndk))
        self.assertIn("--ndk", source)

    def test_environment_wins_over_pinned_sdk(self):
        sdk = self.root / "sdk"
        self.pinned("sdk")
        self.write_local_properties(f"sdk.dir={sdk}\n")
        path, source = common.resolve_ndk(None, {
            "ANDROID_NDK": str(self.environment_ndk), "ANDROID_SDK_ROOT": str(sdk), "ANDROID_HOME": str(sdk),
        })
        self.assertEqual(path, str(self.environment_ndk))
        self.assertIn("ANDROID_NDK", source)

    def test_pinned_version_is_found_through_each_sdk_source(self):
        cases = (
            ("ANDROID_SDK_ROOT", {"ANDROID_SDK_ROOT": "{sdk}"}, None),
            ("ANDROID_HOME", {"ANDROID_HOME": "{sdk}"}, None),
            ("sdk.dir in local.properties", {}, "sdk.dir={sdk}\n"),
        )
        for name, environment, properties in cases:
            with self.subTest(source=name):
                sdk = self.root / name.replace(" ", "-")
                expected = self.pinned(sdk.name)
                (self.project / "local.properties").unlink(missing_ok=True)
                if properties:
                    self.write_local_properties("#sdk.dir=/nowhere\n" + properties.format(sdk=sdk))
                environment = {key: value.format(sdk=sdk) for key, value in environment.items()}
                path, source = common.resolve_ndk(None, environment)
                self.assertEqual(path, str(expected))
                self.assertIn(PINNED_NDK_VERSION, source)
                self.assertIn(name, source)

    def test_sdk_sources_are_tried_in_order_and_skip_an_sdk_without_the_pinned_version(self):
        root_sdk = self.root / "root-sdk"
        home_sdk = self.root / "home-sdk"
        properties_sdk = self.root / "properties-sdk"
        self.pinned("home-sdk")
        self.pinned("properties-sdk")
        self.write_local_properties(f"sdk.dir={properties_sdk}\n")
        make_ndk(root_sdk / "ndk" / "27.0.0")
        path, source = common.resolve_ndk(None, {
            "ANDROID_SDK_ROOT": str(root_sdk), "ANDROID_HOME": str(home_sdk),
        })
        self.assertEqual(path, str(home_sdk / "ndk" / PINNED_NDK_VERSION))
        self.assertIn("ANDROID_HOME", source)
        self.pinned("root-sdk")
        path, source = common.resolve_ndk(None, {
            "ANDROID_SDK_ROOT": str(root_sdk), "ANDROID_HOME": str(home_sdk),
        })
        self.assertEqual(path, str(root_sdk / "ndk" / PINNED_NDK_VERSION))
        self.assertIn("ANDROID_SDK_ROOT", source)

    def test_local_properties_value_is_unescaped_and_relative_to_the_project(self):
        sdk = self.root / "escaped sdk"
        expected = self.pinned(sdk.name)
        self.write_local_properties(f"sdk.dir = {str(sdk).replace(' ', chr(92) + ' ')}\n")
        self.assertEqual(common.resolve_ndk(None, {})[0], str(expected))
        relative = self.pinned("project/relative-sdk")
        self.write_local_properties("sdk.dir=relative-sdk\n")
        self.assertEqual(common.resolve_ndk(None, {})[0], str(relative))

    def test_local_properties_sdk_dir_is_unescaped_and_resolved_against_the_project(self):
        self.assertIsNone(common.local_properties_sdk_dir())
        self.write_local_properties("sdk.dir=\n")
        self.assertIsNone(common.local_properties_sdk_dir())
        self.write_local_properties("sdk.dir=relative\\ sdk\n")
        self.assertEqual(common.local_properties_sdk_dir(), str(self.project / "relative sdk"))
        self.write_local_properties(f"sdk.dir={self.root / 'absolute'}\n")
        self.assertEqual(common.local_properties_sdk_dir(), str(self.root / "absolute"))

    def test_explicit_path_is_made_absolute(self):
        self.addCleanup(os.chdir, Path.cwd())
        os.chdir(self.root)
        path, _ = common.resolve_ndk("option-ndk", {})
        self.assertEqual(path, str(self.option_ndk))

    def test_bad_explicit_path_errors_without_falling_through(self):
        sdk = self.root / "sdk"
        self.pinned("sdk")
        without_ndk_build = self.root / "empty-ndk"
        without_ndk_build.mkdir()
        missing = self.root / "missing-ndk"
        for bad, fragment in ((missing, "does not exist"), (without_ndk_build, "ndk-build")):
            with self.subTest(path=bad.name, source="option"):
                self.assert_exits_with(
                    lambda: common.resolve_ndk(str(bad), {"ANDROID_NDK": str(self.environment_ndk)}),
                    "--ndk", fragment, str(bad),
                )
            with self.subTest(path=bad.name, source="environment"):
                self.assert_exits_with(
                    lambda: common.resolve_ndk(None, {"ANDROID_NDK": str(bad), "ANDROID_SDK_ROOT": str(sdk)}),
                    "ANDROID_NDK", fragment, str(bad),
                )

    def test_nothing_available_resolves_to_none_and_find_ndk_path_errors(self):
        self.write_local_properties(f"sdk.dir={self.root / 'empty-sdk'}\n")
        environment = {"ANDROID_SDK_ROOT": str(self.root / "missing-sdk"), "ANDROID_NDK": ""}
        self.assertEqual(common.resolve_ndk(None, environment), (None, None))
        with mock.patch.dict(os.environ, environment):
            os.environ.pop("ANDROID_HOME", None)
            self.assert_exits_with(common.find_ndk_path, "--ndk", PINNED_NDK_VERSION)
            self.assert_exits_with(common.get_toolchain, "--ndk", PINNED_NDK_VERSION)
        self.assertIsNone(common.selected_ndk_path)

    def test_every_reader_uses_the_selected_ndk(self):
        common.select_ndk(str(self.option_ndk))
        with mock.patch.dict(os.environ, {"ANDROID_NDK": str(self.environment_ndk)}):
            self.assertEqual(common.find_ndk_path(), str(self.option_ndk))
            self.assertEqual(
                common.get_toolchain(), str(self.option_ndk / "build" / "cmake" / "android.toolchain.cmake"))
            libraries = self.option_ndk / "toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib"
            libraries.mkdir(parents=True)
            self.assertEqual(common.get_shared_cpp_libs_path(), str(libraries))

    def test_find_ndk_path_resolves_once_when_nothing_was_selected(self):
        with mock.patch.dict(os.environ, {"ANDROID_NDK": str(self.environment_ndk)}):
            self.assertEqual(common.find_ndk_path(), str(self.environment_ndk))
            os.environ["ANDROID_NDK"] = str(self.option_ndk)
            self.assertEqual(common.find_ndk_path(), str(self.environment_ndk))


if __name__ == "__main__":
    unittest.main()
