import base64
import importlib.util
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location("release_automation", Path(__file__).parents[1] / "release_automation.py")
release = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(release)


class ReleaseAutomationTests(unittest.TestCase):
    def fixture(self, root, code=8, version="0.6.1"):
        (root / "app").mkdir(exist_ok=True)
        (root / "docs/releases").mkdir(parents=True, exist_ok=True)
        (root / "app/build.gradle.kts").write_text(f'versionCode = {code}\nversionName = "{version}"\n')
        (root / f"docs/releases/{version}.md").write_text("Release notes\n")

    def test_tag_must_match_source_version_and_have_notes(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.fixture(root)
            self.assertEqual(("0.6.1", 8), release.validate_release(root, "v0.6.1"))
            for tag in ("0.6.1", "v0.6.2", "v00.6.1", "v0.6.1-beta", "v0.6.1;echo unsafe"):
                with self.subTest(tag=tag), self.assertRaises(ValueError):
                    release.validate_release(root, tag)
            (root / "docs/releases/0.6.1.md").write_text(" ")
            with self.assertRaises(ValueError):
                release.validate_release(root, "v0.6.1")

    def test_release_never_overwrites_or_promotes_an_older_version(self):
        release.validate_new_release("v0.6.1", [{"tag_name": "0.6.0"}])
        release.validate_new_release("v0.6.1", [{"tag_name": "v0.7.0", "prerelease": True}])
        for previous in ({"tag_name": "v0.6.1", "draft": True}, {"tag_name": "0.6.1"}, {"tag_name": "v0.7.0"}):
            with self.subTest(previous=previous), self.assertRaises(ValueError):
                release.validate_new_release("v0.6.1", [previous])

    def test_version_code_must_increase(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.fixture(root, code=7, version="0.6.0")
            def git(*args):
                return subprocess.run(["git", *args], cwd=root, check=True, capture_output=True)
            git("init", "-q")
            git("add", ".")
            git("-c", "user.name=Release Test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false", "commit", "-qm", "Fixture")
            git("tag", "v0.6.0")
            with self.assertRaises(ValueError):
                release.validate_history(root, "0.6.1", 7)
            release.validate_history(root, "0.6.1", 8)

    def test_signing_material_is_private_and_existing_config_is_preserved(self):
        environment = {"ANDROID_KEYSTORE_BASE64": base64.b64encode(b"fake test key").decode(),
                       "ANDROID_STORE_PASSWORD": "test-only", "ANDROID_KEY_ALIAS": "key0", "ANDROID_KEY_PASSWORD": "test-only"}
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "repo"; root.mkdir()
            temporary = Path(directory) / "temp"; temporary.mkdir()
            release.provision_signing(root, temporary, environment)
            config = root / "keystore.properties"
            key = temporary / "aft-release-signing/release.jks"
            self.assertEqual(b"fake test key", key.read_bytes())
            self.assertEqual(0o600, key.stat().st_mode & 0o777)
            self.assertEqual(0o600, config.stat().st_mode & 0o777)
            self.assertEqual(0o700, key.parent.stat().st_mode & 0o777)
            before = config.read_bytes()
            with self.assertRaises(ValueError):
                release.provision_signing(root, temporary, environment)
            self.assertEqual(before, config.read_bytes())

    def test_invalid_or_missing_secrets_do_not_create_signing_files(self):
        for environment in ({}, {"ANDROID_KEYSTORE_BASE64": "invalid!", "ANDROID_STORE_PASSWORD": "fake", "ANDROID_KEY_ALIAS": "key0", "ANDROID_KEY_PASSWORD": "fake"}):
            with tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                with self.assertRaises(ValueError):
                    release.provision_signing(root, root, environment)
                self.assertFalse((root / 'keystore.properties').exists())
                self.assertFalse((root / 'aft-release-signing').exists())

    @unittest.skipUnless(shutil.which("java"), "Java is needed for Properties interoperability")
    def test_password_escaping_round_trips_through_java_properties(self):
        password = " leading space\\colon:=#!\n\t\r\f café 🐒"
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            config = root / "fake.properties"
            config.write_text("password=" + release.property_value(password) + "\n", encoding="ascii")
            java = root / "CheckProperties.java"
            java.write_text('''import java.nio.file.*; import java.util.*;
                class CheckProperties { public static void main(String[] args) throws Exception {
                Properties p = new Properties(); try (var in = Files.newInputStream(Path.of(args[0]))) { p.load(in); }
                System.out.print(p.getProperty("password").equals(System.getenv("EXPECTED_TEST_PASSWORD"))); }}''')
            result = subprocess.run(["java", str(java), str(config)], env={**os.environ, "EXPECTED_TEST_PASSWORD": password}, capture_output=True, text=True, check=True)
            self.assertEqual("true", result.stdout)

    def test_different_signing_key_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            sdk = Path(directory)
            signer = sdk / "build-tools/36.0.0/apksigner"
            signer.parent.mkdir(parents=True); signer.touch()
            with patch.object(release.subprocess, "run", return_value=subprocess.CompletedProcess([], 0, "Signer #1 certificate SHA-256 digest: wrong", "")):
                with self.assertRaises(ValueError):
                    release.verify_certificate(Path("fake.apk"), sdk)


if __name__ == "__main__":
    unittest.main()
