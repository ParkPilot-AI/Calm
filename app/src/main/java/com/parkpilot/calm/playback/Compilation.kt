package com.parkpilot.calm.playback

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.parkpilot.calm.data.Clip
import com.parkpilot.calm.media.MediaStack
import com.parkpilot.calm.media.retryDelayMs
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** The last picture of one clip, laid over the start of the next and then faded out. */
data class SeamFrame(val bitmap: Bitmap, val fading: Boolean)

/**
 * The rolling film: a playlist in one ExoPlayer, repeating all night.
 *
 * ExoPlayer buffers each clip before the one in front ends, so there is no gap between them. To
 * avoid hard cuts, the final frame of each clip is held and dissolved into the next. That looks
 * like a crossfade without needing a second 4K decoder.
 */
@OptIn(UnstableApi::class)
class Compilation(
    context: Context,
    media: MediaStack,
    private val scope: CoroutineScope,
    private val onFirstFrame: () -> Unit,
    private val onClip: (Clip) -> Unit,
    private val onGaveUp: (String) -> Unit,
) {
    private val player = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(media.cached))
        .setLoadControl(
            // 64 MB of 4K is plenty when the source is local disk, and stays clear of the
            // per-app heap limit on a 3 GB device.
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 50_000, 2_500, 5_000)
                .setTargetBufferBytes(64 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
        )
        .build()

    private val _seam = MutableStateFlow<SeamFrame?>(null)
    val seam: StateFlow<SeamFrame?> = _seam

    private var surface: SurfaceView? = null
    private val clips = mutableListOf<Clip>()
    private var seamJob: Job? = null
    private var skipJob: Job? = null
    private var recoveryJob: Job? = null
    private var failures = 0

    init {
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
        // Sound comes from the audio layers. Skipping the clip's own track saves a decoder.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() = onFirstFrame()

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                    // A clip played to its end proves playback is healthy again.
                    failures = 0
                }
                _seam.value = _seam.value?.copy(fading = true)
            }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                val clip = clips.getOrNull(player.currentMediaItemIndex) ?: return
                Log.i(TAG, "Now showing: ${clip.title}")
                player.setPlaybackSpeed(clip.speed)
                onClip(clip)
            }

            override fun onPlayerError(error: PlaybackException) = recover(error)
        })
    }

    fun attach(view: SurfaceView) {
        surface = view
        player.setVideoSurfaceView(view)
    }

    fun detach(view: SurfaceView) {
        if (surface === view) surface = null
        player.clearVideoSurfaceView(view)
    }

    /** Adds a clip to the end of the film. The first one starts it. */
    fun add(clip: Clip) {
        clips += clip
        player.addMediaItem(MediaItem.fromUri(clip.videoUrl))
        if (clips.size > 1) return
        player.prepare()
        player.play()
        seamJob = scope.launch { watchSeam() }
    }

    /** Dissolves to the clip [offset] places away. */
    fun skip(offset: Int) {
        if (clips.size < 2 || skipJob?.isActive == true) return
        skipJob = scope.launch {
            _seam.value = copyFrame()?.let { SeamFrame(it, fading = false) }
            player.seekTo((player.currentMediaItemIndex + offset).mod(clips.size), 0)
        }
    }

    fun setPaused(paused: Boolean) {
        player.playWhenReady = !paused
    }

    fun release() {
        seamJob?.cancel()
        skipJob?.cancel()
        recoveryJob?.cancel()
        _seam.value = null
        player.release()
    }

    fun seamFinished() {
        _seam.value = null
    }

    private suspend fun watchSeam() {
        var captured = false
        while (true) {
            val duration = player.duration
            // Positions count media time, which runs slower than the clock in slow motion.
            val speed = player.playbackParameters.speed
            val captureAt = (CAPTURE_AT_MS * speed).toLong()
            val left = if (duration == C.TIME_UNSET) Long.MAX_VALUE else duration - player.currentPosition
            when {
                !player.isPlaying || duration < MIN_DISSOLVE_DURATION_MS -> delay(500)
                left > captureAt -> {
                    captured = false
                    delay(((left - captureAt) / speed).toLong().coerceIn(20, 1_000))
                }
                !captured -> {
                    captured = true
                    copyFrame()?.let { _seam.value = SeamFrame(it, fading = false) }
                }
                else -> delay(30)
            }
        }
    }

    private suspend fun copyFrame(): Bitmap? {
        val view = surface?.takeIf { it.holder.surface.isValid } ?: return null
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val result = suspendCancellableCoroutine { continuation ->
            try {
                PixelCopy.request(view, bitmap, { continuation.resume(it) }, Handler(Looper.getMainLooper()))
            } catch (e: IllegalArgumentException) {
                // The surface went away between the check and the request.
                continuation.resume(PixelCopy.ERROR_SOURCE_INVALID)
            }
        }
        return bitmap.takeIf { result == PixelCopy.SUCCESS }
    }

    /** Restarts after a decoder or I/O error, so one hiccup at 4 a.m. does not end the night. */
    private fun recover(error: PlaybackException) {
        Log.w(TAG, "Video error ${error.errorCodeName}, attempt ${failures + 1}", error)
        _seam.value = null
        if (failures >= MAX_FAILURES) {
            onGaveUp(error.errorCodeName)
            return
        }
        val wait = retryDelayMs(failures++)
        recoveryJob?.cancel()
        recoveryJob = scope.launch {
            delay(wait)
            player.prepare()
        }
    }

    private companion object {
        const val TAG = "Compilation"
        const val MAX_FAILURES = 6
        const val CAPTURE_AT_MS = 250L
        const val MIN_DISSOLVE_DURATION_MS = 4_000L
    }
}
