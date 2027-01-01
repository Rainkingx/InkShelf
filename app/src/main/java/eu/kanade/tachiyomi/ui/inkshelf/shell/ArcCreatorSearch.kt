package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Reuse the editorial creator lists, and only expand a full creator name. */
internal fun arcCreatorForSearch(query: String): InkShelf2Spotlight.Event? =
    ArcCreatorSpotlights.all.singleOrNull { arcSearchMatch(query, it.title) == 100 }

/** A real, named edition is required before a result can be promoted. */
internal fun arcCreatorEdition(pick: InkShelf2Spotlight.Series, title: String): Boolean {
    if (InkShelf2Spotlight.edition(pick, title) == InkShelf2Spotlight.Edition.VERIFIED) return true
    val year = InkShelf2GuideEdition.year(title) ?: return false
    return InkShelf2Spotlight.edition(pick, title) == InkShelf2Spotlight.Edition.CHECK_YEAR && year in pick.alternateYears
}

private fun arcCreatorPicks(creator: InkShelf2Spotlight.Event): List<InkShelf2Spotlight.Series> =
    creator.series.distinctBy { InkShelf2GuideEdition.titleKey(it.title) to it.year }.take(6)

/** Only show a source hit if it has a credible link to the named creator.
 * Some extensions return their newest books for a query they do not support.
 * Do not treat that fallback as a creator bibliography.
 */
internal fun arcCreatorRelated(creator: InkShelf2Spotlight.Event, result: InkShelf2SourcesEngine.SourceResult): Boolean {
    val comic = result.manga
    if (arcCreatorPicks(creator).any { arcCreatorEdition(it, comic.title) }) return true
    if (listOfNotNull(comic.author, comic.artist).any { arcSearchMatch(creator.title, it) >= 60 }) return true
    // A named creator collection is relevant, including possessives returned without punctuation.
    return arcSearchMatch(creator.title, comic.title) >= 60 ||
        arcSearchMatch(creator.title + "s", comic.title) >= 60
}

internal fun arcCreatorRankedSeries(
    creator: InkShelf2Spotlight.Event,
    direct: List<InkShelf2SourcesEngine.SourceResult>,
    resolved: List<InkShelf2SourcesEngine.SourceResult>,
): List<InkShelf2SourcesEngine.SourceResult> {
    val pool = direct + resolved
    val promoted = arcCreatorPicks(creator).mapNotNull { pick ->
        pool.firstOrNull { InkShelf2Spotlight.edition(pick, it.manga.title) == InkShelf2Spotlight.Edition.VERIFIED }
            ?: pool.firstOrNull { arcCreatorEdition(pick, it.manga.title) }
    }
    // Keep the landmark editions first and only retain genuinely related direct hits.
    return (promoted + direct.filter { arcCreatorRelated(creator, it) }).distinctBy { it.manga.source to it.manga.url }
}

/** At most six title lookups, two at a time, using installed sources only.
 *  Never invent a comic or change a library entry. No metadata API requests.
 */
internal suspend fun arcResolveCreatorSeries(
    engine: InkShelf2SourcesEngine,
    sources: List<CatalogueSource>,
    creator: InkShelf2Spotlight.Event,
    direct: List<InkShelf2SourcesEngine.SourceResult>,
): List<InkShelf2SourcesEngine.SourceResult> = supervisorScope {
    val ordered = sources.distinctBy { it.id }.sortedByDescending { it.name.contains("batcave", ignoreCase = true) }.take(2)
    if (ordered.isEmpty()) return@supervisorScope emptyList()
    val limiter = Semaphore(2)
    arcCreatorPicks(creator).filterNot { pick -> direct.any { arcCreatorEdition(pick, it.manga.title) } }.map { pick ->
        async {
            limiter.withPermit {
                // A short title query can find variants of the source spelling;
                // only the actual edition matcher decides whether to promote it.
                val query = if (pick.id == "dkr") "Dark Knight" else pick.title
                val hits = engine.searchAcross(ordered, query, sourceTimeoutMillis = 8_000L).results
                hits.firstOrNull { InkShelf2Spotlight.edition(pick, it.manga.title) == InkShelf2Spotlight.Edition.VERIFIED }
                    ?: hits.firstOrNull { arcCreatorEdition(pick, it.manga.title) }
            }
        }
    }.awaitAll().filterNotNull().distinctBy { it.manga.source to it.manga.url }
}
