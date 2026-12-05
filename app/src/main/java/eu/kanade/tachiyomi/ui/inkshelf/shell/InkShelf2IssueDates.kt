package eu.kanade.tachiyomi.ui.inkshelf.shell

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A source's timestamp is not a verified publication date. */
internal object InkShelf2IssueDates {
    data class Date(val value: LocalDate, val published: Boolean)

    // Only a single, explicitly numbered entry can safely use a store date.
    // Ranges, annuals, previews and variant labels can share the same number.
    private val regularIssue = Regex(
        """(?:(?:issue|chapter)\s*)?#?\s*(\d{1,5})""",
        RegexOption.IGNORE_CASE,
    )

    fun choose(
        chapterName: String,
        sourceTimestamp: Long,
        zone: ZoneId,
        releaseDates: Map<Int, LocalDate>,
    ): Date? {
        val number = regularIssue.matchEntire(chapterName.trim())
            ?.groupValues?.get(1)?.toIntOrNull()
        if (number != null) releaseDates[number]?.let { return Date(it, published = true) }
        if (sourceTimestamp <= 0L) return null
        val sourceDate = Instant.ofEpochMilli(sourceTimestamp).atZone(zone).toLocalDate()
        return sourceDate.takeIf { it.year in 1970..2199 }?.let { Date(it, published = false) }
    }

    /** Only already cached exact-edition rows, with no network request. */
    fun fromCalendar(title: String, issues: List<InkShelf2ReleaseRadar.Issue>): Map<Int, LocalDate> =
        issues.asSequence().filter { InkShelf2ReleaseRadar.matches(it, title, strict = true) }
            .mapNotNull { row -> row.number.trim().toIntOrNull()?.let { it to row.date } }
            .groupBy({ it.first }, { it.second })
            .mapNotNull { (number, dates) -> dates.distinct().singleOrNull()?.let { number to it } }
            .toMap()
}
