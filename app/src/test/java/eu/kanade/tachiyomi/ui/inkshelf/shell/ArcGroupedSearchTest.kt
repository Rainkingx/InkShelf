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

    @Test
    fun spiderManReadingGuideIsSharedAndContainsExactIssues() {
        val guide = requireNotNull(ArcCharacterGuides.forCharacter("spiderman"))
        assertEquals("Peter Parker", guide.canonicalName)
        assertEquals(listOf("15", "33", "50", "300", "546"), guide.entries.map { it.issue.number })
        assertEquals(listOf(1962, 1963, 1963, 1963, 1999), guide.entries.map { it.issue.yearBegan })
        assertEquals((1..5).toList(), guide.entries.map { it.issue.position })
        assertEquals(5, guide.entries.map { it.issue.id }.toSet().size)
        assertTrue(guide.entries.all { it.reason.isNotBlank() })
        val tile = arcSearchGuides("spiderman", emptyList(), emptyList()).single()
        assertEquals(guide.name, tile.title)
        assertEquals(guide.characterId, tile.characterId)
        assertEquals(null, tile.guideId)
        assertTrue(arcSearchGuides("Miles Morales", emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun compactCharacterHeaderDoesNotInventGuidesOrUncertainIdentities() {
        assertEquals("Bruce Wayne", arcCharacterCanonicalName("batman", "Batman"))
        assertEquals("Gwen Stacy", arcCharacterCanonicalName("spidergwen", "Spider-Gwen"))
        assertEquals("Peter Parker", arcCharacterCanonicalName("spiderman", "Spider-Man"))
        assertEquals(null, arcCharacterCanonicalName("joker", "Joker"))
        assertEquals(null, arcCharacterCanonicalName("milesmorales", "Miles Morales"))
        for (id in listOf("batman", "spidergwen", "joker", "milesmorales")) {
            assertEquals(null, ArcCharacterGuides.forCharacter(id))
        }
    }

    @Test
    fun characterAboutAttributionDoesNotRepeatTheSource() {
        assertEquals("Metron · Marvel", ArcCharacterGuides.attribution("Marvel · Metron · Marvel", true))
        assertEquals("Marvel", ArcCharacterGuides.attribution("Marvel", false))
    }

    @Test
    fun eventPreviewsUseTheSharedCoverAndKeepTheirOwnFallback() {
        val guide = InkShelf2Guide(9, "Civil War", "CUSTOM", "", "", 0.0,
            imageUrl = "https://metron.cloud/listed.webp")
        val tile = arcSearchGuides("civil war", listOf(guide), emptyList()).single()
        assertEquals("Event", tile.subtitle)
        assertEquals("file:///event_covers/cover.img", resolveArcSearchGuideArtwork(tile) {
            assertEquals(guide, it)
            "file:///event_covers/cover.img"
        })
        assertEquals(guide.imageUrl, resolveArcSearchGuideArtwork(tile) { null })
        val characterGuide = arcSearchGuides("spiderman", emptyList(), emptyList()).single()
        assertEquals(characterGuide.artwork, resolveArcSearchGuideArtwork(characterGuide) {
            error("Character guides do not use the event cover resolver")
        })
    }

    @Test
    fun spiderVerseHasSpecificArtworkWithoutReplacingOtherEvents() {
        val original = "https://example.test/cover.webp"
        val spiderVerse = InkShelf2Guide(1, "Spider-Verse", "EVENT", "", "", 0.0, batcaveSlug = "spider-verse")
        val other = spiderVerse.copy(id = 2, name = "Civil War", imageUrl = original, batcaveSlug = "civil-war")
        val artwork = arcSearchGuides("", listOf(spiderVerse, other), emptyList()).associate { it.guideId to it.artwork }
        assertEquals("https://cdn.marvel.com/content/1x/clean_156.jpg", artwork[1])
        assertEquals(original, artwork[2])
    }
}
