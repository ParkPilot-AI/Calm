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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.parkpilot.calm.media.MediaStack
import com.parkpilot.calm.media.crossfadeGains
import com.parkpilot.calm.media.retryDelayMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Loops one recording with no audible seam. Two players take turns: as one nears its end the
 * other starts from the beginning and they crossfade, so any recording loops smoothly without
 * special editing. Audio and video loop independently, which also hides the repetition.
 */
@OptIn(UnstableApi::class)
class AudioLoop(context: Context, media: MediaStack, private val scope: CoroutineScope) {

    private inner class Deck(context: Context, media: MediaStack) {
        var gain = 0f
        private var failures = 0
        private var recovery: Job? = null

        val player: ExoPlayer = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(media.cached))
            .setLoadControl(DefaultLoadControl.Builder().setTargetBufferBytes(4 * 1024 * 1024).build())
            // Focus is handled once for the whole app; two players would steal it from each other.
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

                override fun onPlayerError(error: PlaybackException) {
                    Log.w("AudioLoop", "Audio error ${error.errorCodeName}", error)
                    recovery?.cancel()
                    recovery = scope.launch {
                        delay(retryDelayMs(failures++))
                        player.prepare()
                    }
                }
            })
        }

        fun cue(url: String) {
            player.setMediaItem(MediaItem.fromUri(url))
            player.playWhenReady = false
            player.prepare()
        }

        fun clear() {
            recovery?.cancel()
            gain = 0f
            player.stop()
            player.clearMediaItems()
        }
    }

    private var front = Deck(context, media)
    private var back = Deck(context, media)
    private var ticker: Job? = null
    private var paused = false
    private var crossfading = false

    /** Overall level, already combining the user's volume with the sleep fade. */
    var level: Float = 1f
        set(value) {
            field = value
            applyVolumes()
        }

    fun play(url: String) {
        stop()
        front.cue(url)
        front.player.playWhenReady = !paused
        ticker = scope.launch {
            val startedAt = System.nanoTime()
            while (isActive) {
                val fadeIn = ((System.nanoTime() - startedAt) / 1e9f / FADE_IN_SECONDS).coerceAtMost(1f)
                step(url, fadeIn)
                delay(if (crossfading || fadeIn < 1f) 40 else 250)
            }
        }
    }

    fun setPaused(value: Boolean) {
        paused = value
        front.player.playWhenReady = !value
        back.player.playWhenReady = !value && crossfading
    }

    fun stop() {
        ticker?.cancel()
        crossfading = false
        front.clear()
        back.clear()
    }

    fun release() {
        stop()
        front.player.release()
        back.player.release()
    }

    private fun step(url: String, fadeIn: Float) {
        val duration = front.player.duration
        if (duration == C.TIME_UNSET) {
            // Length unknown (not prepared yet, or an unusual file): fall back to a plain repeat.
            front.player.repeatMode = Player.REPEAT_MODE_ONE
            front.gain = fadeIn
            applyVolumes()
            return
        }
        front.player.repeatMode = Player.REPEAT_MODE_OFF

        val fade = minOf(CROSSFADE_MS, duration / 4)
        val left = if (front.player.playbackState == Player.STATE_ENDED) 0 else duration - front.player.currentPosition
        if (left <= fade + CUE_AHEAD_MS && back.player.mediaItemCount == 0) back.cue(url)
        if (left <= fade && !crossfading) {
            crossfading = true
            back.player.playWhenReady = !paused
        }

        if (crossfading) {
            val (outgoing, incoming) = crossfadeGains(1f - left.toFloat() / fade)
            front.gain = outgoing
            back.gain = incoming
            if (left <= 0) {
                front.clear()
                front = back.also { back = front }
                front.gain = 1f
                crossfading = false
            }
        } else {
            front.gain = fadeIn
        }
        applyVolumes()
    }

    private fun applyVolumes() {
        front.player.volume = front.gain * level
        back.player.volume = back.gain * level
    }

    private companion object {
        const val CROSSFADE_MS = 6_000L
        const val CUE_AHEAD_MS = 5_000L
        const val FADE_IN_SECONDS = 4f
    }
}
