package eu.kanade.tachiyomi.data.cache

import android.content.Context
import eu.kanade.tachiyomi.network.ArcMetronDiagnostics
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Local issue artwork index. Exact title, year and issue number; conflicting
 * provider IDs or URLs are never automatically merged. Reads do not renew TTL.
 * Image bytes remain in the existing image cache. */
internal object ArcSharedArtwork {
    private const val PREFS = "arc_shared_issue_art_v1"
    private const val TTL = 7L * 24 * 60 * 60 * 1000
    private val lock = Any()
    private var imported = false

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(title: String, year: Int, number: Int): String? {
        val name = title.lowercase(Locale.ROOT).replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
        return if (name.length >= 3 && year in 1900..2100 && number in 1..999)
            "$name|$year|$number" else null
    }

    private fun valid(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return url.length < 2048 && parsed.isHttps && parsed.port == 443 &&
            parsed.username.isEmpty() && parsed.password.isEmpty() &&
            (parsed.host == "metron.cloud" || parsed.host.endsWith(".metron.cloud"))
    }

    private fun read(context: Context, key: String): JSONObject? = runCatching {
        JSONObject(prefs(context).getString(key, null) ?: return null)
            .takeIf { System.currentTimeMillis() - it.optLong("time") in 0L until TTL }
    }.getOrNull()

    private fun store(context: Context, key: String, url: String, issueId: Int, seriesId: Int, fetched: Long) {
        if (!valid(url) || System.currentTimeMillis() - fetched !in 0L until TTL) return
        val old = read(context, key)
        if (old?.optBoolean("conflict") == true) return
        val oldIssue = old?.optInt("issue") ?: 0
        val oldSeries = old?.optInt("series") ?: 0
        val conflict = old != null && (old.optString("url") != url ||
            (issueId > 0 && oldIssue > 0 && issueId != oldIssue) ||
            (seriesId > 0 && oldSeries > 0 && seriesId != oldSeries))
        val record = JSONObject().put("url", url)
            .put("issue", if (issueId > 0) issueId else oldIssue)
            .put("series", if (seriesId > 0) seriesId else oldSeries)
            .put("time", maxOf(fetched, old?.optLong("time") ?: 0L))
            .put("conflict", conflict)
        prefs(context).edit().putString(key, record.toString()).apply()
    }

    fun remember(context: Context, title: String, year: Int, number: Int, url: String,
                 issueId: Int = 0, seriesId: Int = 0, fetched: Long = System.currentTimeMillis()) {
        val key = key(title, year, number) ?: return
        synchronized(lock) { store(context, key, url, issueId, seriesId, fetched) }
    }

    fun rememberRows(context: Context, rows: JSONArray, fetched: Long) {
        synchronized(lock) {
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val series = row.optJSONObject("series") ?: continue
                val id = row.optInt("id")
                if (id <= 0) continue
                val number = row.optString("number").trim().removePrefix("#").toIntOrNull() ?: continue
                val name = series.optString("name").ifBlank { series.optString("series") }
                val key = key(name, series.optInt("year_began"), number) ?: continue
                store(context, key, row.optString("image"), id, series.optInt("id"), fetched)
            }
        }
    }

    private fun importExisting(context: Context) {
        if (imported) return
        imported = true
        val app = context.applicationContext
        runCatching {
            val raw = app.getSharedPreferences("inkshelf_release_radar_v1", Context.MODE_PRIVATE)
                .getString("calendar", null) ?: return@runCatching
            val calendar = JSONObject(raw)
            rememberRows(app, calendar.getJSONArray("issues"), calendar.optLong("fetched"))
        }
        val appearances = app.getSharedPreferences("arc_character_appearances_v1", Context.MODE_PRIVATE)
        appearances.all.forEach { (id, value) ->
            if (id.toIntOrNull() != null && value is String) runCatching {
                rememberRows(app, JSONArray(value), appearances.getLong("$id:updated", 0L))
            }
        }
        val index = prefs(app)
        val edit = index.edit()
        index.all.keys.forEach { if (read(app, it) == null) edit.remove(it) }
        edit.apply()
    }

    fun get(context: Context, title: String, year: Int, number: Int): String? {
        val key = key(title, year, number) ?: return null
        return synchronized(lock) {
            importExisting(context)
            val record = read(context, key)
            if (record?.optBoolean("conflict") == true) return@synchronized null
            val url = record?.optString("url")?.takeIf(::valid)
            if (url != null) ArcMetronDiagnostics.record("Shared artwork URL cache hits")
            url
        }
    }
}
