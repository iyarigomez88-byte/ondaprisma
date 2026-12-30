"""Regression coverage for SDK Manager identifiers without downloading SDKs."""
import importlib.util
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("doctor", ROOT / "scripts/doctor.py")
doctor = importlib.util.module_from_spec(spec)
spec.loader.exec_module(doctor)


class SdkTests(unittest.TestCase):
    def test_project_uses_dotted_api_37(self):
        self.assertEqual(doctor.required_sdk(ROOT), "37.0")

    def test_sdk_versions(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "app").mkdir()
            gradle = root / "app/build.gradle.kts"
            for source, expected in [
                ("android { compileSdk = 37 }", "37.0"),
                ("android { compileSdk { version = release(36) { minorApiLevel = 1 } } }", "36.1"),
                ("android { compileSdk = 36 }", "36"),
                ("android { compileSdk { version = release(37) { minorApiLevel = 2 } } }", "37.2"),
                ("android { compileSdk { version = preview(\"Future\") } }", None),
            ]:
                with self.subTest(source=source):
                    gradle.write_text(source)
                    self.assertEqual(doctor.required_sdk(root), expected)

    def test_checks_exact_platform_jar(self):
        with tempfile.TemporaryDirectory() as tmp:
            sdk = Path(tmp)
            for name in ["android-37", "android-37.0"]:
                (sdk / "platforms" / name).mkdir(parents=True)
            (sdk / "platforms/android-37/android.jar").touch()
            self.assertFalse(doctor.platform_installed(sdk, "37.0"))
            (sdk / "platforms/android-37.0/android.jar").touch()
            self.assertTrue(doctor.platform_installed(sdk, "37.0"))


if __name__ == "__main__":
    unittest.main()
