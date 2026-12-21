package eu.kanade.tachiyomi.ui.inkshelf.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcGroupedSearchTest {
    @Test
    fun normalisesCommonQueriesWithoutAddingAnotherRequest() {
        assertEquals("Spider-Man", arcSearchSourceQuery("spider man"))
        assertEquals("Spider-Man", arcSearchSourceQuery("Spiderman"))
        assertEquals("2000 AD", arcSearchSourceQuery("2000 A.D."))
        assertEquals("Batman Year One", arcSearchSourceQuery("Batman Year One"))
    }

    @Test
    fun canonicalAndRelatedCharactersAreDistinct() {
        val spider = arcSearchCharacters("spiderman").map { it.id }
        assertEquals("spiderman", spider.first())
        assertTrue("milesmorales" in spider)
        assertTrue("spidergwen" in spider)
        assertEquals("batman", arcSearchCharacters("Bat man").first().id)
        assertTrue(arcSearchCharacters("2000 AD").any { it.id == "judgedredd" })
    }

    @Test
    fun ranksExactSeriesAndOnlyAddsRelevantGuideAliases() {
        assertTrue(arcSearchMatch("spider man", "Spider-Man") >
            arcSearchMatch("spider man", "Amazing Spider-Man"))
        assertTrue(arcSearchGuideScore("spider man", "Spider-Verse (2014)") > 0)
        assertEquals(0, arcSearchGuideScore("spider man", "Method Man"))
        assertEquals(0, arcSearchGuideScore("spider man", "Batman: Year One"))
    }
}
