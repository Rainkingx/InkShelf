package eu.kanade.tachiyomi.data.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcSeriesCoverRevisionsTest {
    @Test
    fun repeatEditsChangeOnlyTheEditedSeries() {
        val tracker = ArcSeriesCoverRevisions()
        tracker.markChanged(10L)
        val first = tracker.current(10L)
        tracker.markChanged(11L)
        val other = tracker.current(11L)
        assertEquals(first, tracker.current(10L))
        tracker.markChanged(10L)
        assertTrue(tracker.current(10L) > first)
        assertEquals(other, tracker.current(11L))
        assertEquals(0L, tracker.current(999L))
    }

    @Test
    fun trackingIsBoundedAndKeepsTheMostRecentlyEditedSeries() {
        val tracker = ArcSeriesCoverRevisions(capacity = 2)
        tracker.markChanged(1L)
        tracker.markChanged(2L)
        tracker.markChanged(1L)
        tracker.markChanged(3L)
        assertEquals(setOf(1L, 3L), tracker.revisions.value.keys)
        assertEquals(0L, tracker.current(2L))
        assertTrue(tracker.current(3L) > tracker.current(1L))
    }

    @Test
    fun unsavedSeriesDoNotPublishAnUpdate() {
        val tracker = ArcSeriesCoverRevisions()
        tracker.markChanged(null)
        assertTrue(tracker.revisions.value.isEmpty())
        assertEquals(0L, tracker.current(null))
    }
}
