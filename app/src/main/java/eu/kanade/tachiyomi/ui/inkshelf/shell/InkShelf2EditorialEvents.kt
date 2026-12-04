package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import android.util.AtomicFile
import eu.kanade.tachiyomi.data.preference.InkShelfDataSaver
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Editorial metadata only. The installed sources still resolve all comic chapters. */
internal object InkShelf2EditorialEvents {
    private const val URL = "https://raw.githubusercontent.com/Rainkingx/InkShelf/inkshelf-2.0/editorial/events-v1.json"
    private const val MAX_BYTES = 768 * 1024
    private const val REFRESH_MS = 6L * 60 * 60 * 1000
    private const val RETRY_MS = 30L * 60 * 1000
    private val slugPattern = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
    private val numberPattern = Regex("""(?:Full|[0-9]{1,5}(?:\.[0-9]{1,3})?[A-Za-z]{0,3})""")
    private val mutex = Mutex()
    private val client by lazy {
        OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(12, TimeUnit.SECONDS).build()
    }
    private var cacheLoaded = false
    private var lastAttempt = 0L

    data class Event(val guide: InkShelf2Guide, val year: Int, val issues: List<InkShelf2GuideIssue>)
    data class Snapshot(val revision: Int = 0, val events: Map<String, Event> = emptyMap())

    private val current = MutableStateFlow(Snapshot())
    val snapshot = current.asStateFlow()

    fun event(slug: String): Event? = current.value.events[slug]
    fun guideId(slug: String): Int =
        -(kotlin.math.abs(slug.hashCode().toLong()) % 2_000_000_000L).toInt() - 1

    private fun installedIds() = InkShelf2BatCaveGuides.verified().map { it.id }.toSet()
    private fun cache(context: Context) = AtomicFile(File(context.filesDir, "arc_editorial_events_v1.json"))

    private fun loadLocked(context: Context) {
        if (cacheLoaded) return
        val saved = runCatching { cache(context).openRead().use { readBounded(it) } }.getOrNull()
        saved?.let { parse(it, installedIds()) }?.let { current.value = it }
        cacheLoaded = true
    }

    suspend fun loadCached(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked(context) }
    }

    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        mutex.withLock {
            loadLocked(app)
            if (!InkShelfDataSaver.allowsAutomaticNetwork(app)) return@withLock
            val now = System.currentTimeMillis()
            val file = cache(app)
            if (now - file.baseFile.lastModified() in 0L until REFRESH_MS ||
                now - lastAttempt in 0L until RETRY_MS) return@withLock
            lastAttempt = now
            try {
                val request = Request.Builder().url(URL).header("Accept", "application/json").build()
                val raw = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withLock
                    val body = response.body ?: return@withLock
                    if (body.contentLength() > MAX_BYTES) return@withLock
                    readBounded(body.byteStream())
                }
                currentCoroutineContext().ensureActive()
                val incoming = parse(raw, installedIds()) ?: return@withLock
                val old = current.value
                if (incoming.revision < old.revision || !incoming.events.keys.containsAll(old.events.keys) ||
                    (incoming.revision == old.revision && incoming != old)) return@withLock
                val output = file.startWrite()
                try {
                    output.write(raw.encodeToByteArray())
                    file.finishWrite(output)
                } catch (failure: Exception) {
                    file.failWrite(output)
                    throw failure
                }
                current.value = incoming
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Keep the last verified cache if the network or disk cannot be used.
            }
        }
    }

    private fun readBounded(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val size = input.read(buffer)
            if (size == -1) break
            require(out.size() + size <= MAX_BYTES)
            out.write(buffer, 0, size)
        }
        return out.toByteArray().decodeToString()
    }

    internal fun parse(raw: String, reservedIds: Set<Int>): Snapshot? = runCatching {
        require(raw.length in 1..MAX_BYTES)
        val root = Json.parseToJsonElement(raw) as JsonObject
        require(root.integer("schema") == 1)
        val revision = root.integer("revision").also { require(it > 0) }
        val rows = root.list("events").also { require(it.size in 1..300) }
        val ids = reservedIds.toMutableSet()
        val events = linkedMapOf<String, Event>()
        for (node in rows) {
            val event = node as JsonObject
            val slug = event.string("slug", 72).also { require(slugPattern.matches(it)) }
            val id = guideId(slug)
            require(ids.add(id))
            val title = event.string("title", 100)
            val year = event.integer("year").also { require(it in 1900..2099) }
            val publisher = event.string("publisher", 20).also { require(it == "Marvel" || it == "DC") }
            val guide = InkShelf2Guide(
                id = id, name = title, type = "EVENT", author = "ARC editorial",
                attribution = "ARC reading order · Essential / Complete", rating = 0.0,
                publisher = publisher, batcaveSlug = slug,
                description = event.optionalString("description", 480).orEmpty(),
            )
            val issueIds = mutableSetOf<Int>()
            val sourcePositions = mutableSetOf<Int>()
            val issues = event.list("issues").also {
                require(it.size in 1..500 && event.integer("completeCount") == it.size)
            }.mapIndexed { index, issueNode ->
                val row = issueNode as JsonObject
                val issueId = row.integer("id").also { require(it in 1..999_999 && issueIds.add(it)) }
                val path = row.optionalString("seriesPath", 180)
                val sourcePosition = row.optionalInt("sourcePosition")
                require((path == null) == (sourcePosition == null))
                if (path != null) require(InkShelf2GuideAutoMatch.isSafeSeriesPath(path))
                if (sourcePosition != null) require(sourcePosition in 1..9_999 && sourcePositions.add(sourcePosition))
                InkShelf2GuideIssue(
                    id = issueId, position = index + 1, series = row.string("series", 145),
                    volume = null, number = row.string("number", 12).also { require(numberPattern.matches(it)) },
                    role = if (row.bool("essential")) "Core Issue" else "Optional tie-in",
                    yearBegan = row.optionalInt("year")?.also { require(it in 1900..2099) },
                    batcaveSeriesPath = path, batcaveIssuePath = sourcePosition?.let { "/event/$slug/$it" },
                    issueLabel = row.optionalString("label", 80), sourceUnavailable = path == null,
                )
            }
            require(issues.count { it.isEssential } == event.integer("essentialCount"))
            require(events.put(slug, Event(guide, year, issues)) == null)
        }
        Snapshot(revision, events.toMap())
    }.getOrNull()

    private fun JsonObject.list(key: String) = getValue(key) as JsonArray
    private fun JsonObject.integer(key: String): Int = requireNotNull(optionalInt(key))
    private fun JsonObject.optionalInt(key: String): Int? = get(key)?.let {
        val v = it as JsonPrimitive
        require(!v.isString)
        requireNotNull(v.intOrNull)
    }
    private fun JsonObject.bool(key: String): Boolean {
        val v = getValue(key) as JsonPrimitive
        require(!v.isString)
        return requireNotNull(v.booleanOrNull)
    }
    private fun JsonObject.string(key: String, max: Int): String = requireNotNull(optionalString(key, max))
    private fun JsonObject.optionalString(key: String, max: Int): String? = get(key)?.let {
        val v = it as JsonPrimitive
        require(v.isString)
        v.content.also { value ->
            require(value.length in 1..max && value == value.trim() && value.none { ch -> ch.isISOControl() })
        }
    }
}
