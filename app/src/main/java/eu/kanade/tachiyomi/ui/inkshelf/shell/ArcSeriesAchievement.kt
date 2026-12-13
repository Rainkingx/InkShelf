package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga

/** Exact editions and individually identifiable issues; never fuzzy title matches. */
internal enum class ArcSeriesAchievement(val title: String, val startYear: Int, val numbers: List<String>) {
    WOLVERINE("Wolverine", 1982, (1..4).map(Int::toString)),
    BATMAN("Batman", 1940, (404..407).map(Int::toString)),
    DREDD("Judge Dredd Megazine", 1990, (1..7).map { "1.0" + it }),
    HELLBOY("Hellboy: Seed of Destruction", 1994, (1..4).map(Int::toString)),
    INVINCIBLE("Invincible", 2003, (1..4).map(Int::toString)),
    HALO("2000 AD", 1977, (376..385).map(Int::toString)),
    ;

    val edition = "$title ($startYear)"

    val searchQuery get() = if (this == BATMAN) "Batman: Year One" else title

    val searchHint get() = when (this) {
        BATMAN -> "Look for Batman: Year One. Or use Batman (1940) #404–407."
        HALO -> "Choose 2000 AD (1977), progs 376–385."
        else -> "Choose " + edition
    }

    // Year One originally ran in Batman #404–407 (1987), not in a new Batman run.
    // Permit an explicitly dated story listing or a clearly labeled full edition.
    fun isYearOne(candidate: String) = this == BATMAN &&
        InkShelf2ComicIdentity.isVerifiedAlternative("Batman: Year One (1987)", candidate)

    fun matches(candidate: String) = isYearOne(candidate) ||
        InkShelf2ComicIdentity.isVerifiedAlternative(edition, candidate)

    // The original Batman run can earn the cover, but the shortcut points to
    // Year One itself rather than dumping the reader into the entire run.
    fun directMatch(candidates: List<Manga>, allowedSourceIds: Set<Long>): Manga? =
        candidates.filter {
            it.source in allowedSourceIds && it.url.isNotBlank() &&
                (if (this == BATMAN) isYearOne(it.title) else matches(it.title))
        }.distinctBy { it.source to it.url }
            .groupBy { it.source }.values.firstNotNullOfOrNull { it.singleOrNull() }

    fun finished(candidate: String, chapters: List<Chapter>): Boolean {
        if (!matches(candidate)) return false
        if (isYearOne(candidate)) {
            val collected = chapters.singleOrNull()
            if (collected != null) {
                val label = InkShelf2ComicIdentity.normalizedTitle(collected.name)
                return collected.read && collected.url.isNotBlank() &&
                    label in setOf("full", "tpb", "complete edition", "collected edition")
            }
            return chapters.size == 4 &&
                (finishedIssues(numbers, chapters) || finishedIssues((1..4).map(Int::toString), chapters))
        }
        return finishedIssues(numbers, chapters)
    }

    private fun finishedIssues(printedNumbers: List<String>, chapters: List<Chapter>): Boolean {
        val issueKeys = mutableSetOf<String>()
        return printedNumbers.withIndex().all { (index, printedNumber) ->
            val issue = InkShelf2GuideIssue(index, index, title, null, printedNumber, "Core Issue", startYear)
            val match = InkShelf2GuideChapterFinder.find(issue, chapters)
            val chapter = match?.chapter
            match != null && !match.grouped && chapter != null && chapter.read &&
                chapter.url.isNotBlank() && issueKeys.add(chapter.url)
        }
    }

    companion object {
        fun fromTitle(title: String): ArcSeriesAchievement? = entries.firstOrNull { it.matches(title) }
    }
}
