#!/usr/bin/env bash
# Drives the app with remote-control keys on a TV emulator or a real Shield (adb connect first).
# Proves the central promise: once a scene is saved, it plays and loops with no network.
set -euo pipefail
apk=$1
app=com.parkpilot.calm
mkdir -p shots

key() { adb shell input keyevent "$1"; sleep "${2:-1}"; }
shot() { adb exec-out screencap -p > "shots/$1.png"; }
wait_for() { # text, seconds
  for _ in $(seq "$2"); do
    if adb logcat -d -s Night:I VideoLoop:I | grep -q "$1"; then echo "ok: $1"; return; fi
    sleep 1
  done
  echo "::error::Timed out waiting for: $1"
  shot timeout
  adb logcat -d | grep -E "Night|VideoLoop|AudioLoop|LoopDownloader|ExoPlayer|AndroidRuntime" | tail -60
  exit 1
}
launch() { adb shell am start -W -n "$app/.MainActivity" > /dev/null; sleep 4; }
finish() {
  adb shell cmd connectivity airplane-mode disable || true
  adb shell svc wifi enable || true
}
trap finish EXIT

adb install -r "$apk"
adb logcat -c
launch
shot 1-home
key DPAD_RIGHT 2
shot 2-home-campfire
key DPAD_CENTER 3
shot 3-preparing
wait_for "campfire is on disk" 180
wait_for "campfire picture is showing" 60
wait_for "Loop restarted" 90
sleep 9
shot 4-playing
key DPAD_CENTER 2
shot 5-controls
key DPAD_RIGHT 1
key DPAD_CENTER 1
shot 6-timer
key BACK 1

echo "Now with no network, from a cold start"
adb shell am force-stop "$app"
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
for _ in $(seq 20); do
  offline=$(adb shell dumpsys connectivity | grep -c "Active default network: none" || true)
  [ "$offline" = 1 ] && break
  sleep 1
done
[ "$offline" = 1 ] || { echo "::error::Could not take the device offline"; exit 1; }
echo "ok: device is offline"
adb logcat -c
launch
key DPAD_CENTER 1
wait_for "campfire is on disk" 20
wait_for "campfire picture is showing" 60
wait_for "Loop restarted" 90
sleep 3
shot 7-offline

if adb logcat -d | grep -A15 "FATAL EXCEPTION" | grep -q "$app"; then
  echo "::error::The app crashed"
  adb logcat -d | grep -A40 "FATAL EXCEPTION"
  exit 1
fi
echo "All good"
