#!/usr/bin/env bash
# Build the signed release APK. Requires JDK 17 + Android SDK 34.
# Set JAVA_HOME / ANDROID_HOME if they are not on PATH / standard locations.
set -euo pipefail
cd "$(dirname "$0")"
if [ ! -f keystore.properties ]; then
  echo "Missing keystore.properties - copy keystore.properties.example and fill it in." >&2
  echo "Create a keystore first:" >&2
  echo "  keytool -genkeypair -v -keystore release.keystore -alias lighttv -keyalg RSA -keysize 2048 -validity 10000" >&2
  exit 1
fi
if [ -x ./gradlew ]; then
  ./gradlew :app:testDebugUnitTest :app:assembleRelease
else
  echo "gradlew not found; using system gradle. Generate the wrapper once with:" >&2
  echo "  gradle wrapper --gradle-version 8.7" >&2
  gradle :app:testDebugUnitTest :app:assembleRelease
fi
echo "APK: app/build/outputs/apk/release/app-release.apk"
echo "Install: adb install -r app/build/outputs/apk/release/app-release.apk"
