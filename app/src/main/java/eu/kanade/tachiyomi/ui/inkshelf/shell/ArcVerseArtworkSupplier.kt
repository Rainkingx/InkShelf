package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

/** Provider boundary for the existing ARC issue-cover batch engine.
 * No separate scheduler, no hard-coded series IDs, no Metron requests. */
internal object ArcVerseArtworkSupplier {
    data class Result(val covers: Map<Int, String>, val uniqueEdition: Boolean)
    private data class Series(val id: Int, val title: String, val year: Int)
    private data class Page(val rows: List<JSONObject>, val lastPage: Int)

    private fun JSONObject.str(key: String): String = optString(key).takeUnless { it == "null" }.orEmpty().trim()
    private fun nameKey(title: String) = InkShelf2GuideAutoMatch.key(title)
    private fun url(raw: String): String? = raw.toHttpUrlOrNull()
        ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() && raw.length < 2048 }?.toString()

    private suspend fun page(context: Context, title: String, endpoint: String, args: List<Pair<String, String>>): Page {
        if (!ArcVerseCovers.enabled(context)) throw IOException("VerseDB disabled")
        val request = ("https://versedb.com/api/v1/" + endpoint).toHttpUrl().newBuilder().apply {
            args.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        val path = request.encodedPath.removePrefix("/api/v1/") + "?" + request.encodedQuery.orEmpty()
        val response = InkShelf2VerseDbApi.get(context, path, waitForGap = true, artwork = true)
        val body = response.body ?: run {
            ArcVerseCovers.reportMatch(title, response.message)
            throw IOException(response.message)
        }
        val data = body.optJSONArray("data") ?: throw IOException("Missing VerseDB data")
        val last = body.optJSONObject("meta")?.optInt("last_page", -1) ?: -1
        if (last < 1) throw IOException("Missing VerseDB pagination")
        return Page((0 until data.length()).mapNotNull { data.optJSONObject(it) }, last)
    }

    private fun series(row: JSONObject, title: String, year: Int?): Series? {
        val name = row.str("name")
        val y = row.optInt("start_year")
        val id = row.optInt("id")
        if (id <= 0 || y !in 1900..2100 || nameKey(name) != nameKey(title) || (year != null && y != year)) return null
        if (row.str("medium").let { it.isNotEmpty() && !it.equals("comic", true) }) return null
        if (row.str("language").let { it.isNotEmpty() && !it.equals("en", true) }) return null
        if (row.str("publication_type").lowercase(Locale.ROOT) in setOf("collected_edition", "graphic_novel", "graphic_novel_series")) return null
        if (row.str("format").lowercase(Locale.ROOT) in setOf("hardcover", "tpb", "omnibus", "deluxe")) return null
        return Series(id, name, y)
    }

    private fun number(row: JSONObject) = row.str("issue_number").removePrefix("#").toIntOrNull()
    private fun belongs(row: JSONObject, id: Int) = row.optInt("series_id", -1) == id
    private fun cover(row: JSONObject): String? {
        val images = row.optJSONObject("images")
        return url(images?.str("cover_sm").orEmpty()) ?: url(row.str("cover_url")) ?: url(images?.str("thumb").orEmpty())
    }

    suspend fun lookup(context: Context, title: String, year: Int?, anchor: Int?,
        publish: suspend (Map<Int, String>) -> Unit): Result {
        val candidates = mutableListOf<Series>()
        val args = mutableListOf("q" to title, "medium" to "comic", "languages" to "en", "limit" to "50")
        if (year != null) args += "start_year" to year.toString()
        val first = page(context, title, "series", args + ("page" to "1"))
        candidates += first.rows.mapNotNull { series(it, title, year) }
        if (first.lastPage > 2) {
            ArcVerseCovers.reportMatch(title, "Search is too broad; edition not verified.")
            return Result(emptyMap(), false)
        }
        if (first.lastPage == 2) candidates += page(context, title, "series", args + ("page" to "2")).rows.mapNotNull { series(it, title, year) }
        val distinct = candidates.distinctBy { it.id }
        var selected = distinct.singleOrNull()
        // Same principle as the old Metron matcher: actual source issue number
        // must identify just one of the exact-title candidates.
        if (selected == null && anchor != null && distinct.size in 2..3) {
            val matched = mutableListOf<Series>()
            for (candidate in distinct) {
                val probe = page(context, title, "series/" + candidate.id + "/issues",
                    listOf("q" to anchor.toString(), "limit" to "100"))
                if (probe.lastPage != 1) {
                    ArcVerseCovers.reportMatch(title, "Anchor search is ambiguous.")
                    return Result(emptyMap(), false)
                }
                if (probe.rows.any { belongs(it, candidate.id) && number(it) == anchor }) matched += candidate
            }
            selected = matched.singleOrNull()
        }
        val run = selected ?: run {
            ArcVerseCovers.reportMatch(title, "No unique edition: " + distinct.size + " exact candidates.")
            return Result(emptyMap(), false)
        }
        val covers = mutableMapOf<Int, String>()
        val issueArgs = listOf("limit" to "100", "sort" to "issue_number", "direction" to "asc")
        val initial = page(context, title, "series/" + run.id + "/issues", issueArgs + ("page" to "1"))
        suspend fun consume(data: Page) {
            for ((n, records) in data.rows.filter { belongs(it, run.id) && !it.optBoolean("is_reprint") && !it.optBoolean("is_unreleased") }.groupBy(::number)) {
                if (n == null || n !in 1..999) continue
                val image = records.mapNotNull(::cover).distinct().singleOrNull() ?: continue
                covers.putIfAbsent(n, image)
            }
            ArcVerseCovers.rememberBatch(context, title, run.year, covers)
            publish(covers.toMap())
            ArcVerseCovers.reportMatch(title, "VerseDB " + run.title + " (" + run.year + "): " + covers.size + " covers.")
        }
        consume(initial)
        for (index in 2..minOf(initial.lastPage, 3)) {
            consume(page(context, title, "series/" + run.id + "/issues", issueArgs + ("page" to index.toString())))
        }
        return Result(covers, distinct.size == 1 && year != null)
    }
}
