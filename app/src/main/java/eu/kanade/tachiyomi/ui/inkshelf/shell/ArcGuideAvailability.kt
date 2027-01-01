package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * A chapter listing alone is not evidence that the reader can open it.
 * Use metadata only, on demand; never download story pages for a recommendation.
 * Unknown/indirect image URLs are not proof of an error.
 */
internal object ArcGuideAvailability {
    // Reported 1 Jan 2027: this individual issue's source website serves the
    // ComicHubFree logo instead of the story. Do not disable the whole source.
    fun knownBroken(issue: InkShelf2GuideIssue, sourceName: String): Boolean =
        sourceName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "") == "comichubfree" &&
            InkShelf2GuideAutoMatch.key(issue.series) == "batman" &&
            (issue.yearBegan ?: InkShelf2GuideAutoMatch.year(issue.series)) == 1940 &&
            issue.number.trim().removePrefix("#") == "404" &&
            issue.issueLabel.isNullOrBlank()

    private val placeholder = Regex(
        """^(?:logo|(?:comic[-_ ]?hub[-_ ]?free)(?:[-_ ]?logo)?|placeholder|no[-_ ]?image|image[-_ ]?unavailable|missing[-_ ]?image)(?:[-_ ]?\d+)?\.(?:png|jpe?g|webp|gif|svg)$""",
        RegexOption.IGNORE_CASE,
    )

    fun plausible(imageUrls: List<String?>): Boolean {
        if (imageUrls.isEmpty()) return false
        val direct = imageUrls.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        if (direct.size != imageUrls.size) return true // Some extensions resolve images later.
        if (direct.all { placeholder.matches(it.substringBefore('?').substringBefore('#').substringAfterLast('/')) })
            return false
        return direct.size == 1 || direct.distinct().size > 1
    }

    suspend fun hasPageList(source: CatalogueSource, chapter: Chapter): Boolean = try {
        withTimeoutOrNull(10_000L) {
            plausible(source.getPageList(chapter).map { it.imageUrl })
        } == true
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        false
    }
}
