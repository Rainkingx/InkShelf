package eu.kanade.tachiyomi.ui.inkshelf.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcGroupedSearchTest {

    @Test
    fun creatorSearchUsesTheApprovedEditorialListsOnlyForExactNames() {
        assertEquals("creator-miller", arcCreatorForSearch("  Frank MILLER ")?.id)
        assertEquals("creator-kirby", arcCreatorForSearch("Jack Kirby")?.id)
        assertEquals("creator-moore", arcCreatorForSearch("Alan Moore")?.id)
        assertEquals("creator-claremont", arcCreatorForSearch("Chris Claremont")?.id)
        for (term in listOf("Frank", "Miller", "Watchmen", "Batman", "Jack Kirby New Gods")) {
            assertEquals(null, arcCreatorForSearch(term))
        }
        val guide = requireNotNull(arcCreatorForSearch("Alan Moore"))
        val tile = arcSearchGuides("Alan Moore", emptyList(), listOf(guide)).single()
        assertEquals(guide.id, tile.spotlightId)
    }

    @Test
    fun creatorSearchPromotesLandmarksAndRejectsUnrelatedSourceFallbacks() {
        fun result(url: String, title: String) = InkShelf2SourcesEngine.SourceResult(
            eu.kanade.tachiyomi.data.database.models.Manga.create(url, title, 1L), "Source",
        )
        val miller = requireNotNull(arcCreatorForSearch("Frank Miller"))
        val random = result("/random", "Frank Miller Special (2010)")
        val wrongYear = result("/wrong", "Batman: The Dark Knight Returns (2024)")
        val yearless = result("/unknown", "Batman: Year One")
        val dkr = result("/dkr", "Batman: The Dark Knight (1986)")
        val bornAgain = result("/born", "Daredevil: Born Again (1987)")
        val yearOne = result("/year", "Batman: Year One (1988)")
        val unrelated = listOf(
            result("/red", "Red: Victoria Special"),
            result("/strings", "47 Strings"),
            result("/soppy", "Soppy: A Love Story"),
        )
        val credited = result("/credit", "Wolverine (1982)").also { it.manga.author = "Chris Claremont, Frank Miller" }
        val direct = listOf(random, wrongYear, yearless, bornAgain, credited) + unrelated
        assertEquals(listOf(dkr, bornAgain, yearOne, random, credited),
            arcCreatorRankedSeries(miller, direct, listOf(dkr, yearOne, bornAgain)))
        assertEquals(false, arcCreatorEdition(miller.series.first(), wrongYear.manga.title))
        assertEquals(false, arcCreatorEdition(miller.series[2], yearless.manga.title))

        val kirby = requireNotNull(arcCreatorForSearch("Jack Kirby"))
        val ff = result("/ff", "Fantastic Four (1961-1996)")
        val gods = result("/gods", "New Gods (1971-1972)")
        val newerFF = result("/ffnew", "Fantastic Four (2022)")
        val namedCollection = result("/kirby", "Jack Kirbys Galactic Bounty")
        assertEquals(listOf(ff, gods, namedCollection), arcCreatorRankedSeries(kirby,
            listOf(newerFF, namedCollection) + unrelated, listOf(gods, ff)))

        val moore = requireNotNull(arcCreatorForSearch("Alan Moore"))
        val watchmen = result("/watchmen", "Watchmen (1986-1987)")
        val vendetta = result("/v", "V for Vendetta (1988)")
        val hell = result("/hell", "From Hell (1991)")
        assertEquals(listOf(watchmen, vendetta, hell), arcCreatorRankedSeries(moore, emptyList(), listOf(hell, vendetta, watchmen)))
    }

    @Test
    fun trendingUsesObservedClimbsAndNewEntrantsNotFabricatedRanks() {
        val history = eu.kanade.tachiyomi.ui.source.ArcTrendingHistory
        val movement = history.movement(listOf("a", "b", "c", "d"), listOf("d", "b", "new", "a"))
        assertEquals(3, movement.getValue("d").climb)
        assertEquals(0, movement.getValue("b").score)
        assertEquals(0, movement.getValue("a").score)
        assertTrue(movement.getValue("new").newEntry)
        assertEquals(0, movement.getValue("new").climb)
        assertTrue(history.movement(emptyList(), listOf("a")).isEmpty())
        assertTrue(history.movement(listOf("a", "b", "c", "d"), listOf("d")).isEmpty())
        val stable = history.movement(listOf("a", "b"), listOf("a", "b"))
        assertTrue(stable.values.all { it.score == 0 })
    }

    @Test
    fun trendingBaselineIsAnActualSnapshotWithinSevenDays() {
        val history = eu.kanade.tachiyomi.ui.source.ArcTrendingHistory
        val day = 86_400_000L
        val now = 20 * day
        val stale = eu.kanade.tachiyomi.ui.source.ArcTrendingHistory.Snapshot(now - 8 * day, listOf("a"))
        val baseline = eu.kanade.tachiyomi.ui.source.ArcTrendingHistory.Snapshot(now - 6 * day, listOf("a"))
        val recent = eu.kanade.tachiyomi.ui.source.ArcTrendingHistory.Snapshot(now - day, listOf("b"))
        val justNow = eu.kanade.tachiyomi.ui.source.ArcTrendingHistory.Snapshot(now - 60_000, listOf("c"))
        assertEquals(baseline, history.baseline(listOf(stale, recent, baseline, justNow), now))
        assertEquals(null, history.baseline(listOf(stale, justNow), now))
    }

    @Test
    fun releaseBadgesRequireExactEditionAndRecentStoreDate() {
        val today = java.time.LocalDate.of(2026, 12, 22)
        val first = InkShelf2ReleaseRadar.Issue(1, "Example Comic", 2026, "1", today.minusDays(2))
        val next = first.copy(id = 2, number = "4", date = today)
        assertEquals("New Series", InkShelf2ReleaseRadar.releaseBadge("Example Comic (2026-)", listOf(first, next), today))
        assertEquals("New This Week", InkShelf2ReleaseRadar.releaseBadge("Example Comic (2026-)", listOf(next), today))
        assertEquals(null, InkShelf2ReleaseRadar.releaseBadge("Example Comic (2025)", listOf(first), today))
        assertEquals("New This Week", InkShelf2ReleaseRadar.releaseBadge("Example Comic (1980)", listOf(first.copy(year = 1980)), today))
        assertEquals(null, InkShelf2ReleaseRadar.releaseBadge("Example Comic", listOf(first), today))
        assertEquals(null, InkShelf2ReleaseRadar.releaseBadge("Example Comic (2026)", listOf(first.copy(date = today.minusDays(7))), today))
        assertEquals(null, InkShelf2ReleaseRadar.releaseBadge("Example Comic (2026)", listOf(first.copy(date = today.plusDays(1))), today))
    }

    @Test
    fun ordinaryTitleSearchDoesNotShowAnUnrelatedCharacterDirectory() {
        assertTrue(arcSearchCharacters("").isEmpty())
        assertTrue(arcSearchCharacters("The Walking Dead").isEmpty())
        assertTrue(arcSearchCharacters("Spider-Man").any { it.id == "spiderman" })
    }

    @Test
    fun landingCharacterCircleKeepsTheExactRosterIdentity() {
        assertEquals(listOf("spidergwen"), arcSearchCharacters("Spider-Gwen", "spidergwen").map { it.id })
        assertEquals(listOf("spiderman"), arcSearchCharacters("Spider-Man", "spiderman").map { it.id })
        // Typed queries (or edits away from the picked name) keep normal related-character results.
        assertTrue(arcSearchCharacters("Spider-Man").any { it.id == "milesmorales" })
        assertEquals(arcSearchCharacters("Batman"), arcSearchCharacters("Batman", "spidergwen"))
        assertTrue(arcSearchCharacters("", "spidergwen").isEmpty())
    }

    @Test
    fun onlyTheEmptyDiscoverFieldLaunchesTheBrowseFirstSearchDestination() {
        assertTrue(arcUseDiscoverSearchLauncher(searchFocusToken = 0, hasGuideTarget = false, hasQuery = false))
        assertEquals(false, arcUseDiscoverSearchLauncher(searchFocusToken = 1, hasGuideTarget = false, hasQuery = false))
        assertEquals(false, arcUseDiscoverSearchLauncher(searchFocusToken = 1, hasGuideTarget = false, hasQuery = true))
        assertEquals(false, arcUseDiscoverSearchLauncher(searchFocusToken = 0, hasGuideTarget = true, hasQuery = false))
        assertEquals(false, arcUseDiscoverSearchLauncher(searchFocusToken = 0, hasGuideTarget = false, hasQuery = true))
    }

    @Test
    fun unifiedComicsKeepEveryDirectMatchAndAppendOnlyDistinctRelatedRuns() {
        fun result(url: String, title: String, source: Long = 1L) =
            InkShelf2SourcesEngine.SourceResult(
                eu.kanade.tachiyomi.data.database.models.Manga.create(url, title, source), "Source",
            )
        val direct = (1..8).map { result("/$it", "Direct $it") }
        val related = result("/related", "Related")
        val differentSource = result("/1", "Other source", 2L)
        assertEquals(direct + listOf(related, differentSource),
            arcUnifiedSearchSeries(direct, listOf(direct.first(), related, differentSource, related)))
        assertEquals(listOf(related), arcUnifiedSearchSeries(emptyList(), listOf(related)))
    }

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
    }

    @Test
    fun compactCharacterHeaderKeepsCanonicalIdentitiesAndAllGuides() {
        assertEquals("Bruce Wayne", arcCharacterCanonicalName("batman", "Batman"))
        assertEquals("Gwen Stacy", arcCharacterCanonicalName("spidergwen", "Spider-Gwen"))
        assertEquals("Peter Parker", arcCharacterCanonicalName("spiderman", "Spider-Man"))
        assertEquals(null, arcCharacterCanonicalName("joker", "Joker"))
        assertEquals(null, arcCharacterCanonicalName("milesmorales", "Miles Morales"))
        for (id in listOf("joker", "doom", "ironman")) {
            assertTrue(ArcCharacterGuides.forCharacter(id)?.entries?.size == 5)
        }
    }

    @Test
    fun featuringUsesTheSameRosterForHeroAndCivilianNames() {
        for ((query, expected) in mapOf("Batman" to "batman", "Bruce Wayne" to "batman",
            "Peter Parker" to "spiderman", "Spider-Man" to "spiderman", "Spider Man" to "spiderman",
            "Miles Morales" to "milesmorales", "Ghost-Spider" to "spidergwen",
            "Clark Kent" to "superman", "Stephen Strange" to "strange")) {
            val hero = requireNotNull(arcFeaturingCharacter(query, arcSearchCharacters(query)))
            assertEquals(expected, hero.id)
            assertTrue(ArcCharacters.characters.any { it === hero })
            assertEquals(3, hero.featuringPicks().size)
        }
        for (query in listOf("Batman Year One", "Robin", "Spider", "anything else")) {
            assertEquals(null, arcFeaturingCharacter(query, arcSearchCharacters(query)))
        }
    }

    @Test
    fun rosterHasCuratedDistinctSeriesForEveryCharacterAndDoesNotPadLimitedCatalogues() {
        val roster = ArcCharacters.characters
        assertEquals(32, roster.size)
        for (character in roster) {
            val expected = when (character.id) {
                "invincible" -> 1
                "savagedragon" -> 2
                else -> 3
            }
            val picks = character.featuringPicks()
            assertEquals(character.id, expected, picks.size)
            assertEquals(expected, picks.map { InkShelf2GuideAutoMatch.key(it.series) to it.year }.toSet().size)
            assertTrue(picks.all { it.year >= 1900 && it.series.isNotBlank() && it in character.popular })
            assertEquals(character.id, arcFeaturingCharacter(character.name, arcSearchCharacters(character.name))?.id)
        }
        assertEquals(93, roster.sumOf { it.featuringPicks().size })
    }

    @Test
    fun sharedAliasesDoNotGuessAnIdentityOrTurnAnExactTitleSearchIntoFeaturing() {
        val roster = ArcCharacters.characters
        val bruce = roster.first { it.id == "batman" }.copy(aliases = "Shared Alias")
        val peter = roster.first { it.id == "spiderman" }.copy(aliases = "Shared Alias")
        assertEquals(null, arcFeaturingCharacter("Shared Alias", listOf(bruce, peter)))
        assertEquals("batman", arcFeaturingCharacter("Batman", listOf(bruce, peter))?.id)
    }

    @Test
    fun featuringPinsDoNotGuessOrDuplicateADirectSeries() {
        val peter = requireNotNull(ArcCharacters.characters.firstOrNull { it.id == "spiderman" })
        val ultimate = peter.featuringPicks().first { it.year == 2000 }
        val path = "/30392-ultimate-spider-man-2000-2011.html"
        assertTrue(arcFeaturingExactEdition(ultimate, "Ultimate Spider-Man", path, true))
        assertEquals(false, arcFeaturingExactEdition(ultimate, "Ultimate Spider-Man", path, false))
        assertEquals(false, arcFeaturingExactEdition(ultimate, "Ultimate Spider-Man (2024)", path, true))
        assertEquals(false, arcFeaturingExactEdition(ultimate, "Ultimate Spider-Man", "/12345-ultimate-spider-man.html", true))
        assertTrue(arcFeaturingAlreadyShown(ultimate, "Ultimate Spider-Man (2000-2011)", path, true))
        assertEquals(false, arcFeaturingAlreadyShown(ultimate, "Ultimate Spider-Man (2024)", path, true))
        val direct = InkShelf2SourcesEngine.SourceResult(
            eu.kanade.tachiyomi.data.database.models.Manga.create(path, "Ultimate Spider-Man (2000-2011)", 1L), "BatCave",
        )
        assertEquals(2, arcFeaturingMissing(peter, listOf(direct)).size)
        assertTrue(ultimate !in arcFeaturingMissing(peter, listOf(direct)))
    }

    @Test
    fun starterBatchUsesExactEditionsAndOneGuidePerCharacter() {
        val guides = ArcCharacterGuides.all
        assertEquals(32, guides.size)
        assertEquals(ArcCharacters.characters.map { it.id }.toSet(), guides.map { it.characterId }.toSet())
        assertTrue(guides.all { !it.artwork.isNullOrBlank() && it.entries.isNotEmpty() })
        val original = setOf("spiderman", "batman", "milesmorales", "spidergwen")
        guides.filterNot { it.characterId in original }.forEach { guide ->
            val character = ArcCharacters.characters.first { it.id == guide.characterId }
            assertEquals(5, guide.entries.size)
            assertEquals((1..5).toList(), guide.entries.map { it.issue.position })
            assertTrue(guide.entries.all { entry ->
                entry.reason.isNotBlank() && character.popular.any { pick ->
                    pick.series == entry.issue.series && pick.year == entry.issue.yearBegan && pick.number == entry.issue.number
                }
            })
        }
        val issues = guides.flatMap { guide -> guide.entries.map { it.issue } }
        assertEquals(issues.size, issues.map { it.id }.toSet().size)
        val batman = requireNotNull(ArcCharacterGuides.forCharacter("batman"))
        assertEquals("Batman: Year One", batman.name)
        assertEquals(listOf("404", "405", "406", "407"), batman.entries.map { it.issue.number })
        assertTrue(batman.entries.all { it.issue.series == "Batman" && it.issue.yearBegan == 1940 })
        assertEquals(listOf(2011, 2014, 2018), ArcCharacterGuides.forCharacter("milesmorales")?.entries?.map { it.issue.yearBegan })
        assertEquals(listOf("2", "9", "1"), ArcCharacterGuides.forCharacter("spidergwen")?.entries?.map { it.issue.number })
        for ((query, id) in mapOf("Batman" to "batman", "Batman Year One" to "batman", "Bruce Wayne" to "batman",
            "Miles Morales" to "milesmorales", "Spider-Gwen" to "spidergwen", "Ghost-Spider" to "spidergwen")) {
            assertEquals(id, arcSearchGuides(query, emptyList(), emptyList()).single().characterId)
        }
    }

    @Test
    fun wolverineGuideUsesTheOriginal2001Edition() {
        val issue = requireNotNull(ArcCharacterGuides.forCharacter("wolverine"))
            .entries.single { it.issue.series == "Wolverine: The Origin" }.issue
        assertEquals(2001, issue.yearBegan)
        assertEquals("1", issue.number)
        assertEquals("/31653-wolverine-the-origin-2001-2002.html", issue.batcaveSeriesPath)
        assertEquals(3, InkShelf2GuideAutoMatch.rank(issue, "Wolverine: The Origin (2001-2002)"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(issue, "Wolverine: Origins (2006)"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(issue, "Wolverine: The Origin (2013)"))
        assertTrue(InkShelf2GuideAutoMatch.strictEditionMatches(issue, "Wolverine: The Origin",
            "Wolverine: The Origin (2001-2002)", verifiedSeriesPath = true))
    }

    @Test
    fun yearOneRecommendsTheOriginalLongHalloweenWithoutChangingItsFourIssues() {
        val guide = requireNotNull(ArcCharacterGuides.forCharacter("batman"))
        val next = requireNotNull(guide.readNext)
        assertEquals(4, guide.entries.size)
        assertEquals("Batman: The Long Halloween", next.issue.series)
        assertEquals(1996, next.issue.yearBegan)
        assertEquals("1", next.issue.number)
        assertEquals("/9219-batman-the-long-halloween.html", next.issue.batcaveSeriesPath)
        val yearless = "Batman: The Long Halloween"
        assertTrue(InkShelf2GuideAutoMatch.strictEditionMatches(next.issue, yearless, yearless, verifiedSeriesPath = true))
        assertEquals(false, InkShelf2GuideAutoMatch.strictEditionMatches(next.issue, yearless, yearless, verifiedSeriesPath = false))
        assertEquals(false, InkShelf2GuideAutoMatch.strictEditionMatches(next.issue, yearless,
            "Batman: The Long Halloween (2024)", verifiedSeriesPath = true))
        assertEquals(false, InkShelf2GuideAutoMatch.strictEditionMatches(next.issue, yearless,
            "Batman: The Long Halloween: Deluxe Edition - Haunted Knight", verifiedSeriesPath = true))
        assertTrue(next.reason.isNotBlank())
        assertTrue(ArcCharacterGuides.all.flatMap { it.entries }.none { it.issue.id == next.issue.id })
        assertEquals(3, InkShelf2GuideAutoMatch.rank(next.issue, "Batman: The Long Halloween (1996)"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(next.issue, "Batman: The Long Halloween (2024)"))
        assertEquals(0, InkShelf2GuideAutoMatch.rank(next.issue, "Batman: The Long Halloween: The Last Halloween (2024)"))
        assertEquals(listOf("batman"), ArcCharacterGuides.all.filter { it.readNext != null }.map { it.characterId })
    }

    @Test
    fun portraitsUseTheManifestThenOnlyVerifiedPublisherAndProviderFallbacks() {
        val editorialIds = setOf("captainamerica", "greenlantern", "scarletwitch", "spawn", "witchblade",
            "wolverine", "spiderman", "milesmorales", "spidergwen")
        val dcIds = setOf("batman", "superman", "wonderwoman", "aquaman")
        val expected = mapOf(
            "nightwing" to 384,
            "ironman" to 215,
            "hulk" to 757,
            "thor" to 758,
            "punisher" to 263,
            "joker" to 390,
            "deadpool" to 4486,
            "strange" to 216,
            "daredevil" to 16886,
            "harley" to 386,
            "catwoman" to 388,
            "flash" to 15662,
            "greenarrow" to 3364,
            "hellboy" to 3022,
            "constantine" to 1448,
            "judgedredd" to 20143,
            "invincible" to 2827,
            "savagedragon" to 2826,
            "doom" to 227,
        )
        assertEquals(ArcCharacters.characters.map { it.id }.toSet(), editorialIds + dcIds + expected.keys)
        assertEquals(32, editorialIds.size + dcIds.size + expected.size)
        for ((id, providerId) in expected) {
            assertEquals("https://batcave.biz/uploads/characters/$providerId.webp",
                ArcRemotePortraits.resolvePortrait(id, "", 0))
        }
        for (id in dcIds) {
            assertEquals(ArcCharacters.curatedPortrait(id), ArcRemotePortraits.resolvePortrait(id, "", 0))
        }
        assertEquals("https://raw.githubusercontent.com/Rainkingx/Arc-artwork-/main/official.webp?v=8",
            ArcRemotePortraits.resolvePortrait("ironman", "official.webp", 8))
        assertEquals("https://batcave.biz/uploads/characters/215.webp",
            ArcRemotePortraits.resolvePortrait("ironman", "../unsafe.webp", 8))
        assertEquals(null, ArcRemotePortraits.resolvePortrait("unlisted", "", 0))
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
