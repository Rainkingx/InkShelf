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
    )
    private val publishers = setOf("Variant Comics", "Comics Explained")
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private fun normalise(value: String) = value.lowercase(Locale.ROOT)
        .replace(punctuation, " ").trim().removePrefix("the ").removePrefix("marvel s ").removePrefix("dc s ")
    private val yearSuffix = Regex("""\s*\((19\d{2}|20\d{2})(?:\s*[-–—][^)]*)?\)\s*$""")
    private fun editionKey(title: String): String {
        val year = yearSuffix.find(title)?.groupValues?.get(1)
        return normalise(title.replace(yearSuffix, "")) + (year?.let { " $it" } ?: "")
    }

    fun related(title: String, subject: ArcVideoSubject, subjectId: String?,
                feed: List<InkShelf2PulseArticle>): List<InkShelf2PulseArticle> {
        val key = editionKey(title)
        val idKey = subjectId?.let(::normalise)
        val curated = picks.filter {
            when (subject) {
                ArcVideoSubject.CHARACTER -> subjectId in it.characters
                ArcVideoSubject.EVENT -> key in it.events || idKey in it.events
                ArcVideoSubject.SERIES -> key in it.series
            }
        }.map { it.article() }
        val recent = feed.filter { it.isVideo && it.publisher in publishers }
            .filter { article ->
                val headline = " " + normalise(article.title) + " "
                val term = InkShelf2PulseMatcher.searchTerm(title)?.let(::normalise) ?: return@filter false
                if (term.length < 4 || " $term " !in headline) return@filter false
                // Avoid confusing original and sequel events or separate Secret Wars editions.
                if (term == "civil war" && (" civil war ii " in headline || " civil war 2 " in headline)) return@filter false
                if (term == "secret wars") {
                    val year = yearSuffix.find(title)?.groupValues?.get(1)
                        ?: listOf("1984", "2015").firstOrNull { it in key || idKey?.contains(it) == true }
                    if (year == null || " $year " !in headline) return@filter false
                }
                // A character biography or comic recap, rather than a movie/game-only result.
                val comicCue = listOf(" comic ", " comics ", " history ", " origin ", " full story ",
                    " complete story ", " explained ", " saga ", " issue ", " review ", " recap ")
                    .any { it in headline } || Regex("""#\s*\d+""").containsMatchIn(article.title)
                val otherMedium = listOf(" trailer ", " mcu ", " movie ", " film ", " gameplay ", " game ")
                    .any { it in headline }
                comicCue && !otherMedium
            }.sortedByDescending { it.publishedAt }
        return (curated + recent).distinctBy { it.url }.take(8)
    }
}

/** Shared Pulse cards and links; only the visible shelf loads thumbnails.
 * No new feed requests or video playback service. */
@Composable
internal fun ArcBeyondPanelsShelf(
    title: String,
    subject: ArcVideoSubject,
    subjectId: String? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val revision by InkShelf2PulseFeed.videoRevision.collectAsState()
    var cached by remember { mutableStateOf<List<InkShelf2PulseArticle>>(emptyList()) }
    LaunchedEffect(revision) {
        cached = (InkShelf2PulseFeed.cached(context) + InkShelf2PulseArchive.cached(context))
            .distinctBy { it.url }
    }
    val videos = remember(title, subject, subjectId, cached) {
        ArcBeyondPanels.related(title, subject, subjectId, cached)
    }
    if (videos.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Beyond the Panels", color = InkShelf2Colors.Text,
            fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text("Watch the story or explore its history. Videos may contain spoilers.",
            color = InkShelf2Colors.Muted, fontSize = 12.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(videos, key = { it.url }) { video ->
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
                    Text(video.title, color = InkShelf2Colors.Text, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 3,
                        overflow = TextOverflow.Ellipsis)
                    Text(video.publisher, color = InkShelf2Colors.AccentLight,
                        fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        Text("Opens in YouTube · captions where available",
            color = InkShelf2Colors.Muted, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
    }
}
