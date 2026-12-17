package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import eu.kanade.tachiyomi.data.database.models.Manga
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** Pins the exact source and comic for this day, even if the shelves refresh or go offline. */
internal class ArcDiscoverSpotlightStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("arc_discover_daily_spotlight", Context.MODE_PRIVATE)

    data class Card(val shelf: ArcDiscoverSpotlightRotation.Shelf, val comic: Manga)

    fun today(
        date: LocalDate,
        enabledSources: Set<Long>,
        pools: Map<ArcDiscoverSpotlightRotation.Shelf, List<Manga>>,
        allowNewPick: Boolean,
    ): Card? {
        val current = runCatching { JSONObject(prefs.getString("rotation", null).orEmpty()) }.getOrNull()
        val savedSource = current?.optLong("source")
        val savedShelf = current?.optString("shelf")?.let(::shelf)
        val savedUrl = current?.optString("url").orEmpty()
        if (current != null && current.optString("day") == date.toString() && savedSource != null &&
            savedSource in enabledSources && savedShelf != null && savedUrl.isNotBlank()
        ) {
            val comic = pools.values.asSequence().flatten().firstOrNull {
                it.source == savedSource && it.url == savedUrl
            } ?: Manga.create(savedSource).apply {
                url = savedUrl
                title = current.optString("title")
                thumbnail_url = current.optString("cover").takeIf { it.isNotBlank() }
            }
            return Card(savedShelf, comic)
        }
        if (!allowNewPick) return null

        val eligible = pools.mapValues { (_, items) ->
            items.filter { it.source in enabledSources && it.url.isNotBlank() && !it.thumbnail_url.isNullOrBlank() }
                .mapNotNull { comic ->
                    InkShelf2GuideEdition.titleKey(comic.title).takeIf { it.isNotBlank() }?.let { it to comic }
                }.distinctBy { it.first }
        }
        val oldSeen = current?.optJSONArray("seen")
        val seen = buildSet {
            if (oldSeen != null) for (i in 0 until oldSeen.length()) add(oldSeen.optString(i))
        }
        val pick = ArcDiscoverSpotlightRotation.choose(
            eligible.mapValues { (_, items) -> items.map { it.first } },
            first = current?.optString("next")?.let(::shelf) ?: ArcDiscoverSpotlightRotation.Shelf.NEW_THIS_WEEK,
            seen = seen,
            last = current?.optString("key"),
        ) ?: return null
        val comic = eligible.getValue(pick.shelf).first { it.first == pick.key }.second
        prefs.edit().putString("rotation", JSONObject().apply {
            put("day", date.toString())
            put("shelf", pick.shelf.name)
            put("next", pick.nextShelf.name)
            put("key", pick.key)
            put("seen", JSONArray(pick.seen.takeLastForStorage()))
            put("source", comic.source)
            put("url", comic.url)
            put("title", comic.title)
            put("cover", comic.thumbnail_url)
        }.toString()).apply()
        return Card(pick.shelf, comic)
    }

    private fun shelf(value: String) = ArcDiscoverSpotlightRotation.Shelf.entries.firstOrNull { it.name == value }

    // Bound storage even if the changing weekly shelf keeps extending a cycle.
    private fun Set<String>.takeLastForStorage() = toList().takeLast(512)
}
