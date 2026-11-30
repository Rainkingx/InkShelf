package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import org.json.JSONArray

/** Device-local, bounded history. Only explicit submissions and opened results are saved. */
internal class ArcSearchHistory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("arc_search_history", Context.MODE_PRIVATE)

    fun read(): List<String> = runCatching {
        val array = JSONArray(prefs.getString("recent", "[]") ?: "[]")
        List(array.length().coerceAtMost(10)) { array.optString(it) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    fun add(value: String): List<String> {
        val cleaned = value.trim().take(160)
        if (cleaned.length < 2) return read()
        val next = (listOf(cleaned) + read().filterNot { it.equals(cleaned, ignoreCase = true) }).take(10)
        prefs.edit().putString("recent", JSONArray(next).toString()).apply()
        return next
    }

    fun clear() { prefs.edit().remove("recent").apply() }
}
