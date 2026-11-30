package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.data.database.models.Chapter
import kotlin.math.abs

/** Snaps one real issue to the centre; neighbours remain visible as swipe cues. */
@Composable
internal fun ArcIssueCarousel(
    chapters: List<Chapter>,
    newestFirst: Boolean,
    content: @Composable (Chapter, Modifier) -> Unit,
) {
    if (chapters.isEmpty()) return
    key(newestFirst) {
        val pager = rememberPagerState(pageCount = { chapters.size })
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val pageWidth = (maxWidth * 0.58f).coerceAtMost(240.dp)
                val sidePadding = (maxWidth - pageWidth) / 2
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxWidth(),
                    pageSize = PageSize.Fixed(pageWidth),
                    contentPadding = PaddingValues(horizontal = sidePadding),
                    pageSpacing = 8.dp,
                    verticalAlignment = Alignment.Top,
                ) { page ->
                    content(chapters[page], Modifier.fillMaxWidth().graphicsLayer {
                        val distance = abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        val scale = 1f - distance * 0.12f
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - distance * 0.28f
                    })
                }
            }
            Text("${(pager.currentPage + 1).coerceAtMost(chapters.size)} of ${chapters.size} issues",
                color = InkShelf2Colors.Muted, fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
        }
    }
}
