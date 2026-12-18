package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.source.LocalSource
import java.util.Locale

/** Four functional filters that reflect actual local J2K status, not mock values. */
private enum class ComicAction(val title: String, val explanation: String) {
    REMOVE("Remove from Library", "The comic leaves your Library. Reading progress and downloaded issues are kept."),
    DELETE_DOWNLOADS("Delete offline downloads", "The comic stays in your Library, but its downloaded issues and queued downloads will be removed."),
    REMOVE_AND_DELETE("Remove comic and downloads", "The comic leaves your Library and its downloaded issues are deleted. Reading history is kept."),
}

internal data class ArcOfflineStatus(
    val downloaded: Int,
    val queued: Int,
    val canDownload: Boolean,
    val local: Boolean,
)

internal enum class ArcDownloadChoice { NEXT_UNREAD, UNREAD, ALL }

private enum class ShelfFilter(val title: String) {
    ALL("All"),
    READING("Reading"),
    COMPLETED("Completed"),
    ON_HOLD("On Hold"),
}

private enum class LibraryQuickShelf(val label: String, val empty: String) {
    CONTINUE("Continue Reading", "Start a comic and pick it up here."),
    DOWNLOADED("Downloaded", "Comics ready to read offline will appear here."),
    FOLLOWING("Following", "Save a series to your Library to follow it."),
}

private data class LibraryShelfEntry(
    val manga: Manga,
    val reading: InkShelf2Engine.Reading? = null,
    val unseen: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InkShelf2LibraryScreen(
    library: List<InkShelf2LibraryItem>,
    readingHistory: List<InkShelf2Engine.Reading>,
    padding: PaddingValues,
    onRead: (Manga) -> Unit,
    onResumeIssue: (Manga, Chapter) -> Unit,
    onOpen: (Manga) -> Unit,
    loadFollowingUpdates: suspend () -> Map<Long, Long>,
    onDiscover: () -> Unit,
    onComicAction: (Manga, Boolean, Boolean) -> Unit,
    onChangeReadingStatus: (Manga, ArcReadingStatus) -> Unit,
    loadOfflineStatus: suspend (Manga) -> ArcOfflineStatus,
    loadOfflineStatuses: suspend (List<Manga>) -> Map<Pair<Long, String>, ArcOfflineStatus>,
    foreground: Boolean,
    onDownload: (Manga, ArcDownloadChoice) -> Unit,
    savedGuides: List<InkShelf2Guide> = emptyList(),
    onOpenGuide: (Int) -> Unit = {},
) {
    val configuration = LocalConfiguration.current
    val gridColumns = ArcTabletLayout.libraryColumns(
        configuration.screenWidthDp,
        configuration.smallestScreenWidthDp,
    )
    var grid by rememberSaveable { mutableStateOf(true) }
    var selected by rememberSaveable { mutableStateOf(ShelfFilter.ALL.name) }
    var menuComic by androidx.compose.runtime.remember { mutableStateOf<Manga?>(null) }
    var confirmAction by androidx.compose.runtime.remember { mutableStateOf<Pair<Manga, ComicAction>?>(null) }
    var statusComic by remember { mutableStateOf<Manga?>(null) }
    val active = ShelfFilter.valueOf(selected)
    var offlineStatuses by remember { mutableStateOf<Map<Pair<Long, String>, ArcOfflineStatus>>(emptyMap()) }
    LaunchedEffect(library, foreground) {
        if (!foreground) return@LaunchedEffect
        while (true) {
            try {
                offlineStatuses = loadOfflineStatuses(library.map { it.manga })
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Keep the last known badges; a failed scan is not a deletion.
            }
            delay(10_000L)
        }
    }
    var newIssues by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    LaunchedEffect(library, foreground) {
        if (!foreground || library.isEmpty()) return@LaunchedEffect
        while (true) {
            try {
                newIssues = loadFollowingUpdates()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // An unavailable local snapshot doesn't dismiss new-issue dots.
            }
            delay(30_000L)
        }
    }
    val selectedComic = menuComic
    if (selectedComic != null) {
        var offline by remember(selectedComic.source, selectedComic.url) {
            mutableStateOf(offlineStatuses[selectedComic.source to selectedComic.url])
        }
        var statusFailed by remember(selectedComic.source, selectedComic.url) { mutableStateOf(false) }
        var downloadOptions by remember(selectedComic.source, selectedComic.url) { mutableStateOf(false) }
        val total = library.firstOrNull {
            it.manga.source == selectedComic.source && it.manga.url == selectedComic.url
        }?.totalChapters ?: 0
        LaunchedEffect(selectedComic.source, selectedComic.url, foreground) {
            if (!foreground) return@LaunchedEffect
            while (true) {
                try {
                    val fresh = loadOfflineStatus(selectedComic)
                    offline = fresh
                    offlineStatuses = offlineStatuses + ((selectedComic.source to selectedComic.url) to fresh)
                    statusFailed = false
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    offline = null
                    statusFailed = true
                }
                delay(2500L)
            }
        }
        val status = offline
        val statusLabel = when {
            status == null -> if (statusFailed) "Offline status unavailable" else "Checking offline status…"
            else -> arcOfflineLabel(status.downloaded, total, status.local)
        }
        ModalBottomSheet(
            onDismissRequest = { menuComic = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = InkShelf2Colors.SurfaceRaised,
            contentColor = InkShelf2Colors.Text,
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    InkShelf2LoadingArtwork(
                        model = selectedComic,
                        contentDescription = null,
                        modifier = Modifier.size(54.dp, 76.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(selectedComic.title, color = InkShelf2Colors.Text,
                            fontSize = 17.sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val available = status != null && (status.local || status.downloaded > 0)
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(if (available) Icons.Outlined.FileDownload else Icons.Outlined.CloudOff,
                                contentDescription = null,
                                tint = if (available) InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
                                modifier = Modifier.size(16.dp))
                            Text(statusLabel, color = if (available) InkShelf2Colors.AccentLight
                                else InkShelf2Colors.Muted, fontSize = 12.sp)
                        }
                        if (status != null && status.queued > 0) {
                            Text("${status.queued} in download queue", color = InkShelf2Colors.Muted, fontSize = 11.sp)
                        }
                    }
                }
                val canDownloadMore = status?.canDownload == true && !status.local &&
                    (total == 0 || status.downloaded < total)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArcComicActionTile("Read comic", Icons.Outlined.AutoStories, true, Modifier.weight(1f)) {
                        menuComic = null
                        onRead(selectedComic)
                    }
                    if (canDownloadMore) {
                        ArcComicActionTile(if (downloadOptions) "Hide choices" else "Download",
                            Icons.Outlined.FileDownload, false, Modifier.weight(1f)) {
                            downloadOptions = !downloadOptions
                        }
                    }
                }
                if (canDownloadMore && downloadOptions) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(InkShelf2Colors.Surface)) {
                        listOf(
                            ArcDownloadChoice.NEXT_UNREAD to "Next unread issue",
                            ArcDownloadChoice.UNREAD to "All unread issues",
                            ArcDownloadChoice.ALL to "All remaining issues",
                        ).forEach { (choice, label) ->
                            ArcComicSheetAction(label, Icons.Outlined.FileDownload) {
                                menuComic = null
                                onDownload(selectedComic, choice)
                            }
                        }
                    }
                }
                ArcComicSheetAction("Change reading status", Icons.Outlined.AutoStories, trailing = true) {
                    menuComic = null
                    statusComic = selectedComic
                }
                ArcComicSheetAction("Comic details", Icons.Outlined.Info, trailing = true) {
                    menuComic = null
                    onOpen(selectedComic)
                }
                HorizontalDivider(color = InkShelf2Colors.Border)
                ComicAction.entries.filter { action ->
                    action == ComicAction.REMOVE ||
                        (status != null && !status.local && (status.downloaded > 0 || status.queued > 0))
                }.forEach { action ->
                    ArcComicSheetAction(action.title, Icons.Outlined.DeleteOutline, destructive = true) {
                        menuComic = null
                        confirmAction = selectedComic to action
                    }
                }
            }
        }
    }
    val editingStatus = statusComic
    if (editingStatus != null) {
        AlertDialog(
            onDismissRequest = { statusComic = null },
            title = { Text("Change reading status") },
            text = {
                Column {
                    Text(editingStatus.title, color = InkShelf2Colors.Muted)
                    ArcReadingStatus.entries.forEach { choice ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                statusComic = null
                                onChangeReadingStatus(editingStatus, choice)
                            },
                        ) { Text(choice.label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { statusComic = null }) { Text("Cancel") } },
        )
    }
    val pending = confirmAction
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text(pending.second.title + "?") },
            text = { Text(pending.second.explanation) },
            confirmButton = {
                TextButton(onClick = {
                    confirmAction = null
                    onComicAction(
                        pending.first,
                        pending.second != ComicAction.DELETE_DOWNLOADS,
                        pending.second != ComicAction.REMOVE,
                    )
                }) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) { Text("Cancel") }
            },
        )
    }

    val quickShelves = remember(library, readingHistory, offlineStatuses, newIssues) {
        val byId = library.associateBy { it.manga.id }
        mapOf(
            LibraryQuickShelf.CONTINUE to readingHistory.mapNotNull { reading ->
                val saved = reading.manga.id?.let(byId::get) ?: return@mapNotNull null
                if (saved.state == InkShelf2ReadingState.COMPLETED ||
                    saved.state == InkShelf2ReadingState.ON_HOLD
                ) null
                else LibraryShelfEntry(saved.manga, reading = reading)
            },
            LibraryQuickShelf.DOWNLOADED to library.mapNotNull { item ->
                val status = offlineStatuses[item.manga.source to item.manga.url]
                if ((status?.downloaded ?: 0) > 0 ||
                    (item.manga.source == LocalSource.ID && item.totalChapters > 0)) {
                    LibraryShelfEntry(item.manga)
                } else null
            },
            LibraryQuickShelf.FOLLOWING to library.filter { it.manga.source != LocalSource.ID }
                .sortedWith(compareByDescending<InkShelf2LibraryItem> { it.manga.id?.let(newIssues::get) ?: 0L }
                    .thenBy { it.manga.title.lowercase(Locale.ROOT) })
                .map { LibraryShelfEntry(it.manga, unseen = it.manga.id?.let(newIssues::containsKey) == true) },
        )
    }
    var expandedShelf by rememberSaveable { mutableStateOf<String?>(null) }
    val expanded = LibraryQuickShelf.entries.firstOrNull { it.name == expandedShelf }
    val openShelfEntry: (LibraryShelfEntry) -> Unit = { entry ->
        val reading = entry.reading
        val issue = reading?.issue?.takeIf { !it.read && it.manga_id == entry.manga.id }
        when {
            issue != null -> onResumeIssue(entry.manga, issue)
            reading != null -> onRead(entry.manga)
            else -> onOpen(entry.manga)
        }
    }
    BackHandler(enabled = expanded != null) { expandedShelf = null }
    if (expanded != null) {
        val entries = quickShelves[expanded].orEmpty()
        Column(Modifier.fillMaxSize().inkShelf2Atmosphere().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { expandedShelf = null }) {
                    Icon(Icons.Outlined.ArrowBack, "Back to Library", tint = InkShelf2Colors.Text)
                }
                InkShelf2PageHeading(expanded.label)
            }
            if (entries.isEmpty()) {
                Text(expanded.empty, Modifier.padding(16.dp), color = InkShelf2Colors.Muted)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridColumns),
                    contentPadding = PaddingValues(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    gridItems(entries, key = { "${it.manga.source}:${it.manga.url}" }) { entry ->
                        LibraryQuickCover(entry, width = null, onOpen = { openShelfEntry(entry) })
                    }
                }
            }
        }
        return
    }

    val groups = remember(library) { library.groupBy { it.state } }
    val readingCount = groups[InkShelf2ReadingState.READING].orEmpty().size
    val completedCount = groups[InkShelf2ReadingState.COMPLETED].orEmpty().size
    val holdCount = groups[InkShelf2ReadingState.ON_HOLD].orEmpty().size

    val visible = when (active) {
        ShelfFilter.ALL -> library
        ShelfFilter.READING -> groups[InkShelf2ReadingState.READING].orEmpty()
        ShelfFilter.COMPLETED -> groups[InkShelf2ReadingState.COMPLETED].orEmpty()
        ShelfFilter.ON_HOLD -> groups[InkShelf2ReadingState.ON_HOLD].orEmpty()
    }
    Column(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere().padding(padding),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InkShelf2PageHeading(if (InkShelf2Themes.eventSkin != null) "Latverian Archive" else "My Library", modifier = Modifier.weight(1f))
            // Compact single segmented switch, as in the approved four-screen mock-up.
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(InkShelf2Colors.SurfaceRaised)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                listOf(true to Icons.Outlined.GridView, false to Icons.Outlined.ViewList)
                    .forEach { (isGrid, image) ->
                        Box(
                            modifier = Modifier
                                .size(33.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(
                                    if (grid == isGrid) InkShelf2Colors.Accent
                                    else Color.Transparent,
                                )
                                .clickable { grid = isGrid },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = image,
                                contentDescription = if (isGrid) "Grid view" else "List view",
                                tint = if (grid == isGrid) Color.White else InkShelf2Colors.Muted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
            }
        }

        // Distribute all four filters across the screen instead of hiding
        // On Hold off the right edge. Counts and labels stay live.
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ShelfFilter.entries.forEach { filter ->
                val count = when (filter) {
                    ShelfFilter.ALL -> library.size
                    ShelfFilter.READING -> readingCount
                    ShelfFilter.COMPLETED -> completedCount
                    ShelfFilter.ON_HOLD -> holdCount
                }
                ShelfFilterPill(
                    text = "${filter.title} ($count)",
                    active = active == filter,
                    modifier = Modifier.weight(1f),
                    onClick = { selected = filter.name },
                )
            }
        }

        if (visible.isEmpty()) {
            val message = when (active) {
                ShelfFilter.ALL -> "Your collection will appear here when you add comics to the library."
                ShelfFilter.READING -> "No comics have recorded reading progress yet."
                ShelfFilter.COMPLETED -> "No comics have been fully read yet."
                ShelfFilter.ON_HOLD -> "No comics are On Hold. Hold a cover and choose Change reading status to pause a comic."
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp),
            ) {
                if (active == ShelfFilter.ALL && library.isNotEmpty()) {
                    item(key = "library-quick-shelves") {
                        LibraryQuickShelves(quickShelves, onOpen = openShelfEntry,
                            onSeeAll = { expandedShelf = it.name })
                    }
                }
                if (active == ShelfFilter.ALL && savedGuides.isNotEmpty()) {
                    item(key = "library-events") {
                        InkShelf2SavedEventsShelf(savedGuides, onOpenGuide)
                    }
                }
                item(key = "library-empty-action") {
                    if (library.isEmpty()) {
                        ArcEmptyAction("Your next comic awaits",
                            "Find a comic in Discover and tap Add to Library to start your collection.",
                            "Discover Comics", onDiscover)
                    } else {
                        ArcEmptyAction("No comics in this view", message, "Show All Comics",
                            { selected = ShelfFilter.ALL.name })
                    }
                }
            }
        } else if (grid) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (active == ShelfFilter.ALL && library.isNotEmpty()) {
                    item(key = "library-quick-shelves", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryQuickShelves(quickShelves, onOpen = openShelfEntry,
                            onSeeAll = { expandedShelf = it.name })
                    }
                }
                if (active == ShelfFilter.ALL && savedGuides.isNotEmpty()) {
                    item(key = "library-events", span = { GridItemSpan(maxLineSpan) }) {
                        InkShelf2SavedEventsShelf(savedGuides, onOpenGuide)
                    }
                }
                gridItems(
                    items = visible,
                    key = { it.manga.id ?: it.manga.url },
                ) { item ->
                    ShelfCover(
                        item,
                        offline = offlineStatuses[item.manga.source to item.manga.url],
                        unseen = item.manga.id?.let(newIssues::containsKey) == true,
                        onClick = { onOpen(item.manga) },
                        onLongClick = { menuComic = item.manga },
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp),
            ) {
                if (active == ShelfFilter.ALL && library.isNotEmpty()) {
                    item(key = "library-quick-shelves") {
                        LibraryQuickShelves(quickShelves, onOpen = openShelfEntry,
                            onSeeAll = { expandedShelf = it.name })
                    }
                }
                if (active == ShelfFilter.ALL && savedGuides.isNotEmpty()) {
                    item(key = "library-events") {
                        InkShelf2SavedEventsShelf(savedGuides, onOpenGuide)
                    }
                }
                items(visible, key = { it.manga.id ?: it.manga.url }) { item ->
                    ShelfListRow(
                        item,
                        offline = offlineStatuses[item.manga.source to item.manga.url],
                        unseen = item.manga.id?.let(newIssues::containsKey) == true,
                        onClick = { onOpen(item.manga) },
                        onLongClick = { menuComic = item.manga },
                    )
                    HorizontalDivider(
                        color = InkShelf2Colors.Border.copy(alpha = 0.3f),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryQuickShelves(
    shelves: Map<LibraryQuickShelf, List<LibraryShelfEntry>>,
    onOpen: (LibraryShelfEntry) -> Unit,
    onSeeAll: (LibraryQuickShelf) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        LibraryQuickShelf.entries.forEach { section ->
            val entries = shelves[section].orEmpty()
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    section.label,
                    modifier = if (section == LibraryQuickShelf.FOLLOWING) Modifier.padding(vertical = 7.dp) else Modifier,
                    color = InkShelf2Colors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                )
                if (section != LibraryQuickShelf.FOLLOWING && entries.isNotEmpty()) TextButton(onClick = { onSeeAll(section) }) {
                    Text("See all  ›", color = InkShelf2Colors.AccentLight, fontSize = 12.sp)
                }
            }
            if (section == LibraryQuickShelf.FOLLOWING) return@forEach
            if (entries.isEmpty()) {
                Text(section.empty, Modifier.padding(start = 14.dp, top = 4.dp, bottom = 12.dp),
                    color = InkShelf2Colors.Muted, fontSize = 12.sp)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    items(entries.take(6), key = { "${it.manga.source}:${it.manga.url}" }) { entry ->
                        LibraryQuickCover(entry, width = 80.dp, onOpen = { onOpen(entry) })
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryQuickCover(entry: LibraryShelfEntry, width: Dp?, onOpen: () -> Unit) {
    Box(if (width == null) Modifier.fillMaxWidth() else Modifier.width(width)) {
        ComicCoverCard(
            manga = entry.manga, onClick = onOpen, percent = entry.reading?.percent,
            percentLabel = "Issue", width = width, libraryShape = true,
        )
        if (entry.unseen) LibraryNewIssueDot(Modifier.align(Alignment.TopEnd).padding(5.dp))
    }
}

@Composable
private fun LibraryNewIssueDot(modifier: Modifier = Modifier) {
    Box(
        modifier.size(11.dp)
            .border(1.5.dp, Color(0xFF211A30), CircleShape)
            .background(Color(0xFFAE87FF), CircleShape)
            .semantics { contentDescription = "New issues" },
    )
}

@Composable
private fun ShelfFilterPill(text: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(31.dp)
            .clip(shape)
            .background(
                if (active) InkShelf2Colors.AccentGradient
                else Brush.horizontalGradient(
                    listOf(InkShelf2Colors.SurfaceRaised, InkShelf2Colors.Background),
                ),
            )
            .border(
                1.dp,
                if (active) InkShelf2Colors.AccentLight
                else InkShelf2Colors.Border,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (active) Color.White else InkShelf2Colors.Text,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun ShelfCover(item: InkShelf2LibraryItem, offline: ArcOfflineStatus?, unseen: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.71f)
            .clip(shape)
            .background(InkShelf2Colors.SurfaceRaised)
            .border(1.dp, InkShelf2Colors.Border.copy(alpha = 0.7f), shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        InkShelf2LoadingArtwork(
            model = item.manga,
            contentDescription = "Open ${item.manga.title}",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        if (offline != null && (offline.downloaded > 0 || offline.local)) {
            ArcOfflineCoverBadge(offline, Modifier.align(Alignment.TopEnd).padding(5.dp))
            if (unseen) LibraryNewIssueDot(Modifier.align(Alignment.TopStart).padding(5.dp))
        } else if (unseen) {
            LibraryNewIssueDot(Modifier.align(Alignment.TopEnd).padding(5.dp))
        }
        if (item.state != InkShelf2ReadingState.UNSTARTED) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, InkShelf2Colors.Background.copy(alpha = 0.89f)),
                        ),
                    ),
            ) {
                ShelfStatus(
                    item = item,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp),
                )
            }
        }
    }
}

@Composable
private fun ShelfStatus(item: InkShelf2LibraryItem, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        val progress = item.progress
        if (item.state == InkShelf2ReadingState.READING && progress != null) {
            // Keep the actual progress percentage. The small violet leading
            // marker remains visible even at 1–5%, without inflating the bar.
            Box(
                modifier = Modifier.fillMaxWidth().height(7.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    color = InkShelf2Colors.AccentLight,
                    trackColor = InkShelf2Colors.SurfaceRaised,
                    modifier = Modifier.fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                if (progress > 0) {
                    Box(
                        modifier = Modifier.size(7.dp)
                            .clip(CircleShape)
                            .background(InkShelf2Colors.AccentLight),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "Series ${progress}%",
                    color = InkShelf2Colors.Text,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(InkShelf2Colors.Background.copy(alpha = 0.64f))
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                val glyph = when (item.state) {
                    InkShelf2ReadingState.COMPLETED -> Icons.Outlined.CheckCircleOutline
                    InkShelf2ReadingState.ON_HOLD -> Icons.Filled.Pause
                    else -> Icons.Outlined.AutoStories
                }
                Icon(glyph, contentDescription = null, tint = InkShelf2Colors.Text, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
                Text(
                    when (item.state) {
                        InkShelf2ReadingState.COMPLETED -> "Completed"
                        InkShelf2ReadingState.ON_HOLD -> "On Hold"
                        InkShelf2ReadingState.READING -> "Reading"
                        else -> ""
                    },
                    color = InkShelf2Colors.Text,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ShelfListRow(item: InkShelf2LibraryItem, offline: ArcOfflineStatus?, unseen: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(61.dp, 86.dp).clip(RoundedCornerShape(7.dp))) {
            InkShelf2LoadingArtwork(
                model = item.manga,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            if (unseen) LibraryNewIssueDot(Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            if (offline != null && (offline.downloaded > 0 || offline.local)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = null,
                        tint = InkShelf2Colors.AccentLight, modifier = Modifier.size(14.dp))
                    Text(if (offline.local) "Local comic" else "${offline.downloaded} issues saved offline",
                        color = InkShelf2Colors.AccentLight, fontSize = 10.sp)
                }
            }
            Text(
                item.manga.title,
                color = InkShelf2Colors.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                when (item.state) {
                    InkShelf2ReadingState.COMPLETED -> "Completed"
                    InkShelf2ReadingState.READING -> "Reading"
                    InkShelf2ReadingState.ON_HOLD -> "On Hold"
                    InkShelf2ReadingState.UNSTARTED -> "Not started"
                },
                fontSize = 12.sp,
                color = InkShelf2Colors.AccentLight,
            )
            if (item.totalChapters > 0) {
                Text(
                    "${item.readChapters} of ${item.totalChapters} cached issues read",
                    color = InkShelf2Colors.Muted,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { (item.progress ?: 0) / 100f },
                    color = InkShelf2Colors.AccentLight,
                    trackColor = InkShelf2Colors.Border,
                    modifier = Modifier.fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            }
        }
    }
}


@Composable
private fun InkShelf2SavedEventsShelf(guides: List<InkShelf2Guide>, onOpen: (Int) -> Unit) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        InkShelf2SectionHeading("Saved Events (${guides.size})", onClick = null)
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(guides, key = { it.id }) { guide ->
                InkShelf2CoverCard(
                    imageModel = guide.imageUrl,
                    title = guide.name,
                    onClick = { onOpen(guide.id) },
                    badgeText = "EVENT",
                    width = 105.dp,
                    libraryShape = true,
                )
            }
        }
    }
}


@Composable
private fun ArcComicActionTile(title: String, icon: ImageVector, primary: Boolean,
    modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    val tint = if (primary) InkShelf2Colors.OnAccent else InkShelf2Colors.Text
    Column(
        modifier.clip(shape)
            .background(if (primary) InkShelf2Colors.Accent else InkShelf2Colors.Surface)
            .clickable(onClick = onClick).padding(vertical = 11.dp, horizontal = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(23.dp), tint = tint)
        Text(title, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ArcComicSheetAction(
    title: String,
    icon: ImageVector,
    destructive: Boolean = false,
    trailing: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else InkShelf2Colors.Text
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium,
            color = tint, fontSize = 14.sp)
        if (trailing) Icon(Icons.Outlined.ChevronRight, contentDescription = null,
            tint = InkShelf2Colors.Muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ArcOfflineCoverBadge(status: ArcOfflineStatus, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xDC100D18))
            .padding(horizontal = 5.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(Icons.Outlined.FileDownload,
            contentDescription = if (status.local) "Local comic, available offline" else "${status.downloaded} issues downloaded",
            tint = Color.White, modifier = Modifier.size(14.dp))
        if (!status.local) Text(status.downloaded.toString(), color = Color.White,
            fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}
