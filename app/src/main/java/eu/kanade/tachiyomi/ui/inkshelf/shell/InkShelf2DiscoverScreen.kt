package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import android.widget.Toast
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.preference.InkShelfDataSaver
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.source.BrowseController
import eu.kanade.tachiyomi.ui.source.InkShelfDiscoverCache
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/** Ordinary Discover launches Search; deep-links and the Search destination remain editable. */
internal fun arcUseDiscoverSearchLauncher(searchFocusToken: Int, hasGuideTarget: Boolean, hasQuery: Boolean): Boolean =
    searchFocusToken == 0 && !hasGuideTarget && !hasQuery

@Composable
private fun ArcDiscoverSearchLauncher(modifier: Modifier, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(if (InkShelf2Themes.eventSkin != null) 8.dp else 24.dp)
    Row(
        modifier = modifier.heightIn(min = 56.dp).clip(shape)
            .background(InkShelf2Colors.Surface).border(1.dp, InkShelf2Colors.Border, shape)
            .clickable(role = Role.Button, onClickLabel = "Open comic search", onClick = onOpen)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = InkShelf2Colors.Text,
            modifier = Modifier.size(22.dp))
        Text("Search comics, characters, events…", color = InkShelf2Colors.Muted,
            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Keep matching guides within reach; otherwise show a short two-by-two Series preview. */
internal fun arcSearchTabAfterClearing(fromCharacterCategory: Boolean): ArcSearchTab =
    if (fromCharacterCategory) ArcSearchTab.CHARACTERS else ArcSearchTab.ALL

internal fun <T> arcAllSeriesPreviewRows(series: List<T>, matchingGuides: List<ArcSearchGuideCard>): List<List<T>> =
    if (matchingGuides.isEmpty()) series.take(4).chunked(2) else emptyList()

private data class DiscoverPreviews(
    val newest: List<Manga>,
    val personal: List<InkShelf2Engine.PersonalPick>,
    val acclaimed: List<Manga>,
    val hidden: List<Manga>,
    val trending: List<Manga>,
    val collectionArt: Map<String, Manga?>,
)

/**
 * New Discover destination built from the approved mock-up.
 * Source management stays under its menu. Search queries installed J2K
 * extensions directly and never treats cached recommendations as search.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun InkShelf2DiscoverScreen(
    searchSession: Int = 0,
    searchableGuides: List<InkShelf2Guide>,
    onSearchGuide: (Int) -> Unit,
    onSearchCharacter: (String) -> Unit,
    onSearchCharacterGuide: (String) -> Unit,
    discover: InkShelf2Engine.Discover?,
    curatedShelves: List<InkShelf2DiscoverCuration.Shelf>,
    padding: PaddingValues,
    onOpen: (Manga) -> Unit,
    sources: List<CatalogueSource>,
    onOpenSearchResult: (Manga) -> Unit,
    onManageSources: () -> Unit,
    onSetUpSources: () -> Unit,
    onSeeAll: (String) -> Unit,
    onRecommendationsUpdated: suspend () -> Unit,
    searchFocusToken: Int = 0,
    onOpenDiscoverSearch: () -> Unit,
    onBackFromExplicitSearch: (() -> Unit)? = null,
    initialSearchQuery: String = "",
    guideIssueTarget: InkShelf2GuideIssue? = null,
    onClearGuideTarget: () -> Unit = {},
    onAutoOpenGuideMatch: (Manga, InkShelf2GuideIssue) -> Unit,
    onReleaseRadar: () -> Unit,
    onPulse: () -> Unit,
    onComicScan: () -> Unit,
    onBeyondPanels: () -> Unit,
    curatedLoading: Boolean = false,
) {
    val engine = remember { InkShelf2SourcesEngine() }
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var activeQuery by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchRetry by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<InkShelf2SourcesEngine.GlobalSearchResults?>(null) }
    var morePages by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var loadingMoreSource by remember { mutableStateOf<Long?>(null) }
    var moreSearchError by remember { mutableStateOf<Long?>(null) }
    var refreshingPicks by remember { mutableStateOf(false) }
    var picksMessage by remember { mutableStateOf<String?>(null) }
    var autoAttempted by remember { mutableStateOf(false) }
    var activeSpotlightId by rememberSaveable { mutableStateOf<String?>(null) }
    var spotlightEvents by remember { mutableStateOf(InkShelf2Spotlight.starter()) }
    var appliedSearchRequest by rememberSaveable { mutableStateOf<String?>(null) }
    var showOtherGuideEditions by remember(guideIssueTarget?.id) { mutableStateOf(false) }
    var attemptedAutoGuideMatch by remember(guideIssueTarget?.id) { mutableStateOf<String?>(null) }
    var foundQuery by remember { mutableStateOf("") }
    val context = LocalContext.current
    var spotlightDay by remember { mutableStateOf(LocalDate.now(ZoneOffset.UTC)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            spotlightDay = LocalDate.now(ZoneOffset.UTC)
        }
    }
    val christmasSpotlight = remember(context, spotlightDay, spotlightEvents) {
        if (ArcDiscoverSpotlightRotation.isChristmas(spotlightDay)) {
            InkShelf2Spotlight.bundledChristmas(context, spotlightDay.toString())
                ?: spotlightEvents.firstOrNull { it.id == "comic-christmas" && spotlightDay.toString() in it.featuredFrom..it.expires }
        } else null
    }
    val activeSpotlight = christmasSpotlight?.takeIf { it.id == activeSpotlightId }
        ?: spotlightEvents.firstOrNull { it.id == activeSpotlightId }
    val searchHistory = remember(context) { ArcSearchHistory(context) }
    var recentSearches by remember { mutableStateOf(searchHistory.read()) }
    var searchFocused by remember { mutableStateOf(false) }
    var resultTab by rememberSaveable { mutableStateOf(ArcSearchTab.ALL) }
    var landingCharacterId by rememberSaveable { mutableStateOf<String?>(null) }
    val exploreLanding = searchFocusToken > 0 && guideIssueTarget == null
    fun selectResultTab(tab: ArcSearchTab) {
        resultTab = tab
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        scope.launch { scroll.scrollToItem(0) }
    }
    var sourceFilter by rememberSaveable { mutableStateOf<Long?>(null) }
    var yearFilter by rememberSaveable { mutableStateOf<Int?>(null) }
    fun rememberSearch(value: String) {
        if (guideIssueTarget == null) recentSearches = searchHistory.add(value)
    }
    fun submitSearch(value: String) {
        val cleaned = value.trim()
        query = cleaned
        activeQuery = cleaned.takeIf { it.length >= 2 }.orEmpty()
        rememberSearch(cleaned)
        focusManager.clearFocus()
        keyboard?.hide()
    }
    fun browseCategoryCharacter(id: String) {
        val character = ArcCharacters.characters.firstOrNull { it.id == id } ?: return
        landingCharacterId = id
        resultTab = ArcSearchTab.ALL
        submitSearch(character.name)
        scope.launch { scroll.scrollToItem(0) }
    }

    fun clearSearchQuery() {
        resultTab = arcSearchTabAfterClearing(fromCharacterCategory = landingCharacterId != null)
        landingCharacterId = null
        query = ""
        activeQuery = ""
        found = null
        foundQuery = ""
        error = null
    }

    LaunchedEffect(query, guideIssueTarget?.id) {
        sourceFilter = null
        yearFilter = null
    }
    var refreshingSpotlight by remember { mutableStateOf(false) }
    var refreshingDiscover by remember { mutableStateOf(false) }
    suspend fun refreshSpotlight(manual: Boolean) {
        if (refreshingSpotlight || (!manual && !InkShelfDataSaver.allowsAutomaticNetwork(context))) return
        refreshingSpotlight = true
        try {
            val result = InkShelf2Spotlight.loadWithStatus(context, force = manual)
            spotlightEvents = result.events
            if (manual) {
                Toast.makeText(context,
                    if (result.fetched) "Spotlights refreshed" else "Could not refresh Spotlights. Keeping saved content.",
                    Toast.LENGTH_SHORT).show()
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            if (manual) Toast.makeText(context, "Could not refresh Spotlights", Toast.LENGTH_SHORT).show()
        } finally {
            refreshingSpotlight = false
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            if (!refreshingDiscover) refreshSpotlight(manual = false)
            delay(InkShelf2Spotlight.TTL_MS)
        }
    }

    BackHandler(enabled = activeSpotlightId != null || query.isNotBlank() ||
        (searchFocusToken > 0 && onBackFromExplicitSearch != null)) {
        if (activeSpotlightId != null) {
            activeSpotlightId = null
        } else if (guideIssueTarget == null && resultTab != ArcSearchTab.ALL) {
            selectResultTab(ArcSearchTab.ALL)
        } else if (landingCharacterId != null) {
            clearSearchQuery()
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            scope.launch { scroll.scrollToItem(0) }
        } else if (searchFocusToken > 0 && onBackFromExplicitSearch != null) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            onBackFromExplicitSearch()
        } else {
            clearSearchQuery()
            keyboard?.hide()
        }
    }

    val sourceIds = sources.map { it.id }
    LaunchedEffect(searchSession, searchFocusToken, guideIssueTarget?.id) {
        // Only a genuinely new navigation/search request resets the page.
        // Returning from Details restores the saved parent state.
        val request = "$searchSession:$searchFocusToken"
        if (appliedSearchRequest == request) return@LaunchedEffect
        appliedSearchRequest = request
        landingCharacterId = null
        resultTab = ArcSearchTab.ALL
        query = if (searchFocusToken > 0) initialSearchQuery else ""
        activeQuery = ""
        found = null
        foundQuery = ""
        error = null
        searching = false
        showOtherGuideEditions = false
        attemptedAutoGuideMatch = null
        activeSpotlightId = null
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        // Leave the keyboard closed until the reader taps the field so browse shortcuts are visible.
    }
    LaunchedEffect(found, guideIssueTarget?.id) {
        if (guideIssueTarget != null && found != null) {
            // Bring the matching-edition results into view once the
            // background extension search finishes.
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            scroll.animateScrollToItem(1)
        }
    }
    // Debounced live search; the keyboard's Search action also submits instantly.
    LaunchedEffect(query) {
        val cleaned = query.trim()
        if (cleaned.length < 2) {
            activeQuery = ""
            found = null
            foundQuery = ""
            error = null
        } else {
            delay(550L)
            activeQuery = cleaned
        }
    }
    LaunchedEffect(activeQuery, sourceIds, searchRetry, guideIssueTarget?.id) {
        if (activeQuery.isBlank()) {
            found = null
            foundQuery = ""
            searching = false
            return@LaunchedEffect
        }
        searching = true
        found = null
        foundQuery = ""
        morePages = emptyMap()
        loadingMoreSource = null
        moreSearchError = null
        error = null
        try {
            val completedQuery = activeQuery
            val providerQuery = if (guideIssueTarget == null) arcSearchSourceQuery(completedQuery) else completedQuery
            val results = engine.searchAcross(sources, providerQuery)
            found = results
            foundQuery = completedQuery
            morePages = results.pageableSources.associateWith { 2 }
        } catch (failure: Exception) {
            // Cancellation is managed by LaunchedEffect when a new query arrives.
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            android.util.Log.w("InkShelf2", "Source search failed", failure)
            error = "Check your connection and try searching again."
        } finally {
            searching = false
        }
    }

    LaunchedEffect(loadingMoreSource, foundQuery, query, sourceIds) {
        val id = loadingMoreSource ?: return@LaunchedEffect
        val currentQuery = foundQuery
        try {
            if (currentQuery.isBlank() || query.trim() != currentQuery) return@LaunchedEffect
            val source = sources.firstOrNull { it.id == id } ?: return@LaunchedEffect
            val page = morePages[id] ?: return@LaunchedEffect
            moreSearchError = null
            val next = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                val providerQuery = if (guideIssueTarget == null) arcSearchSourceQuery(currentQuery) else currentQuery
                engine.page(source, page, providerQuery)
            }
            if (next == null) {
                moreSearchError = id
                return@LaunchedEffect
            }
            val previous = found ?: return@LaunchedEffect
            val combined = (previous.results + next.comics.map {
                InkShelf2SourcesEngine.SourceResult(it, source.name)
            }).distinctBy { "${it.manga.source}:${it.manga.url}" }
            found = previous.copy(results = combined)
            morePages = if (next.hasMore && combined.size > previous.results.size) {
                morePages + (id to (page + 1))
            } else morePages - id
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            moreSearchError = id
        } finally {
            loadingMoreSource = null
        }
    }

    // A single known-year source result can navigate without another tap.
    // Unknown years and multiple matches always retain the edition picker.
    LaunchedEffect(found, foundQuery, guideIssueTarget?.id, query) {
        val issue = guideIssueTarget ?: return@LaunchedEffect
        val results = found ?: return@LaunchedEffect
        if (foundQuery.isBlank() ||
            !foundQuery.equals(InkShelf2GuideEdition.sourceSearchQuery(issue), ignoreCase = true) ||
            !query.trim().equals(foundQuery, ignoreCase = true)
        ) return@LaunchedEffect
        val verified = results.results.filter {
            InkShelf2GuideEdition.classify(issue, it.manga.title) ==
                InkShelf2GuideEdition.Match.MATCHING
        }
        if (verified.size != 1) return@LaunchedEffect
        val candidate = verified.single().manga
        val key = issue.id.toString() + ":" + candidate.source + ":" + candidate.url
        if (attemptedAutoGuideMatch == key) return@LaunchedEffect
        attemptedAutoGuideMatch = key
        onAutoOpenGuideMatch(candidate, issue)
    }

    // Restrict every Discover card to enabled, installed source IDs.
    val enabledSourceIds = remember(sources) { sources.map { it.id }.toSet() }
    val trending = remember(discover, enabledSourceIds) {
        discover?.trending.orEmpty()
            .filter { it.source in enabledSourceIds && !it.thumbnail_url.isNullOrBlank() }
            .distinctBy { "${it.source}:${it.url}" }
    }
    val newest = remember(discover, enabledSourceIds) {
        discover?.newest.orEmpty()
            .filter { it.source in enabledSourceIds && !it.thumbnail_url.isNullOrBlank() }
            .distinctBy { "${it.source}:${it.url}" }
    }
    val personalPicks = remember(discover, enabledSourceIds) {
        discover?.recommendationDetails.orEmpty()
            .filter { it.manga.source in enabledSourceIds && !it.manga.thumbnail_url.isNullOrBlank() }
            .distinctBy { "${it.manga.source}:${it.manga.url}" }
    }
    val acclaimed = curatedShelves.firstOrNull { it.title == "Critically Acclaimed" }
    val hiddenGems = curatedShelves.firstOrNull { it.title == "Hidden Gems" }
    val curated = remember(curatedShelves) {
        curatedShelves.filterNot {
            it.title in setOf("Critically Acclaimed", "Hidden Gems", "Browse All")
        }
    }
    // Recompute the entire shared rotation in the same order only when its
    // inputs change, not on every search keystroke or loading-state update.
    val (newestPreview, personalPreview, acclaimedPreview, hiddenPreview, trendingPreview, collectionArt) =
        remember(discover, enabledSourceIds, curatedShelves) {
            val previews = InkShelf2SourceBalance.PreviewRotation()
            val newestCards = previews.select(newest, 20, { it }, preserveOrder = true)
            val personalCards = previews.select(personalPicks.take(9), 9, { it.manga })
            val acclaimedCards = previews.select(acclaimed?.comics.orEmpty(), 12, { it })
            val hiddenCards = hiddenGems?.comics.orEmpty().take(12)
            val trendingCards = previews.select(trending, 20, { it })
            val art = curated.associate { collection ->
                collection.title to previews.select(collection.comics, 1, { it }).firstOrNull()
            }
            DiscoverPreviews(newestCards, personalCards, acclaimedCards, hiddenCards, trendingCards, art)
        }
    val dailySpotlightStore = remember(context) { ArcDiscoverSpotlightStore(context) }
    val spotlightPools = remember(newest, acclaimed, hiddenGems) {
        mapOf(
            ArcDiscoverSpotlightRotation.Shelf.NEW_THIS_WEEK to newest,
            ArcDiscoverSpotlightRotation.Shelf.CRITICALLY_ACCLAIMED to acclaimed?.comics.orEmpty(),
            ArcDiscoverSpotlightRotation.Shelf.HIDDEN_GEMS to hiddenGems?.comics.orEmpty(),
        )
    }
    var dailySpotlight by remember(spotlightDay, enabledSourceIds) {
        mutableStateOf<ArcDiscoverSpotlightStore.Card?>(null)
    }
    LaunchedEffect(spotlightDay, enabledSourceIds, spotlightPools, christmasSpotlight,
        curatedLoading, refreshingDiscover, query) {
        if (christmasSpotlight == null && query.isBlank()) {
            dailySpotlight = dailySpotlightStore.today(
                spotlightDay, enabledSourceIds, spotlightPools,
                allowNewPick = !curatedLoading && !refreshingDiscover,
            )
        }
    }

    suspend fun loadPersonalPicks(force: Boolean, reload: Boolean = true) {
        if (refreshingPicks) return
        refreshingPicks = true
        picksMessage = null
        try {
            val success = BrowseController.refreshPickedForYouForInkShelf2(
                context = context,
                force = force,
                // Include the currently rendered cards, not just cached picks.
                // Source-recovery fallbacks should not be repeated immediately.
                visibleTitles = if (force) (personalPreview.map { it.manga } + newestPreview + acclaimedPreview + hiddenPreview + trendingPreview).map { it.title }.toSet()
                    else emptySet(),
            )
            if (success) {
                if (reload) onRecommendationsUpdated()
            } else {
                picksMessage = if (force) {
                    "No different picks available from your enabled sources right now. Your current recommendations remain."
                } else {
                    "Personal picks are unavailable right now. Check your extensions or refresh Discover."
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            picksMessage = "Could not update your picks. Your saved recommendations are unchanged."
        } finally {
            refreshingPicks = false
        }
    }

    // One explicit gesture refreshes all three source feeds plus the
    // editorial manifest. The curated shelves are derived from the refreshed
    // snapshot; no separate requests or fabricated entries are needed.
    suspend fun refreshDiscover() {
        if (refreshingDiscover || refreshingPicks || refreshingSpotlight) return
        refreshingDiscover = true
        try {
            // Manual pull-to-refresh must bypass the editorial TTL.
            val editorial = InkShelf2Spotlight.loadWithStatus(context, force = true)
            spotlightEvents = editorial.events
            if (enabledSourceIds.isNotEmpty()) {
                try {
                    BrowseController.refreshDiscoverFeedsInBackground(context.applicationContext)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // Continue with personal picks; keep the previous saved feed.
                }
                loadPersonalPicks(force = true, reload = false)
                // A user-requested refresh may replenish the curated catalogue,
                // but still observes the same shared cooldown and request cap.
                InkShelf2CuratedCatalogue.refresh(context.applicationContext, sources)
                onRecommendationsUpdated()
            }
            Toast.makeText(context, "Discover refresh finished. Saved content kept where needed.",
                Toast.LENGTH_SHORT).show()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            Toast.makeText(context, "Discover refresh incomplete. Keeping saved content.",
                Toast.LENGTH_SHORT).show()
        } finally {
            refreshingDiscover = false
        }
    }

    val spotlightPullRefresh = rememberPullRefreshState(
        refreshing = refreshingDiscover || refreshingSpotlight || refreshingPicks,
        onRefresh = { scope.launch { refreshDiscover() } },
    )

    // No network work at launch. Only generate on Discover entry when the
    // persisted shelf is empty or older than a week, and only with real sources.
    val readyForPicks = discover != null && enabledSourceIds.isNotEmpty()
    LaunchedEffect(readyForPicks) {
        if (!readyForPicks || autoAttempted || refreshingDiscover ||
            !InkShelfDataSaver.allowsAutomaticNetwork(context)) return@LaunchedEffect
        autoAttempted = true
        val lastUpdated = InkShelfDiscoverCache.lastUpdatedAt(
            context, InkShelfDiscoverCache.Section.PICKED_FOR_YOU,
        )
        val stale = lastUpdated <= 0L ||
            System.currentTimeMillis() - lastUpdated > TimeUnit.DAYS.toMillis(7)
        if (stale || discover?.recommendationDetails.isNullOrEmpty()) {
            loadPersonalPicks(force = stale && lastUpdated > 0L)
        }
    }

    activeSpotlight?.let { event ->
        InkShelf2SpotlightEventScreen(
            event = event,
            sources = sources,
            padding = padding,
            onBack = { activeSpotlightId = null },
            onOpen = onOpenSearchResult,
        )
        return
    }

    val term = query.trim()
    val results = if (foundQuery == term) found?.results.orEmpty() else emptyList()
    val series = remember(results, term) {
        results.sortedByDescending { arcSearchMatch(term, InkShelf2GuideEdition.titleKey(it.manga.title)) }
    }
    val filtered = remember(series, sourceFilter, yearFilter) {
        series.filter {
            (sourceFilter == null || it.manga.source == sourceFilter) &&
                (yearFilter == null || InkShelf2GuideEdition.year(it.manga.title) == yearFilter)
        }
    }
    val people = remember(term, landingCharacterId) { arcSearchCharacters(term, landingCharacterId) }
    val featuringCharacter = remember(term, people) { arcFeaturingCharacter(term, people) }
    var featuringSeries by remember(term, sourceIds) {
        mutableStateOf(emptyList<InkShelf2SourcesEngine.SourceResult>())
    }
    LaunchedEffect(featuringCharacter, foundQuery, term, resultTab, sourceIds, series) {
        featuringSeries = emptyList()
        if (featuringCharacter != null && foundQuery == term && resultTab == ArcSearchTab.ALL) {
            featuringSeries = arcResolveFeaturingSeries(engine, sources, arcFeaturingMissing(featuringCharacter, series))
        }
    }
    val guides = remember(term, searchableGuides, spotlightEvents) {
        if (term.isBlank()) emptyList() else arcSearchGuides(term, searchableGuides, spotlightEvents)
    }
    val browseGuides = remember(exploreLanding, term, searchableGuides, spotlightEvents) {
        if (exploreLanding && term.isBlank()) arcSearchGuides("", searchableGuides, spotlightEvents) else emptyList()
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .pullRefresh(spotlightPullRefresh, enabled = query.isBlank() && guideIssueTarget == null && !exploreLanding),
    ) {
    LazyColumn(
        state = scroll,
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding(),
            bottom = padding.calculateBottomPadding() + 14.dp,
        ),
        // A little more vertical rhythm between editorial sections makes
        // Discover easier to scan without shrinking art or removing shelves.
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val groupedSearch = guideIssueTarget == null && query.isNotBlank()
        val searchHeader: @Composable () -> Unit = {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                if (!groupedSearch && !exploreLanding) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InkShelf2PageHeading(
                        if (guideIssueTarget == null) "Discover Comics" else "Find Guide Issue",
                        modifier = Modifier.weight(1f),
                    )
                    if (query.isBlank() && guideIssueTarget == null) {
                        IconButton(
                            enabled = !refreshingSpotlight && !refreshingDiscover && !refreshingPicks,
                            onClick = { scope.launch { refreshDiscover() } },
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh Discover",
                                tint = InkShelf2Colors.AccentLight, modifier = Modifier.size(23.dp))
                        }
                    }
                    IconButton(onClick = onManageSources) {
                        Icon(
                            Icons.Outlined.AutoStories,
                            contentDescription = "Browse comic sources in Menu",
                            tint = InkShelf2Colors.Text,
                            modifier = Modifier.size(25.dp),
                        )
                    }
                }
                Spacer(Modifier.height(9.dp))
                }
                if (arcUseDiscoverSearchLauncher(searchFocusToken, guideIssueTarget != null, query.isNotBlank())) {
                    ArcDiscoverSearchLauncher(Modifier.fillMaxWidth(), onOpen = onOpenDiscoverSearch)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InkShelf2SearchField(
                            value = query,
                            onValueChange = {
                                if (it.isBlank()) {
                                    clearSearchQuery()
                                } else {
                                    if (query.isBlank()) resultTab = ArcSearchTab.ALL
                                    query = it
                                }
                            },
                            placeholderText = if (guideIssueTarget == null) "Search comics, characters, events…" else "Search all comic sources",
                            onSearch = {
                                submitSearch(query)
                            },
                            modifier = Modifier.weight(1f).focusRequester(focusRequester)
                                .onFocusChanged { searchFocused = it.hasFocus },
                        )
                        if (query.isNotBlank()) {
                            IconButton(onClick = ::clearSearchQuery) {
                                Icon(Icons.Outlined.Close, "Clear search", tint = InkShelf2Colors.Text)
                            }
                        }
                    }
                }
                if (searchFocused && query.isBlank() && guideIssueTarget == null && recentSearches.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent searches", color = InkShelf2Colors.Text,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { searchHistory.clear(); recentSearches = emptyList() }) {
                            Text("Clear", color = InkShelf2Colors.AccentLight)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recentSearches, key = { it }) { recent ->
                            FilterChip(selected = false, onClick = { submitSearch(recent) },
                                label = { Text(recent, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                        }
                    }
                }
            }
        }

        if (exploreLanding) {
            stickyHeader(key = "discover-header") {
                Column(Modifier.fillMaxWidth().background(InkShelf2Colors.Background)) {
                    searchHeader()
                    if (groupedSearch || resultTab != ArcSearchTab.ALL) {
                        ArcSearchTabBar(resultTab, ::selectResultTab)
                    }
                }
            }
        } else {
            item(key = "discover-header") {
                Column {
                    searchHeader()
                    if (groupedSearch) ArcSearchTabBar(resultTab, ::selectResultTab)
                }
            }
        }

        if (groupedSearch) {
            val onSeries: (Manga) -> Unit = { comic ->
                rememberSearch(term)
                keyboard?.hide()
                onOpenSearchResult(comic)
            }
            val onPerson: (String) -> Unit = { id ->
                rememberSearch(term)
                keyboard?.hide()
                onSearchCharacter(id)
            }
            val onGuide: (ArcSearchGuideCard) -> Unit = { guide ->
                rememberSearch(term)
                keyboard?.hide()
                when {
                    guide.characterId != null -> onSearchCharacterGuide(guide.characterId)
                    guide.guideId != null -> onSearchGuide(guide.guideId)
                    else -> activeSpotlightId = guide.spotlightId
                }
            }
            val waiting = term.length >= 2 && (searching || activeQuery != term)
            val pageable = sources.filter { it.id in morePages && (sourceFilter == null || it.id == sourceFilter) }
                .sortedByDescending { it.name.contains("batcave", ignoreCase = true) }
            if (term.length < 2) {
                item(key = "arc-search-minimum") {
                    InkShelf2EmptyShelf("Enter at least two characters to search.")
                }
            } else {
                if (resultTab == ArcSearchTab.ALL || resultTab == ArcSearchTab.SERIES) {
                    if (sources.isEmpty()) {
                        item(key = "arc-search-source-setup") {
                            ArcEmptyAction("No comic sources enabled",
                                "Set up a source to find readable series. You can still browse characters and guides.",
                                "Set Up Sources", onSetUpSources)
                        }
                    } else if (waiting && series.isEmpty()) {
                        item(key = "arc-search-wait") { InkShelf2SkeletonShelf("Finding series…") }
                    } else if (error != null || (foundQuery == term && found?.let { it.failedSources > 0 && it.failedSources >= it.searchedSources } == true)) {
                        item(key = "arc-search-retry") {
                            InkShelf2RetryCard("Sources unavailable", error ?: "Your comic sources did not respond.",
                                onRetry = { searchRetry += 1 }, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    } else if (resultTab == ArcSearchTab.SERIES && series.isEmpty()) {
                        item(key = "arc-search-no-series") { InkShelf2EmptyShelf("No series found in your installed sources.") }
                    }
                }
                when (resultTab) {
                    ArcSearchTab.ALL -> {
                        if (people.isNotEmpty()) item(key = "arc-search-character-shelf") {
                            DiscoverSeeAllHeading("Characters") { selectResultTab(ArcSearchTab.CHARACTERS) }
                            ArcSearchPortraitShelf(people.take(10), onPerson)
                        }
                        if (series.isNotEmpty()) item(key = "arc-search-series-shelf") {
                            DiscoverSeeAllHeading("Series") { selectResultTab(ArcSearchTab.SERIES) }
                            if (guides.isNotEmpty()) {
                                ArcComicCoverShelf(wideCoverWidth = 118.dp) { width ->
                                    items(series.take(10), key = { "${it.manga.source}:${it.manga.url}" }) { result ->
                                        ArcSearchSeriesCard(result, Modifier.width(width), onSeries)
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    arcAllSeriesPreviewRows(series, guides).forEach { row ->
                                        ArcSearchGridRow(row, 2) { result, modifier ->
                                            ArcSearchSeriesCard(result, modifier, onSeries)
                                        }
                                    }
                                }
                            }
                        }
                        if (featuringCharacter != null && featuringSeries.isNotEmpty()) item(key = "arc-search-featuring") {
                            InkShelf2SectionHeading("Featuring " + featuringCharacter.name, showSeeAll = false, onClick = null)
                            ArcComicCoverShelf(wideCoverWidth = 118.dp) { width ->
                                items(featuringSeries, key = { "${it.manga.source}:${it.manga.url}" }) { result ->
                                    ArcSearchSeriesCard(result, Modifier.width(width), onSeries)
                                }
                            }
                        }
                        if (guides.isNotEmpty()) item(key = "arc-search-guide-shelf") {
                            DiscoverSeeAllHeading("Events & Guides") { selectResultTab(ArcSearchTab.GUIDES) }
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(guides.take(10), key = { it.key }) { guide ->
                                    ArcSearchGuideTile(guide, Modifier.width(208.dp), onGuide)
                                }
                            }
                        }
                        if (series.isEmpty() && people.isEmpty() && guides.isEmpty() &&
                            foundQuery == term && !waiting && found?.let { it.failedSources < it.searchedSources } == true) {
                            item(key = "arc-search-empty") {
                                InkShelf2EmptyShelf("No matches. Try a shorter title or another spelling.")
                            }
                        }
                    }
                    ArcSearchTab.SERIES -> {
                        val failed = if (foundQuery == term) found?.failedSources ?: 0 else 0
                        if (series.isNotEmpty() && failed > 0) item(key = "arc-search-partial") {
                            InkShelf2TextAction("$failed source(s) missed · Retry", { searchRetry += 1 },
                                modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        if (series.isNotEmpty()) {
                            item(key = "arc-search-series-filters") {
                                ArcSearchFilters(series, sourceFilter, yearFilter, filtered.size,
                                    { sourceFilter = it }, { yearFilter = it },
                                    { sourceFilter = null; yearFilter = null })
                            }
                            if (filtered.isEmpty()) item(key = "arc-search-filtered-empty") {
                                InkShelf2EmptyShelf("No series match these filters.")
                            }
                            items(filtered.chunked(3), key = { "${it.first().manga.source}:${it.first().manga.url}" }) { row ->
                                ArcSearchGridRow(row, 3) { result, modifier -> ArcSearchSeriesCard(result, modifier, onSeries) }
                            }
                        }
                        if (foundQuery == term && pageable.isNotEmpty()) item(key = "arc-search-more") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                                items(pageable, key = { it.id }) { source ->
                                    TextButton(enabled = loadingMoreSource == null && !searching,
                                        onClick = { loadingMoreSource = source.id }) {
                                        Text(when (source.id) {
                                            loadingMoreSource -> "Loading…"
                                            moreSearchError -> "Retry ${source.name}"
                                            else -> "More from ${source.name}"
                                        }, color = InkShelf2Colors.AccentLight)
                                    }
                                }
                            }
                        }
                    }
                    ArcSearchTab.CHARACTERS -> {
                        if (people.isEmpty()) item(key = "arc-search-no-people") {
                            InkShelf2EmptyShelf("No characters match this search.")
                        }
                        items(people.chunked(3), key = { "person:" + it.first().id }) { row ->
                            ArcSearchGridRow(row, 3) { person, modifier -> ArcSearchPortraitCard(person, modifier, onPerson) }
                        }
                    }
                    ArcSearchTab.GUIDES -> {
                        if (guides.isEmpty()) item(key = "arc-search-no-guides") {
                            InkShelf2EmptyShelf("No events or reading guides match this search.")
                        }
                        items(guides.chunked(2), key = { it.first().key }) { row ->
                            ArcSearchGridRow(row, 2) { guide, modifier -> ArcSearchGuideTile(guide, modifier, onGuide) }
                        }
                    }
                }
            }
        } else if (query.isNotBlank()) {
            item(key = "search-summary") {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    if (guideIssueTarget != null) {
                        Text(
                            "FIND THIS GUIDE ISSUE",
                            color = InkShelf2Colors.AccentLight,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            guideIssueTarget.displayName,
                            color = InkShelf2Colors.Text,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (guideIssueTarget.yearBegan != null)
                                "Matching publication year first. Unlabelled editions need checking."
                            else "Metron has no year for this issue. Check the edition before reading.",
                            color = InkShelf2Colors.Muted,
                            fontSize = 12.sp,
                        )
                        TextButton(onClick = onClearGuideTarget) {
                            Text("Exit guide search", color = InkShelf2Colors.AccentLight)
                        }
                        Spacer(Modifier.height(5.dp))
                    }
                    Text("Search Installed Sources", color = InkShelf2Colors.Text,
                        fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    when {
                        sources.isEmpty() -> ArcEmptyAction(
                            "No comic sources enabled",
                            "Set up a source to search for readable comics, or enable an existing one.",
                            "Set Up Sources", onSetUpSources, modifier = Modifier,
                        )
                        query.trim().length < 2 -> Text(
                            "Enter at least 2 characters to search your extensions.",
                            color = InkShelf2Colors.Muted, fontSize = 13.sp,
                        )
                        searching -> Row(verticalAlignment = Alignment.CenterVertically) {
                            InkShelf2LoadingIndicator(
                                modifier = Modifier.size(17.dp),
                                color = InkShelf2Colors.AccentLight,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(9.dp))
                            Text("Searching ${sources.size} comic sources…",
                                color = InkShelf2Colors.Muted, fontSize = 12.sp)
                        }
                        error != null -> InkShelf2RetryCard(
                            title = "Search unavailable",
                            message = error.orEmpty(),
                            onRetry = { searchRetry += 1 },
                        )
                        found != null -> {
                            val result = found!!
                            Text(
                                "${result.results.size} comics from ${result.searchedSources - result.failedSources}" +
                                    " of ${result.searchedSources} sources",
                                color = InkShelf2Colors.Muted,
                                fontSize = 12.sp,
                            )
                            if (result.failedSources > 0) {
                                val allFailed = result.failedSources >= result.searchedSources
                                InkShelf2RetryCard(
                                    title = if (allFailed) "Sources unavailable" else "Some sources unavailable",
                                    message = if (allFailed)
                                        "None of your sources responded. Check your connection or source availability."
                                    else "${result.failedSources} source(s) did not respond. Available results are shown below.",
                                    onRetry = { searchRetry += 1 },
                                )
                            }
                        }
                    }
                }
            }
            val comics = found?.results.orEmpty()
            val matchingComics = comics.filter { result ->
                (sourceFilter == null || result.manga.source == sourceFilter) &&
                    (yearFilter == null || InkShelf2GuideEdition.year(result.manga.title) == yearFilter)
            }
            if (guideIssueTarget == null && comics.isNotEmpty()) {
                item(key = "search-filters") {
                    ArcSearchFilters(
                        results = comics,
                        source = sourceFilter,
                        year = yearFilter,
                        count = matchingComics.size,
                        onSource = { sourceFilter = it },
                        onYear = { yearFilter = it },
                        onClear = { sourceFilter = null; yearFilter = null },
                    )
                }
                if (matchingComics.isEmpty()) {
                    item(key = "filtered-empty") {
                        ArcEmptyAction("No matching results", "Your search returned comics, but none match these filters.",
                            "Clear Filters", { sourceFilter = null; yearFilter = null })
                    }
                }
            }
            if (searching && comics.isEmpty()) {
                item(key = "search-skeleton") { InkShelf2SkeletonShelf() }
            }
            val matchedEditions = if (guideIssueTarget == null) emptyList()
                else comics.filter {
                    InkShelf2GuideEdition.classify(guideIssueTarget, it.manga.title) ==
                        InkShelf2GuideEdition.Match.MATCHING
                }
            val unverifiedEditions = if (guideIssueTarget == null) emptyList()
                else comics.filter {
                    InkShelf2GuideEdition.classify(guideIssueTarget, it.manga.title) ==
                        InkShelf2GuideEdition.Match.UNVERIFIED
                }
            val otherEditions = if (guideIssueTarget == null) emptyList()
                else comics.filter {
                    InkShelf2GuideEdition.classify(guideIssueTarget, it.manga.title) in setOf(
                        InkShelf2GuideEdition.Match.OTHER_RUN,
                        InkShelf2GuideEdition.Match.OTHER_TITLE,
                    )
                }
            val visibleComics = if (guideIssueTarget == null) matchingComics else
                matchedEditions + unverifiedEditions +
                    (if (showOtherGuideEditions) otherEditions else emptyList())
            if (guideIssueTarget != null && comics.isNotEmpty()) {
                item(key = "guide-edition-totals") {
                    Text(
                        matchedEditions.size.toString() + " matching • " +
                            unverifiedEditions.size + " unverified • " +
                            otherEditions.size + " other editions",
                        color = InkShelf2Colors.AccentLight,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 17.dp, vertical = 6.dp),
                    )
                }
            }
            if (!searching && error == null && comics.isEmpty() && query.length >= 2 &&
                foundQuery.equals(query.trim(), ignoreCase = true) &&
                found?.let { it.failedSources < it.searchedSources } == true) {
                item(key = "search-empty") {
                    ArcEmptyAction("No comics found", "Try a shorter title, a different spelling or another series.",
                        "Edit Search", {
                            scope.launch {
                                scroll.scrollToItem(0)
                                // Let the header re-enter composition before requesting focus.
                                delay(100L)
                                runCatching { focusRequester.requestFocus() }
                                keyboard?.show()
                            }
                        })
                }
            }
            if (guideIssueTarget != null &&
                matchedEditions.isEmpty() && unverifiedEditions.isEmpty() &&
                otherEditions.isNotEmpty() && !showOtherGuideEditions
            ) {
                item(key = "guide-no-safe-match") {
                    Text(
                        "No matching or verifiable editions were found. " +
                            "Other years are hidden to avoid opening the wrong run.",
                        color = InkShelf2Colors.Muted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 17.dp, vertical = 10.dp),
                    )
                }
            }
            items(
                items = visibleComics.chunked(3),
                key = { row -> row.first().manga.source.toString() + ":" + row.first().manga.url },
            ) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    row.forEach { result ->
                        Column(
                            modifier = Modifier.weight(1f)
                                .clickable { rememberSearch(query); onOpenSearchResult(result.manga) },
                        ) {
                            InkShelf2LoadingArtwork(
                                model = result.manga,
                                contentDescription = "Open ${result.manga.title}",
                                modifier = Modifier.fillMaxWidth().aspectRatio(0.71f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .border(
                                        1.dp,
                                        InkShelf2Colors.Border.copy(alpha = 0.7f),
                                        RoundedCornerShape(9.dp),
                                    ),
                                contentScale = ContentScale.Crop,
                            )
                            Text(
                                result.manga.title,
                                color = InkShelf2Colors.Text,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                result.sourceName,
                                color = InkShelf2Colors.AccentLight,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (guideIssueTarget != null) {
                                val match = InkShelf2GuideEdition.classify(
                                    guideIssueTarget, result.manga.title,
                                )
                                val badge = when (match) {
                                    InkShelf2GuideEdition.Match.MATCHING -> "MATCHING RUN"
                                    InkShelf2GuideEdition.Match.UNVERIFIED -> "CHECK YEAR"
                                    InkShelf2GuideEdition.Match.OTHER_RUN -> "DIFFERENT YEAR"
                                    InkShelf2GuideEdition.Match.OTHER_TITLE -> "OTHER TITLE"
                                }
                                Text(
                                    badge + (InkShelf2GuideEdition.year(result.manga.title)
                                        ?.let { " · $it" } ?: ""),
                                    color = if (match == InkShelf2GuideEdition.Match.MATCHING)
                                        InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "VIEW SERIES ISSUES",
                                    color = InkShelf2Colors.AccentLight,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onOpen(result.manga) },
                                )
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (guideIssueTarget == null && foundQuery == query.trim()) {
                val pageable = sources.filter { it.id in morePages && (sourceFilter == null || it.id == sourceFilter) }
                    .sortedByDescending { it.name.contains("batcave", ignoreCase = true) }
                if (pageable.isNotEmpty()) {
                    item(key = "load-more-search-results") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
                            items(pageable, key = { it.id }) { source ->
                                TextButton(
                                    enabled = loadingMoreSource == null && !searching,
                                    onClick = { loadingMoreSource = source.id },
                                ) {
                                    Text(
                                        when (source.id) {
                                            loadingMoreSource -> "Loading…"
                                            moreSearchError -> "Retry ${source.name}"
                                            else -> "More from ${source.name}"
                                        },
                                        color = InkShelf2Colors.AccentLight,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (guideIssueTarget != null && otherEditions.isNotEmpty()) {
                item(key = "guide-other-editions-toggle") {
                    TextButton(
                        onClick = { showOtherGuideEditions = !showOtherGuideEditions },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Text(
                            if (showOtherGuideEditions) "Hide other editions"
                            else "Show " + otherEditions.size + " other editions",
                            color = InkShelf2Colors.AccentLight,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        } else if (exploreLanding) {
            val browseCharacters = ArcCharacters.characters
            val openGuide: (ArcSearchGuideCard) -> Unit = { guide ->
                when {
                    guide.characterId != null -> onSearchCharacterGuide(guide.characterId)
                    guide.guideId != null -> onSearchGuide(guide.guideId)
                    else -> activeSpotlightId = guide.spotlightId
                }
            }
            when (resultTab) {
                ArcSearchTab.ALL, ArcSearchTab.SERIES -> {
                    item(key = "arc-explore-categories") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            InkShelf2SectionHeading("Browse", onClick = null)
                            ArcSearchGridRow(listOf("Series", "Characters"), 2) { category, modifier ->
                                ArcSearchBrowseTile(category, modifier,
                                    if (category == "Series") trendingPreview.firstOrNull()?.thumbnail_url else null) {
                                    if (category == "Series") onSeeAll("Browse All")
                                    else selectResultTab(ArcSearchTab.CHARACTERS)
                                }
                            }
                            ArcSearchGridRow(listOf("Events & Guides"), 2) { category, modifier ->
                                ArcSearchBrowseTile(category, modifier, rememberArcSearchGuideArtwork(browseGuides.firstOrNull())) {
                                    selectResultTab(ArcSearchTab.GUIDES)
                                }
                            }
                        }
                    }
                    if (sources.isEmpty()) item(key = "arc-explore-setup") {
                        ArcEmptyAction("Get ready to read", "Enable a comic source to find readable series.",
                            "Set Up Sources", onSetUpSources)
                    }
                }
                ArcSearchTab.CHARACTERS -> items(browseCharacters.chunked(3), key = { "browse:" + it.first().id }) { row ->
                    ArcSearchGridRow(row, 3) { person, modifier -> ArcSearchPortraitCard(person, modifier, ::browseCategoryCharacter) }
                }
                ArcSearchTab.GUIDES -> {
                    if (browseGuides.isEmpty()) item(key = "arc-browse-no-guides") {
                        InkShelf2EmptyShelf("No events or guides are available yet.")
                    }
                    items(browseGuides.chunked(2), key = { it.first().key }) { row ->
                        ArcSearchGridRow(row, 2) { guide, modifier -> ArcSearchGuideTile(guide, modifier, openGuide) }
                    }
                }
            }
        } else if (sources.isEmpty()) {
            item(key = "no-sources") {
                ArcEmptyAction("Get ready to discover comics",
                    "ARC needs an enabled comic source to find readable comics and build recommendations.",
                    "Set Up Sources", onSetUpSources)
            }
        } else {
            // Fixed item indices keep mock-up category shortcuts functional.
            item(key = "trending-hero") {
                val christmas = christmasSpotlight
                val daily = dailySpotlight
                if (christmas != null) {
                    InkShelf2SpotlightCard(
                        eyebrow = "CHRISTMAS COMICS",
                        title = christmas.title,
                        subtitle = "${christmas.series.size} festive reads",
                        artwork = christmas.artworkUrl,
                        actionLabel = "See Christmas picks",
                        onOpen = {
                            activeSpotlightId = christmas.id
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                        },
                    )
                } else if (daily != null) {
                    InkShelf2SpotlightCard(
                        eyebrow = "DAILY SPOTLIGHT",
                        title = daily.comic.title,
                        subtitle = daily.shelf.label,
                        artwork = daily.comic.thumbnail_url,
                        actionLabel = "View Comic",
                        onOpen = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            onOpen(daily.comic)
                        },
                    )
                } else if (curatedLoading || refreshingDiscover) {
                    InkShelf2SkeletonShelf("Finding today’s spotlight…")
                } else {
                    InkShelf2EmptyShelf("Today's spotlight will appear when a comic is available.")
                }
            }
            item(key = "shortcuts") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val shortcuts = listOf(
                        Triple("Pulse", Icons.Outlined.ShowChart, onPulse),
                        Triple("Comic Scan", Icons.Outlined.QrCodeScanner, onComicScan),
                        Triple("Beyond the Panel", Icons.Outlined.PlayCircleOutline, onBeyondPanels),
                        Triple("Release Radar", Icons.Outlined.DateRange, onReleaseRadar),
                    )
                    shortcuts.forEach { (label, image, action) ->
                        Column(
                            modifier = Modifier.weight(1f).clickable(onClick = action).padding(horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier.size(45.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(InkShelf2Colors.SurfaceRaised)
                                    .border(
                                        1.dp,
                                        InkShelf2Colors.Border.copy(alpha = 0.75f),
                                        RoundedCornerShape(13.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(image, contentDescription = null,
                                    modifier = Modifier.size(23.dp), tint = InkShelf2Colors.AccentLight)
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(label, color = InkShelf2Colors.Text, fontSize = 10.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            item(key = "collections") {
                InkShelf2SectionHeading("Collections", onClick = if (curatedLoading && curatedShelves.isEmpty()) null else { { onSeeAll("Browse All") } })
                Spacer(Modifier.height(8.dp))
                if (curated.isEmpty()) {
                    if (curatedLoading) InkShelf2SkeletonShelf("Preparing collections…")
                    else InkShelf2EmptyShelf("Collections will appear when suitable comics are available.")
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(curated, key = { it.title }) { collection ->
                            Box(
                                modifier = Modifier.width(160.dp).height(112.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .clickable { onSeeAll(collection.title) },
                            ) {
                                AsyncImage(
                                    model = collectionArt[collection.title],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                                Box(
                                    modifier = Modifier.fillMaxSize().background(
                                        Brush.verticalGradient(
                                            listOf(InkShelf2Colors.Background.copy(alpha = 0.2f), InkShelf2Colors.Background.copy(alpha = 0.94f)),
                                        ),
                                    ),
                                )
                                Column(modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                                    Text(collection.title, color = InkShelf2Colors.Text, fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold, maxLines = 2)
                                    Text("${collection.comics.size} comics", color = InkShelf2Colors.AccentLight,
                                        fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
            item(key = "new") {
                DiscoverSeeAllHeading("New This Week", onClick = { onSeeAll("New This Week") })
                Spacer(Modifier.height(7.dp))
                if (newestPreview.isEmpty() && refreshingDiscover) InkShelf2SkeletonShelf()
                else DiscoverShelf(newestPreview, onOpen)
            }
            item(key = "recommended") {
                DiscoverSeeAllHeading("Picks for You", onClick = { onSeeAll("Picks for You") })
                Spacer(Modifier.height(7.dp))
                picksMessage?.let { message ->
                    Text(
                        message,
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = InkShelf2Colors.Muted,
                        fontSize = 12.sp,
                    )
                }
                if (personalPicks.isEmpty()) {
                    if (refreshingPicks || refreshingDiscover) {
                        InkShelf2SkeletonShelf("Finding comics based on your reading…")
                    } else {
                        InkShelf2EmptyShelf(
                            if (enabledSourceIds.isEmpty()) "Enable a comic extension to get personal recommendations."
                            else "No personal picks yet. Refresh Discover to find some.",
                        )
                    }
                } else {
                    DiscoverPersonalShelf(personalPreview, onOpen)
                }
            }
            if (acclaimed != null) {
                item(key = "critically-acclaimed") {
                    DiscoverSeeAllHeading("Critically Acclaimed", onClick = { onSeeAll("Critically Acclaimed") })
                    Spacer(Modifier.height(7.dp))
                    DiscoverShelf(acclaimedPreview, onOpen)
                }
            }
            if (hiddenGems != null) {
                item(key = "hidden-gems") {
                    DiscoverSeeAllHeading("Hidden Gems", onClick = { onSeeAll("Hidden Gems") })
                    Spacer(Modifier.height(7.dp))
                    DiscoverShelf(hiddenPreview, onOpen)
                }
            }
            item(key = "trending-shelf") {
                DiscoverSeeAllHeading("Trending Now", onClick = { onSeeAll("Trending Right Now") })
                Spacer(Modifier.height(7.dp))
                if (trendingPreview.isEmpty() && refreshingDiscover) InkShelf2SkeletonShelf()
                else DiscoverShelf(trendingPreview, onOpen)
            }
        }
        item { Spacer(Modifier.height(6.dp)) }
    }
        if (query.isBlank() && guideIssueTarget == null && !exploreLanding) {
            PullRefreshIndicator(
                refreshing = refreshingDiscover || refreshingSpotlight || refreshingPicks,
                state = spotlightPullRefresh,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = padding.calculateTopPadding()),
                backgroundColor = InkShelf2Colors.SurfaceRaised,
                contentColor = InkShelf2Colors.AccentLight,
            )
        }
    }
}

/** Visible See all action for Discover shelves, without changing Home's approved arrows. */
@Composable
private fun DiscoverSeeAllHeading(title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = InkShelf2Colors.Text,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
        Row(
            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("See all", color = InkShelf2Colors.AccentLight, fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(3.dp))
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = "See all " + title,
                tint = InkShelf2Colors.AccentLight,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun DiscoverShelf(comics: List<Manga>, onOpen: (Manga) -> Unit) {
    if (comics.isEmpty()) {
        InkShelf2EmptyShelf("No comics available in this shelf yet.")
        return
    }
    ArcComicCoverShelf(wideCoverWidth = 105.dp) { coverWidth ->
        items(comics, key = { "${it.source}:${it.url}" }) { comic ->
            InkShelf2CoverCard(
                imageModel = comic,
                title = comic.title,
                onClick = { onOpen(comic) },
                width = coverWidth,
                libraryShape = true,
            )
        }
    }
}


/** Personal picks preserve the existing horizontal shelf, with transparent reasons. */
@Composable
private fun DiscoverPersonalShelf(
    picks: List<InkShelf2Engine.PersonalPick>,
    onOpen: (Manga) -> Unit,
) {
    var explanation by remember { mutableStateOf<InkShelf2Engine.PersonalPick?>(null) }
    explanation?.let { pick ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { explanation = null },
            title = { Text("Why ${pick.manga.title}?", color = InkShelf2Colors.Text) },
            text = {
                Text(
                    pick.reason.substringAfter(" • ", pick.reason)
                        .ifBlank { "Suggested from your library and recent reading." },
                    color = InkShelf2Colors.Text,
                )
            },
            confirmButton = {
                TextButton(onClick = { explanation = null }) {
                    Text("Close", color = InkShelf2Colors.AccentLight)
                }
            },
        )
    }
    val shelfInset = 16.dp
    val coverGap = 10.dp
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val coverWidth = arcComicShelfWidth(maxWidth, 118.dp, coverGap, shelfInset)
        LazyRow(
            contentPadding = PaddingValues(horizontal = shelfInset),
            horizontalArrangement = Arrangement.spacedBy(coverGap),
        ) {
            items(picks, key = { "${it.manga.source}:${it.manga.url}" }) { pick ->
                Column(modifier = Modifier.width(coverWidth)) {
                    InkShelf2LoadingArtwork(
                        model = pick.manga,
                        contentDescription = "Open ${pick.manga.title}",
                        modifier = Modifier.fillMaxWidth().aspectRatio(0.71f)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { onOpen(pick.manga) },
                        contentScale = ContentScale.Crop,
                    )
                    Text(
                        pick.manga.title,
                        modifier = Modifier.padding(top = 5.dp).clickable { onOpen(pick.manga) },
                        color = InkShelf2Colors.Text,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val kind = pick.reason.substringBefore(" • ").trim()
                        .ifBlank { "Personal pick" }
                    Text(
                        kind,
                        modifier = Modifier.padding(top = 3.dp),
                        color = InkShelf2Colors.AccentLight,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "Why this?",
                        modifier = Modifier.clip(RoundedCornerShape(5.dp))
                            .clickable { explanation = pick }
                            .padding(vertical = 5.dp),
                        color = InkShelf2Colors.Muted,
                        fontSize = 10.sp,
                    )
                }
            }
        }
    }
}


/** Filter only locally returned results. No metadata guesses or extra source requests. */
@Composable
private fun ArcSearchFilters(
    results: List<InkShelf2SourcesEngine.SourceResult>,
    source: Long?,
    year: Int?,
    count: Int,
    onSource: (Long?) -> Unit,
    onYear: (Int?) -> Unit,
    onClear: () -> Unit,
) {
    val sourceOptions = remember(results) { results.distinctBy { it.manga.source }.sortedBy { it.sourceName } }
    val years = remember(results) { results.mapNotNull { InkShelf2GuideEdition.year(it.manga.title) }.distinct().sortedDescending() }
    var sourceOpen by remember { mutableStateOf(false) }
    var yearOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                FilterChip(
                    selected = source != null, onClick = { sourceOpen = true },
                    label = { Text(sourceOptions.firstOrNull { it.manga.source == source }?.sourceName
                        ?: "All sources", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                DropdownMenu(expanded = sourceOpen, onDismissRequest = { sourceOpen = false }) {
                    DropdownMenuItem(text = { Text("All sources") }, onClick = { onSource(null); sourceOpen = false })
                    sourceOptions.forEach { result ->
                        DropdownMenuItem(text = { Text(result.sourceName) },
                            onClick = { onSource(result.manga.source); sourceOpen = false })
                    }
                }
            }
            if (years.isNotEmpty()) {
                Box {
                    FilterChip(selected = year != null, onClick = { yearOpen = true },
                        label = { Text(year?.toString() ?: "All years") })
                    DropdownMenu(expanded = yearOpen, onDismissRequest = { yearOpen = false }) {
                        DropdownMenuItem(text = { Text("All years") }, onClick = { onYear(null); yearOpen = false })
                        years.forEach { value ->
                            DropdownMenuItem(text = { Text(value.toString()) },
                                onClick = { onYear(value); yearOpen = false })
                        }
                    }
                }
            }
            if (source != null || year != null) {
                TextButton(onClick = onClear) { Text("Reset") }
            }
        }
        Text("Showing $count of ${results.size} results", color = InkShelf2Colors.Muted, fontSize = 12.sp)
    }
}


private val arcRelatedPunctuation = Regex("""[^\p{L}\p{N}]+""")
private fun arcRelatedKey(value: String): String =
    value.lowercase(java.util.Locale.ROOT).replace(arcRelatedPunctuation, " ").trim()

internal fun <T> arcRelatedMatches(query: String, candidates: List<T>, names: (T) -> List<String>): List<T> {
    val key = arcRelatedKey(query)
    if (key.length < 2) return emptyList()
    return candidates.mapNotNull { candidate ->
        val score = names(candidate).maxOfOrNull { label ->
            val name = arcRelatedKey(label)
            when {
                key == name -> 3
                name.startsWith("$key ") -> 2
                " $key " in " $name " -> 1
                else -> 0
            }
        } ?: 0
        if (score == 0) null else candidate to score
    }.sortedByDescending { it.second }.take(6).map { it.first }
}
