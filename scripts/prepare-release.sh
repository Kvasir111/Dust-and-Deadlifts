#!/bin/sh
set -eu
cd "$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)"
if [ ! -f keystore.properties ]; then
    echo 'Create your permanent signing key in Android Studio, then copy keystore.properties.example to keystore.properties and fill it in locally.' >&2
    echo 'Never commit the keystore or its passwords. See docs/releasing.md for signing and release instructions.' >&2
    exit 1
fi
./gradlew --no-daemon :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease --console=plain
python3 scripts/package_release.py
