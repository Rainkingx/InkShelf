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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.font.FontFamily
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
    val shape = RoundedCornerShape(if (InkShelf2Themes.metallicSkin != null) 8.dp else 24.dp)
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
        Text(arcUiLabel("Search comics, characters, events…"), color = InkShelf2Colors.Muted,
            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Direct matches first, followed by verified character picks that are not already visible. */
internal fun arcUnifiedSearchSeries(
    direct: List<InkShelf2SourcesEngine.SourceResult>,
    related: List<InkShelf2SourcesEngine.SourceResult>,
): List<InkShelf2SourcesEngine.SourceResult> =
    (direct + related).distinctBy { it.manga.source to it.manga.url }


// Editorial collections are deliberately small and edition-specific; the existing
// Spotlight reader resolves source-backed titles and never creates fake comics.
internal object ArcCreatorSpotlights {
    private fun collection(id: String, title: String, label: String, summary: String,
        url: String, terms: List<String>, art: String, series: List<InkShelf2Spotlight.Series>) =
        InkShelf2Spotlight.Event("creator-$id", title, "Marvel, DC & Indie", label, summary,
            url, "2026-12-27", "2099-12-31", terms, series, art)

    val all = listOf(
        collection("miller", "Frank Miller", "THE DARK KNIGHT AND BEYOND",
            "From Gotham to Hell's Kitchen and beyond, Miller's noir storytelling and bold visual approach helped reshape superhero comics. Explore these collaborations and creator-owned stories.",
            "https://www.dc.com/talent/frank-miller", listOf("frank miller", "dark knight returns", "born again"),
            "https://static.dc.com/2026-02/BMTDKR40th_House-Ad_2Page.jpg",
            listOf(
                InkShelf2Spotlight.Series("dkr", "Batman: The Dark Knight Returns", 1986,
                    "An older Bruce Wayne returns to a troubled Gotham. Miller, Klaus Janson and Lynn Varley reinvent the superhero epic.", "#1–4", listOf("The Dark Knight Returns", "Batman The Dark Knight Returns", "Batman: The Dark Knight"), artworkUrl = "https://static.dc.com/dc/files/default_images/1278_400x600.jpg?w=160"),
                InkShelf2Spotlight.Series("born-again", "Daredevil: Born Again", 1987,
                    "Complete collected story by Miller and David Mazzucchelli, originally published in 1986 as Daredevil #227–233.", "Full collection", alternateYears = listOf(1986), displayTitle = "Daredevil: Born Again"),
                InkShelf2Spotlight.Series("year-one", "Batman: Year One", 1988,
                    "Collected edition of Miller and David Mazzucchelli's 1987 story, originally Batman #404–407.", "#1–4", alternateYears = listOf(1987), displayTitle = "Batman: Year One"),
                InkShelf2Spotlight.Series("sin-city", "Sin City", 1992,
                    "Miller's black-and-white crime noir, beginning with Marv's descent into the underworld of Basin City (mature readers).", displayTitle = "Sin City (1992–1993)"),
                InkShelf2Spotlight.Series("ronin", "Ronin", 1983,
                    "A samurai legend meets a dystopian future as Miller and Lynn Varley experiment with visual storytelling.", "#1–6"),
            )),
        collection("kirby", "Jack Kirby", "THE KING OF COMICS",
            "From Marvel's First Family to DC's Fourth World, Kirby's energetic artwork and cosmic imagination built worlds that generations of readers still explore.",
            "https://www.dc.com/talent/jack-kirby", listOf("jack kirby", "fourth world", "new gods"),
            "https://batcave.biz/uploads/characters/227.webp",
            listOf(
                InkShelf2Spotlight.Series("ff", "Fantastic Four", 1961, "Kirby and Stan Lee build the foundations of Marvel's universe, introducing Doctor Doom, Galactus, the Inhumans and Black Panther.", issues = "#1–102", aliases = listOf("The Fantastic Four")),
                InkShelf2Spotlight.Series("new-gods", "The New Gods", 1971, "Kirby's Fourth World mythology explores the conflict between New Genesis and Apokolips.", issues = "#1–11", aliases = listOf("New Gods")),
                InkShelf2Spotlight.Series("thor-jim", "Journey into Mystery", 1952, "Begin the Lee and Kirby Thor run with the God of Thunder's first appearance and early Asgardian adventures.", issues = "#83–125", group = "The Mighty Thor / Journey into Mystery", displayTitle = "Journey into Mystery (Thor, 1962–1966)"),
                InkShelf2Spotlight.Series("thor", "Thor", 1966, "Continue after the series changes title. The myths of Asgard meet cosmic science fiction.", issues = "#126–179", aliases = listOf("The Mighty Thor", "Mighty Thor"), group = "The Mighty Thor / Journey into Mystery", displayTitle = "The Mighty Thor (1966–1970)"),
                InkShelf2Spotlight.Series("mister-miracle", "Mister Miracle", 1971, "Scott Free and Big Barda escape Apokolips in Kirby's inventive Fourth World adventure.", issues = "#1–18"),
                InkShelf2Spotlight.Series("kamandi", "Kamandi: The Last Boy on Earth", 1972, "Kirby and collaborators imagine a post-apocalyptic Earth ruled by intelligent animals.", issues = "#1–40", aliases = listOf("Kamandi, the Last Boy on Earth", "Kamandi", "Kamandi The Last Boy on Earth")),
            )),
        collection("moore", "Alan Moore", "BEYOND THE SUPERHERO",
            "Moore's collaborations with artists explore the limits of the superhero genre, political power and the strange corners of fantasy and horror.",
            "https://www.dc.com/talent/alan-moore", listOf("alan moore", "watchmen", "v for vendetta", "from hell"),
            "https://static.dc.com/dc/files/default_images/1462_400x600.jpg?w=160",
            listOf(
                InkShelf2Spotlight.Series("watchmen", "Watchmen", 1986, "With Dave Gibbons and John Higgins: a mystery that challenges superhero mythology.", issues = "#1–12", artworkUrl = "https://static.dc.com/dc/files/default_images/1462_400x600.jpg?w=160"),
                InkShelf2Spotlight.Series("v", "V for Vendetta", 1988, "With David Lloyd: resistance against an authoritarian state.", issues = "#1–10"),
                InkShelf2Spotlight.Series("from-hell", "From Hell", 1999, "Moore and Eddie Campbell use Victorian London to explore historical crime, power and conspiracy (mature readers).", alternateYears = listOf(1991, 2004, 2016)),
            )),
        collection("claremont", "Chris Claremont", "THE MUTANT LEGACY",
            "Claremont's character-driven stories with artists including John Byrne and Frank Miller transformed Marvel's mutants. Start with these landmark stories.",
            "https://share.marvel.com/comics/discover/2361/celebrate-60-years-of-the-x-men",
            listOf("chris claremont", "x-men", "phoenix", "brood saga"),
            "https://raw.githubusercontent.com/Rainkingx/Arc-artwork-/main/wolverine.webp?v=2",
            listOf(
                InkShelf2Spotlight.Series("phoenix", "X-Men", 1963, "Jean Grey's cosmic evolution and the Shi'ar conflict transform the team's adventures.", issues = "#101–108", aliases = listOf("Uncanny X-Men", "The Uncanny X-Men"), displayTitle = "The Phoenix Saga (1976–1977)"),
                InkShelf2Spotlight.Series("dark-phoenix", "X-Men", 1963, "Claremont and John Byrne tell the story of the Hellfire Club and Jean Grey's tragic fall.", issues = "#129–137", aliases = listOf("Uncanny X-Men", "The Uncanny X-Men"), displayTitle = "The Dark Phoenix Saga (1980)"),
                InkShelf2Spotlight.Series("brood", "X-Men", 1963, "Claremont with Dave Cockrum and Paul Smith combines alien horror with mutant adventure.", issues = "#154–167", aliases = listOf("Uncanny X-Men", "The Uncanny X-Men"), displayTitle = "The Brood Saga (1982–1983)"),
            )),
    )
}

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
    var creatorFeatured by remember { mutableStateOf(emptyList<InkShelf2SourcesEngine.SourceResult>()) }
    val context = LocalContext.current
    var spotlightDay by remember { mutableStateOf(LocalDate.now(ZoneOffset.UTC)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            spotlightDay = LocalDate.now(ZoneOffset.UTC)
        }
    }
    // Dev-only date preview lets the tester see every category without changing
    // the phone clock, holiday content, or the real saved spotlight rotation.
    var spotlightPreviewOffset by rememberSaveable { mutableStateOf(-1) }
    val spotlightPreview = eu.kanade.tachiyomi.BuildConfig.FLAVOR == "dev" && spotlightPreviewOffset >= 0
    val editorialDay = if (spotlightPreview) LocalDate.of(2026, 12, 27).plusDays(spotlightPreviewOffset.toLong()) else spotlightDay
    val editorialSlot = remember(editorialDay) { ArcDiscoverSpotlightRotation.editorialSlot(editorialDay) }
    val creatorSpotlight = remember(editorialSlot) {
        ArcDiscoverSpotlightRotation.editorialPick(ArcCreatorSpotlights.all, editorialSlot.cycle)
    }
    val characterSpotlight = remember(editorialSlot) {
        val roster = ArcCharacters.characters
        val ordered = roster.filter { it.id == "doom" } + roster.filterNot { it.id == "doom" }
        ArcDiscoverSpotlightRotation.editorialPick(ordered, editorialSlot.cycle)
    }
    val themeSpotlight = remember(editorialSlot) {
        ArcDiscoverSpotlightRotation.editorialPick(ArcThemeSpotlights.all, editorialSlot.cycle)
    }
    var characterSpotlightArt by remember(characterSpotlight?.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(characterSpotlight?.id, editorialSlot.category) {
        if (editorialSlot.category == ArcDiscoverSpotlightRotation.EditorialCategory.CHARACTER) {
            characterSpotlight?.let { character ->
                characterSpotlightArt = ArcRemotePortraits.portrait(context, character.id)
                    ?: ArcCharacters.cardProfile(context, character)?.image
            }
        }
    }
    val christmasSpotlight = remember(context, spotlightDay, spotlightEvents, spotlightPreview) {
        if (!spotlightPreview && ArcDiscoverSpotlightRotation.isChristmas(spotlightDay)) {
            InkShelf2Spotlight.bundledChristmas(context, spotlightDay.toString())
                ?: spotlightEvents.firstOrNull { it.id == "comic-christmas" && spotlightDay.toString() in it.featuredFrom..it.expires }
        } else null
    }
    val activeSpotlight = christmasSpotlight?.takeIf { it.id == activeSpotlightId }
        ?: ArcCreatorSpotlights.all.firstOrNull { it.id == activeSpotlightId }
        ?: ArcThemeSpotlights.all.firstOrNull { it.id == activeSpotlightId }
        ?: spotlightEvents.firstOrNull { it.id == activeSpotlightId }
    val searchHistory = remember(context) { ArcSearchHistory(context) }
    var recentSearches by remember { mutableStateOf(searchHistory.read()) }
    var searchFocused by remember { mutableStateOf(false) }
    val exploreLanding = searchFocusToken > 0 && guideIssueTarget == null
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
        scope.launch { scroll.scrollToItem(0) }
    }

    fun clearSearchQuery() {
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
        // An empty explicit Search is ready to type; opening a prefilled search or guide
        // issue preserves its existing no-keyboard behaviour.
        if (exploreLanding && query.isBlank()) {
            delay(120L)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        }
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
        creatorFeatured = emptyList()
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
            if (guideIssueTarget == null) {
                arcCreatorForSearch(completedQuery)?.let { creator ->
                    creatorFeatured = arcResolveCreatorSeries(engine, sources, creator, results.results)
                }
            }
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
            val nextResults = next.comics.map { InkShelf2SourcesEngine.SourceResult(it, source.name) }
            val creator = if (guideIssueTarget == null) arcCreatorForSearch(currentQuery) else null
            val relevant = if (creator == null) nextResults else nextResults.filter { arcCreatorRelated(creator, it) }
            val combined = (previous.results + relevant).distinctBy { "${it.manga.source}:${it.manga.url}" }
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
            // Keep the source-balanced feed order for the numbered preview; never invent a global popularity ranking.
            val trendingCards = trending.take(10)
            val art = curated.associate { collection ->
                collection.title to previews.select(collection.comics, 1, { it }).firstOrNull()
            }
            DiscoverPreviews(newestCards, personalCards, acclaimedCards, hiddenCards, trendingCards, art)
        }
    val releaseBadgeIssues = arcRememberReleaseBadges(newestPreview.isNotEmpty() && query.isBlank())
    val previewCurrentRuns = remember(newest, enabledSourceIds) {
        newest.filter { it.source in enabledSourceIds && it.url.isNotBlank() && !it.thumbnail_url.isNullOrBlank() }
            .filter { InkShelf2GuideEdition.titleKey(it.title).isNotBlank() }
            .distinctBy { InkShelf2GuideEdition.titleKey(it.title) }
    }
    val dailySpotlightStore = remember(context) { ArcDiscoverSpotlightStore(context) }
    val spotlightPools = remember(newest) {
        mapOf(ArcDiscoverSpotlightRotation.Shelf.NEW_THIS_WEEK to newest)
    }
    var dailySpotlight by remember(spotlightDay, enabledSourceIds) {
        mutableStateOf<ArcDiscoverSpotlightStore.Card?>(null)
    }
    LaunchedEffect(spotlightDay, enabledSourceIds, spotlightPools, christmasSpotlight,
        curatedLoading, refreshingDiscover, query, spotlightPreview, editorialSlot.category) {
        if (!spotlightPreview && christmasSpotlight == null && query.isBlank() &&
            editorialSlot.category == ArcDiscoverSpotlightRotation.EditorialCategory.CURRENT_RUN) {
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
    val people = remember(term) { arcSearchCharacters(term) }
    val featuringCharacter = remember(term, people) { arcFeaturingCharacter(term, people) }
    var featuringSeries by remember(term, sourceIds) {
        mutableStateOf(emptyList<InkShelf2SourcesEngine.SourceResult>())
    }
    LaunchedEffect(featuringCharacter, foundQuery, term, sourceIds, series) {
        featuringSeries = emptyList()
        if (featuringCharacter != null && foundQuery == term) {
            featuringSeries = arcResolveFeaturingSeries(engine, sources, arcFeaturingMissing(featuringCharacter, series))
        }
    }
    val searchCreator = remember(term) { arcCreatorForSearch(term) }
    val guides = remember(term, searchableGuides, spotlightEvents, searchCreator) {
        if (term.isBlank()) emptyList() else arcSearchGuides(term, searchableGuides,
            spotlightEvents + listOfNotNull(searchCreator))
    }
    val unifiedSeries = remember(series, featuringSeries, creatorFeatured, searchCreator, foundQuery, term) {
        val ordinary = arcUnifiedSearchSeries(series, featuringSeries)
        if (searchCreator != null && foundQuery == term) arcCreatorRankedSeries(searchCreator, ordinary, creatorFeatured)
        else ordinary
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
                                    query = it
                                }
                                scope.launch { scroll.scrollToItem(0) }
                            },
                            placeholderText = if (guideIssueTarget == null) "Search comics, characters, events…" else "Search all comic sources",
                            onSearch = {
                                submitSearch(query)
                            },
                            modifier = Modifier.weight(1f).focusRequester(focusRequester)
                                .onFocusChanged { searchFocused = it.hasFocus },
                        )
                        if (query.isNotBlank()) {
                            IconButton(onClick = {
                                clearSearchQuery()
                                scope.launch { scroll.scrollToItem(0) }
                            }) {
                                Icon(Icons.Outlined.Close, "Clear search", tint = InkShelf2Colors.Text)
                            }
                        }
                    }
                }
                if ((searchFocused || exploreLanding) && query.isBlank() && guideIssueTarget == null && recentSearches.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(arcUiLabel("Recent searches"), color = InkShelf2Colors.Text,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { searchHistory.clear(); recentSearches = emptyList() }) {
                            Text(arcUiLabel("Clear"), color = InkShelf2Colors.AccentLight)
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

                }
            }
        } else {
            item(key = "discover-header") {
                Column {
                    searchHeader()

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
            val pageable = sources.filter { source ->
                source.id in morePages && (sourceFilter == null || source.id == sourceFilter) &&
                    (searchCreator == null || series.any { it.manga.source == source.id && arcCreatorRelated(searchCreator, it) })
            }.sortedByDescending { it.name.contains("batcave", ignoreCase = true) }
            val matchingSeries = unifiedSeries.filter { result ->
                (sourceFilter == null || result.manga.source == sourceFilter) &&
                    (yearFilter == null || InkShelf2GuideEdition.year(result.manga.title) == yearFilter)
            }
            // Use the familiar release search summary, but only report results for the current query.
            item(key = "arc-search-summary") {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(arcUiLabel("Search Installed Sources"), color = InkShelf2Colors.Text,
                        fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    when {
                        sources.isEmpty() -> ArcEmptyAction(
                            "No comic sources enabled",
                            "Set up a source to find readable comics. Characters and guides can still match.",
                            "Set Up Sources", onSetUpSources, modifier = Modifier,
                        )
                        term.length < 2 -> Text(
                            arcUiLabel("Enter at least 2 characters to search your extensions."),
                            color = InkShelf2Colors.Muted, fontSize = 13.sp,
                        )
                        waiting && unifiedSeries.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                            InkShelf2LoadingIndicator(
                                modifier = Modifier.size(17.dp),
                                color = InkShelf2Colors.AccentLight,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_searching_sources, sources.size),
                                color = InkShelf2Colors.Muted, fontSize = 12.sp)
                        }
                        error != null -> InkShelf2RetryCard(
                            title = "Search unavailable", message = error.orEmpty(),
                            onRetry = { searchRetry += 1 },
                        )
                        foundQuery == term && found != null -> {
                            val result = found!!
                            Text(
                                "${unifiedSeries.size} comics from ${result.searchedSources - result.failedSources}" +
                                    " of ${result.searchedSources} sources",
                                color = InkShelf2Colors.Muted, fontSize = 12.sp,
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
            if (term.length >= 2) {
                // Compact visual shortcuts replace the release text buttons, not the comics grid.
                if (people.isNotEmpty()) item(key = "arc-search-character-shelf") {
                    InkShelf2SectionHeading("Characters", showSeeAll = false, onClick = null)
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(people, key = { it.id }) { person ->
                            ArcSearchPortraitCard(person, Modifier.width(76.dp), onPerson)
                        }
                    }
                }
                if (guides.isNotEmpty()) item(key = "arc-search-guide-shelf") {
                    val heading = when {
                        guides.all { it.subtitle == "Event" } -> "Events"
                        guides.none { it.subtitle == "Event" } -> "Reading guides"
                        else -> "Events & reading guides"
                    }
                    InkShelf2SectionHeading(heading, showSeeAll = false, onClick = null)
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(guides, key = { it.key }) { guide ->
                            ArcSearchGuideTile(guide, Modifier.width(152.dp), onGuide)
                        }
                    }
                }
                if (unifiedSeries.isNotEmpty()) {
                    item(key = "arc-search-filters") {
                        ArcSearchFilters(
                            results = unifiedSeries, source = sourceFilter, year = yearFilter,
                            count = matchingSeries.size,
                            onSource = { sourceFilter = it }, onYear = { yearFilter = it },
                            onClear = { sourceFilter = null; yearFilter = null },
                        )
                    }
                    if (matchingSeries.isEmpty()) item(key = "arc-search-filtered-empty") {
                        ArcEmptyAction("No matching results", "Your search returned comics, but none match these filters.",
                            "Clear Filters", { sourceFilter = null; yearFilter = null })
                    }
                    items(matchingSeries.chunked(3), key = { "comic:" + it.first().manga.source + ":" + it.first().manga.url }) { row ->
                        ArcSearchGridRow(row, 3) { result, modifier -> ArcSearchSeriesCard(result, modifier, onSeries) }
                    }
                } else if (waiting && sources.isNotEmpty()) {
                    item(key = "arc-search-wait") { InkShelf2SkeletonShelf("Finding comics…") }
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
                if (unifiedSeries.isEmpty() && people.isEmpty() && guides.isEmpty() &&
                    foundQuery == term && !waiting && found?.let { it.failedSources < it.searchedSources } == true) {
                    item(key = "arc-search-empty") {
                        InkShelf2EmptyShelf("No matches. Try a shorter title or another spelling.")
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
                    Text(arcUiLabel("Search Installed Sources"), color = InkShelf2Colors.Text,
                        fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    when {
                        sources.isEmpty() -> ArcEmptyAction(
                            "No comic sources enabled",
                            "Set up a source to search for readable comics, or enable an existing one.",
                            "Set Up Sources", onSetUpSources, modifier = Modifier,
                        )
                        query.trim().length < 2 -> Text(
                            arcUiLabel("Enter at least 2 characters to search your extensions."),
                            color = InkShelf2Colors.Muted, fontSize = 13.sp,
                        )
                        searching -> Row(verticalAlignment = Alignment.CenterVertically) {
                            InkShelf2LoadingIndicator(
                                modifier = Modifier.size(17.dp),
                                color = InkShelf2Colors.AccentLight,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_searching_sources, sources.size),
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
                                modifier = Modifier.fillMaxWidth().aspectRatio(ARC_COMIC_COVER_RATIO)
                                    .clip(RoundedCornerShape(9.dp))
                                    .border(
                                        1.dp,
                                        InkShelf2Colors.Border.copy(alpha = 0.7f),
                                        RoundedCornerShape(9.dp),
                                    ),
                                contentScale = ContentScale.Fit,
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
            if (sources.isEmpty()) item(key = "arc-explore-setup") {
                ArcEmptyAction("Get ready to read", "Enable a comic source to find readable comics.",
                    "Set Up Sources", onSetUpSources)
            } else if (recentSearches.isEmpty()) item(key = "arc-search-ready") {
                InkShelf2EmptyShelf("Search for a comic title, character or event.")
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
                // Preview only: use the editorial cycle to advance through the
                // same kind of eligible titles as the live store, without
                // modifying the saved daily rotation or repeating the lead comic.
                val daily = if (spotlightPreview) {
                    ArcDiscoverSpotlightRotation.editorialPick(previewCurrentRuns, editorialSlot.cycle)?.let {
                        ArcDiscoverSpotlightStore.Card(ArcDiscoverSpotlightRotation.Shelf.NEW_THIS_WEEK, it)
                    }
                } else dailySpotlight
                val category = editorialSlot.category
                val creator = creatorSpotlight
                val character = characterSpotlight
                val theme = themeSpotlight
                Column {
                if (christmas != null) {
                    InkShelf2SpotlightCard(
                        eyebrow = "CHRISTMAS COMICS",
                        title = christmas.title,
                        subtitle = arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_festive_reads, christmas.series.size),
                        artwork = christmas.artworkUrl,
                        actionLabel = "See Christmas picks",
                        onOpen = {
                            activeSpotlightId = christmas.id
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                        },
                    )
                } else if (category == ArcDiscoverSpotlightRotation.EditorialCategory.CREATOR && creator != null) {
                    InkShelf2SpotlightCard(
                        eyebrow = "CREATOR SPOTLIGHT",
                        title = creator.title,
                        subtitle = creator.label,
                        artwork = creator.artworkUrl,
                        actionLabel = "Explore their work",
                        onOpen = { activeSpotlightId = creator.id },
                    )
                } else if (category == ArcDiscoverSpotlightRotation.EditorialCategory.CHARACTER && character != null) {
                    InkShelf2SpotlightCard(
                        eyebrow = "CHARACTER CLOSE-UP",
                        title = character.name,
                        subtitle = "${character.publisher} · ${arcUiLabel("Explore their story")}",
                        artwork = characterSpotlightArt ?: ArcCharacters.curatedPortrait(character.id),
                        actionLabel = "Explore Character",
                        onOpen = { onSearchCharacter(character.id) },
                    )
                } else if (category == ArcDiscoverSpotlightRotation.EditorialCategory.THEME && theme != null) {
                    InkShelf2SpotlightCard(
                        eyebrow = "THEMED READS",
                        title = arcUiLabel(theme.title),
                        subtitle = theme.label,
                        artwork = theme.artworkUrl,
                        actionLabel = "Explore Collection",
                        onOpen = { activeSpotlightId = theme.id },
                    )
                } else if (daily != null) {
                    InkShelf2SpotlightCard(
                        eyebrow = "CURRENT RUN",
                        title = daily.comic.title,
                        subtitle = "Recently updated · New This Week",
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
                if (eu.kanade.tachiyomi.BuildConfig.FLAVOR == "dev") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = {
                            spotlightPreviewOffset = if (spotlightPreviewOffset >= ArcThemeSpotlights.all.size * ArcDiscoverSpotlightRotation.EditorialCategory.entries.size - 1) -1 else spotlightPreviewOffset + 1
                        }) { Text(arcUiLabel(if (spotlightPreview) "Preview next spotlight" else "Preview rotation"),
                            color = InkShelf2Colors.AccentLight, fontSize = 11.sp) }
                        if (spotlightPreview) TextButton(onClick = { spotlightPreviewOffset = -1 }) {
                            Text(arcUiLabel("Return to today"), color = InkShelf2Colors.Muted, fontSize = 11.sp)
                        }
                    }
                }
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
                            Text(arcUiLabel(label), color = InkShelf2Colors.Text, fontSize = 10.sp,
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
                            val theme = ArcThemeSpotlights.forCollection(collection.title)
                            var themeArtFailed by remember(theme?.id, theme?.artworkUrl) { mutableStateOf(false) }
                            Box(
                                modifier = Modifier.width(160.dp).height(112.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .clickable { onSeeAll(collection.title) },
                            ) {
                                AsyncImage(
                                    model = theme?.artworkUrl?.takeUnless { themeArtFailed } ?: collectionArt[collection.title],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                    onError = { themeArtFailed = true },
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
                                    Text(theme?.let { "${it.series.size} reading picks" } ?: "${collection.comics.size} comics", color = InkShelf2Colors.AccentLight,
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
                else DiscoverShelf(newestPreview, onOpen, releaseBadgeIssues)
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
            item(key = "trending-shelf") {
                DiscoverSeeAllHeading("Trending Now", onClick = { onSeeAll("Trending Right Now") })
                Spacer(Modifier.height(7.dp))
                if (trendingPreview.isEmpty() && refreshingDiscover) InkShelf2SkeletonShelf()
                else DiscoverRankedTrendingShelf(trendingPreview, onOpen)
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
            arcUiLabel(title),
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
            Text(arcUiLabel("See all"), color = InkShelf2Colors.AccentLight, fontSize = 12.sp,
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
private fun DiscoverShelf(comics: List<Manga>, onOpen: (Manga) -> Unit,
    releases: List<InkShelf2ReleaseRadar.Issue> = emptyList(),
) {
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
                releaseBadge = InkShelf2ReleaseRadar.releaseBadge(comic.title, releases, LocalDate.now()),
            )
        }
    }
}

/** Reuses the single date-window cache across Discover and its full shelf. */
@Composable
internal fun arcRememberReleaseBadges(active: Boolean): List<InkShelf2ReleaseRadar.Issue> {
    val context = LocalContext.current
    var issues by remember { mutableStateOf(emptyList<InkShelf2ReleaseRadar.Issue>()) }
    LaunchedEffect(active) {
        if (active) issues = InkShelf2ReleaseRadar.recentForBadges(context, allowRefresh = true)
    }
    return issues
}

/** Numbered positions in ARC's source-balanced trending feed, not a global sales chart. */
@Composable
private fun DiscoverRankedTrendingShelf(comics: List<Manga>, onOpen: (Manga) -> Unit) {
    if (comics.isEmpty()) {
        InkShelf2EmptyShelf("No comics available in this shelf yet.")
        return
    }
    // Give the cover most of the slot, with the rank showing behind its lower left.
    // Two complete cards and the start of the third indicate horizontal scrolling.
    Text(
        arcUiLabel("Risers and recent releases from your sources"),
        color = InkShelf2Colors.Muted, fontSize = 10.sp, lineHeight = 13.sp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp),
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val slotWidth = ((maxWidth - 42.dp) / 2.15f).coerceIn(126.dp, 200.dp)
        val coverWidth = slotWidth * 0.72f
        val coverHeight = coverWidth / ARC_COMIC_COVER_RATIO
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(comics.take(10), key = { _, comic -> "${comic.source}:${comic.url}" }) { index, comic ->
                val rank = index + 1
                val rankSize = if (rank < 10) 88.sp else 46.sp
                val shape = RoundedCornerShape(9.dp)
                Column(
                    modifier = Modifier.width(slotWidth)
                        .clip(shape)
                        .clickable(role = Role.Button, onClickLabel = "Open ${comic.title}") { onOpen(comic) },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(coverHeight)) {
                        Text(
                            rank.toString(),
                            modifier = Modifier.align(Alignment.BottomStart),
                            color = InkShelf2Colors.AccentLight.copy(alpha = 0.95f),
                            fontFamily = FontFamily.SansSerif,
                            fontSize = rankSize,
                            lineHeight = rankSize,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Box(
                            Modifier.align(Alignment.CenterEnd)
                                .width(coverWidth).height(coverHeight)
                                .clip(shape)
                                .background(InkShelf2Colors.SurfaceRaised)
                                .border(1.dp, InkShelf2Colors.Border.copy(alpha = 0.7f), shape),
                        ) {
                            InkShelf2LoadingArtwork(
                                model = comic, contentDescription = comic.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit, arcFallback = true,
                            )
                        }
                    }
                    Text(
                        comic.title, modifier = Modifier.padding(start = slotWidth - coverWidth),
                        color = InkShelf2Colors.Text, fontSize = 11.sp,
                        lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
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
                    Text(arcUiLabel("Close"), color = InkShelf2Colors.AccentLight)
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
                        modifier = Modifier.fillMaxWidth().aspectRatio(ARC_COMIC_COVER_RATIO)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { onOpen(pick.manga) },
                        contentScale = ContentScale.Fit,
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
                        arcUiLabel("Why this?"),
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
                        ?: arcUiLabel("All sources"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                DropdownMenu(expanded = sourceOpen, onDismissRequest = { sourceOpen = false }) {
                    DropdownMenuItem(text = { Text(arcUiLabel("All sources")) }, onClick = { onSource(null); sourceOpen = false })
                    sourceOptions.forEach { result ->
                        DropdownMenuItem(text = { Text(result.sourceName) },
                            onClick = { onSource(result.manga.source); sourceOpen = false })
                    }
                }
            }
            if (years.isNotEmpty()) {
                Box {
                    FilterChip(selected = year != null, onClick = { yearOpen = true },
                        label = { Text(year?.toString() ?: arcUiLabel("All years")) })
                    DropdownMenu(expanded = yearOpen, onDismissRequest = { yearOpen = false }) {
                        DropdownMenuItem(text = { Text(arcUiLabel("All years")) }, onClick = { onYear(null); yearOpen = false })
                        years.forEach { value ->
                            DropdownMenuItem(text = { Text(value.toString()) },
                                onClick = { onYear(value); yearOpen = false })
                        }
                    }
                }
            }
            if (source != null || year != null) {
                TextButton(onClick = onClear) { Text(arcUiLabel("Reset")) }
            }
        }
        Text(arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_showing_results, count, results.size), color = InkShelf2Colors.Muted, fontSize = 12.sp)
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
