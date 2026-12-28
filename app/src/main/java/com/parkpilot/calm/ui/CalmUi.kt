package com.parkpilot.calm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.parkpilot.calm.playback.NightViewModel

@Composable
fun CalmUi(night: NightViewModel) {
    val state by night.state.collectAsStateWithLifecycle()
    CalmTheme {
        Box(Modifier.fillMaxSize().background(Night.Black)) {
            if (state.scene == null) {
                HomeScreen(night.scenes, night.initialSceneIndex, onOpen = night::open)
            } else {
                PlayerScreen(night, state)
            }
        }
    }
}
