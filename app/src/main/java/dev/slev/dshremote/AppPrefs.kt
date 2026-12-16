package dev.slev.dshremote

import android.content.Context
import androidx.core.content.edit

class AppPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(HistoryStore.PREFS_NAME, Context.MODE_PRIVATE)

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
        set(value) = prefs.edit { putBoolean(KEY_KEEP_SCREEN_ON, value) }

    var handleY: Float
        get() = prefs.getFloat(KEY_HANDLE_Y, DEFAULT_HANDLE_Y)
        set(value) = prefs.edit { putFloat(KEY_HANDLE_Y, value.coerceIn(0f, 1f)) }

    companion object {
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_HANDLE_Y = "handle_y"
        private const val DEFAULT_HANDLE_Y = 0.75f
    }
}
