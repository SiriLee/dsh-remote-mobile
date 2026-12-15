package dev.slev.dshremote

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Persists verified DSH server addresses, newest first. Only base URLs are stored. */
class HistoryStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class Entry(val url: String, val lastUsed: Long)

    fun all(): List<Entry> = read().sortedByDescending { it.lastUsed }

    fun touch(url: String) {
        val entries = read()
        entries.removeAll { it.url == url }
        entries.add(Entry(url, System.currentTimeMillis()))
        write(entries)
    }

    fun remove(url: String): Entry? {
        val entries = read()
        val entry = entries.firstOrNull { it.url == url } ?: return null
        entries.removeAll { it.url == url }
        write(entries)
        return entry
    }

    /** Restores an entry (used by undo) without changing its original timestamp. */
    fun put(entry: Entry) {
        val entries = read()
        entries.removeAll { it.url == entry.url }
        entries.add(entry)
        write(entries)
    }

    fun clear() {
        prefs.edit { remove(KEY_HISTORY) }
    }

    private fun read(): MutableList<Entry> {
        val entries = mutableListOf<Entry>()
        val json = prefs.getString(KEY_HISTORY, null) ?: return entries
        try {
            val array = JSONArray(json)
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val url = item.optString("url")
                if (url.isBlank()) continue
                entries.add(Entry(url, item.optLong("lastUsed", 0L)))
            }
        } catch (_: JSONException) {
            // Corrupt history is treated as empty; the next write replaces it.
        }
        return entries
    }

    private fun write(entries: MutableList<Entry>) {
        entries.sortByDescending { it.lastUsed }
        while (entries.size > MAX_ENTRIES) {
            entries.removeAt(entries.lastIndex)
        }
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("url", entry.url)
                    .put("lastUsed", entry.lastUsed),
            )
        }
        prefs.edit { putString(KEY_HISTORY, array.toString()) }
    }

    companion object {
        const val PREFS_NAME = "dsh_remote"
        private const val KEY_HISTORY = "history"
        private const val MAX_ENTRIES = 30
    }
}
