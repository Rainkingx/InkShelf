package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.ui.inkshelf.shell.ArcDiscoverSpotlightRotation.Shelf
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcDiscoverSpotlightRotationTest {
    @Test
    fun `Christmas ends after Boxing Day`() {
        assertFalse(ArcDiscoverSpotlightRotation.isChristmas(LocalDate.parse("2026-11-30")))
        assertTrue(ArcDiscoverSpotlightRotation.isChristmas(LocalDate.parse("2026-12-01")))
        assertTrue(ArcDiscoverSpotlightRotation.isChristmas(LocalDate.parse("2026-12-26")))
        assertFalse(ArcDiscoverSpotlightRotation.isChristmas(LocalDate.parse("2026-12-27")))
    }

    @Test
    fun `editorial calendar cycles through four categories and changes content`() {
        val start = LocalDate.of(2026, 12, 27)
        val kinds = ArcDiscoverSpotlightRotation.EditorialCategory.entries
        val slots = List(12) { ArcDiscoverSpotlightRotation.editorialSlot(start.plusDays(it.toLong())) }
        assertEquals(List(12) { kinds[it % 4] }, slots.map { it.category })
        assertEquals(List(12) { (it / 4).toLong() }, slots.map { it.cycle })
        val creators = listOf("Miller", "Kirby", "Moore", "Claremont")
        assertEquals(creators, List(4) { ArcDiscoverSpotlightRotation.editorialPick(creators, it.toLong()) })
        assertEquals(slots[0], ArcDiscoverSpotlightRotation.editorialSlot(start))
        assertNull(ArcDiscoverSpotlightRotation.editorialPick(emptyList<String>(), 0))
    }

    @Test
    fun `rotates shelves without repeating shared titles or skipping unseen comics`() {
        val pools = mapOf(
            Shelf.NEW_THIS_WEEK to listOf("shared", "new"),
            Shelf.CRITICALLY_ACCLAIMED to listOf("shared", "acclaimed"),
            Shelf.HIDDEN_GEMS to listOf("hidden", "second hidden"),
        )
        var pick: ArcDiscoverSpotlightRotation.Pick? = null
        val keys = List(5) {
            ArcDiscoverSpotlightRotation.choose(
                pools, pick?.nextShelf ?: Shelf.NEW_THIS_WEEK, pick?.seen.orEmpty(), pick?.key,
            )!!.also { pick = it }.key
        }
        assertEquals(listOf("shared", "acclaimed", "hidden", "new", "second hidden"), keys)
        assertEquals(5, pick!!.seen.size)
    }

    @Test
    fun `skips empty shelves and avoids repeating yesterday across a cycle reset`() {
        val pools = mapOf(Shelf.HIDDEN_GEMS to listOf("same as yesterday", "another"))
        val pick = ArcDiscoverSpotlightRotation.choose(pools, seen = pools.values.flatten().toSet(), last = "same as yesterday")!!
        assertEquals("another", pick.key)
        assertEquals(Shelf.HIDDEN_GEMS, pick.shelf)
        assertEquals(setOf("another"), pick.seen)
        assertNull(ArcDiscoverSpotlightRotation.choose(emptyMap()))
    }
}
