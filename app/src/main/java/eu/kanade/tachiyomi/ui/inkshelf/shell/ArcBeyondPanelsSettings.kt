package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Optional video catalogue consent and preferences are managed centrally. */
@Composable
internal fun ArcBeyondPanelsSettings(padding: PaddingValues, onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ArcYouTubeCatalogue.enabled(context)) }
    var consentOpen by remember { mutableStateOf(false) }
    if (consentOpen) {
        AlertDialog(
            onDismissRequest = { consentOpen = false },
            title = { Text("Enable historical videos?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ARC downloads a small, regularly refreshed catalogue of public YouTube video links from GitHub and matches them on your device. Comic titles, library and reading progress are not sent. Thumbnails and playback use YouTube. You can turn this off at any time.")
                    Text("By enabling this service, you agree to the YouTube Terms of Service.")
                    TextButton(onClick = { ArcYouTubeCatalogue.openPolicy(context, false) }) { Text("YouTube Terms of Service") }
                    TextButton(onClick = { ArcYouTubeCatalogue.openPolicy(context, true) }) { Text("Google Privacy Policy") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ArcYouTubeCatalogue.setEnabled(context, true)
                    enabled = true
                    consentOpen = false
                }) { Text("Enable") }
            },
            dismissButton = { TextButton(onClick = { consentOpen = false }) { Text("Cancel") } },
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, "Back to Menu", tint = InkShelf2Colors.Text)
                }
                InkShelf2PageHeading("Beyond the Panel")
            }
        }
        item {
            val shape = RoundedCornerShape(14.dp)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape)
                .background(InkShelf2Colors.SurfaceRaised).border(1.dp, InkShelf2Colors.Border, shape).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Historical videos", color = InkShelf2Colors.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text("Find more stories and reviews from the expanded video catalogue.", color = InkShelf2Colors.Muted, fontSize = 12.sp)
                    }
                    Switch(checked = enabled, onCheckedChange = { value ->
                        if (value) consentOpen = true
                        else {
                            ArcYouTubeCatalogue.setEnabled(context, false)
                            enabled = false
                        }
                    })
                }
                Text("Applies to comic Details, Events, Characters and Beyond the Panel.", color = InkShelf2Colors.Muted, fontSize = 12.sp)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("About videos", color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Videos open in YouTube. Captions are available where supported. Historical catalogue matching takes place on your device; ARC does not send your comic titles or reading history to the catalogue. YouTube thumbnails and playback are subject to Google's privacy policy and YouTube's terms.",
                    color = InkShelf2Colors.Muted, fontSize = 12.sp)
                TextButton(onClick = { ArcYouTubeCatalogue.openPolicy(context, false) }) { Text("YouTube Terms of Service", color = InkShelf2Colors.AccentLight) }
                TextButton(onClick = { ArcYouTubeCatalogue.openPolicy(context, true) }) { Text("Google Privacy Policy", color = InkShelf2Colors.AccentLight) }
            }
        }
    }
}
