# Calm Aquarium

A 4K aquarium for the NVIDIA Shield TV Pro, made for falling asleep to. Open it and tropical fish fill the
screen, with whale song drifting over soft underwater sound. Kotlin, Jetpack Compose for TV and AndroidX Media3.
No account, no analytics, one permission (internet).

## Install

Every push builds the app: open the latest run on `main` under **Actions** and download `calm-apks`. Or build it
yourself with the Android 37 SDK and JDK 17 or newer (`./gradlew assembleRelease`). Then:

```sh
adb connect <shield-ip>        # Shield: Settings > Device Preferences > Developer options > Network debugging
adb install -r app-release.apk
```

The release build is signed with a debug key, which is fine for your own Shield but not for a store.

## Remote

| Key | What it does |
|---|---|
| OK | Show the controls: pause, sleep timer, brightness, whales, water, screen off |
| Left / Right | Previous / next view |
| Up / Down | Brighter / dimmer |
| Back | Hide the controls, or leave the app |
| Any key on a black screen | Wake it (the press does nothing else) |

## How it works

**Film.** Eight UHD clips play as one playlist in a single ExoPlayer, in a new order each time. The 60 fps ones run at
half speed, which is calmer and still smooth. The last frame of
each clip dissolves into the next, which looks like a crossfade but needs only one 4K decoder.

**Sound.** Two independent layers with their own volume. Water crossfades into itself without end. Whale songs fade
in and out with 25 seconds of rest between them. Neither is tied to the film, so the combination keeps changing.

**Downloading.** The first clip starts as soon as the measured speed says it will not stutter, and the others join as
they finish. Once all are saved (about 240 MB), the network is never needed again.

**Overnight.** Playback errors are retried with back-off, and leaving the app releases every decoder. Controls vanish after
10 seconds, the picture drifts within a hidden 1.2% margin, and brightness eases to 60% of your setting after 10
untouched minutes. A paused screen fades to black after 5 minutes. When the sleep timer ends the app holds a black
screen, so the system screensaver cannot light up the room. This lowers the OLED burn-in risk; nothing can remove
it, so prefer a low brightness or **Screen off** for whole nights.

## Your own clips and sounds

Everything is listed in [`aquarium.json`](app/src/main/assets/aquarium.json); add as many as you like. Any HTTPS host works
if it reports a file size and supports range requests. Use 3840x2160 HEVC, or 8-bit VP9, at about 15-25 Mbps;
avoid AV1 and 10-bit VP9 on the Shield. Set `speed` to 0.5 for slow
motion if the footage is 60 fps. Give a changed file a new URL, since the URL is the cache key.

```sh
python3 tools/check_media.py             # checks every link, format and duration, and measures loudness
tools/tv_smoke_test.sh app-release.apk   # drives the app by remote, then again with no network
```

The clips stream from Wikimedia Commons. Host your own copies before giving the app to other people: Commons is not a
video CDN.

## Credits

All from Wikimedia Commons, unmodified files; the app slows and dissolves the clips and mixes the sounds as it plays.

| Clip | By |
|---|---|
| [Yellow boxfish, Red Sea](https://commons.wikimedia.org/wiki/File:Yellow_Boxfish_Jordan_2022.webm) | JensLallensack, CC BY-SA 4.0 |
| [Anthias and sea fan](https://commons.wikimedia.org/wiki/File:Fish_in_California_Academy_of_Sciences_-_Steinhart_Aquarium_1_2024-01-16.webm) | Fastily, CC BY-SA 4.0 |
| [Coral garden](https://commons.wikimedia.org/wiki/File:California_Academy_of_Sciences_-_Steinhart_Aquarium_7_2024-01-16.webm) | Fastily, CC BY-SA 4.0 |
| [Hogfish close up](https://commons.wikimedia.org/wiki/File:Fish_in_California_Academy_of_Sciences_-_Steinhart_Aquarium_2_2024-01-16.webm) | Fastily, CC BY-SA 4.0 |
| [Anemone shrimp](https://commons.wikimedia.org/wiki/File:California_Academy_of_Sciences_-_Steinhart_Aquarium_2_2024-01-16.webm) | Fastily, CC BY-SA 4.0 |
| [Frogfish](https://commons.wikimedia.org/wiki/File:California_Academy_of_Sciences_-_Steinhart_Aquarium_9_2024-01-16.webm) | Fastily, CC BY-SA 4.0 |
| [Sea nettles](https://commons.wikimedia.org/wiki/File:Jellyfish_at_Monterey_Bay_Aquarium_6_2024-01-11.webm) | Fastily, CC BY-SA 4.0 |
| [Moon jellies](https://commons.wikimedia.org/wiki/File:Jellyfish_at_Monterey_Bay_Aquarium_1_2024-01-11.webm) | Fastily, CC BY-SA 4.0 |

| Sound | By |
|---|---|
| Humpback song, New Caledonia [2009](https://commons.wikimedia.org/wiki/File:Humpback-Whale-Song-on-the-Southern-Ocean-Feeding-Grounds-Implications-for-Cultural-Transmission-pone.0079422.s005.oga) and [2010](https://commons.wikimedia.org/wiki/File:Humpback-Whale-Song-on-the-Southern-Ocean-Feeding-Grounds-Implications-for-Cultural-Transmission-pone.0079422.s003.oga) | Garland E, Gedamke J, Rekdahl M, Noad M, Garrigue C, Gales N, CC BY 2.5 |
| [Underwater sound of a river](https://commons.wikimedia.org/wiki/File:Underwater_sound_of_a_river.mp3) | Thomas Bresson, CC BY 4.0 |
