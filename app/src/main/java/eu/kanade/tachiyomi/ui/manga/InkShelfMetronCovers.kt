package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.network.ArcMetronGate
import eu.kanade.tachiyomi.data.cache.ArcSharedArtwork
import eu.kanade.tachiyomi.data.cache.ArcComicIdentity
import eu.kanade.tachiyomi.data.cache.ArcComicIdentityPolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import eu.kanade.tachiyomi.network.ArcMetronDiagnostics
import eu.kanade.tachiyomi.network.ArcMetronException

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.ui.inkshelf.shell.InkShelf2MetronTokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.Locale

/**
 * Optional, user-authorized issue covers from Metron.
 *
 * A series is accepted only with a strict title match AND (where available)
 * its publication start year. If several different volumes match and no year
 * is known, use the extension cover instead. No guesswork and no scraping.
 *
 * Verified issue covers are cached for a week rather than
 * asking Metron for every visible RecyclerView row.
 */
internal object InkShelfMetronCovers {
    // Bump version so old failed title matches cannot keep masking correct covers.
    private const val CACHE_PREFS = "inkshelf_metron_covers_v3"
    private const val CACHE_OK_MS = 7L * 24L * 60L * 60L * 1000L
    private const val CACHE_MISS_MS = 60L * 60L * 1000L
    private const val MAX_ISSUE_PAGES_PER_BATCH = 10


    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val coverLookupMutex = Mutex()
    private val cache = mutableMapOf<String, Entry>()
    private val failedUntil = mutableMapOf<String, Long>()
    private const val FAILURE_COOLDOWN_MS = 5L * 60L * 1000L
    private class Listener(
        val number: Int,
        private val onFound: (String) -> Unit,
        private val onFinished: () -> Unit,
    ) {
        @Volatile var active = true
        // Only accessed under lock.
        var key: String? = null
        fun found(url: String) {
            if (active) {
                ArcMetronDiagnostics.record("Cover lookup: URL delivered to row")
                onFound(url)
            }
        }
        fun finished() { if (active) onFinished() }
    }
    private class Batch(val listeners: MutableList<Listener>) {
        var job: Job? = null
        var covers: Map<Int, String> = emptyMap()
    }
    private val pending = mutableMapOf<String, Batch>()

    /** Disposing the last interested row cancels queued and active network work. */
    private fun unsubscribe(listener: Listener) {
        val job = synchronized(lock) {
            listener.active = false
            val key = listener.key ?: return
            val batch = pending[key] ?: return
            if (!batch.listeners.remove(listener) || batch.listeners.isNotEmpty()) return
            pending.remove(key)
            batch.job
        }
        job?.cancel()
    }

    private data class Entry(
        val expiresAt: Long,
        val covers: Map<Int, String>,
        val missingExpiresAt: Long = expiresAt,
        val nextPage: String? = null,
    )

    private fun configuredToken(context: Context): String? =
        // InkShelf 2.0 has its own Keystore-backed credential form. Prefer it
        // while preserving existing InkShelf 1 issue cover settings.
        InkShelf2MetronTokenStore(context).read()?.takeIf(String::isNotBlank)
            ?: InkShelfMetronCredentials.get(context)?.takeIf(String::isNotBlank)

    fun hasCalendarToken(context: Context): Boolean = configuredToken(context) != null

    // Use the same authenticated client and rate limiter as issue artwork.
    // Only request a bounded date window, never the user's library titles.
    suspend fun fetchReleaseCalendar(context: Context, from: String, through: String): Pair<List<JSONObject>, Boolean> =
        withContext(Dispatchers.IO) {
            val token = configuredToken(context) ?: error("Connect Metron first")
            var next: HttpUrl? = endpoint("issue").newBuilder()
                .addQueryParameter("store_date_range_after", from)
                .addQueryParameter("store_date_range_before", through)
                .build()
            val rows = mutableListOf<JSONObject>()
            repeat(8) {
                val url = next ?: return@withContext rows to false
                val body = getJson(context, url, token, "Release Radar") ?: error("No Metron calendar data")
                val results = body.optJSONArray("results") ?: error("Invalid Metron calendar data")
                for (i in 0 until results.length()) results.optJSONObject(i)?.let { rows += it }
                val raw = body.optString("next").takeIf { it.isNotBlank() && it != "null" }
                next = raw?.toHttpUrlOrNull()?.takeIf {
                    it.scheme == "https" && it.host == "metron.cloud" && it.encodedPath == "/api/issue/"
                }
                if (raw != null && next == null) return@withContext rows to true
            }
            rows to (next != null)
        }

    fun requestIssueCover(
        context: Context,
        manga: Manga,
        issueNumber: Int,
        anchorIssueNumber: Int? = null,
        onFound: (String) -> Unit,
    ): () -> Unit =
        requestIssueCover(context, manga.title, issueNumber, anchorIssueNumber, onFound = onFound)

    /** Metadata-only subscription; callers may dispose it when their row leaves the screen. */
    fun requestIssueCover(
        context: Context,
        title: String,
        issueNumber: Int,
        anchorIssueNumber: Int? = null,
        onFinished: () -> Unit = {},
        onFound: (String) -> Unit,
    ): () -> Unit {
        val listener = Listener(issueNumber, onFound, onFinished)
        scope.launch {
            requestIssueCoverOnIo(context.applicationContext, title, anchorIssueNumber, listener)
        }
        return { unsubscribe(listener) }
    }

    private suspend fun requestIssueCoverOnIo(
        context: Context,
        title: String,
        anchorIssueNumber: Int?,
        listener: Listener,
    ) {
        if (!listener.active) return
        val issueNumber = listener.number
        ArcMetronDiagnostics.record("Cover lookup: row requested")
        if (issueNumber !in 1..999) {
            withContext(Dispatchers.Main) { listener.finished() }
            return
        }
        val cleanTitle = seriesTitle(title)
        if (cleanTitle.length < 3) {
            withContext(Dispatchers.Main) { listener.finished() }
            return
        }
        val year = publicationYear(title)
        if (year != null) {
            val shared = cachedExactCover(context, cleanTitle, year, issueNumber)
            if (shared != null) {
                withContext(Dispatchers.Main) { listener.found(shared); listener.finished() }
                return
            }
        }
        val anchor = anchorIssueNumber?.takeIf { it in 1..999 }
        val key = "${normalized(cleanTitle)}|${year ?: "unknown"}|${anchor ?: "unanchored"}"
        val sharedKey = year?.let { "${normalized(cleanTitle)}|$it|verified-unique" }
        var cachedUrl: String? = null
        var inFlightUrl: String? = null
        var startJob: Job? = null
        var hadCache = false
        synchronized(lock) {
            // A row can disappear before its IO registration has run.
            if (!listener.active) return
            val now = System.currentTimeMillis()
            val shared = sharedKey?.let { alias ->
                (cache[alias] ?: loadCache(context, alias)?.also { cache[alias] = it })
                    ?.takeIf { it.expiresAt > now && it.covers.containsKey(issueNumber) }
            }
            val entry = shared ?: cache[key] ?: loadCache(context, key)?.also { cache[key] = it }
            val known = entry?.covers?.get(issueNumber)
            failedUntil.entries.removeAll { it.value <= now }
            if ((entry != null && entry.expiresAt > now &&
                    (known != null || entry.missingExpiresAt > now)) ||
                (failedUntil[key] ?: 0L) > now || !ArcMetronGate.canRequest(context) || !hasCalendarToken(context)) {
                hadCache = true
                cachedUrl = known
            } else {
                inFlightUrl = known
                listener.key = key
                val batch = pending[key]
                if (batch != null) {
                    batch.listeners.add(listener)
                    inFlightUrl = batch.covers[issueNumber] ?: inFlightUrl
                } else {
                    val created = Batch(mutableListOf(listener))
                    pending[key] = created
                    // Assign the job before releasing the lock, so disposal
                    // can cancel even a lookup that has not started.
                    created.job = scope.launch(start = CoroutineStart.LAZY) {
                        fetchBatch(context, key, sharedKey, cleanTitle, year, anchor, created)
                    }
                    startJob = created.job
                }
            }
        }
        startJob?.start()
        if (hadCache) {
            if (cachedUrl == null) ArcMetronDiagnostics.record("Cover lookup: no URL from cache or gate")
            if (cachedUrl != null) ArcMetronDiagnostics.record("Issue artwork URL cache hits")
            withContext(Dispatchers.Main) {
                cachedUrl?.let(listener::found)
                listener.finished()
            }
        } else {
            inFlightUrl?.let { url -> withContext(Dispatchers.Main) { listener.found(url) } }
        }
    }

    internal fun cachedExactCover(context: Context, title: String, year: Int, number: Int): String? {
        val clean = seriesTitle(title)
        val alias = "${normalized(clean)}|$year|verified-unique"
        val old = synchronized(lock) { cache[alias] ?: loadCache(context, alias) }
        if (old != null && old.expiresAt > System.currentTimeMillis()) {
            old.covers[number]?.let { url ->
                ArcSharedArtwork.remember(context, clean, year, number, url, fetched = old.expiresAt - CACHE_OK_MS)
            }
        }
        return ArcSharedArtwork.get(context, clean, year, number)
    }

    private suspend fun fetchBatch(
        context: Context,
        key: String,
        sharedKey: String?,
        cleanTitle: String,
        year: Int?,
        anchor: Int?,
        batch: Batch,
    ) {
        val result = try {
            coverLookupMutex.withLock {
            if (year != null) {
                val current = synchronized(lock) { batch.listeners.filter { it.active }.map { it.number }.distinct() }
                val saved = current.mapNotNull { number -> cachedExactCover(context, cleanTitle, year, number)?.let { number to it } }.toMap()
                if (current.isNotEmpty() && saved.size == current.size) {
                    val listeners = synchronized(lock) {
                        if (pending[key] !== batch) emptyList() else if (batch.listeners.all { it.number in saved }) {
                            pending.remove(key)
                            batch.listeners.toList()
                        } else emptyList()
                    }
                    if (listeners.isNotEmpty()) {
                        withContext(Dispatchers.Main) { listeners.forEach { saved[it.number]?.let(it::found); it.finished() } }
                        return
                    }
                }
            }
            val token = configuredToken(context)
            if (token.isNullOrBlank()) null else
                lookupSeriesIssues(context, cleanTitle, year, token, anchor) { partial, uniqueEdition ->
                    val listeners = synchronized(lock) {
                        if (pending[key] !== batch) emptyList() else {
                            batch.covers = partial
                            if (partial.isNotEmpty()) {
                                val now = System.currentTimeMillis()
                                fun retain(cacheKey: String) {
                                    val old = (cache[cacheKey] ?: loadCache(context, cacheKey))?.takeIf { it.expiresAt > now }
                                    val entry = Entry(now + CACHE_OK_MS, old?.covers.orEmpty() + partial, 0L)
                                    cache[cacheKey] = entry
                                    runCatching { saveCache(context, cacheKey, entry) }
                                }
                                retain(key)
                                if (uniqueEdition && sharedKey != null) retain(sharedKey)
                            }
                            batch.listeners.toList()
                        }
                    }
                    withContext(Dispatchers.Main) {
                        listeners.forEach { listener ->
                            partial[listener.number]?.let(listener::found)
                        }
                    }
                    synchronized(lock) {
                        pending[key] === batch && batch.listeners.any { it.active && it.number !in partial }
                    }
                }
            }
        } catch (cancel: CancellationException) {
            ArcMetronDiagnostics.record("Cover lookup: batch cancelled")
            // Navigation is not an API failure or a missing cover.
            throw cancel
        } catch (_: Exception) {
            ArcMetronDiagnostics.record("Cover lookup: batch failed")
            null
        }
        if (result != null && result.covers.isEmpty()) ArcMetronDiagnostics.record("Cover lookup: empty result")
        val entry = result?.let { lookup ->
            val now = System.currentTimeMillis()
            Entry(now + if (lookup.covers.isEmpty()) CACHE_MISS_MS else CACHE_OK_MS,
                lookup.covers, if (lookup.stoppedEarly) 0L else now + CACHE_MISS_MS)
        }
        val share = result?.uniqueEdition == true && entry != null &&
            entry.covers.isNotEmpty() && sharedKey != null
        val listeners = synchronized(lock) {
            // An old cancelled batch must not remove a newly queued lookup
            // for the same title or overwrite its cache.
            if (pending[key] !== batch) return
            if (entry != null) {
                val now = System.currentTimeMillis()
                fun retain(cacheKey: String) {
                    val old = (cache[cacheKey] ?: loadCache(context, cacheKey))?.takeIf { it.expiresAt > now }
                    val merged = entry.copy(
                        expiresAt = maxOf(entry.expiresAt, old?.expiresAt ?: 0L),
                        covers = old?.covers.orEmpty() + entry.covers,
                    )
                    cache[cacheKey] = merged
                    runCatching { saveCache(context, cacheKey, merged) }
                }
                retain(key)
                failedUntil.remove(key)
                if (share && sharedKey != null) retain(sharedKey)
            } else {
                failedUntil[key] = System.currentTimeMillis() + FAILURE_COOLDOWN_MS
            }
            pending.remove(key)
            batch.listeners.toList()
        }
        withContext(Dispatchers.Main) {
            listeners.forEach { listener ->
                entry?.covers?.get(listener.number)?.let(listener::found)
                listener.finished()
            }
        }
    }

    /**
     * A safe, user-triggered health check. Reports HTTP errors and confirmed
     * matches without exposing the user's token in logs or messages.
     */
    suspend fun testConnection(context: Context): String = withContext(Dispatchers.IO) {
        val token = InkShelfMetronCredentials.get(context)
            ?: return@withContext "No Metron token saved. Add one first."
        try {
            val search = endpoint("series").newBuilder()
                .addQueryParameter("name", "Absolute Wonder Woman")
                .addQueryParameter("year_began", "2024")
                .build()
            val response = getJson(context, search, token)
                ?: return@withContext "Connected to Metron, but received no series data."
            val results = response.optJSONArray("results")
                ?: return@withContext "Connected to Metron, but series data was unavailable."
            val ids = buildList {
                for (index in 0 until results.length()) {
                    val candidate = results.optJSONObject(index) ?: continue
                    val title = candidate.optString("series")
                        .ifBlank { candidate.optString("name") }
                    if (normalized(seriesTitle(title)) != "absolute wonder woman") continue
                    if (candidate.optInt("year_began") != 2024) continue
                    val id = candidate.optInt("id")
                    if (id > 0) add(id)
                }
            }.distinct()
            if (ids.isEmpty()) {
                return@withContext "Metron token works, but no exact Absolute Wonder Woman (2024) series was found."
            }
            if (ids.size > 1) {
                return@withContext "Metron token works, but multiple matching series need disambiguation."
            }
            val issueResponse = getJson(
                context,
                endpoint("series", ids.single().toString(), "issue_list"),
                token,
            ) ?: return@withContext "Series matched, but Metron returned no issue list."
            val issues = issueResponse.optJSONArray("results")
                ?: return@withContext "Series matched, but Metron returned no issue data."
            var validCovers = 0
            for (index in 0 until issues.length()) {
                val issue = issues.optJSONObject(index) ?: continue
                if (validImageUrl(issue.optString("image"))) validCovers++
            }
            "Metron connected. Absolute Wonder Woman (2024) matched: $validCovers issue covers on the first page."
        } catch (error: ArcMetronException) {
            when (error.status) {
                401 -> "Metron rejected the token (HTTP 401). Check or regenerate it."
                403 -> "Metron denied access (HTTP 403). Check API permissions."
                429 -> "Metron rate limit reached (HTTP 429). Try again later."
                0 -> error.message ?: "Metron network access is off."
                else -> "Metron request failed (HTTP ${error.status})."
            }
        } catch (_: Exception) {
            "Could not connect to Metron. Check your internet connection and retry."
        }
    }

    /**
     * Match the exact series name and start year where present. When the name
     * belongs to multiple publication runs, verify the highest named issue
     * that the installed source actually lists. This avoids guessing which
     * Invincible, Batman or X-Men volume corresponds to the reader chapters.
     */
    private data class SeriesLookup(val covers: Map<Int, String>, val uniqueEdition: Boolean = false, val stoppedEarly: Boolean = false)

    private suspend fun lookupSeriesIssues(
        context: Context,
        title: String,
        year: Int?,
        token: String,
        anchorNumber: Int?,
        onPartialCovers: suspend (Map<Int, String>, Boolean) -> Boolean,
    ): SeriesLookup {
        ArcMetronDiagnostics.record("Cover lookup: series lookup started")
        if (year == null) ArcMetronDiagnostics.record("Cover lookup: source year missing")
        val savedId = ArcComicIdentity.get(context, title, year)
        var uniqueEdition = savedId != null
        val seriesId = if (savedId != null) {
            ArcMetronDiagnostics.record("Saved series identity hits")
            savedId
        } else {
        val searchUrl = endpoint("series").newBuilder()
            .addQueryParameter("name", title)
            .apply { if (year != null) addQueryParameter("year_began", year.toString()) }
            .build()
        val matches = mutableSetOf<Int>()
        var nextSeries: HttpUrl? = searchUrl
        var searchPages = 0
        while (nextSeries != null && searchPages < 2) {
            val page = getJson(context, nextSeries, token) ?: return SeriesLookup(emptyMap())
            val candidates = page.optJSONArray("results") ?: run {
                ArcMetronDiagnostics.record("Cover lookup: series results missing")
                return SeriesLookup(emptyMap())
            }
            ArcMetronDiagnostics.record("Cover lookup: series search page")
            for (i in 0 until candidates.length()) {
                val item = candidates.optJSONObject(i) ?: continue
                ArcMetronDiagnostics.record("Cover lookup: series candidate")
                val itemTitle = item.optString("series")
                    .ifBlank { item.optString("name") }
                if (normalized(seriesTitle(itemTitle)) != normalized(title)) {
                    ArcMetronDiagnostics.record("Cover lookup: title rejected")
                    continue
                }
                if (year != null && item.optInt("year_began") != year) {
                    ArcMetronDiagnostics.record("Cover lookup: year rejected")
                    continue
                }
                ArcMetronDiagnostics.record("Cover lookup: exact candidate")
                val id = item.optInt("id", 0)
                if (id > 0) matches.add(id)
            }
            searchPages++
            val rawNext = page.optString("next").takeUnless { it.isBlank() || it == "null" }
            nextSeries = rawNext?.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host == "metron.cloud" && it.encodedPath == "/api/series/" }
            if (rawNext != null && nextSeries == null) return SeriesLookup(emptyMap())
        }

        if (matches.isEmpty()) ArcMetronDiagnostics.record("Cover lookup: no exact series")
        if (matches.size > 1) ArcMetronDiagnostics.record("Cover lookup: ambiguous series")
        if (nextSeries != null) ArcMetronDiagnostics.record("Cover lookup: series page limit reached")
        val verifiedId = ArcComicIdentityPolicy.verifiedId(matches, nextSeries == null, year)
        uniqueEdition = verifiedId != null
        val selectedId = if (matches.size == 1 && nextSeries == null) {
            matches.single()
        } else if (matches.size > 1 && nextSeries == null && anchorNumber != null) {
            // Metron supports exact issue-number filters, including the image.
            // Require ONE matching series among the already exact-title matches.
            // A reprint/alternate run that also has this issue remains ambiguous.
            val anchorUrl = endpoint("issue").newBuilder()
                .addQueryParameter("series_name", title)
                .addQueryParameter("number", anchorNumber.toString())
                .apply { if (year != null) addQueryParameter("series_year_began", year.toString()) }
                .build()
            val anchorPage = getJson(context, anchorUrl, token) ?: return SeriesLookup(emptyMap())
            if (!anchorPage.isNull("next") && anchorPage.optString("next").isNotBlank()) return SeriesLookup(emptyMap())
            val issues = anchorPage.optJSONArray("results") ?: return SeriesLookup(emptyMap())
            val matchingSeries = mutableSetOf<Int>()
            for (i in 0 until issues.length()) {
                val issue = issues.optJSONObject(i) ?: continue
                if (issue.optString("number").trim() != anchorNumber.toString()) continue
                val series = issue.optJSONObject("series") ?: continue
                val id = series.optInt("id", 0)
                if (id !in matches) continue
                if (normalized(seriesTitle(series.optString("name"))) != normalized(title)) continue
                if (year != null && series.optInt("year_began") != year) continue
                matchingSeries.add(id)
            }
            matchingSeries.singleOrNull()
        } else {
            null
        } ?: run {
            ArcMetronDiagnostics.record("Cover lookup: series not selected")
            return SeriesLookup(emptyMap())
        }
        // Persist only after a successful issue-list response, below.
        selectedId
        }

        ArcMetronDiagnostics.record("Cover lookup: series selected")
        val firstPage = endpoint("series", seriesId.toString(), "issue_list")
        // A continuation belongs to the resolved Metron ID, never a guessed title.
        // Keep it briefly so new rows can resume without fetching earlier pages.
        val progressKey = "issue-pages|$seriesId"
        fun validNext(raw: String?): HttpUrl? = raw?.toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.host == firstPage.host && it.port == firstPage.port &&
                it.username.isEmpty() && it.password.isEmpty() &&
                it.encodedPath == firstPage.encodedPath
        }
        val progress = loadCache(context, progressKey)?.takeIf {
            it.expiresAt > System.currentTimeMillis() && validNext(it.nextPage) != null
        }
        val covers = progress?.covers.orEmpty().toMutableMap()
        var nextUrl: HttpUrl? = validNext(progress?.nextPage) ?: firstPage
        if (progress != null) {
            ArcMetronDiagnostics.record("Cover lookup: resumed cached pagination")
            if (!onPartialCovers(covers.toMap(), uniqueEdition)) {
                return SeriesLookup(covers, uniqueEdition, stoppedEarly = true)
            }
        }
        val visited = mutableSetOf<HttpUrl>()
        var pages = 0
        while (nextUrl != null && pages < MAX_ISSUE_PAGES_PER_BATCH) {
            val pageUrl = nextUrl
            if (!visited.add(pageUrl)) {
                ArcMetronDiagnostics.record("Cover lookup: repeated pagination URL")
                prefs(context).edit().remove(progressKey).apply()
                return SeriesLookup(covers, uniqueEdition, stoppedEarly = true)
            }
            val body = try {
                getJson(context, pageUrl, token)
            } catch (error: ArcMetronException) {
                if (error.status in listOf(404, 410)) {
                    prefs(context).edit().remove(progressKey).apply()
                    if (savedId != null && pageUrl == firstPage) {
                        ArcComicIdentity.invalidate(context, title, year, savedId)
                    }
                }
                throw error
            } ?: return SeriesLookup(covers, uniqueEdition, stoppedEarly = true)
            val issues = body.optJSONArray("results")
            if (issues == null) {
                ArcMetronDiagnostics.record("Cover lookup: issue results missing")
                return SeriesLookup(covers, uniqueEdition, stoppedEarly = true)
            }
            ArcMetronDiagnostics.record("Cover lookup: issue page received")
            if (issues.length() == 0) ArcMetronDiagnostics.record("Cover lookup: empty issue page")
            if (pages == 0 && uniqueEdition && savedId == null && issues.length() > 0) {
                ArcComicIdentity.remember(context, title, year, seriesId)
            }
            for (i in 0 until issues.length()) {
                val issue = issues.optJSONObject(i) ?: continue
                ArcMetronDiagnostics.record("Cover lookup: issue returned")
                val number = issue.optString("number")
                    .trim()
                    .removePrefix("#")
                    .toIntOrNull()
                if (number == null || number !in 1..999) {
                    ArcMetronDiagnostics.record("Cover lookup: issue number rejected")
                    continue
                }
                val image = issue.optString("image")
                if (!validImageUrl(image)) {
                    ArcMetronDiagnostics.record("Cover lookup: missing or invalid image URL")
                    continue
                }
                ArcMetronDiagnostics.record("Cover lookup: valid image URL")
                // Standard cover only, never a guessed variant.
                covers.putIfAbsent(number, image)
                if (uniqueEdition && year != null) ArcSharedArtwork.remember(context, title, year, number, image, issue.optInt("id"), seriesId)
            }
            pages++
            val rawNext = body.optString("next").takeUnless { it.isBlank() || it == "null" }
            nextUrl = validNext(rawNext)
            val invalidNext = rawNext != null && (nextUrl == null || visited.contains(nextUrl))
            if (invalidNext) {
                ArcMetronDiagnostics.record("Cover lookup: invalid pagination continuation")
            }
            // Persist before callbacks: leaving the screen can cancel the batch.
            val continuation = nextUrl
            if (continuation != null && !invalidNext) {
                val entry = Entry(System.currentTimeMillis() + CACHE_MISS_MS,
                    covers.toMap(), 0L, continuation.toString())
                runCatching { saveCache(context, progressKey, entry) }
            } else {
                prefs(context).edit().remove(progressKey).apply()
            }
            val moreNeeded = onPartialCovers(covers.toMap(), uniqueEdition)
            if (invalidNext || !moreNeeded || nextUrl == null) {
                return SeriesLookup(covers, uniqueEdition, stoppedEarly = invalidNext || nextUrl != null)
            }
        }
        if (nextUrl != null) ArcMetronDiagnostics.record("Cover lookup: issue page limit reached")
        // A bounded batch is not proof that an unfetched cover is missing.
        return SeriesLookup(covers, uniqueEdition, stoppedEarly = nextUrl != null)
    }

    /** Strict, single-issue fallback for long or ambiguous series; same API throttle. */
    suspend fun exactIssueCover(context: Context, title: String, year: Int, number: Int): String? =
        withContext(Dispatchers.IO) {
            coverLookupMutex.withLock {
            cachedExactCover(context, title, year, number)?.let { return@withLock it }
            if (!ArcMetronGate.canRequest(context)) return@withLock null
            val token = configuredToken(context.applicationContext) ?: return@withContext null
            val url = endpoint("issue").newBuilder()
                .addQueryParameter("series_name", title)
                .addQueryParameter("series_year_began", year.toString())
                .addQueryParameter("number", number.toString())
                .build()
            val response = getJson(context, url, token, "Events exact issue") ?: return@withContext null
            if (!response.isNull("next") && response.optString("next").isNotBlank())
                return@withContext null
            val rows = response.optJSONArray("results") ?: return@withContext null
            val matches = buildList<Pair<Int, String>> {
                for (index in 0 until rows.length()) {
                    val issue = rows.optJSONObject(index) ?: continue
                    val series = issue.optJSONObject("series") ?: continue
                    val suppliedYear = series.optInt("year_began", 0)
                    if (normalized(seriesTitle(series.optString("name"))) != normalized(seriesTitle(title)) ||
                        suppliedYear != year ||
                        issue.optString("number").trim().toIntOrNull() != number) continue
                    val id = issue.optInt("id", 0)
                    val image = issue.optString("image")
                    if (id > 0 && validImageUrl(image)) add(id to image)
                }
            }.distinct()
            matches.singleOrNull()?.let { (id, image) ->
                ArcSharedArtwork.remember(context, seriesTitle(title), year, number, image, id)
                image
            }
            }
        }

    private suspend fun getJson(context: Context, url: HttpUrl, token: String, feature: String = "Issue artwork lookup"): JSONObject? =
        JSONObject(ArcMetronGate.get(context, url.toString(), token, feature = feature))

    private fun endpoint(vararg parts: String): HttpUrl {
        val builder = HttpUrl.Builder().scheme("https").host("metron.cloud")
            .addPathSegment("api")
        parts.forEach { builder.addPathSegment(it) }
        return builder.addPathSegment("").build()
    }

    // Supports (2024), (2024-), (2024–), and (2024–Ongoing), as
    // commonly returned by Western comic reading extensions.
    private val seriesYearTag = Regex(
        """\s*[\(\[]((?:19|20)\d{2})(?:\s*[-–—]\s*(?:(?:19|20)\d{2}|ongoing|present)?)?\s*[\)\]]""",
        RegexOption.IGNORE_CASE,
    )

    private fun seriesTitle(raw: String): String = raw
        .replace(seriesYearTag, " ")
        .replace(Regex("""\s+Vol(?:ume)?\.?\s*\d+\s*$""", RegexOption.IGNORE_CASE), "")
        .trim()

    private fun publicationYear(raw: String): Int? =
        seriesYearTag.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun normalized(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

    private fun validImageUrl(url: String): Boolean =
        url.length < 2048 && runCatching {
            val parsed = Uri.parse(url)
            parsed.scheme.equals("https", ignoreCase = true) &&
                !parsed.host.isNullOrBlank() && !parsed.authority.orEmpty().contains("@")
        }.getOrDefault(false)

    private fun prefs(context: Context) =
        context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)

    private fun loadCache(context: Context, key: String): Entry? = runCatching {
        val raw = prefs(context).getString(key, null) ?: return null
        val root = JSONObject(raw)
        val covers = root.optJSONObject("covers") ?: JSONObject()
        val map = buildMap<Int, String> {
            val keys = covers.keys()
            while (keys.hasNext()) {
                val number = keys.next().toIntOrNull() ?: continue
                val url = covers.optString(number.toString())
                if (validImageUrl(url)) put(number, url)
            }
        }
        val expires = root.optLong("expires", 0L)
        // Old cache entries cannot distinguish a complete scan from the old three-page cap.
        val missingExpires = if (root.optInt("paginationVersion", 0) == 1)
            root.optLong("missingExpires", 0L) else 0L
        Entry(expires, map, missingExpires, root.optString("nextPage").takeIf { it.isNotBlank() && it != "null" })
    }.getOrNull()

    private fun saveCache(context: Context, key: String, entry: Entry) {
        val images = JSONObject()
        entry.covers.forEach { (number, url) -> images.put(number.toString(), url) }
        val data = JSONObject().put("expires", entry.expiresAt)
            .put("missingExpires", entry.missingExpiresAt).put("covers", images)
            .put("paginationVersion", 1).put("nextPage", entry.nextPage ?: JSONObject.NULL)
        prefs(context).edit().putString(key, data.toString()).apply()
    }
}
