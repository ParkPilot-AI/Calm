package com.parkpilot.calm.data

import android.content.Context
import androidx.core.content.edit

/** The few choices worth remembering from one night to the next. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("calm", Context.MODE_PRIVATE)

    var brightness: Float
        get() = prefs.getFloat("brightness", 0.5f)
        set(value) = prefs.edit { putFloat("brightness", value) }

    var volume: Float
        get() = prefs.getFloat("volume", 0.75f)
        set(value) = prefs.edit { putFloat("volume", value) }

    var timerMinutes: Int
        get() = prefs.getInt("timerMinutes", 0)
        set(value) = prefs.edit { putInt("timerMinutes", value) }

    var lastSceneId: String?
        get() = prefs.getString("lastScene", null)
        set(value) = prefs.edit { putString("lastScene", value) }
}
