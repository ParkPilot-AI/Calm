package com.parkpilot.calm

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.parkpilot.calm.media.showsEvenly
import com.parkpilot.calm.playback.AquariumViewModel
import com.parkpilot.calm.ui.AquariumScreen
import com.parkpilot.calm.ui.CalmTheme

class MainActivity : ComponentActivity() {
    private val aquarium: AquariumViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        matchDisplayTo(aquarium.film.fps)
        setContent { CalmTheme { AquariumScreen(aquarium, onExit = ::finish) } }
    }

    /**
     * Asks the TV for a refresh rate the film divides into evenly. The Shield normally outputs 60 Hz,
     * on which 25 fps footage visibly judders; at 50 Hz every frame is shown for exactly as long.
     */
    private fun matchDisplayTo(fps: Int) {
        @Suppress("DEPRECATION") // Activity.getDisplay() needs API 30, and this app supports 28.
        val display = windowManager.defaultDisplay
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .filter { showsEvenly(fps, it.refreshRate) }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.modeId == current.modeId || showsEvenly(fps, current.refreshRate)) return
        Log.i("MainActivity", "Switching the display from ${current.refreshRate} to ${best.refreshRate} Hz")
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    override fun onStart() {
        super.onStart()
        aquarium.onStart()
    }

    override fun onStop() {
        super.onStop()
        aquarium.onStop()
    }
}
