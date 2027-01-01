package eu.kanade.tachiyomi.ui.inkshelf.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcGuideAvailabilityTest {
    private val batman = InkShelf2GuideIssue(1, 1, "Batman", null, "404", "", yearBegan = 1940)

    @Test
    fun knownBrokenCopyDoesNotBlacklistOtherSourcesOrIssues() {
        assertTrue(ArcGuideAvailability.knownBroken(batman, "ComicHubFree"))
        assertTrue(ArcGuideAvailability.knownBroken(batman, "Comic Hub Free"))
        assertFalse(ArcGuideAvailability.knownBroken(batman, "Local"))
        assertFalse(ArcGuideAvailability.knownBroken(batman.copy(number = "405"), "ComicHubFree"))
        assertFalse(ArcGuideAvailability.knownBroken(batman.copy(yearBegan = 2016), "ComicHubFree"))
        assertFalse(ArcGuideAvailability.knownBroken(batman.copy(series = "Detective Comics"), "ComicHubFree"))
    }

    @Test
    fun rejectsEmptyAndObviousPlaceholderListsButAllowsIndirectAndSinglePage() {
        assertFalse(ArcGuideAvailability.plausible(emptyList()))
        assertFalse(ArcGuideAvailability.plausible(List(22) { "https://example.invalid/img/logo.png" }))
        assertFalse(ArcGuideAvailability.plausible(List(22) { "https://example.invalid/img/file.png" }))
        assertFalse(ArcGuideAvailability.plausible(listOf("https://example.invalid/placeholder.png?one", "https://example.invalid/no-image.webp?two")))
        assertTrue(ArcGuideAvailability.plausible(listOf("https://example.invalid/1.png", "https://example.invalid/2.png")))
        assertTrue(ArcGuideAvailability.plausible(listOf(null, null)))
        assertTrue(ArcGuideAvailability.plausible(listOf("https://example.invalid/1.png")))
    }

    @Test
    fun yearOneCollectionContainsOnlyConfirmedIssues() {
        val editions = ArcGuideCollections.knownFor(batman)
        assertTrue(editions.any { it.matches("Batman: Year One (1987)") })
        assertTrue(editions.any { it.matches("Batman: Year One (2007)") })
        assertFalse(editions.any { it.matches("Batman & Robin: Year One (2024)") })
        assertTrue(ArcGuideCollections.knownFor(batman.copy(number = "408")).isEmpty())
        assertTrue(ArcGuideCollections.knownFor(batman.copy(yearBegan = 2016)).isEmpty())
    }
}
