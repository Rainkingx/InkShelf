package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Opens event issues through the installed J2K extension. All UI stays on the
 * guide details page: only a verified source chapter opens the original reader.
 *
 * Real BatCave series paths take priority. If unavailable, search the native
 * extension using edition-aware aliases, never a generic cover/title guess.
 * Successful series links are cached so other issues in the same run are fast.
 */
internal object InkShelf2GuideAutoReader {
    data class Resolved(val manga: Manga, val chapter: Chapter)

    private const val PREFS = "inkshelf2_guide_series_links_v2"

    private fun key(issue: InkShelf2GuideIssue): String =
        InkShelf2GuideAutoMatch.key(issue.series) + ":" +
            (issue.yearBegan ?: InkShelf2GuideAutoMatch.year(issue.series) ?: 0)

    private fun canonicalPath(url: String): String {
        val parsed = runCatching { java.net.URI(url) }.getOrNull()
        return parsed?.path?.takeIf { it.startsWith("/") }
            ?: "/" + url.substringBefore('?').trimStart('/')
    }

    suspend fun resolve(
        context: Context,
        engine: InkShelf2SourcesEngine,
        sources: List<CatalogueSource>,
        requested: InkShelf2GuideIssue,
        requireExactEdition: Boolean = false,
        onDiagnostic: (String) -> Unit = {},
    ): Resolved? = resolveInternal(context, engine, sources, requested, requireExactEdition, false, onDiagnostic)

    suspend fun resolveCharacter(
        context: Context,
        engine: InkShelf2SourcesEngine,
        sources: List<CatalogueSource>,
        requested: InkShelf2GuideIssue,
    ): Resolved? = resolveInternal(context, engine, sources, requested, true, true) {}

    private suspend fun resolveInternal(
        context: Context,
        engine: InkShelf2SourcesEngine,
        sources: List<CatalogueSource>,
        requested: InkShelf2GuideIssue,
        requireExactEdition: Boolean,
        verifyPageList: Boolean,
        onDiagnostic: (String) -> Unit,
    ): Resolved? = withContext(Dispatchers.IO) {
        if (requested.sourceUnavailable || sources.isEmpty() || (requested.number.toIntOrNull() == null &&
                !requested.number.equals("Full", ignoreCase = true))) {
            return@withContext null
        }

        val issue = if (requested.batcaveIssuePath != null ||
                requested.batcaveSeriesPath != null) requested
            else InkShelf2GuidesData.resolveIssueEdition(context, requested)
        val preferred = sources.firstOrNull {
            it.name.contains("batcave", ignoreCase = true)
        }
        val expectedPath = issue.batcaveSeriesPath?.takeIf(InkShelf2GuideAutoMatch::isSafeSeriesPath)
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cacheKey = (expectedPath?.let { "saved-path:" + it } ?: key(issue)) +
            if (requireExactEdition) ":exact-edition" else ""
        // A discovered native record may differ from the synthetic initial
        // lookup even when both resolve to the same web page.
        val tried = mutableSetOf<Triple<Long, String, String>>()
        var bestDiagnostic = ""
        var bestDiagnosticScore = -1
        fun note(score: Int, message: String) {
            if (score > bestDiagnosticScore) {
                bestDiagnosticScore = score
                bestDiagnostic = message
            }
        }

        fun acceptsEdition(candidate: Manga, actual: Manga): Boolean {
            if (!requireExactEdition) return true
            val pinnedPathMatches = expectedPath != null && candidate.source == preferred?.id &&
                actual.source == candidate.source && canonicalPath(candidate.url) == expectedPath &&
                canonicalPath(actual.url) == expectedPath
            return InkShelf2GuideAutoMatch.strictEditionMatches(requested, candidate.title, actual.title, pinnedPathMatches)
        }

        fun matchedChapter(chapters: List<Chapter>): Chapter? =
            InkShelf2GuideChapterFinder.find(issue, chapters)
                ?.takeUnless { requireExactEdition && it.grouped }?.chapter

        suspend fun verify(comic: Manga): Resolved? = try {
            val source = sources.firstOrNull { it.id == comic.source }
            if (source == null || ArcGuideAvailability.knownBroken(requested, source.name) ||
                !tried.add(Triple(comic.source, comic.url, comic.title))) null else
                withTimeoutOrNull(45_000L) {
                    val (actual, chapters) = engine.ensureIssues(comic)
                    if (!acceptsEdition(comic, actual)) return@withTimeoutOrNull null
                    val sourceName = sources.firstOrNull { it.id == comic.source }?.name ?: "Source"
                    val labels = chapters.take(8).joinToString(", ") { it.name.take(48) }
                    note(if (chapters.isEmpty()) 1 else 2,
                        "$sourceName: ${chapters.size} chapters" +
                            if (labels.isBlank()) "" else " ($labels)")
                    val chapter = matchedChapter(chapters)
                    if (chapter?.id != null) {
                        if (!verifyPageList || ArcGuideAvailability.hasPageList(source, chapter)) Resolved(actual, chapter)
                        else {
                            note(4, "$sourceName: page list unavailable.")
                            null
                        }
                    } else if (chapters.isNotEmpty()) {
                        val (refreshed, freshChapters) = engine.ensureIssues(actual, refreshCached = true)
                        if (!acceptsEdition(comic, refreshed)) return@withTimeoutOrNull null
                        val retryLabels = freshChapters.take(8).joinToString(", ") { it.name.take(48) }
                        note(3, "$sourceName after refresh: ${freshChapters.size} chapters" +
                            if (retryLabels.isBlank()) "" else " ($retryLabels)")
                        val retry = matchedChapter(freshChapters)
                        if (retry?.id != null && (!verifyPageList || ArcGuideAvailability.hasPageList(source, retry))) Resolved(refreshed, retry)
                        else null
                    } else null
                }
        } catch (timeout: TimeoutCancellationException) {
            note(0, "Chapter lookup timed out.")
            null
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            note(0, "Chapter lookup failed (" + error.javaClass.simpleName + ").")
            null
        }

        fun remember(resolved: Resolved): Resolved {
            val manga = resolved.manga
            store.edit().putString(
                cacheKey,
                manga.source.toString() + "\n" + manga.url + "\n" + manga.title,
            ).apply()
            return resolved
        }

        // Preserve a resolved source/series across all event chapters while
        // rechecking that the exact requested issue is actually present.
        val saved = store.getString(cacheKey, null)?.split('\n', limit = 3)
        if (saved != null && saved.size == 3) {
            val sourceId = saved[0].toLongOrNull()
            val source = sources.firstOrNull { it.id == sourceId }
            if (source != null && saved[1].isNotBlank()) {
                val manga = Manga.create(saved[1], saved[2], source.id)
                verify(manga)?.let { return@withContext it }
            }
            store.edit().remove(cacheKey).apply()
        }

        // Imported event indexes retain the source series path. Use it
        // as supplied; never construct paths from comic titles.
        if (preferred != null && expectedPath != null) {
            val remote = Manga.create(expectedPath, issue.series, preferred.id)
            // The normal engine resolves and checks the chapter list; do not
            // request the same series twice before attempting verification.
            verify(remote)?.let { return@withContext remember(it) }
        }

        // The catalogue's naming differs from guide terminology:
        // "Excalibur Vol. 3" is "Excalibur (2004)" on BatCave.
        // Try an exact-year query first and a plain series search second.
        // A different known publication year is never auto-selected.
        val ordered = (listOfNotNull(preferred) + sources.filterNot {
            it.id == preferred?.id
        }).distinctBy { it.id }.filterNot { ArcGuideAvailability.knownBroken(requested, it.name) }.take(5)
        val queries = InkShelf2GuideAutoMatch.queries(issue)
        for (source in ordered) {
            for (query in queries) {
                val found = try {
                    engine.searchAcross(listOf(source), query).results
                } catch (_: TimeoutCancellationException) {
                    note(0, source.name + ": search timed out.")
                    emptyList()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    emptyList()
                }
                if (found.isEmpty()) continue

                if (expectedPath != null && source.id == preferred?.id) {
                    val linked = found.filter {
                        canonicalPath(it.manga.url) == expectedPath
                    }.distinctBy { it.manga.url }
                    if (linked.size == 1) {
                        verify(linked.single().manga)?.let {
                            return@withContext remember(it)
                        }
                    }
                }

                val ranked = found.mapNotNull { candidate ->
                    val rank = InkShelf2GuideAutoMatch.rank(issue, candidate.manga.title)
                    if (rank > 0 && (!requireExactEdition || rank == 3)) candidate to rank else null
                }
                val highest = ranked.maxOfOrNull { it.second } ?: continue
                val eligible = ranked.filter { it.second == highest }
                    .map { it.first.manga }
                    .distinctBy { it.url }
                // Ambiguous title/year results must not silently open the
                // wrong run, even if both runs contain the same issue number.
                if (eligible.size != 1) continue
                verify(eligible.single())?.let { return@withContext remember(it) }
            }
        }
        onDiagnostic(bestDiagnostic.ifBlank { "No matching series returned by enabled sources." })
        null
    }
}
