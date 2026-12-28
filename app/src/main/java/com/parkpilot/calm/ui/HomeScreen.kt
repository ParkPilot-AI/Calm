package com.parkpilot.calm.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.parkpilot.calm.data.Scene
import kotlinx.coroutines.delay

private const val IDLE_BEFORE_BLACK_MS = 120_000L

@Composable
fun HomeScreen(scenes: List<Scene>, initialIndex: Int, onOpen: (Scene) -> Unit) {
    var focused by remember { mutableIntStateOf(initialIndex) }
    var keyPresses by remember { mutableIntStateOf(0) }
    var idle by remember { mutableStateOf(false) }
    val initialFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        // The row lays its cards out one frame later than this effect starts.
        repeat(5) {
            if (runCatching { initialFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(50)
        }
    }
    LaunchedEffect(keyPresses) {
        delay(IDLE_BEFORE_BLACK_MS)
        idle = true
    }
    val veil by animateFloatAsState(if (idle) 1f else 0f, tween(if (idle) 3_000 else 300), label = "idle veil")

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val wasIdle = idle
            if (wasIdle) {
                // The key that lights the screen should not also open a scene.
                if (event.type == KeyEventType.KeyUp) {
                    idle = false
                    keyPresses++
                }
            } else if (event.type == KeyEventType.KeyDown) {
                keyPresses++
            }
            wasIdle
        },
    ) {
        Crossfade(scenes[focused], animationSpec = tween(900), label = "backdrop") { scene ->
            SceneArtwork(scene.art, Modifier.fillMaxSize().alpha(0.45f))
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x66000000), 0.45f to Color(0x33000000), 1f to Color(0xF2000000)),
            ),
        )

        // 48 dp and 27 dp keep everything inside the overscan-safe area of older TVs.
        Text("Calm", Modifier.padding(start = 48.dp, top = 32.dp), style = Night.Body)

        Column(Modifier.align(Alignment.BottomStart).padding(bottom = 32.dp)) {
            Column(Modifier.padding(horizontal = 48.dp)) {
                Text(scenes[focused].title, style = Night.Display)
                Text(scenes[focused].subtitle, style = Night.Body)
            }
            Spacer(Modifier.height(20.dp))
            LazyRow(
                state = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex),
                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                itemsIndexed(scenes, key = { _, scene -> scene.id }) { index, scene ->
                    SceneCard(
                        scene = scene,
                        modifier = Modifier
                            .then(if (index == initialIndex) Modifier.focusRequester(initialFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused) focused = index },
                        onClick = { onOpen(scene) },
                    )
                }
            }
        }

        if (veil > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = veil)))
    }
}

@Composable
private fun SceneCard(scene: Scene, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 212.dp, height = 120.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Night.Panel, focusedContainerColor = Night.Panel, contentColor = Night.Text,
            focusedContentColor = Night.Text,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Night.Accent), shape = shape),
        ),
    ) {
        SceneArtwork(scene.art, Modifier.fillMaxSize().alpha(0.8f))
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xCC000000)),
            ),
        )
        Text(scene.title, Modifier.align(Alignment.BottomStart).padding(12.dp), style = Night.Button)
    }
}
