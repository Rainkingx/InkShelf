package eu.kanade.tachiyomi.ui.inkshelf.shell

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline fixtures based on public BatCave event markup/navigation observed in
 * November 2026. They validate mapping rules, not live website availability.
 */
class InkShelf2BatCaveGuidesTest {
    private val events = InkShelf2BatCaveGuides.verified()

    @Test
    fun characterCoversCountOnlyTheOriginalDatedEditionAndExactIssueNumbers() {
        fun issue(label: String) = eu.kanade.tachiyomi.data.database.models.Chapter.create().apply {
            name = "Issue #" + label
            url = "/issue/" + label
            read = true
        }
        val wolverine = (1..4).map { issue(it.toString()) }
        assertTrue(ArcSeriesAchievement.WOLVERINE.finished("Wolverine (1982)", wolverine))
        assertFalse(ArcSeriesAchievement.WOLVERINE.finished("Wolverine (1988)", wolverine))
        assertFalse(ArcSeriesAchievement.WOLVERINE.finished("Wolverine", wolverine))
        assertFalse(ArcSeriesAchievement.WOLVERINE.finished("Wolverine (1982)", wolverine.dropLast(1)))
        assertTrue(ArcSeriesAchievement.BATMAN.finished("Batman (1940–2011)", (404..407).map { issue(it.toString()) }))
        val dredd = (1..7).map { issue("1.0" + it) }
        assertTrue(ArcSeriesAchievement.DREDD.finished("Judge Dredd Megazine (1990)", dredd))
        assertFalse(ArcSeriesAchievement.DREDD.finished("Judge Dredd Megazine (1990)", (1..7).map { issue(it.toString()) }))
    }

    @Test
    fun yearOneAndNewPublisherCoversAcceptOnlyDefinedRuns() {
        fun issue(number: Int) = eu.kanade.tachiyomi.data.database.models.Chapter.create().apply {
            name = "Issue #" + number
            url = "/issue/" + number
            read = true
        }

        val fourParts = (1..4).map(::issue)
        val yearOne = ArcSeriesAchievement.BATMAN
        assertEquals("Batman: Year One", yearOne.searchQuery)
        assertTrue(yearOne.finished("Batman: Year One (1987)", fourParts))
        assertTrue(yearOne.finished("Batman: Year One (1987)", (404..407).map(::issue)))
        assertFalse(yearOne.finished("Batman and Robin: Year One (2024)", fourParts))
        assertFalse(yearOne.finished("Batman: Year One (1987)", fourParts.take(1)))
        val trade = listOf(issue(1).apply { name = "TPB" })
        assertTrue(yearOne.finished("Batman: Year One (1987)", trade))
        assertFalse(yearOne.finished("Batman (1940)", trade))
        assertFalse(yearOne.finished("Batman: Year One (1987)", trade.onEach { it.read = false }))
        assertFalse(yearOne.finished("Batman (1940)", fourParts))
        assertTrue(ArcSeriesAchievement.HELLBOY.finished("Hellboy: Seed of Destruction (1994)", fourParts))
        assertFalse(ArcSeriesAchievement.HELLBOY.finished("Hellboy (1994)", fourParts))
        assertTrue(ArcSeriesAchievement.INVINCIBLE.finished("Invincible (2003)", fourParts))
        assertFalse(ArcSeriesAchievement.INVINCIBLE.finished("Invincible Universe (2003)", fourParts))
        val progs = (376..385).map { number -> issue(number).apply { name = "Prog " + number } }
        assertTrue(ArcSeriesAchievement.HALO.finished("2000 AD (1977)", progs))
        assertFalse(ArcSeriesAchievement.HALO.finished("2000 AD (1977)", progs.drop(1)))
        assertFalse(ArcSeriesAchievement.HALO.finished("2000 AD (1977)", progs.drop(1) +
            issue(376).apply { name = "Progs 376–385" }))
        assertFalse(ArcSeriesAchievement.HALO.finished("2000 AD (1977)", (1..10).map(::issue)))
    }

    @Test
    fun achievementSectionsStayOrderedAndFilterTheWholeShelf() {
        val earned = setOf(ArcCollectibleCover.COLLECTION, ArcCollectibleCover.BATMAN)
        val all = visibleArcAchievementSections(earned, "All")
        assertEquals(ArcAchievementSection.entries.toList(), all.keys.toList())
        assertEquals(4, all[ArcAchievementSection.FIRSTS]?.size)
        assertEquals(3, all[ArcAchievementSection.EVENTS]?.size)
        assertEquals(3, all[ArcAchievementSection.READING]?.size)
        assertEquals(12, all[ArcAchievementSection.CHARACTER_STORIES]?.size)
        assertEquals(22, all.values.sumOf { it.size })
        assertEquals(ArcCollectibleCover.entries.toSet(), all.values.flatten().toSet())

        val earnedSections = visibleArcAchievementSections(earned, "Earned")
        assertEquals(listOf(ArcAchievementSection.FIRSTS, ArcAchievementSection.CHARACTER_STORIES), earnedSections.keys.toList())
        assertEquals(earned, earnedSections.values.flatten().toSet())
        assertEquals(ArcCollectibleCover.entries.toSet() - earned,
            visibleArcAchievementSections(earned, "Locked").values.flatten().toSet())
        assertTrue(visibleArcAchievementSections(emptySet(), "Earned").isEmpty())
    }

    @Test
    fun lockedCoverDirectRouteNeedsAnExactUnambiguousEnabledEdition() {
        fun comic(title: String, url: String, source: Long = 5L) =
            eu.kanade.tachiyomi.data.database.models.Manga.create(url, title, source)
        val yearOne = ArcSeriesAchievement.BATMAN
        val exact = comic("Batman: Year One (1987)", "/year-one")
        val giantRun = comic("Batman (1940)", "/batman")
        val wrongComic = comic("Batman and Robin: Year One (2024)", "/batman-and-robin")
        val unknownEdition = comic("Batman: Year One", "/yearless")
        val alt = comic("Batman: Year One (1987)", "/alt")
        assertEquals(exact, yearOne.directMatch(listOf(giantRun, wrongComic, unknownEdition, exact), setOf(5L)))
        assertTrue(yearOne.directMatch(listOf(giantRun, wrongComic, unknownEdition), setOf(5L)) == null)
        assertTrue(yearOne.directMatch(listOf(exact, alt), setOf(5L)) == null)
        assertTrue(yearOne.directMatch(listOf(exact), setOf(6L)) == null)
        val invincible = comic("Invincible (2003)", "/invincible")
        val spinoff = comic("Invincible Universe (2003)", "/universe")
        assertEquals(invincible, ArcSeriesAchievement.INVINCIBLE.directMatch(listOf(spinoff, invincible), setOf(5L)))
    }

    @Test
    fun mainEventAchievementIgnoresTieInsButRejectsAnEmptyOrUnavailablePath() {
        val order = InkShelf2AdditionalEventOrders.events.single { it.slug == "world-war-hulk" }.entries.map { it.issue }
        val essential = order.filter { it.isEssential }
        val read = essential.map { it.id.toString() }.toSet()
        assertTrue(ArcAchievementRequirements.essentialFinished(order, read))
        assertFalse(ArcAchievementRequirements.essentialFinished(order, read - essential.first().id.toString()))
        assertFalse(ArcAchievementRequirements.essentialFinished(order.filterNot { it.isEssential }, emptySet()))
        assertFalse(ArcAchievementRequirements.essentialFinished(
            order.map { if (it.id == essential.first().id) it.copy(sourceUnavailable = true) else it }, read,
        ))
    }

    @Test
    fun hulkAchievementRequiresItsSevenExactEssentials() {
        val order = InkShelf2AdditionalEventOrders.events.single { it.slug == "world-war-hulk" }
            .entries.map { it.issue }
        val essentials = order.filter { it.isEssential }
        val read = essentials.map { it.id.toString() }.toSet()
        assertEquals(7, read.size)
        assertTrue(ArcAchievementRequirements.hulkFinished(order, read))
        val tieIn = order.first { !it.isEssential }
        val lastId = essentials.last().id
        assertFalse(ArcAchievementRequirements.hulkFinished(
            order, (read - lastId.toString()) + tieIn.id.toString(),
        ))
        assertFalse(ArcAchievementRequirements.hulkFinished(
            order.map { if (it.id == lastId) it.copy(number = "999") else it }, read,
        ))
        assertFalse(ArcAchievementRequirements.hulkFinished(emptyList(), read))
    }

    @Test
    fun spotlightStaysPutForTheDayButAllThreeSlotsRotateTomorrow() {
        val today = LocalDate.of(2026, 12, 13)
        val custom = events.first().copy(id = Int.MIN_VALUE, type = "CUSTOM")
        val unverified = events.first().copy(id = Int.MIN_VALUE + 1, batcaveSlug = null)
        val spotlight = InkShelf2EventTimeline.spotlight(events + custom + unverified, today)
        assertEquals(3, spotlight.size)
        assertEquals(3, spotlight.map { it.id }.distinct().size)
        assertEquals(spotlight, InkShelf2EventTimeline.spotlight(events.reversed(), today))
        assertTrue(spotlight.all { it.id != custom.id && it.id != unverified.id })
        assertEquals(listOf("Marvel", "DC"), spotlight.take(2).map { it.publisher })
        assertTrue(spotlight.take(2).all { InkShelf2GuidesData.publicationYear(it)!! >= 2015 })
        assertTrue(InkShelf2GuidesData.publicationYear(spotlight.last())!! < 2015)
        val tomorrow = InkShelf2EventTimeline.spotlight(events, today.plusDays(1))
        assertTrue(spotlight.zip(tomorrow).all { (first, next) -> first.id != next.id })
    }

    @Test
    fun spotlightVisitsEveryModernPublisherPickBeforeRepeating() {
        val today = LocalDate.of(2026, 12, 13)
        listOf("Marvel", "DC").forEachIndexed { slot, publisher ->
            val poolSize = events.count {
                it.publisher == publisher && (InkShelf2GuidesData.publicationYear(it) ?: 0) >= 2015
            }
            assertTrue(poolSize > 1)
            val picks = (0..poolSize).map {
                InkShelf2EventTimeline.spotlight(events, today.plusDays(it.toLong()))[slot].id
            }
            assertEquals(poolSize, picks.dropLast(1).distinct().size)
            assertEquals(picks.first(), picks.last())
        }
    }

    @Test
    fun sparseCatalogueDoesNotDuplicateItsOnlyClassic() {
        val today = LocalDate.of(2026, 12, 13)
        val classic = events.first { (InkShelf2GuidesData.publicationYear(it) ?: 9999) < 2015 }
        assertEquals(listOf(classic), InkShelf2EventTimeline.spotlight(listOf(classic, classic), today))
        assertTrue(InkShelf2EventTimeline.spotlight(emptyList(), today).isEmpty())
    }

    @Test
    fun catalogueFindsEventsButNotNavigationLinks() {
        val html = """
            <a href="/event/marvel/">Marvel 139</a>
            <a href="/event/blackest-night/"><strong>Blackest Night</strong>
              <span>DC</span><span>80 issues · about 16 h All issues readable</span></a>
            <a href="/event/civil-war-2006/">Marvel Civil War Marvel 132 issues · about 26 h</a>
            <a href="/event/secret-wars-2015/">Secret Wars (2015) Marvel 230 issues</a>
            <a href="/event/page/2/">2</a>
            <a href="/10185-blackest-night.html">Blackest Night</a>
        """.trimIndent()
        val found = InkShelf2BatCaveGuides.parseCatalogue(html)
        assertEquals(listOf("blackest-night", "civil-war-2006", "secret-wars-2015"),
            found.map { it.batcaveSlug })
        assertEquals(listOf("DC", "Marvel", "Marvel"), found.map { it.publisher })
    }

    @Test
    fun blackestNightReadsIssueZeroAndShortPathWithoutUsingArrowAsTitle() {
        val html = """
            <h2>Full chronology</h2>
            <ol>
              <li><a href="/event/blackest-night/1">1Blackest Night: Tales of the CorpsIssue #1</a>
                  <a href="/10191-blackest-night-tales-of-the-corps.html">↗</a></li>
              <li><a href="/event/blackest-night/6">6Blackest NightIssue #0</a>
                  <a href="/10185-blackest-night.html">↗</a></li>
              <li><a href="/event/blackest-night/17">17Green Lantern by Geoff Johns (2005)Green Lantern (2005) Issue #45</a>
                  <a href="/10022-green-lantern-by-geoff-johns.html">↗</a></li>
            </ol>
            <h2>Start here: the short path</h2>
            <p>The core story</p>
            <ol><li>Blackest Night: Tales of the Corps #1</li>
                <li>Blackest Night #0</li></ol>
        """.trimIndent()
        val parsed = InkShelf2BatCaveGuides.parseIssues(html, "blackest-night", 1)
        assertEquals(3, parsed.issues.size)
        assertEquals("Blackest Night: Tales of the Corps", parsed.issues[0].series)
        assertEquals("/10191-blackest-night-tales-of-the-corps.html",
            parsed.issues[0].batcaveSeriesPath)
        assertEquals("0", parsed.issues[1].number)
        assertTrue(parsed.issues[1].isEssential)
        assertEquals("Green Lantern by Geoff Johns (2005)", parsed.issues[2].series)
        assertEquals(2005, parsed.issues[2].yearBegan)
        assertFalse(parsed.issues[2].isEssential)
        assertFalse(parsed.more)
    }

    @Test
    fun civilWarSecondPageKeepsOriginalPositionsAndRealSourceLinks() {
        val html = """
            <h1>Marvel Civil War Reading Order</h1>
            <ol>
              <li><a href="/event/civil-war-2006/101">101Thunderbolts (1997-2012)Thunderbolts (1997) Issue #108</a>
                <a href="/18138-thunderbolts-1997-2012.html">↗</a></li>
              <li><a href="/event/civil-war-2006/113">113Civil War (2006)Issue #6</a>
                <a href="/10055-civil-war-2006.html">↗</a></li>
            </ol>
            <a href="/event/civil-war-2006/list/1/">1</a>
        """.trimIndent()
        val parsed = InkShelf2BatCaveGuides.parseIssues(html, "civil-war-2006", 2)
        assertEquals(listOf(101, 113), parsed.issues.map { it.position })
        assertEquals("Civil War (2006)", parsed.issues[1].series)
        assertEquals(6.toString(), parsed.issues[1].number)
        assertFalse(parsed.more)
    }

    @Test
    fun civilWarEssentialIssuesOnSecondPageKeepShortPath() {
        val first = """
            <h2>Start here: the short path</h2>
            <ol><li>Civil War #6</li><li>Civil War #7</li></ol>
        """.trimIndent()
        val second = """
            <ol><li><a href="https://batcave.biz/event/civil-war-2006/113">
              113Civil War (2006)Issue #6</a>
              <a href="https://batcave.biz/10055-civil-war-2006.html">↗</a>
            </li></ol>
        """.trimIndent()
        val parsed = InkShelf2BatCaveGuides.parseIssues(
            second, "civil-war-2006", 2, first,
        )
        assertEquals(1, parsed.issues.size)
        assertTrue(parsed.issues.first().isEssential)
        assertEquals("/10055-civil-war-2006.html",
            parsed.issues.first().batcaveSeriesPath)
    }

    @Test
    fun missingEventTieInRemainsInReadingOrderWithoutInventingSource() {
        val html = """
            <ol>
             <li>64 Daily Bugle Special Edition: Civil War #1 not on the site yet</li>
             <li><a href="/event/civil-war-2006/65">65Civil War: Front Line Issue #4</a>
                 <a href="/11677-civil-war-front-line.html">↗</a></li>
            </ol>
        """.trimIndent()
        val parsed = InkShelf2BatCaveGuides.parseIssues(html, "civil-war-2006", 1)
        assertEquals(listOf(64, 65), parsed.issues.map { it.position })
        assertEquals(null, parsed.issues.first().batcaveSeriesPath)
        assertEquals("1", parsed.issues.first().number)
    }

    @Test
    fun paginationAndUnrelatedLinkCannotSpoofAnotherEvent() {
        val html = """
            <ol>
              <li><a href="/event/blackest-night/1">1Blackest NightIssue #1</a>
                <a href="/10185-blackest-night.html">↗</a></li>
              <li><a href="/event/house-of-m/2">2House of MIssue #2</a>
                <a href="/10180-house-of-m.html">↗</a></li>
            </ol>
            <a href="/event/blackest-night/list/2/">2</a>
        """.trimIndent()
        val parsed = InkShelf2BatCaveGuides.parseIssues(html, "blackest-night", 1)
        assertEquals(1, parsed.issues.size)
        assertTrue(parsed.more)
        assertEquals("Blackest Night", parsed.issues.first().series)
    }
}
