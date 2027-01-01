package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A collection is a distinct edition, never an alias for an individual issue.
 * Only publisher-confirmed contents may be added here. Opening a collection
 * does not bind its combined chapter to an individual event/guide issue.
 */
internal object ArcGuideCollections {
    data class Contains(val series: String, val year: Int, val issues: Set<Int>)

    data class Edition(
        val id: String,
        val title: String,
        val year: Int,
        val aliases: Set<String>,
        val contains: List<Contains>,
    ) {
        fun includes(issue: InkShelf2GuideIssue): Boolean {
            if (issue.sourceUnavailable || issue.explicitSource != null || !issue.issueLabel.isNullOrBlank()) return false
            val number = issue.number.trim().removePrefix("#").toIntOrNull() ?: return false
            val issueYear = issue.yearBegan ?: InkShelf2GuideAutoMatch.year(issue.series) ?: return false
            return contains.any {
                titleKey(it.series) == titleKey(issue.series) &&
                    it.year == issueYear && number in it.issues
            }
        }

        // Unlike serial matching, preserve volume/edition suffixes. A Volume 2
        // or other collection of the same name is not automatically equivalent.
        private fun titleKey(value: String): String = value.trim()
            .replace(Regex("""\s*\((?:19|20)\d{2}(?:[-–—](?:(?:19|20)\d{2})?)?\)\s*$"""), "")
            .lowercase(java.util.Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

        fun matches(title: String): Boolean =
            InkShelf2GuideAutoMatch.year(title) == year &&
                (aliases + this.title).any { titleKey(it) == titleKey(title) }
    }

    // Marvel's collected-edition catalogue confirms Books of Doom (2005) #1–6:
    // https://books.google.com/books/about/Doctor_Doom.html?id=Rh5bEAAAQBAJ
    // Other collections can be added by the same explicit series/year/issue contract.
    val editions = listOf(
        // DC's guide identifies Year One as Batman #404–407 (1987); its
        // publisher confirms the 2007 paperback contains exactly that story.
        // https://www.dc.com/graphic-novels/batman-year-one-1987/batman-year-one-the-deluxe-edition
        // https://www.penguinrandomhouse.com/books/114571/batman-year-one-by-frank-miller-david-mazzucchelli/
        Edition(
            "batman-year-one-1987",
            "Batman: Year One",
            1987,
            setOf("Batman Year One"),
            listOf(Contains("Batman", 1940, (404..407).toSet())),
        ),
        Edition(
            "batman-year-one-2007",
            "Batman: Year One",
            2007,
            setOf("Batman Year One"),
            listOf(Contains("Batman", 1940, (404..407).toSet())),
        ),
        Edition(
            "book-of-doom-2022",
            "Doctor Doom: The Book of Doom Omnibus",
            2022,
            setOf("Doctor Doom: The Book of Doom"),
            listOf(Contains("Books of Doom", 2005, (1..6).toSet())),
        ),
    )

    fun knownFor(issue: InkShelf2GuideIssue): List<Edition> = editions.filter { it.includes(issue) }

    // A distinct collection chapter is not issue #1 of the original series.
    // A source returning a teaser, a preview, or arbitrary issue number is not enough.
    fun fullCollectionLabel(label: String): Boolean =
        label.trim().removePrefix("#").trim().lowercase(java.util.Locale.ROOT) in
            setOf("omnibus", "full", "full book", "complete", "complete edition", "tpb", "hardcover")

    data class Offer(val issue: InkShelf2GuideIssue, val edition: Edition, val manga: Manga, val sourceName: String,
        val coverUrl: String? = manga.thumbnail_url)

    private const val PREFS = "arc_verified_collection_editions_v1"
    private const val CHOICES = "arc_guide_collection_choices_v1"
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()

    fun characterScope(characterId: String) = "character:" + characterId
    fun eventScope(guideId: Int) = "event:" + guideId

    // Include original identity as well as slot ID, so an edited event never
    // inherits the previous issue's selection merely because the ID is reused.
    internal fun choiceKey(scope: String, issue: InkShelf2GuideIssue): String =
        scope + "|" + issue.id + "|" + issue.series.trim().lowercase(java.util.Locale.ROOT) +
            "|" + (issue.yearBegan ?: InkShelf2GuideAutoMatch.year(issue.series)) + "|" + issue.number

    data class Selection(
        val edition: Edition,
        val sourceId: Long,
        val url: String,
        val title: String,
        val coverUrl: String?,
    ) {
        val displayName: String get() = edition.title + " (" + edition.year + ")"
        fun matches(issue: InkShelf2GuideIssue): Boolean =
            edition.includes(issue) && edition.matches(title) && url.isNotBlank()
    }

    fun selected(context: Context, scope: String, issue: InkShelf2GuideIssue): Selection? {
        val raw = context.applicationContext.getSharedPreferences(CHOICES, Context.MODE_PRIVATE)
            .getString(choiceKey(scope, issue), null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val edition = knownFor(issue).firstOrNull { it.id == json.optString("edition") } ?: return null
            Selection(edition, json.getLong("source"), json.getString("url"),
                json.getString("title"), json.optString("cover").takeIf { it.isNotBlank() && it != "null" })
                .takeIf { it.matches(issue) }
        }.getOrNull()
    }

    /** Only called after the reader explicitly chooses the offered edition. */
    fun rememberSelection(context: Context, scope: String, offer: Offer) {
        val manga = offer.manga
        val choice = Selection(offer.edition, manga.source, manga.url, manga.title, offer.coverUrl)
        if (!choice.matches(offer.issue)) return
        val value = JSONObject().put("edition", choice.edition.id).put("source", choice.sourceId)
            .put("url", choice.url).put("title", choice.title).put("cover", choice.coverUrl.orEmpty())
        context.applicationContext.getSharedPreferences(CHOICES, Context.MODE_PRIVATE)
            .edit().putString(choiceKey(scope, offer.issue), value.toString()).apply()
        changes.value += 1
    }

    fun restoreOriginal(context: Context, scope: String, issue: InkShelf2GuideIssue) {
        context.applicationContext.getSharedPreferences(CHOICES, Context.MODE_PRIVATE)
            .edit().remove(choiceKey(scope, issue)).apply()
        // A deliberate restore retries the original rather than the recent miss.
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val prefix = "original-miss:" + InkShelf2GuideAutoMatch.key(issue.series) + ":" +
            (issue.yearBegan ?: InkShelf2GuideAutoMatch.year(issue.series)) + ":" + issue.number + ":"
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { edit.remove(it) }
        edit.apply()
        changes.value += 1
    }

    /** Reopen only the explicitly chosen source/edition; do not silently select another source. */
    suspend fun openSelection(
        engine: InkShelf2SourcesEngine,
        sources: List<CatalogueSource>,
        issue: InkShelf2GuideIssue,
        selection: Selection,
    ): Manga? = withContext(Dispatchers.IO) {
        if (!selection.matches(issue) || sources.none { it.id == selection.sourceId }) return@withContext null
        try {
            withTimeoutOrNull(12_000L) {
                val manga = Manga.create(selection.url, selection.title, selection.sourceId).apply {
                    thumbnail_url = selection.coverUrl
                }
                val (actual, chapters) = engine.ensureIssues(manga)
                actual.takeIf {
                    it.id != null && it.source == selection.sourceId && it.url == selection.url &&
                        selection.edition.matches(it.title) &&
                        chapters.count { chapter -> chapter.id != null && fullCollectionLabel(chapter.name) } == 1
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }


    /**
     * Only invoked after exact issue resolution fails, and only for known collections.
     * Search enabled sources for the explicit edition, verify a full collection entry,
     * then cache its source identity. Never fetch story pages or mark the issue read.
     */
    suspend fun find(
        context: Context,
        engine: InkShelf2SourcesEngine,
        sources: List<CatalogueSource>,
        issue: InkShelf2GuideIssue,
        cachedOnly: Boolean = false,
    ): Offer? = withContext(Dispatchers.IO) {
        val known = knownFor(issue)
        if (known.isEmpty() || sources.isEmpty()) return@withContext null
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val enabled = sources.distinctBy { it.id }.take(5)
        // A short-lived per-issue miss avoids repeating the exact search on
        // immediate retry. A change of enabled sources or expiry retries it.
        val missKey = "original-miss:" + InkShelf2GuideAutoMatch.key(issue.series) + ":" +
            (issue.yearBegan ?: InkShelf2GuideAutoMatch.year(issue.series)) + ":" + issue.number + ":" +
            sources.map { it.id }.distinct().sorted().joinToString(",")
        val lastMiss = prefs.getLong(missKey, 0L)
        if (cachedOnly && (lastMiss == 0L || System.currentTimeMillis() - lastMiss !in 0L until 30L * 60L * 1000L))
            return@withContext null
        fun record(offer: Offer): Offer {
            if (!cachedOnly) prefs.edit().putLong(missKey, System.currentTimeMillis()).apply()
            return offer
        }
        withTimeoutOrNull(30_000L) {
            for (edition in known) {
                suspend fun verify(candidate: Manga, source: CatalogueSource): Offer? {
                    if (candidate.source != source.id || !edition.matches(candidate.title)) return null
                    return try {
                        withTimeoutOrNull(12_000L) {
                            val (actual, chapters) = engine.ensureIssues(candidate)
                            if (actual.source != source.id || !edition.matches(actual.title) ||
                                actual.id == null || chapters.count { it.id != null && fullCollectionLabel(it.name) } != 1
                            ) return@withTimeoutOrNull null
                            val fullChapter = chapters.single { it.id != null && fullCollectionLabel(it.name) }
                            if (!ArcGuideAvailability.hasPageList(source, fullChapter)) return@withTimeoutOrNull null
                            Offer(issue, edition, actual, source.name, actual.thumbnail_url ?: candidate.thumbnail_url)
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        null
                    }
                }

                val cached = prefs.getString(edition.id, null)?.split('\n', limit = 3)
                val source = enabled.firstOrNull { it.id == cached?.getOrNull(0)?.toLongOrNull() }
                if (source != null && cached != null && cached.size == 3 && cached[1].isNotBlank()) {
                    verify(Manga.create(cached[1], cached[2], source.id), source)?.let { return@withTimeoutOrNull record(it) }
                }
                if (cached != null) prefs.edit().remove(edition.id).apply()
                if (cachedOnly) continue

                val tried = mutableSetOf<Pair<Long, String>>()
                // Try the known service-facing alias, then the publisher title.
                val queries = (edition.aliases + edition.title).take(2)
                for (query in queries) {
                    val results = engine.searchAcross(enabled, query, sourceTimeoutMillis = 8_000L).results
                    for (catalogue in enabled) {
                        val matching = results.filter {
                            it.manga.source == catalogue.id && edition.matches(it.manga.title)
                        }.map { it.manga }.distinctBy { it.url }
                        // Ambiguous results in the same source are not auto-selected.
                        val candidate = matching.singleOrNull() ?: continue
                        if (!tried.add(candidate.source to candidate.url)) continue
                        val verified = verify(candidate, catalogue) ?: continue
                        val manga = verified.manga
                        prefs.edit().putString(edition.id, "${manga.source}\n${manga.url}\n${manga.title}").apply()
                        return@withTimeoutOrNull record(verified)
                    }
                }
            }
            null
        }
    }
}

@Composable
internal fun ArcGuideCollectionDialog(
    offer: ArcGuideCollections.Offer,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.arc_l10n_collection_available)) },
        text = {
            Text(
                stringResource(R.string.arc_l10n_collection_explanation, offer.issue.displayName) +
                    "\n\n" + offer.edition.title + " (" + offer.edition.year + ")" +
                    "\n" + offer.sourceName,
            )
        },
        confirmButton = {
            TextButton(onClick = onOpen) { Text(stringResource(R.string.arc_l10n_use_collected_edition)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(arcUiLabel("Close")) }
        },
    )
}

/** The original slot remains visible and restorable; its reading state is unchanged. */
@Composable
internal fun ArcSelectedCollectionInfo(issue: InkShelf2GuideIssue, enabled: Boolean = true, onRestore: () -> Unit) {
    Text(stringResource(R.string.arc_l10n_collected_edition) + " · " + issue.displayName,
        color = InkShelf2Colors.Muted, fontSize = 11.sp)
    Text(stringResource(R.string.arc_l10n_restore_original),
        modifier = Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onRestore).padding(vertical = 5.dp),
        color = InkShelf2Colors.AccentLight, fontSize = 12.sp)
}
