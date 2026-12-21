package eu.kanade.tachiyomi.ui.inkshelf.shell

/** A short editorial introduction, not an event or a complete reading order. */
internal object ArcCharacterGuides {
    data class Entry(val issue: InkShelf2GuideIssue, val reason: String)

    data class Guide(
        val characterId: String,
        val name: String,
        val canonicalName: String,
        val artwork: String?,
        val entries: List<Entry>,
        val intro: String? = null,
        val readNext: Entry? = null,
    )

    // Give each guide a stable issue-ID block.
    private fun entry(
        position: Int, series: String, year: Int, number: String, reason: String,
        idBase: Int = 91000, batcaveSeriesPath: String? = null,
    ) = Entry(
        InkShelf2GuideIssue(idBase + position, position, series, null, number, "", yearBegan = year,
            batcaveSeriesPath = batcaveSeriesPath),
        reason,
    )

    private val spiderMan = Guide(
        characterId = "spiderman",
        name = "Spider-Man: 5 Essential Issues",
        canonicalName = "Peter Parker",
        artwork = "https://raw.githubusercontent.com/Rainkingx/Arc-artwork-/main/spider-man-peter-parker.webp",
        entries = listOf(
            entry(1, "Amazing Fantasy", 1962, "15", "Start with the short story that turned an awkward teenager into Marvel’s most relatable hero."),
            entry(2, "The Amazing Spider-Man", 1963, "33", "Steve Ditko makes a few nearly wordless pages feel like a whole issue. Look out for the sequence under the wreckage."),
            entry(3, "The Amazing Spider-Man", 1963, "50", "A great example of Peter’s private life being every bit as compelling as the fights."),
            entry(4, "The Amazing Spider-Man", 1963, "300", "See how Todd McFarlane makes Venom feel like a frightening mirror of Spider-Man."),
            entry(5, "The Amazing Spider-Man", 1999, "546", "Want a longer run after these classics? Brand New Day is a fresh starting point."),
        ),
    )

    // DC: https://www.dc.com/blog/2026-01-21/how-to-start-reading-batman-comics
    // Keep the original issues; collected chapter numbers are not interchangeable.
    private val batman = Guide(
        characterId = "batman",
        name = "Batman: Year One",
        canonicalName = "Bruce Wayne",
        artwork = ArcCharacters.curatedPortrait("batman"),
        entries = listOf(
            entry(1, "Batman", 1940, "404", "Bruce Wayne and Jim Gordon arrive in Gotham. Start here for both sides of the city’s story.", idBase = 91100),
            entry(2, "Batman", 1940, "405", "See what happens when a new vigilante puts Gotham’s most powerful people on notice.", idBase = 91100),
            entry(3, "Batman", 1940, "406", "Read for the tense standoff that shows how much Bruce still has to learn.", idBase = 91100),
            entry(4, "Batman", 1940, "407", "Finish where Bruce and Gordon’s separate fights for Gotham finally come together.", idBase = 91100),
        ),
        intro = "Year One in its original four issues, published in 1987.",
        // DC lists this early-career mystery as a spiritual sequel to Year One:
        // https://www.dc.com/blog/2026-01-21/how-to-start-reading-batman-comics
        readNext = entry(1, "Batman: The Long Halloween", 1996, "1",
            "Stay in Batman’s early Gotham: after the origin story, follow him and Gordon into a case that unfolds over a year.",
            idBase = 91190, batcaveSeriesPath = "/9219-batman-the-long-halloween.html"),
    )

    // Marvel's solicited collected contents, catalogue, and Justin A. Reynolds reading list.
    private val miles = Guide(
        characterId = "milesmorales",
        name = "Miles Morales: Start Here",
        canonicalName = "Miles Morales",
        artwork = "https://raw.githubusercontent.com/Rainkingx/Arc-artwork-/main/spider-man-miles-morales.webp",
        entries = listOf(
            entry(1, "Ultimate Fallout", 2011, "4", "Meet Miles in the short story where he first appears in the Spider-Man suit.", idBase = 91200),
            entry(2, "Miles Morales: Ultimate Spider-Man", 2014, "1", "Try the opening of the Revival run to see how Miles makes the role his own.", idBase = 91200),
            entry(3, "Miles Morales: Spider-Man", 2018, "1", "Jump into Saladin Ahmed and Javier Garrón’s run for school, family and hero life.", idBase = 91200),
        ),
    )

    // Marvel: https://share.marvel.com/comics/discover/1029/ghost-spider
    private val gwen = Guide(
        characterId = "spidergwen",
        name = "Spider-Gwen: Start Here",
        canonicalName = "Gwen Stacy",
        artwork = "https://raw.githubusercontent.com/Rainkingx/Arc-artwork-/main/spider-gwen.webp",
        entries = listOf(
            entry(1, "Edge of Spider-Verse", 2014, "2", "Start on Earth-65, where Gwen was bitten instead of Peter. It stands on its own.", idBase = 91300),
            entry(2, "The Amazing Spider-Man", 2014, "9", "See Gwen step into the bigger Spider-Verse crossover. Read this if you want to follow the ensemble.", idBase = 91300),
            entry(3, "Ghost-Spider", 2019, "1", "Follow Gwen as she tries to fit school and superhero life into two different worlds.", idBase = 91300),
        ),
    )

    val all: List<Guide> = listOf(spiderMan, batman, miles, gwen)

    fun attribution(reference: String, hasMetron: Boolean): String =
        (listOfNotNull("Metron".takeIf { hasMetron }) + reference.split('·'))
            .map(String::trim).filter(String::isNotBlank)
            .distinctBy { it.lowercase(java.util.Locale.ROOT) }.joinToString(" · ")

    fun forCharacter(characterId: String): Guide? = all.firstOrNull { it.characterId == characterId }
}

/** Editorial identities only: archive aliases never determine a profile's subtitle. */
internal fun arcCharacterCanonicalName(characterId: String, displayName: String): String? =
    (ArcCharacterGuides.forCharacter(characterId)?.canonicalName ?: when (characterId) {
        "wolverine" -> "James Howlett"
        "doom" -> "Victor von Doom"
        "batman" -> "Bruce Wayne"
        "spidergwen" -> "Gwen Stacy"
        "ironman" -> "Tony Stark"
        "captainamerica" -> "Steve Rogers"
        "thor" -> "Thor Odinson"
        "hulk" -> "Bruce Banner"
        "daredevil" -> "Matt Murdock"
        "punisher" -> "Frank Castle"
        "strange" -> "Stephen Strange"
        "scarletwitch" -> "Wanda Maximoff"
        "deadpool" -> "Wade Wilson"
        "superman" -> "Clark Kent"
        "wonderwoman" -> "Diana of Themyscira"
        "flash" -> "Barry Allen"
        "greenlantern" -> "Hal Jordan"
        "aquaman" -> "Arthur Curry"
        "harley" -> "Harleen Quinzel"
        "nightwing" -> "Dick Grayson"
        "greenarrow" -> "Oliver Queen"
        "catwoman" -> "Selina Kyle"
        "spawn" -> "Al Simmons"
        "invincible" -> "Mark Grayson"
        "judgedredd" -> "Joseph Dredd"
        else -> null
    })?.takeUnless { it.equals(displayName, ignoreCase = true) }
