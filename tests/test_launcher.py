"""Integration tests for the launcher; no network, installs or real APK writes."""
import json
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LAUNCHER = ROOT / "scripts/ondaprisma.sh"


class LauncherTests(unittest.TestCase):
    def run_cmd(self, *args, env=None, launcher=LAUNCHER, cwd=None):
        return subprocess.run(
            ["bash", str(launcher), *args], cwd=cwd or ROOT.parent,
            env=env, capture_output=True, text=True, timeout=20,
        )

    def test_help_from_other_directory(self):
        result = self.run_cmd("help")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("open-apk", result.stdout)

    def test_unknown_command(self):
        self.assertNotEqual(self.run_cmd("oops").returncode, 0)

    def test_doctor_jvm_json_is_valid(self):
        result = self.run_cmd("doctor", "jvm", "--json")
        self.assertEqual(result.returncode, 0, result.stderr)
        data = json.loads(result.stdout)
        self.assertEqual(data["scope"], "jvm")
        self.assertTrue(any(check["name"] == "Maven" for check in data["checks"]))

    def test_doctor_default_reports_two_scopes(self):
        result = self.run_cmd("doctor")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("Doctor · jvm", result.stdout)
        self.assertIn("Doctor · android", result.stdout)

    def test_termux_build_stops_before_gradle(self):
        env = dict(os.environ, TERMUX_VERSION="test")
        result = self.run_cmd("build", env=env)
        self.assertEqual(result.returncode, 2)
        self.assertIn("no está validada", result.stderr)

    def test_missing_apk_rejected(self):
        env = dict(os.environ, TERMUX_VERSION="test")
        self.assertEqual(self.run_cmd("open-apk", "/missing.apk", env=env).returncode, 2)

    def test_setup_refuses_non_termux(self):
        env = dict(os.environ)
        env.pop("TERMUX_VERSION", None)
        env.pop("PREFIX", None)
        self.assertEqual(self.run_cmd("setup", env=env).returncode, 2)

    def test_test_rejects_extra_arguments(self):
        self.assertEqual(self.run_cmd("test", "--force").returncode, 2)

    def test_update_refuses_non_repo_wrong_origin_branch_and_dirty(self):
        with tempfile.TemporaryDirectory() as directory:
            repo = Path(directory)
            (repo / "scripts").mkdir()
            (repo / "app").mkdir()
            for filename in ["ondaprisma.sh", "doctor.py"]:
                shutil.copy2(ROOT / "scripts" / filename, repo / "scripts")
            (repo / "app/build.gradle.kts").touch()
            launch = repo / "scripts/ondaprisma.sh"
            self.assertIn("checkout Git", self.run_cmd("update", launcher=launch).stderr)
            def git(*args):
                subprocess.run(["git", "-C", str(repo), *args], check=True, capture_output=True)
            git("init", "-b", "main")
            git("remote", "add", "origin", "https://example.invalid/nope")
            self.assertIn("origin no es", self.run_cmd("update", launcher=launch).stderr)
            git("remote", "set-url", "origin", "https://github.com/iyarigomez88-byte/ondaprisma.git")
            self.assertIn("Rama distinta", self.run_cmd("update", launcher=launch).stderr)
            git("symbolic-ref", "HEAD", "refs/heads/develop/prisma-dsp")
            self.assertIn("Hay cambios locales", self.run_cmd("update", launcher=launch).stderr)
            self.assertTrue((repo / "app/build.gradle.kts").exists())

if __name__ == "__main__":
    unittest.main()
