package eu.kanade.tachiyomi.ui.inkshelf.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcTabletLayoutTest {
    @Test
    fun `comic cover width to height is two to three on every screen`() {
        assertEquals(2f / 3f, ARC_COMIC_COVER_RATIO, 0.0001f)
        assertEquals(150f, 100f / ARC_COMIC_COVER_RATIO, 0.01f)
    }

    @Test
    fun `phones keep existing hero and grid in either orientation`() {
        assertFalse(ArcTabletLayout.useCompactHero(411, 890, 411))
        assertFalse(ArcTabletLayout.useCompactHero(923, 411, 411))
        assertEquals(3, ArcTabletLayout.libraryColumns(411, 411))
        assertEquals(3, ArcTabletLayout.libraryColumns(923, 411))
    }

    @Test
    fun `compact hero is only used for wide tablet landscape`() {
        assertFalse(ArcTabletLayout.useCompactHero(840, 1180, 840))
        assertFalse(ArcTabletLayout.useCompactHero(839, 620, 620))
        assertFalse(ArcTabletLayout.useCompactHero(840, 840, 840))
        assertTrue(ArcTabletLayout.useCompactHero(840, 600, 600))
        assertTrue(ArcTabletLayout.useCompactHero(960, 667, 667))
    }

    @Test
    fun `library fits more covers at tablet widths and preserves compact windows`() {
        assertEquals(3, ArcTabletLayout.libraryColumns(599, 667))
        assertEquals(4, ArcTabletLayout.libraryColumns(600, 600))
        assertEquals(4, ArcTabletLayout.libraryColumns(667, 667))
        assertEquals(5, ArcTabletLayout.libraryColumns(800, 800))
        assertEquals(6, ArcTabletLayout.libraryColumns(960, 667))
        assertEquals(10, ArcTabletLayout.libraryColumns(1800, 900))
    }
}
