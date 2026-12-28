# Calm

Looping nature scenes with sound for falling asleep to, built for the NVIDIA Shield TV Pro.
Kotlin, Jetpack Compose for TV and AndroidX Media3. No account, no analytics, one permission (internet).

## Install

Needs Android Studio with the Android 37 SDK, or just a JDK (17 or newer) and that SDK.

```sh
./gradlew assembleRelease
adb connect <shield-ip>        # Shield: Settings > Device Preferences > Developer options > Network debugging
adb install -r app/build/outputs/apk/release/app-release.apk
```

Every push also builds the APKs: open the latest run under **Actions** and download `calm-apks`.
The release build is signed with a debug key, which is fine for your own Shield but not for a store.

## Remote

| Key | While a scene is playing |
|---|---|
| OK | Show the controls: pause, sleep timer, brightness, sound, screen off |
| Left / Right | Previous / next scene |
| Up / Down | Brighter / dimmer |
| Play/Pause, Next, Previous | As labelled |
| Back | Hide the controls, then return to the scenes |
| Any key on a black screen | Wake it (the press does nothing else) |

## How it works

**Downloading.** `LoopDownloader` saves the whole file into a Media3 `SimpleCache`, last megabyte first
because that is where the index often sits. `VideoLoop` starts early only if the measured speed says the
rest will arrive in time; otherwise the sound plays over a painted scene until the loop is saved. Player
and downloader share the cache with `FLAG_BLOCK_ON_CACHE`, so no byte is fetched twice. After that the
network is never needed. The cache takes at most 6 GB, and at most half the free space, dropping the least
recently used scene first.

**Looping.** One ExoPlayer with `REPEAT_MODE_ONE`, which buffers the restart before the end arrives. If a clip
was not cut as a loop (`"seamless": false`), its last frame is held and dissolved into the new pass. The sound is
separate: two audio players take turns with a six-second equal-power crossfade.

**Overnight.** Playback errors are retried with back-off. Leaving the app releases every decoder.

**OLED.** Backgrounds are true black, controls vanish after 10 seconds, the picture drifts slowly within a hidden
1.2% margin, and brightness eases to 60% of your setting after 10 untouched minutes. A paused or waiting screen fades to black
after 5 minutes. When the sleep timer ends the app holds a black screen, so the system screensaver cannot
light up the room. This lowers the burn-in risk; nothing can remove it, so prefer a low brightness or
**Screen off** for whole nights, and leave the TV's own panel care switched on.

If the Shield turns itself off partway through the night, check its sleep and energy saver settings.

## Your own scenes

Scenes live in [`app/src/main/assets/scenes.json`](app/src/main/assets/scenes.json). Any HTTPS host works if it
reports a file size and supports range requests. Give a changed file a new URL, since the URL is the cache key.

- **Video:** 3840x2160 HEVC or VP9, about 15-25 Mbps, 30-120 seconds. The Shield Pro has no AV1 decoder.
- **Sound:** anything ExoPlayer plays; a minute or longer hides the repetition better.
- **`brightness`:** a ceiling from 0.1 to 1, so a bright clip does not light the room.

```sh
tools/make_loop.sh clip.mov loop.mp4     # crossfades the end into the start; then set "seamless": true
python3 tools/check_media.py             # checks every link, format and duration
tools/tv_smoke_test.sh app.apk           # plays a scene, cuts the network, plays it again
```

The bundled scenes are starter content streamed from Wikimedia Commons. **Campfire is 1080p** because no suitable
4K one was available there. Host your own files before giving the app to other people: Commons is
not a video CDN.

## Credits

| Scene | Video | Sound |
|---|---|---|
| Aquarium | [Fastily](https://commons.wikimedia.org/wiki/File:Jellyfish_at_Monterey_Bay_Aquarium_6_2024-01-11.webm), CC BY-SA 4.0 | [Thomas Bresson](https://commons.wikimedia.org/wiki/File:Underwater_sound_of_a_river.mp3), CC BY 4.0 |
| Campfire | [Mostafameraji](https://commons.wikimedia.org/wiki/File:Fire_%D8%A2%D8%AA%D8%B4_07.ogv), CC0 | [Glaneur de sons](https://commons.wikimedia.org/wiki/File:Campfire_sound_ambience.ogg), CC BY 3.0 |
| Thunderstorm | [EpeeForte](https://commons.wikimedia.org/wiki/File:Orage_4K_SlowMotion_17072015_%C3%A0_TROYES.webm), CC BY 3.0 | [Serg Childed](https://commons.wikimedia.org/wiki/File:Summer_thunderstorm_in_the_woods.ogg), CC BY-SA 4.0 |
| Forest Rain | [Missvain](https://commons.wikimedia.org/wiki/File:Fife_Creek_-_January_2023_-_Sarah_Stierch.webm), CC BY 4.0 | [Robert EA Harvey](https://commons.wikimedia.org/wiki/File:Bourne_woods_rain_2020-05-10_0800.mp3), CC BY-SA 4.0 |
| Fireplace | [Fastily](https://commons.wikimedia.org/wiki/File:Fireplace_1_2021-02-14.webm), CC BY-SA 4.0 | [Dma62](https://commons.wikimedia.org/wiki/File:Fire_Crackle.wav), CC0 |
| Ocean Dusk | [Steven Pavlov (senapa)](https://commons.wikimedia.org/wiki/File:2022-08-06,_Pacific_Ocean_sunset_(Ocean_Shores,_Washington),_03.webm), CC BY 3.0 | [Ganesh Mohan T](https://commons.wikimedia.org/wiki/File:Sea_waves.wav), CC BY-SA 4.0 |
