package com.parkpilot.calm.data

import android.content.Context
import androidx.core.content.edit

/** The few choices worth remembering from one night to the next. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("calm", Context.MODE_PRIVATE)

    var brightness: Float
        get() = prefs.getFloat("brightness", 0.5f)
        set(value) = prefs.edit { putFloat("brightness", value) }

    var whales: Float
        get() = prefs.getFloat("whales", 0.5f)
        set(value) = prefs.edit { putFloat("whales", value) }

    var water: Float
        get() = prefs.getFloat("water", 0.75f)
        set(value) = prefs.edit { putFloat("water", value) }

    var music: Float
        get() = prefs.getFloat("music", 0.5f)
        set(value) = prefs.edit { putFloat("music", value) }

    var timerMinutes: Int
        get() = prefs.getInt("timerMinutes", 0)
        set(value) = prefs.edit { putInt("timerMinutes", value) }
}
