#!/usr/bin/env bash
# Run from any directory; preserve the caller's configured JDK and Android SDK.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
case "${1:-}" in
  '')
    args=(-PpreviewBuild=true :app:testDebugUnitTest :app:assembleDebug :app:lintDebug)
    ;;
  --release)
    args=(:app:testReleaseUnitTest :app:assembleRelease :app:lintRelease)
    ;;
  -h|--help)
    echo 'Usage: scripts/check.sh [--release]'
    echo 'Default: preview debug unit tests, APK and lint. --release checks the release variant.'
    echo 'Uses JAVA_HOME and ANDROID_HOME from your shell; never cleans signed artifacts.'
    exit 0
    ;;
  *) echo 'Usage: scripts/check.sh [--release]' >&2; exit 2 ;;
esac
if (( $# > 1 )); then echo 'Too many arguments' >&2; exit 2; fi
python3 -B -m unittest discover -s scripts/tests -p 'test_*.py'
exec ./gradlew --no-daemon "${args[@]}" --console=plain
