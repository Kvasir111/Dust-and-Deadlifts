#!/usr/bin/env python3
"""Validate a release tag and provision temporary signing files on GitHub runners."""
import argparse
import base64
import binascii
import os
from pathlib import Path
import re
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]
SIGNING_CERTIFICATE = (ROOT / ".github/release-signing.sha256").read_text().strip()


def version_fields(source):
    names = re.findall(r'^\s*versionName\s*=\s*"([^"]+)"', source, re.MULTILINE)
    codes = re.findall(r'^\s*versionCode\s*=\s*(\d+)\s*$', source, re.MULTILINE)
    if len(names) != 1 or len(codes) != 1 or int(codes[0]) < 1:
        raise ValueError("Expected exactly one versionName and positive versionCode")
    return names[0], int(codes[0])


def release_version(tag):
    if not re.fullmatch(r'v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)', tag):
        raise ValueError("Use a stable release tag such as v0.6.1")
    return tag[1:]


def validate_release(root, tag):
    version = release_version(tag)
    name, code = version_fields((root / "app/build.gradle.kts").read_text())
    if name != version:
        raise ValueError("Tag must match versionName in app/build.gradle.kts")
    notes = root / f"docs/releases/{version}.md"
    if not notes.is_file() or not notes.read_text().strip():
        raise ValueError(f"Write release notes in docs/releases/{version}.md first")
    return version, code


def validate_history(root, version, code):
    tags = subprocess.check_output(["git", "tag", "--list"], cwd=root, text=True).splitlines()
    def numbers(name):
        return tuple(map(int, name.removeprefix("v").split(".")))
    older = [tag for tag in tags if re.fullmatch(r'v?\d+\.\d+\.\d+', tag) and numbers(tag) < numbers(version)]
    if older:
        previous = max(older, key=numbers)
        source = subprocess.check_output(["git", "show", f"{previous}:app/build.gradle.kts"], cwd=root, text=True)
        _, previous_code = version_fields(source)
        if code <= previous_code:
            raise ValueError(f"versionCode must exceed {previous_code} from {previous}")


def property_value(value):
    """Encode raw secrets for Java Properties.load(InputStream), including Unicode."""
    encoded = []
    raw = value.encode("utf-16-be")
    for byte_index in range(0, len(raw), 2):
        unit = int.from_bytes(raw[byte_index:byte_index + 2], "big")
        char = chr(unit)
        if char in "\\ =:#!":
            encoded.append("\\" + char)
        elif 33 <= unit <= 126:
            encoded.append(char)
        else:
            encoded.append(f"\\u{unit:04x}")
    return "".join(encoded)


def validate_new_release(tag, releases):
    version = tuple(map(int, release_version(tag).split(".")))
    for release in releases:
        if release.get("tag_name") == tag:
            raise ValueError("This tag already has a release or draft; refusing to overwrite it")
        name = release.get("tag_name", "")
        if not release.get("draft") and not release.get("prerelease") and re.fullmatch(r'v?\d+\.\d+\.\d+', name):
            if tuple(map(int, name.removeprefix("v").split("."))) >= version:
                raise ValueError("The new version must be newer than every published stable release")


def provision_signing(root, temporary, environment):
    keys = ("ANDROID_KEYSTORE_BASE64", "ANDROID_STORE_PASSWORD", "ANDROID_KEY_ALIAS", "ANDROID_KEY_PASSWORD")
    if any(not environment.get(key) for key in keys):
        raise ValueError("Configure all four ANDROID_* signing secrets in GitHub Actions")
    target = root / "keystore.properties"
    directory = temporary / "aft-release-signing"
    if target.exists() or directory.exists():
        raise ValueError("Signing files already exist; refusing to replace them")
    try:
        material = base64.b64decode("".join(environment[keys[0]].split()), validate=True)
    except (ValueError, binascii.Error):
        raise ValueError("ANDROID_KEYSTORE_BASE64 is not valid Base64") from None
    if not material:
        raise ValueError("The encoded keystore is empty")
    directory.mkdir(mode=0o700)
    key = directory / "release.jks"
    try:
        with key.open("xb") as output:
            key.chmod(0o600)
            output.write(material)
        values = {"storeFile": str(key), "storePassword": environment[keys[1]],
                  "keyAlias": environment[keys[2]], "keyPassword": environment[keys[3]]}
        with target.open("x", encoding="ascii") as output:
            target.chmod(0o600)
            output.write("".join(f"{name}={property_value(value)}\n" for name, value in values.items()))
    except BaseException:
        target.unlink(missing_ok=True)
        shutil.rmtree(directory)
        raise


def verify_certificate(apk, sdk):
    tools = sorted((sdk / "build-tools").glob("*/apksigner"), key=lambda p: tuple(int(n) for n in re.findall(r'\d+', p.parent.name)))
    if not tools:
        raise ValueError("Android Build Tools with apksigner are required")
    result = subprocess.run([str(tools[-1]), "verify", "--print-certs", str(apk)], capture_output=True, text=True)
    digests = re.findall(r'certificate SHA-256 digest: ([0-9a-f]+)', result.stdout)
    if result.returncode or digests != [SIGNING_CERTIFICATE]:
        raise ValueError("APK certificate does not match the established Dust & Deadlifts release key")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("validate", "signing", "cleanup", "verify"))
    parser.add_argument("value", nargs="?")
    args = parser.parse_args()
    if args.command == "validate":
        version, code = validate_release(ROOT, args.value or "")
        validate_history(ROOT, version, code)
        print(f"Release v{version}, version code {code}: metadata and notes validated")
    elif args.command == "verify":
        version, _ = validate_release(ROOT, args.value or "")
        sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
        if not sdk:
            raise ValueError("Set ANDROID_HOME to the Android SDK")
        verify_certificate(ROOT / f"app/build/outputs/github/Dust-and-Deadlifts-{version}.apk", Path(sdk))
        print("Release signing certificate matches previous installations")
    else:
        if os.environ.get("GITHUB_ACTIONS") != "true" or not os.environ.get("RUNNER_TEMP"):
            raise ValueError("Signing provisioning/cleanup is restricted to GitHub Actions runners")
        temporary = Path(os.environ["RUNNER_TEMP"])
        if args.command == "signing":
            os.umask(0o077)
            provision_signing(ROOT, temporary, os.environ)
            print("Temporary signing files created")
        else:
            directory = temporary / "aft-release-signing"
            if directory.exists():
                (ROOT / "keystore.properties").unlink(missing_ok=True)
                shutil.rmtree(directory)
            print("Temporary signing files removed")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.SubprocessError) as error:
        raise SystemExit(str(error)) from None
