package eu.kanade.tachiyomi.ui.inkshelf.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcGuideCollectionsTest {
    private fun issue(series: String = "Books of Doom", year: Int? = 2005, number: String = "1") =
        InkShelf2GuideIssue(1, 1, series, null, number, "", yearBegan = year)

    @Test
    fun confirmedCollectionIncludesOnlyOriginalIssues() {
        for (number in 1..6) {
            assertEquals("book-of-doom-2022", ArcGuideCollections.knownFor(issue(number = "$number")).single().id)
        }
        assertTrue(ArcGuideCollections.knownFor(issue(number = "7")).isEmpty())
        assertTrue(ArcGuideCollections.knownFor(issue(year = 2022)).isEmpty())
        assertTrue(ArcGuideCollections.knownFor(issue(year = null)).isEmpty())
        assertTrue(ArcGuideCollections.knownFor(issue(series = "Book of Doom")).isEmpty())
        assertTrue(ArcGuideCollections.knownFor(issue().copy(explicitSource = 42L)).isEmpty())
        assertTrue(ArcGuideCollections.knownFor(issue().copy(sourceUnavailable = true)).isEmpty())
        assertTrue(ArcGuideCollections.knownFor(issue().copy(issueLabel = "Preview")).isEmpty())
    }

    @Test
    fun sourceTitleMustIdentifyTheConfirmedCollectionNotAReprintOrDifferentEdition() {
        val book = ArcGuideCollections.knownFor(issue()).single()
        assertTrue(book.matches("Doctor Doom: The Book Of Doom (2022)"))
        assertTrue(book.matches("Doctor Doom: The Book of Doom Omnibus (2022)"))
        assertFalse(book.matches("Doctor Doom: The Book of Doom (2005)"))
        assertFalse(book.matches("Doctor Doom: The Book of Doom"))
        assertFalse(book.matches("Doctor Doom: The Book of Doom Preview (2022)"))
        assertFalse(book.matches("Doctor Doom: The Book of Doom Vol. 2 (2022)"))
        assertFalse(book.matches("Books of Doom (2005)"))
        assertTrue(ArcGuideCollections.fullCollectionLabel("#Omnibus"))
        assertTrue(ArcGuideCollections.fullCollectionLabel("Full"))
        assertFalse(ArcGuideCollections.fullCollectionLabel("#1"))
        assertFalse(ArcGuideCollections.fullCollectionLabel("Omnibus Preview"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(issue(), "Doctor Doom: The Book of Doom (2022)"))
    }

    @Test
    fun verifiedOriginalAliasesStillRequireSameSeriesYear() {
        val origin = issue("Wolverine: The Origin", 2001)
        assertEquals(3, InkShelf2GuideAutoMatch.rank(origin, "Origin (2001)"))
        assertTrue(InkShelf2GuideAutoMatch.queries(origin).contains("Origin (2001)"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(origin, "Origin (2013)"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(origin, "Origin"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(origin, "Origin II (2001)"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(issue("Secret Wars", 1984), "Secret Wars (2015)"))
        assertEquals(3, InkShelf2GuideAutoMatch.rank(issue("Marvel Super Heroes Secret Wars", 1984), "Secret Wars (1984)"))
    }
}
