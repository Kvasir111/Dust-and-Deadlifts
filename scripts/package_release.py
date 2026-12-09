#!/usr/bin/env python3
"""Validate and package a signed production APK for a manual GitHub release."""
import argparse
import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[1]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--metadata', type=Path, default=ROOT / 'app/build/outputs/apk/release/output-metadata.json', help='APK metadata produced by Gradle or the Android Studio signing wizard')
    metadata = parser.parse_args().metadata.resolve()
    info = json.loads(metadata.read_text())
    if info.get('applicationId') != 'com.aft.tracker' or info.get('variantName') != 'release':
        raise SystemExit('Expected the production release variant; do not distribute a preview or debug APK.')
    elements = info['elements']
    if len(elements) != 1:
        raise SystemExit('Expected one universal APK.')
    item = elements[0]
    version = item['versionName']
    if not re.fullmatch(r'(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)', version):
        raise SystemExit('Use a stable major.minor.patch version.')
    source = metadata.parent / item['outputFile']
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    if not sdk:
        local = ROOT / 'local.properties'
        if local.exists():
            sdk = next((line.split('=',1)[1].strip() for line in local.read_text().splitlines() if line.startswith('sdk.dir=')),None)
    if not sdk:
        raise SystemExit('Set ANDROID_HOME to the SDK path shown in Android Studio.')
    versions = sorted(Path(sdk,'build-tools').glob('*/apksigner'), key=lambda p:tuple(int(x) for x in p.parent.name.split('.') if x.isdigit()))
    if not versions:
        raise SystemExit('Install Android SDK Build Tools in Android Studio.')
    badging = subprocess.run([str(versions[-1].with_name('aapt2')), 'dump', 'badging', str(source)], text=True, capture_output=True)
    package = re.search(r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']*)'", badging.stdout, re.MULTILINE)
    if badging.returncode != 0 or not package or package.groups() != ('com.aft.tracker', str(item['versionCode']), version) or 'application-debuggable' in badging.stdout:
        raise SystemExit('The actual APK package/version does not match its production-release metadata, or the APK is debuggable.')
    verified = subprocess.run([str(versions[-1]),'verify','--verbose','--print-certs',str(source)],text=True,capture_output=True)
    if verified.returncode != 0 or 'CN=Android Debug' in verified.stdout:
        raise SystemExit('The APK is unsigned or debug-signed. Configure your permanent release key first.')
    destination = ROOT / 'app/build/outputs/github'
    destination.mkdir(parents=True,exist_ok=True)
    target = destination / f'Dust-and-Deadlifts-{version}.apk'
    shutil.copyfile(source,target)
    digest = hashlib.sha256(target.read_bytes()).hexdigest()
    checksum = destination / f'{target.name}.sha256'
    checksum.write_text(f'{digest}  {target.name}\n')
    print(f'Release tag: v{version}\nVersion code: {item["versionCode"]}\nUpload APK: {target}\nUpload checksum: {checksum}')
    print(verified.stdout)

if __name__ == '__main__':
    main()
