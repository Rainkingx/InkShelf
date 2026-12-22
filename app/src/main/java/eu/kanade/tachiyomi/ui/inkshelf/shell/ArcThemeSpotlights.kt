package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.models.Manga

/**
 * Editorial selections for daily Discover themes. Publication records,
 * not synthetic Manga or claimed source availability. Details use the
 * existing edition-safe resolver only when opened.
 */
internal object ArcThemeSpotlights {
    private fun collection(id: String, title: String, label: String, summary: String,
        officialUrl: String, art: String, pulse: List<String>, series: List<InkShelf2Spotlight.Series>) =
        InkShelf2Spotlight.Event("theme-$id", title, "Editorial collection", label, summary,
            officialUrl, "2026-12-27", "2099-12-31", pulse, series, art)

    fun forCollection(title: String?): InkShelf2Spotlight.Event? =
        all.firstOrNull { it.title == title }

    /** Spotlight picks are the shared editorial list. Keep different editions
     * and existing related comics, but avoid showing the same pick twice. */
    fun moreComics(collection: InkShelf2Spotlight.Event, comics: List<Manga>): List<Manga> =
        comics.filter { comic ->
            comic.url.isNotBlank() && comic.title.isNotBlank() && !comic.thumbnail_url.isNullOrBlank() &&
                collection.series.none { InkShelf2Spotlight.edition(it, comic.title) != InkShelf2Spotlight.Edition.DIFFERENT } &&
                !(collection.id == "theme-horror" && InkShelf2GuideEdition.titleKey(comic.title).contains("green arrow"))
        }.distinctBy { InkShelf2ComicIdentity.editionKey(it).ifBlank { "${it.source}:${it.url}" } }

    val all = listOf(
        collection("horror", "Horror", "DARKNESS AWAITS",
            "Quiet dread, cosmic terror and unsettling mysteries from Marvel Midnight to independent horror.",
            "https://www.marvel.com/midnight",
            "https://cdn.marvel.com/content/2x/20260504-midnight-alllogos_4x5-c.jpg",
            listOf("midnight", "alien", "horror", "ice cream man", "nice house", "department of truth", "dark spaces"),
            listOf(
                InkShelf2Spotlight.Series("midnight-xmen", "Midnight X-Men", 2026, "A nightmarish new mutant universe.", group = "Marvel Midnight"),
                InkShelf2Spotlight.Series("midnight-spiderman", "Midnight Spider-Man", 2026, "A horror-inflected take on the wall-crawler.", group = "Marvel Midnight"),
                InkShelf2Spotlight.Series("midnight-ff", "Midnight Fantastic Four", 2026, "The First Family reimagined through horror.", group = "Marvel Midnight"),
                InkShelf2Spotlight.Series("aliens-1988", "Aliens", 1988, "The original Dark Horse continuation of the Alien universe.", aliases = listOf("Aliens (1988)"), group = "Alien"),
                InkShelf2Spotlight.Series("alien-2021", "Alien", 2021, "Marvel's first ongoing Alien run explores the enduring terror of the Xenomorph.", group = "Alien"),
                InkShelf2Spotlight.Series("ice-cream-man", "Ice Cream Man", 2018, "W. Maxwell Prince and collaborators turn ordinary fears into inventive horror.", group = "Independent & Vertigo horror"),
                InkShelf2Spotlight.Series("nice-house", "The Nice House on the Lake", 2021, "James Tynion IV and Álvaro Martínez Bueno trap a group of friends in an apocalyptic mystery.", aliases = listOf("Nice House on the Lake"), group = "Independent & Vertigo horror"),
                InkShelf2Spotlight.Series("guest", "A Guest in the House", 2023, "E. M. Carroll's gothic story of a marriage haunted by the past.", alternateYears = listOf(2025), group = "Independent & Vertigo horror"),
                InkShelf2Spotlight.Series("dept-truth", "The Department of Truth", 2020, "Belief reshapes reality in this unsettling conspiracy thriller.", aliases = listOf("Department of Truth"), group = "Independent & Vertigo horror"),
                InkShelf2Spotlight.Series("beneath-trees", "Beneath the Trees Where Nobody Sees", 2023, "Patrick Horvath contrasts a charming animal town with a disturbing mystery.", issues = "#1–6", group = "Independent & Vertigo horror"),
                InkShelf2Spotlight.Series("dark-spaces", "Dark Spaces: Dungeon", 2023, "Scott Snyder and Hayden Sherman explore the terror hidden beneath everyday life.", issues = "#1–5", group = "Independent & Vertigo horror"),
            )),
        collection("cosmic-epics", "Cosmic Epics", "BEYOND THE STARS",
            "Galaxy-spanning stories from the Infinity Gems and the Annihilation Wave to DC's Fourth World and independent space opera.",
            "https://share.marvel.com/comics/discover/2520/marvel-cosmic-invasion",
            "https://static.dc.com/dc/files/default_images/blackestnight_1_5b245aeeaa9fb3.24288035.jpg?w=160",
            listOf("annihilation", "guardians of the galaxy", "silver surfer", "green lantern", "blackest night", "thanos", "descender"),
            listOf(
                InkShelf2Spotlight.Series("infinity-gauntlet", "Infinity Gauntlet", 1991, "Thanos reshapes reality with the Infinity Gems.", issues = "#1–6", aliases = listOf("The Infinity Gauntlet"), group = "Marvel · Cosmic classics"),
                InkShelf2Spotlight.Series("galactus-trilogy", "Fantastic Four", 1961, "The original Galactus trilogy introduces the Silver Surfer and the Devourer of Worlds.", issues = "#48–50", aliases = listOf("The Fantastic Four"), group = "Marvel · Cosmic classics", displayTitle = "The Galactus Trilogy"),
                InkShelf2Spotlight.Series("surfer-requiem", "Silver Surfer: Requiem", 2007, "A personal story about the Silver Surfer facing mortality.", group = "Marvel · Cosmic classics"),
                InkShelf2Spotlight.Series("annihilation", "Annihilation", 2006, "Nova and scattered cosmic heroes unite against Annihilus.", group = "Marvel · Galactic wars"),
                InkShelf2Spotlight.Series("annihilation-conquest", "Annihilation: Conquest", 2007, "The Kree empire faces a new threat after the Annihilation Wave.", group = "Marvel · Galactic wars"),
                InkShelf2Spotlight.Series("nova", "Nova", 2007, "Richard Rider seeks a new purpose as a cosmic defender.", group = "Marvel · Galactic wars"),
                InkShelf2Spotlight.Series("guardians", "Guardians of the Galaxy", 2008, "The modern Guardians form after the galactic conflicts.", group = "Marvel · Galactic wars"),
                InkShelf2Spotlight.Series("war-of-kings", "War of Kings", 2009, "The Shi'ar and Inhumans collide in an interstellar war.", group = "Marvel · Galactic wars"),
                InkShelf2Spotlight.Series("thanos-imperative", "The Thanos Imperative", 2010, "The Guardians confront a universe where death has lost its meaning.", aliases = listOf("Thanos Imperative"), group = "Marvel · Galactic wars"),
                InkShelf2Spotlight.Series("new-gods", "The New Gods", 1971, "Jack Kirby creates a mythology of New Genesis and Apokolips.", issues = "#1–11", aliases = listOf("New Gods"), group = "DC · Fourth World & Lanterns"),
                InkShelf2Spotlight.Series("sinestro-war", "Green Lantern: The Sinestro Corps War", 2008, "The collected crossover pits fear against willpower. Contains Green Lantern #21–25, Green Lantern Corps #14–19 and the Sinestro Corps Special.", issues = "Full crossover collection", aliases = listOf("Green Lantern: Sinestro Corps War", "Sinestro Corps War", "The Sinestro Corps War", "Absolute Green Lantern: The Sinestro Corps War"), alternateYears = listOf(2007, 2009, 2011, 2012, 2025), artworkUrl = "https://images.penguinrandomhouse.com/cover/9781799500742", group = "DC · Fourth World & Lanterns", displayTitle = "The Sinestro Corps War"),
                InkShelf2Spotlight.Series("blackest-night", "Blackest Night", 2009, "The Lantern Corps face a deadly prophecy.", issues = "#1–8", artworkUrl = "https://static.dc.com/dc/files/default_images/blackestnight_1_5b245aeeaa9fb3.24288035.jpg?w=160", group = "DC · Fourth World & Lanterns"),
                InkShelf2Spotlight.Series("saga", "Saga", 2012, "Brian K. Vaughan and Fiona Staples follow a family caught in a galactic conflict (mature readers).", group = "Image Comics · Independent worlds"),
                InkShelf2Spotlight.Series("descender", "Descender", 2015, "Jeff Lemire and Dustin Nguyen follow a young robot through a hostile cosmos.", issues = "#1–32", group = "Image Comics · Independent worlds"),
            )),
        collection("mystery-crime", "Mystery & Crime", "SECRETS AND LIES",
            "Hollywood mystery, crime noir and conspiracies, from new comics to modern classics.",
            "https://prhcomics.com/book/?isbn=76156801628400111",
            "https://images.penguinrandomhouse.com/cover/76156801628400111",
            listOf("six of us", "100 bullets", "criminal", "gotham central", "department of truth", "fade out"),
            listOf(
                InkShelf2Spotlight.Series("six-of-us", "Six of Us", 2026, "Tom King and Gabriel Hernández Walta investigate the death of a sitcom star.", artworkUrl = "https://images.penguinrandomhouse.com/cover/76156801628400111"),
                InkShelf2Spotlight.Series("100-bullets", "100 Bullets", 1999, "Brian Azzarello and Eduardo Risso explore the consequences of revenge and hidden alliances."),
                InkShelf2Spotlight.Series("dept-truth", "The Department of Truth", 2020, "Belief reshapes reality in this unsettling conspiracy thriller.", aliases = listOf("Department of Truth")),
                InkShelf2Spotlight.Series("criminal", "Criminal", 2006, "Ed Brubaker and Sean Phillips trace intersecting lives in a world of crime."),
                InkShelf2Spotlight.Series("gotham-central", "Gotham Central", 2002, "The detectives of Gotham investigate crimes in the shadow of Batman."),
                InkShelf2Spotlight.Series("fade-out", "The Fade Out", 2014, "Brubaker and Phillips explore a murder mystery in old Hollywood.", aliases = listOf("Fade Out")),
            )),
        collection("sci-fi", "Sci-Fi", "WORLDS BEYOND OUR OWN",
            "Dimension-hopping, robot mysteries, dystopias and science fiction from around the world.",
            "https://kodansha.us/series/akira/",
            "https://production.image.azuki.co/26016e5d-1589-4a95-9f45-65dd4cd0a50f/800_7-8.webp",
            listOf("black science", "descender", "judge dredd", "akira", "y the last man"),
            listOf(
                InkShelf2Spotlight.Series("black-science", "Black Science", 2013, "Grant McKay and his crew seek a way home through unstable realities."),
                InkShelf2Spotlight.Series("descender", "Descender", 2015, "Jeff Lemire and Dustin Nguyen follow a young robot through a hostile cosmos.", issues = "#1–32"),
                InkShelf2Spotlight.Series("y-last-man", "Y: The Last Man", 2002, "Brian K. Vaughan and Pia Guerra explore society in the wake of a global catastrophe.", aliases = listOf("Y The Last Man")),
                InkShelf2Spotlight.Series("akira", "Akira", 1982, "Katsuhiro Otomo's cyberpunk classic takes place in a turbulent Neo-Tokyo.", alternateYears = listOf(1988, 2009), artworkUrl = "https://production.image.azuki.co/26016e5d-1589-4a95-9f45-65dd4cd0a50f/800_7-8.webp"),
                InkShelf2Spotlight.Series("judge-dredd", "Essential Judge Dredd: America", 2020, "John Wagner and Colin MacNeil's landmark dystopian story, collected by Rebellion.", aliases = listOf("Judge Dredd: America", "Judge Dredd America"), alternateYears = listOf(1990, 2015), displayTitle = "Judge Dredd: America"),
            )),
        collection("fantasy", "Fantasy", "MAGIC AND MYTH",
            "Folklore, occult adventures and modern reinterpretations of timeless legends.",
            "https://www.dc.com/blog/2022/08/02/entering-sandman-all-you-need-to-know-about-neil-gaimans-classic",
            "https://static.dc.com/dc/files/default_images/SND30th-v1-%2528coverA%2529_5bc5203895b2d1.72541045.jpg?w=160",
            listOf("sandman", "fables", "books of magic", "promethea", "once and future"),
            listOf(
                InkShelf2Spotlight.Series("sandman", "The Sandman", 1989, "Dream and the Endless inhabit a world of folklore, imagination and dark fantasy.", issues = "#1–75", aliases = listOf("Sandman"), artworkUrl = "https://static.dc.com/dc/files/default_images/SND30th-v1-%2528coverA%2529_5bc5203895b2d1.72541045.jpg?w=160"),
                InkShelf2Spotlight.Series("fables", "Fables", 2002, "Fairy-tale exiles navigate modern life, politics and mystery."),
                InkShelf2Spotlight.Series("books-of-magic", "The Books of Magic", 1990, "The original four-issue journey of Timothy Hunter into the magical world.", issues = "#1–4", aliases = listOf("Books of Magic")),
                InkShelf2Spotlight.Series("promethea", "Promethea", 1999, "Alan Moore and J. H. Williams III explore symbolism, imagination and magic."),
                InkShelf2Spotlight.Series("once-future", "Once & Future", 2019, "A modern Arthurian adventure with monstrous myths.", aliases = listOf("Once and Future")),
            )),
        collection("indie", "Indie Spotlight", "STORIES WITHOUT LIMITS",
            "Four very different independent voices: alternate history, memoir, grief and family.",
            "https://prhcomics.com/book/?isbn=9780394747231",
            "https://images.penguinrandomhouse.com/cover/9780394747231",
            listOf("east of west", "maus", "mazebook", "fun home"),
            listOf(
                InkShelf2Spotlight.Series("east-of-west", "East of West", 2013, "Jonathan Hickman and Nick Dragotta imagine an alternate America in an apocalyptic Western."),
                InkShelf2Spotlight.Series("maus", "Maus", 1986, "Art Spiegelman's account of his family's experience of the Holocaust, told across two volumes.", aliases = listOf("Maus I: A Survivor's Tale", "Maus I", "The Complete Maus", "Maus: A Survivor's Tale"), alternateYears = listOf(1991, 1996), artworkUrl = "https://images.penguinrandomhouse.com/cover/9780394747231"),
                InkShelf2Spotlight.Series("mazebook", "Mazebook", 2021, "Jeff Lemire explores grief through the mystery of a labyrinth.", issues = "#1–5", aliases = listOf("The Mazebook"), alternateYears = listOf(2022)),
                InkShelf2Spotlight.Series("fun-home", "Fun Home", 2006, "Alison Bechdel's graphic memoir about family and identity.", aliases = listOf("Fun Home: A Family Tragicomic"), alternateYears = listOf(2007)),
            )),
        collection("xmen", "X-Men Essentials", "MUTANT LANDMARKS",
            "Four landmark eras of mutant storytelling, from the dystopian past through the modern Krakoan era.",
            "https://share.marvel.com/comics/discover/1188/start-here-x-men",
            "https://raw.githubusercontent.com/Rainkingx/Arc-artwork-/main/wolverine.webp?v=2",
            listOf("x-men", "mutant", "krakoa", "house of x", "powers of x"),
            listOf(
                InkShelf2Spotlight.Series("days-future-past", "X-Men", 1963, "Claremont and Byrne imagine a future in which mutants are hunted.", issues = "#141–142", aliases = listOf("Uncanny X-Men", "The Uncanny X-Men"), displayTitle = "Days of Future Past (1981)"),
                InkShelf2Spotlight.Series("new-x-men", "New X-Men", 2001, "Grant Morrison's reinvention of Xavier's school and mutant society.", issues = "#114–154"),
                InkShelf2Spotlight.Series("house-x", "House of X", 2019, "A new future for mutantkind unfolds. Read alongside Powers of X.", issues = "#1–6", group = "House of X / Powers of X"),
                InkShelf2Spotlight.Series("powers-x", "Powers of X", 2019, "The companion series explores different eras of mutant history. Follow the alternating sequence in the official guide.", issues = "#1–6", group = "House of X / Powers of X"),
                InkShelf2Spotlight.Series("astonishing", "Astonishing X-Men", 2004, "Joss Whedon and John Cassaday launch a classic team adventure.", issues = "#1–24 + Giant-Size #1"),
            )),
    )
}
