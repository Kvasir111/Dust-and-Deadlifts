"""Host-side regression checks for the device runner's destructive boundaries."""
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import tarfile
import tempfile
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location("device_runner", Path(__file__).parents[1] / "test_device.py")
runner = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(runner)


def archive(entries):
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w") as tar:
        for name, content in entries.items():
            info = tarfile.TarInfo(name)
            info.size = len(content)
            tar.addfile(info, io.BytesIO(content))
    return buffer.getvalue()


class RestoreDevice(runner.Device):
    def __init__(self):
        super().__init__("emulator-test")
        self.commands = []
        self.raw = archive({"files/before-import.json": b"test-created recovery file"})

    def shell(self, *args):
        self.commands.append(args)
        if args == ("cmd", "location", "is-location-enabled"):
            return "false"
        if args == ("settings", "get", "system", "font_scale"):
            return "null"
        return ""

    def private(self, command, data=None):
        self.commands.append(command)
        if command == "tar -xf -":
            self.raw = data
        return b""

    def archive(self):
        return self.raw

    def permission_states(self):
        return {}


class SafetyTests(unittest.TestCase):
    def test_active_and_paused_workouts_are_refused(self):
        for active in ({"running": True}, {"running": False}):
            for name in ("tracker.json", "tracker.json.bak", "tracker.json.new"):
                with self.subTest(active=active, name=name), self.assertRaises(RuntimeError):
                    runner.assert_inactive(archive({"files/" + name: json.dumps({"activeRuck": active}).encode()}))

    def test_unreadable_or_incomplete_profile_is_not_overwritten(self):
        for content in (b"invalid", b'{"schemaVersion":6}'):
            with self.subTest(content=content), self.assertRaises((RuntimeError, ValueError)):
                runner.assert_inactive(archive({"files/tracker.json": content}))

    def test_empty_and_inactive_snapshots_are_supported(self):
        runner.assert_inactive(runner.empty_archive())
        with self.assertRaises(RuntimeError):
            runner.assert_inactive(archive({"files/active-workout.json": b'{}'}))
        runner.assert_inactive(archive({"files/tracker.json": b'{"schemaVersion":6,"activeRuck":null}'}))

    def test_restore_rejects_paths_outside_known_private_directories(self):
        for name in ("../tracker.json", "/files/tracker.json", "files/../../escape", "lib/library.so"):
            with self.subTest(name=name), self.assertRaises(RuntimeError):
                runner.validate_archive(archive({name: b"test"}))

    def test_restore_rejects_links(self):
        buffer = io.BytesIO()
        with tarfile.open(fileobj=buffer, mode="w") as tar:
            info = tarfile.TarInfo("files/link")
            info.type = tarfile.SYMTYPE
            info.linkname = "/data/data/com.aft.tracker"
            tar.addfile(info)
        with self.assertRaises(RuntimeError):
            runner.validate_archive(buffer.getvalue())

    def test_checksum_failure_does_not_stop_or_modify_device(self):
        device = RestoreDevice()
        with self.assertRaises(RuntimeError):
            device.restore({"sha256": "incorrect"}, runner.empty_archive())
        self.assertEqual([], device.commands)

    def test_restore_removes_new_files_and_restores_all_saved_files(self):
        device = RestoreDevice()
        raw = archive({"files/tracker.json": b"original", "files/before-import.json": b"original recovery",
                       "databases/work.db": b"original database", "shared_prefs/settings.xml": b"original preferences"})
        state = {"sha256": hashlib.sha256(raw).hexdigest(), "permissions": {}, "location": "false", "font_scale": "null"}
        device.restore(state, raw)
        self.assertEqual(runner.file_contents(raw), runner.file_contents(device.raw))
        removal = "rm -rf " + " ".join(runner.DIRECTORIES)
        self.assertIn(removal, device.commands)
        self.assertLess(device.commands.index(removal), device.commands.index("tar -xf -"))
        self.assertIn(("settings", "delete", "system", "font_scale"), device.commands)
        self.assertFalse(any("com.aft.tracker" == part for command in device.commands
                             if isinstance(command, tuple) for part in command))

    def test_bad_restore_is_reported(self):
        device = RestoreDevice()
        device.archive = lambda: archive({"files/tracker.json": b"incorrect"})
        raw = runner.empty_archive()
        with self.assertRaisesRegex(RuntimeError, "do not match"):
            device.restore({"sha256": hashlib.sha256(raw).hexdigest(), "permissions": {},
                            "location": "false", "font_scale": "null"}, raw)

    def test_empty_profile_does_not_feed_empty_tar_to_android(self):
        device = RestoreDevice()
        device.replace(runner.empty_archive())
        self.assertIn("rm -rf " + " ".join(runner.DIRECTORIES), device.commands)
        self.assertNotIn("tar -xf -", device.commands)

    def test_instrumentation_requires_junit_success_and_runner_completion(self):
        success = "OK (1 test)\n\nINSTRUMENTATION_CODE: -1\n"
        self.assertTrue(runner.instrumentation_passed(success))
        self.assertTrue(runner.instrumentation_passed(success.replace("1 test", "12 tests")))
        for output in ("", "OK (1 test)", "FAILURES!!!\nINSTRUMENTATION_CODE: -1",
                       success + "Process crashed", "OK (0 tests)\nINSTRUMENTATION_CODE: -1"):
            with self.subTest(output=output):
                self.assertFalse(runner.instrumentation_passed(output))

    def test_production_apk_is_rejected_before_install(self):
        with patch.object(runner, "run", return_value=b"package: name='com.aft.tracker'"):
            with self.assertRaisesRegex(RuntimeError, "unexpected application ID"):
                runner.verify_apks("aapt2", "app.apk", "tests.apk")

    def test_test_apk_target_is_checked_even_if_label_mentions_preview(self):
        output = [b"package: name='com.aft.tracker.preview'", b"package: name='com.aft.tracker.preview.test'",
                  b'android:label="com.aft.tracker.preview"\nandroid:targetPackage(0x01010021)="com.aft.tracker"']
        with patch.object(runner, "run", side_effect=output):
            with self.assertRaisesRegex(RuntimeError, "does not target"):
                runner.verify_apks("aapt2", "app.apk", "tests.apk")

    def test_physical_device_is_refused(self):
        with patch.object(runner, "run", return_value=b"List of devices attached\nphysical\tdevice\n"), \
             patch.object(runner.Device, "shell", return_value="0"):
            with self.assertRaisesRegex(RuntimeError, "emulators only"):
                runner.choose_device("physical")

    def test_permissions_missing_from_dump_are_denied_not_skipped(self):
        device = runner.Device("emulator-test")
        with patch.object(device, "shell", side_effect=["requested permissions only", "37"]):
            states = device.permission_states()
        self.assertEqual(set(runner.PERMISSIONS), set(states))
        self.assertTrue(all(not state["granted"] for state in states.values()))

    def test_notification_permission_is_not_touched_below_api_33(self):
        device = runner.Device("emulator-test")
        with patch.object(device, "shell", side_effect=["", "26"]):
            states = device.permission_states()
        self.assertEqual(set(runner.PERMISSIONS[:2]), set(states))

    def test_file_restore_failure_still_restores_global_settings(self):
        device = RestoreDevice()
        raw = runner.empty_archive()
        with patch.object(device, "replace", side_effect=RuntimeError("extraction failed")):
            with self.assertRaisesRegex(RuntimeError, "Restoration incomplete"):
                device.restore({"sha256": hashlib.sha256(raw).hexdigest(), "permissions": {},
                                "location": "false", "font_scale": "null"}, raw)
        self.assertIn(("cmd", "location", "set-location-enabled", "false"), device.commands)
        self.assertIn(("settings", "delete", "system", "font_scale"), device.commands)

    def test_two_runners_cannot_modify_the_same_emulator(self):
        with tempfile.TemporaryDirectory() as directory, patch.object(runner, "ROOT", Path(directory)):
            first = runner.lock_device("emulator-test")
            try:
                with self.assertRaisesRegex(RuntimeError, "Another validation"):
                    runner.lock_device("emulator-test")
            finally:
                first.close()
            with runner.lock_device("emulator-test"):
                pass


if __name__ == "__main__":
    unittest.main()
