package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.ui.manga.InkShelfComicIssueGaps

/**
 * Find the requested crossover issue within an installed extension's actual
 * chapter list. Sources can publish issues separately or as grouped entries.
 * Never guess when numbering is absent or several entries claim the same issue.
 */
internal object InkShelf2GuideChapterFinder {
    internal data class Found(val chapter: Chapter, val grouped: Boolean)

    private val numberedRange = Regex(
        """(?:^|[\s:(])(?:#|progs?\s*#?)\s*0*(\d{1,3})\s*[-–—]\s*#?\s*0*(\d{1,3})(?!\d)""",
        RegexOption.IGNORE_CASE,
    )

    private val nonRegular = Regex(
        """\b(annual|special|bonus|preview|one[ -]?shot|fcbd|variant)\b""",
        RegexOption.IGNORE_CASE,
    )

    // Alternate printings are not the original issue, even if they repeat
    // the same printed number. Allow spaces around an apostrophe because
    // BatCave returns labels such as "#1 Director 's Cut".
    private val alternateEdition = Regex(
        """\b(?:director\s*['’]?\s*s\s+cut|directors?\s+cut|facsimile|reprint|second\s+printing|third\s+printing|[2-9](?:nd|rd|th)\s+printing|special\s+edition|deluxe\s+edition|variant(?:\s+cover)?)\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun isRegular(chapter: Chapter): Boolean =
        !nonRegular.containsMatchIn(chapter.name) &&
            !alternateEdition.containsMatchIn(chapter.name)

    // A regular chapter can have an internal sequence number that conflicts
    // with another chapter's printed number. The printed label is stronger.
    private val printedIssue = Regex(
        """(?:^|[\s:(])(?:issue\s*#?|chapter\s*#?|prog\s*#?|ch\.?\s*#?|#)\s*0*(\d{1,3})(?![\d.])""",
        RegexOption.IGNORE_CASE,
    )
    private val plainPrintedIssue = Regex("""^\s*0*(\d{1,3})\s*$""")
    private fun printedNumber(chapter: Chapter): Int? =
        printedIssue.find(chapter.name)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: plainPrintedIssue.matchEntire(chapter.name)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private val printedDecimalIssue = Regex(
        """(?:^|[\s:(])(?:issue\s*#?|chapter\s*#?|ch\.?\s*#?|#)\s*0*(\d{1,3}\.\d+)(?![\d.])""",
        RegexOption.IGNORE_CASE,
    )
    private val plainDecimalIssue = Regex("""^\s*0*(\d{1,3}\.\d+)\s*$""")
    private fun printedDecimal(chapter: Chapter): String? =
        printedDecimalIssue.find(chapter.name)?.groupValues?.getOrNull(1)
            ?: plainDecimalIssue.matchEntire(chapter.name)?.groupValues?.getOrNull(1)

    private fun isGrouped(chapter: Chapter): Boolean =
        numberedRange.containsMatchIn(chapter.name) ||
            InkShelfComicIssueGaps.coveredNumbers(chapter).size > 1

    private fun inCombinedEntry(chapter: Chapter, number: Int): Boolean {
        if (!isRegular(chapter)) return false
        val match = numberedRange.find(chapter.name) ?: return false
        val first = match.groupValues[1].toIntOrNull() ?: return false
        val last = match.groupValues[2].toIntOrNull() ?: return false
        return first in 1..999 && last in 1..999 &&
            last > first && last - first <= 75 &&
            number in first..last
    }

    fun find(issue: InkShelf2GuideIssue, chapters: List<Chapter>): Found? {
        if (issue.number.equals("Full", ignoreCase = true)) {
            val special = issue.issueLabel
                ?.takeUnless { it.equals("One-shot", true) }
                ?.trim()?.takeIf { it.isNotBlank() }
            if (special != null) {
                val matches = chapters.filter {
                    InkShelf2GuideAutoMatch.matchesSpecialLabel(it.name, special)
                }
                if (matches.size == 1) {
                    return Found(matches.single(), grouped = false)
                }
                // Never open an arbitrary issue when a named special is missing.
                return null
            }
            // A genuine standalone comic may label its only chapter "Full",
            // "One-shot" or simply use the title, not issue #1.
            if (chapters.size == 1) return Found(chapters.single(), grouped = false)
            val standalone = chapters.filterNot { nonRegular.containsMatchIn(it.name) }
            return if (standalone.size == 1) Found(standalone.single(), grouped = false) else null
        }
        val requested = issue.number.trim().removePrefix("#")
        if (requested.matches(Regex("""\d{1,3}\.\d+"""))) {
            val matches = chapters.filter { isRegular(it) && printedDecimal(it) == requested && !isGrouped(it) }
            return matches.singleOrNull()?.let { Found(it, grouped = false) }
        }
        val number = requested.toIntOrNull()
            ?.takeIf { it in 0..999 } ?: return null

        val regular = chapters.filter { isRegular(it) && printedDecimal(it) == null }
        val printed = regular.filter { printedNumber(it) == number && !isGrouped(it) }
        if (printed.size == 1) return Found(printed.single(), grouped = false)
        if (printed.size > 1) return null

        val exact = regular.filter { chapter ->
            printedNumber(chapter) == null &&
                InkShelf2IssueNumbers.fromChapter(chapter) == number &&
                !isGrouped(chapter)
        }
        if (exact.size == 1) return Found(exact.single(), grouped = false)
        if (exact.size > 1) return null

        val bundled = regular.filter { chapter ->
            inCombinedEntry(chapter, number) ||
                InkShelfComicIssueGaps.coveredNumbers(chapter).let {
                    it.size > 1 && number in it
                }
        }
        return if (bundled.size == 1) Found(bundled.single(), grouped = true) else null
    }
}
