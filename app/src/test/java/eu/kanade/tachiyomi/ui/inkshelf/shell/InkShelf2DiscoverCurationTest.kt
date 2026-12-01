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

    @Test fun capsCollectionButPreservesBrowseAll() {
        val feed = (1..70).map { comic("Batman story $it", "bat-$it") }
        val discover = InkShelf2Engine.Discover(feed, emptyList(), emptyList(), emptyList())
        val shelves = InkShelf2DiscoverCuration.build(discover, emptyList(), setOf(1L))
            .associateBy { it.title }
        assertEquals(feed.take(60), shelves.getValue("DC Universe").comics)
        assertEquals(feed, shelves.getValue("Browse All").comics)
        assertTrue(InkShelf2DiscoverCuration.build(discover, emptyList(), emptySet()).isEmpty())
    }
}
