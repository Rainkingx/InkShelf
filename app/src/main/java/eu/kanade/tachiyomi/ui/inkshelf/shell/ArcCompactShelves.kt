package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun Modifier.arcLayoutSurface(): Modifier =
    if (InkShelf2Themes.compactLayout) background(InkShelf2Colors.Background) else inkShelf2Atmosphere()

@Composable
internal fun ArcCompactSectionHeading(title: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = InkShelf2Colors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center) {
                Text("See all ›", color = InkShelf2Colors.AccentLight, fontSize = 12.sp)
            }
        }
        HorizontalDivider(color = InkShelf2Colors.Border.copy(alpha = 0.30f))
    }
}

@Composable
internal fun ArcCompactFilter(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(label, color = if (active) InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(5.dp))
        Box(Modifier.height(2.dp).width(24.dp).background(if (active) InkShelf2Colors.AccentLight else androidx.compose.ui.graphics.Color.Transparent))
    }
}

@Composable
internal fun ArcCollectionStrip(title: String, subtitle: String, covers: List<Any?>, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (covers.isNotEmpty()) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val count = covers.size
                val cardWidth = (maxWidth / (1f + 0.79f * (count - 1))).coerceAtMost(113.dp)
                Box(Modifier.fillMaxWidth().height((cardWidth / 0.71f).coerceAtMost(160.dp))) {
                    covers.forEachIndexed { index, cover ->
                        InkShelf2LoadingArtwork(model = cover, contentDescription = null,
                            modifier = Modifier.offset(x = cardWidth * (0.79f * index)).width(cardWidth)
                                .fillMaxHeight().clip(RoundedCornerShape(4.dp)),
                            contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        if (title.isNotBlank()) Text(title, color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        if (subtitle.isNotBlank()) Text(subtitle, color = InkShelf2Colors.Muted, fontSize = 12.sp)
        HorizontalDivider(color = InkShelf2Colors.Border.copy(alpha = 0.25f),
            modifier = Modifier.padding(top = 6.dp))
    }
}

/** Same cover montage for every Compact Discover shelf, with the full shelf one tap away. */
@Composable
internal fun ArcCompactShelfPreview(covers: List<Any?>, onOpen: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        ArcCollectionStrip("", "", covers.take(5), onOpen)
    }
}
