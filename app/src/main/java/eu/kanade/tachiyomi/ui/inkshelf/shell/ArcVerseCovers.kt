package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.preference.InkShelfDataSaver
import eu.kanade.tachiyomi.ui.manga.InkShelfVerseDbCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.Locale

/** Bounded on-demand metadata cache, shared by details, character and event screens.
 * Never downloads the entire catalogue or substitutes a different edition. */
internal object ArcVerseCovers {
    private const val TTL = 24L * 60 * 60 * 1000
    private val mutex = Mutex()
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()
    private val attempted = android.util.LruCache<String, Long>(64)
    private fun prefs(context: Context) = context.getSharedPreferences("arc_verse_cover_cache_v1", Context.MODE_PRIVATE)
    fun enabled(context: Context): Boolean = BuildConfig.FLAVOR == "dev" &&
        context.getSharedPreferences("arc_versedb_settings", Context.MODE_PRIVATE).getBoolean("enabled", false) &&
        InkShelfVerseDbCredentials.isConfigured(context)
    private fun normalize(title: String) = InkShelf2GuideAutoMatch.key(title).removePrefix("the ")
    private fun seriesKey(title: String, year: Int) = normalize(title) + "|" + year
    private fun coverKey(title: String, year: Int, number: Int) = "cover:" + seriesKey(title, year) + "|" + number
    private fun JSONObject.str(key: String): String = opt(key).let { if (it is String) it.trim() else "" }
    private fun safe(value: String): String? = value.toHttpUrlOrNull()
        ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() && value.length < 2048 }?.toString()
    private fun rows(body: JSONObject?): List<JSONObject> {
        val a = body?.optJSONArray("data") ?: return emptyList()
        return (0 until minOf(a.length(), 100)).mapNotNull { a.optJSONObject(it) }
    }
    private fun read(context: Context, key: String): String? {
        val row = prefs(context).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        return row.str("value").takeIf { System.currentTimeMillis() - row.optLong("at") in 0L until TTL }
    }
    @Synchronized
    private fun save(context: Context, values: Map<String, String>) {
        if (values.isEmpty()) return
        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        val edit = prefs.edit()
        val old = prefs.all.entries.mapNotNull { (key, value) ->
            val row = (value as? String)?.let { runCatching { JSONObject(it) }.getOrNull() }
            key to (row?.optLong("at") ?: 0L)
        }.sortedBy { it.second }
        old.filter { now - it.second !in 0L until TTL }.forEach { edit.remove(it.first) }
        old.take((old.size + values.size - 500).coerceAtLeast(0)).forEach { edit.remove(it.first) }
        values.forEach { (key, value) -> edit.putString(key, JSONObject().put("value", value).put("at", now).toString()) }
        edit.apply()
        changes.value += 1
    }
    fun cached(context: Context, title: String, year: Int, number: Int): String? =
        if (enabled(context)) read(context, coverKey(title, year, number))?.let(::safe) else null
    fun remember(context: Context, title: String, year: Int, number: Int, url: String) {
        if (enabled(context)) safe(url)?.let { save(context, mapOf(coverKey(title, year, number) to it)) }
    }
    fun fromTitle(raw: String): Pair<String, Int>? {
        val year = InkShelf2GuideAutoMatch.year(raw) ?: return null
        return InkShelf2GuideAutoMatch.seriesName(raw) to year
    }
    private fun path(endpoint: String, args: List<Pair<String, String>>): String {
        val url = ("https://versedb.com/api/v1/" + endpoint).toHttpUrl().newBuilder().apply {
            args.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        return url.encodedPath.removePrefix("/api/v1/") + "?" + url.encodedQuery.orEmpty()
    }
    suspend fun load(context: Context, title: String, year: Int, number: Int, awaitSlot: Boolean = false): String? = withContext(Dispatchers.IO) {
        cached(context, title, year, number)?.let { return@withContext it }
        if (!enabled(context) || !InkShelfDataSaver.allowsAutomaticNetwork(context) || year !in 1900..2100 ||
            number !in 1..999 || normalize(title).length < 3) return@withContext null
        // Drop unrelated simultaneous requests. The visible screen may request again when reopened.
        if (awaitSlot) mutex.lock() else if (!mutex.tryLock()) return@withContext null
        try {
            cached(context, title, year, number)?.let { return@withContext it }
            val sk = seriesKey(title, year)
            // A short numbered query can return nearby issues in a single request.
            val group = if (number <= 100) "" else number.toString()
            val attemptKey = sk + "|" + group
            val now = System.currentTimeMillis()
            if (attempted.get(attemptKey)?.let { now - it in 0L until 5 * 60_000L } == true) return@withContext null
            val stored = read(context, "series:" + sk)?.toIntOrNull()
            val id = stored ?: run {
                val reply = InkShelf2VerseDbApi.get(context, path("series", listOf("q" to title,
                    "start_year" to year.toString(), "medium" to "comic", "languages" to "en", "limit" to "50")), true)
                val body = reply.body ?: return@withContext null
                if (body.optJSONObject("meta")?.optInt("last_page", 1) != 1) return@withContext null
                val exact = rows(body).filter {
                    normalize(it.str("name")) == normalize(title) && it.optInt("start_year") == year &&
                        it.str("medium") == "comic" && it.optInt("id") > 0 &&
                        it.str("language").equals("en", true)
                }
                val matched = exact.singleOrNull()?.optInt("id") ?: return@withContext null
                save(context, mapOf("series:" + sk to matched.toString()))
                matched
            }
            val args = mutableListOf("limit" to "100", "sort" to "issue_number", "direction" to "asc")
            if (group.isNotEmpty()) args.add("q" to group)
            val reply = InkShelf2VerseDbApi.get(context, path("series/" + id + "/issues", args), true)
            val body = reply.body ?: return@withContext null
            attempted.put(attemptKey, System.currentTimeMillis())
            val found = rows(body).filter { it.optInt("series_id", -1) == id && !it.optBoolean("is_reprint") && !it.optBoolean("is_unreleased") }
                .groupBy { it.str("issue_number").toIntOrNull() }
                .mapNotNull { (n, matches) ->
                    val item = matches.singleOrNull() ?: return@mapNotNull null
                    if (n == null || n !in 1..999) return@mapNotNull null
                    val url = safe(item.optJSONObject("images")?.str("cover_sm").orEmpty()) ?: safe(item.str("cover_url"))
                    url?.let { coverKey(title, year, n) to it }
                }.toMap()
            save(context, found)
            cached(context, title, year, number)
        } finally { mutex.unlock() }
    }
}

@Composable
internal fun ArcVerseCoverCredit(modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    TextButton(modifier = modifier, onClick = { try { uri.openUri("https://versedb.com/") } catch (_: Exception) { } }) {
        Text("Comic book data from VerseDB", color = InkShelf2Colors.Muted, fontSize = 11.sp)
    }
}
