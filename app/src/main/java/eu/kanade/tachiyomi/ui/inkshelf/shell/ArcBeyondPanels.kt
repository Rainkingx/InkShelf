package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal enum class ArcVideoSubject { SERIES, EVENT, CHARACTER }

internal enum class ArcVideoMatch(val label: String, val priority: Int) {
    EXACT("Exact story / edition", 0),
    ISSUE("Issue review · edition unconfirmed", 1),
    STORY("Story / series coverage", 2),
    INTERVIEW("Creator interview", 3),
    RELATED("Related video · not an exact match", 4),
}
internal data class ArcMatchedVideo(val article: InkShelf2PulseArticle, val match: ArcVideoMatch)

/** Reviewed historical videos are independent of the one-year Pulse archive.
 * Only link to creator-hosted originals; never scrape/download video content. */
internal object ArcBeyondPanels {
    private data class Pick(
        val id: String, val title: String, val publisher: String,
        val events: Set<String> = emptySet(), val series: Set<String> = emptySet(),
        val characters: Set<String> = emptySet(),
    ) {
        fun article() = InkShelf2PulseArticle(
            title = title, url = "https://www.youtube.com/watch?v=$id",
            publisher = publisher, publishedAt = 0,
            imageUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg", isVideo = true,
        )
    }
    private val picks = listOf(
        // Verified original creator links, independent of RSS retention.
        Pick("n8oX_BBM2s0", "Absolute Batman Full Story (UPDATED)", "Comicstorian",
            series = setOf("absolute batman", "absolute batman 2024")),
        Pick("J9ch9lGTt88", "Injustice Year One to Five - Full Story | Comicstorian", "Comicstorian",
            events = setOf("injustice gods among us", "injustice gods among us 2013"),
            series = setOf("injustice gods among us 2013", "injustice gods among us year one 2013")),
        Pick("Z6MmsB6Dxuw", "Marvel's Blood Hunt Saga - The Complete Story", "Variant Comics",
            events = setOf("blood hunt", "blood hunt 2024"), series = setOf("blood hunt", "blood hunt 2024")),
        Pick("Pn6NIMeikqk", "House of M: Scarlet Witch Eliminates All The Mutants", "Comics Explained",
            events = setOf("house of m", "house of m 2005"), series = setOf("house of m", "house of m 2005"),
            characters = setOf("scarletwitch")),
        Pick("tQ-kClO560I", "Death of The Marvel Multiverse (Secret Wars 2015 Full Story)", "Comics Explained",
            events = setOf("secret wars 2015"), series = setOf("secret wars 2015")),
        Pick("vxw00NkUugo", "Marvel's Infinity Gauntlet: Full Story", "Comics Explained",
            events = setOf("infinity gauntlet", "infinity gauntlet 1991"), series = setOf("infinity gauntlet", "infinity gauntlet 1991")),
        Pick("e16wwFHzh-E", "Green Lantern Blackest Night: Full Story", "Comics Explained",
            events = setOf("blackest night", "blackest night 2009"), series = setOf("blackest night", "blackest night 2009"),
            characters = setOf("greenlantern")),
        Pick("n6o_n1qSIzc", "The God Hulk: The Immortal Hulk Full Story", "Comics Explained",
            series = setOf("immortal hulk", "immortal hulk 2018")),
        Pick("1bmMprl6g9c", "The History Of Wolverine", "Variant Comics",
            characters = setOf("wolverine")),
        Pick("d_7f1hLIAXg", "History Of Spawn", "Variant Comics",
            characters = setOf("spawn")),
        Pick("u6djLCaSPxo", "History Of Captain America", "Variant Comics",
            characters = setOf("captainamerica")),
        Pick("4rYF8UxAkK0", "Absolute Year One | Absolute Batman #4", "Caped Joel",
            series = setOf("absolute batman 2024")),
    )
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private fun normalise(value: String) = value.lowercase(Locale.ROOT)
        .replace(punctuation, " ").trim().removePrefix("the ").removePrefix("marvel s ").removePrefix("dc s ")
    private fun contains(text: String, term: String) = term.isNotBlank() && " $term " in " $text "
    private fun editionKey(title: String): String =
        normalise(InkShelf2ComicIdentity.searchTitle(title)) +
            (InkShelf2ComicIdentity.year(title)?.let { " $it" } ?: "")
    private val issueNumber = Regex("""(?:#|\bissue\s+)\s*(\d{1,5})(?![\d.])""", RegexOption.IGNORE_CASE)
    private val namedEdition = Regex("""[\(\[]((?:19|20)\d{2})[\)\]]""")
    private val cues = listOf("comic", "comics", "history", "origin", "full story",
        "complete story", "explained", "saga", "issue", "review", "recap", "breakdown",
        "interview", "story", "omnibus", "reading order")
    private val excluded = listOf("trailer", "mcu", "movie", "film", "gameplay", "game",
        "unboxing", "haul", "speculation", "movie review", "reaction trailer")
    private val alternatePrefixes = setOf("absolute", "ultimate", "all new", "amazing", "spectacular",
        "uncanny", "immortal", "superior", "new", "midnight", "zombie", "zombies", "classic")
    private val ambiguousEvents = setOf("civil war", "secret wars")

    /** An exact edition must be evidenced, not inferred merely from upload date.
     * Issue reviews without a confirmed year are useful but labelled as such. */
    fun ranked(
        title: String, subject: ArcVideoSubject, subjectId: String?,
        feed: List<InkShelf2PulseArticle>, issues: Set<Int> = emptySet(),
        contextText: String = "", creators: List<String> = emptyList(),
        relatedTitles: List<String> = emptyList(),
        liveSearch: Boolean = false,
    ): List<ArcMatchedVideo> {
        val key = editionKey(title)
        val idKey = subjectId?.let(::normalise)
        val term = normalise(InkShelf2ComicIdentity.searchTitle(title))
        if (term.length < 4) return emptyList()
        val year = InkShelf2ComicIdentity.year(title)
            ?: if (subject == ArcVideoSubject.EVENT) listOf(1984, 1991, 2005, 2006, 2009, 2015, 2024)
                .firstOrNull { idKey?.let { id -> contains(id, it.toString()) } == true } else null
        val curated = picks.filter {
            when (subject) {
                ArcVideoSubject.CHARACTER -> subjectId in it.characters
                ArcVideoSubject.EVENT -> key in it.events || idKey in it.events
                ArcVideoSubject.SERIES -> key in it.series
            }
        }.map { ArcMatchedVideo(it.article(), ArcVideoMatch.EXACT) }.takeUnless { liveSearch }.orEmpty()
        val context = normalise(title + " " + contextText.take(8000))
        // Only named characters or explicit related series/story titles, never random synopsis words.
        val characterTerms = ArcCharacters.characters.map { normalise(it.name) }
            .filter { it.length >= 5 && it != term && contains(context, it) }.distinct()
        val storyTerms = (title.substringAfter(':', "") .takeIf { it.isNotBlank() }?.let(::listOf).orEmpty() +
            relatedTitles.map { InkShelf2ComicIdentity.searchTitle(it) })
            .map(::normalise).filter { it.length >= 5 && it != term }.distinct().take(12)
        val creatorTerms = creators.flatMap { it.split(",", ";", "&") }.map(::normalise)
            .filter { it.contains(' ') && it.length >= 6 && it !in setOf("not available", "various artists") }
        val matches = feed.asSequence()
            .filter { it.isVideo && (liveSearch || InkShelf2PulseFeed.isVideoPublisher(it.publisher)) }
            .mapNotNull { article ->
                val headline = normalise(article.title)
                if (excluded.any { contains(headline, it) }) return@mapNotNull null
                val numbers = issueNumber.findAll(article.title).mapNotNull { it.groupValues[1].toIntOrNull() }.toSet()
                val hasCue = numbers.isNotEmpty() || cues.any { contains(headline, it) }
                if (!hasCue) return@mapNotNull null
                val fullTitle = contains(headline, term)
                val longerRun = alternatePrefixes.any { contains(headline, "$it $term") }
                val sequel = term == "civil war" && (contains(headline, "civil war ii") || contains(headline, "civil war 2"))
                val explicitYears = namedEdition.findAll(article.title).mapNotNull { it.groupValues[1].toIntOrNull() }.toSet()
                val conflictingYear = year != null && explicitYears.isNotEmpty() && year !in explicitYears
                val dated = year != null && contains(headline, year.toString()) && !conflictingYear
                val correctIssue = numbers.any { it in issues }
                val creator = creatorTerms.any { contains(headline, it) }
                val interview = contains(headline, "interview")
                val wider = characterTerms.any { contains(headline, it) } || storyTerms.any { contains(headline, it) }
                val category = when {
                    fullTitle && !longerRun && !sequel && !conflictingYear &&
                        (term !in ambiguousEvents || dated) &&
                        (dated || subject == ArcVideoSubject.CHARACTER) &&
                        (numbers.isEmpty() || correctIssue || subject != ArcVideoSubject.SERIES) -> ArcVideoMatch.EXACT
                    fullTitle && !longerRun && !sequel && !conflictingYear && term !in ambiguousEvents &&
                        correctIssue -> ArcVideoMatch.ISSUE
                    fullTitle && !longerRun && !sequel && !conflictingYear && term !in ambiguousEvents &&
                        interview -> ArcVideoMatch.INTERVIEW
                    fullTitle && !longerRun && !sequel && !conflictingYear && term !in ambiguousEvents &&
                        numbers.isEmpty() -> ArcVideoMatch.STORY
                    creator && interview -> ArcVideoMatch.INTERVIEW
                    wider || fullTitle -> ArcVideoMatch.RELATED
                    else -> return@mapNotNull null
                }
                ArcMatchedVideo(article, category)
            }.toList()
        val all = (curated + matches).distinctBy { it.article.url }
            .sortedWith(compareBy<ArcMatchedVideo> { it.match.priority }
                .thenByDescending { InkShelf2PulseFeed.isVideoPublisher(it.article.publisher) }
                .thenByDescending { it.article.publishedAt })
        // Related videos are an explicit fallback, not filler in a successful exact search.
        val direct = all.filter { it.match != ArcVideoMatch.RELATED }
        return (if (direct.isNotEmpty()) direct else all).take(8)
    }

    fun related(title: String, subject: ArcVideoSubject, subjectId: String?,
                feed: List<InkShelf2PulseArticle>): List<InkShelf2PulseArticle> =
        ranked(title, subject, subjectId, feed).map { it.article }

    fun broaderTerm(title: String, contextText: String): String? {
        val subtitle = InkShelf2ComicIdentity.searchTitle(title).substringAfter(':', "").trim()
        if (subtitle.length in 5..80) return subtitle
        val text = normalise(title + " " + contextText.take(8000))
        val term = normalise(InkShelf2ComicIdentity.searchTitle(title))
        return ArcCharacters.characters.map { it.name }.firstOrNull {
            val candidate = normalise(it)
            candidate.length >= 5 && candidate != term && contains(text, candidate)
        }
    }

    fun searchQuery(title: String, subject: ArcVideoSubject, issues: Set<Int>): String {
        val latest = issues.maxOrNull()
        return when (subject) {
            ArcVideoSubject.SERIES -> "$title" + (latest?.let { " #$it" } ?: "") + " comic review"
            ArcVideoSubject.EVENT -> "$title comic story explained"
            ArcVideoSubject.CHARACTER -> "$title comic character history"
        }
    }

}

/** Shared Pulse cards and links, with optional live search kept separate from RSS. */
@Composable
internal fun ArcBeyondPanelsShelf(
    title: String,
    subject: ArcVideoSubject,
    subjectId: String? = null,
    modifier: Modifier = Modifier,
    issues: Set<Int> = emptySet(),
    contextText: String = "",
    creators: List<String> = emptyList(),
    relatedTitles: List<String> = emptyList(),
) {
    val context = LocalContext.current
    val revision by InkShelf2PulseFeed.videoRevision.collectAsState()
    var cached by remember { mutableStateOf<List<InkShelf2PulseArticle>>(emptyList()) }
    var cacheReady by remember { mutableStateOf(false) }
    var liveEnabled by remember { mutableStateOf(ArcYouTubeSearch.enabled(context)) }
    var consentOpen by remember { mutableStateOf(false) }
    LaunchedEffect(revision) {
        cached = (InkShelf2PulseFeed.cached(context) + InkShelf2PulseArchive.cached(context))
            .distinctBy { it.url }
        cacheReady = true
    }
    var videos by remember(title, subject, subjectId) { mutableStateOf<List<ArcMatchedVideo>>(emptyList()) }
    var liveVideos by remember(title, subject, subjectId) { mutableStateOf<List<ArcMatchedVideo>>(emptyList()) }
    var liveStatus by remember(title, subject, subjectId) { mutableStateOf<ArcYouTubeSearch.Status?>(null) }
    var liveLoading by remember(title, subject, subjectId) { mutableStateOf(false) }
    LaunchedEffect(title, subject, subjectId, cached, issues, contextText, creators, relatedTitles) {
        videos = withContext(Dispatchers.Default) {
            ArcBeyondPanels.ranked(title, subject, subjectId, cached, issues, contextText, creators, relatedTitles)
        }
    }
    LaunchedEffect(title, subject, subjectId, liveEnabled, cacheReady, issues, contextText, creators, relatedTitles) {
        liveVideos = emptyList()
        liveStatus = null
        liveLoading = false
        if (!liveEnabled || !cacheReady) return@LaunchedEffect
        // Do not consume quota where the existing catalogue already has ample direct coverage.
        val existing = withContext(Dispatchers.Default) {
            ArcBeyondPanels.ranked(title, subject, subjectId, cached, issues, contextText, creators, relatedTitles)
        }
        if (existing.count { it.match != ArcVideoMatch.RELATED } >= 3) return@LaunchedEffect
        liveLoading = true
        try {
            suspend fun match(result: ArcYouTubeSearch.Lookup): List<ArcMatchedVideo> =
                withContext(Dispatchers.Default) {
                    ArcBeyondPanels.ranked(title, subject, subjectId, result.videos, issues,
                        contextText, creators, relatedTitles, liveSearch = true)
                }
            val first = ArcYouTubeSearch.lookup(context, title, subject, issues, broad = false)
            liveStatus = first.status
            val exact = match(first)
            val novel = exact.filterNot { item -> existing.any { it.article.url == item.article.url } }
            liveVideos = novel
            // Only spend a second request when there is no new direct match.
            if (first.status == ArcYouTubeSearch.Status.OK &&
                novel.none { it.match != ArcVideoMatch.RELATED }) {
                val wider = ArcYouTubeSearch.lookup(context, title, subject, issues, broad = true,
                    related = ArcBeyondPanels.broaderTerm(title, contextText))
                val broader = match(wider).filterNot { item -> existing.any { it.article.url == item.article.url } }
                // Keep direct matches ahead of related suggestions; do not persist a combined index.
                val direct = broader.filter { it.match != ArcVideoMatch.RELATED }
                liveVideos = if (direct.isNotEmpty()) direct else (novel + broader)
                    .distinctBy { it.article.url }.take(8)
                if (liveVideos.isEmpty()) liveStatus = wider.status
            }
        } finally {
            liveLoading = false
        }
    }
    if (consentOpen) {
        AlertDialog(
            onDismissRequest = { consentOpen = false },
            title = { Text("Live YouTube searches") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ARC can send the public comic, event or character title and issue to its Cloudflare search service and YouTube. Your library and reading progress are not sent. Search results are cached temporarily to reduce requests. You can turn this off at any time.")
                    Text("By enabling this service, you agree to the YouTube Terms of Service.")
                    TextButton(onClick = { ArcYouTubeSearch.openPolicy(context, false) }) { Text("YouTube Terms of Service") }
                    TextButton(onClick = { ArcYouTubeSearch.openPolicy(context, true) }) { Text("Google Privacy Policy") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ArcYouTubeSearch.setEnabled(context, true)
                    liveEnabled = true
                    consentOpen = false
                }) { Text("Enable") }
            },
            dismissButton = { TextButton(onClick = { consentOpen = false }) { Text("Cancel") } },
        )
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Beyond the Panels", color = InkShelf2Colors.Text,
            fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("Watch the story or explore its history. Videos may contain spoilers.",
            color = InkShelf2Colors.Muted, fontSize = 12.sp)
        if (videos.isEmpty()) {
            Text("No matching videos in the cached catalogue yet.",
                color = InkShelf2Colors.Muted, fontSize = 12.sp)
        } else ArcVideoRow(videos)
        if (liveEnabled) {
            val additional = liveVideos.filterNot { item -> videos.any { it.article.url == item.article.url } }
            if (additional.isNotEmpty()) {
                Text("YouTube search results", color = InkShelf2Colors.Text,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                ArcVideoRow(additional)
            } else if (liveLoading) {
                Text("Finding more videos on YouTube…", color = InkShelf2Colors.Muted, fontSize = 12.sp)
            } else {
                val message = when (liveStatus) {
                    ArcYouTubeSearch.Status.NOT_READY -> "Live search is not connected yet."
                    ArcYouTubeSearch.Status.WAITING_WIFI -> "Live search paused by Data Saver."
                    ArcYouTubeSearch.Status.RATE_LIMITED -> "YouTube search limit reached. Try again later."
                    ArcYouTubeSearch.Status.FAILED -> "Live search temporarily unavailable."
                    ArcYouTubeSearch.Status.OK -> "No additional matching videos found."
                    null -> null
                }
                if (message != null) Text(message, color = InkShelf2Colors.Muted, fontSize = 12.sp)
            }
        }
        TextButton(onClick = {
            if (liveEnabled) {
                ArcYouTubeSearch.setEnabled(context, false)
                liveEnabled = false
            } else consentOpen = true
        }) {
            Text(if (liveEnabled) "Turn off live YouTube searches" else "Enable live YouTube searches",
                color = InkShelf2Colors.AccentLight, fontSize = 12.sp)
        }
        TextButton(onClick = {
            InkShelf2PulseFeed.openVideoSearch(context, ArcBeyondPanels.searchQuery(title, subject, issues))
        }) {
            Text("Search YouTube for more", color = InkShelf2Colors.AccentLight, fontSize = 13.sp)
        }
        Text("Opens in YouTube · captions where available",
            color = InkShelf2Colors.Muted, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ArcVideoRow(videos: List<ArcMatchedVideo>) {
    val context = LocalContext.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(videos, key = { it.article.url }) { result ->
                val video = result.article
                Column(
                    modifier = Modifier.width(208.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(InkShelf2Colors.SurfaceRaised)
                        .border(1.dp, InkShelf2Colors.Border, RoundedCornerShape(14.dp))
                        .clickable { InkShelf2PulseFeed.openArticle(context, video.url) }
                        .padding(9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    InkShelf2PulseArtwork(video, height = 107)
                    Text(result.match.label, color = InkShelf2Colors.AccentLight,
                        fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text(video.title, color = InkShelf2Colors.Text, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 3,
                        overflow = TextOverflow.Ellipsis)
                    Text(video.publisher, color = InkShelf2Colors.AccentLight,
                        fontSize = 11.sp, maxLines = 1)
                }
            }
        }
}
