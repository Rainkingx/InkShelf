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

    // Each new guide deliberately references five existing editorial picks.
    // This reuses their exact series year, issue number and known edition pins
    // instead of generating source matches or guessing at new issue records.
    private fun catalogueGuide(
        characterId: String, canonicalName: String, idBase: Int, manifestFile: String,
        vararg suggestions: Pair<String, String>,
    ): Guide {
        val character = ArcCharacters.characters.first { it.id == characterId }
        val byId = character.popular.associateBy { it.id }
        return Guide(
            characterId = characterId,
            name = character.name + ": " + suggestions.size + " Essential Issues",
            canonicalName = canonicalName,
            artwork = ArcRemotePortraits.resolvePortrait(characterId, manifestFile, 2),
            entries = suggestions.mapIndexed { index, (pickId, reason) ->
                val pick = byId.getValue(pickId)
                entry(index + 1, pick.series, pick.year, pick.number, reason, idBase = idBase,
                    batcaveSeriesPath = pick.featuringPath)
            },
        )
    }

    private val additional = listOf(
        catalogueGuide("wolverine", "James Howlett", 91400, "wolverine.webp",
            "solo82" to "Start with the classic solo adventure that explores Logan's honour and inner conflict.",
            "weaponx" to "Discover the disturbing origins of the adamantium experiment.",
            "origin" to "Explore Logan's childhood and the beginning of his long life.",
            "solo88" to "A starting point for his first ongoing solo run.",
            "oldman" to "Try a very different future-era Wolverine.",
        ),
        catalogueGuide("doom", "Victor von Doom", 91500, "",
            "ffannual" to "Discover Doom's origin in the classic Fantastic Four annual.",
            "ff67" to "See Doom's rivalry with the Fantastic Four in the Lee and Kirby era.",
            "books" to "Start an account of Doom's rise and ambitions.",
            "infamous" to "Explore Doom's surprising attempt to take on a heroic identity.",
            "oneworld" to "A modern event that puts Doom's ambitions on a global stage.",
        ),
        catalogueGuide("ironman", "Tony Stark", 91600, "",
            "ironman-0-39" to "Meet Tony Stark and see his original suit of armour.",
            "ironman-1-128" to "The Demon in a Bottle story confronts the man behind the armour.",
            "ironman-1-149" to "Start the classic Doomquest adventure.",
            "ironman-3-1" to "Start the Extremis era for a modern take on the technology.",
            "ironman-4-1" to "A fresh starting point in the Invincible Iron Man run.",
        ),
        catalogueGuide("captainamerica", "Steve Rogers", 91700, "captain-america.webp",
            "captainamerica-0-1" to "See Captain America's wartime debut.",
            "captainamerica-7-4" to "The Avengers rediscover Steve Rogers in the modern world.",
            "captainamerica-1-117" to "Meet Sam Wilson in a key issue of the classic run.",
            "captainamerica-2-1" to "Begin Ed Brubaker's influential espionage-driven run.",
            "captainamerica-6-1" to "A modern retelling of Steve's return as a man out of time.",
        ),
        catalogueGuide("thor", "Thor Odinson", 91800, "",
            "thor-0-83" to "Meet the original Marvel version of the God of Thunder.",
            "thor-1-337" to "Walt Simonson launches a new era and introduces Beta Ray Bill.",
            "thor-3-1" to "Start the 2007 relaunch with Thor returning to a changed world.",
            "thor-4-1" to "Jason Aaron's opening arc explores the mystery of a god-killer.",
            "thor-7-1" to "A more recent mythological adventure begins here.",
        ),
        catalogueGuide("hulk", "Bruce Banner", 91900, "",
            "hulk-0-1" to "See Bruce Banner's transformation in the original Hulk debut.",
            "hulk-1-377" to "Explore a turning point in Banner's fractured identity.",
            "hulk-2-92" to "Start Planet Hulk, an adventure that puts him far from Earth.",
            "hulk-3-1" to "Follow Planet Hulk with his return in World War Hulk.",
            "hulk-5-1" to "Start a darker horror-influenced take on the Hulk.",
        ),
        catalogueGuide("daredevil", "Matt Murdock", 92000, "",
            "daredevil-0-1" to "Meet Matt Murdock and his heightened senses.",
            "daredevil-0-168" to "Meet Elektra in Frank Miller's influential run.",
            "daredevil-0-227" to "Start Born Again, a defining story of Matt's fall and recovery.",
            "daredevil-5-1" to "Read Miller's alternative retelling of Matt's origin.",
            "daredevil-2-1" to "Mark Waid's opening issue is a fresh entry point.",
        ),
        catalogueGuide("punisher", "Frank Castle", 92100, "",
            "punisher-0-129" to "Meet the Punisher in his first Spider-Man appearance.",
            "punisher-1-1" to "Start his early solo limited series.",
            "punisher-2-1" to "Try the beginning of the first ongoing series.",
            "punisher-9-1" to "Explore Frank's past in the Born miniseries.",
            "punisher-4-1" to "Start the 2004 mature-readers run.",
        ),
        catalogueGuide("strange", "Stephen Strange", 92200, "",
            "strange-0-110" to "Meet the mysterious Doctor Strange in his original debut.",
            "strange-0-115" to "Learn how Stephen Strange began his journey into magic.",
            "strange-1-169" to "Enter the classic Doctor Strange solo title.",
            "strange-4-1" to "The Oath is a compact, accessible modern mystery.",
            "strange-5-1" to "Start Jason Aaron's modern magic-focused run.",
        ),
        catalogueGuide("scarletwitch", "Wanda Maximoff", 92300, "scarlet-witch.webp",
            "scarletwitch-0-4" to "Meet Wanda in her first appearance alongside the Brotherhood.",
            "scarletwitch-1-16" to "See Wanda join a new Avengers lineup.",
            "scarletwitch-3-1" to "Begin the Vision and Scarlet Witch story about their life together.",
            "scarletwitch-4-1" to "Start House of M, a pivotal alternate-reality event.",
            "scarletwitch-6-1" to "Try a modern solo story centred on Wanda's magic.",
        ),
        catalogueGuide("deadpool", "Wade Wilson", 92400, "",
            "deadpool-0-98" to "Meet Deadpool in his debut as a mercenary.",
            "deadpool-1-1" to "Start his early solo miniseries.",
            "deadpool-2-1" to "Begin the classic ongoing solo run.",
            "deadpool-3-1" to "Explore the unlikely partnership with Cable.",
            "deadpool-5-1" to "A modern starting point for Deadpool's irreverent humour.",
        ),
        catalogueGuide("superman", "Clark Kent", 92500, "",
            "superman-0-1" to "Read the story that introduced Superman to comic readers.",
            "superman-3-1" to "Begin Birthright, a modern retelling of his beginnings.",
            "superman-9-1" to "For All Seasons explores Clark's life and values.",
            "superman-4-1" to "Start Grant Morrison and Frank Quitely's celebrated standalone story.",
            "superman-7-1" to "A contemporary starting point in Superman's ongoing adventures.",
        ),
        catalogueGuide("wonderwoman", "Diana of Themyscira", 92600, "",
            "wonderwoman-0-8" to "See Wonder Woman's original comic debut.",
            "wonderwoman-2-1" to "George Pérez begins a mythological reimagining of her origin.",
            "wonderwoman-4-1" to "Start her Rebirth-era adventures.",
            "wonderwoman-8-1" to "Explore the Amazons' mythology in a standalone story.",
            "wonderwoman-6-1" to "Try a different universe in Absolute Wonder Woman.",
        ),
        catalogueGuide("flash", "Barry Allen", 92700, "",
            "flash-0-4" to "Meet Barry Allen in the Silver Age revival of the Flash.",
            "flash-1-123" to "Discover the famous Flash of Two Worlds story.",
            "flash-7-1" to "Start the modern return of Barry Allen in Rebirth.",
            "flash-6-1" to "Begin the alternate-reality Flashpoint event.",
            "flash-4-1" to "A modern entry point into the Rebirth run.",
        ),
        catalogueGuide("greenlantern", "Hal Jordan", 92800, "green-lantern-hal-jordan.webp",
            "greenlantern-0-22" to "Meet Hal Jordan and his power ring in the classic debut.",
            "greenlantern-1-76" to "Start the celebrated Green Lantern and Green Arrow run.",
            "greenlantern-3-1" to "Begin Rebirth to understand Hal's return.",
            "greenlantern-4-1" to "Start the 2005 ongoing Green Lantern series.",
            "greenlantern-9-1" to "Try the opening of the galaxy-spanning Blackest Night event.",
        ),
        catalogueGuide("aquaman", "Arthur Curry", 92900, "",
            "aquaman-0-73" to "See Aquaman's original Golden Age debut.",
            "aquaman-1-1" to "Begin the early ongoing Aquaman title.",
            "aquaman-2-1" to "Try Peter David's 1990s reinvention of the hero.",
            "aquaman-4-1" to "Geoff Johns begins a modern and accessible run.",
            "aquaman-7-1" to "Explore a standalone deep-sea science-fiction mystery.",
        ),
        catalogueGuide("joker", "Joker", 93000, "",
            "joker-0-1" to "Meet the Joker in Batman's original solo series.",
            "joker-0-251" to "Read a classic reinvention of the character's sinister persona.",
            "joker-1-1" to "Explore the Joker and Batman's relationship in this mature-readers one-shot.",
            "joker-6-1" to "A modern retelling of Batman's first confrontation with the Joker.",
            "joker-2-1" to "Try an unsettling standalone perspective on Gotham's criminal underworld.",
        ),
        catalogueGuide("harley", "Harleen Quinzel", 93100, "",
            "harley-0-12" to "See Harley Quinn's early comic appearance from the animated universe.",
            "harley-1-1" to "Read the classic account of Harley's origin in Mad Love.",
            "harley-9-1" to "Meet the Gotham City Sirens and Harley's allies.",
            "harley-3-1" to "A playful starting point in her popular solo series.",
            "harley-6-1" to "Explore a more psychological alternate take on her origin.",
        ),
        catalogueGuide("nightwing", "Dick Grayson", 93200, "",
            "nightwing-0-38" to "Meet Dick Grayson in his first appearance as Robin.",
            "nightwing-1-44" to "See Dick take on the Nightwing identity.",
            "nightwing-2-1" to "Begin one of his early solo adventures.",
            "nightwing-6-1" to "Try Dick's very different life as a secret agent.",
            "nightwing-5-78" to "Start Tom Taylor and Bruno Redondo's run in Blüdhaven.",
        ),
        catalogueGuide("greenarrow", "Oliver Queen", 93300, "",
            "greenarrow-7-1" to "Begin with a modern retelling of Oliver's origin.",
            "greenarrow-1-1" to "The Longbow Hunters introduces a more grounded take on the hero.",
            "greenarrow-3-1" to "Begin the 2001 Quiver-era return of Green Arrow.",
            "greenarrow-4-17" to "Start Jeff Lemire and Andrea Sorrentino's run.",
            "greenarrow-5-1" to "A fresh Rebirth entry point for Oliver's adventures.",
        ),
        catalogueGuide("catwoman", "Selina Kyle", 93400, "",
            "catwoman-0-1" to "Meet Selina in her original appearance.",
            "catwoman-0-404" to "See Selina's part in Batman: Year One.",
            "catwoman-3-1" to "Begin the early-2000s reinvention of her solo series.",
            "catwoman-6-1" to "Try a standalone mystery following Selina in Rome.",
            "catwoman-7-1" to "Explore an alternative future Gotham in Lonely City.",
        ),
        catalogueGuide("constantine", "John Constantine", 93500, "",
            "constantine-0-37" to "Meet Constantine in Alan Moore's Swamp Thing.",
            "constantine-1-1" to "Start the original mature-readers Hellblazer run.",
            "constantine-1-41" to "Begin Garth Ennis's Dangerous Habits storyline.",
            "constantine-1-63" to "Sample another chapter of the original Hellblazer era.",
            "constantine-5-1" to "Start the modern Sandman Universe Hellblazer run.",
        ),
        catalogueGuide("spawn", "Al Simmons", 93600, "spawn.webp",
            "spawn-0-1" to "Meet Al Simmons and the mystery around his return.",
            "spawn-0-2" to "Continue the original story of his new life as Spawn.",
            "spawn-0-8" to "Read Alan Moore's unsettling guest-written story.",
            "spawn-0-9" to "Meet Angela in a landmark early issue.",
            "spawn-5-1" to "Try this later jumping-on point in Spawn's long mythology.",
        ),
        catalogueGuide("invincible", "Mark Grayson", 93700, "",
            "invincible-0-1" to "Meet Mark Grayson and his superhero family.",
            "invincible-0-2" to "Follow the next step in Mark's early superhero life.",
            "invincible-0-7" to "Continue through the opening volume before this major turning point.",
            "invincible-0-12" to "Read through the early arc to this pivotal issue.",
            "invincible-0-13" to "Continue directly from the previous issue; avoid spoilers by reading in order.",
        ),
        catalogueGuide("hellboy", "Anung Un Rama", 93800, "",
            "hellboy-0-1" to "Start with Hellboy's first major miniseries, Seed of Destruction.",
            "hellboy-1-1" to "Continue into the vampire mystery of Wake the Devil.",
            "hellboy-3-1" to "Start Conqueror Worm for a later supernatural adventure.",
            "hellboy-6-1" to "Begin Darkness Calls after exploring the earlier stories.",
            "hellboy-7-1" to "Continue Hellboy's mythology in The Wild Hunt.",
        ),
        catalogueGuide("savagedragon", "Dragon", 93900, "",
            "savagedragon-0-1" to "Start with Erik Larsen's original miniseries.",
            "savagedragon-0-2" to "Continue the opening story.",
            "savagedragon-0-3" to "Finish the original three-issue miniseries.",
            "savagedragon-1-1" to "Move into the ongoing series.",
            "savagedragon-1-2" to "Continue into the classic ongoing run.",
        ),
        catalogueGuide("witchblade", "Sara Pezzini", 94000, "witchblade.webp",
            "witchblade-0-1" to "Meet Sara Pezzini and the mysterious Witchblade.",
            "witchblade-0-2" to "Continue the opening story as its mysteries develop.",
            "witchblade-0-3" to "Read the next chapter of the original arc.",
            "witchblade-0-10" to "Explore the early ongoing series after the opening arc.",
            "witchblade-1-1" to "Try the 2024 relaunch for a modern entry point.",
        ),
        catalogueGuide("judgedredd", "Joseph Dredd", 94100, "",
            "judgedredd-0-2" to "Meet Judge Dredd in his original 2000 AD debut.",
            "judgedredd-0-3" to "Read the next early prog.",
            "judgedredd-0-4" to "Continue the classic anthology's early issues.",
            "judgedredd-0-5" to "Explore the early Mega-City One stories.",
            "judgedredd-0-6" to "Continue through the earliest Dredd strips.",
        ),
    )

    val all: List<Guide> = listOf(spiderMan, batman, miles, gwen) + additional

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
