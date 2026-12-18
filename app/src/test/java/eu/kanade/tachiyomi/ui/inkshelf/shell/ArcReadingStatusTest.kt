package eu.kanade.tachiyomi.ui.inkshelf.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class ArcReadingStatusTest {
    @Test fun movesOffHoldWithoutDroppingOrdinaryShelves() {
        val categories = mapOf(1 to "Paused", 2 to "Marvel", 3 to "Finished", 4 to "Weekend reads")
        assertEquals(setOf(2, 4, 5), arcReadingStatusMemberships(categories, 5))
        assertEquals(InkShelf2ReadingState.READING, resolveArcReadingState(setOf(ArcReadingStatus.READING), 8, 2, 0.0))
    }

    @Test fun automaticClearsOverridesAndUsesExistingProgress() {
        assertEquals(setOf(2), arcReadingStatusMemberships(mapOf(1 to "On Hold", 2 to "DC"), null))
        assertEquals(InkShelf2ReadingState.READING, resolveArcReadingState(emptySet(), 8, 2, 0.0))
        assertEquals(InkShelf2ReadingState.READING, resolveArcReadingState(emptySet(), 8, 0, 0.5))
        assertEquals(InkShelf2ReadingState.COMPLETED, resolveArcReadingState(emptySet(), 8, 8, 0.0))
        assertEquals(InkShelf2ReadingState.UNSTARTED, resolveArcReadingState(emptySet(), 8, 0, 0.0))
    }

    @Test fun explicitStatusOverridesIssueCountsWithoutChangingThem() {
        assertEquals(InkShelf2ReadingState.READING, resolveArcReadingState(setOf(ArcReadingStatus.READING), 8, 8, 0.0))
        assertEquals(InkShelf2ReadingState.ON_HOLD, resolveArcReadingState(setOf(ArcReadingStatus.ON_HOLD), 8, 2, 0.0))
        assertEquals(InkShelf2ReadingState.COMPLETED, resolveArcReadingState(setOf(ArcReadingStatus.COMPLETED), 8, 2, 0.0))
    }
}
