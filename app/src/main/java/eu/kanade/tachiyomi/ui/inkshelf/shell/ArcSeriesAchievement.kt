package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga

/** Exact editions and individually identifiable issues; never fuzzy title matches. */
internal enum class ArcSeriesAchievement(
    val title: String,
    val startYear: Int,
    val numbers: List<String>,
    val miniPublisher: String? = null,
) {
    WOLVERINE("Wolverine", 1982, (1..4).map(Int::toString), "Marvel"),
    BATMAN("Batman", 1940, (404..407).map(Int::toString)),
    DREDD("Judge Dredd Megazine", 1990, (1..7).map { "1.0" + it }),
    HELLBOY("Hellboy: Seed of Destruction", 1994, (1..4).map(Int::toString), "Dark Horse"),
    INVINCIBLE("Invincible", 2003, (1..4).map(Int::toString)),
    HALO("2000 AD", 1977, (376..385).map(Int::toString)),
    CAP("Captain America: Man Out of Time", 2010, (1..5).map(Int::toString), "Marvel"),
    IRON("The Invincible Iron Man", 2004, (1..6).map(Int::toString)),
    SUPERMAN("Superman For All Seasons", 1998, (1..4).map(Int::toString), "DC"),
    WONDER("Wonder Woman: Dead Earth", 2019, (1..4).map(Int::toString), "DC"),
    KLAUS("You Look Like Death: Tales from the Umbrella Academy", 2020, (1..6).map(Int::toString), "Dark Horse"),
    SPAWN("Spawn", 1992, (1..4).map(Int::toString)),
    ;

    val edition = "$title ($startYear)"

    val searchQuery get() = when (this) {
        BATMAN -> "Batman: Year One"
        KLAUS -> "You Look Like Death"
        else -> title
    }

    val searchHint get() = when (this) {
        BATMAN -> "Look for Batman: Year One. Or use Batman (1940) #404–407."
        HALO -> "Choose 2000 AD (1977), progs 376–385."
        CAP -> "Choose Captain America: Man Out of Time, the original five-issue series."
        IRON -> "Choose The Invincible Iron Man (2004), #1–6."
        KLAUS -> "Choose You Look Like Death (2020), the six-issue Klaus miniseries."
        else -> "Choose " + edition
    }

    // Year One originally ran in Batman #404–407 (1987), not in a new Batman run.
    // Permit an explicitly dated story listing or a clearly labeled full edition.
    fun isYearOne(candidate: String) = this == BATMAN &&
        InkShelf2ComicIdentity.isVerifiedAlternative("Batman: Year One (1987)", candidate)

    fun matches(candidate: String): Boolean {
        if (isYearOne(candidate) || InkShelf2ComicIdentity.isVerifiedAlternative(edition, candidate)) return true
        return when (this) {
            // Cover-date vs original release-date labelling of the same five issues.
            CAP -> InkShelf2ComicIdentity.isVerifiedAlternative("Captain America: Man Out of Time (2011)", candidate)
            KLAUS -> InkShelf2ComicIdentity.isVerifiedAlternative("Tales from the Umbrella Academy: You Look Like Death (2020)", candidate)
            else -> false
        }
    }

    fun matches(manga: Manga, batCaveSourceIds: Set<Long>): Boolean =
        matches(manga.title) || (this == CAP && manga.source in batCaveSourceIds &&
            manga.url.removePrefix("https://batcave.biz") == "/11109-captain-america-man-out-of-time.html" &&
            InkShelf2ComicIdentity.normalizedTitle(manga.title) == InkShelf2ComicIdentity.normalizedTitle(title))

    // The original Batman run can earn the cover, but the shortcut points to
    // Year One itself rather than dumping the reader into the entire run.
    fun directMatch(candidates: List<Manga>, allowedSourceIds: Set<Long>, batCaveSourceIds: Set<Long> = emptySet()): Manga? =
        candidates.filter {
            it.source in allowedSourceIds && it.url.isNotBlank() &&
                (if (this == BATMAN) isYearOne(it.title) else matches(it, batCaveSourceIds))
        }.distinctBy { it.source to it.url }
            .groupBy { it.source }.values.firstNotNullOfOrNull { it.singleOrNull() }

    fun finished(candidate: String, chapters: List<Chapter>): Boolean =
        matches(candidate) && finishedMatched(candidate, chapters)

    fun finished(manga: Manga, chapters: List<Chapter>, batCaveSourceIds: Set<Long>): Boolean =
        matches(manga, batCaveSourceIds) && finishedMatched(manga.title, chapters)

    private fun finishedMatched(candidate: String, chapters: List<Chapter>): Boolean {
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

    fun startedButIncomplete(manga: Manga, chapters: List<Chapter>, batCaveSourceIds: Set<Long>): Boolean {
        if (miniPublisher == null || !matches(manga, batCaveSourceIds)) return false
        val matched = exactIssues(numbers, chapters) ?: return false
        return matched.any { it.read || it.last_page_read > 0 } && matched.any { !it.read }
    }

    private fun finishedIssues(printedNumbers: List<String>, chapters: List<Chapter>): Boolean =
        exactIssues(printedNumbers, chapters)?.all { it.read } == true

    private fun exactIssues(printedNumbers: List<String>, chapters: List<Chapter>): List<Chapter>? {
        val issueKeys = mutableSetOf<String>()
        return printedNumbers.mapIndexed { index, printedNumber ->
            val issue = InkShelf2GuideIssue(index, index, title, null, printedNumber, "Core Issue", startYear)
            val match = InkShelf2GuideChapterFinder.find(issue, chapters) ?: return null
            match.chapter.takeIf { !match.grouped && it.url.isNotBlank() && issueKeys.add(it.url) } ?: return null
        }
    }

    companion object {
        fun fromTitle(title: String): ArcSeriesAchievement? = entries.firstOrNull { it.matches(title) }
        fun fromManga(manga: Manga, batCaveSourceIds: Set<Long>): ArcSeriesAchievement? =
            entries.firstOrNull { it.matches(manga, batCaveSourceIds) }
    }
}
