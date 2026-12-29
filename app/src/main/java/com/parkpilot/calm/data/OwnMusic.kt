package com.parkpilot.calm.data

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Music the owner has copied onto this device, which replaces the built-in soundscape.
 *
 * It lives in the app's own folder (Android/data/com.parkpilot.calm/files/music), so it needs no
 * storage permission, and it is never part of the app itself or uploaded anywhere.
 */
object OwnMusic {
    private val AUDIO = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")

    /** The app's music folder, created on first launch so there is somewhere to copy files to. */
    private fun folder(context: Context): File? = context.getExternalFilesDir("music")

    fun tracks(context: Context): List<Track> = playable(folder(context)?.listFiles().orEmpty().toList())
        .map { Track(url = Uri.fromFile(it).toString(), gain = GAIN, credit = "") }

    internal fun playable(files: List<File>): List<File> = files
        .filter { it.isFile && it.length() > 0 && it.extension.lowercase() in AUDIO && !it.name.startsWith(".") }
        .sortedBy { it.name.lowercase() }

    /** Released music is mastered far louder than the nature recordings; this brings it level. */
    private const val GAIN = 0.5f
}
