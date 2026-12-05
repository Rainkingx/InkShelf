package eu.kanade.tachiyomi.ui.inkshelf.shell

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InkShelf2IssueDatesTest {
    private val storeDate = LocalDate.of(2026, 12, 2)
    private val sourceTime = Instant.parse("2026-12-04T12:00:00Z").toEpochMilli()

    @Test
    fun usesVerifiedReleaseDateOverSourceDateForASingleIssue() {
        val actual = InkShelf2IssueDates.choose("Issue #012", sourceTime, ZoneOffset.UTC, mapOf(12 to storeDate))
        assertEquals(InkShelf2IssueDates.Date(storeDate, published = true), actual)
    }

    @Test
    fun labelsSourceDateSeparatelyAndDoesNotUseReleaseDayForSpecialsOrRanges() {
        val expected = InkShelf2IssueDates.Date(LocalDate.of(2026, 12, 4), published = false)
        for (name in listOf("#12", "Annual #12", "#12–#13", "#12.1")) {
            val dates = if (name == "#12") emptyMap() else mapOf(12 to storeDate)
            assertEquals(expected, InkShelf2IssueDates.choose(name, sourceTime, ZoneOffset.UTC, dates))
        }
        assertNull(InkShelf2IssueDates.choose("Issue #12", 0, ZoneOffset.UTC, emptyMap()))
        assertNull(InkShelf2IssueDates.choose("Issue #12", -1, ZoneOffset.UTC, emptyMap()))
    }

    @Test
    fun onlyUsesExactEditionsAndSkipsConflictingReleaseDates() {
        val issue = InkShelf2ReleaseRadar.Issue(1, "Batman", 2025, "12", storeDate)
        assertEquals(mapOf(12 to storeDate), InkShelf2IssueDates.fromCalendar("Batman (2025)", listOf(issue)))
        assertEquals(emptyMap<Int, LocalDate>(), InkShelf2IssueDates.fromCalendar("Batman", listOf(issue)))
        assertEquals(emptyMap<Int, LocalDate>(), InkShelf2IssueDates.fromCalendar("Batman (2016)", listOf(issue)))
        val other = issue.copy(id = 2, date = storeDate.plusDays(1))
        assertEquals(emptyMap<Int, LocalDate>(), InkShelf2IssueDates.fromCalendar("Batman (2025)", listOf(issue, other)))
    }
}
