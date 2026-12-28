package com.parkpilot.calm.playback

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import android.view.SurfaceView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.parkpilot.calm.CalmApp
import com.parkpilot.calm.data.Scene
import com.parkpilot.calm.media.DownloadState
import com.parkpilot.calm.media.canStartEarly
import com.parkpilot.calm.media.nightDim
import com.parkpilot.calm.media.sleepFade
import com.parkpilot.calm.media.stillFade
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Phase {
    /** Sound may already be playing; the picture is still downloading. */
    data class Preparing(val percent: Int, val offline: Boolean) : Phase
    data object Playing : Phase
    data class Failed(val reason: String) : Phase
}

data class NightState(
    val scene: Scene? = null,
    val phase: Phase = Phase.Preparing(0, offline = false),
    val savedToDisk: Boolean = false,
    val paused: Boolean = false,
    val brightness: Float = 0.5f,
    val volume: Float = 0.75f,
    val timerMinutes: Int = 0,
    val timerLeftMs: Long? = null,
    /** Black picture with the sound still going. */
    val screenOff: Boolean = false,
    /** The sleep timer has finished: silent, black, decoders idle. */
    val asleep: Boolean = false,
    /** Combined sleep-timer fade and overnight dimming, 0..1. */
    val ease: Float = 1f,
) {
    val dark: Boolean get() = screenOff || asleep
}

@OptIn(ExperimentalCoroutinesApi::class)
class NightViewModel(app: Application) : AndroidViewModel(app) {

    private val calm = app as CalmApp
    private val settings = calm.settings
    val scenes: List<Scene> = calm.scenes

    private val _state = MutableStateFlow(
        NightState(
            brightness = settings.brightness,
            volume = settings.volume,
            timerMinutes = settings.timerMinutes,
        ),
    )
    val state: StateFlow<NightState> = _state.asStateFlow()

    private val video = MutableStateFlow<VideoLoop?>(null)
    val seam = video.flatMapLatest { it?.seam ?: flowOf(null) }

    private var audio: AudioLoop? = null
    private var surface: SurfaceView? = null
    private var session: Job? = null
    private var clock: Job? = null
    private var timerEndsAt = 0L
    private var lastInputAt = SystemClock.elapsedRealtime()
    private var pausedByFocus = false

    val initialSceneIndex: Int
        get() = scenes.indexOfFirst { it.id == settings.lastSceneId }.coerceAtLeast(0)

    // region Scenes

    fun open(scene: Scene) {
        settings.lastSceneId = scene.id
        val keepTimer = _state.value.scene != null
        _state.update {
            it.copy(
                scene = scene, phase = Phase.Preparing(0, offline = false), savedToDisk = false,
                paused = false, screenOff = false, asleep = false, ease = 1f,
            )
        }
        lastInputAt = SystemClock.elapsedRealtime()
        if (!keepTimer) startTimer(_state.value.timerMinutes)
        startSession(scene)
        startClock()
    }

    fun step(offset: Int) {
        val current = scenes.indexOf(_state.value.scene).takeIf { it >= 0 } ?: return
        open(scenes[(current + offset).mod(scenes.size)])
    }

    fun retry() {
        _state.value.scene?.let(::open)
    }

    fun close() {
        releasePlayers()
        _state.update { it.copy(scene = null, timerLeftMs = null, screenOff = false, asleep = false, paused = false) }
    }

    private fun startSession(scene: Scene) {
        session?.cancel()
        requestFocus()
        val audioLoop = audio ?: AudioLoop(getApplication(), calm.media, viewModelScope).also { audio = it }
        audioLoop.stop()
        audioLoop.setPaused(false)
        applyLevel()
        video.value?.stop()

        session = viewModelScope.launch {
            launch {
                // Sound files are small, so wait for the whole file, then play it from disk.
                val result = calm.downloader.download(scene.audioUrl)
                    .first { it is DownloadState.Complete || it is DownloadState.Failed }
                if (result is DownloadState.Complete) audioLoop.play(scene.audioUrl)
                else Log.w(TAG, "No sound for ${scene.id}: $result")
            }

            var started = false
            calm.downloader.download(scene.videoUrl).collect { progress ->
                when (progress) {
                    is DownloadState.Progress -> {
                        val early = canStartEarly(
                            progress.bytes, progress.total, progress.bytesPerSecond, scene.videoDurationMs,
                        )
                        if (!started && early) {
                            started = true
                            startVideo(scene)
                        }
                        setPreparing((progress.bytes * 100 / progress.total).toInt(), offline = false)
                    }
                    DownloadState.Retrying -> setPreparing(percent = null, offline = true)
                    DownloadState.Complete -> {
                        Log.i(TAG, "${scene.id} is on disk; looping needs no network from here")
                        _state.update { it.copy(savedToDisk = true) }
                        if (!started) {
                            started = true
                            startVideo(scene)
                        }
                    }
                    is DownloadState.Failed -> _state.update { it.copy(phase = Phase.Failed(progress.reason)) }
                }
            }
        }
    }

    private fun setPreparing(percent: Int?, offline: Boolean) = _state.update { s ->
        val phase = s.phase as? Phase.Preparing ?: return@update s
        s.copy(phase = Phase.Preparing(percent ?: phase.percent, offline))
    }

    private fun startVideo(scene: Scene) {
        if (_state.value.dark) return
        val loop = video.value ?: VideoLoop(
            context = getApplication(),
            media = calm.media,
            scope = viewModelScope,
            onFirstFrame = {
                Log.i(TAG, "${_state.value.scene?.id} picture is showing")
                _state.update { it.copy(phase = Phase.Playing) }
            },
            onGaveUp = { reason -> _state.update { it.copy(phase = Phase.Failed(reason)) } },
        ).also { loop ->
            surface?.let(loop::attach)
            video.value = loop
        }
        loop.play(scene.videoUrl, scene.seamless)
        loop.setPaused(_state.value.paused)
    }

    // endregion

    // region Surface and lifecycle

    fun attachSurface(view: SurfaceView) {
        surface = view
        video.value?.attach(view)
    }

    fun detachSurface(view: SurfaceView) {
        video.value?.detach(view)
        if (surface === view) surface = null
    }

    fun seamFinished() = video.value?.seamFinished()

    /** Home button, input switch or the Shield going to sleep: let go of every decoder at once. */
    fun onStop() = releasePlayers()

    fun onStart() {
        val s = _state.value
        val scene = s.scene ?: return
        if (session == null && !s.asleep) {
            open(scene)
        }
    }

    private fun releasePlayers() {
        session?.cancel()
        session = null
        clock?.cancel()
        video.value?.release()
        video.value = null
        audio?.release()
        audio = null
        abandonFocus()
    }

    override fun onCleared() = releasePlayers()

    // endregion

    // region Controls

    /** Any key press counts: it brings the picture back up from the overnight dimming. */
    fun touched() {
        lastInputAt = SystemClock.elapsedRealtime()
    }

    fun togglePause() = setPaused(!_state.value.paused)

    fun setPaused(paused: Boolean) {
        pausedByFocus = false
        if (!paused) requestFocus()
        applyPaused(paused)
    }

    private fun applyPaused(paused: Boolean) {
        _state.update { it.copy(paused = paused) }
        video.value?.setPaused(paused)
        audio?.setPaused(paused)
    }

    fun nudgeBrightness(offset: Int) = setBrightness(BRIGHTNESS_LEVELS.neighbour(_state.value.brightness, offset))

    fun cycleBrightness() = setBrightness(BRIGHTNESS_LEVELS.next(_state.value.brightness))

    private fun setBrightness(value: Float) {
        settings.brightness = value
        _state.update { it.copy(brightness = value) }
    }

    fun cycleVolume() {
        val value = VOLUME_LEVELS.next(_state.value.volume)
        settings.volume = value
        _state.update { it.copy(volume = value) }
        applyLevel()
    }

    fun cycleTimer() {
        val minutes = TIMER_MINUTES.next(_state.value.timerMinutes)
        settings.timerMinutes = minutes
        Log.i(TAG, "Sleep timer set to $minutes min")
        startTimer(minutes)
    }

    private fun startTimer(minutes: Int) {
        val length = minutes * 60_000L
        timerEndsAt = SystemClock.elapsedRealtime() + length
        _state.update { it.copy(timerMinutes = minutes, timerLeftMs = length.takeIf { it > 0 }) }
    }

    fun screenOff() {
        Log.i(TAG, "Screen off, sound on")
        _state.update { it.copy(screenOff = true) }
        video.value?.release()
        video.value = null
    }

    /** Leaves the black screen. After the sleep timer it starts the scene again, with a fresh timer. */
    fun wake() {
        val s = _state.value
        val scene = s.scene ?: return
        touched()
        if (s.asleep) {
            startTimer(s.timerMinutes)
            open(scene)
        } else if (s.screenOff) {
            _state.update { it.copy(screenOff = false, phase = Phase.Preparing(100, offline = false)) }
            // Not finished downloading: begin again, picking up whatever is already on disk.
            if (s.savedToDisk) startVideo(scene) else startSession(scene)
        }
    }

    // endregion

    // region The clock: sleep timer, fade and overnight dimming

    private fun startClock() {
        clock?.cancel()
        clock = viewModelScope.launch {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val left = if (_state.value.timerMinutes > 0) (timerEndsAt - now).coerceAtLeast(0) else null
                val fade = left?.let { sleepFade(it) } ?: 1f
                val idle = now - lastInputAt
                _state.update {
                    // Moving pictures dim a little overnight; anything that stands still goes to black.
                    val dim = if (it.paused || it.phase !is Phase.Playing) stillFade(idle) else nightDim(idle)
                    it.copy(timerLeftMs = left, ease = fade * dim)
                }
                applyLevel(fade)
                if (left == 0L) {
                    fallAsleep()
                    return@launch
                }
                delay(if (fade < 1f) 100 else 1_000)
            }
        }
    }

    private fun fallAsleep() {
        Log.i(TAG, "Sleep timer finished")
        session?.cancel()
        session = null
        video.value?.release()
        video.value = null
        audio?.release()
        audio = null
        abandonFocus()
        _state.update { it.copy(asleep = true, screenOff = false, timerLeftMs = null) }
    }

    private fun applyLevel(fade: Float = _state.value.timerLeftMs?.let { sleepFade(it) } ?: 1f) {
        audio?.level = _state.value.volume * fade
    }

    // endregion

    // region Audio focus

    private val audioManager = app.getSystemService(AudioManager::class.java)
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        .setOnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ->
                    if (!_state.value.paused) {
                        applyPaused(true)
                        pausedByFocus = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    }
                AudioManager.AUDIOFOCUS_GAIN -> if (pausedByFocus) {
                    pausedByFocus = false
                    applyPaused(false)
                }
            }
        }
        .build()

    private fun requestFocus() {
        audioManager.requestAudioFocus(focusRequest)
    }

    private fun abandonFocus() {
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    // endregion

    companion object {
        private const val TAG = "Night"
        val BRIGHTNESS_LEVELS = listOf(0.1f, 0.2f, 0.35f, 0.5f, 0.75f, 1f)
        val VOLUME_LEVELS = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        val TIMER_MINUTES = listOf(0, 15, 30, 45, 60, 90, 120, 240, 480)
    }
}

/** The following option, wrapping round at the end. */
internal fun <T> List<T>.next(current: T): T = this[(indexOf(current) + 1) % size]

/** The option [offset] places away, stopping at either end. */
internal fun <T> List<T>.neighbour(current: T, offset: Int): T =
    this[(indexOf(current).coerceAtLeast(0) + offset).coerceIn(0, lastIndex)]
