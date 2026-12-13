package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.models.Chapter

/** Exact original-edition challenges; neither fuzzy matches nor a collected chapter count. */
internal enum class ArcSeriesAchievement(val title: String, val startYear: Int, val numbers: List<String>) {
    WOLVERINE("Wolverine", 1982, (1..4).map(Int::toString)),
    BATMAN("Batman", 1940, (404..407).map(Int::toString)),
    DREDD("Judge Dredd Megazine", 1990, (1..7).map { "1.0" + it }),
    ;

    val edition = "$title ($startYear)"

    fun matches(candidate: String) = InkShelf2ComicIdentity.isVerifiedAlternative(edition, candidate)

    fun finished(candidate: String, chapters: List<Chapter>): Boolean {
        if (!matches(candidate)) return false
        val issueKeys = mutableSetOf<String>()
        return numbers.withIndex().all { (index, printedNumber) ->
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
