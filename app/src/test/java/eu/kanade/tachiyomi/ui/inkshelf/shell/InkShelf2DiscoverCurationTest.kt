package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.models.Manga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InkShelf2DiscoverCurationTest {
    private fun comic(title: String, id: String, source: Long = 1L, genre: String = "") =
        Manga.create("/$id", title, source).apply {
            thumbnail_url = "https://example.com/$id.jpg"
            this.genre = genre
        }

    @Test fun preservesEditionPreferenceAndSourceOrder() {
        val recent = comic("The Sandman (2020)", "new")
        val original = comic("The Sandman (1989)", "old")
        val duplicate = comic("The Sandman (1989)", "duplicate", 2L)
        val spider = comic("Spider-Man (2024)", "spider")
        val tags = comic("Unknown Story", "tags", genre = "DC Comics, Horror")
        val disabled = comic("Batman", "disabled", 3L)
        val feed = listOf(recent, original, duplicate, spider, tags, disabled)
        val discover = InkShelf2Engine.Discover(feed, emptyList(), emptyList(), emptyList())
        val shelves = InkShelf2DiscoverCuration.build(discover, emptyList(), setOf(1L, 2L))
            .associateBy { it.title }
        assertEquals(listOf(original), shelves.getValue("Critically Acclaimed").comics)
        assertEquals(listOf(spider), shelves.getValue("Marvel Universe").comics)
        assertEquals(listOf(recent, original, tags), shelves.getValue("DC Universe").comics)
        assertEquals(listOf(tags), shelves.getValue("Horror").comics)
        assertEquals(listOf(recent, original, spider, tags), shelves.getValue("Browse All").comics)
    }

    @Test fun themeCollectionsShareSpotlightPicksEvenWithEmptyCache() {
        val shelves = InkShelf2DiscoverCuration.build(null, emptyList(), setOf(1L)).associateBy { it.title }
        assertEquals(ArcThemeSpotlights.all.map { it.title }.toSet(), shelves.keys)
        val cosmic = requireNotNull(ArcThemeSpotlights.forCollection("Cosmic Epics"))
        assertEquals(14, cosmic.series.size)
        assertTrue(shelves.getValue(cosmic.title).comics.isEmpty())
        assertTrue(cosmic.series.any { it.id == "galactus-trilogy" })
        assertEquals(null, ArcThemeSpotlights.forCollection("Marvel Universe"))
        assertTrue(InkShelf2DiscoverCuration.seeAllSearchTerms("Cosmic Epics").none { it == "Annihilation" })
    }

    @Test fun keepsAdditionalDifferentEditionsWithoutDuplicateSpotlightPicks() {
        val cosmic = requireNotNull(ArcThemeSpotlights.forCollection("Cosmic Epics"))
        val original = comic("The Fantastic Four (1961)", "original")
        val newRun = comic("Fantastic Four (1998)", "new")
        val cosmicExtra = comic("Green Lantern (2005)", "lantern")
        assertEquals(listOf(newRun, cosmicExtra), ArcThemeSpotlights.moreComics(cosmic, listOf(original, newRun, cosmicExtra)))
        val horror = requireNotNull(ArcThemeSpotlights.forCollection("Horror"))
        assertTrue(ArcThemeSpotlights.moreComics(horror, listOf(comic("Green Arrow (2023)", "arrow"))).isEmpty())
    }

    @Test fun capsCollectionButPreservesBrowseAll() {
        val feed = (1..70).map { comic("Batman story $it", "bat-$it") }
        val discover = InkShelf2Engine.Discover(feed, emptyList(), emptyList(), emptyList())
        val shelves = InkShelf2DiscoverCuration.build(discover, emptyList(), setOf(1L))
            .associateBy { it.title }
        assertEquals(feed.take(60), shelves.getValue("DC Universe").comics)
        assertEquals(feed, shelves.getValue("Browse All").comics)
        assertTrue(InkShelf2DiscoverCuration.build(discover, emptyList(), emptySet()).isEmpty())
    }

    @Test fun cachedGenreRoundTripsDoNotGrow() {
        var genre = "Horror, DC Comics, horror"
        repeat(60) {
            // A cached non-favourite comic exposes the same value in both fields.
            genre = InkShelf2CurationTags.combine(genre, genre)
        }
        assertEquals("Horror, DC Comics", genre)
        assertEquals("Horror, DC Comics, Fantasy", InkShelf2CurationTags.combine(genre, "HORROR, Fantasy"))
    }

    @Test fun oversizedGenresStayBoundedAndStillMatchDiscoverShelves() {
        val bloated = "Horror, " + "DC Comics, ".repeat(100_000)
        val tags = comic("Unknown Story", "bloated-tags", genre = bloated)
        val discover = InkShelf2Engine.Discover(listOf(tags), emptyList(), emptyList(), emptyList())
        val shelves = InkShelf2DiscoverCuration.build(discover, emptyList(), setOf(1L))
            .associateBy { it.title }
        assertEquals(listOf(tags), shelves.getValue("Horror").comics)
        assertEquals(listOf(tags), shelves.getValue("DC Universe").comics)
        assertEquals("Horror, DC Comics", InkShelf2CurationTags.combine(bloated, bloated))
        assertEquals("Fantasy", InkShelf2CurationTags.combine("x".repeat(10_000), "Fantasy"))
        val unique = (1..100).joinToString(", ") { "Tag $it" }
        val bounded = InkShelf2CurationTags.combine(unique, null)
        assertEquals(32, bounded.split(", ").size)
        assertEquals(bounded, InkShelf2CurationTags.combine(bounded, bounded))
    }
}
