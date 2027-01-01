package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity

/** Optional layout, independent of the selected palette. Uses the verified existing cover. */
@Composable
internal fun ArcCompactComicHero(image: Any?, title: String, subtitle: String, attribution: String,
    credits: String, onBack: () -> Unit, topActions: @Composable () -> Unit,
    heroActions: @Composable () -> Unit, coverRevision: Long = 0L,
    onOpenCover: (() -> Unit)? = null,
) {
    val background = InkShelf2Colors.Background
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Keep the upper artwork visible, but let the title and controls use
        // the faded lower portion. Content, not the full cover height, sizes
        // the hero; long titles and large font settings can still expand it.
        val titleStart = (maxWidth * 0.36f).coerceIn(120.dp, 190.dp)
        val context = LocalContext.current
        val heroPixels = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceIn(480, 1440)
        // Decode a screen-sized image instead of reusing a tiny cover thumbnail.
        val heroRequest = remember(context, image, heroPixels) {
            ImageRequest.Builder(context).data(image).size(heroPixels, heroPixels * 2)
                .precision(Precision.EXACT).build()
        }
        Box(Modifier.fillMaxWidth().clipToBounds().background(background)) {
            key(coverRevision) {
                AsyncImage(
                    model = heroRequest,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.matchParentSize().arcHeroEntrance(title),
                )
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                // Follow the entire measured hero, including its progress row.
                // Keep enough tint behind text without obscuring the artwork.
                0f to Color.Transparent,
                0.12f to Color.Transparent,
                0.28f to background.copy(alpha = 0.58f),
                0.43f to background.copy(alpha = 0.72f),
                0.68f to background.copy(alpha = 0.79f),
                0.86f to background.copy(alpha = 0.91f),
                1f to background,
            )))
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(titleStart))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, color = InkShelf2Colors.Text, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
                        if (credits.isNotBlank()) Text(credits, color = InkShelf2Colors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                        if (subtitle.isNotBlank()) Text(subtitle, color = InkShelf2Colors.Muted, fontSize = 12.sp)
                        if (attribution.isNotBlank()) Text(attribution, color = InkShelf2Colors.AccentLight, fontSize = 11.sp)
                    }
                    key(coverRevision) {
                        ArcDetailCoverThumbnail(
                            image = image,
                            title = title,
                            modifier = Modifier.width(86.dp).aspectRatio(ARC_COMIC_COVER_RATIO).clip(RoundedCornerShape(5.dp)),
                            onOpen = onOpenCover,
                        )
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                    heroActions()
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(24.dp)),
                ) {
                    Icon(Icons.Outlined.ArrowBack, "Back", tint = Color.White)
                }
                Box(Modifier.background(background.copy(alpha = 0.85f), RoundedCornerShape(24.dp))) { topActions() }
            }
        }
    }
}

@Composable
internal fun ArcCompactDetailAction(label: String, icon: ImageVector, onClick: () -> Unit,
    modifier: Modifier, enabled: Boolean, highlight: Boolean) {
    val foreground = if (!enabled) InkShelf2Colors.Muted else if (highlight) InkShelf2Colors.AccentLight else InkShelf2Colors.Text
    Column(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(32.dp).background(
            if (highlight && enabled) InkShelf2Colors.Accent.copy(alpha = 0.20f) else InkShelf2Colors.SurfaceRaised,
            RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(20.dp))
        }
        Text(label, color = foreground, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center)
    }
}
