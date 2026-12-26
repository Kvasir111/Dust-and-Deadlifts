#!/usr/bin/env python3
"""Run independent preview flows with a private, recoverable emulator snapshot.

Only the primary user of a booted emulator is supported. Never uses pm clear,
uninstall, connectedAndroidTest, or the production package. See development.md.
"""
import argparse
import fcntl
import hashlib
import io
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import shlex
import signal
import subprocess
import sys
import tarfile
import time

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = "com.aft.tracker.preview"
TEST_PACKAGE = PACKAGE + ".test"
RUNNER = TEST_PACKAGE + "/androidx.test.runner.AndroidJUnitRunner"
DIRECTORIES = ("files", "shared_prefs", "databases", "no_backup", "cache")
FLOWS = {
    "platform": "PlatformCompatibilityFlowTest",
    "records": "TrackerFlowTest",
    "imports": "RecordManagementFlowTest",
    "library": "TrainingLibraryFlowTest",
    "holidays": "HolidayThemeTest",
    "manual": "FieldManualFlowTest",
    "wocs": "WocsStudyFlowTest",
    "reliability": "ReliabilityFlowTest",
    "personal": "PersonalToolsFlowTest",
    "testday": "TestDayFlowTest",
}
PERMISSIONS = ["android.permission.ACCESS_COARSE_LOCATION",
               "android.permission.ACCESS_FINE_LOCATION", "android.permission.POST_NOTIFICATIONS"]


def run(args, *, data=None, timeout=120):
    result = subprocess.run([str(a) for a in args], input=data, stdout=subprocess.PIPE,
                            stderr=subprocess.PIPE, timeout=timeout, check=False)
    if result.returncode:
        raise RuntimeError(f"Command failed: {' '.join(map(str, args))}\n"
                           + result.stderr.decode(errors="replace"))
    return result.stdout


def validate_archive(raw):
    """Reject unexpected paths and links before any destructive restore operation."""
    with tarfile.open(fileobj=io.BytesIO(raw)) as archive:
        for member in archive.getmembers():
            path = PurePosixPath(member.name)
            if (path.is_absolute() or ".." in path.parts or not path.parts
                    or path.parts[0] not in DIRECTORIES
                    or not (member.isdir() or member.isfile())):
                raise RuntimeError("Unsafe or unexpected entry in preview snapshot")


def assert_inactive(raw):
    validate_archive(raw)
    with tarfile.open(fileobj=io.BytesIO(raw)) as archive:
        for member in archive.getmembers():
            # Since 0.9 the running workout has its own checkpoint, present only while one exists.
            if member.name.startswith("files/active-workout.json"):
                raise RuntimeError("Preview has an active or paused workout. Finish it before testing.")
            if member.name in ("files/tracker.json", "files/tracker.json.bak", "files/tracker.json.new"):
                profile = json.load(archive.extractfile(member))
                if "activeRuck" not in profile and profile.get("schemaVersion", 0) >= 2:
                    raise RuntimeError("Cannot establish whether the preview has an active workout")
                if profile.get("activeRuck") is not None:
                    raise RuntimeError("Preview has an active or paused workout. Finish it before testing.")


def file_contents(raw):
    with tarfile.open(fileobj=io.BytesIO(raw)) as archive:
        return {m.name: archive.extractfile(m).read() for m in archive.getmembers() if m.isfile()}


def instrumentation_passed(output):
    return (bool(re.search(r"(?m)^OK \([1-9][0-9]* tests?\)\s*$", output))
            and "INSTRUMENTATION_CODE: -1" in output
            and not any(s in output for s in ("FAILURES!!!", "INSTRUMENTATION_FAILED", "Process crashed")))


def fixture():
    return json.dumps({
        "schemaVersion": 6,
        "profile": {"age": 25, "standard": "GENERAL_MALE", "metric": False, "appearance": "DARK"},
        "fitness": [], "eventPractice": [], "body": [], "rucks": [], "activeRuck": None,
        "achievements": {"celebrations": True, "initialized": True, "seenIds": [], "firstBackupAt": None},
        "training": {
            "course": {"name": "WOCS", "runSeconds": 2400, "ruckMeters": 9977.9328,
                       "ruckSeconds": 6300, "ruckLoadPounds": 48.0, "combatAft": False},
            "goals": {"runSeconds": 2400, "ruckSeconds": 6300, "aftPoints": None},
            "audioCues": False, "backupReminders": False, "lastBackupAt": None,
            "readinessDays": 90, "readinessIncludePractice": False,
        },
    }).encode()


class Device:
    def __init__(self, serial):
        self.serial = serial

    def adb(self, *args, **kwargs):
        return run(["adb", "-s", self.serial, *args], **kwargs)

    def shell(self, *args):
        return self.adb("shell", shlex.join(args)).decode().strip()

    def private(self, command, data=None):
        if data is not None:
            # exec-out is an output-only transport; shell -T carries binary stdin.
            return self.adb("shell", "-T", shlex.join(["run-as", PACKAGE, "sh", "-c", command]), data=data)
        return self.adb("exec-out", "run-as", PACKAGE, "sh", "-c", command, data=data)

    def stop(self):
        self.shell("am", "force-stop", TEST_PACKAGE)
        self.shell("am", "force-stop", PACKAGE)

    def archive(self):
        # All names are constants, not caller-controlled shell fragments.
        names = [name for name in DIRECTORIES
                 if self.private(f"if [ -d {name} ]; then echo yes; fi").strip()]
        return self.private("tar -cf - " + " ".join(names)) if names else empty_archive()

    def replace(self, raw):
        validate_archive(raw)
        self.private("rm -rf " + " ".join(DIRECTORIES))
        with tarfile.open(fileobj=io.BytesIO(raw)) as archive:
            # Android's toybox tar rejects a valid archive containing no entries.
            if archive.getmembers():
                self.private("tar -xf -", data=raw)

    def permission_states(self):
        dump = self.shell("dumpsys", "package", PACKAGE)
        sdk = int(self.shell("getprop", "ro.build.version.sdk"))
        states = {}
        for permission in PERMISSIONS:
            if permission.endswith("POST_NOTIFICATIONS") and sdk < 33:
                continue
            match = re.search(re.escape(permission) + r": granted=(true|false), flags=\[([^\]]*)\]", dump)
            # Android can omit the runtime section until the first grant or app
            # launch. Absence means denied, not an untracked permission.
            states[permission] = {"granted": False, "user-set": False, "user-fixed": False}
            if match:
                # Grant/revoke can alter these flags. Other flags are left alone.
                flags = [flag.strip() for flag in match[2].split("|")]
                states[permission] = {"granted": match[1] == "true",
                                      "user-set": "USER_SET" in flags,
                                      "user-fixed": "USER_FIXED" in flags}
        return states

    def restore(self, state, raw):
        # Validate everything before stopping or removing preview data.
        validate_archive(raw)
        if hashlib.sha256(raw).hexdigest() != state["sha256"]:
            raise RuntimeError("Snapshot checksum does not match; refusing restore")
        errors = []

        def attempt(action):
            try:
                action()
                return True
            except (RuntimeError, OSError, subprocess.SubprocessError, tarfile.TarError) as error:
                errors.append(str(error))
                return False

        if attempt(self.stop):
            attempt(lambda: self.replace(raw))
        permissions = state["permissions"]
        if not state.get("previously_installed", True):
            permissions = {p: {"granted": False, "user-set": False, "user-fixed": False}
                           for p in self.permission_states()}
        for permission, values in permissions.items():
            attempt(lambda: self.shell("pm", "grant" if values["granted"] else "revoke", PACKAGE, permission))
            for flag in ("user-set", "user-fixed"):
                attempt(lambda: self.shell("pm", "set-permission-flags" if values[flag] else "clear-permission-flags",
                                           PACKAGE, permission, flag))
        attempt(lambda: self.shell("cmd", "location", "set-location-enabled", state["location"]))
        if state["font_scale"] == "null":
            attempt(lambda: self.shell("settings", "delete", "system", "font_scale"))
        else:
            attempt(lambda: self.shell("settings", "put", "system", "font_scale", state["font_scale"]))
        if errors:
            raise RuntimeError("Restoration incomplete; snapshot retained. " + "; ".join(errors))
        if file_contents(self.archive()) != file_contents(raw):
            raise RuntimeError("Restored preview files do not match the snapshot")
        if self.permission_states() != permissions:
            raise RuntimeError("Preview permissions were not fully restored")
        if (self.shell("cmd", "location", "is-location-enabled") != state["location"]
                or self.shell("settings", "get", "system", "font_scale") != state["font_scale"]):
            raise RuntimeError("Device settings were not fully restored")


def empty_archive():
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w"):
        pass
    return buffer.getvalue()


def verify_apks(aapt, app, tests):
    for path, expected in ((app, PACKAGE), (tests, TEST_PACKAGE)):
        badging = run([aapt, "dump", "badging", path]).decode()
        match = re.search(r"^package: name='([^']+)'", badging)
        if not match or match[1] != expected:
            raise RuntimeError(f"Refusing APK with unexpected application ID: {path}")
    manifest = run([aapt, "dump", "xmltree", tests, "--file", "AndroidManifest.xml"]).decode()
    if not re.search(r'android:targetPackage\([^)]*\)="' + re.escape(PACKAGE) + '"', manifest):
        raise RuntimeError("Test APK does not target the preview package")


def choose_device(serial):
    rows = run(["adb", "devices"]).decode().splitlines()[1:]
    devices = [row.split()[0] for row in rows if len(row.split()) >= 2 and row.split()[1] == "device"]
    if serial is None:
        if len(devices) != 1:
            raise RuntimeError("Start one emulator, or select it with --serial (see adb devices).")
        serial = devices[0]
    if serial not in devices:
        raise RuntimeError("Selected emulator is not connected and ready")
    device = Device(serial)
    if device.shell("getprop", "ro.kernel.qemu") != "1":
        raise RuntimeError("This destructive test runner supports emulators only")
    if device.shell("am", "get-current-user") != "0":
        raise RuntimeError("Switch the emulator to its primary Android user before testing")
    if device.shell("getprop", "sys.boot_completed") != "1":
        raise RuntimeError("Wait for the emulator to finish booting and unlock it")
    return device


def interrupted(signum, frame):
    raise KeyboardInterrupt


def lock_device(serial):
    directory = ROOT / ".local-tools/device-validation-locks"
    directory.mkdir(parents=True, exist_ok=True)
    lock = (directory / hashlib.sha256(serial.encode()).hexdigest()).open("a")
    try:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except BlockingIOError:
        lock.close()
        raise RuntimeError("Another validation/recovery process is using this emulator") from None
    return lock


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", help="adb emulator serial; required if multiple devices are connected")
    parser.add_argument("--flow", choices=FLOWS, action="append", help="repeat to select flows; default: all")
    parser.add_argument("--skip-build", action="store_true", help="use existing preview and test APKs")
    parser.add_argument("--restore", type=Path, metavar="SNAPSHOT_DIRECTORY", help="recover an interrupted run; skips tests")
    args = parser.parse_args()
    os.umask(0o077)
    device = choose_device(args.serial)
    device_lock = lock_device(device.serial)  # Hold until this invocation returns.
    if args.restore:
        state = json.loads((args.restore / "snapshot.json").read_text())
        if state["serial"] != device.serial or state["fingerprint"] != device.shell("getprop", "ro.build.fingerprint"):
            raise RuntimeError("Snapshot belongs to another emulator or system image")
        device.restore(state, (args.restore / "profile.tar").read_bytes())
        print("Preview files, permissions and device settings restored. App left stopped.")
        return
    if not args.skip_build:
        subprocess.run([str(ROOT / "gradlew"), "--no-daemon", "-PpreviewBuild=true",
                        ":app:assembleDebug", ":app:assembleDebugAndroidTest", "--console=plain"],
                       cwd=ROOT, check=True)
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    candidates = list((Path(sdk) / "build-tools").glob("*/aapt2")) if sdk else []
    aapt = shutil.which("aapt2") or (str(sorted(candidates)[-1]) if candidates else None)
    if not aapt:
        raise RuntimeError("Set ANDROID_HOME to the Android SDK with build-tools installed")
    app = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
    tests = ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    verify_apks(aapt, app, tests)
    existing = f"package:{PACKAGE}" in device.shell("pm", "list", "packages", PACKAGE).splitlines()
    # Read before stopping or replacing APKs, so an active workout is never interrupted.
    before = device.archive() if existing else empty_archive()
    assert_inactive(before)
    if existing:
        if "RuckService" in device.shell("dumpsys", "activity", "services", PACKAGE):
            raise RuntimeError("Preview tracking service is active. Finish the workout before testing.")
        device.stop()
    original = device.archive() if existing else before
    assert_inactive(original)
    report = ROOT / "app/build/reports/device-validation" / (time.strftime("%Y%m%d-%H%M%S") + "-" + re.sub(r"[^A-Za-z0-9]+", "-", args.serial or "emulator"))
    report.mkdir(parents=True, mode=0o700, exist_ok=False)
    state = {"serial": device.serial, "fingerprint": device.shell("getprop", "ro.build.fingerprint"),
             "sha256": hashlib.sha256(original).hexdigest(), "previously_installed": existing,
             "permissions": device.permission_states() if existing else {},
             "location": device.shell("cmd", "location", "is-location-enabled"),
             "font_scale": device.shell("settings", "get", "system", "font_scale")}
    (report / "profile.tar").write_bytes(original)
    (report / "snapshot.json").write_text(json.dumps(state, indent=2))
    print(f"Private snapshot and test reports: {report}", flush=True)
    signal.signal(signal.SIGTERM, interrupted)
    changed = False
    try:
        changed = True  # Also recover if an install fails after partially succeeding.
        device.adb("install", "-r", str(app))
        device.adb("install", "-r", str(tests))
        if not existing:
            # Newly installed apps have no original permissions; preserve their initial state.
            state["permissions"] = device.permission_states()
            (report / "snapshot.json").write_text(json.dumps(state, indent=2))
        for permission in state["permissions"]:
            device.shell("pm", "clear-permission-flags", PACKAGE, permission, "user-fixed")
            device.shell("pm", "grant", PACKAGE, permission)
        device.shell("cmd", "location", "set-location-enabled", "true")
        device.shell("input", "keyevent", "KEYCODE_WAKEUP")
        device.shell("wm", "dismiss-keyguard")
        for flow in args.flow or FLOWS:
            print(f"Running {flow}…", flush=True)
            device.stop()
            device.replace(empty_archive())
            device.private("mkdir -p files shared_prefs")
            device.private("cat > files/tracker.json", data=fixture())
            # Keep automatic network checks out of emulator flows.
            device.private("cat > shared_prefs/app_updates.xml", data=(
                b'<?xml version="1.0" encoding="utf-8"?><map><boolean name="automatic" value="false" /></map>'))
            output = device.adb("shell", "am", "instrument", "-w", "-r", "-e", "class",
                                "com.aft.tracker." + FLOWS[flow], RUNNER, timeout=600).decode(errors="replace")
            (report / f"{flow}.log").write_text(output)
            if not instrumentation_passed(output):
                raise RuntimeError(f"{flow} failed; see {report / (flow + '.log')}")
            screenshots = report / flow
            screenshots.mkdir()
            with tarfile.open(fileobj=io.BytesIO(device.archive())) as archive:
                for member in archive.getmembers():
                    if member.isfile() and PurePosixPath(member.name).parent == PurePosixPath("cache") and member.name.endswith(".png"):
                        (screenshots / PurePosixPath(member.name).name).write_bytes(archive.extractfile(member).read())
            print(f"PASS {flow}", flush=True)
    finally:
        if changed:
            # A second Ctrl-C should not interrupt restoration. SIGKILL/disconnection
            # still require the persisted --restore command below.
            signal.signal(signal.SIGINT, signal.SIG_IGN)
            signal.signal(signal.SIGTERM, signal.SIG_IGN)
            try:
                device.restore(state, original)
            except BaseException:
                print(f"RESTORE REQUIRED: python3 scripts/test_device.py --serial {device.serial} --restore {report}", file=sys.stderr)
                raise
            print("Preview files, permissions and device settings restored; preview left stopped.", flush=True)
    print("All selected flows passed. Private recovery snapshot retained in the report directory.")


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, subprocess.SubprocessError, OSError, ValueError, tarfile.TarError, KeyboardInterrupt) as error:
        print(f"Device validation stopped: {error or 'interrupted'}", file=sys.stderr)
        sys.exit(1)
