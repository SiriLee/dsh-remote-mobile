package dev.slev.dshremote

import android.content.Context
import androidx.core.content.edit

class AppPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(HistoryStore.PREFS_NAME, Context.MODE_PRIVATE)

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
        set(value) = prefs.edit { putBoolean(KEY_KEEP_SCREEN_ON, value) }

    fun fabPosition(): Pair<Float, Float> {
        val fallback = DEFAULT_FAB_POSITION
        return prefs.getFloat(KEY_FAB_X, fallback.first) to prefs.getFloat(KEY_FAB_Y, fallback.second)
    }

    fun setFabPosition(x: Float, y: Float) {
        prefs.edit {
            putFloat(KEY_FAB_X, x.coerceIn(0f, 1f))
            putFloat(KEY_FAB_Y, y.coerceIn(0f, 1f))
        }
    }

    companion object {
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_FAB_X = "fab_x"
        private const val KEY_FAB_Y = "fab_y"
        val DEFAULT_FAB_POSITION = 1f to 0.78f
    }
}
