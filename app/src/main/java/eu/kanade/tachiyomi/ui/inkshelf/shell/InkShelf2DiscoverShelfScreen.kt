package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.preference.InkShelfDataSaver
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

internal class InkShelf2DiscoverPager(
    private val source: CatalogueSource,
    private val engine: InkShelf2SourcesEngine,
    private val latest: Boolean,
) {
    val sourceLabel = if (latest) "BatCave latest" else "Popular on BatCave"
    var comics by mutableStateOf<List<Manga>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var hasMore by mutableStateOf(true)
        private set
    private var nextPage = 1

    suspend fun loadNext() {
        if (loading || !hasMore) return
        loading = true
        failed = false
        try {
            val page = withTimeoutOrNull(12_000L) {
                engine.page(source, nextPage, query = "", latest = latest)
            }
            if (page == null) {
                failed = true
                return
            }
            val merged = (comics + page.comics.filter { it.url.isNotBlank() })
                .distinctBy { it.url }
            // Some sources repeat their last page while still advertising another.
            hasMore = page.hasMore && merged.size > comics.size
            comics = merged
            if (hasMore) nextPage++
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
}

internal class InkShelf2CuratedPager(
    private val source: CatalogueSource,
    private val engine: InkShelf2SourcesEngine,
    private val terms: List<String>,
) {
    var comics by mutableStateOf<List<Manga>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var cursor by mutableStateOf(0)
    val hasMore: Boolean get() = cursor < terms.size

    suspend fun loadNext(existing: List<Manga>) {
        if (loading || !hasMore) return
        loading = true
        failed = false
        try {
            var lookups = 0
            while (hasMore && lookups < 4) {
                val term = terms[cursor]
                if ((existing + comics).any { InkShelf2DiscoverCuration.exactShelfMatch(it, term) }) {
                    cursor++
                    continue
                }
                lookups++
                val page = withTimeoutOrNull(5_000L) { engine.page(source, 1, term) }
                if (page == null) {
                    failed = true
                    return
                }
                val candidates = page.comics.filter {
                    it.url.isNotBlank() && InkShelf2DiscoverCuration.exactShelfMatch(it, term) &&
                        !it.thumbnail_url.isNullOrBlank()
                }
                // Don't arbitrarily choose a volume if the source returns
                // multiple exact-title editions for this editorial entry.
                candidates.singleOrNull()?.let { comics = (comics + it).distinctBy { comic -> comic.url } }
                cursor++
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
}

/**
 * Full cached Discover shelf behind See All.
 * Unlike the on-page carousel this shows every currently available item
 * from the real Discover feed, never just the first five hero choices.
 */
@Composable
internal fun InkShelf2DiscoverShelfScreen(
    title: String,
    comics: List<Manga>,
    recommendationReasons: Map<String, String> = emptyMap(),
    trendingRanks: Map<String, Int> = emptyMap(),
    padding: PaddingValues,
    onBack: () -> Unit,
    onOpen: (Manga) -> Unit,
    loading: Boolean = false,
    discoverPager: InkShelf2DiscoverPager? = null,
    curatedPager: InkShelf2CuratedPager? = null,
) {
    val sourceComics = discoverPager?.comics.orEmpty() + curatedPager?.comics.orEmpty()
    val results = remember(comics, sourceComics, discoverPager) {
        if (discoverPager == null && curatedPager == null) {
            comics.filter { !it.thumbnail_url.isNullOrBlank() }.distinctBy { "${it.source}:${it.url}" }
        } else {
            (comics + sourceComics).distinctBy { "${it.source}:${it.url}" }
                .distinctBy { it.title.trim().lowercase(Locale.ROOT) }
        }
    }
    val releaseBadgeIssues = arcRememberReleaseBadges(title == "New This Week" && results.isNotEmpty())
    val gridState = rememberLazyGridState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reasonDialog by remember { mutableStateOf<String?>(null) }
    var genreFilter by rememberSaveable(title) { mutableStateOf("Any genre") }
    var yearFilter by rememberSaveable(title) { mutableStateOf("Any year") }
    var publisherFilter by rememberSaveable(title) { mutableStateOf("Any publisher") }
    var sortOrder by rememberSaveable(title) { mutableStateOf("Featured") }

    val availableGenres = remember(results) {
        shelfGenres.keys.filter { label -> results.any { matchesShelfGenre(it, label) } }
    }
    val availableYears = remember(results) {
        results.mapNotNull(::shelfYear).distinct().sortedDescending().map(Int::toString)
    }
    val availablePublishers = remember(results) {
        results.mapNotNull(::shelfPublisher).distinct().sorted()
    }
    val sortOptions = if (results.any {
        "${it.source}:${it.url}" in trendingRanks
    }) listOf("Featured", "Trending first", "Newest edition", "Title A–Z")
    else listOf("Featured", "Newest edition", "Title A–Z")

    val visible = remember(results, genreFilter, yearFilter, publisherFilter, sortOrder, trendingRanks) {
        val filtered = results.filter { comic ->
            (genreFilter == "Any genre" || matchesShelfGenre(comic, genreFilter)) &&
                (yearFilter == "Any year" || shelfYear(comic)?.toString() == yearFilter) &&
                (publisherFilter == "Any publisher" || shelfPublisher(comic) == publisherFilter)
        }
        when (sortOrder) {
            "Trending first" -> filtered.sortedWith(
                compareBy<Manga> { trendingRanks["${it.source}:${it.url}"] ?: Int.MAX_VALUE }
                    .thenBy { it.title },
            )
            "Newest edition" -> filtered.sortedWith(
                compareByDescending<Manga> { shelfYear(it) ?: -1 }
                    .thenBy { it.title },
            )
            "Title A–Z" -> filtered.sortedBy { it.title.lowercase(Locale.ROOT) }
            else -> filtered
        }
    }

    val unfiltered = genreFilter == "Any genre" && yearFilter == "Any year" &&
        publisherFilter == "Any publisher"
    LaunchedEffect(discoverPager, gridState, unfiltered) {
        val pager = discoverPager ?: return@LaunchedEffect
        if (!unfiltered) return@LaunchedEffect
        snapshotFlow {
            val layout = gridState.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()?.index
            last != null && last >= layout.totalItemsCount - 2 &&
                pager.hasMore && !pager.failed && !pager.loading
        }.collect { nearEnd ->
            if (nearEnd && InkShelfDataSaver.allowsAutomaticNetwork(context)) {
                // Launch separately so the collector sees loading transitions even when
                // a page adds no rows to the visible grid.
                scope.launch { pager.loadNext() }
            }
        }
    }

    reasonDialog?.let { reason ->
        AlertDialog(
            onDismissRequest = { reasonDialog = null },
            title = { Text("Why this comic?", color = InkShelf2Colors.Text) },
            text = { Text(reason.substringAfter(" • ", reason), color = InkShelf2Colors.Text) },
            confirmButton = {
                TextButton(onClick = { reasonDialog = null }) {
                    Text(arcUiLabel("Close"), color = InkShelf2Colors.AccentLight)
                }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize().inkShelf2Atmosphere()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(top = padding.calculateTopPadding(), start = 6.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.Outlined.ArrowBack,
                    contentDescription = "Back to Discover",
                    tint = InkShelf2Colors.Text,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                InkShelf2PageHeading(title)
                Text(
                    if (visible.size == results.size) "${results.size} comics"
                    else "${visible.size} of ${results.size} comics",
                    color = InkShelf2Colors.Muted,
                    fontSize = 12.sp,
                )
                if (discoverPager != null && title == "Trending Right Now") {
                    Text("${discoverPager.sourceLabel} after ARC’s picks", color = InkShelf2Colors.Muted, fontSize = 11.sp)
                }
            }
        }

        if (results.isEmpty() && discoverPager == null && curatedPager == null) {
            if (loading) InkShelf2SkeletonShelf("Preparing collection…")
            else InkShelf2EmptyShelf("No source-backed comics available for this shelf yet.")
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ShelfFilterMenu("Genre", genreFilter,
                    listOf("Any genre") + availableGenres) { genreFilter = it }
                if (availableYears.isNotEmpty()) {
                    ShelfFilterMenu("Year", yearFilter,
                        listOf("Any year") + availableYears) { yearFilter = it }
                }
                if (availablePublishers.isNotEmpty()) {
                    ShelfFilterMenu("Publisher", publisherFilter,
                        listOf("Any publisher") + availablePublishers) { publisherFilter = it }
                }
                ShelfFilterMenu("Sort", sortOrder, sortOptions) { sortOrder = it }
            }
            if (visible.isEmpty() && !unfiltered && discoverPager?.hasMore != true && curatedPager?.hasMore != true) {
                InkShelf2EmptyShelf("No matches with these filters. Try another genre, year or publisher.")
            } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(if (recommendationReasons.isNotEmpty()) 2 else 3),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 12.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(
                    items = visible,
                    key = { "${it.source}:${it.url}" },
                ) { comic ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ComicCoverCard(
                            manga = comic,
                            onClick = { onOpen(comic) },
                            width = null,
                            libraryShape = true,
                            releaseBadge = if (title == "New This Week") InkShelf2ReleaseRadar.releaseBadge(
                                comic.title, releaseBadgeIssues, java.time.LocalDate.now()) else null,
                        )
                        recommendationReasons["${comic.source}:${comic.url}"]
                            ?.takeIf(String::isNotBlank)
                            ?.let { reason ->
                                Text(
                                    reason.substringBefore(" • ", reason),
                                    modifier = Modifier.padding(top = 4.dp),
                                    color = InkShelf2Colors.AccentLight,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                InkShelf2TextAction(
                                    label = "Why this?",
                                    onClick = { reasonDialog = reason },
                                    fontSize = 11.sp,
                                )
                            }
                    }
                }
                if (visible.isEmpty() && !unfiltered) {
                    item(key = "no-filter-matches", span = { GridItemSpan(maxLineSpan) }) {
                        InkShelf2EmptyShelf("No matches in the comics loaded so far. Load more or change filters.")
                    }
                }
                if (curatedPager != null && (curatedPager.hasMore || results.isEmpty())) {
                    item(key = "curated-more", span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (curatedPager.hasMore) {
                                TextButton(
                                    enabled = !curatedPager.loading,
                                    onClick = { scope.launch { curatedPager.loadNext(results) } },
                                ) {
                                    Text(when {
                                        curatedPager.loading -> "Checking BatCave…"
                                        curatedPager.failed -> "Couldn’t check BatCave. Retry"
                                        else -> "Find more picks on BatCave"
                                    }, color = InkShelf2Colors.AccentLight)
                                }
                            } else {
                                Text("No more matching picks found.", color = InkShelf2Colors.Muted)
                            }
                        }
                    }
                }
                if (discoverPager != null && (discoverPager.hasMore || results.isEmpty())) {
                    item(key = "weekly-more", span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (discoverPager.hasMore) {
                                TextButton(
                                    enabled = !discoverPager.loading,
                                    onClick = { scope.launch { discoverPager.loadNext() } },
                                ) {
                                    Text(
                                        when {
                                            discoverPager.loading -> "Loading from BatCave…"
                                            discoverPager.failed -> "Couldn’t load more. Retry"
                                            else -> "Load more from BatCave"
                                        },
                                        color = InkShelf2Colors.AccentLight,
                                    )
                                }
                            } else {
                                Text("No comics returned by BatCave.", color = InkShelf2Colors.Muted)
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/** Only explicit tags count as publisher metadata. Source site names and
 * character titles do not prove a publication credit.
 */
private fun shelfPublisher(manga: Manga): String? {
    val tags = listOfNotNull(manga.genre, manga.originalGenre).joinToString(" ").lowercase(Locale.ROOT)
    return when {
        "marvel comics" in tags -> "Marvel"
        "dc comics" in tags -> "DC"
        "image comics" in tags -> "Image"
        "dark horse" in tags -> "Dark Horse"
        "boom studios" in tags || "boom! studios" in tags -> "BOOM!"
        "idw publishing" in tags || "idw" in tags -> "IDW"
        else -> null
    }
}

private val shelfYearPattern = Regex(
    """[\(\[]((?:19|20)\d{2})(?:\s*[-–—]\s*(?:(?:19|20)\d{2}|ongoing|present)?)?\s*[\)\]]""",
    RegexOption.IGNORE_CASE,
)
private fun shelfYear(manga: Manga): Int? =
    shelfYearPattern.find(manga.title)?.groupValues?.getOrNull(1)?.toIntOrNull()

private val shelfGenres = mapOf(
    "Horror" to listOf("horror"),
    "Sci-Fi" to listOf("sci-fi", "sci fi", "science fiction", "cyberpunk"),
    "Fantasy" to listOf("fantasy", "magic"),
    "Mystery" to listOf("mystery", "detective"),
    "Crime" to listOf("crime", "noir"),
    "Superhero" to listOf("superhero", "superheroes"),
    "Adventure" to listOf("adventure"),
    "Drama" to listOf("drama"),
    "Action" to listOf("action"),
)
private fun matchesShelfGenre(manga: Manga, label: String): Boolean {
    val terms = shelfGenres[label] ?: return false
    val tags = listOfNotNull(manga.genre, manga.originalGenre).joinToString(" ").lowercase(Locale.ROOT)
    return terms.any { it in tags }
}

@Composable
private fun ShelfFilterMenu(
    label: String,
    selection: String,
    options: List<String>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text(
                if (selection.startsWith("Any ") || selection == "Featured") label
                    else "$label: $selection",
                color = InkShelf2Colors.AccentLight,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, fontSize = 13.sp) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}
