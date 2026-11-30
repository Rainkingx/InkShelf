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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/** Optional layout, independent of the selected palette. Uses the verified existing cover. */
@Composable
internal fun ArcCompactComicHero(image: Any?, title: String, subtitle: String, attribution: String,
    credits: String, onBack: () -> Unit, topActions: @Composable () -> Unit) {
    val background = InkShelf2Colors.Background
    // Start with a normal portrait cover, then use the loaded image's own
    // proportions. Full-width scaling never crops the top of the artwork.
    var coverRatio by remember(image) { mutableStateOf(0.67f) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val artworkHeight = maxWidth / coverRatio
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(artworkHeight)) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.matchParentSize(),
                    onSuccess = { success ->
                        val drawable = success.result.drawable
                        val width = drawable.intrinsicWidth
                        val height = drawable.intrinsicHeight
                        if (width > 0 && height > 0) {
                            coverRatio = width.toFloat() / height.toFloat()
                        }
                    },
                )
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.38f to Color.Transparent,
                    0.54f to background.copy(alpha = 0.15f),
                    0.70f to background.copy(alpha = 0.87f),
                    0.86f to background,
                    1f to background,
                )))
            }
            Column(Modifier.fillMaxWidth()) {
                // The title overlaps the lower faded cover instead of adding
                // another full-height panel below the image.
                Spacer(Modifier.height(artworkHeight * 0.70f))
                Row(
                    Modifier.fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(background.copy(alpha = 0.84f), background)))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title, color = InkShelf2Colors.Text, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                        if (credits.isNotBlank()) Text(credits, color = InkShelf2Colors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                        if (subtitle.isNotBlank()) Text(subtitle, color = InkShelf2Colors.Muted, fontSize = 12.sp)
                        if (attribution.isNotBlank()) Text(attribution, color = InkShelf2Colors.AccentLight, fontSize = 11.sp)
                    }
                    InkShelf2LoadingArtwork(model = image, contentDescription = "Cover of $title",
                        modifier = Modifier.width(94.dp).aspectRatio(0.67f).clip(RoundedCornerShape(5.dp)),
                        contentScale = ContentScale.Crop)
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
