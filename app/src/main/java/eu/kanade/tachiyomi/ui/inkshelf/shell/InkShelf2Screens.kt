package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.cache.ArcSeriesCoverRevisions
import eu.kanade.tachiyomi.data.database.models.Manga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

/**
 * Entirely NEW Compose destinations. No Conductor View hierarchy, XML toolbar,
 * Activity app bar or legacy nav views are mounted anywhere in these screens.
 */
@Composable
internal fun InkShelf2HomeScreen(
    home: InkShelf2Engine.Home?,
    library: List<InkShelf2LibraryItem>,
    profileName: String,
    padding: PaddingValues,
    pulseExpanded: Boolean,
    onPulseExpandedChange: (Boolean) -> Unit,
    onPulseArticlesUpdated: (List<InkShelf2PulseArticle>) -> Unit,
    onOpen: (Manga) -> Unit,
    onSave: (Manga) -> Unit,
    onDiscover: () -> Unit,
    onLibrary: () -> Unit,
    onDayPicks: (InkShelf2Engine.Day) -> Unit,
    onTrendingSeeAll: () -> Unit,
    onComicScan: () -> Unit = {},
    onReleaseRadar: () -> Unit = {},
    onBeyondPanels: () -> Unit = {},
    initialPulseVideos: Boolean = false,
) {
    val configuration = LocalConfiguration.current
    val compactTabletHero = ArcTabletLayout.useCompactHero(
        configuration.screenWidthDp,
        configuration.screenHeightDp,
        configuration.smallestScreenWidthDp,
    )
    val slides = home?.days.orEmpty()
    val currentDay = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    val initial = slides.indexOfFirst { it.calendarDay == currentDay }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initial, pageCount = { slides.size.coerceAtLeast(1) })
    val scope = rememberCoroutineScope()
    val unreadIssues = remember(library) {
        library.asSequence()
            .filter { it.state == InkShelf2ReadingState.READING }
            .sumOf { (it.totalChapters - it.readChapters).coerceAtLeast(0) }
    }
    // Pulse replaces the Home recommendation shelf; Discover still owns the
    // complete personalised recommendation feed and remains unchanged.
    val context = LocalContext.current
    var pulseArticles by remember { mutableStateOf<List<InkShelf2PulseArticle>>(emptyList()) }
    var pulseLoading by remember { mutableStateOf(true) }
    var pulseTopicFilter by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = pulseExpanded) { onPulseExpandedChange(false) }
    LaunchedEffect(Unit) {
        // Pulse is optional: stale or unavailable feeds must never crash Home
        // or leave the news section stuck with a loading indicator.
        try {
            pulseArticles = InkShelf2PulseFeed.cached(context)
            onPulseArticlesUpdated(pulseArticles)
            pulseArticles = InkShelf2PulseFeed.refresh(context)
            onPulseArticlesUpdated(pulseArticles)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Preserve whatever cached articles were already displayed.
        } finally {
            pulseLoading = false
        }
    }
    if (pulseExpanded && initialPulseVideos) {
        ArcBeyondPanelsScreen(padding, library.map { it.manga.title }, pulseArticles, pulseLoading,
            onBack = { onPulseExpandedChange(false) })
        return
    }
    if (pulseExpanded) {
        InkShelf2PulseScreen(
            padding = padding,
            articles = pulseArticles,
            loading = pulseLoading,
            topicFilter = InkShelf2PulseTopic.entries.firstOrNull { it.name == pulseTopicFilter },
            onTopicFilterChange = { pulseTopicFilter = it?.name.orEmpty() },
            onBack = { onPulseExpandedChange(false) },
            onOpenArticle = { url -> InkShelf2PulseFeed.openArticle(context, url) },
        )
        return
    }
    // Select today's hero once, not every time Home is restored after Back.
    var heroPageInitialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(slides.size, initial) {
        if (slides.isNotEmpty() && !heroPageInitialized) {
            pager.scrollToPage(initial)
            heroPageInitialized = true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 22.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(if (compactTabletHero) 12.dp else 18.dp),
    ) {
        item(key = "home-greeting") {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val greeting = when (hour) {
                in 5..11 -> "Good morning"
                in 12..17 -> "Good afternoon"
                else -> "Good evening"
            }
            val name = profileName.takeIf { it.isNotBlank() }
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp),
            ) {
                // Match the same heading treatment used on Library and Discover.
                InkShelf2PageHeading("Home")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (InkShelf2Themes.eventSkin != null) arcUiLabel("Doom welcomes you") else if (name == null) arcUiLabel(greeting) else "${arcUiLabel(greeting)}, $name",
                    color = InkShelf2Colors.AccentLight,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item {
            if (InkShelf2Themes.eventSkin != null) {
                val shape = RoundedCornerShape(10.dp)
                val target = Calendar.getInstance().apply {
                    clear()
                    set(2026, Calendar.DECEMBER, 18)
                }.timeInMillis
                val days = kotlin.math.ceil((target - System.currentTimeMillis()) / 86_400_000.0).toInt()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .clip(shape).background(Brush.horizontalGradient(listOf(
                        InkShelf2Colors.SurfaceRaised, InkShelf2Colors.Background)))
                    .border(1.dp, InkShelf2Colors.Trim, shape).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(arcUiLabel("REIGN OF LATVERIA"), color = InkShelf2Colors.Trim,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(if (days > 0) "$days days until Doomsday" else "Doom December · Limited Event",
                            color = InkShelf2Colors.Muted, fontSize = 12.sp)
                    }
                    Text("◆", color = InkShelf2Colors.AccentLight, fontSize = 22.sp)
                }
                Spacer(Modifier.height(if (compactTabletHero) 8.dp else 12.dp))
            }
            if (slides.isNotEmpty()) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxWidth(),
                    pageSpacing = 10.dp,
                ) { index ->
                    val day = slides[index]
                    val pick = day.picks.firstOrNull()
                    val heroShape = RoundedCornerShape(if (InkShelf2Themes.metallicSkin != null) 10.dp else 20.dp)
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .then(
                                if (compactTabletHero) Modifier.heightIn(min = 190.dp)
                                else Modifier.height(316.dp),
                            )
                            .padding(horizontal = 16.dp)
                            // Soft, stationary purple halo.
                            .shadow(
                                elevation = 11.dp,
                                shape = heroShape,
                                ambientColor = InkShelf2Colors.Accent.copy(alpha = 0.32f),
                                spotColor = InkShelf2Colors.AccentLight.copy(alpha = 0.38f),
                            )
                            .clip(heroShape)
                            .background(InkShelf2Colors.Surface)
                            .border(
                                1.dp,
                                if (InkShelf2Themes.metallicSkin != null) InkShelf2Colors.Trim.copy(alpha = 0.85f)
                                else InkShelf2Colors.AccentLight.copy(alpha = 0.30f),
                                heroShape,
                            )
                            // Tapping the hero opens all daily picks; nested
                            // button clicks retain their own actions.
                            .clickable { onDayPicks(day) },
                    ) {
                        Box(
                            modifier = Modifier.matchParentSize(),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            AsyncImage(
                                model = day.artwork.imageUrl,
                                contentDescription = day.artwork.credit,
                                modifier = if (compactTabletHero) Modifier.fillMaxWidth(0.58f).fillMaxHeight()
                                else Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                // Lift the publisher art without changing the source file.
                                colorFilter = ColorFilter.colorMatrix(
                                    ColorMatrix(
                                        floatArrayOf(
                                            1.075f, -0.020f, -0.007f, 0f, 8f,
                                            -0.014f, 1.080f, -0.010f, 0f, 8f,
                                            -0.012f, -0.020f, 1.110f, 0f, 8f,
                                            0f, 0f, 0f, 1f, 0f,
                                        ),
                                    ),
                                ),
                            )
                        }
                        Box(
                            modifier = Modifier.matchParentSize().background(
                                if (compactTabletHero) {
                                    Brush.horizontalGradient(
                                        0f to InkShelf2Colors.Surface,
                                        0.42f to InkShelf2Colors.Surface,
                                        0.72f to InkShelf2Colors.Surface.copy(alpha = 0.24f),
                                        1f to Color.Transparent,
                                    )
                                } else {
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = 0.04f),
                                        0.35f to Color.Black.copy(alpha = 0.03f),
                                        0.65f to InkShelf2Colors.Background.copy(alpha = 0.56f),
                                        1f to InkShelf2Colors.Background.copy(alpha = 0.94f),
                                    )
                                },
                            ),
                        )
                        Column(
                            modifier = Modifier.align(Alignment.BottomStart)
                                .then(if (compactTabletHero) Modifier.widthIn(max = 432.dp) else Modifier)
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = if (compactTabletHero) 12.dp else 19.dp),
                        ) {
                            Text(
                                text = arcUiLabel(if (InkShelf2Themes.eventSkin != null) "DOOM’S DAILY DECREE" else "TODAY'S FEATURE"),
                                color = InkShelf2Colors.Trim,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(if (compactTabletHero) 5.dp else 9.dp))
                            // Keep the distinctive day-of-week theme, but do
                            // not print a randomly chosen comic series title.
                            InkShelf2ComicTitle(day.title)
                            Spacer(Modifier.height(if (compactTabletHero) 6.dp else 12.dp))
                            Text(
                                text = if (day.picks.isEmpty()) arcUiLabel("Explore today's selection")
                                else arcUiFormat(if (day.picks.size == 1) eu.kanade.tachiyomi.R.string.arc_l10n_fmt_daily_picks_one else eu.kanade.tachiyomi.R.string.arc_l10n_fmt_daily_picks_many, day.picks.size),
                                color = InkShelf2Colors.Text.copy(alpha = 0.95f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(if (compactTabletHero) 9.dp else 16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                InkShelf2ActionButton(
                                    // The hero promotes the complete daily selection.
                                    // Open all three verified picks first; each
                                    // then opens the normal InkShelf 2 details page.
                                    label = "View All Picks",
                                    leadingIcon = Icons.Outlined.AutoStories,
                                    enabled = true,
                                    onClick = { onDayPicks(day) },
                                    modifier = Modifier.weight(1f),
                                )
                                InkShelf2ActionButton(
                                    // Saves only the featured first comic, not
                                    // all three daily selections.
                                    label = if (pick?.favorite == true) "First Saved" else "Save First",
                                    leadingIcon = if (pick?.favorite == true) Icons.Outlined.CheckCircleOutline else Icons.Outlined.Add,
                                    enabled = pick != null && pick.favorite != true,
                                    onClick = {
                                        pick?.takeIf { !it.favorite }?.let(onSave)
                                    },
                                    outlined = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = if (compactTabletHero) 8.dp else 12.dp, bottom = 5.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    slides.indices.forEach { index ->
                        val active = pager.currentPage == index
                        Box(
                            modifier = Modifier.padding(horizontal = 3.dp)
                                .size(width = if (active) 16.dp else 6.dp, height = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) InkShelf2Colors.AccentLight else InkShelf2Colors.Border)
                                .clickable { scope.launch { pager.animateScrollToPage(index) } },
                        )
                    }
                }
            } else {
                Text(
                    arcUiLabel("Loading today's comics…"),
                    color = InkShelf2Colors.Muted,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        item(key = "home-shortcuts") {
            ArcHomeShortcuts(onPulse = { onPulseExpandedChange(true) }, onComicScan = onComicScan,
                onBeyondPanels = onBeyondPanels, onReleaseRadar = onReleaseRadar)
        }
        item(key = "unread-library") {
            InkShelf2SectionHeading("Issues Waiting for You", onClick = onLibrary, showSeeAll = true)
            if (unreadIssues > 0) {
                Text(
                    "$unreadIssues unread issues across comics you're reading",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                    color = InkShelf2Colors.Muted,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            // These are ACTUAL unread chapters from the original J2K
            // Library database. Do not label them newly published.
            val waiting = remember(library) {
                library.filter {
                    it.state == InkShelf2ReadingState.READING &&
                        it.totalChapters > it.readChapters
                }.sortedByDescending { it.manga.last_update }.take(12)
            }
            if (waiting.isEmpty()) {
                InkShelf2EmptyShelf("Unread issues from comics you're reading will appear here.")
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val cardWidth = arcComicShelfWidth(maxWidth, (maxWidth - 32.dp - 20.dp) / 3)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(waiting, key = { "${it.manga.source}:${it.manga.url}" }) { item ->
                            ComicCoverCard(
                                item.manga,
                                percent = item.progress,
                                width = cardWidth,
                                showTitle = false,
                                libraryShape = true,
                                onClick = { onOpen(item.manga) },
                            )
                        }
                    }
                }
            }
        }
        item(key = "recently-saved") {
            InkShelf2SectionHeading("Recently Added", onClick = onLibrary, showSeeAll = true)
            Spacer(Modifier.height(12.dp))
            val recent = remember(library) { library.sortedByDescending { it.manga.date_added }.take(12) }
            if (recent.isEmpty()) {
                InkShelf2EmptyShelf("Save a comic to start your personal collection.")
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val cardWidth = arcComicShelfWidth(maxWidth, (maxWidth - 32.dp - 20.dp) / 3)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(recent, key = { "${it.manga.source}:${it.manga.url}" }) { item ->
                            ComicCoverCard(
                                item.manga,
                                width = cardWidth,
                                showTitle = false,
                                libraryShape = true,
                                onClick = { onOpen(item.manga) },
                            )
                        }
                    }
                }
            }
        }
        item(key = "inkshelf-pulse") {
            InkShelf2PulsePreview(
                articles = pulseArticles,
                loading = pulseLoading,
                onSeeAll = {
                    // Open the complete Pulse on its default Articles tab.
                    onPulseExpandedChange(true)
                },
                onOpenArticle = { url -> InkShelf2PulseFeed.openArticle(context, url) },
            )
        }
        item(key = "home-beyond-panels") {
            ArcBeyondPanelsHomePreview(library.map { it.manga.title }, pulseArticles, onBeyondPanels)
        }
        item { Spacer(Modifier.height(18.dp)) }
    }
}

/** Compact launch row with complete destination names and evenly aligned two-line labels. */
@Composable
private fun ArcHomeShortcuts(
    onPulse: () -> Unit,
    onComicScan: () -> Unit,
    onBeyondPanels: () -> Unit,
    onReleaseRadar: () -> Unit,
) {
    val shortcuts = listOf(
        Triple(InkShelf2Colors.PulseTitle, Icons.Outlined.ShowChart, onPulse),
        Triple("Scan Comic", Icons.Outlined.QrCodeScanner, onComicScan),
        Triple("Beyond the Panel", Icons.Outlined.PlayCircleOutline, onBeyondPanels),
        Triple("Release Radar", Icons.Outlined.DateRange, onReleaseRadar),
    )
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape)
        .background(InkShelf2Colors.SurfaceRaised.copy(alpha = 0.55f))
        .border(1.dp, InkShelf2Colors.Border, shape).padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween) {
        shortcuts.forEach { (label, icon, action) ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = arcUiLabel(label), onClick = action)
                .padding(horizontal = 3.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(icon, contentDescription = null, tint = InkShelf2Colors.AccentLight,
                    modifier = Modifier.size(24.dp))
                Text(arcUiLabel(label), color = InkShelf2Colors.Text, fontSize = 11.sp,
                    fontWeight = FontWeight.Medium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp, textAlign = TextAlign.Center, letterSpacing = 0.sp)
            }
        }
    }
}

/** Mock-up inspired comic masthead: angled, heavily inked, with a golden weekday. */
@Composable
internal fun InkShelf2ComicTitle(title: String) {
    val words = title.trim().split(" ")
    val first = words.dropLast(1).joinToString(" ")
    val second = words.lastOrNull().orEmpty()
    val size = if (first.length > 14 || second.length > 11) 28.sp else 34.sp
    Column(verticalArrangement = Arrangement.spacedBy((-6).dp)) {
        ComicInkLine(first, InkShelf2Colors.Text, size)
        ComicInkLine(second, InkShelf2Colors.AccentLight, size)
    }
}

@Composable
private fun ComicInkLine(value: String, ink: Color, fontSize: androidx.compose.ui.unit.TextUnit) {
    val style = TextStyle(
        fontSize = fontSize,
        lineHeight = fontSize * 1.15f,
        fontWeight = FontWeight.Black,
        fontStyle = FontStyle.Italic,
        letterSpacing = (-1.5).sp,
    )
    Box(modifier = Modifier.graphicsLayer { rotationZ = -4f }) {
        // The offset magenta ink gives the title an illustrated comic-cover
        // shadow rather than just a generic Android text shadow.
        Text(
            text = value,
            modifier = Modifier.offset(x = 2.dp, y = 3.dp),
            style = style.copy(
                color = InkShelf2Colors.Accent,
                drawStyle = Stroke(width = 12f, join = StrokeJoin.Round),
            ),
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = value,
            style = style.copy(
                color = InkShelf2Colors.Background,
                drawStyle = Stroke(width = 8f, join = StrokeJoin.Round),
            ),
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = value,
            style = style.copy(
                color = ink,
                shadow = Shadow(
                    color = InkShelf2Colors.Background.copy(alpha = 0.9f),
                    offset = Offset(2f, 3f),
                    blurRadius = 2f,
                ),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Compact details shortcut: one of the three equally sized actions under
 * the comic artwork. No full-width pill buttons or nested navigation changes.
 */
@Composable
internal fun InkShelf2DetailQuickAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlight: Boolean = false,
    compactLayout: Boolean = false,
) {
    if (compactLayout) {
        ArcCompactDetailAction(label, icon, onClick, modifier, enabled, highlight)
        return
    }
    val tint = when {
        !enabled -> InkShelf2Colors.Muted.copy(alpha = 0.72f)
        highlight -> InkShelf2Colors.AccentLight
        else -> InkShelf2Colors.Text
    }
    val iconShape = RoundedCornerShape(17.dp)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier.size(57.dp)
                .clip(iconShape)
                .background(
                    if (highlight && enabled) InkShelf2Colors.AccentLight.copy(alpha = 0.17f)
                    else InkShelf2Colors.SurfaceRaised.copy(alpha = 0.70f),
                )
                .border(
                    1.dp,
                    if (highlight && enabled) InkShelf2Colors.AccentLight.copy(alpha = 0.65f)
                    else InkShelf2Colors.Border.copy(alpha = 0.85f),
                    iconShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(29.dp),
            )
        }
        Text(
            text = arcUiLabel(label),
            color = tint,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Shared comic/event detail page. Content providers supply their own issue rows. */
@Composable
internal fun InkShelf2DetailPage(
    imageModel: Any?,
    title: String,
    subtitle: String,
    attribution: String,
    padding: PaddingValues,
    onBack: () -> Unit,
    topActions: @Composable () -> Unit = {},
    compactComicHero: Boolean = false,
    compactLayout: Boolean = false,
    creatorCredits: String = "",
    compactHeroActions: @Composable () -> Unit = {},
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    coverRevision: Long = 0L,
    onOpenCover: (() -> Unit)? = null,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val refreshState = rememberPullRefreshState(
        refreshing = refreshing,
        onRefresh = { onRefresh?.invoke() },
    )
    Box(
        modifier = Modifier.fillMaxSize().pullRefresh(refreshState, enabled = onRefresh != null),
    ) {
    LazyColumn(
        modifier = if (compactLayout) Modifier.fillMaxSize().background(InkShelf2Colors.Background)
            else Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(if (compactLayout) 6.dp else 10.dp),
    ) {
        item {
            if (compactLayout) {
                ArcCompactComicHero(imageModel, title, subtitle, attribution, creatorCredits, onBack, topActions, compactHeroActions, coverRevision, onOpenCover)
            } else {
            val backdrop = InkShelf2Colors.Background
            Box(modifier = Modifier.fillMaxWidth()) {
                key(coverRevision) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = null,
                        modifier = Modifier.matchParentSize().arcHeroEntrance(title),
                        contentScale = ContentScale.Crop,
                        alpha = if (compactComicHero) 0.72f else 0.65f,
                    )
                }
                Box(
                    modifier = Modifier.matchParentSize().background(
                        if (compactComicHero) Brush.verticalGradient(
                            0f to backdrop,
                            0.18f to backdrop.copy(alpha = 0.25f),
                            0.38f to Color.Transparent,
                            0.62f to backdrop.copy(alpha = 0.48f),
                            1f to backdrop,
                        ) else Brush.verticalGradient(listOf(Color.Transparent, backdrop)),
                    ),
                )
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = if (compactComicHero) 212.dp else 285.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = if (compactComicHero) 10.dp else 12.dp,
                                vertical = if (compactComicHero) 0.dp else 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Outlined.ArrowBack, "Back", tint = InkShelf2Colors.Text)
                        }
                        Box { topActions() }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp,
                                top = if (compactComicHero) 4.dp else 12.dp,
                                bottom = if (compactComicHero) 12.dp else 16.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        key(coverRevision) {
                            ArcDetailCoverThumbnail(
                                image = imageModel,
                                title = title,
                                onOpen = onOpenCover,
                                modifier = Modifier.size(
                                    if (compactComicHero) 94.dp else 100.dp,
                                    if (compactComicHero) 141.dp else 150.dp,
                                ).clip(RoundedCornerShape(12.dp)),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f).padding(start = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(if (compactComicHero) 4.dp else 0.dp),
                        ) {
                            Text(
                                title,
                                color = InkShelf2Colors.Text,
                                fontSize = if (compactComicHero) 22.sp else 25.sp,
                                lineHeight = if (compactComicHero) 26.sp else 28.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = if (compactComicHero) 3 else Int.MAX_VALUE,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (subtitle.isNotBlank()) Text(
                                subtitle,
                                color = InkShelf2Colors.Muted,
                                fontSize = 11.sp,
                                maxLines = if (compactComicHero) 2 else Int.MAX_VALUE,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (attribution.isNotBlank()) Text(
                                text = attribution,
                                color = InkShelf2Colors.AccentLight,
                                fontSize = 11.sp,
                            )
                            if (creatorCredits.isNotBlank()) Text(
                                creatorCredits,
                                color = InkShelf2Colors.Muted,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            }
        }
        content()
    }
        if (onRefresh != null) {
            PullRefreshIndicator(
                refreshing = refreshing,
                state = refreshState,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()),
                backgroundColor = InkShelf2Colors.SurfaceRaised,
                contentColor = InkShelf2Colors.AccentLight,
            )
        }
    }
}

@Composable
internal fun InkShelf2DetailsScreen(
    manga: Manga,
    chapters: List<Chapter>,
    padding: PaddingValues,
    onBack: () -> Unit,
    onRead: () -> Unit,
    sourceName: String?,
    sourceLinkError: String?,
    onFindSource: () -> Unit,
    isOpeningReader: Boolean,
    isLoadingIssues: Boolean,
    onRefresh: () -> Unit,
    isRefreshingDetails: Boolean,
    issuesError: String?,
    onChapter: (Chapter) -> Unit,
    onDownload: (List<Chapter>) -> Unit,
    canDownload: Boolean,
    offlineChecked: Boolean,
    isLocalComic: Boolean,
    downloadedChapterIds: Set<Long>,
    queuedChapterIds: Set<Long>,
    downloadStates: Map<Long, InkShelf2IssueDownloadInfo>,
    waitingForWifi: Boolean,
    downloadsPaused: Boolean,
    onResumeDownloads: () -> Unit,
    onDeleteIssueDownload: (Chapter) -> Unit,
    onSave: () -> Unit,
    onChangeReadingStatus: (ArcReadingStatus) -> Unit,
    onResetReading: (Long?) -> Unit = {},
    onEventChanged: () -> Unit = {},
    similarComics: List<InkShelf2SimilarPick>,
    onSimilarComic: (Manga) -> Unit,
) {
    // Chapter history, not simply a non-empty chapter list, determines
    // whether the reader has actually been started. J2K records completed
    // issues via read and in-progress issues via last_page_read.
    val hasReadingProgress = chapters.any { it.read || it.last_page_read > 0 }
    val compactLayout = true
    // Use the highest actual issue number shown by this source to identify
    // the correct Metron volume when multiple series share the same title.
    val seriesAnchorIssue = remember(manga.source, manga.url, chapters) {
        InkShelf2IssueNumbers.anchor(chapters)
    }
    val context = LocalContext.current
    var issueReleaseDates by remember(manga.source, manga.url, manga.title) {
        mutableStateOf<Map<Int, java.time.LocalDate>>(emptyMap())
    }
    LaunchedEffect(context, manga.source, manga.url, manga.title) {
        issueReleaseDates = withContext(Dispatchers.IO) {
            InkShelf2IssueDates.fromCalendar(
                manga.title,
                InkShelf2ReleaseRadar.cached(context)?.issues.orEmpty(),
            )
        }
    }
    val viewPrefs = remember(context) {
        context.applicationContext.getSharedPreferences(
            "inkshelf_2_issues_layout_v1",
            android.content.Context.MODE_PRIVATE,
        )
    }
    var originalIssueGrid by rememberSaveable {
        mutableStateOf(viewPrefs.getBoolean("grid", true))
    }
    var compactCarousel by rememberSaveable {
        mutableStateOf(viewPrefs.getBoolean("compact_carousel", true))
    }
    val showIssueGrid = if (compactLayout) compactCarousel else originalIssueGrid
    fun setIssueView(grid: Boolean) {
        if (compactLayout) {
            compactCarousel = grid
            viewPrefs.edit().putBoolean("compact_carousel", grid).apply()
        } else {
            originalIssueGrid = grid
            viewPrefs.edit().putBoolean("grid", grid).apply()
        }
    }
    var newestIssuesFirst by rememberSaveable {
        mutableStateOf(viewPrefs.getBoolean("newest_first", true))
    }
    // Sort by the issue number actually displayed by the extension, not
    // J2K's internal chapter_order. Annuals/specials without a reliable number
    // remain in source order after regular issues in either direction.
    // Keep original Chapter instances: reading and progress still use the
    // exact source chapter/URL regardless of the visual sort.
    val orderedChapters = remember(chapters, newestIssuesFirst) {
        if (newestIssuesFirst) {
            chapters.sortedWith(
                compareByDescending<Chapter> {
                    InkShelf2IssueNumbers.fromChapter(it) ?: Int.MIN_VALUE
                },
            )
        } else {
            chapters.sortedWith(
                compareBy<Chapter> {
                    InkShelf2IssueNumbers.fromChapter(it) ?: Int.MAX_VALUE
                },
            )
        }
    }
    // Show just three issues at first to keep long comic details compact.
    // More issues expand in groups of three without changing source order.
    // Expansion belongs to this visit, not the saved navigation state.
    var visibleIssueCount by remember(manga.source, manga.url) {
        mutableStateOf(3)
    }
    val visibleChapters = orderedChapters.take(visibleIssueCount)
    val moreIssuesRemaining = (chapters.size - visibleChapters.size).coerceAtLeast(0)
    val synopsisText = manga.description?.trim()?.takeIf { it.isNotEmpty() }
    var synopsisExpanded by rememberSaveable(manga.source, manga.url) {
        mutableStateOf(false)
    }
    var synopsisOverflows by remember(manga.source, manga.url, synopsisText) {
        mutableStateOf(false)
    }
    val pendingDownloads = remember(chapters, downloadedChapterIds, queuedChapterIds) {
        chapters.filter { chapter ->
            val id = chapter.id ?: return@filter false
            id !in downloadedChapterIds && id !in queuedChapterIds
        }
    }
    val knownIssueIds = chapters.mapNotNull { it.id }.toSet()
    val savedIssueCount = knownIssueIds.count { it in downloadedChapterIds }
    val activeQueueCount = knownIssueIds.count { it in queuedChapterIds && it !in downloadedChapterIds }
    val allSaved = knownIssueIds.isNotEmpty() && savedIssueCount == knownIssueIds.size
    val failedDownloadCount = downloadStates.count { (id, info) -> id in knownIssueIds && id !in downloadedChapterIds && info.status == eu.kanade.tachiyomi.data.download.model.Download.State.ERROR }
    val unreadDownloads = remember(pendingDownloads) { pendingDownloads.filter { !it.read } }
    var downloadChoicesOpen by rememberSaveable(manga.source, manga.url) { mutableStateOf(false) }
    var issueActions by remember(manga.source, manga.url) { mutableStateOf<Chapter?>(null) }
    var issueToRemove by remember(manga.source, manga.url) { mutableStateOf<Chapter?>(null) }
    var comicMenu by remember(manga.source, manga.url) { mutableStateOf(false) }
    var editReadingStatus by remember(manga.source, manga.url) { mutableStateOf(false) }
    if (editReadingStatus) {
        ArcReadingStatusDialog(
            comicTitle = manga.title,
            onDismiss = { editReadingStatus = false },
            onSelect = { choice ->
                editReadingStatus = false
                onChangeReadingStatus(choice)
            },
        )
    }
    var resetSeries by remember(manga.source, manga.url) { mutableStateOf(false) }
    var resetIssue by remember(manga.source, manga.url) { mutableStateOf<Chapter?>(null) }
    if (resetSeries || resetIssue != null) {
        val single = resetIssue
        AlertDialog(
            onDismissRequest = { resetSeries = false; resetIssue = null },
            title = { Text(arcUiLabel(if (single == null) "Reset comic progress?" else "Reset issue progress?")) },
            text = { Text(
                (if (single == null) androidx.compose.ui.res.stringResource(eu.kanade.tachiyomi.R.string.arc_l10n_txt_reset_series_warning)
                else arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_reset_single, single.name)) +
                    " " + androidx.compose.ui.res.stringResource(eu.kanade.tachiyomi.R.string.arc_l10n_txt_reset_keeps),
            ) },
            confirmButton = { TextButton(onClick = {
                resetSeries = false
                resetIssue = null
                onResetReading(single?.id)
            }) { Text(arcUiLabel("Reset")) } },
            dismissButton = { TextButton(onClick = { resetSeries = false; resetIssue = null }) { Text(arcUiLabel("Cancel")) } },
        )
    }
    var addToEvent by remember(manga.source, manga.url) { mutableStateOf<Chapter?>(null) }
    addToEvent?.let { chapter ->
        InkShelf2AddToEventDialog(manga, chapter, onDismiss = { addToEvent = null }, onAdded = {
            addToEvent = null
            onEventChanged()
        })
    }
    var addRunToEvent by remember(manga.source, manga.url) { mutableStateOf(false) }
    var addChoicesOpen by remember(manga.source, manga.url) { mutableStateOf(false) }
    val canAddRunToEvent = manga.id != null && chapters.isNotEmpty() &&
        !isLoadingIssues && !isRefreshingDetails
    if (addRunToEvent) {
        InkShelf2AddRunToEventDialog(manga, chapters, onDismiss = { addRunToEvent = false }, onAdded = {
            addRunToEvent = false
            onEventChanged()
        })
    }
    val chosenIssue = issueActions
    if (chosenIssue != null) {
        val hasOffline = chosenIssue.id in downloadedChapterIds
        val isQueued = chosenIssue.id in queuedChapterIds
        AlertDialog(
            onDismissRequest = { issueActions = null },
            title = { Text(chosenIssue.name) },
            text = {
                Column {
                    Text(arcUiLabel("Issue options"))
                    Spacer(Modifier.height(8.dp))
                    if (hasOffline || isQueued) {
                        TextButton(onClick = {
                            issueActions = null
                            issueToRemove = chosenIssue
                        }) {
                            Text(arcUiLabel(if (hasOffline) "Delete downloaded issue" else "Cancel queued download"))
                        }
                    } else if (canDownload && offlineChecked) {
                        TextButton(onClick = {
                            issueActions = null
                            onDownload(listOf(chosenIssue))
                        }) { Text(arcUiLabel("Download issue")) }
                    }
                    TextButton(onClick = {
                        issueActions = null
                        onChapter(chosenIssue)
                    }) { Text(arcUiLabel("Read issue")) }
                    TextButton(enabled = chosenIssue.id != null && manga.id != null, onClick = {
                        issueActions = null
                        addToEvent = chosenIssue
                    }) { Text(arcUiLabel("Add to Event")) }
                    TextButton(enabled = chosenIssue.id != null, onClick = {
                        issueActions = null
                        resetIssue = chosenIssue
                    }) { Text(arcUiLabel("Reset issue progress")) }
                }
            },
            confirmButton = {
                TextButton(onClick = { issueActions = null }) { Text(arcUiLabel("Close")) }
            },
        )
    }
    val removingIssue = issueToRemove
    if (removingIssue != null) {
        AlertDialog(
            onDismissRequest = { issueToRemove = null },
            title = { Text(arcUiLabel("Remove offline issue?")) },
            text = { Text(arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_remove_offline, removingIssue.name)) },
            confirmButton = {
                TextButton(onClick = {
                    issueToRemove = null
                    onDeleteIssueDownload(removingIssue)
                }) { Text(arcUiLabel("Remove")) }
            },
            dismissButton = {
                TextButton(onClick = { issueToRemove = null }) { Text(arcUiLabel("Cancel")) }
            },
        )
    }
    if (downloadChoicesOpen) {
        AlertDialog(
            onDismissRequest = { downloadChoicesOpen = false },
            title = { Text(arcUiLabel("Download Issues")) },
            text = {
                Column {
                    Text(arcUiLabel("Choose what to save for offline reading. The comic will also be added to your Library."))
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        enabled = pendingDownloads.isNotEmpty(),
                        onClick = {
                            downloadChoicesOpen = false
                            onDownload(pendingDownloads)
                        },
                    ) { Text(arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_all_remaining, pendingDownloads.size)) }
                    TextButton(
                        enabled = unreadDownloads.isNotEmpty(),
                        onClick = {
                            downloadChoicesOpen = false
                            onDownload(unreadDownloads)
                        },
                    ) { Text(arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_unread_only, unreadDownloads.size)) }
                    TextButton(
                        enabled = unreadDownloads.isNotEmpty(),
                        onClick = {
                            downloadChoicesOpen = false
                            val next = unreadDownloads.minByOrNull {
                                if (it.chapter_number >= 0f) it.chapter_number else Float.MAX_VALUE
                            }
                            if (next != null) onDownload(listOf(next))
                        },
                    ) { Text(arcUiLabel("Next unread issue")) }
                }
            },
            confirmButton = {
                TextButton(onClick = { downloadChoicesOpen = false }) {
                    Text(arcUiLabel("Cancel"))
                }
            },
            containerColor = InkShelf2Colors.SurfaceRaised,
            titleContentColor = InkShelf2Colors.Text,
            textContentColor = InkShelf2Colors.Muted,
        )
    }
    if (addChoicesOpen) {
        AlertDialog(
            onDismissRequest = { addChoicesOpen = false },
            title = { Text(arcUiLabel("Add to")) },
            text = {
                Column {
                    TextButton(
                        enabled = !manga.favorite,
                        onClick = {
                            addChoicesOpen = false
                            onSave()
                        },
                    ) { Text(arcUiLabel(if (manga.favorite) "In Library" else "Library")) }
                    TextButton(
                        enabled = canAddRunToEvent,
                        onClick = {
                            addChoicesOpen = false
                            addRunToEvent = true
                        },
                    ) { Text(arcUiLabel("Event")) }
                    if (!canAddRunToEvent) {
                        Text(
                            arcUiLabel("Event is available once this comic’s issues load."),
                            color = InkShelf2Colors.Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addChoicesOpen = false }) { Text(arcUiLabel("Cancel")) }
            },
            containerColor = InkShelf2Colors.SurfaceRaised,
            titleContentColor = InkShelf2Colors.Text,
            textContentColor = InkShelf2Colors.Muted,
        )
    }
    // Keep the reading and secondary actions in one row, as on Event Details.
    val detailActions: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InkShelf2ActionButton(
                label = when {
                    isOpeningReader -> "Opening…"
                    isLoadingIssues && chapters.isEmpty() -> "Loading…"
                    sourceLinkError != null -> "Unavailable"
                    chapters.isEmpty() -> "No issues"
                    hasReadingProgress -> "Continue"
                    else -> "Read"
                },
                leadingIcon = Icons.Filled.PlayArrow,
                onClick = onRead,
                modifier = Modifier.weight(1.55f).heightIn(min = 48.dp),
                enabled = !isOpeningReader && !isLoadingIssues &&
                    chapters.isNotEmpty() && sourceLinkError == null,
            )
            InkShelf2DetailQuickAction(
                label = when {
                    isLocalComic -> "Offline"
                    !canDownload -> "Unavailable"
                    !offlineChecked || isLoadingIssues -> "Checking…"
                    knownIssueIds.isEmpty() -> "No issues"
                    allSaved -> "Downloaded"
                    pendingDownloads.isEmpty() && activeQueueCount > 0 -> "Queued"
                    failedDownloadCount > 0 -> "Retry"
                    else -> "Download"
                },
                icon = Icons.Outlined.FileDownload,
                onClick = { downloadChoicesOpen = true },
                modifier = Modifier.weight(1f),
                enabled = canDownload && offlineChecked && !isLoadingIssues &&
                    pendingDownloads.isNotEmpty(),
                compactLayout = true,
            )
            InkShelf2DetailQuickAction(
                label = "Add to",
                icon = Icons.Outlined.Add,
                onClick = { addChoicesOpen = true },
                modifier = Modifier.weight(0.8f),
                compactLayout = true,
            )
        }
        if (activeQueueCount > 0) Text(arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_queued_count, activeQueueCount), color = InkShelf2Colors.AccentLight, fontSize = 12.sp)
        if (failedDownloadCount > 0) Text(arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_failed_count, failedDownloadCount), color = InkShelf2Colors.Muted, fontSize = 12.sp)
        if (queuedChapterIds.isNotEmpty()) {
            if (waitingForWifi) {
                Text(
                    arcUiLabel("Downloads waiting for Wi-Fi. To use mobile data, turn off Wi-Fi-only in Menu → Settings → Downloads."),
                    modifier = Modifier.padding(top = 8.dp),
                    color = InkShelf2Colors.AccentLight,
                    fontSize = 12.sp,
                )
            } else if (downloadsPaused) {
                Spacer(Modifier.height(8.dp))
                InkShelf2ActionButton(
                    label = "Resume Downloads",
                    onClick = onResumeDownloads,
                    outlined = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    val coverRevisions by ArcSeriesCoverRevisions.shared.revisions.collectAsState()
    val coverRevision = manga.id?.let { coverRevisions[it] } ?: 0L
    var showFullCover by rememberSaveable(manga.source, manga.url) { mutableStateOf(false) }
    if (showFullCover) {
        key(coverRevision) {
            ArcFullCoverViewer(manga, manga.title, onClose = { showFullCover = false })
        }
    }
    InkShelf2DetailPage(
        imageModel = manga,
        coverRevision = coverRevision,
        onOpenCover = { showFullCover = true },
        title = manga.title,
        subtitle = listOfNotNull(
            sourceName?.takeIf { it.isNotBlank() } ?: "Source not installed",
            manga.getGenres()?.take(2)?.joinToString(" • ")?.takeIf { it.isNotBlank() },
        ).joinToString(" · "),
        attribution = listOfNotNull(
            if (chapters.isEmpty()) null else "${chapters.count { it.read }} of ${chapters.size} read",
            when {
                isLocalComic -> "Available offline"
                offlineChecked && savedIssueCount > 0 -> "$savedIssueCount offline"
                else -> null
            },
        ).joinToString(" · "),
        compactComicHero = true,
        creatorCredits = listOfNotNull(
            manga.author?.takeIf { it.isNotBlank() }?.let { "Written by $it" },
            manga.artist?.takeIf { it.isNotBlank() }?.let { "Art by $it" },
        ).joinToString("\n"),
        padding = padding,
        onBack = onBack,
        refreshing = isRefreshingDetails,
        onRefresh = { if (!isLoadingIssues) onRefresh() },
        topActions = {
            ArcComicOptionsButton(comicTitle = manga.title, onClick = { comicMenu = true })
            DropdownMenu(expanded = comicMenu, onDismissRequest = { comicMenu = false }) {
                if (manga.favorite) {
                    DropdownMenuItem(
                        text = { Text(ArcChangeReadingStatusLabel) },
                        onClick = { comicMenu = false; editReadingStatus = true },
                    )
                }
                DropdownMenuItem(
                    text = { Text(arcUiLabel("Refresh comic and issues")) },
                    enabled = !isLoadingIssues && !isRefreshingDetails,
                    onClick = { comicMenu = false; onRefresh() },
                )
                if (hasReadingProgress && !isLoadingIssues) {
                    DropdownMenuItem(
                        text = { Text(arcUiLabel("Reset reading progress")) },
                        onClick = { comicMenu = false; resetSeries = true },
                    )
                }
            }
        },
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                detailActions()
                if (sourceLinkError != null) {
                    Spacer(Modifier.height(9.dp))
                    InkShelf2RetryCard(
                        title = "Comic not connected",
                        message = "No verified readable copy has been linked. Search your installed sources for this edition.",
                        actionLabel = "Find on Installed Sources",
                        retryIcon = Icons.Outlined.Search,
                        onRetry = onFindSource,
                    )
                }
                if (isLoadingIssues && chapters.isEmpty()) {
                    Spacer(Modifier.height(7.dp))
                    Text(
                        arcUiLabel("Fetching available issues from the comic source…"),
                        color = InkShelf2Colors.Muted,
                        fontSize = 12.sp,
                    )
                }
                if (synopsisText != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(arcUiLabel("Synopsis"), color = InkShelf2Colors.Text,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        if (synopsisOverflows || synopsisExpanded) {
                            InkShelf2TextAction(
                                label = if (synopsisExpanded) "Read less" else "Read more",
                                onClick = { synopsisExpanded = !synopsisExpanded },
                                fontSize = 12.sp,
                            )
                        }
                    }
                    // Source descriptions can start with publisher metadata and
                    // blank lines. Keep the preview compact and full-width;
                    // preserve the original paragraph spacing when expanded.
                    val synopsisPreview = remember(synopsisText) {
                        synopsisText.replace(Regex("""\s+"""), " ").trim()
                    }
                    Text(
                        if (synopsisExpanded) synopsisText else synopsisPreview,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp),
                        color = InkShelf2Colors.Muted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        maxLines = if (synopsisExpanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!synopsisExpanded) synopsisOverflows =
                                result.hasVisualOverflow
                        },
                    )
                }
                HorizontalDivider(color = InkShelf2Colors.Border.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        InkShelf2PageHeading(arcUiLabel("Issues") + " (${chapters.size})")
                        if (chapters.size > visibleChapters.size) {
                            Text(
                                arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_showing_count, visibleChapters.size, chapters.size),
                                color = InkShelf2Colors.Muted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            newestIssuesFirst = !newestIssuesFirst
                            viewPrefs.edit().putBoolean("newest_first", newestIssuesFirst).apply()
                            visibleIssueCount = 3
                        },
                        enabled = chapters.size > 1,
                    ) {
                        Icon(
                            Icons.Outlined.SwapVert,
                            contentDescription = if (newestIssuesFirst) "Newest first. Switch to oldest first"
                                else "Oldest first. Switch to newest first",
                            tint = if (chapters.size > 1) InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
                        )
                    }
                    IconButton(onClick = { setIssueView(true) }) {
                        Icon(
                            Icons.Outlined.GridView,
                            contentDescription = if (compactLayout) "Swipeable issue carousel" else "Grid view of issue covers",
                            tint = if (showIssueGrid) InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
                        )
                    }
                    IconButton(onClick = { setIssueView(false) }) {
                        Icon(
                            Icons.Outlined.ViewList,
                            contentDescription = "Compact list of issues",
                            tint = if (!showIssueGrid) InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
                        )
                    }
                }
            }
        }
        if (!isLoadingIssues && issuesError != null && sourceLinkError == null) {
            item {
                InkShelf2RetryCard(
                    title = if (chapters.isEmpty()) "Issues unavailable" else "Refresh unsuccessful",
                    message = issuesError,
                    onRetry = onRefresh,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        if (chapters.isEmpty()) {
            item {
                if (isLoadingIssues) {
                    InkShelf2SkeletonIssues(grid = showIssueGrid)
                } else if (sourceLinkError != null) {
                    InkShelf2EmptyShelf("Find a matching edition using the button above.")
                } else if (issuesError == null) {
                    InkShelf2RetryCard(
                        title = "No issues loaded",
                        message = "Fetch the latest issues from this source.",
                        actionLabel = "Load Issues",
                        onRetry = onRefresh,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }

        } else if (compactLayout && showIssueGrid) {
            item(key = "compact-issue-carousel") {
                ArcIssueCarousel(
                    chapters = visibleChapters,
                    newestFirst = newestIssuesFirst,
                ) { chapter, modifier ->
                    InkShelf2IssueGridCard(
                        manga = manga,
                        chapter = chapter,
                        anchorIssueNumber = seriesAnchorIssue,
                        releaseDates = issueReleaseDates,
                        modifier = modifier,
                        onClick = { onChapter(chapter) },
                        canDownload = canDownload && offlineChecked,
                        downloaded = chapter.id in downloadedChapterIds,
                        queued = chapter.id in queuedChapterIds,
                        onDownload = { onDownload(listOf(chapter)) },
                        downloadInfo = chapter.id?.let(downloadStates::get),
                        waitingForWifi = waitingForWifi,
                        downloadsPaused = downloadsPaused,
                        onLongClick = { issueActions = chapter },
                    )
                }
            }
        } else if (showIssueGrid) {
            items(visibleChapters.chunked(2)) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    pair.forEach { chapter ->
                        InkShelf2IssueGridCard(
                            manga = manga,
                            chapter = chapter,
                            anchorIssueNumber = seriesAnchorIssue,
                            releaseDates = issueReleaseDates,
                            modifier = Modifier.weight(1f),
                            onClick = { onChapter(chapter) },
                            canDownload = canDownload && offlineChecked,
                            downloaded = chapter.id in downloadedChapterIds,
                            queued = chapter.id in queuedChapterIds,
                            onDownload = { onDownload(listOf(chapter)) },
                            downloadInfo = chapter.id?.let(downloadStates::get),
                            waitingForWifi = waitingForWifi,
                            downloadsPaused = downloadsPaused,
                            onLongClick = { issueActions = chapter },
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            items(visibleChapters) { chapter ->
                InkShelf2IssueListRow(
                    manga = manga,
                    chapter = chapter,
                    anchorIssueNumber = seriesAnchorIssue,
                    releaseDates = issueReleaseDates,
                    onClick = { onChapter(chapter) },
                    canDownload = canDownload && offlineChecked,
                    downloaded = chapter.id in downloadedChapterIds,
                    queued = chapter.id in queuedChapterIds,
                    onDownload = { onDownload(listOf(chapter)) },
                    downloadInfo = chapter.id?.let(downloadStates::get),
                    waitingForWifi = waitingForWifi,
                    downloadsPaused = downloadsPaused,
                    onLongClick = { issueActions = chapter },
                )
                HorizontalDivider(
                    color = InkShelf2Colors.Border.copy(alpha = 0.3f),
                )
            }
        }
        if (moreIssuesRemaining > 0) {
            item(key = "load-more-issues") {
                InkShelf2ActionButton(
                    label = "See More Issues",
                    outlined = true,
                    onClick = {
                        visibleIssueCount = (visibleIssueCount + 3).coerceAtMost(chapters.size)
                    },
                    modifier = Modifier.fillMaxWidth().padding(
                        horizontal = 16.dp, vertical = 12.dp,
                    ),
                )
            }
        }
        item(key = "comic-beyond-panels") {
            val issueNumbers = remember(chapters) {
                chapters.mapNotNull(InkShelf2IssueNumbers::fromChapter).toSet()
            }
            ArcBeyondPanelsShelf(manga.title, ArcVideoSubject.SERIES,
                modifier = Modifier.padding(horizontal = 16.dp),
                issues = issueNumbers,
                contextText = manga.description.orEmpty(),
                creators = listOfNotNull(manga.author, manga.artist),
                relatedTitles = similarComics.filter { it.reason == "Related series" }.map { it.manga.title })
        }
        if (similarComics.isNotEmpty()) {
            item(key = "more-like-this") {
                InkShelf2MoreLikeThisShelf(
                    picks = similarComics,
                    onOpen = onSimilarComic,
                )
            }
        }
        if (compactLayout) {
            item(key = "compact-related-pulse") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    InkShelf2RelatedPulse(comicTitle = manga.title)
                }
            }
        }
        if (similarComics.isNotEmpty()) {
            item(key = "related-content-bottom-space") {
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
internal fun InkShelf2AccountScreen(padding: PaddingValues) {
    Column(
        modifier = Modifier.fillMaxSize()
            .background(InkShelf2Colors.Background)
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        InkShelf2PageHeading("Account")
        Spacer(Modifier.height(14.dp))
        InkShelf2MetronSettings()
        Spacer(Modifier.height(22.dp))
        Text(
            arcUiLabel("Other settings, backups and downloads are available from the ARC menu."),
            color = InkShelf2Colors.Muted,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
    }
}

@Composable
internal fun ComicCoverCard(
    manga: Manga,
    onClick: () -> Unit,
    percent: Int? = null,
    percentLabel: String = "",
    badgeText: String? = null,
    width: androidx.compose.ui.unit.Dp? = 106.dp,
    showTitle: Boolean = true,
    libraryShape: Boolean = false,
    releaseBadge: String? = null,
) {
    InkShelf2CoverCard(
        imageModel = manga,
        title = manga.title,
        onClick = onClick,
        percent = percent,
        percentLabel = percentLabel,
        badgeText = badgeText,
        width = width,
        showTitle = showTitle,
        libraryShape = libraryShape,
        releaseBadge = releaseBadge,
    )
}

@Composable
internal fun InkShelf2CoverCard(
    imageModel: Any?,
    title: String,
    onClick: () -> Unit,
    percent: Int? = null,
    percentLabel: String = "",
    badgeText: String? = null,
    width: androidx.compose.ui.unit.Dp? = 106.dp,
    showTitle: Boolean = true,
    libraryShape: Boolean = false,
    releaseBadge: String? = null,
) {
    Column(
        modifier = (if (width == null) Modifier.fillMaxWidth() else Modifier.width(width))
            .clickable(onClick = onClick),
    ) {
        val shape = RoundedCornerShape(9.dp)
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(ARC_COMIC_COVER_RATIO)
                .clip(shape)
                .background(InkShelf2Colors.SurfaceRaised)
                .then(
                    if (libraryShape) {
                        Modifier.border(1.dp, InkShelf2Colors.Border.copy(alpha = 0.18f), shape)
                    } else Modifier,
                ),
        ) {
            InkShelf2LoadingArtwork(
                model = imageModel,
                contentDescription = "Open $title",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                arcFallback = true,
            )
            if (badgeText == "NEW") {
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(8.dp)
                    .clip(RoundedCornerShape(50)).background(InkShelf2Colors.Accent))
            } else if (!badgeText.isNullOrBlank()) {
                Text(
                    text = badgeText,
                    modifier = Modifier.align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(InkShelf2Colors.Background.copy(alpha = 0.90f))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                    color = InkShelf2Colors.Text,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (releaseBadge != null && percent == null && badgeText.isNullOrBlank()) {
                val accent = InkShelf2Colors.Accent
                Text(
                    arcUiLabel(releaseBadge),
                    modifier = Modifier.align(Alignment.BottomStart)
                        .clip(RoundedCornerShape(topEnd = 5.dp))
                        .background(accent).padding(horizontal = 6.dp, vertical = 3.dp),
                    color = if (accent.luminance() > 0.179f) Color.Black else Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (percent != null) {
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.74f))
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { percent.coerceIn(0, 100) / 100f },
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                            .clip(RoundedCornerShape(5.dp)),
                        color = InkShelf2Colors.AccentLight,
                        trackColor = InkShelf2Colors.Border,
                    )
                    Text(
                        if (percentLabel.isBlank()) "${percent}%" else "${arcUiLabel(percentLabel)} ${percent}%",
                        modifier = Modifier.align(Alignment.End),
                        fontSize = 10.sp,
                        color = Color.White,
                    )
                }
            }
        }
        if (showTitle) {
        Text(
            title,
            color = InkShelf2Colors.Text,
            fontSize = 11.sp,
            maxLines = 2,
            lineHeight = 13.sp,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp),
        )
        }
    }
}


