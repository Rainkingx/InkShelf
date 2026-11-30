package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Cover flow: artwork only in the moving strip, selected issue details fixed beneath it. */
@Composable
internal fun ArcIssueCarousel(
    manga: Manga,
    chapters: List<Chapter>,
    newestFirst: Boolean,
    anchorIssueNumber: Int?,
    canDownload: Boolean,
    downloadedIds: Set<Long>,
    queuedIds: Set<Long>,
    downloadStates: Map<Long, InkShelf2IssueDownloadInfo>,
    waitingForWifi: Boolean,
    downloadsPaused: Boolean,
    onRead: (Chapter) -> Unit,
    onDownload: (Chapter) -> Unit,
    onOptions: (Chapter) -> Unit,
) {
    if (chapters.isEmpty()) return
    key(manga.source, manga.url, newestFirst) {
        val pager = rememberPagerState(pageCount = { chapters.size })
        val scope = rememberCoroutineScope()
        val index = pager.currentPage.coerceIn(chapters.indices)
        val selected = chapters[index]
        val downloaded = selected.id in downloadedIds
        val queued = selected.id in queuedIds
        val info = selected.id?.let(downloadStates::get)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val pageWidth = (maxWidth * 0.43f).coerceAtMost(200.dp)
                val sidePadding = (maxWidth - pageWidth) / 2
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxWidth(),
                    pageSize = PageSize.Fixed(pageWidth),
                    contentPadding = PaddingValues(horizontal = sidePadding),
                    pageSpacing = pageWidth * -0.24f,
                    verticalAlignment = Alignment.CenterVertically,
                ) { page ->
                    val signedOffset = page - pager.currentPage - pager.currentPageOffsetFraction
                    val distance = abs(signedOffset)
                    Box(Modifier.fillMaxWidth()
                        .zIndex(5f - distance.coerceAtMost(5f))
                        .graphicsLayer {
                            val depth = distance.coerceIn(0f, 2f)
                            val scale = 1f - 0.13f * depth
                            scaleX = scale
                            scaleY = scale
                            rotationY = -signedOffset.coerceIn(-1f, 1f) * 28f
                            cameraDistance = 16f * density
                            alpha = 1f - depth * 0.12f
                            shadowElevation = 6.dp.toPx()
                            shape = RoundedCornerShape(7.dp)
                        }
                        .clip(RoundedCornerShape(7.dp))
                        .combinedClickable(
                            onClick = {
                                if (pager.currentPage == page && !pager.isScrollInProgress) onRead(chapters[page])
                                else scope.launch { pager.animateScrollToPage(page) }
                            },
                            onLongClick = { onOptions(chapters[page]) },
                        )) {
                        IssueArtwork(manga, chapters[page], anchorIssueNumber,
                            Modifier.fillMaxWidth().aspectRatio(0.71f))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(selected.name, color = InkShelf2Colors.Text, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp))
            Text(downloadStatusText(selected, downloaded, info, waitingForWifi, downloadsPaused),
                color = InkShelf2Colors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { onRead(selected) }) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = InkShelf2Colors.AccentLight)
                    Text("Read issue", color = InkShelf2Colors.AccentLight)
                }
                if (canDownload) {
                    IconButton(onClick = { onDownload(selected) }, enabled = !downloaded && !queued) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = if (downloaded) "Downloaded" else if (queued) "Queued" else "Download issue",
                            tint = if (!downloaded && !queued) InkShelf2Colors.AccentLight else InkShelf2Colors.Muted)
                    }
                }
                IconButton(onClick = { onOptions(selected) }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Issue options", tint = InkShelf2Colors.Text)
                }
            }
            Text("${index + 1} of ${chapters.size} issues", color = InkShelf2Colors.Muted,
                fontSize = 11.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
    }
}
