package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

/** A small subset of the existing character profile picks, not a separate catalogue. */
internal fun ArcCharacters.Character.featuringPicks() = popular.filter { it.featureSeries || it.featuringPath != null }.take(3)

internal fun arcFeaturingCharacter(query: String, matches: List<ArcCharacters.Character>): ArcCharacters.Character? {
    // Prefer the roster's explicit display/identity match (e.g. Peter is
    // labelled Spider-Man). Otherwise require an unambiguous whole alias.
    val identities = matches.filter { character ->
        listOfNotNull(character.name, arcCharacterCanonicalName(character.id, character.name))
            .any { arcSearchMatch(query, it) == 100 }
    }
    val character = if (identities.isNotEmpty()) identities.singleOrNull() else matches.filter {
        (it.exactNames + it.aliases.split('·') + it.query).any { alias -> arcSearchMatch(query, alias) == 100 }
    }.singleOrNull()
    return character?.takeIf { it.featuringPicks().isNotEmpty() }
}

private fun arcFeaturingNames(pick: ArcCharacters.PopularPick): Set<String> =
    (listOf(pick.series) + pick.aliases).map(InkShelf2GuideAutoMatch::key).toSet()

private fun arcFeaturingPath(url: String): String? =
    runCatching { java.net.URI(url).path }.getOrNull()?.let {
        if (it.startsWith("/")) it else "/$it"
    }

internal fun arcFeaturingExactEdition(
    pick: ArcCharacters.PopularPick, candidateTitle: String, url: String, isBatCave: Boolean,
): Boolean {
    if (InkShelf2GuideAutoMatch.key(candidateTitle) !in arcFeaturingNames(pick)) return false
    val year = InkShelf2GuideAutoMatch.year(candidateTitle)
    if (year != null) return year == pick.year
    // Some native cards omit the year. Only a known pin on the same
    // installed provider can prove those editions; never accept a guess.
    val path = pick.featuringPath?.takeIf(InkShelf2GuideAutoMatch::isSafeSeriesPath) ?: return false
    return isBatCave && arcFeaturingPath(url) == path
}

internal fun arcFeaturingAlreadyShown(
    pick: ArcCharacters.PopularPick, title: String, url: String, isBatCave: Boolean,
): Boolean {
    if (arcFeaturingExactEdition(pick, title, url, isBatCave)) return true
    // In direct results an unqualified same-name title also suppresses the
    // recommendation, but can never be opened as the recommended edition.
    return InkShelf2GuideAutoMatch.key(title) in arcFeaturingNames(pick) &&
        InkShelf2GuideAutoMatch.year(title) == null
}

internal fun arcFeaturingMissing(
    character: ArcCharacters.Character, direct: List<InkShelf2SourcesEngine.SourceResult>,
): List<ArcCharacters.PopularPick> = character.featuringPicks().filterNot { pick ->
    direct.any { result ->
        arcFeaturingAlreadyShown(pick, result.manga.title, result.manga.url,
            result.sourceName.contains("batcave", ignoreCase = true))
    }
}

/** Resolve genuine extension search hits; no synthetic manga, issue fetch or library write. */
internal suspend fun arcResolveFeaturingSeries(
    engine: InkShelf2SourcesEngine,
    sources: List<CatalogueSource>,
    picks: List<ArcCharacters.PopularPick>,
): List<InkShelf2SourcesEngine.SourceResult> = supervisorScope {
    val ordered = sources.sortedByDescending { it.name.contains("batcave", ignoreCase = true) }.take(2)
    if (ordered.isEmpty()) return@supervisorScope emptyList()
    picks.take(3).map { pick ->
        async {
            val hits = engine.searchAcross(ordered, pick.series, sourceTimeoutMillis = 8_000L).results
            ordered.firstNotNullOfOrNull { source ->
                val isBatCave = source.name.contains("batcave", ignoreCase = true)
                val matches = hits.filter {
                    it.manga.source == source.id && arcFeaturingExactEdition(pick, it.manga.title, it.manga.url, isBatCave)
                }
                val pinned = if (isBatCave) matches.singleOrNull { arcFeaturingPath(it.manga.url) == pick.featuringPath } else null
                pinned ?: matches.singleOrNull()
            }
        }
    }.awaitAll().filterNotNull().distinctBy { it.manga.source to it.manga.url }
}
