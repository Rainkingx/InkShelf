package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

internal data class InkShelf2FeaturedGuide(val label: String, val guide: InkShelf2Guide)

/**
 * Match known crossovers to genuine Metron community reading lists.
 * No invented reading lists or image URLs are used. Ambiguous suffixes
 * (e.g. Civil War II) cannot masquerade as a requested featured event.
 */
internal object InkShelf2FeaturedGuides {
    private data class Event(val title: String, val publisher: String)
    private val favourites = listOf(
        Event("Civil War", "marvel"),
        Event("Secret Wars", "marvel"),
        Event("Absolute Power", "dc"),
        Event("Knightfall", "dc"),
        Event("Crisis on Infinite Earths", "dc"),
    )
    private fun find(event: Event, candidates: List<InkShelf2Guide>): InkShelf2Guide? =
        candidates.asSequence()
            .filter { it.publisher.isBlank() || it.publisher.equals(event.publisher, true) }
            // The catalogue knows Secret Wars (1984) and (2015) are
            // different events. Never feature an undated/ambiguous version.
            .filter { InkShelf2GuideFocus.identify(it)?.title == event.title }
            .sortedByDescending { it.rating }
            .firstOrNull()

    fun match(candidates: List<InkShelf2Guide>): List<InkShelf2FeaturedGuide> =
        favourites.mapNotNull { event ->
            find(event, candidates)?.let { InkShelf2FeaturedGuide(event.title, it) }
        }.distinctBy { it.guide.id }

    suspend fun load(
        context: Context,
        catalogue: List<InkShelf2Guide>,
        onUpdate: (List<InkShelf2FeaturedGuide>) -> Unit,
    ) {
        val found = catalogue.toMutableList()
        var featured = match(found)
        if (featured.isNotEmpty()) onUpdate(featured)

        // The initial catalogue is only one page from each publisher.
        // Search for missing events individually, using the existing
        // authenticated, rate-limited and cached Metron search function.
        for (event in favourites) {
            if (featured.any { it.label == event.title }) continue
            val fetched = try {
                InkShelf2GuidesData.search(context, event.title, event.publisher)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                emptyList()
            }
            if (fetched.isNotEmpty()) {
                found.addAll(fetched)
                featured = match(found)
                if (featured.isNotEmpty()) onUpdate(featured)
            }
        }

        // Fill remaining hero slots only with curated modern or landmark
        // events, never unrelated older lists from a generic API page.
        if (featured.size < favourites.size) {
            val exclude = featured.map { it.guide.id }.toSet()
            val extras = InkShelf2GuideFocus.choose(found)
                .filterNot { it.id in exclude }
                .take(favourites.size - featured.size)
                .map { InkShelf2FeaturedGuide(it.name, it) }
            featured = featured + extras
        }
        onUpdate(featured)
    }
}

/** Swipable, auto-advancing event cards with a manual pager indicator. */
@Composable
internal fun InkShelf2FeaturedGuidesHero(
    featured: List<InkShelf2FeaturedGuide>,
    started: Set<Int>,
    onOpenGuide: (InkShelf2Guide) -> Unit,
) {
    if (featured.isEmpty()) return
    val pager = rememberPagerState(pageCount = { featured.size })
    val scope = rememberCoroutineScope()

    LaunchedEffect(featured.map { it.guide.id }) {
        if (featured.size > 1) {
            while (true) {
                delay(6_500)
                if (!pager.isScrollInProgress) {
                    pager.animateScrollToPage((pager.currentPage + 1) % featured.size)
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
        HorizontalPager(
            state = pager,
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth().arcHeroEntrance(),
        ) { index ->
            val item = featured[index]
            InkShelf2FeaturedGuideSlide(
                item = item,
                isStarted = item.guide.id in started,
                onOpen = { onOpenGuide(item.guide) },
            )
        }
        InkShelf2SpotlightIndicators(
            count = featured.size,
            selectedIndex = pager.currentPage,
            onSelected = { index -> scope.launch { pager.animateScrollToPage(index) } },
        )
    }
}

@Composable
private fun InkShelf2FeaturedGuideSlide(
    item: InkShelf2FeaturedGuide,
    isStarted: Boolean,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    var cover by remember(item.guide.id, item.guide.imageUrl) { mutableStateOf(item.guide.imageUrl) }
    LaunchedEffect(item.guide.id, item.guide.imageUrl) {
        if (item.guide.batcaveSlug == null && item.guide.imageUrl == null) {
            cover = try {
                InkShelf2GuidesData.coverUrl(context, item.guide)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                item.guide.imageUrl
            }
        }
    }
    InkShelf2SpotlightCard(
        eyebrow = "FEATURED EVENT",
        title = item.label + (InkShelf2GuideFocus.identify(item.guide)
            ?.takeUnless { item.label.contains(it.year.toString()) }
            ?.let { " (" + it.year + ")" } ?: ""),
        subtitle = if (item.guide.publisher.equals("marvel", true)) "Marvel crossover reading order"
            else if (item.guide.publisher.equals("dc", true)) "DC crossover reading order"
            else "Crossovers and story arcs in the right order",
        artwork = cover,
        actionLabel = if (isStarted) "Resume Event" else "Open Event",
        onOpen = onOpen,
    )
}

/** Single visual template for the Discover and Main Event carousels. */
@Composable
internal fun InkShelf2SpotlightCard(
    eyebrow: String,
    title: String,
    subtitle: String,
    artwork: String?,
    actionLabel: String,
    onOpen: () -> Unit,
    artworkAlignment: Alignment = Alignment.Center,
    onArtworkError: () -> Unit = {},
) {
    val eventSkin = InkShelf2Themes.metallicSkin
    val shape = RoundedCornerShape(if (eventSkin != null) 10.dp else 20.dp)
    val backdrop = InkShelf2Colors.Background
    val light = InkShelf2Themes.current.isLight
    val trim = eventSkin?.gold ?: InkShelf2Colors.AccentLight
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(265.dp)
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(backdrop, InkShelf2Colors.Surface, InkShelf2Colors.SurfaceRaised),
                ),
            )
            .border(1.dp, trim.copy(alpha = 0.65f), shape)
            .clickable { onOpen() },
    ) {
        // Genuine Metron image, clipped to the right so the left headline
        // always remains legible, even for brightly coloured comic covers.
        if (artwork != null) {
            AsyncImage(
                model = artwork,
                contentDescription = "Artwork for " + title,
                contentScale = ContentScale.Crop,
                alignment = artworkAlignment,
                onError = { onArtworkError() },
                modifier = Modifier.align(Alignment.CenterEnd)
                    .fillMaxWidth(0.64f).fillMaxHeight(),
                // Same restrained midtone lift as Discover; no heavy black tint.
                colorFilter = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                    1.035f, 0f, 0f, 0f, 9f,
                    0f, 1.035f, 0f, 0f, 9f,
                    0f, 0f, 1.035f, 0f, 9f,
                    0f, 0f, 0f, 1f, 0f,
                ))),
            )
        } else {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    color = InkShelf2Colors.AccentLight.copy(alpha = 0.20f),
                    radius = size.width * 0.42f,
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.89f, size.height * 0.52f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()),
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    colorStops = if (light) arrayOf(
                        0f to backdrop,
                        0.36f to backdrop,
                        0.45f to backdrop.copy(alpha = 0.82f),
                        0.54f to backdrop.copy(alpha = 0.45f),
                        0.65f to backdrop.copy(alpha = 0f),
                        1f to Color.Transparent,
                    ) else arrayOf(
                        0f to backdrop,
                        0.36f to backdrop,
                        0.47f to backdrop.copy(alpha = 0.60f),
                        0.65f to Color.Transparent,
                        1f to Color.Transparent,
                    ),
                ),
            ),
        )
        // The button sits on the theme-aware left side. Leave the right
        // image clear all the way to the bottom rather than dimming the art.
        Column(
            modifier = Modifier.fillMaxSize().padding(17.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    arcUiLabel(eyebrow),
                    color = trim,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.58f),
                )
                // Keep a single-word or hyphenated name together when it can
                // fit by reducing the headline size. Preserve normal word wraps
                // on longer titles, but never prefer a one-letter final line.
                BoxWithConstraints(Modifier.fillMaxWidth(0.58f)) {
                    val density = LocalDensity.current
                    val widthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
                    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.ExtraBold)
                    val measurer = rememberTextMeasurer()
                    val size = remember(title, widthPx, density, style, measurer) {
                        val singleName = title.none(Char::isWhitespace)
                        (27 downTo 20).firstOrNull { candidate ->
                            val measured = measurer.measure(
                                text = AnnotatedString(title),
                                style = style.copy(fontSize = candidate.sp, lineHeight = (candidate + 3).sp),
                                overflow = TextOverflow.Ellipsis,
                                maxLines = 3,
                                constraints = Constraints(maxWidth = widthPx),
                            )
                            val finalLine = measured.lineCount - 1
                            val orphan = finalLine > 0 &&
                                title.substring(measured.getLineStart(finalLine),
                                    measured.getLineEnd(finalLine, visibleEnd = true)).trim().length <= 1
                            !measured.hasVisualOverflow && !orphan &&
                                (!singleName || measured.lineCount == 1)
                        } ?: 20
                    }
                    Text(
                        title,
                        color = if (light) InkShelf2Colors.Text else Color.White,
                        style = style.copy(fontSize = size.sp, lineHeight = (size + 3).sp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    arcUiLabel(subtitle),
                    color = if (light) InkShelf2Colors.Muted else Color.White.copy(alpha = 0.84f),
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(0.55f),
                )
            }
            InkShelf2ActionButton(
                label = actionLabel,
                modifier = Modifier.widthIn(min = 153.dp, max = 185.dp),
                onClick = onOpen,
            )
        }
    }
}


@Composable
internal fun InkShelf2SpotlightIndicators(count: Int, selectedIndex: Int, onSelected: (Int) -> Unit) {
    if (count <= 1) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(count) { index ->
            val selected = selectedIndex == index
            Box(
                modifier = Modifier.padding(horizontal = 4.dp)
                    .width(if (selected) 25.dp else 8.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) InkShelf2Colors.AccentLight
                        else InkShelf2Colors.Muted.copy(alpha = 0.40f))
                    .clickable { onSelected(index) },
            )
        }
    }
}
