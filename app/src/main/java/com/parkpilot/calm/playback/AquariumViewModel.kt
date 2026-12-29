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
import com.parkpilot.calm.data.Chapter
import com.parkpilot.calm.data.OwnMusic
import com.parkpilot.calm.data.Track
import com.parkpilot.calm.media.DownloadState
import com.parkpilot.calm.media.canStartEarly
import com.parkpilot.calm.media.nightDim
import com.parkpilot.calm.media.sleepFade
import com.parkpilot.calm.media.stillFade
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext

sealed interface Phase {
    /** Sound may already be playing; the film is still downloading. */
    data class Preparing(val percent: Int, val offline: Boolean) : Phase
    data object Playing : Phase
    data class Failed(val reason: String) : Phase
}

data class AquariumState(
    val phase: Phase = Phase.Preparing(0, offline = false),
    val chapter: Chapter? = null,
    val savedPercent: Int = 0,
    val paused: Boolean = false,
    val brightness: Float = 0.5f,
    val whales: Float = 0.5f,
    val water: Float = 0.75f,
    val music: Float = 0.5f,
    /** The owner has put music on the device, so it plays instead of the whales and water. */
    val hasOwnMusic: Boolean = false,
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
class AquariumViewModel(app: Application) : AndroidViewModel(app) {

    private val calm = app as CalmApp
    private val settings = calm.settings
    private val aquarium = calm.aquarium
    val film get() = aquarium.film

    private val _state = MutableStateFlow(
        AquariumState(
            brightness = settings.brightness,
            whales = settings.whales,
            water = settings.water,
            music = settings.music,
            timerMinutes = settings.timerMinutes,
        ),
    )
    val state: StateFlow<AquariumState> = _state.asStateFlow()

    private val player = MutableStateFlow<FilmPlayer?>(null)
    val seam = player.flatMapLatest { it?.seam ?: flowOf(null) }

    private var whales: AudioLayer? = null
    private var water: AudioLayer? = null
    private var music: AudioLayer? = null
    private var surface: SurfaceView? = null
    private var pictureJob: Job? = null
    private var soundJob: Job? = null
    private var clock: Job? = null
    private var timerEndsAt = 0L
    private var lastInputAt = SystemClock.elapsedRealtime()
    private var pausedByFocus = false

    // region Lifecycle

    fun onStart() {
        if (clock == null) begin()
    }

    /** Home button, input switch or the Shield going to sleep: let go of every decoder at once. */
    fun onStop() = releaseEverything()

    override fun onCleared() = releaseEverything()

    fun retry() {
        releaseEverything()
        begin()
    }

    private fun begin() {
        touched()
        _state.update { it.copy(paused = false, screenOff = false, asleep = false, ease = 1f) }
        startTimer(_state.value.timerMinutes)
        requestFocus()
        startSound()
        startPicture()
        startClock()
    }

    private fun releaseEverything() {
        clock?.cancel()
        clock = null
        releasePicture()
        soundJob?.cancel()
        whales?.release()
        whales = null
        water?.release()
        water = null
        music?.release()
        music = null
        abandonFocus()
    }

    // endregion

    // region Picture

    private fun startPicture() {
        releasePicture()
        _state.update { it.copy(phase = Phase.Preparing(0, offline = false), chapter = null, savedPercent = 0) }
        pictureJob = viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                calm.media.keepOnly(aquarium.urls)
                calm.media.isFullyCached(film.videoUrl)
            }
            // Begin somewhere new each night once the whole film is on disk.
            if (saved) play(film.chapters.indices.random())

            calm.downloader.download(film.videoUrl).collect { progress ->
                when (progress) {
                    is DownloadState.Progress -> {
                        val percent = (progress.bytes * 100 / progress.total).toInt()
                        if (player.value == null &&
                            canStartEarly(progress.bytes, progress.total, progress.bytesPerSecond, film.durationMs)
                        ) {
                            play(firstChapter = 0)
                        }
                        _state.update { it.copy(savedPercent = percent.coerceAtMost(99)) }
                        setPreparing(percent, offline = false)
                    }
                    DownloadState.Retrying -> setPreparing(percent = null, offline = true)
                    DownloadState.Complete -> {
                        if (player.value == null) play(firstChapter = 0)
                        _state.update { it.copy(savedPercent = 100) }
                        Log.i(TAG, "The film is on disk; no network needed from here")
                    }
                    is DownloadState.Failed -> if (player.value == null) {
                        _state.update { it.copy(phase = Phase.Failed(progress.reason)) }
                    }
                }
            }
        }
    }

    private fun setPreparing(percent: Int?, offline: Boolean) = _state.update { s ->
        val phase = s.phase as? Phase.Preparing ?: return@update s
        s.copy(phase = Phase.Preparing(percent ?: phase.percent, offline))
    }

    private fun play(firstChapter: Int) {
        val filmPlayer = FilmPlayer(
            context = getApplication(),
            media = calm.media,
            scope = viewModelScope,
            film = film,
            onFirstFrame = { _state.update { it.copy(phase = Phase.Playing) } },
            onChapter = { chapter -> _state.update { it.copy(chapter = chapter) } },
            onGaveUp = { reason -> _state.update { it.copy(phase = Phase.Failed(reason)) } },
        )
        surface?.let(filmPlayer::attach)
        player.value = filmPlayer
        filmPlayer.play(firstChapter)
        filmPlayer.setPaused(_state.value.paused)
    }

    private fun releasePicture() {
        pictureJob?.cancel()
        player.value?.release()
        player.value = null
    }

    fun attachSurface(view: SurfaceView) {
        surface = view
        player.value?.attach(view)
    }

    fun detachSurface(view: SurfaceView) {
        player.value?.detach(view)
        if (surface === view) surface = null
    }

    fun seamFinished() = player.value?.seamFinished()

    /** Only once the film is saved, because jumping past the download would leave a frozen picture. */
    fun skip(offset: Int) {
        if (_state.value.savedPercent == 100) player.value?.skip(offset)
    }

    // endregion

    // region Sound

    private fun startSound() {
        val own = OwnMusic.tracks(getApplication())
        _state.update { it.copy(hasOwnMusic = own.isNotEmpty()) }
        if (own.isNotEmpty()) {
            val layer = AudioLayer("music", getApplication(), calm.media, viewModelScope)
            music = layer
            applyLevels()
            own.forEach(layer::add)
            return
        }
        val whaleLayer = AudioLayer("whales", getApplication(), calm.media, viewModelScope, restMs = WHALE_REST_MS)
        val waterLayer = AudioLayer("water", getApplication(), calm.media, viewModelScope)
        whales = whaleLayer
        water = waterLayer
        applyLevels()
        soundJob = viewModelScope.launch {
            launch { fill(waterLayer, aquarium.water) }
            launch { fill(whaleLayer, aquarium.whales) }
        }
    }

    private suspend fun fill(layer: AudioLayer, tracks: List<Track>) {
        for (track in tracks) {
            // These files are small, so wait for the whole file, then play it from disk.
            val result = calm.downloader.download(track.url)
                .first { it is DownloadState.Complete || it is DownloadState.Failed }
            if (result is DownloadState.Complete) layer.add(track) else Log.w(TAG, "No sound from ${track.url}: $result")
        }
    }

    private fun applyLevels(fade: Float = _state.value.timerLeftMs?.let { sleepFade(it) } ?: 1f) {
        whales?.level = _state.value.whales * fade
        water?.level = _state.value.water * fade
        music?.level = _state.value.music * fade
    }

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
        player.value?.setPaused(paused)
        whales?.setPaused(paused)
        water?.setPaused(paused)
        music?.setPaused(paused)
    }

    fun nudgeBrightness(offset: Int) = setBrightness(BRIGHTNESS_LEVELS.neighbour(_state.value.brightness, offset))

    fun cycleBrightness() = setBrightness(BRIGHTNESS_LEVELS.next(_state.value.brightness))

    private fun setBrightness(value: Float) {
        settings.brightness = value
        _state.update { it.copy(brightness = value) }
    }

    fun cycleWhales() {
        val value = VOLUME_LEVELS.next(_state.value.whales)
        settings.whales = value
        _state.update { it.copy(whales = value) }
        applyLevels()
    }

    fun cycleWater() {
        val value = VOLUME_LEVELS.next(_state.value.water)
        settings.water = value
        _state.update { it.copy(water = value) }
        applyLevels()
    }

    fun cycleMusic() {
        val value = VOLUME_LEVELS.next(_state.value.music)
        settings.music = value
        _state.update { it.copy(music = value) }
        applyLevels()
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
        releasePicture()
    }

    /** Leaves the black screen. After the sleep timer it begins again, with a fresh timer. */
    fun wake() {
        touched()
        if (_state.value.asleep) {
            begin()
        } else if (_state.value.screenOff) {
            _state.update { it.copy(screenOff = false) }
            startPicture()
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
                applyLevels(fade)
                if (left == 0L) break
                delay(if (fade < 1f) 100 else 1_000)
            }
            Log.i(TAG, "Sleep timer finished")
            _state.update { it.copy(asleep = true, screenOff = false, timerLeftMs = null) }
            releaseEverything()
        }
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
        private const val TAG = "Aquarium"
        private const val WHALE_REST_MS = 25_000L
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
