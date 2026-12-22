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

    @Test
    fun `daily themed preview can reach every curated collection`() {
        val start = LocalDate.of(2026, 12, 27)
        val all = ArcThemeSpotlights.all
        val selected = List(28) { ArcDiscoverSpotlightRotation.editorialSlot(start.plusDays(it.toLong())) }
            .filter { it.category == ArcDiscoverSpotlightRotation.EditorialCategory.THEME }
            .mapNotNull { ArcDiscoverSpotlightRotation.editorialPick(all, it.cycle)?.title }
        assertEquals(listOf("Horror", "Cosmic Epics", "Mystery & Crime", "Sci-Fi", "Fantasy", "Indie Spotlight", "X-Men Essentials"), selected)
        assertEquals(listOf(11, 14, 6, 5, 5, 4, 5), all.map { it.series.size })
        for (event in all) {
            assertEquals(event.series.size, event.series.map { it.id }.distinct().size)
            assertTrue(event.series.all { it.title.isNotBlank() && it.year in 1900..2026 })
            assertTrue(event.series.none { it.title.contains("Green Arrow", ignoreCase = true) })
        }
        val horror = all.first().series
        assertEquals(listOf("Midnight X-Men", "Midnight Spider-Man", "Midnight Fantastic Four"), horror.filter { it.group == "Marvel Midnight" }.map { it.title })
        assertTrue(horror.any { it.title == "Alien" && it.year == 2021 })
        val days = all.last().series.first()
        assertEquals("Days of Future Past (1981)", days.displayTitle)
        assertEquals(InkShelf2Spotlight.Edition.VERIFIED, InkShelf2Spotlight.edition(days, "Uncanny X-Men (1963)"))
        assertEquals(InkShelf2Spotlight.Edition.DIFFERENT, InkShelf2Spotlight.edition(days, "Uncanny X-Men (2013)"))
    }

    @Test
    fun `creator spotlight choices preserve agreed reading ranges`() {
        val all = ArcCreatorSpotlights.all
        assertEquals(listOf("Frank Miller", "Jack Kirby", "Alan Moore", "Chris Claremont"), all.map { it.title })
        assertEquals(listOf("dkr", "born-again", "year-one", "sin-city", "ronin"), all[0].series.map { it.id })
        assertEquals(listOf("#1–102", "#1–11", "#83–125", "#126–179", "#1–18", "#1–40"), all[1].series.map { it.issues })
        assertEquals(listOf("Watchmen", "V for Vendetta", "From Hell"), all[2].series.map { it.title })
        assertEquals(listOf("#101–108", "#129–137", "#154–167"), all[3].series.map { it.issues })
        assertEquals(3, all[3].series.map { it.displayTitle }.distinct().size)
    }

    @Test
    fun `phone-tested spotlight titles resolve the correct source entries`() {
        val miller = ArcCreatorSpotlights.all.first().series.associateBy { it.id }
        val bornAgain = miller.getValue("born-again")
        val yearOne = miller.getValue("year-one")
        val sinCity = miller.getValue("sin-city")
        assertEquals(InkShelf2Spotlight.Edition.CHECK_YEAR, InkShelf2Spotlight.edition(bornAgain, "Daredevil: Born Again"))
        assertEquals(InkShelf2Spotlight.Edition.VERIFIED, InkShelf2Spotlight.edition(bornAgain, "Daredevil: Born Again (1987)"))
        assertEquals(InkShelf2Spotlight.Edition.DIFFERENT, InkShelf2Spotlight.edition(bornAgain, "Daredevil (1964)"))
        assertEquals(InkShelf2Spotlight.Edition.CHECK_YEAR, InkShelf2Spotlight.edition(yearOne, "Batman: Year One"))
        assertEquals(InkShelf2Spotlight.Edition.VERIFIED, InkShelf2Spotlight.edition(yearOne, "Batman: Year One (1988)"))
        assertEquals(InkShelf2Spotlight.Edition.DIFFERENT, InkShelf2Spotlight.edition(yearOne, "Batman (1940)"))
        assertEquals(InkShelf2Spotlight.Edition.VERIFIED, InkShelf2Spotlight.edition(sinCity, "Sin City (1992-1993)"))
        assertEquals(InkShelf2Spotlight.Edition.DIFFERENT, InkShelf2Spotlight.edition(sinCity, "Sin City (2021)"))
        val fantasticFour = ArcCreatorSpotlights.all[1].series.first()
        val galactus = ArcThemeSpotlights.all[1].series.first { it.id == "galactus-trilogy" }
        for (series in listOf(fantasticFour, galactus)) {
            assertEquals(InkShelf2Spotlight.Edition.VERIFIED, InkShelf2Spotlight.edition(series, "The Fantastic Four (1961)"))
            assertEquals(InkShelf2Spotlight.Edition.DIFFERENT, InkShelf2Spotlight.edition(series, "The Fantastic Four (1998)"))
        }
        assertEquals("#1–102", fantasticFour.issues)
        assertEquals("#48–50", galactus.issues)
    }

    @Test
    fun `current run preview advances through all seven eligible sample titles`() {
        val start = LocalDate.of(2026, 12, 27)
        val titles = listOf("Absolute Flash", "New Run A", "New Run B", "New Run C", "New Run D", "New Run E", "New Run F")
        val picks = List(28) { ArcDiscoverSpotlightRotation.editorialSlot(start.plusDays(it.toLong())) }
            .filter { it.category == ArcDiscoverSpotlightRotation.EditorialCategory.CURRENT_RUN }
            .map { ArcDiscoverSpotlightRotation.editorialPick(titles, it.cycle) }
        assertEquals(titles, picks)
        assertEquals(1, picks.count { it == "Absolute Flash" })
    }

    @Test
    fun `Sinestro Corps War looks up the specific collected crossover rather than the entire Green Lantern run`() {
        val sinestro = ArcThemeSpotlights.all[1].series.single { it.id == "sinestro-war" }
        assertEquals(InkShelf2Spotlight.Edition.VERIFIED, InkShelf2Spotlight.edition(sinestro, "Green Lantern: The Sinestro Corps War (2008)"))
        assertEquals(InkShelf2Spotlight.Edition.CHECK_YEAR, InkShelf2Spotlight.edition(sinestro, "Green Lantern: Sinestro Corps War"))
        assertEquals(InkShelf2Spotlight.Edition.DIFFERENT, InkShelf2Spotlight.edition(sinestro, "Green Lantern (2005)"))
        assertEquals(InkShelf2Spotlight.Edition.DIFFERENT, InkShelf2Spotlight.edition(sinestro, "Green Lantern: The Sinestro Corps War Vol. 1 (2008)"))
    }
}
