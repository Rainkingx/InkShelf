package eu.kanade.tachiyomi.ui.inkshelf.shell

import java.util.Locale

/**
 * Source title and edition matching for event issues. The guide records
 * publication year separately: its UI title needn't use the extension's
 * exact spelling, 'Vol. 3' suffix or '&' versus 'and'.
 *
 * Never accept a different, known publication year (e.g. House of M 2015
 * instead of the required 2005 series).
 */
internal object InkShelf2GuideAutoMatch {
    private val trailingYear = Regex("""\s*\((?:19|20)\d{2}(?:[-–—](?:(?:19|20)\d{2})?)?\)\s*$""")
    private val volume = Regex("""\s+vol(?:ume)?\.?\s*\d+\b""", RegexOption.IGNORE_CASE)
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private val publicationYear = Regex("""\(((?:19|20)\d{2})(?:[-–—].*?)?\)\s*$""")

    // A saved source URL may include a slash in a title (Iron Man/Doom).
    fun isSafeSeriesPath(path: String): Boolean =
        Regex("""^/\d{2,9}-[a-z0-9,!-]+(?:/[a-z0-9,!-]+)*\.html$""").matches(path)

    fun matchesSpecialLabel(chapterName: String, label: String): Boolean =
        label.isNotBlank() && Regex(
            "(?<![\\p{L}\\p{N}])" + Regex.escape(label.trim()) + "(?![\\p{L}\\p{N}])",
            RegexOption.IGNORE_CASE,
        ).containsMatchIn(chapterName)

    fun seriesName(title: String): String = title.trim()
        .replace(trailingYear, "")
        .replace(volume, "")
        .trim()

    fun key(title: String): String = seriesName(title)
        .lowercase(Locale.ROOT)
        .replace("&", " and ")
        .replace(punctuation, " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .removePrefix("the ")

    fun year(title: String): Int? =
        publicationYear.find(title.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()

    // These are editorially confirmed title variants of the same original run,
    // not fuzzy matches or collected editions. The series year remains required.
    private val originalAliases = listOf(
        2001 to listOf("Wolverine: The Origin", "Origin", "Wolverine: Origin", "Origin: The True Story of Wolverine"),
        1963 to listOf("Uncanny X-Men", "X-Men"),
        1984 to listOf("Marvel Super Heroes Secret Wars", "Secret Wars", "Marvel Super-Heroes Secret Wars"),
    )

    private fun aliases(issue: InkShelf2GuideIssue): List<String> {
        val expectedYear = issue.yearBegan ?: year(issue.series) ?: return emptyList()
        return originalAliases.firstOrNull { (aliasYear, names) ->
            aliasYear == expectedYear && names.any { key(it) == key(issue.series) }
        }?.second.orEmpty().filterNot { key(it) == key(issue.series) }
    }

    /** Zero rejects; larger values are stronger evidence for this edition. */
    fun rank(issue: InkShelf2GuideIssue, candidateTitle: String): Int {
        val canonical = key(issue.series) == key(candidateTitle)
        if (!canonical && aliases(issue).none { key(it) == key(candidateTitle) }) return 0
        val expectedYear = issue.yearBegan ?: year(issue.series)
        val actualYear = year(candidateTitle)
        if (!canonical && actualYear != expectedYear) return 0
        if (expectedYear != null && actualYear != null && expectedYear != actualYear) return 0
        return when {
            expectedYear != null && actualYear == expectedYear -> 3
            expectedYear == null && actualYear == null -> 2
            else -> 1
        }
    }

    /** An independently pinned source path can supply a year absent from the displayed title.
     * It must never override a conflicting title or known publication year. */
    fun strictEditionMatches(issue: InkShelf2GuideIssue, candidateTitle: String, actualTitle: String,
        verifiedSeriesPath: Boolean): Boolean {
        val initial = rank(issue, candidateTitle)
        val actual = rank(issue, actualTitle)
        return initial > 0 && actual > 0 && (initial == 3 || actual == 3 || verifiedSeriesPath)
    }

    fun queries(issue: InkShelf2GuideIssue): List<String> {
        val base = seriesName(issue.series)
        val year = issue.yearBegan ?: year(issue.series)
        val articleAlias = if (key(base) == "war of the realms" && year == 2019 &&
            !base.startsWith("The ", ignoreCase = true)) "The " + base else null
        return listOfNotNull(
            year?.let { base + " (" + it + ")" },
            issue.series,
            base,
            articleAlias,
        ).plus(aliases(issue).flatMap { alias -> listOfNotNull(year?.let { "$alias ($it)" }, alias) })
            .map { it.trim() }.filter { it.length >= 2 }.distinct().take(6)
    }
}
