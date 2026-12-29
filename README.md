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

## Your own music

Copy music onto the Shield and it plays instead of the whales and water, on a loop, with a crossfade at the join.
Open the app once first, so that the folder exists. Then:

```sh
adb push "my music.mp3" /sdcard/Android/data/com.parkpilot.calm/files/music/
```

Close and reopen the app. Several files play in name order; delete them to get the whales back. Updating the app keeps
them, uninstalling removes them. Do not commit music to this repository: it is public, and so is everything in it.

## Remote

| Key | What it does |
|---|---|
| OK | Show the controls: pause, sleep timer, brightness, sound levels, screen off |
| Left / Right | Previous / next view |
| Up / Down | Brighter / dimmer |
| Back | Hide the controls, or leave the app |
| Any key on a black screen | Wake it (the press does nothing else) |

## How it works

**Film.** One 4K film of five minutes and 21 seconds, in thirteen views that dissolve into each other. The last dissolves
into the first, so it repeats without a visible join. It is 10-bit HEVC at 25 fps, and the app switches the TV to 50 Hz so that motion is
even. Once saved, it starts from a different view each time.

**Sound.** Two independent layers with their own volume. Water crossfades into itself without end. Whale songs fade
in and out with 25 seconds of rest between them. Neither is tied to the film, so the combination keeps changing.

**Downloading.** The film streams from this repository's [releases](https://github.com/ParkPilot-AI/Calm/releases) and is
saved as it plays. It starts as soon as the measured speed says it will not stutter; until then the sound plays over a painted
tank. Once saved, the network is never needed again. Keep about 3 GB free on the Shield, because the app uses at most half of
the free space.

**Overnight.** Playback errors are retried with back-off, and leaving the app releases every decoder. Controls vanish after
10 seconds, the picture drifts within a hidden 1.2% margin, and brightness eases to 60% of your setting after 10
untouched minutes. A paused screen fades to black after 5 minutes. When the sleep timer ends the app holds a black
screen, so the system screensaver cannot light up the room. This lowers the OLED burn-in risk; nothing can remove
it, so prefer a low brightness or **Screen off** for whole nights.

## Changing the film

The edit list is [`film/film.json`](film/film.json). Change it, give it a new `tag`, and push to `main`: the **Film** workflow renders the 4K
master and publishes it as a release. Then copy the new link, length and chapters (printed in the workflow log) into
[`aquarium.json`](app/src/main/assets/aquarium.json), which also lists the sounds. To render on your own machine:

```sh
film/fetch.sh sources
film/render.py sources aquarium-4k.mp4        # add --draft for a quick 540p preview
```

Clips must be at least 3840x2160 and eight seconds long. Every source frame is kept and played at 25 fps, so 30 fps clips
run slightly slow and 60 fps clips in slow motion.

```sh
python3 tools/check_media.py             # checks the links, format and length, and measures loudness
tools/tv_smoke_test.sh app-release.apk   # drives the app by remote, then again with no network
```

## Credits

The film is edited from these videos under the [Pexels License](https://www.pexels.com/license/), which allows them to be used in a
new work but not passed on as single clips.

| View | By |
|---|---|
| [Clownfish](https://www.pexels.com/video/30868944/) | Cesar Casanova |
| [Anthias](https://www.pexels.com/video/36350215/) | Magda Ehlers |
| [Open reef](https://www.pexels.com/video/5358755/) | Adrien JACTA |
| [Yellow tang](https://www.pexels.com/video/3610326/) | Magda Ehlers |
| [Bannerfish](https://www.pexels.com/video/20615960/) | Engin Akyurt |
| [Soft corals](https://www.pexels.com/video/13195059/) | Magda Ehlers |
| [Purple queens](https://www.pexels.com/video/13195055/) | Magda Ehlers |
| [Under the ledge](https://www.pexels.com/video/37630204/) | Jun Ho Lee |
| [Coral shelf](https://www.pexels.com/video/15639225/) | Magda Ehlers |
| [Pink coral](https://www.pexels.com/video/34917976/) | Magda Ehlers |
| [Coral garden](https://www.pexels.com/video/10106606/) | Magda Ehlers |
| [Reef at night](https://www.pexels.com/video/2863422/) | Ben Gibbs |
| [Batfish](https://www.pexels.com/video/36350936/) | Engin Akyurt |

The sounds are from Wikimedia Commons.

| Sound | By |
|---|---|
| Humpback song, New Caledonia [2009](https://commons.wikimedia.org/wiki/File:Humpback-Whale-Song-on-the-Southern-Ocean-Feeding-Grounds-Implications-for-Cultural-Transmission-pone.0079422.s005.oga) and [2010](https://commons.wikimedia.org/wiki/File:Humpback-Whale-Song-on-the-Southern-Ocean-Feeding-Grounds-Implications-for-Cultural-Transmission-pone.0079422.s003.oga) | Garland E, Gedamke J, Rekdahl M, Noad M, Garrigue C, Gales N, CC BY 2.5 |
| [Underwater sound of a river](https://commons.wikimedia.org/wiki/File:Underwater_sound_of_a_river.mp3) | Thomas Bresson, CC BY 4.0 |
