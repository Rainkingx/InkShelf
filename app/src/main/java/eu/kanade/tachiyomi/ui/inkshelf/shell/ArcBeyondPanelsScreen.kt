package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class VideoShelf(val label: String, val filter: String) {
    PICKS("Picks for You", "For You"),
    STORIES("Story Breakdowns", "Stories"),
    REVIEWS("Reviews & Recommendations", "Reviews"),
    CREATORS("Behind the Panels", "Creators"),
    LATEST("Latest Videos", "Latest"),
}

private data class VideoCard(val video: InkShelf2PulseArticle, val reason: String? = null)

private fun classifyVideo(title: String): VideoShelf? {
    val words = title.lowercase(Locale.ROOT)
    if (listOf("interview", "behind the scenes", "creator interview", "how to draw", "artist spotlight", "writer spotlight", "in conversation").any { it in words }) return VideoShelf.CREATORS
    if (listOf("trailer", "movie review", "gameplay", "unboxing", "reaction").any { it in words }) return null
    if (listOf("review", "recommend", "what to read", "must read", "best comics", "comic picks", "top comics").any { it in words } ||
        Regex("""(?:#|\bissue\s+)\s*\d+""").containsMatchIn(words)) return VideoShelf.REVIEWS
    if (listOf("full story", "complete story", "explained", "history of", "origin of", "recap", "breakdown", "saga").any { it in words }) return VideoShelf.STORIES
    return null
}

@Composable
internal fun ArcBeyondPanelsScreen(
    padding: PaddingValues,
    libraryTitles: List<String>,
    liveFeed: List<InkShelf2PulseArticle>,
    loading: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val revision by InkShelf2PulseFeed.videoRevision.collectAsState()
    var archived by remember { mutableStateOf<List<InkShelf2PulseArticle>>(emptyList()) }
    var historical by remember { mutableStateOf<List<InkShelf2PulseArticle>>(emptyList()) }
    var archiveReady by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(revision) {
        archived = InkShelf2PulseArchive.cached(context).filter { it.isVideo }
        archiveReady = true
    }
    LaunchedEffect(Unit) {
        // Honour the existing historical catalogue opt-in and shared memory cache.
        if (ArcYouTubeCatalogue.enabled(context)) historical = ArcYouTubeCatalogue.load(context).videos
    }
    val videos = remember(liveFeed, archived, historical) {
        (liveFeed + archived + ArcBeyondPanels.featuredVideos() + historical)
            .filter { it.isVideo && InkShelf2PulseFeed.isApprovedArticleLink(it.url) }
            .distinctBy { it.url }
            .sortedByDescending { it.publishedAt }
    }
    var personal by remember { mutableStateOf<List<VideoCard>>(emptyList()) }
    LaunchedEffect(videos, libraryTitles) {
        personal = withContext(Dispatchers.Default) {
            libraryTitles.distinct().take(16).flatMap { title ->
                ArcBeyondPanels.ranked(title, ArcVideoSubject.SERIES, null, videos)
                    .filter { it.match != ArcVideoMatch.RELATED }
                    .take(3).map { VideoCard(it.article, "From your library · " + title) }
            }.distinctBy { it.video.url }.take(24)
        }
    }
    val featured = remember(videos) {
        val stories = videos.filter { classifyVideo(it.title) == VideoShelf.STORIES }
        stories.firstOrNull { it.imageUrl != null } ?: videos.firstOrNull { it.imageUrl != null } ?: videos.firstOrNull()
    }
    val shelves = remember(videos, personal, featured) {
        val remaining = videos.filterNot { it.url == featured?.url }
        mapOf(
            VideoShelf.PICKS to personal,
            VideoShelf.STORIES to remaining.filter { classifyVideo(it.title) == VideoShelf.STORIES }.map { VideoCard(it) },
            VideoShelf.REVIEWS to remaining.filter { classifyVideo(it.title) == VideoShelf.REVIEWS }.map { VideoCard(it) },
            VideoShelf.CREATORS to remaining.filter { classifyVideo(it.title) == VideoShelf.CREATORS }.map { VideoCard(it) },
            VideoShelf.LATEST to videos.filter { it.publishedAt > 0L }.map { VideoCard(it) },
        )
    }
    val open: (InkShelf2PulseArticle) -> Unit = { InkShelf2PulseFeed.openArticle(context, it.url) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "video-heading") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, arcUiLabel("Back"), tint = InkShelf2Colors.Text)
                    }
                }
                Text("Beyond the Panel", color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold, fontSize = 28.sp)
                Text("Watch the story or explore its history. Videos may contain spoilers.", color = InkShelf2Colors.Muted, fontSize = 13.sp)
            }
        }
        featured?.let { video ->
            item(key = "featured-video") {
                val shape = RoundedCornerShape(18.dp)
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .clip(shape).background(InkShelf2Colors.SurfaceRaised)
                    .border(1.dp, InkShelf2Colors.AccentLight.copy(alpha = 0.55f), shape)
                    .clickable { open(video) }.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box {
                        InkShelf2PulseArtwork(video, height = 200)
                        Text("FEATURED VIDEO", modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                            .clip(RoundedCornerShape(6.dp)).background(InkShelf2Colors.Background).padding(7.dp),
                            color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                    }
                    Text(video.title, color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold,
                        fontSize = 22.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(video.publisher, color = InkShelf2Colors.Muted, fontSize = 12.sp)
                    InkShelf2ActionButton(label = "Watch now", onClick = { open(video) },
                        leadingIcon = Icons.Filled.PlayArrow, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        item(key = "video-filters") {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(listOf("" to "All") + VideoShelf.entries.map { it.name to it.filter }, key = { it.first }) { (id, label) ->
                    val active = selected == id
                    val shape = RoundedCornerShape(22.dp)
                    Text(label, modifier = Modifier.clip(shape)
                        .background(if (active) InkShelf2Colors.AccentLight.copy(alpha = 0.18f) else InkShelf2Colors.SurfaceRaised)
                        .border(1.dp, if (active) InkShelf2Colors.AccentLight else InkShelf2Colors.Border, shape)
                        .clickable { selected = id; expanded = "" }.padding(horizontal = 13.dp, vertical = 9.dp),
                        color = if (active) InkShelf2Colors.AccentLight else InkShelf2Colors.Text, fontSize = 12.sp)
                }
            }
        }
        VideoShelf.entries.filter { selected.isEmpty() || selected == it.name }.forEach { shelf ->
            val cards = shelves[shelf].orEmpty()
            if (cards.isNotEmpty() || selected == shelf.name || shelf == VideoShelf.PICKS) {
                item(key = "video-shelf-" + shelf.name) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(shelf.label, Modifier.weight(1f), color = InkShelf2Colors.Text, fontSize = 19.sp,
                                fontWeight = FontWeight.Bold)
                            if (cards.size > 8) TextButton(onClick = { expanded = if (expanded == shelf.name) "" else shelf.name }) {
                                Text(if (expanded == shelf.name) "Show less" else "See all", color = InkShelf2Colors.AccentLight, fontSize = 12.sp)
                            }
                        }
                        if (cards.isEmpty()) {
                            Text(when {
                                loading || !archiveReady -> "Finding videos…"
                                shelf == VideoShelf.PICKS && libraryTitles.isEmpty() -> "Add comics to your library to discover personal video picks."
                                shelf == VideoShelf.PICKS -> "No matching library videos yet."
                                else -> "No matching videos in this category yet."
                            }, Modifier.padding(horizontal = 16.dp), color = InkShelf2Colors.Muted, fontSize = 12.sp)
                        } else if (expanded == shelf.name) {
                            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                cards.take(60).chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { card -> ArcHubVideoCard(card, Modifier.weight(1f), open) }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        } else {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                                items(cards.take(8), key = { it.video.url }) { card ->
                                    ArcHubVideoCard(card, Modifier.width(182.dp), open)
                                }
                            }
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun ArcHubVideoCard(card: VideoCard, modifier: Modifier, onOpen: (InkShelf2PulseArticle) -> Unit) {
    Column(modifier.clip(RoundedCornerShape(9.dp)).clickable { onOpen(card.video) },
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        InkShelf2PulseArtwork(card.video, height = 105)
        Text(card.video.title, color = InkShelf2Colors.Text, fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
        Text(card.video.publisher, color = InkShelf2Colors.Muted, fontSize = 11.sp)
        card.reason?.let { Text(it, color = InkShelf2Colors.AccentLight, fontSize = 10.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

/** Home previews are original YouTube watch links only. Validate both candidate
 * and final ranked output without relying on Android Uri in pure unit tests. */
internal fun arcHomeVideoApproved(video: InkShelf2PulseArticle): Boolean {
    if (!video.isVideo) return false
    return runCatching {
        val uri = java.net.URI(video.url)
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val ids = uri.rawQuery.orEmpty().split('&')
            .filter { it.startsWith("v=") }.map { it.removePrefix("v=") }
        uri.scheme.equals("https", ignoreCase = true) &&
            uri.rawUserInfo == null && (uri.port == -1 || uri.port == 443) &&
            host in setOf("youtube.com", "www.youtube.com") && uri.path == "/watch" &&
            ids.size == 1 && ids.single().matches(Regex("[A-Za-z0-9_-]{11}"))
    }.getOrDefault(false)
}

/** Small Home preview reuses existing approved videos; never fetches a separate catalogue. */
internal fun arcHomeVideoPicks(
    libraryTitles: List<String>,
    feed: List<InkShelf2PulseArticle>,
): List<InkShelf2PulseArticle> {
    val videos = (feed + ArcBeyondPanels.featuredVideos())
        .filter(::arcHomeVideoApproved)
        .distinctBy { it.url }.sortedByDescending { it.publishedAt }
    val personal = libraryTitles.distinct().take(12).flatMap { title ->
        ArcBeyondPanels.ranked(title, ArcVideoSubject.SERIES, null, videos)
            .filter { it.match != ArcVideoMatch.RELATED && arcHomeVideoApproved(it.article) }.take(2).map { it.article }
    }
    val editorial = videos.filter { classifyVideo(it.title) != null }
    return (personal + editorial).filter(::arcHomeVideoApproved).distinctBy { it.url }.take(6)
}

@Composable
internal fun ArcBeyondPanelsHomePreview(
    libraryTitles: List<String>,
    liveFeed: List<InkShelf2PulseArticle>,
    onSeeAll: () -> Unit,
) {
    val context = LocalContext.current
    val revision by InkShelf2PulseFeed.videoRevision.collectAsState()
    var archived by remember { mutableStateOf<List<InkShelf2PulseArticle>>(emptyList()) }
    var picks by remember { mutableStateOf<List<InkShelf2PulseArticle>>(emptyList()) }
    LaunchedEffect(revision) {
        archived = InkShelf2PulseArchive.cached(context).filter { it.isVideo }
    }
    LaunchedEffect(liveFeed, archived, libraryTitles) {
        picks = withContext(Dispatchers.Default) { arcHomeVideoPicks(libraryTitles, liveFeed + archived) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InkShelf2SectionHeading("Beyond the Panel", onClick = onSeeAll, showSeeAll = true)
        if (picks.isEmpty()) {
            TextButton(onClick = onSeeAll, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(arcUiLabel("Beyond the Panel"), color = InkShelf2Colors.AccentLight)
            }
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(picks, key = { it.url }) { video ->
                    ArcHubVideoCard(VideoCard(video), Modifier.width(182.dp)) {
                        InkShelf2PulseFeed.openArticle(context, it.url)
                    }
                }
            }
        }
    }
}
