package com.parkpilot.calm.data

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Music the owner has copied onto this device, which replaces the built-in soundscape.
 *
 * It lives in the app's shared media folder, Android/media/com.parkpilot.calm. The app needs no
 * permission to read it, and unlike Android/data, adb and file managers may still write to it on
 * Android 11. Music is never part of the app itself or uploaded anywhere.
 */
object OwnMusic {
    private val AUDIO = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav")

    /** Created by the system on first launch, so there is somewhere to copy files to. */
    @Suppress("DEPRECATION") // The replacement, MediaStore, would need a permission.
    private fun folder(context: Context): File? = context.externalMediaDirs.firstOrNull()

    fun tracks(context: Context): List<Track> = playable(folder(context)?.listFiles().orEmpty().toList())
        .map { Track(url = Uri.fromFile(it).toString(), gain = GAIN, credit = "") }

    internal fun playable(files: List<File>): List<File> = files
        .filter { it.isFile && it.length() > 0 && it.extension.lowercase() in AUDIO && !it.name.startsWith(".") }
        .sortedBy { it.name.lowercase() }

    /** Released music is mastered far louder than the nature recordings; this brings it level. */
    private const val GAIN = 0.5f
}
