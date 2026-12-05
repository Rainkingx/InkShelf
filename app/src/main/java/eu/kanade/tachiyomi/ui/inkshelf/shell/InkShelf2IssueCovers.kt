package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import eu.kanade.tachiyomi.data.cache.ArcIssueCoverStore
import eu.kanade.tachiyomi.data.cache.ArcLibraryIssueArtwork
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import eu.kanade.tachiyomi.network.ArcMetronGate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.os.ConfigurationCompat
import eu.kanade.tachiyomi.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.manga.InkShelfMetronCovers
import eu.kanade.tachiyomi.ui.manga.InkShelfIssueMetadata
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Real J2K queue progress; no second downloader or file cache. */
internal data class InkShelf2IssueDownloadInfo(
    val status: Download.State,
    val progress: Int,
)

private fun downloadStatusText(
    chapter: Chapter,
    downloaded: Boolean,
    info: InkShelf2IssueDownloadInfo?,
    waitingForWifi: Boolean,
    downloadsPaused: Boolean,
): String = when {
    downloaded -> "Downloaded • offline ready"
    info?.status == Download.State.DOWNLOADING -> "Downloading ${info.progress}%"
    info?.status == Download.State.ERROR -> "Download failed • retry"
    info?.status == Download.State.QUEUE && waitingForWifi -> "Waiting for Wi-Fi"
    info?.status == Download.State.QUEUE && downloadsPaused -> "Paused • resume downloads"
    info?.status == Download.State.QUEUE -> "Queued"
    info?.status == Download.State.DOWNLOADED -> "Finishing download…"
    else -> issueStatus(chapter)
}

/** Artwork belongs to Metron; tapping always opens the original source chapter. */
@Composable
private fun IssueArtwork(
    manga: Manga,
    chapter: Chapter,
    anchorIssueNumber: Int?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val issue = remember(chapter.name, chapter.chapter_number) {
        InkShelf2IssueNumbers.fromChapter(chapter)
    }
    val sourceCover = remember(chapter.memo) { InkShelfIssueMetadata.from(chapter).coverUrl }
    val coverRevision by ArcIssueCoverStore.revision.collectAsState()
    var manualCover by remember(manga.source, manga.url, chapter.url, coverRevision) { mutableStateOf<String?>(null) }
    var manualChecked by remember(manga.source, manga.url, chapter.url, coverRevision) { mutableStateOf(false) }
    LaunchedEffect(manga.source, manga.url, chapter.url, coverRevision) {
        manualCover = withContext(Dispatchers.IO) { ArcIssueCoverStore.coverUrl(context, manga, chapter) }
        manualChecked = true
    }
    var manualFailed by remember(manualCover) { mutableStateOf(false) }
    var cover by remember(manga.source, manga.url, manga.title, chapter.name, issue, anchorIssueNumber) {
        mutableStateOf<String?>(null)
    }
    var sourceFailed by remember(manga.source, manga.url, chapter.name, sourceCover) { mutableStateOf(false) }
    // User-selected issue art wins, then source metadata, then Metron.
    val manual = manualCover?.takeUnless { manualFailed }
    val primary = manual ?: sourceCover?.takeUnless { sourceFailed }
    val imageUrl = primary ?: cover
    val foreground by ArcMetronGate.foreground.collectAsState()
    var visible by remember(manga.source, manga.url, chapter.url) { mutableStateOf(false) }
    DisposableEffect(context, manga.source, manga.url, manga.title, chapter.name, issue, anchorIssueNumber, primary, manualChecked, foreground, visible) {
        var active = true
        val cancelRequest = if (foreground && visible && manualChecked && primary == null && issue != null) {
            InkShelfMetronCovers.requestIssueCover(
                context, manga, issue,
                onFound = { url -> if (active) cover = url },
                anchorIssueNumber = anchorIssueNumber,
            )
        } else null
        onDispose {
            active = false
            cancelRequest?.invoke()
        }
    }

    InkShelf2IssueArtworkFrame(
        imageUrl = imageUrl,
        prioritizeLibrary = manga.favorite,
        title = chapter.name,
        fallbackLabel = issue?.let { "ISSUE #$it" } ?: "ISSUE",
        read = chapter.read,
        modifier = modifier.onGloballyPositioned { coordinates ->
            val bounds = coordinates.boundsInWindow()
            visible = bounds.width > 0f && bounds.height > 0f
        },
        onArtworkError = {
            if (manual != null) manualFailed = true
            else if (primary != null) sourceFailed = true
        },
    )
}

/** Common issue artwork, including the honest missing-cover placeholder. */
@Composable
internal fun InkShelf2IssueArtworkFrame(
    imageUrl: String?,
    title: String,
    fallbackLabel: String,
    read: Boolean,
    modifier: Modifier = Modifier,
    onArtworkError: () -> Unit = {},
    prioritizeLibrary: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val eligible = prioritizeLibrary && imageUrl?.startsWith("https://", ignoreCase = true) == true
    var localImage by remember(imageUrl, eligible) { mutableStateOf<String?>(null) }
    var checked by remember(imageUrl, eligible) { mutableStateOf(!eligible) }
    var failed by remember(imageUrl) { mutableStateOf(false) }
    LaunchedEffect(imageUrl, eligible) {
        if (eligible && imageUrl != null) {
            localImage = withContext(Dispatchers.IO) { runCatching { ArcLibraryIssueArtwork.cached(context, imageUrl) }.getOrNull() }
        }
        checked = true
    }
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier.clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        InkShelf2Colors.SurfaceRaised,
                        InkShelf2Colors.Surface,
                        InkShelf2Colors.Background,
                    ),
                ),
            )
            .border(1.dp, InkShelf2Colors.Border.copy(alpha = 0.55f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (imageUrl == null || failed) {
            ArcCoverPlaceholder(Modifier.fillMaxSize())
        }
        if (checked && imageUrl != null && !failed) {
            InkShelf2LoadingArtwork(
                model = localImage ?: imageUrl,
                contentDescription = "Cover for $title",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = {
                    if (localImage != null) {
                        localImage = null
                        scope.launch(Dispatchers.IO) { runCatching { ArcLibraryIssueArtwork.forget(context, imageUrl) } }
                    } else { failed = true; onArtworkError() }
                },
                onArtworkLoaded = { result ->
                    if (eligible && localImage == null && result.diskCacheKey != null) {
                        scope.launch(Dispatchers.IO) {
                            runCatching { ArcLibraryIssueArtwork.promote(context, imageUrl, result.diskCacheKey) }
                        }
                    }
                },
            )
        }
        if (read) {
            Box(
                modifier = Modifier.align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(InkShelf2Colors.Background.copy(alpha = 0.84f))
                    .padding(4.dp),
            ) {
                Icon(
                    Icons.Outlined.CheckCircleOutline,
                    contentDescription = "Read",
                    tint = InkShelf2Colors.AccentLight,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
internal fun InkShelf2IssueGridCard(
    manga: Manga,
    chapter: Chapter,
    modifier: Modifier = Modifier,
    anchorIssueNumber: Int?,
    onClick: () -> Unit,
    canDownload: Boolean = false,
    downloaded: Boolean = false,
    queued: Boolean = false,
    onDownload: () -> Unit = {},
    downloadInfo: InkShelf2IssueDownloadInfo? = null,
    waitingForWifi: Boolean = false,
    downloadsPaused: Boolean = false,
    onLongClick: () -> Unit = {},
    releaseDates: Map<Int, LocalDate> = emptyMap(),
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(bottom = 4.dp),
    ) {
        IssueArtwork(manga, chapter, anchorIssueNumber, Modifier.fillMaxWidth().aspectRatio(0.71f))
        Text(
            chapter.name,
            modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 7.dp),
            color = InkShelf2Colors.Text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        InkShelf2IssueDateLabel(chapter, releaseDates, Modifier.padding(horizontal = 3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                downloadStatusText(chapter, downloaded, downloadInfo, waitingForWifi, downloadsPaused),
                modifier = Modifier.weight(1f).padding(start = 3.dp, top = 3.dp),
                color = if (downloaded || queued || downloadInfo != null || chapter.read || chapter.last_page_read > 0)
                    InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
                fontSize = 11.sp,
            )
            if (canDownload) {
                IconButton(
                    onClick = onDownload,
                    enabled = !downloaded && !queued,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        if (downloaded) Icons.Outlined.CheckCircleOutline else if (queued) Icons.Outlined.HourglassEmpty else Icons.Outlined.FileDownload,
                        contentDescription = when {
                            downloaded -> "Downloaded ${chapter.name}"
                            queued -> "Queued ${chapter.name}"
                            else -> "Download ${chapter.name}"
                        },
                        modifier = Modifier.size(19.dp),
                        tint = if (queued) InkShelf2Colors.Muted else InkShelf2Colors.AccentLight,
                    )
                }
            }
        }
    }
}

@Composable
internal fun InkShelf2IssueListRow(
    manga: Manga,
    chapter: Chapter,
    anchorIssueNumber: Int?,
    onClick: () -> Unit,
    canDownload: Boolean = false,
    downloaded: Boolean = false,
    queued: Boolean = false,
    onDownload: () -> Unit = {},
    downloadInfo: InkShelf2IssueDownloadInfo? = null,
    waitingForWifi: Boolean = false,
    downloadsPaused: Boolean = false,
    onLongClick: () -> Unit = {},
    releaseDates: Map<Int, LocalDate> = emptyMap(),
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IssueArtwork(manga, chapter, anchorIssueNumber, Modifier.width(56.dp).aspectRatio(0.71f))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                chapter.name,
                color = InkShelf2Colors.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            InkShelf2IssueDateLabel(chapter, releaseDates)
            Text(
                downloadStatusText(chapter, downloaded, downloadInfo, waitingForWifi, downloadsPaused),
                color = if (downloaded || queued || downloadInfo != null || chapter.read || chapter.last_page_read > 0)
                    InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
                fontSize = 11.sp,
            )
            if (downloadInfo?.status == Download.State.DOWNLOADING) {
                Spacer(Modifier.height(5.dp))
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { downloadInfo.progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = InkShelf2Colors.AccentLight,
                    trackColor = InkShelf2Colors.Border,
                )
            }
        }
        if (canDownload) {
            IconButton(
                onClick = onDownload,
                enabled = !downloaded && !queued,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    if (downloaded) Icons.Outlined.CheckCircleOutline else if (queued) Icons.Outlined.HourglassEmpty else Icons.Outlined.FileDownload,
                    contentDescription = when {
                        downloaded -> "Downloaded ${chapter.name}"
                        queued -> "Queued ${chapter.name}"
                        else -> "Download ${chapter.name}"
                    },
                    tint = if (queued) InkShelf2Colors.Muted else InkShelf2Colors.AccentLight,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
        Icon(
            Icons.Outlined.PlayArrow,
            contentDescription = "Read ${chapter.name}",
            tint = InkShelf2Colors.AccentLight,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun InkShelf2IssueDateLabel(
    chapter: Chapter,
    releaseDates: Map<Int, LocalDate>,
    modifier: Modifier = Modifier,
) {
    val configuration = LocalConfiguration.current
    val locale = ConfigurationCompat.getLocales(configuration)[0] ?: Locale.getDefault()
    val zone = ZoneId.systemDefault()
    val date = remember(chapter.name, chapter.date_upload, releaseDates, zone) {
        InkShelf2IssueDates.choose(chapter.name, chapter.date_upload, zone, releaseDates)
    } ?: return
    val formatted = remember(date, locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date.value)
    }
    Text(
        text = stringResource(
            if (date.published) R.string.arc_issue_released_date else R.string.arc_issue_source_date,
            formatted,
        ),
        modifier = modifier,
        color = InkShelf2Colors.Muted,
        fontSize = 11.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun issueStatus(chapter: Chapter): String = when {
    chapter.read -> "Read"
    chapter.last_page_read > 0 -> "Continue reading"
    else -> "Tap to read"
}
