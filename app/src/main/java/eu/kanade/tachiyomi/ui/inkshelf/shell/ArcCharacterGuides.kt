package eu.kanade.tachiyomi.ui.inkshelf.shell

/** A short editorial introduction, not an event or a complete reading order. */
internal object ArcCharacterGuides {
    data class Entry(val issue: InkShelf2GuideIssue, val reason: String)

    data class Guide(val characterId: String, val name: String, val canonicalName: String, val artwork: String?, val entries: List<Entry>)

    private fun entry(position: Int, series: String, year: Int, number: String, reason: String) =
        Entry(InkShelf2GuideIssue(91000 + position, position, series, null, number, "", yearBegan = year), reason)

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

    val all: List<Guide> = listOf(spiderMan)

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
