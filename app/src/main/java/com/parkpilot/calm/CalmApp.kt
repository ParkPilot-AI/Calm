package com.parkpilot.calm

import android.app.Application
import com.parkpilot.calm.data.Scene
import com.parkpilot.calm.data.SceneCatalog
import com.parkpilot.calm.data.Settings
import com.parkpilot.calm.media.LoopDownloader
import com.parkpilot.calm.media.MediaStack

/** Small enough to wire by hand: one of each, created on first use. */
class CalmApp : Application() {
    val settings by lazy { Settings(this) }
    val media by lazy { MediaStack(this) }
    val downloader by lazy { LoopDownloader(media) }
    val scenes: List<Scene> by lazy {
        SceneCatalog.parse(assets.open("scenes.json").bufferedReader().use { it.readText() })
    }
}
