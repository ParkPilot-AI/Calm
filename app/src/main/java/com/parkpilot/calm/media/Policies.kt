package com.parkpilot.calm.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** 4xx means the link is wrong, except for a timeout (408) and rate limiting (429). */
fun isPermanentHttpFailure(status: Int): Boolean = status in 400..499 && status != 408 && status != 429

/** 2 s, 4 s, 8 s ... capped at one minute, so a router reboot overnight heals itself. */
fun retryDelayMs(attempt: Int): Long = min(60_000L, 2_000L shl attempt.coerceIn(0, 5))

/**
 * Decides whether a loop may start before it has finished downloading: only when the rest will
 * arrive, with a safety margin, before playback needs it. Otherwise waiting beats stuttering.
 */
fun canStartEarly(bytes: Long, total: Long, bytesPerSecond: Long, durationMs: Long): Boolean {
    if (total <= 0 || durationMs <= 0 || bytesPerSecond <= 0) return false
    if (bytes >= total) return true
    if (bytes < min(8L * 1024 * 1024, total / 4)) return false
    val remainingMs = (total - bytes) * 1_000 / bytesPerSecond
    return remainingMs * 3 / 2 <= durationMs
}

/** Equal-power crossfade gains (outgoing, incoming), so loudness does not dip in the middle. */
fun crossfadeGains(progress: Float): Pair<Float, Float> {
    val angle = progress.coerceIn(0f, 1f) * PI / 2
    return cos(angle).toFloat() to sin(angle).toFloat()
}

/** 1 until the last [fadeMs] of the sleep timer, then a smooth slide to 0. */
fun sleepFade(remainingMs: Long, fadeMs: Long = 60_000): Float {
    val x = (remainingMs.toFloat() / fadeMs).coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

/** Untouched for 10 minutes, the picture spends the next 20 settling to 60% of the chosen level. */
fun nightDim(idleMs: Long): Float {
    val x = ((idleMs - 10 * 60_000L).toFloat() / (20 * 60_000L)).coerceIn(0f, 1f)
    return 1f - 0.4f * x
}

/**
 * Slow drift of the picture, as a fraction (-1..1) of the spare margin on each axis. The two
 * periods never line up neatly, so no edge rests on the same pixels all night.
 */
fun pixelDrift(elapsedMs: Long): Pair<Float, Float> {
    val minutes = elapsedMs / 60_000.0
    return sin(2 * PI * minutes / 47).toFloat() to sin(2 * PI * minutes / 31).toFloat()
}

/** A paused or waiting screen is a static image, so after 5 idle minutes it fades to pure black. */
fun stillFade(idleMs: Long): Float = 1f - ((idleMs - 5 * 60_000L).toFloat() / 30_000L).coerceIn(0f, 1f)

/** Whether every film frame can stay on screen for the same whole number of refreshes. */
fun showsEvenly(fps: Int, refreshRate: Float): Boolean {
    val refreshesPerFrame = refreshRate / fps
    return refreshesPerFrame > 0.9f && abs(refreshesPerFrame - refreshesPerFrame.roundToInt()) < 0.01f
}
