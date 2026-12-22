package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// Exact editions chosen for the Christmas editorial list. Keep these independent of source
// search results and the metadata API; the source and cached-art fallbacks still apply.
private val christmasSpotlightCovers = mapOf(
    "dc-noel" to "https://static.dc.com/dc/files/default_images/20181_900x1350.jpg",
    "dc-adventures" to "https://imgix-media.wbdndc.net/ingest/book/preview/8fae7089-8fa6-44bf-9c5b-d07fa576faf3/d3090c7b-bae5-4461-8d19-a0733493f24d/0.jpg?w=480",
    "marvel-holiday" to "https://momandpopculture.com/cdn/shop/files/IMG_31882.heic?v=1696389306&width=420&format=pjpg",
    "marvel-spidey" to "https://momandpopculture.com/cdn/shop/files/IMG_71372.heic?v=1700345073&width=420&format=pjpg",
    "marvel-loki" to "https://atomicbooks.com/cdn/shop/files/allilokiholispec.jpg?v=1734491165&width=420",
)

/**
 * Event landing page, completely separate from extension comic details.
 * Search uses BatCave when enabled; each series is a real source Manga.
 * No synthetic book, chapter, or library entry is ever created here.
 */
@Composable
internal fun InkShelf2SpotlightEventScreen(
    event: InkShelf2Spotlight.Event,
    sources: List<CatalogueSource>,
    padding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (Manga) -> Unit,
    additionalComics: List<Manga>? = null,
    additionalPager: InkShelf2CuratedPager? = null,
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember { InkShelf2SourcesEngine() }
    val preferred = InkShelf2Spotlight.preferredSource(sources)
    val sourceIds = sources.map { it.id }
    var tryOtherSources by remember(event.id) { mutableStateOf(false) }
    var lookingUp by remember(event.id) { mutableStateOf(true) }
    var relatedFeed by remember(event.id) { mutableStateOf<List<InkShelf2PulseArticle>>(emptyList()) }
    val matches = remember(event.id) { mutableStateMapOf<String, InkShelf2Spotlight.Match>() }
    val artwork = remember(event.id) { mutableStateMapOf<String, String>() }

    LaunchedEffect(event.id, event.series, preferred?.id, sourceIds, tryOtherSources) {
        matches.clear()
        if (preferred == null) {
            lookingUp = false
            return@LaunchedEffect
        }
        lookingUp = true
        // Limit concurrent requests so a single extension is not overwhelmed.
        val limit = Semaphore(2)
        try {
            supervisorScope {
                event.series.map { series ->
                    async {
                        limit.withPermit {
                            var match: InkShelf2Spotlight.Match? = null
                            // Read-only searches: alternative titles are checked only
                            // when the preferred source has no valid edition.
                            for (term in series.searchTerms) {
                                val result = engine.searchAcross(listOf(preferred), term)
                                match = InkShelf2Spotlight.bestMatch(series, result.results)
                                if (match != null) break
                            }
                            if (match == null && tryOtherSources) {
                                for (term in series.searchTerms) {
                                    val other = engine.searchAcross(
                                        sources.filterNot { it.id == preferred.id }, term,
                                    )
                                    match = InkShelf2Spotlight.bestMatch(series, other.results)
                                    if (match != null) break
                                }
                            }
                            if (match != null) matches[series.id] = match
                        }
                    }
                }.awaitAll()
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Partial source results remain visible. Reading never depends on this page.
        } finally {
            lookingUp = false
        }
    }

    LaunchedEffect(event.id, event.series) {
        artwork.clear()
        supervisorScope {
            val limiter = Semaphore(2)
            event.series.map { series ->
                async {
                    limiter.withPermit {
                        val titles = (listOf(InkShelf2Spotlight.metronTitle(series)) +
                            series.aliases.map { "$it (${series.year})" }).distinct()
                        for (title in titles) {
                            val cover = InkShelf2HeroArtwork.findCover(context, title)
                            if (cover != null) {
                                artwork[series.id] = cover
                                break
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    LaunchedEffect(event.id) {
        val old = InkShelf2PulseFeed.cached(context) + InkShelf2PulseArchive.cached(context)
        relatedFeed = old.distinctBy { it.url }
        try {
            relatedFeed = (InkShelf2PulseFeed.refresh(context) +
                InkShelf2PulseArchive.cached(context)).distinctBy { it.url }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Show the cached news if a publisher feed is temporarily unavailable.
        }
    }

    val related = InkShelf2Spotlight.related(event, relatedFeed.filterNot { it.isVideo })
    val themeCollection = event.id.startsWith("theme-")
    val fromCollection = additionalComics != null
    val extra = ArcThemeSpotlights.moreComics(event, additionalComics.orEmpty() + additionalPager?.comics.orEmpty())
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding(),
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "event-title") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, "Back to Discover",
                            tint = InkShelf2Colors.Text)
                    }
                    Text(if (fromCollection) "DISCOVER / COLLECTIONS" else "DISCOVER / SPOTLIGHT", color = InkShelf2Colors.AccentLight,
                        fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
                val lead = event.leadSeries
                val bannerCandidates = listOfNotNull<Any>(
                    event.artworkUrl, lead.artworkUrl, artwork[lead.id],
                    matches[lead.id]?.manga?.takeIf { !it.thumbnail_url.isNullOrBlank() },
                ).distinct()
                var failedBanners by remember(event.id, bannerCandidates) { mutableStateOf(emptySet<Any>()) }
                val bannerArt = bannerCandidates.firstOrNull { it !in failedBanners }
                Box(
                    modifier = Modifier.fillMaxWidth().height(224.dp)
                        .arcHeroEntrance(event.id)
                        .clip(RoundedCornerShape(17.dp))
                        .background(InkShelf2Colors.SurfaceRaised),
                ) {
                    if (bannerArt != null) {
                        AsyncImage(
                            model = bannerArt,
                            contentDescription = null,
                            modifier = Modifier.align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .fillMaxWidth(if (event.id == "dc-absolute") 0.88f else 0.66f),
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterEnd,
                            onError = { failedBanners = failedBanners + bannerArt },
                        )
                    }
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(listOf(
                                InkShelf2Colors.Background.copy(alpha = 0.97f),
                                InkShelf2Colors.Background.copy(alpha = 0.86f),
                                InkShelf2Colors.Background.copy(alpha = 0.12f),
                            )),
                        ),
                    )
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart).padding(18.dp)
                            .fillMaxWidth(0.85f),
                    ) {
                        Text(event.label, color = InkShelf2Colors.AccentLight,
                            fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(event.title, color = InkShelf2Colors.Text,
                            fontWeight = FontWeight.Black, fontSize = 27.sp,
                            lineHeight = 29.sp, maxLines = 3)
                        Spacer(Modifier.height(8.dp))
                        Text(if (event.id == "doom-essential")
                            event.series.size.toString() + " ESSENTIAL READS · IN ORDER"
                            else if (event.id == "comic-christmas") event.series.size.toString() + " FESTIVE READS"
                            else if (event.id.startsWith("creator-") || themeCollection) event.series.size.toString() + " READING PICKS"
                            else event.series.size.toString() + " CONNECTED SERIES",
                            color = InkShelf2Colors.Text.copy(alpha = 0.9f), fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(event.summary, color = InkShelf2Colors.Text, fontSize = 14.sp,
                    lineHeight = 21.sp)
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(event.officialUrl)))
                    }
                }) {
                    Text(if (event.id == "comic-christmas") "Featured comic · official publisher page"
                        else if (event.id.startsWith("creator-")) "About the creator · publisher reference"
                        else if (themeCollection) "Featured reading · publisher reference"
                        else "Official " + event.publisher + " event page",
                        color = InkShelf2Colors.AccentLight)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Outlined.OpenInNew, null,
                        tint = InkShelf2Colors.AccentLight, modifier = Modifier.size(15.dp))
                }
            }
        }

        item(key = "series-intro") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(if (event.id == "doom-essential") "Essential reading order"
                    else if (event.id == "comic-christmas") "Christmas reading collection"
                    else if (event.id.startsWith("creator-")) "Essential reading"
                    else if (themeCollection) "Explore the collection"
                    else "Explore the series", color = InkShelf2Colors.Text,
                    fontWeight = FontWeight.Bold, fontSize = 22.sp)
                if (event.id == "doom-essential") {
                    Spacer(Modifier.height(7.dp))
                    Text("Read from top to bottom. Open each title to find the listed issues. The order is a curated starter route, not a confirmed film adaptation.",
                        color = InkShelf2Colors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        preferred == null -> "No enabled comic extension. Enable BatCave or another source in Menu."
                        lookingUp -> "Checking " + preferred.name + " for the correct editions…"
                        tryOtherSources -> "BatCave first, then other enabled sources for missing series."
                        else -> "Using " + preferred.name + " · No duplicate source editions."
                    },
                    color = InkShelf2Colors.Muted, fontSize = 12.sp,
                )
            }
        }

        items(event.series, key = { it.id }) { series ->
            val christmasCollection = event.id == "comic-christmas"
            val readingNumber = event.series.indexOfFirst { it.id == series.id } + 1
            val group = series.group
            if (group != null && (readingNumber == 1 || event.series[readingNumber - 2].group != group)) {
                Text(if (group == "Indie") "Independent comics" else group,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
            val resolved = matches[series.id]
            val coverCandidates = listOfNotNull<Any>(
                series.artworkUrl,
                christmasSpotlightCovers[series.id].takeIf { christmasCollection },
                artwork[series.id],
                // The registered Manga fetcher uses the real source's client, headers and cover cache.
                resolved?.manga?.takeIf { !it.thumbnail_url.isNullOrBlank() },
            ).distinct()
            var failedCovers by remember(series, coverCandidates) { mutableStateOf(emptySet<Any>()) }
            val coverModel = coverCandidates.firstOrNull { it !in failedCovers }
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(InkShelf2Colors.SurfaceRaised.copy(alpha = 0.82f))
                    .border(1.dp, InkShelf2Colors.Border, RoundedCornerShape(15.dp))
                    .clickable(enabled = resolved != null) { resolved?.let { onOpen(it.manga) } }
                    .padding(13.dp),
            ) {
                if (event.id == "doom-essential") {
                    Text("READ " + readingNumber + " OF " + event.series.size,
                        color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.Bold,
                        fontSize = 10.sp)
                    Spacer(Modifier.height(5.dp))
                }
                Text(series.displayTitle ?: if (christmasCollection) series.title else series.title + " (" + series.year + ")",
                    color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold,
                    fontSize = 16.sp)
                if (!series.issues.isNullOrBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text("Essential issues: " + series.issues,
                        color = InkShelf2Colors.AccentLight,
                        fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.width(100.dp).height(143.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(InkShelf2Colors.Background)) {
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Outlined.AutoStories, null,
                                tint = InkShelf2Colors.AccentLight,
                                modifier = Modifier.size(26.dp))
                            Spacer(Modifier.height(6.dp))
                            Text("Cover unavailable", color = InkShelf2Colors.Muted,
                                fontSize = 10.sp, maxLines = 2)
                        }
                        if (coverModel != null) {
                            AsyncImage(model = coverModel,
                                contentDescription = "Cover for " + series.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                onError = { failedCovers = failedCovers + coverModel })
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(series.tagline, color = InkShelf2Colors.Text,
                            fontSize = 12.sp, lineHeight = 17.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            when {
                                resolved != null && christmasCollection -> "Open comic · " + resolved.sourceName
                                resolved?.edition == InkShelf2Spotlight.Edition.VERIFIED ->
                                    "MATCHED · " + resolved.sourceName
                                resolved?.edition == InkShelf2Spotlight.Edition.CHECK_YEAR ->
                                    "CHECK PUBLICATION YEAR · " + resolved.sourceName
                                lookingUp -> "Finding series…"
                                else -> "Not found on selected source"
                            },
                            color = if (resolved != null) InkShelf2Colors.AccentLight
                                else InkShelf2Colors.Muted,
                            fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                        )
                        Spacer(Modifier.height(5.dp))
                        if (resolved != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!christmasCollection && resolved.edition != InkShelf2Spotlight.Edition.VERIFIED) {
                                    Text("REVIEW EDITION", color = InkShelf2Colors.AccentLight,
                                        fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                                Spacer(Modifier.weight(1f))
                                Icon(Icons.Outlined.ChevronRight,
                                    contentDescription = if (christmasCollection || resolved.edition == InkShelf2Spotlight.Edition.VERIFIED)
                                        "Open series" else "Review edition",
                                    tint = InkShelf2Colors.AccentLight,
                                    modifier = Modifier.size(24.dp))
                            }
                        } else if (lookingUp) {
                            InkShelf2LoadingIndicator(
                                modifier = Modifier.size(16.dp),
                                color = InkShelf2Colors.AccentLight, strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }

        if (!lookingUp && !tryOtherSources && sources.size > 1 &&
            event.series.any { matches[it.id] == null }) {
            item(key = "source-fallback") {
                TextButton(
                    onClick = { tryOtherSources = true },
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Text("Try other enabled sources for missing series",
                        color = InkShelf2Colors.AccentLight)
                }
            }
        }

        // Keep the collection’s original source-backed entries and its optional
        // additional search terms, after the exact spotlight picks.
        if (fromCollection && (extra.isNotEmpty() || additionalPager?.hasMore == true)) {
            item(key = "more-theme-comics") {
                InkShelf2SectionHeading("More from your sources", showSeeAll = false, onClick = null)
                if (extra.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    ArcComicCoverShelf(wideCoverWidth = 105.dp) { coverWidth ->
                        items(extra, key = { "${it.source}:${it.url}" }) { comic ->
                            ComicCoverCard(comic, onClick = { onOpen(comic) }, width = coverWidth, libraryShape = true)
                        }
                    }
                }
                if (additionalPager != null && additionalPager.hasMore) {
                    TextButton(onClick = { scope.launch {
                        additionalPager.loadNext(extra + matches.values.map { it.manga })
                    } }, enabled = !additionalPager.loading, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text(if (additionalPager.loading) "Checking sources…" else if (additionalPager.failed) "Retry" else "Find more comics", color = InkShelf2Colors.AccentLight)
                    }
                }
            }
        }

        if (!themeCollection) {
            item(key = "spotlight-beyond-panels") {
                ArcBeyondPanelsShelf(event.title, ArcVideoSubject.EVENT,
                    subjectId = event.id, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
        if (!themeCollection || related.isNotEmpty()) item(key = "pulse-title") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text("In The Pulse", color = InkShelf2Colors.Text,
                    fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Spacer(Modifier.height(4.dp))
                Text(if (themeCollection) "Related news and previews" else "News and previews about this universe",
                    color = InkShelf2Colors.Muted, fontSize = 12.sp)
            }
        }

        if (related.isNotEmpty()) {
            item(key = "pulse-news") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(related, key = { it.url }) { article ->
                        Column(
                            modifier = Modifier.width(210.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(InkShelf2Colors.SurfaceRaised)
                                .clickable {
                                    InkShelf2PulseFeed.openArticle(context, article.url)
                                }.padding(12.dp),
                        ) {
                            if (!article.imageUrl.isNullOrBlank()) {
                                AsyncImage(model = article.imageUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(105.dp)
                                        .clip(RoundedCornerShape(8.dp)))
                                Spacer(Modifier.height(9.dp))
                            }
                            Text(article.publisher.uppercase(),
                                color = InkShelf2Colors.AccentLight, fontSize = 10.sp,
                                fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(5.dp))
                            Text(article.title, color = InkShelf2Colors.Text,
                                fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } else if (!themeCollection) {
            item(key = "pulse-empty") {
                Text("No matching Pulse headlines yet. See the official event page for announcements.",
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = InkShelf2Colors.Muted, fontSize = 12.sp)
            }
        }
    }
}
