package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.models.Manga
import java.util.Locale

/**
 * Curates existing J2K source-backed records without inventing URLs,
 * review ratings, or publisher data. Acclaimed is editorially selected,
 * not a claim that a title has a verified numeric score.
 */
internal object InkShelf2DiscoverCuration {
    data class Shelf(
        val title: String,
        val description: String,
        val comics: List<Manga>,
        val reasons: Map<String, String> = emptyMap(),
    )

    private val yearTag = Regex(
        """\s*[\(\[]((?:19|20)\d{2})(?:\s*[-–—]\s*(?:(?:19|20)\d{2}|ongoing|present)?)?\s*[\)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private val acclaimedTitles = listOf(
        "watchmen", "the sandman", "saga", "maus", "the dark knight returns",
        "v for vendetta", "bone", "daytripper", "y the last man",
        "the vision", "hawkeye", "locke key", "fables", "monstress",
        "the walking dead", "invincible", "hellboy", "blankets", "persepolis",
        "all star superman", "mister miracle", "batman year one",
        "the killing joke", "the nice house on the lake",
    )
    private val gemTitles = listOf(
        "east of west", "black science", "descender", "ascender",
        "gideon falls", "seven to eternity", "lazarus", "chew",
        "the sixth gun", "fear agent", "once future", "paper girls",
        "the department of truth", "die", "radiant black",
        "eight billion genies", "something is killing the children",
        "the wicked the divine", "the last god", "little bird", "ultramega",
    )

    private data class Category(
        val title: String,
        val description: String,
        val titleTerms: List<String> = emptyList(),
        val tagTerms: List<String> = emptyList(),
    )
    private val categories = listOf(
        Category(
            "Marvel Universe", "Marvel characters and teams",
            titleTerms = listOf("x men", "wolverine", "spider man", "spiderman",
                "avengers", "iron man", "captain america", "thor", "hulk",
                "deadpool", "fantastic four", "daredevil", "silver surfer",
                "doctor strange", "black panther", "moon knight", "venom",
                "scarlet witch", "punisher", "magneto", "x force",
                "guardians of the galaxy"),
            tagTerms = listOf("marvel comics"),
        ),
        Category(
            "DC Universe", "DC characters and teams",
            titleTerms = listOf("batman", "superman", "wonder woman",
                "justice league", "nightwing", "aquaman", "green lantern",
                "the flash", "supergirl", "batgirl", "harley quinn",
                "teen titans", "constantine", "shazam", "swamp thing", "the sandman"),
            tagTerms = listOf("dc comics"),
        ),
        Category(
            "Indie Spotlight", "Independent and creator-owned stories",
            titleTerms = listOf("saga", "invincible", "spawn", "monstress",
                "hellboy", "descender", "black science", "east of west",
                "radiant black", "paper girls", "the walking dead",
                "gideon falls", "chew", "lazarus", "die",
                "something is killing the children"),
            tagTerms = listOf("image comics", "dark horse", "boom studios",
                "idw", "indie", "independent"),
        ),
        Category(
            "Horror", "Monsters and darker stories",
            titleTerms = listOf("hellboy", "swamp thing", "gideon falls",
                "the walking dead", "something is killing the children"),
            tagTerms = listOf("horror", "supernatural"),
        ),
        Category(
            "Sci-Fi", "Space, futures and science-fiction worlds",
            titleTerms = listOf("saga", "descender", "black science",
                "east of west", "silver surfer", "guardians of the galaxy"),
            tagTerms = listOf("sci fi", "science fiction", "cyberpunk", "space"),
        ),
        Category(
            "Fantasy", "Magic, myth and fantasy",
            titleTerms = listOf("the sandman", "bone", "monstress", "fables",
                "once future", "doctor strange", "the wicked the divine"),
            tagTerms = listOf("fantasy", "magic", "mythology"),
        ),
        Category(
            "Mystery & Crime", "Mysteries, detectives and thrillers",
            titleTerms = listOf("criminal", "the department of truth",
                "gotham central", "sleeper", "fatale", "the fade out", "scalped"),
            tagTerms = listOf("mystery", "detective", "crime", "thriller", "noir"),
        ),
        Category(
            "X-Men Essentials", "Mutant adventures",
            titleTerms = listOf("x men", "wolverine", "magneto",
                "x force", "new mutants", "deadpool"),
        ),
        Category(
            "Cosmic Epics", "Big cosmic adventures",
            titleTerms = listOf("silver surfer", "galactus", "nova",
                "thanos", "guardians of the galaxy", "saga", "annihilation"),
            tagTerms = listOf("cosmic", "space opera"),
        ),
    )

    // More editorial candidates for the full shelf only. These are searched
    // by title and accepted only when the enabled source returns that title.
    private val seeAllTitles = mapOf(
        "Critically Acclaimed" to listOf("Understanding Comics", "Astro City", "Gotham Central",
            "Kingdom Come", "Black Hole", "From Hell", "Jimmy Corrigan", "March", "Asterios Polyp",
            "The Many Deaths of Laila Starr", "Supergirl: Woman of Tomorrow", "Alias"),
        "Hidden Gems" to listOf("The Spire", "The Good Asian", "The Weatherman",
            "Little Bird", "Coda", "Kaya", "The Autumnal", "Reckless", "Local Man", "Rogue Sun",
            "Harrow County", "Black Hammer"),
        "Marvel Universe" to listOf("Marvels", "Daredevil: Born Again", "Spider-Man: Blue",
            "The Death of Captain Marvel", "Silver Surfer: Requiem", "X-Men: God Loves, Man Kills"),
        "DC Universe" to listOf("Kingdom Come", "Gotham Central", "Superman: For All Seasons",
            "Wonder Woman: Dead Earth", "Green Arrow: The Longbow Hunters", "DC: The New Frontier"),
        "Indie Spotlight" to listOf("Black Hammer", "East of West", "Coda", "Local Man", "The Good Asian", "Chew"),
        "Horror" to listOf("Harrow County", "The Autumnal", "Wytches", "Gideon Falls", "Outcast", "Infidel"),
        "Sci-Fi" to listOf("Descender", "Black Science", "The Weatherman", "Invisible Kingdom", "Decorum", "Sentient"),
        "Fantasy" to listOf("Monstress", "Kaya", "Coda", "Die", "Once and Future", "The Hunger and the Dusk"),
        "Mystery & Crime" to listOf("The Good Asian", "Gotham Central", "The Fade Out", "Reckless", "Scalped", "Criminal"),
        "X-Men Essentials" to listOf("House of X", "Powers of X", "X-Men: Grand Design",
            "X-Men: God Loves, Man Kills", "Astonishing X-Men", "X-Men: Red"),
        "Cosmic Epics" to listOf("Annihilation", "Annihilation: Conquest",
            "Silver Surfer: Requiem", "The Infinity Gauntlet", "The Thanos Imperative", "The Last Annihilation"),
        "Browse All" to listOf("Astro City", "The Good Asian", "The Weatherman", "Harrow County",
            "Coda", "Kingdom Come", "Silver Surfer: Requiem", "Local Man"),
    )

    fun seeAllSearchTerms(shelf: String): List<String> {
        val alreadyCurated = ArcThemeSpotlights.forCollection(shelf)?.series.orEmpty()
            .flatMap { it.searchTerms }.map(InkShelf2GuideEdition::titleKey).toSet()
        return seeAllTitles[shelf].orEmpty().filter { InkShelf2GuideEdition.titleKey(it) !in alreadyCurated }
    }
    fun exactShelfMatch(comic: Manga, title: String): Boolean {
        val actual = titleKey(comic).replace(" and ", " ")
        return actual == normalized(title).replace(" and ", " ")
    }

    fun identity(comic: Manga): String = "${comic.source}:${comic.url}"
    private fun normalized(text: String): String =
        text.lowercase(Locale.ROOT).replace(punctuation, " ").trim()
    private fun titleKey(comic: Manga): String =
        normalized(comic.title.replace(yearTag, " "))
    private fun editionKey(comic: Manga): String = normalized(comic.title)
    private fun seriesYear(comic: Manga): Int =
        yearTag.find(comic.title)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE

    private data class IndexedComic(
        val manga: Manga,
        val title: String,
        val paddedTitle: String,
        val paddedTags: String,
        val year: Int,
    )
    private data class IndexedCategory(
        val category: Category,
        val titles: List<String>,
        val tags: List<String>,
    ) {
        fun matches(comic: IndexedComic): Boolean =
            titles.any { it in comic.paddedTitle } || tags.any { it in comic.paddedTags }
    }
    private fun padded(text: String) = " ${normalized(text)} "
    private val indexedCategories = categories.map { category ->
        IndexedCategory(category, category.titleTerms.map(::padded), category.tagTerms.map(::padded))
    }
    private val acclaimedKeysInOrder = acclaimedTitles.map(::normalized)
    private val gemKeys = gemTitles.map(::normalized).toSet()

    fun build(
        discover: InkShelf2Engine.Discover?,
        library: List<InkShelf2LibraryItem>,
        enabledSourceIds: Set<Long>,
    ): List<Shelf> {
        if (enabledSourceIds.isEmpty()) return emptyList()
        val trending = discover?.trending.orEmpty()
        val newest = discover?.newest.orEmpty()
        val personal = discover?.recommendationDetails.orEmpty().map { it.manga }
        val saved = library.map { it.manga }
        // Existing cache and library only. Dedupe same edition across sources.
        val pool = (personal + trending + newest + saved + discover?.curatedGems.orEmpty()).asSequence()
            .filter { it.source in enabledSourceIds && it.url.isNotBlank() }
            .filter { !it.thumbnail_url.isNullOrBlank() && it.title.isNotBlank() }
            // Different publication years are distinct editions and must
            // remain individually accessible on Browse All.
            .distinctBy(::editionKey)
            .toList()
        // A temporary index for this snapshot only: same normalization,
        // same edition dedupe and stable tie ordering as the previous passes.
        val indexed = pool.map { comic ->
            val title = titleKey(comic)
            IndexedComic(comic, title, padded(title),
                padded(InkShelf2CurationTags.combine(comic.genre, comic.originalGenre)),
                seriesYear(comic))
        }
        val byTitle = indexed.groupBy { it.title }
        val acclaimedEntries = acclaimedKeysInOrder.mapNotNull { title ->
            // Prefer the original/earlier publication run, preserving ties.
            byTitle[title]?.minByOrNull { it.year }
        }.distinctBy { it.title }
        val acclaimed = acclaimedEntries.map { it.manga }
        val acclaimedKeys = acclaimedEntries.map { it.title }.toSet()
        val trendingKeys = trending.map(::titleKey).toSet()
        val indie = indexedCategories.first { it.category.title == "Indie Spotlight" }
        val savedKeys = saved.map(::titleKey).toSet()
        val gemPool = indexed.filter {
            it.title !in acclaimedKeys && it.title !in savedKeys &&
                (InkShelf2CuratedCatalogue.gemTitle(it.manga.title) ||
                    it.title in gemKeys || indie.matches(it))
        }.distinctBy { it.title }
        // Keep the existing daily rotation and fresh-title preference.
        val fresh = gemPool.filterNot { it.title in trendingKeys }
        val eligible = (if (fresh.size >= 12) fresh else gemPool).sortedBy { it.title }
        val stride = when {
            eligible.size % 7 != 0 -> 7
            eligible.size % 5 != 0 -> 5
            else -> 1
        }
        val offset = if (eligible.isEmpty()) 0 else Math.floorMod(InkShelf2DailyRotation.localDayStamp() * stride, eligible.size)
        val gems = (eligible.drop(offset) + eligible.take(offset)).take(48).map { it.manga }
        val featured = listOf(
            Shelf(
                "Critically Acclaimed",
                "Celebrated series · editor's selection, not review scores",
                acclaimed,
                acclaimed.associate { identity(it) to "Editorial selection" },
            ),
            Shelf(
                "Hidden Gems",
                "Independent and overlooked comics · Rotates daily",
                gems,
                gems.associate { identity(it) to "Picked for deeper discovery" },
            ),
        ).filter { it.comics.isNotEmpty() }
        val collections = indexedCategories.mapNotNull { indexedCategory ->
            val comics = indexed.asSequence().filter(indexedCategory::matches)
                .take(60).map { it.manga }.toList()
            // Editorial theme entries are available even when the current
            // cache contains zero titles; their source matching happens on open.
            if (comics.isEmpty() && ArcThemeSpotlights.forCollection(indexedCategory.category.title) == null) null
            else Shelf(indexedCategory.category.title, indexedCategory.category.description, comics)
        }
        return featured + collections +
            listOf(Shelf("Browse All", "Cached Discover and Library comics", pool))
                .filter { it.comics.isNotEmpty() }
    }
}
