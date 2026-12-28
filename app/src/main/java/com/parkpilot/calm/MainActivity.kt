package com.parkpilot.calm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.parkpilot.calm.playback.NightViewModel
import com.parkpilot.calm.ui.CalmUi

class MainActivity : ComponentActivity() {
    private val night: NightViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CalmUi(night) }
    }

    override fun onStart() {
        super.onStart()
        night.onStart()
    }

    override fun onStop() {
        super.onStop()
        night.onStop()
    }
}
