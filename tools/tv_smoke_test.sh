#!/usr/bin/env bash
# Drives the app with remote-control keys on a TV emulator or a real Shield (adb connect first).
# Proves the central promise: once the film is saved, picture and sound play on with no network.
set -euo pipefail
apk=$1
app=com.parkpilot.calm
mkdir -p shots

key() { echo "key $1"; adb shell input keyevent "$1"; sleep "${2:-1}"; }
shot() { adb exec-out screencap -p > "shots/$1.png"; }
count() { adb logcat -d -s Aquarium:I FilmPlayer:I AudioLayer:I | grep -c "$1" || true; }
wait_for() { # text, seconds, [times]
  for _ in $(seq "$2"); do
    if [ "$(count "$1")" -ge "${3:-1}" ]; then echo "ok: $1"; return; fi
    sleep 1
  done
  echo "::error::Timed out waiting for: $1"
  shot timeout
  adb logcat -d | grep -E "Aquarium|FilmPlayer|AudioLayer|LoopDownloader|ExoPlayer|FATAL" | tail -60
  exit 1
}
launch() { adb shell am start -W -n "$app/.MainActivity" > /dev/null; }
finish() {
  adb shell cmd connectivity airplane-mode disable || true
  adb shell svc wifi enable || true
}
trap finish EXIT

adb uninstall "$app" > /dev/null 2>&1 || true
adb install "$apk"
adb logcat -c
launch
sleep 2
shot 01-filling
wait_for "water: playing" 90
wait_for "whales: playing" 90
wait_for "Now showing" 120
sleep 4
shot 02-playing
wait_for "The film is on disk" 200
adb logcat -c
for i in $(seq 13); do # all the way round, over the join between the last view and the first
  key DPAD_RIGHT 4
  shot "03-view-$(printf %02d "$i")"
done
wait_for "Now showing" 10 13
if [ -n "${WATCH_LOOP:-}" ]; then # the film is over five minutes long
  adb logcat -c
  wait_for "Film restarted" 340
  wait_for "Now showing: Anthias" 30
fi

adb logcat -c
key DPAD_CENTER 1
shot 04-controls
key DPAD_RIGHT
key DPAD_CENTER
wait_for "Sleep timer set to" 5
if [ -n "${WAIT_FOR_TIMER:-}" ]; then # needs a build whose first timer option is 1 minute
  wait_for "Sleep timer finished" 100
  sleep 2
  shot 05-asleep
  adb logcat -c
  key DPAD_CENTER
  wait_for "Now showing" 30
  wait_for "water: playing" 30
  key DPAD_CENTER
  key DPAD_RIGHT
fi
for _ in 1 2 3 4; do key DPAD_RIGHT 0; done
key DPAD_CENTER
wait_for "Screen off, sound on" 5
sleep 1
shot 06-screen-off
adb logcat -c
key DPAD_CENTER
wait_for "Now showing" 30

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
wait_for "The film is on disk" 20
wait_for "water: playing" 20
wait_for "whales: playing" 20
wait_for "Now showing" 60 2
wait_for "water: playing" 60 2
sleep 3
shot 07-offline

echo "The owner's own music (a generated tone here) replaces the whales and water"
adb shell am force-stop "$app"
python3 - <<'P'
import math, struct, wave
with wave.open("tone.wav", "wb") as w:
    w.setparams((1, 2, 16000, 0, "NONE", ""))
    w.writeframes(b"".join(struct.pack("<h", int(3000 * math.sin(i * 0.1))) for i in range(16000 * 30)))
P
adb push tone.wav "/sdcard/Android/data/$app/files/music/tone.wav"
rm tone.wav
adb logcat -c
launch
wait_for "music: playing" 20
wait_for "music: playing" 60 2 # it has crossfaded into itself
if [ "$(count "whales: playing")" != 0 ]; then echo "::error::The whales are still playing"; exit 1; fi
key DPAD_CENTER 1
shot 08-music

if adb logcat -d | grep -A15 "FATAL EXCEPTION" | grep -q "$app"; then
  echo "::error::The app crashed"
  adb logcat -d | grep -A40 "FATAL EXCEPTION"
  exit 1
fi
echo "All good"
