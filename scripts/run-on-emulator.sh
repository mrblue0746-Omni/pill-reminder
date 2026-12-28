#!/usr/bin/env bash
# Boots an Android emulator (requires KVM / hardware virtualization), installs the debug APK,
# launches the app and saves a screenshot to app/build/outputs/screenshots/emulator.png.
#
# Usage: scripts/run-on-emulator.sh
# Env:   ANDROID_HOME (default $HOME/android-sdk), AVD_NAME (default pillreminder),
#        API_LEVEL (default 33), APK (default app/build/outputs/apk/debug/app-debug.apk)
set -euo pipefail

cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-$HOME/android-sdk}"
AVD_NAME="${AVD_NAME:-pillreminder}"
API_LEVEL="${API_LEVEL:-33}"
APK="${APK:-app/build/outputs/apk/debug/app-debug.apk}"
IMAGE="system-images;android-${API_LEVEL};default;x86_64"
ADB="$SDK/platform-tools/adb"

if [ ! -e /dev/kvm ]; then
  echo "ERROR: /dev/kvm not available. The emulator needs hardware virtualization (KVM)." >&2
  echo "Use the JVM screenshot test instead: ./gradlew testDebugUnitTest --tests 'com.omnipill.app.ScreenshotTest'" >&2
  exit 1
fi

if [ ! -x "$SDK/emulator/emulator" ] || [ ! -d "$SDK/system-images/android-${API_LEVEL}/default/x86_64" ]; then
  yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" "emulator" "$IMAGE"
fi

if ! "$SDK/cmdline-tools/latest/bin/avdmanager" list avd 2>/dev/null | grep -q "Name: ${AVD_NAME}$"; then
  echo no | "$SDK/cmdline-tools/latest/bin/avdmanager" create avd -n "$AVD_NAME" -k "$IMAGE" -d pixel --force
fi

"$SDK/emulator/emulator" -avd "$AVD_NAME" -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 2048 >/tmp/emulator.log 2>&1 &
EMU_PID=$!
trap 'kill $EMU_PID 2>/dev/null || true' EXIT

"$ADB" wait-for-device
echo "Waiting for boot..."
until [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
  sleep 2
done

"$ADB" install -r "$APK"
"$ADB" shell am start -n com.omnipill.app.debug/com.omnipill.app.MainActivity
sleep 3
mkdir -p app/build/outputs/screenshots
"$ADB" exec-out screencap -p > app/build/outputs/screenshots/emulator.png
echo "Screenshot saved to $(pwd)/app/build/outputs/screenshots/emulator.png"
