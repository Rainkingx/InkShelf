package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.text.Html
import eu.kanade.tachiyomi.data.preference.InkShelfDataSaver
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Optional read-only YouTube searches via ARC's quota-limited Worker.
 * No Google credential in the APK. Only public title/edition/issue metadata
 * is sent, never reader progress or the user's library. Results stay separate
 * from the persistent Pulse RSS archive; shared Worker cache expires in 24h.
 */
internal object ArcYouTubeSearch {
    private const val CONFIG = "https://raw.githubusercontent.com/Rainkingx/InkShelf/inkshelf-2.0/editorial/youtube-search.json"
    private const val PREFS = "arc_youtube_search_v1"
    private const val MAX_BYTES = 256 * 1024
    private const val MINUTE = 60_000L
    private val idPattern = Regex("[A-Za-z0-9_-]{11}")
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(16, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
    private val lock = Mutex()
    private data class Cached(val value: Lookup, val expires: Long)
    private val memory = LinkedHashMap<String, Cached>()
    private var endpoint: String? = null
    private var configUntil = 0L

    enum class Status { OK, NOT_READY, WAITING_WIFI, RATE_LIMITED, FAILED }
    data class Lookup(val status: Status, val videos: List<InkShelf2PulseArticle> = emptyList())

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
        if (!enabled) synchronized(memory) { memory.clear() }
    }

    fun openPolicy(context: Context, privacy: Boolean) {
        val url = if (privacy) "https://policies.google.com/privacy" else "https://www.youtube.com/t/terms"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
    }

    suspend fun lookup(
        context: Context, title: String, subject: ArcVideoSubject,
        issues: Set<Int>, broad: Boolean, related: String? = null,
    ): Lookup = withContext(Dispatchers.IO) {
        lock.withLock {
            val name = InkShelf2ComicIdentity.searchTitle(title).trim().take(120)
            if (name.length < 3 || !enabled(context)) return@withLock Lookup(Status.NOT_READY)
            val params = linkedMapOf(
                "title" to name,
                "subject" to subject.name.lowercase(Locale.ROOT),
                "mode" to if (broad) "broad" else "exact",
            )
            if (!broad) {
                InkShelf2ComicIdentity.year(title)?.let { params["year"] = it.toString() }
                if (subject == ArcVideoSubject.SERIES) {
                    issues.filter { it in 1..99999 }.maxOrNull()?.let { params["issue"] = it.toString() }
                }
            } else related?.trim()?.takeIf { it.length in 5..80 }?.let { params["related"] = it }
            val key = params.entries.joinToString("\u001f") { it.key + "=" + it.value.lowercase(Locale.ROOT) }
            val now = SystemClock.elapsedRealtime()
            synchronized(memory) {
                memory.entries.removeAll { it.value.expires <= now }
                memory[key]?.let { return@withLock it.value }
            }
            if (!InkShelfDataSaver.allowsAutomaticNetwork(context)) return@withLock Lookup(Status.WAITING_WIFI)
            val host = resolveEndpoint(now) ?: return@withLock Lookup(Status.NOT_READY)
            val builder = Uri.parse(host).buildUpon().appendPath("v1").appendPath("search")
            params.forEach { (k, v) -> builder.appendQueryParameter(k, v) }
            val result = try {
                val response = request(builder.build().toString())
                when {
                    response.first == 429 -> Lookup(Status.RATE_LIMITED)
                    response.first != 200 -> Lookup(Status.FAILED)
                    else -> Lookup(Status.OK, parse(response.second))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Lookup(Status.FAILED)
            }
            val ttl = when (result.status) {
                Status.OK -> if (result.videos.isEmpty()) 15 * MINUTE else 30 * MINUTE
                Status.RATE_LIMITED -> 15 * MINUTE
                else -> 2 * MINUTE
            }
            if (enabled(context)) synchronized(memory) {
                memory[key] = Cached(result, SystemClock.elapsedRealtime() + ttl)
                while (memory.size > 32) memory.remove(memory.keys.first())
            }
            result
        }
    }

    private suspend fun resolveEndpoint(now: Long): String? {
        if (now < configUntil) return endpoint
        try {
            val (code, raw) = request(CONFIG)
            if (code != 200) throw IllegalStateException("Configuration unavailable")
            val config = JSONObject(raw)
            val url = config.optString("endpoint").trim().trimEnd('/')
            val uri = Uri.parse(url)
            val host = uri.host.orEmpty().lowercase(Locale.ROOT)
            endpoint = url.takeIf {
                config.optInt("version") == 1 && uri.scheme == "https" &&
                    host.matches(Regex("arc-youtube-search\\.[a-z0-9-]+\\.workers\\.dev")) &&
                    uri.encodedAuthority == host && uri.path.orEmpty().isEmpty() &&
                    uri.query == null && uri.fragment == null
            }
            configUntil = now + if (endpoint != null) 360 * MINUTE else 5 * MINUTE
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            endpoint = null
            configUntil = now + 5 * MINUTE
        }
        return endpoint
    }

    private suspend fun request(url: String): Pair<Int, String> {
        val req = Request.Builder().url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/json")
            .build()
        return client.newCall(req).await().use { response ->
            if (!response.isSuccessful) return@use response.code to ""
            val stream = response.body?.byteStream() ?: return@use response.code to ""
            val bytes = ByteArrayOutputStream()
            stream.use {
                val buffer = ByteArray(8192)
                while (true) {
                    val read = it.read(buffer)
                    if (read < 0) break
                    if (bytes.size() + read > MAX_BYTES) throw IllegalStateException("Oversized response")
                    bytes.write(buffer, 0, read)
                }
            }
            response.code to bytes.toString("UTF-8")
        }
    }

    private fun parse(raw: String): List<InkShelf2PulseArticle> {
        val json = JSONObject(raw)
        require(json.optInt("version") == 1)
        val rows = json.getJSONArray("videos")
        val output = ArrayList<InkShelf2PulseArticle>()
        for (i in 0 until minOf(rows.length(), 25)) {
            val row = rows.optJSONObject(i) ?: continue
            val id = row.optString("id").takeIf(idPattern::matches) ?: continue
            val title = Html.fromHtml(row.optString("title"), Html.FROM_HTML_MODE_LEGACY).toString().trim()
            val channel = Html.fromHtml(row.optString("channel"), Html.FROM_HTML_MODE_LEGACY).toString().trim()
            if (title.isBlank() || channel.isBlank()) continue
            val published = runCatching {
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(row.optString("publishedAt"))?.time
            }.getOrNull() ?: 0L
            val thumbnail = row.optString("thumbnail").takeIf {
                val uri = Uri.parse(it)
                uri.scheme == "https" && uri.host == "i.ytimg.com" &&
                    uri.encodedAuthority == "i.ytimg.com"
            }
            output += InkShelf2PulseArticle(
                title = title, url = "https://www.youtube.com/watch?v=$id",
                publisher = channel, publishedAt = published,
                imageUrl = thumbnail, isVideo = true,
            )
        }
        return output.distinctBy { it.url }
    }
}
