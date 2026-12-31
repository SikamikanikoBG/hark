#!/usr/bin/env bash
# Unit tests, Android lint, signed release APK. Stops at the first failure.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$HOME/Android/jdk}" ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/sdk}"
./gradlew --console=plain -q :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
"$ANDROID_HOME/build-tools/37.0.0/apksigner" verify "$apk"
echo "OK $(du -h "$apk" | cut -f1) $apk"
