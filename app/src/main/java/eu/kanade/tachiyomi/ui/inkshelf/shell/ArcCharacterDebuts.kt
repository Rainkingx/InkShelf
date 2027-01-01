package eu.kanade.tachiyomi.ui.inkshelf.shell

/**
 * Editorially pinned debut issues. A provider's appearance list is not a chronology
 * and its series start year is not the publication year of a particular issue.
 * These anchors follow the bundled character identities, even when a shared alias
 * or mantle identifies more than one character in a metadata provider.
 */
internal object ArcCharacterDebuts {
    data class Debut(
        val issue: InkShelf2GuideIssue,
        val publicationYear: Int,
        val distinction: String,
    ) {
        val title: String get() = issue.series + " #" + issue.number
        val subtitle: String get() = publicationYear.toString() + " · " + distinction
    }

    private fun debut(
        id: Int, series: String, seriesYear: Int, number: String, publicationYear: Int, distinction: String,
    ) = Debut(
        InkShelf2GuideIssue(id, 1, series, null, number, "", yearBegan = seriesYear),
        publicationYear,
        distinction,
    )

    // Original-edition anchors follow ARC's existing editorial profile catalogue.
    // Distinctions: Marvel's History of Wolverine and GCD's 1968 series records;
    // DC's Boy Wonderful, Harley Quinn and Constantine publisher histories;
    // Image's Graphic Fantasy facsimile notes and original series catalogues;
    // GCD's San Diego Comic Con Comics #2 entry; 2000 AD's Judge Dredd fact-file.
    val all: Map<String, List<Debut>> = mapOf(
        "wolverine" to listOf(
            debut(97001, "The Incredible Hulk", 1968, "180", 1974, "Cameo"),
            debut(97002, "The Incredible Hulk", 1968, "181", 1974, "Full appearance"),
        ),
        "doom" to listOf(
            debut(97011, "Fantastic Four", 1961, "5", 1962, "First appearance"),
        ),
        "batman" to listOf(
            debut(97021, "Detective Comics", 1937, "27", 1939, "First appearance"),
        ),
        "spiderman" to listOf(
            debut(97031, "Amazing Fantasy", 1962, "15", 1962, "First appearance"),
        ),
        "milesmorales" to listOf(
            debut(97041, "Ultimate Fallout", 2011, "4", 2011, "Miles Morales debut"),
        ),
        "spidergwen" to listOf(
            debut(97051, "Edge of Spider-Verse", 2014, "2", 2014, "Earth-65 debut"),
        ),
        "ironman" to listOf(
            debut(97061, "Tales of Suspense", 1959, "39", 1963, "First appearance"),
        ),
        "captainamerica" to listOf(
            debut(97071, "Captain America Comics", 1941, "1", 1941, "Steve Rogers debut"),
        ),
        "thor" to listOf(
            debut(97081, "Journey into Mystery", 1952, "83", 1962, "Marvel debut"),
        ),
        "hulk" to listOf(
            debut(97091, "The Incredible Hulk", 1962, "1", 1962, "Bruce Banner debut"),
        ),
        "daredevil" to listOf(
            debut(97101, "Daredevil", 1964, "1", 1964, "Matt Murdock debut"),
        ),
        "punisher" to listOf(
            debut(97111, "The Amazing Spider-Man", 1963, "129", 1974, "First appearance"),
        ),
        "strange" to listOf(
            debut(97121, "Strange Tales", 1951, "110", 1963, "First appearance"),
        ),
        "scarletwitch" to listOf(
            debut(97131, "X-Men", 1963, "4", 1964, "First appearance"),
        ),
        "deadpool" to listOf(
            debut(97141, "The New Mutants", 1983, "98", 1991, "First appearance"),
        ),
        "superman" to listOf(
            debut(97151, "Action Comics", 1938, "1", 1938, "First appearance"),
        ),
        "wonderwoman" to listOf(
            debut(97161, "All Star Comics", 1940, "8", 1941, "First appearance"),
        ),
        "flash" to listOf(
            debut(97171, "Showcase", 1956, "4", 1956, "Barry Allen debut"),
        ),
        "greenlantern" to listOf(
            debut(97181, "Showcase", 1956, "22", 1959, "Hal Jordan debut"),
        ),
        "aquaman" to listOf(
            debut(97191, "More Fun Comics", 1936, "73", 1941, "First appearance"),
        ),
        "joker" to listOf(
            debut(97201, "Batman", 1940, "1", 1940, "First appearance"),
        ),
        "harley" to listOf(
            debut(97211, "The Batman Adventures", 1992, "12", 1993, "First comic appearance"),
        ),
        "nightwing" to listOf(
            debut(97221, "Detective Comics", 1937, "38", 1940, "Dick Grayson as Robin"),
            debut(97222, "Tales of the Teen Titans", 1984, "44", 1984, "Dick becomes Nightwing"),
        ),
        "greenarrow" to listOf(
            debut(97231, "More Fun Comics", 1936, "73", 1941, "First appearance"),
        ),
        "catwoman" to listOf(
            debut(97241, "Batman", 1940, "1", 1940, "First appearance"),
        ),
        "constantine" to listOf(
            debut(97251, "The Saga of the Swamp Thing", 1982, "37", 1985, "First full appearance"),
        ),
        "spawn" to listOf(
            debut(97261, "Spawn", 1992, "1", 1992, "First appearance"),
        ),
        "invincible" to listOf(
            debut(97271, "Invincible", 2003, "1", 2003, "Series debut"),
        ),
        "hellboy" to listOf(
            debut(97281, "San Diego Comic Con Comics", 1992, "2", 1993, "Early published appearance"),
        ),
        "savagedragon" to listOf(
            debut(97291, "Graphic Fantasy", 1982, "1", 1982, "Earlier Dragon prototype"),
            debut(97292, "The Savage Dragon", 1992, "1", 1992, "Image series debut"),
        ),
        "witchblade" to listOf(
            debut(97301, "Witchblade", 1995, "1", 1995, "Sara Pezzini debut"),
        ),
        "judgedredd" to listOf(
            debut(97311, "2000 AD", 1977, "2", 1977, "First appearance"),
        ),
    )

    fun forCharacter(characterId: String): List<Debut> {
        val guide = ArcCharacterGuides.forCharacter(characterId)
        val existing = guide?.entries.orEmpty().map { it.issue } + listOfNotNull(guide?.readNext?.issue)
        return all[characterId].orEmpty().map { debut ->
            // Reuse the same exact guide issue ID, source pin and artwork cache
            // if the debut is already included in the starter reading guide.
            val shared = existing.firstOrNull {
                it.series.equals(debut.issue.series, ignoreCase = true) &&
                    it.yearBegan == debut.issue.yearBegan && it.number == debut.issue.number
            }
            if (shared != null) debut.copy(issue = shared) else debut
        }
    }
}
