package com.parkpilot.calm.ui

import android.os.SystemClock
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.parkpilot.calm.media.pixelDrift
import com.parkpilot.calm.playback.AquariumState
import com.parkpilot.calm.playback.AquariumViewModel
import com.parkpilot.calm.playback.Phase
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val CONTROLS_VISIBLE_MS = 10_000L
private const val DRIFT_MARGIN = 0.012f

/** What is written over the picture right now. */
private enum class Overlay { NONE, HINT, CONTROLS }

@Composable
fun AquariumScreen(aquarium: AquariumViewModel, onExit: () -> Unit) {
    val state by aquarium.state.collectAsStateWithLifecycle()
    var overlay by remember { mutableStateOf(Overlay.HINT) }
    var interactions by remember { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }

    // Stays on after the sleep timer too. Pure black on OLED is lights-out, whereas letting the
    // system screensaver start would throw bright photos at a sleeping person.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(overlay, interactions) {
        if (overlay != Overlay.CONTROLS) rootFocus.requestFocus()
        if (overlay != Overlay.NONE) {
            delay(CONTROLS_VISIBLE_MS)
            overlay = Overlay.NONE
        }
    }

    BackHandler {
        when {
            state.dark -> aquarium.wake()
            overlay == Overlay.CONTROLS -> overlay = Overlay.NONE
            else -> onExit()
        }
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.key in SYSTEM_KEYS) return false
        val released = event.type == KeyEventType.KeyUp
        val firstPress = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
        aquarium.touched()

        if (state.dark) {
            // Acting on release means the same press cannot also click a button that just appeared.
            if (released) {
                aquarium.wake()
                overlay = Overlay.HINT
            }
            return true
        }
        interactions++

        when (event.key) {
            Key.MediaPlayPause -> { if (firstPress) aquarium.togglePause(); return true }
            Key.MediaPlay -> { if (firstPress) aquarium.setPaused(false); return true }
            Key.MediaPause, Key.MediaStop -> { if (firstPress) aquarium.setPaused(true); return true }
            Key.MediaNext, Key.MediaFastForward -> { if (firstPress) aquarium.skip(1); return true }
            Key.MediaPrevious, Key.MediaRewind -> { if (firstPress) aquarium.skip(-1); return true }
        }
        if (overlay == Overlay.CONTROLS) return false

        when (event.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA, Key.Menu -> if (released) {
                if (state.phase is Phase.Failed) aquarium.retry() else overlay = Overlay.CONTROLS
            }
            Key.DirectionLeft -> if (firstPress) aquarium.skip(-1)
            Key.DirectionRight -> if (firstPress) aquarium.skip(1)
            Key.DirectionUp -> if (event.type == KeyEventType.KeyDown) {
                aquarium.nudgeBrightness(1)
                overlay = Overlay.HINT
            }
            Key.DirectionDown -> if (event.type == KeyEventType.KeyDown) {
                aquarium.nudgeBrightness(-1)
                overlay = Overlay.HINT
            }
            else -> return false
        }
        return true
    }

    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { onKey(it) }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        Picture(aquarium, state)
        Veil(aquarium, state)

        AnimatedVisibility(
            overlay == Overlay.HINT && !state.dark,
            enter = fadeIn(tween(600)),
            exit = fadeOut(tween(1_200)),
        ) { Hint(state) }

        AnimatedVisibility(
            overlay == Overlay.CONTROLS && !state.dark,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(800)),
        ) {
            Controls(aquarium, state, onScreenOff = {
                overlay = Overlay.NONE
                aquarium.screenOff()
            })
        }
    }
}

/** Volume and power belong to the TV; they must neither wake the screen nor be swallowed. */
private val SYSTEM_KEYS = setOf(Key.VolumeUp, Key.VolumeDown, Key.VolumeMute, Key.Power, Key.Sleep, Key.Back)

/** The video, the dissolve between views and the painted placeholder, drifting together inside a hidden margin. */
@Composable
private fun Picture(aquarium: AquariumViewModel, state: AquariumState) {
    var drift by remember { mutableStateOf(0f to 0f) }
    LaunchedEffect(Unit) {
        val startedAt = SystemClock.elapsedRealtime()
        while (true) {
            drift = pixelDrift(SystemClock.elapsedRealtime() - startedAt)
            delay(5_000)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val marginX = maxWidth * DRIFT_MARGIN
        val marginY = maxHeight * DRIFT_MARGIN
        Box(
            Modifier
                .align(Alignment.Center)
                .requiredSize(maxWidth + marginX * 2, maxHeight + marginY * 2)
                .offset {
                    IntOffset((marginX.toPx() * drift.first).roundToInt(), (marginY.toPx() * drift.second).roundToInt())
                },
        ) {
            // SurfaceView, not TextureView: the Shield draws its UI at 1080p, and only a
            // SurfaceView reaches the display at the video's native 2160p.
            AndroidView(
                factory = { context -> SurfaceView(context).also(aquarium::attachSurface) },
                onRelease = aquarium::detachSurface,
                modifier = Modifier.fillMaxSize(),
            )

            val seam by aquarium.seam.collectAsStateWithLifecycle(null)
            seam?.let { frame ->
                val fade = remember(frame.bitmap) { Animatable(1f) }
                LaunchedEffect(frame) {
                    if (frame.fading) {
                        fade.animateTo(0f, tween(1_800, easing = LinearEasing))
                        aquarium.seamFinished()
                    }
                }
                Image(
                    bitmap = remember(frame.bitmap) { frame.bitmap.asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fade.value },
                )
            }

            val placeholder by animateFloatAsState(
                if (state.phase is Phase.Playing) 0f else 1f, tween(1_500), label = "placeholder",
            )
            if (placeholder > 0f) {
                Box(Modifier.fillMaxSize().alpha(placeholder).background(Night.Black)) {
                    AquariumArtwork(Modifier.fillMaxSize())
                }
            }
        }
        if (state.phase !is Phase.Playing) {
            Text(
                text = when (val phase = state.phase) {
                    is Phase.Preparing ->
                        if (phase.offline) "Waiting for the network" else "Filling the tank  ${phase.percent}%"
                    is Phase.Failed -> "The film can't be played. Press OK to try again."
                    Phase.Playing -> ""
                },
                style = Night.Body.copy(color = Night.Text),
                modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = 48.dp, vertical = 32.dp),
            )
        }
    }
}

/** Black over the picture. This is the brightness control, and on OLED it saves real light output. */
@Composable
private fun Veil(aquarium: AquariumViewModel, state: AquariumState) {
    val light = if (state.dark) 0f else state.brightness * (aquarium.film.brightness) * state.ease
    val shown by animateFloatAsState(light, tween(700), label = "brightness")
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - shown }.background(Night.Black))
}

@Composable
private fun Hint(state: AquariumState) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 48.dp, vertical = 32.dp)) {
            Text(state.chapter?.title ?: "Aquarium", style = Night.Title)
            Text(
                "Brightness ${state.brightness.percent()}   \u2022   OK for controls   \u2022   Left and right change the view",
                style = Night.Body,
            )
        }
    }
}

@Composable
private fun Controls(aquarium: AquariumViewModel, state: AquariumState, onScreenOff: () -> Unit) {
    val firstButton = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstButton.requestFocus() }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000))))
                .padding(start = 48.dp, end = 48.dp, top = 72.dp, bottom = 28.dp),
        ) {
            Text(state.chapter?.title ?: "Aquarium", style = Night.Title)
            Text(statusLine(state), style = Night.Body)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill(if (state.paused) "Play" else "Pause", Modifier.focusRequester(firstButton), aquarium::togglePause)
                Pill("Timer: ${timerLabel(state.timerMinutes)}", onClick = aquarium::cycleTimer)
                Pill("Brightness: ${state.brightness.percent()}", onClick = aquarium::cycleBrightness)
                if (state.hasOwnMusic) {
                    Pill("Music: ${state.music.percent()}", onClick = aquarium::cycleMusic)
                } else {
                    Pill("Whales: ${state.whales.percent()}", onClick = aquarium::cycleWhales)
                    Pill("Water: ${state.water.percent()}", onClick = aquarium::cycleWater)
                }
                Pill("Screen off", onClick = onScreenOff)
            }
            Spacer(Modifier.height(14.dp))
            Text(aquarium.film.credit, style = Night.Small, maxLines = 1)
        }
    }
}

@Composable
private fun Pill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Night.Panel, contentColor = Night.Text,
            focusedContainerColor = Night.PanelFocused, focusedContentColor = Night.Text,
            pressedContainerColor = Night.PanelFocused, pressedContentColor = Night.Text,
        ),
    ) {
        Text(label, Modifier.padding(PaddingValues(horizontal = 18.dp, vertical = 11.dp)), style = Night.Button, maxLines = 1)
    }
}

private fun statusLine(state: AquariumState): String {
    val source = if (state.savedPercent == 100) "Playing from disk" else "Saving the film, ${state.savedPercent}%"
    val left = state.timerLeftMs ?: return "$source   \u2022   Plays all night"
    return "$source   \u2022   Fades out in ${(left + 59_999) / 60_000} min"
}

internal fun timerLabel(minutes: Int): String = when {
    minutes == 0 -> "Off"
    minutes < 60 || minutes % 60 != 0 -> "$minutes min"
    else -> "${minutes / 60} h"
}

private fun Float.percent() = "${(this * 100).roundToInt()}%"
