package com.parkpilot.calm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.parkpilot.calm.playback.AquariumViewModel
import com.parkpilot.calm.ui.AquariumScreen
import com.parkpilot.calm.ui.CalmTheme

class MainActivity : ComponentActivity() {
    private val aquarium: AquariumViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CalmTheme { AquariumScreen(aquarium, onExit = ::finish) } }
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
