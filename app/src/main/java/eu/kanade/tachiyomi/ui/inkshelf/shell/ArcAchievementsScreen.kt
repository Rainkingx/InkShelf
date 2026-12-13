package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.BuildConfig

internal object ArcAchievementShelf {
    val enabled = BuildConfig.DEBUG && BuildConfig.FLAVOR == "dev"
    const val HULK_ART = "file:///android_asset/arc_hulk_achievement_v1.webp"
    const val HULK_TITLE = "Hulk Smash!"
    const val HULK_REQUIREMENT = "Read all 7 Essential issues of World War Hulk."
    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("arc_achievement_covers_v1", Context.MODE_PRIVATE)

    fun earned(context: Context) = prefs(context).getBoolean("hulk_smash_v1", false)
    fun recordEarned(context: Context) {
        prefs(context).edit().putBoolean("hulk_smash_v1", true).apply()
    }
    fun showLogoHint(context: Context) = !prefs(context).getBoolean("logo_hint_seen", false)
    fun dismissLogoHint(context: Context) {
        prefs(context).edit().putBoolean("logo_hint_seen", true).apply()
    }
}

@Composable
internal fun ArcAchievementsScreen(
    padding: PaddingValues,
    earned: Boolean,
    previewCount: Int?,
    onBack: () -> Unit,
    onReadChallenge: () -> Unit,
    onPreview: (Int?) -> Unit,
) {
    val shownEarned = previewCount?.let { it == ArcAchievementRequirements.HULK_COUNT } ?: earned
    var fullCover by rememberSaveable { mutableStateOf(false) }
    if (fullCover && shownEarned) {
        ArcFullCoverViewer(ArcAchievementShelf.HULK_ART, ArcAchievementShelf.HULK_TITLE) { fullCover = false }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            start = 18.dp, end = 18.dp,
            top = padding.calculateTopPadding() + 10.dp,
            bottom = padding.calculateBottomPadding() + 18.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, "Back", tint = InkShelf2Colors.Text)
                }
                InkShelf2PageHeading("Achievements")
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val shape = RoundedCornerShape(12.dp)
                Box(
                    Modifier.widthIn(max = 195.dp).fillMaxWidth().aspectRatio(2f / 3f)
                        .clip(shape)
                        .border(1.dp, InkShelf2Colors.Border, shape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (shownEarned) "View cover full-screen" else "Open World War Hulk",
                        ) { if (shownEarned) fullCover = true else onReadChallenge() },
                ) {
                    ArcHulkCover(Modifier.fillMaxSize(), dimmed = !shownEarned)
                    if (!shownEarned) {
                        Text("Locked", color = Color.White, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.84f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp))
                    }
                }
                Text(ArcAchievementShelf.HULK_TITLE, color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold)
                Text(if (shownEarned) "Collected" else ArcAchievementShelf.HULK_REQUIREMENT,
                    color = InkShelf2Colors.Muted, fontSize = 13.sp)
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().background(InkShelf2Colors.SurfaceRaised, RoundedCornerShape(12.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Dev preview", color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.Bold)
                Text("Simulated progress only. No comics or earned covers are changed.",
                    color = InkShelf2Colors.Muted, fontSize = 13.sp)
                previewCount?.let { Text("Preview: ${it} of 7", color = InkShelf2Colors.Text) }
                InkShelf2ActionButton("Preview 6 of 7", onClick = { onPreview(6) }, outlined = true)
                InkShelf2ActionButton("Preview Hulk unlock", onClick = { onPreview(7) })
                if (previewCount != null) {
                    InkShelf2ActionButton("Reset preview", onClick = { onPreview(null) }, outlined = true)
                }
            }
        }
    }
}

@Composable
private fun ArcHulkCover(modifier: Modifier, dimmed: Boolean = false) {
    val muted = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.12f) }) }
    AsyncImage(
        model = ArcAchievementShelf.HULK_ART,
        contentDescription = ArcAchievementShelf.HULK_TITLE,
        modifier = modifier,
        contentScale = ContentScale.Fit,
        alpha = if (dimmed) 0.48f else 1f,
        colorFilter = if (dimmed) muted else null,
    )
}

@Composable
internal fun ArcHulkUnlockDialog(
    preview: Boolean,
    teachLogo: Boolean,
    onClose: () -> Unit,
    onViewCovers: () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val scale by animateFloatAsState(if (revealed) 1f else 0.93f, tween(260), label = "Cover reveal")
    Dialog(onDismissRequest = onClose) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(InkShelf2Colors.Surface)
                .border(1.dp, InkShelf2Colors.AccentLight, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(if (preview) "Preview · cover unlocked" else "Cover unlocked",
                color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            ArcHulkCover(
                Modifier.fillMaxWidth().heightIn(max = 390.dp).aspectRatio(2f / 3f)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
            )
            InkShelf2ActionButton("View my covers", onClick = onViewCovers, modifier = Modifier.fillMaxWidth())
            if (teachLogo || preview) {
                Text("Next time, tap the ARC logo to open your covers.",
                    color = InkShelf2Colors.Muted, fontSize = 13.sp)
            }
            InkShelf2ActionButton("Back to Event Details", onClick = onClose, outlined = true,
                modifier = Modifier.fillMaxWidth())
        }
    }
}
