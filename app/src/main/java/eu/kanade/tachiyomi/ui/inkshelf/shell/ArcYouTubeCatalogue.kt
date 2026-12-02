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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Bounded channel-specific snapshot, refreshed by GitHub Actions.
 * No comic queries, account identifiers, API keys or reading history are sent.
 * No disk persistence of API metadata. Fail closed on expired snapshots.
 */
internal object ArcYouTubeCatalogue {
    private const val URL = "https://rainkingx.github.io/InkShelf/youtube/comicstorian.json"
    private const val PREFS = "arc_youtube_catalogue_v1"
    private const val MAX_BYTES = 256 * 1024
    private const val MAX_ROWS = 400
    private const val DAY = 86_400_000L
    private const val MAX_AGE = 3 * DAY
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
    private data class Snapshot(val fetchedAt: Long, val expiresAt: Long, val videos: List<InkShelf2PulseArticle>)
    @Volatile private var memory: Snapshot? = null
    private var retryAt = 0L

    enum class Status { OK, NOT_READY, WAITING_WIFI, EXPIRED, FAILED }
    data class Lookup(val status: Status, val videos: List<InkShelf2PulseArticle> = emptyList())

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
        if (!enabled) memory = null
    }

    fun openPolicy(context: Context, privacy: Boolean) {
        val url = if (privacy) "https://policies.google.com/privacy" else "https://www.youtube.com/t/terms"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
    }

    suspend fun load(context: Context): Lookup = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!enabled(context)) return@withLock Lookup(Status.NOT_READY)
            val wall = System.currentTimeMillis()
            val elapsed = SystemClock.elapsedRealtime()
            val cached = memory?.takeIf { wall < it.expiresAt }
            if (cached == null) memory = null
            if (cached != null && elapsed - cached.fetchedAt in 0L until DAY) {
                return@withLock Lookup(Status.OK, cached.videos)
            }
            if (!InkShelfDataSaver.allowsAutomaticNetwork(context)) {
                return@withLock cached?.let { Lookup(Status.OK, it.videos) } ?: Lookup(Status.WAITING_WIFI)
            }
            if (elapsed < retryAt) return@withLock cached?.let { Lookup(Status.OK, it.videos) } ?: Lookup(Status.FAILED)
            try {
                val req = Request.Builder().url(URL).header("Accept", "application/json").build()
                val result = client.newCall(req).await().use { response ->
                    if (response.code == 404) return@use Lookup(Status.NOT_READY)
                    if (!response.isSuccessful) return@use Lookup(Status.FAILED)
                    val bytes = ByteArrayOutputStream()
                    val stream = response.body?.byteStream() ?: return@use Lookup(Status.FAILED)
                    stream.use {
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = it.read(buffer)
                            if (read < 0) break
                            if (bytes.size() + read > MAX_BYTES) throw IllegalStateException("Oversized catalogue")
                            bytes.write(buffer, 0, read)
                        }
                    }
                    val json = JSONObject(bytes.toString("UTF-8"))
                    require(json.optInt("version") == 1)
                    require(json.optString("channelId") == "UCmA-0j6DRVQWo4skl8Otkiw")
                    val generated = json.optLong("generatedAt", 0L)
                    val now = System.currentTimeMillis()
                    if (generated <= 0L || generated > now + 300_000L || now - generated >= MAX_AGE) {
                        memory = null
                        return@use Lookup(Status.EXPIRED)
                    }
                    val rows = json.getJSONArray("videos")
                    require(rows.length() <= MAX_ROWS)
                    val output = ArrayList<InkShelf2PulseArticle>()
                    for (i in 0 until rows.length()) {
                        val row = rows.optJSONObject(i) ?: continue
                        val id = row.optString("id").takeIf(idPattern::matches) ?: continue
                        val title = Html.fromHtml(row.optString("title"), Html.FROM_HTML_MODE_LEGACY).toString().trim()
                        if (title.isBlank()) continue
                        val thumbnail = row.optString("thumbnail").takeIf {
                            val uri = Uri.parse(it)
                            uri.scheme == "https" && uri.encodedAuthority == "i.ytimg.com"
                        }
                        output += InkShelf2PulseArticle(
                            title = title, url = "https://www.youtube.com/watch?v=$id",
                            publisher = "Comicstorian", publishedAt = row.optLong("publishedAt"),
                            imageUrl = thumbnail, isVideo = true,
                        )
                    }
                    val videos = output.distinctBy { it.url }
                    if (!enabled(context)) return@use Lookup(Status.NOT_READY)
                    memory = Snapshot(elapsed, generated + MAX_AGE, videos)
                    Lookup(Status.OK, videos)
                }
                retryAt = if (result.status == Status.OK) 0L else elapsed + 15 * 60_000L
                if (result.status == Status.OK || result.status == Status.EXPIRED) result
                else cached?.takeIf { System.currentTimeMillis() < it.expiresAt }?.let { Lookup(Status.OK, it.videos) } ?: result
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                retryAt = elapsed + 15 * 60_000L
                cached?.takeIf { System.currentTimeMillis() < it.expiresAt }?.let { Lookup(Status.OK, it.videos) } ?: Lookup(Status.FAILED)
            }
        }
    }
}
