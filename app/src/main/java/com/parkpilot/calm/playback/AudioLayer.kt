package com.parkpilot.calm.playback

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.parkpilot.calm.data.Track
import com.parkpilot.calm.media.MediaStack
import com.parkpilot.calm.media.crossfadeGains
import com.parkpilot.calm.media.retryDelayMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One layer of the soundscape, cycling through its recordings all night with no audible seams.
 *
 * With [restMs] at 0, two players take turns and crossfade, which makes any recording endless:
 * that is the water. With a rest, each recording fades in, fades out and is followed by a pause:
 * that is the whales, who sound far more natural when they come and go.
 */
@OptIn(UnstableApi::class)
class AudioLayer(
    private val name: String,
    context: Context,
    media: MediaStack,
    private val scope: CoroutineScope,
    private val restMs: Long = 0,
) {
    private inner class Deck(context: Context, media: MediaStack) {
        var gain = 0f
        var trackGain = 1f
        private var failures = 0
        private var recovery: Job? = null

        val player: ExoPlayer = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, media.cached)))
            .setLoadControl(DefaultLoadControl.Builder().setTargetBufferBytes(2 * 1024 * 1024).build())
            // Focus is handled once for the whole app; several players would steal it from each other.
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                false,
            )
            .build()

        init {
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) failures = 0
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) Log.i(TAG, "$name: playing")
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "$name: ${error.errorCodeName}", error)
                    recovery?.cancel()
                    recovery = scope.launch {
                        delay(retryDelayMs(failures++))
                        player.prepare()
                    }
                }
            })
        }

        fun cue(track: Track, play: Boolean) {
            trackGain = track.gain
            player.setMediaItem(MediaItem.fromUri(track.url))
            player.playWhenReady = play
            player.prepare()
        }

        fun clear() {
            recovery?.cancel()
            gain = 0f
            player.stop()
            player.clearMediaItems()
        }
    }

    private val tracks = mutableListOf<Track>()
    private var index = 0
    private var front = Deck(context, media)
    private var back = Deck(context, media)
    private var ticker: Job? = null
    private var paused = false
    private var crossfading = false
    private var firstPass = true
    private var restedMs = 0L

    /** Overall level, already combining the user's setting with the sleep fade. */
    var level: Float = 1f
        set(value) {
            field = value
            applyVolumes()
        }

    /** Adds a recording that is now on disk. The first one starts the layer. */
    fun add(track: Track) {
        tracks += track
        if (tracks.size > 1) return
        front.cue(track, play = !paused)
        ticker = scope.launch {
            while (isActive) {
                val wait = if (front.gain < 1f) 40L else 250L
                step(wait)
                delay(wait)
            }
        }
    }

    fun setPaused(value: Boolean) {
        paused = value
        front.player.playWhenReady = !value
        back.player.playWhenReady = !value && crossfading
    }

    fun release() {
        ticker?.cancel()
        front.clear()
        back.clear()
        front.player.release()
        back.player.release()
    }

    private fun step(elapsedMs: Long) {
        if (front.player.mediaItemCount == 0) return rest(elapsedMs)

        val position = front.player.currentPosition
        val duration = front.player.duration
        val fadeIn = if (firstPass || restMs > 0) (position / FADE_IN_MS).coerceIn(0f, 1f) else 1f
        val left = when {
            front.player.playbackState == Player.STATE_ENDED -> 0
            duration == C.TIME_UNSET -> Long.MAX_VALUE
            else -> duration - position
        }
        val fade = if (duration == C.TIME_UNSET) FADE_MS else minOf(FADE_MS, duration / 4).coerceAtLeast(1)

        if (restMs > 0) {
            front.gain = minOf(fadeIn, (left.toFloat() / fade).coerceIn(0f, 1f))
            if (left <= 0) {
                front.clear()
                restedMs = 0
            }
        } else {
            crossfade(left, fade, fadeIn)
        }
        applyVolumes()
    }

    private fun rest(elapsedMs: Long) {
        if (paused) return
        restedMs += elapsedMs
        if (restedMs >= restMs) front.cue(nextTrack(), play = true)
    }

    private fun crossfade(left: Long, fade: Long, fadeIn: Float) {
        if (left <= fade + CUE_AHEAD_MS && back.player.mediaItemCount == 0) back.cue(nextTrack(), play = false)
        if (left <= fade && !crossfading) {
            crossfading = true
            back.player.playWhenReady = !paused
        }
        if (!crossfading) {
            front.gain = fadeIn
            return
        }
        val (outgoing, incoming) = crossfadeGains(1f - left.toFloat() / fade)
        front.gain = outgoing
        back.gain = incoming
        if (left <= 0) {
            front.clear()
            front = back.also { back = front }
            front.gain = 1f
            crossfading = false
            firstPass = false
        }
    }

    private fun nextTrack(): Track {
        index = (index + 1) % tracks.size
        return tracks[index]
    }

    private fun applyVolumes() {
        front.player.volume = front.gain * front.trackGain * level
        back.player.volume = back.gain * back.trackGain * level
    }

    private companion object {
        const val TAG = "AudioLayer"
        const val FADE_MS = 6_000L
        const val FADE_IN_MS = 4_000f
        const val CUE_AHEAD_MS = 5_000L
    }
}
