package eu.kanade.tachiyomi.ui.inkshelf.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcCharacterDebutsTest {
    @Test
    fun everyProfileHasAnEditorialDebut() {
        val ids = ArcCharacters.characters.map { it.id }.toSet()
        assertEquals(ids, ArcCharacterDebuts.all.keys)
        val originals = ArcCharacterDebuts.all.values.flatten()
        assertEquals(originals.size, originals.map { it.issue.id }.toSet().size)
        assertTrue(originals.all {
            it.issue.yearBegan?.let { year -> year <= it.publicationYear } == true &&
                it.issue.number.toIntOrNull() != null
        })
    }

    @Test
    fun spiderGwenUsesEarth65DebutNotGwenStacyAppearances() {
        val gwen = ArcCharacterDebuts.forCharacter("spidergwen").single()
        assertEquals("Edge of Spider-Verse #2", gwen.title)
        assertEquals(2014, gwen.publicationYear)
        assertEquals("Earth-65 debut", gwen.distinction)
        assertEquals(ArcCharacterGuides.forCharacter("spidergwen")!!.entries.first().issue.id, gwen.issue.id)
    }

    @Test
    fun wolverineSeparatesCameoFromFullAppearanceAndIssueYearFromSeriesYear() {
        val issues = ArcCharacterDebuts.forCharacter("wolverine")
        assertEquals(listOf("180", "181"), issues.map { it.issue.number })
        assertEquals(listOf("Cameo", "Full appearance"), issues.map { it.distinction })
        assertTrue(issues.all { it.publicationYear == 1974 && it.issue.yearBegan == 1968 })
    }

    @Test
    fun mantlesAndPrototypesHaveExplicitDistinctions() {
        assertEquals("Barry Allen debut", ArcCharacterDebuts.forCharacter("flash").single().distinction)
        assertEquals("Hal Jordan debut", ArcCharacterDebuts.forCharacter("greenlantern").single().distinction)
        assertEquals(listOf("Dick Grayson as Robin", "Dick becomes Nightwing"),
            ArcCharacterDebuts.forCharacter("nightwing").map { it.distinction })
        assertEquals(listOf("Earlier Dragon prototype", "Image series debut"),
            ArcCharacterDebuts.forCharacter("savagedragon").map { it.distinction })
    }
}
