package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import eu.kanade.tachiyomi.ui.manga.InkShelfVerseDbCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date

internal object InkShelf2VerseDbApi {
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
    private const val GAP = 6_000L
    private const val HOURLY = 60
    private const val DAILY = 300
    private const val ART_HOURLY = 50
    private const val ART_DAILY = 270
    private val lock = Mutex()
    private val cache = android.util.LruCache<String, Pair<Long, String>>(24)
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(20, TimeUnit.SECONDS).build()
    data class Reply(val message: String, val body: JSONObject? = null)
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("arc_versedb_guard", Context.MODE_PRIVATE)
    private fun history(context: Context, now: Long) =
        prefs(context).getString("history", "").orEmpty().split(",")
            .mapNotNull { it.toLongOrNull() }.filter { it > now - DAY }
    fun clearCache() = cache.evictAll()
    fun usage(context: Context): String {
        val now = System.currentTimeMillis()
        val p = prefs(context)
        val h = history(context, now)
        val pause = p.getLong("pause_until", 0L)
        val remaining = p.getString("remaining", null)
        val limit = p.getString("limit", null)
        return "ARC local: " + h.count { it > now - HOUR } + "/" + HOURLY + " this hour · " +
            h.size + "/" + DAILY + " in 24h" +
            (if (remaining != null) " · Last server remaining: " + remaining + (if (limit != null) "/" + limit else "") else "") +
            (if (pause > now) " · Paused until " + DateFormat.getDateTimeInstance().format(Date(pause)) else "")
    }

    suspend fun get(context: Context, path: String, waitForGap: Boolean = false, artwork: Boolean = false): Reply = withContext(Dispatchers.IO) {
        lock.withLock {
            val app = context.applicationContext
            if (!app.getSharedPreferences("arc_versedb_settings", Context.MODE_PRIVATE).getBoolean("enabled", false))
                return@withLock Reply("VerseDB access is disabled.")
            val token = InkShelfVerseDbCredentials.get(app)
                ?: return@withLock Reply("Save a valid API token first.")
            if (!Regex("^(publishers|issues|characters|series)(/[0-9]+(/issues)?)?(\\?.*)?$|^lookup/upc/[0-9]{10,18}$").matches(path))
                return@withLock Reply("Unsupported test endpoint.")
            var now = System.currentTimeMillis()
            val fingerprint = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }
            val key = fingerprint + ":" + path
            cache.get(key)?.let { (stamp, body) ->
                if (now >= stamp && now - stamp < HOUR) return@withLock Reply("Cached result (no API request).", JSONObject(body))
            }
            val p = prefs(app)
            val pause = p.getLong("pause_until", 0L)
            if (pause > now) return@withLock Reply("VerseDB is paused. " + usage(app))
            val h = history(app, now)
            val hourly = h.count { it > now - HOUR }
            if (h.size >= DAILY || hourly >= HOURLY) {
                val next = maxOf(if (h.size >= DAILY) h.sorted()[h.size - DAILY] + DAY else now,
                    if (hourly >= HOURLY) h.filter { it > now - HOUR }.sorted()[hourly - HOURLY] + HOUR else now)
                return@withLock Reply("ARC safety budget reached. Next slot: " + DateFormat.getDateTimeInstance().format(Date(next)))
            }
            if (artwork && (h.size >= ART_DAILY || hourly >= ART_HOURLY))
                return@withLock Reply("Artwork budget paused to reserve requests for manual lookups.")
            val last = h.maxOrNull() ?: 0L
            if (now < last + GAP) {
                val wait = last + GAP - now
                if (!waitForGap || wait > GAP) return@withLock Reply("Safety interval: wait at least 6 seconds between live requests.")
                kotlinx.coroutines.delay(wait)
                now = System.currentTimeMillis()
                if (!app.getSharedPreferences("arc_versedb_settings", Context.MODE_PRIVATE).getBoolean("enabled", false) || InkShelfVerseDbCredentials.get(app) != token) return@withLock Reply("VerseDB access or token changed.")
                if (now < last + GAP) return@withLock Reply("Safety interval still active.")
            }
            if (!p.edit().putString("history", (h + now).joinToString(",")).commit())
                return@withLock Reply("Could not persist request budget. Request not sent.")
            try {
                val req = Request.Builder().url("https://versedb.com/api/v1/" + path)
                    .header("Authorization", "Bearer " + token).header("Accept", "application/json").build()
                client.newCall(req).execute().use { res ->
                    val remaining = res.header("X-RateLimit-Remaining")?.toLongOrNull()
                    val limit = res.header("X-RateLimit-Limit")?.toLongOrNull()
                    val edit = p.edit()
                    if (remaining != null) edit.putString("remaining", remaining.toString())
                    if (limit != null) edit.putString("limit", limit.toString())
                    if (res.code == 429 || (remaining != null && remaining <= 2L) || res.code == 401 || res.code == 403 || res.code >= 500) {
                        val seconds = res.header("Retry-After")?.toLongOrNull()?.takeIf { it in 0..604800 }
                        val fallback = when {
                            res.code == 401 || res.code == 403 -> HOUR
                            res.code >= 500 -> 5 * 60_000L
                            else -> DAY
                        }
                        val until = System.currentTimeMillis() + (seconds?.times(1000)?.coerceAtLeast(60_000L) ?: fallback) + 2000
                        edit.putLong("pause_until", until)
                    }
                    edit.commit()
                    when (res.code) {
                        200, 409 -> {
                            val bytes = res.peekBody(1_000_001L).bytes()
                            if (bytes.size > 1_000_000) return@use Reply("Response too large for a test.")
                            val body = String(bytes, Charsets.UTF_8)
                            val json = JSONObject(body)
                            if (res.code == 200 && (json.optJSONArray("data") != null || json.optJSONObject("data") != null)) {
                                cache.put(key, System.currentTimeMillis() to body)
                                Reply("Connected · HTTP 200", json)
                            } else if (res.code == 409) {
                                Reply("Ambiguous barcode: multiple possible issues.", json)
                            } else Reply("Unexpected API response. Fields: " + json.keys().asSequence().take(12).joinToString(", "))
                        }
                        401 -> Reply("Invalid or revoked token.")
                        403 -> Reply("Missing required token permission.")
                        402 -> Reply("This endpoint requires a paid account.")
                        404 -> Reply("No matching record found.")
                        429 -> Reply("Rate limit reached. Live requests paused. " + usage(app))
                        else -> Reply("VerseDB returned HTTP " + res.code + ".")
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                p.edit().putLong("pause_until", System.currentTimeMillis() + 60_000L).commit()
                Reply("Request failed. Live requests paused for one minute; no automatic retry.")
            }
        }
    }
}

internal data class VerseDbEntry(val id: Int, val name: String, val image: String, val detail: String, val kind: String)

private fun JSONObject.clean(key: String): String = if (isNull(key)) "" else optString(key).takeUnless { it == "null" }.orEmpty()

internal fun verseDbEntries(json: JSONObject, kind: String): List<VerseDbEntry> {
    val array = json.optJSONArray("data") ?: json.optJSONArray("candidates") ?: json.optJSONObject("data")?.optJSONArray("data")
    val objects = if (array != null) (0 until minOf(array.length(), 10)).mapNotNull { array.optJSONObject(it) }
        else listOfNotNull(json.optJSONObject("data"))
    return objects.map { item ->
        val series = item.optJSONObject("series")?.clean("name").orEmpty()
        val number = item.clean("number").ifBlank { item.clean("issue_number") }
        val name = item.clean("name").ifBlank { series.ifBlank { "Untitled record" } }
        val heading = listOf(series.takeUnless { it == name }.orEmpty(), name, number.takeIf { it.isNotBlank() }?.let { "#" + it }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
        val images = item.optJSONObject("images")
        val image = images?.clean("thumb").orEmpty().ifBlank { images?.clean("profile_md").orEmpty() }
            .ifBlank { images?.clean("cover_sm").orEmpty() }.ifBlank { item.clean("cover_url") }.ifBlank { item.clean("image_url") }.takeIf { it.startsWith("https://") }.orEmpty()
        val creators = item.optJSONArray("creators")
        val credits = if (creators != null) (0 until minOf(creators.length(), 20)).mapNotNull {
            creators.optJSONObject(it)?.let { creator -> listOf(creator.clean("role"), creator.clean("name")).filter { it.isNotBlank() }.joinToString(": ") }
        }.joinToString("\n") else ""
        val detail = listOf(item.clean("real_name"), item.clean("publisher_name"), item.clean("start_year"), item.clean("release_date"),
            item.clean("appearances_count").takeIf { it.isNotBlank() }?.let { it + " appearances" }.orEmpty(),
            credits, item.clean("solicitation").take(600), if (kind == "detail" && credits.isBlank()) "No creator credits supplied" else "")
            .filter { it.isNotBlank() }.joinToString("\n")
        VerseDbEntry(item.optInt("id"), heading, image, detail, kind)
    }
}
