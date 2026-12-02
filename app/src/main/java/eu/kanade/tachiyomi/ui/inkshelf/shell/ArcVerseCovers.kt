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
    private const val MISS = "no-match"
    private val editionLock = Mutex()
    private val diagnostics = android.util.LruCache<String, String>(64)
    private fun diagnosticKey(title: String) = title.trim().lowercase(Locale.ROOT)
    fun diagnostic(title: String): String? = diagnostics.get(diagnosticKey(title))
    private fun report(title: String, message: String) {
        if (diagnostics.get(diagnosticKey(title)) != message) {
            diagnostics.put(diagnosticKey(title), message)
            changes.value += 1
        }
    }
    private fun prefs(context: Context) = context.getSharedPreferences("arc_verse_cover_cache_v1", Context.MODE_PRIVATE)
    fun enabled(context: Context): Boolean = BuildConfig.FLAVOR == "dev" &&
        context.getSharedPreferences("arc_versedb_settings", Context.MODE_PRIVATE).getBoolean("enabled", false) &&
        InkShelfVerseDbCredentials.isConfigured(context)
    private fun normalize(title: String) = InkShelf2GuideAutoMatch.key(title).removePrefix("the ")
    private fun seriesKey(title: String, year: Int) = normalize(title) + "|" + year
    private fun coverKey(title: String, year: Int, number: Int) = "cover:" + seriesKey(title, year) + "|" + number
    private fun JSONObject.str(key: String): String = opt(key).let { if (it is String) it.trim() else "" }

    // The API's languages filter matches the published edition. original_language
    // is not the same field as language; do not require a nonexistent property.
    private fun isSingleIssueRun(row: JSONObject): Boolean =
        row.str("medium").equals("comic", true) &&
            row.str("publication_type").lowercase(Locale.ROOT) in setOf("regular_series", "limited_series", "one_shot") &&
            row.str("format").let { it.isEmpty() || it.equals("Standard", true) }

    private fun pageCount(body: JSONObject): Int =
        body.optJSONObject("meta")?.optInt("last_page", -1)?.takeIf { it > 0 }
            ?: body.optInt("last_page", -1)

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
    private val yearSuffix = Regex("""\s*[\(\[]((?:19|20)\d{2})(?:\s*[-–—]\s*(?:(?:19|20)\d{2}|ongoing|present)?)?\s*[\)\]]\s*$""", RegexOption.IGNORE_CASE)
    private val volumeTag = Regex("""\bvol(?:ume)?\.?\s*(\d+)\b""", RegexOption.IGNORE_CASE)
    fun fromTitle(raw: String): Pair<String, Int>? {
        val match = yearSuffix.find(raw.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        return InkShelf2GuideAutoMatch.seriesName(raw.trim().removeRange(match.range)) to year
    }
    // Verified against the public VerseDB catalogue: /series/139937/absolute-superman.
    // A single explicit diagnostic seed; do not infer other series IDs from titles.
    private fun verifiedSeriesId(title: String, year: Int): Int? =
        if (normalize(title) == "absolute superman" && year == 2024) 139937 else null

    private fun bindingKey(raw: String) = "edition-v4:" + diagnosticKey(raw)
    fun edition(context: Context, raw: String): Pair<String, Int>? {
        fromTitle(raw)?.let { return it }
        if (diagnosticKey(raw) == "absolute superman") return "Absolute Superman" to 2024
        val stored = read(context, bindingKey(raw)) ?: return null
        val year = stored.toIntOrNull() ?: return null
        return InkShelf2GuideAutoMatch.seriesName(raw) to year
    }
    suspend fun resolveEdition(context: Context, raw: String): Pair<String, Int>? = withContext(Dispatchers.IO) {
        edition(context, raw)?.let { return@withContext it }
        if (!enabled(context) || !InkShelfDataSaver.allowsAutomaticNetwork(context)) return@withContext null
        editionLock.lock()
        try {
            edition(context, raw)?.let { return@withContext it }
            if (read(context, bindingKey(raw)) == MISS) {
                if (diagnostic(raw) == null) report(raw, "No unique single-issue edition match. Artwork remains unchanged.")
                return@withContext null
            }
            val title = InkShelf2GuideAutoMatch.seriesName(raw)
            if (normalize(title).length < 3) return@withContext null
            val volume = volumeTag.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
            report(raw, "Matching the comic series with VerseDB…")
            val reply = InkShelf2VerseDbApi.get(context, path("series", listOf(
                "q" to title, "medium" to "comic", "languages" to "en", "format" to "Standard", "limit" to "50")),
                waitForGap = true, artwork = true)
            val body = reply.body ?: run { report(raw, reply.message); return@withContext null }
            val candidates = rows(body).filter {
                normalize(it.str("name")) == normalize(title) &&
                    it.optInt("start_year") in 1900..2100 && it.optInt("id") > 0 && isSingleIssueRun(it) &&
                    (volume == null || it.optInt("number", -1) == volume)
            }
            val record = candidates.distinctBy { it.optInt("id") }.singleOrNull()?.takeIf { pageCount(body) == 1 }
            if (record == null) {
                save(context, mapOf(bindingKey(raw) to MISS))
                report(raw, "No unique single-issue edition: " + candidates.size + " eligible of " + rows(body).size + " returned; pages " + pageCount(body) + ". " + candidates.take(3).joinToString("; ") { it.str("name") + " (" + it.optInt("start_year") + ") " + it.str("publisher_name") })
                return@withContext null
            }
            val year = record.optInt("start_year")
            save(context, mapOf(bindingKey(raw) to year.toString(), "series:" + seriesKey(title, year) to record.optInt("id").toString()))
            report(raw, "Matched " + title + " (" + year + ").")
            title to year
        } finally { editionLock.unlock() }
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
            val now = System.currentTimeMillis()
            val attemptKey = sk + "|" + number
            if (attempted.get(attemptKey)?.let { now - it in 0L until 5 * 60_000L } == true ||
                read(context, "miss-v4:" + attemptKey) == MISS) return@withContext null
            val verifiedId = verifiedSeriesId(title, year)
            val seriesEntry = read(context, "series:" + sk)
            if (verifiedId == null && seriesEntry?.toIntOrNull() == null && read(context, "series-miss-v4:" + sk) == MISS) { report(title, "No unique single-issue VerseDB series match for " + year + "."); return@withContext null }
            val stored = verifiedId ?: seriesEntry?.toIntOrNull()
            val id = stored ?: run {
                val reply = InkShelf2VerseDbApi.get(context, path("series", listOf("q" to title,
                    "start_year" to year.toString(), "medium" to "comic", "languages" to "en", "format" to "Standard", "limit" to "50")), waitForGap = true, artwork = true)
                val body = reply.body ?: run { report(title, reply.message); return@withContext null }
                if (pageCount(body) != 1) {
                    save(context, mapOf("series-miss-v4:" + sk to MISS))
                    report(title, "No unique VerseDB series match for " + year + ".")
                    return@withContext null
                }
                val exact = rows(body).filter {
                    normalize(it.str("name")) == normalize(title) && it.optInt("start_year") == year &&
                        isSingleIssueRun(it) && it.optInt("id") > 0
                }
                val matched = exact.distinctBy { it.optInt("id") }.singleOrNull()?.optInt("id") ?: run {
                    save(context, mapOf("series-miss-v4:" + sk to MISS))
                    report(title, "No unique VerseDB series match for " + year + ".")
                    return@withContext null
                }
                save(context, mapOf("series:" + sk to matched.toString()))
                matched
            }
            // Fetch the first page at most once per series per day. This covers short runs
            // and runs whose issue numbering starts above #100. Never crawl subsequent pages.
            val batchKey = "batch-v4:" + sk + "|" + id
            if (verifiedId != null) report(title, "Verified VerseDB series #" + id + " (" + year + "). Loading issue artwork…")
            suspend fun fetch(query: String?): JSONObject? {
                val args = mutableListOf("limit" to "100", "sort" to "issue_number", "direction" to "asc")
                if (query != null) args.add("q" to query)
                val reply = InkShelf2VerseDbApi.get(context, path("series/" + id + "/issues", args),
                    waitForGap = true, artwork = true)
                if (reply.body == null) report(title, "VerseDB series #" + id + ": " + reply.message)
                return reply.body
            }
            fun store(body: JSONObject, exactNumber: Int? = null) {
                val found = rows(body).filter { it.optInt("series_id", -1) == id && !it.optBoolean("is_reprint") && !it.optBoolean("is_unreleased") }
                    .groupBy { it.str("issue_number").toIntOrNull() }
                    .mapNotNull { (n, matches) ->
                        val item = matches.singleOrNull() ?: return@mapNotNull null
                        if (n == null || n !in 1..999 || (exactNumber != null && n != exactNumber)) return@mapNotNull null
                        val images = item.optJSONObject("images")
                        val url = safe(images?.str("cover_sm").orEmpty()) ?: safe(images?.str("thumb").orEmpty()) ?: safe(item.str("cover_url"))
                        url?.let { coverKey(title, year, n) to it }
                    }.toMap()
                save(context, found)
                report(title, "VerseDB series #" + id + " (" + year + "): " + found.size + " cover links from " + rows(body).size + " records.")
            }
            if (read(context, batchKey) == null) {
                val body = fetch(null) ?: return@withContext null
                store(body)
                val complete = pageCount(body) == 1
                save(context, mapOf(batchKey to if (complete) "complete" else "partial"))
            }
            cached(context, title, year, number)?.let { return@withContext it }
            if (read(context, batchKey) == "complete") {
                save(context, mapOf("miss-v4:" + attemptKey to MISS))
                return@withContext null
            }
            // For long runs query only the particular visible issue, with exact number checks.
            val exactBody = fetch(number.toString()) ?: return@withContext null
            attempted.put(attemptKey, System.currentTimeMillis())
            if (pageCount(exactBody) == 1) {
                store(exactBody, number)
                if (cached(context, title, year, number) == null)
                    save(context, mapOf("miss-v4:" + attemptKey to MISS))
            }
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
