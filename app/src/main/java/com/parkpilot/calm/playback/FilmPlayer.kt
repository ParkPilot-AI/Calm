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
import com.parkpilot.calm.data.Chapter
import com.parkpilot.calm.data.Film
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

/** The last picture before a jump, laid over the new view and then faded out. */
data class SeamFrame(val bitmap: Bitmap, val fading: Boolean)

/**
 * Plays the film round and round in one ExoPlayer.
 *
 * REPEAT_MODE_ONE buffers the start of the next pass before the current one ends, and the film is
 * edited so that its last frame flows into its first, so the restart cannot be seen. Jumping to
 * another view holds the current frame and dissolves it away, which needs no second 4K decoder.
 */
@OptIn(UnstableApi::class)
class FilmPlayer(
    context: Context,
    media: MediaStack,
    private val scope: CoroutineScope,
    private val onFirstFrame: () -> Unit,
    private val film: Film,
    private val onChapter: (Chapter) -> Unit,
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
    private var chapter = -1
    private var chapterJob: Job? = null
    private var skipJob: Job? = null
    private var recoveryJob: Job? = null
    private var failures = 0

    init {
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
        // Sound comes from the audio layers. A track in the video is ignored.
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
                    // A complete pass proves playback is healthy again.
                    failures = 0
                    Log.i(TAG, "Film restarted")
                }
                _seam.value = _seam.value?.copy(fading = true)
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

    /** Starts the film, [firstChapter] chapters in. */
    fun play(firstChapter: Int) {
        player.setMediaItem(MediaItem.fromUri(film.videoUrl), film.chapters[firstChapter].startMs)
        player.prepare()
        player.play()
        chapterJob = scope.launch {
            while (true) {
                val now = film.chapterAt(player.currentPosition)
                if (now != chapter) {
                    chapter = now
                    Log.i(TAG, "Now showing: ${film.chapters[now].title}")
                    onChapter(film.chapters[now])
                }
                delay(250)
            }
        }
    }

    /** Dissolves to the chapter [offset] places away. */
    fun skip(offset: Int) {
        if (skipJob?.isActive == true) return
        skipJob = scope.launch {
            _seam.value = copyFrame()?.let { SeamFrame(it, fading = false) }
            val target = (film.chapterAt(player.currentPosition) + offset).mod(film.chapters.size)
            player.seekTo(film.chapters[target].startMs)
        }
    }

    fun setPaused(paused: Boolean) {
        player.playWhenReady = !paused
    }

    fun release() {
        chapterJob?.cancel()
        skipJob?.cancel()
        recoveryJob?.cancel()
        _seam.value = null
        player.release()
    }

    fun seamFinished() {
        _seam.value = null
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
        const val TAG = "FilmPlayer"
        const val MAX_FAILURES = 6
    }
}
