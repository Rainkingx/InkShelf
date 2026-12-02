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
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()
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

    private fun safe(value: String): String? = value.toHttpUrlOrNull()
        ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() && value.length < 2048 }?.toString()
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
    fun rememberBatch(context: Context, title: String, year: Int, covers: Map<Int, String>) {
        if (enabled(context)) save(context, covers.mapNotNull { (n, raw) -> safe(raw)?.let { coverKey(title, year, n) to it } }.toMap())
    }
    fun remember(context: Context, title: String, year: Int, number: Int, url: String) {
        if (enabled(context)) safe(url)?.let { save(context, mapOf(coverKey(title, year, number) to it)) }
    }
    // Only a compatibility cache for already verified character-pilot covers.
    // All live artwork requests go through the existing shared issue-cover service.
    suspend fun load(context: Context, title: String, year: Int, number: Int, awaitSlot: Boolean = false): String? {
        if (!enabled(context)) return null
        return cached(context, title, year, number)
            ?: eu.kanade.tachiyomi.ui.manga.InkShelfMetronCovers.awaitVerseCover(context, title, year, number)
    }
    fun reportMatch(title: String, message: String) = report(title, message)

}

@Composable
internal fun ArcVerseCoverCredit(modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    TextButton(modifier = modifier, onClick = { try { uri.openUri("https://versedb.com/") } catch (_: Exception) { } }) {
        Text("Comic book data from VerseDB", color = InkShelf2Colors.Muted, fontSize = 11.sp)
    }
}
