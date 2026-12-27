package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.graphics.Color as AndroidColor
import android.widget.Toast
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

/** Native InkShelf 2.0 appearance picker, with live previews and saved colours. */
@Composable
internal fun InkShelf2ThemesScreen(
    padding: PaddingValues,
    onBack: () -> Unit,
    library: List<InkShelf2LibraryItem> = emptyList(),
) {
    val context = LocalContext.current
    var cinematicEnabled by remember(context) { mutableStateOf(InkShelf2CinematicSplash.enabled(context)) }
    var artworkOpen by rememberSaveable { mutableStateOf(false) }
    var pendingArtwork by rememberSaveable { mutableStateOf(-1) }
    var artworkEpoch by remember { mutableStateOf(0) }
    var importingArtwork by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val index = pendingArtwork
        pendingArtwork = -1
        if (uri != null && index in InkShelf2SplashArtwork.allSlots.indices) {
            importingArtwork = true
            scope.launch {
                try {
                    val ok = withContext(Dispatchers.IO) { InkShelf2SplashArtwork.importImage(context, index, uri) }
                    artworkEpoch += 1
                    Toast.makeText(context, if (ok) "Artwork saved for next cold launch" else "Could not read this image", Toast.LENGTH_SHORT).show()
                } finally {
                    importingArtwork = false
                }
            }
        }
    }
    val storedCustom = remember(context) { InkShelf2Themes.savedCustom(context) }
    val advanced = InkShelf2Themes.coverEditorEnabled
    val startingPalette = if (InkShelf2Themes.selectedId == "custom") storedCustom
        else InkShelf2Themes.current
    var primary by remember { mutableStateOf(startingPalette.accent) }
    var secondary by remember { mutableStateOf(startingPalette.highlight) }
    var background by remember { mutableStateOf(startingPalette.background) }
    var editingCustom by remember { mutableStateOf(false) }
    var editorSlot by remember { mutableStateOf<String?>(null) }
    var style by remember { mutableStateOf(startingPalette.customStyle) }
    var fineTune by rememberSaveable { mutableStateOf(false) }
    var previewPage by rememberSaveable { mutableStateOf("Home") }
    var coverPickerOpen by rememberSaveable { mutableStateOf(false) }
    var coverBusy by remember { mutableStateOf(false) }
    var draftGeneration by remember { mutableStateOf(0) }
    var coverTitle by remember { mutableStateOf<String?>(null) }
    var coverColours by remember { mutableStateOf<ArcCoverColours?>(null) }
    var coverLight by remember { mutableStateOf(startingPalette.isLight) }

    // An unsaved preview is discarded if the user leaves Themes via Back or another tab.
    // Saved preset and custom selections persist across launches.
    DisposableEffect(context) {
        onDispose { InkShelf2Themes.restore(context) }
    }

    fun previewChanges(
        a: Color = primary, b: Color = secondary, bg: Color = background,
        overrides: Map<ArcThemePart, Color> = style,
    ) {
        primary = a
        secondary = b
        background = bg
        style = overrides
        editingCustom = true
        InkShelf2Themes.previewCustom(a, b, bg, overrides)
    }

    fun resetDraft(palette: InkShelf2Palette) {
        draftGeneration += 1
        primary = palette.accent
        secondary = palette.highlight
        background = palette.background
        style = palette.customStyle
        editingCustom = false
        coverTitle = null
        coverColours = null
        coverLight = palette.isLight
    }

    fun applyCover(colours: ArcCoverColours, light: Boolean) {
        val page = colours.background(light)
        coverLight = light
        previewChanges(
            arcReadable(colours.accent, page),
            arcReadable(colours.highlight, page),
            page,
            colours.style(light),
        )
    }

    fun loadCover(model: Any, title: String) {
        if (coverBusy) return
        coverBusy = true
        val generation = draftGeneration
        scope.launch {
            try {
                val colours = withContext(Dispatchers.IO) { extractArcCoverColours(context, model) }
                if (generation != draftGeneration) return@launch
                if (colours == null) {
                    Toast.makeText(context, "No colours found. Try another cover.", Toast.LENGTH_SHORT).show()
                } else {
                    coverTitle = title
                    coverColours = colours
                    applyCover(colours, background.luminance() > 0.35f)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, "Could not load that cover", Toast.LENGTH_SHORT).show()
            } finally {
                coverBusy = false
            }
        }
    }

    val chooseImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (advanced && uri != null) loadCover(uri, "Device image")
    }
    if (coverPickerOpen && advanced) {
        ArcThemeCoverPicker(
            library = library,
            onDismiss = { coverPickerOpen = false },
            onFile = { coverPickerOpen = false; chooseImage.launch("image/*") },
            onCover = { item -> coverPickerOpen = false; loadCover(item.manga, item.manga.title) },
        )
    }

    editorSlot?.let { slot ->
        val part = ArcThemePart.entries.firstOrNull { it.label == slot }
        val initial = remember(slot) { InkShelf2Themes.current }
        val wasEditing = remember(slot) { editingCustom }
        val chosen = remember(slot) {
            if (part != null) style[part] ?: part.default(initial)
            else when (slot) {
                "Accent" -> primary
                "Highlight" -> secondary
                else -> background
            }
        }
        InkShelf2ColorEditor(
            label = slot,
            initial = chosen,
            onChange = { color ->
                if (part != null) previewChanges(overrides = style + (part to color))
                else when (slot) {
                    "Accent" -> previewChanges(a = color)
                    "Highlight" -> previewChanges(b = color)
                    else -> previewChanges(bg = color)
                }
            },
            onDone = { editorSlot = null },
            onCancel = {
                if (wasEditing) previewChanges(initial.accent, initial.highlight, initial.background, initial.customStyle)
                else {
                    InkShelf2Themes.restore(context)
                    resetDraft(InkShelf2Themes.current)
                }
                editorSlot = null
            },
        )
    }

    val preview = InkShelf2Themes.current
    val savedThemeId = InkShelf2Themes.selectedId
    val brightness = background.luminance()
    val invalidBackground = if (advanced) brightness > 0.20f && brightness < 0.45f else brightness > 0.20f
    val customControls: @Composable () -> Unit = {
        Text(
            "CREATE YOUR OWN",
            modifier = Modifier.padding(start = 19.dp, end = 19.dp, top = 8.dp),
            color = InkShelf2Colors.AccentLight,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.3.sp,
        )
        Spacer(Modifier.height(8.dp))
        if (advanced) {
            ArcThemeLivePreview(preview, previewPage) { previewPage = it }
            Spacer(Modifier.height(10.dp))
        }
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 14.dp)
                .background(InkShelf2Colors.SurfaceRaised, RoundedCornerShape(16.dp))
                .border(1.dp, InkShelf2Colors.Border, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Custom Colour Set",
                color = InkShelf2Colors.Text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Tap a colour to adjust its hue, saturation and brightness. Changes preview immediately.",
                color = InkShelf2Colors.Muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
            if (advanced) {
                InkShelf2ActionButton(
                    label = if (coverBusy) "Reading cover colours…" else "Pick a cover",
                    enabled = !coverBusy,
                    onClick = { coverPickerOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                    outlined = true,
                )
                coverColours?.let { colours ->
                    Text(
                        coverTitle.orEmpty(),
                        color = InkShelf2Colors.Text,
                        fontSize = 12.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !coverLight, onClick = {
                            if (coverLight) applyCover(colours, false)
                        }, label = { Text("Dark") })
                        FilterChip(selected = coverLight, onClick = {
                            if (!coverLight) applyCover(colours, true)
                        }, label = { Text("Light") })
                    }
                    Text("Light and Dark rebuild the suggested colours from this cover.",
                        color = InkShelf2Colors.Muted, fontSize = 11.sp)
                }
            }
            InkShelfColorSlot("Accent", primary) { editorSlot = "Accent" }
            InkShelfColorSlot("Highlight", secondary) { editorSlot = "Highlight" }
            InkShelfColorSlot("Background", background) { editorSlot = "Background" }
            if (advanced) {
                TextButton(onClick = { fineTune = !fineTune }) {
                    Text(if (fineTune) "Hide Fine-tune" else "Fine-tune", color = InkShelf2Colors.AccentLight)
                }
                if (fineTune) {
                    ArcThemePart.entries.forEach { part ->
                        InkShelfColorSlot(
                            part.label,
                            style[part] ?: part.default(preview),
                        ) { editorSlot = part.label }
                    }
                    if (style.isNotEmpty()) {
                        TextButton(onClick = { previewChanges(overrides = emptyMap()) }) {
                            Text("Use automatic colours")
                        }
                    }
                }
            }
            if (invalidBackground) {
                Text(
                    if (advanced) "Make the page background lighter or darker so text stays readable."
                    else "Custom themes currently require a dark background. Choose a light preset above for light mode.",
                    color = InkShelf2Colors.AccentLight,
                    fontSize = 12.sp,
                )
            }
            InkShelf2ActionButton(
                label = if (savedThemeId == "custom" && !editingCustom) "Custom Theme Saved ✓" else "Save Custom Theme",
                enabled = !invalidBackground && !coverBusy,
                onClick = {
                    InkShelf2Themes.saveCustom(context, primary, secondary, background, style)
                    editingCustom = false
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (editingCustom) {
                TextButton(
                    onClick = {
                        InkShelf2Themes.restore(context)
                        resetDraft(InkShelf2Themes.current)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Discard Preview", color = InkShelf2Colors.Muted)
                }
            }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 4.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, "Back to Menu", tint = InkShelf2Colors.Text)
                }
                InkShelf2PageHeading("Appearance & Themes", Modifier.weight(1f))
            }
            Text(
                "Comic-inspired colours for ARC. Your library, source extensions and reader are unchanged.",
                modifier = Modifier.padding(horizontal = 18.dp),
                color = InkShelf2Colors.Muted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }
        if (advanced) item(key = "custom-controls") { customControls() }
        else item { InkShelfThemePreview(preview) }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Cinematic opening", color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold)
                    Text("Animate the ARC logo on cold startup · tap to skip", color = InkShelf2Colors.Muted, fontSize = 12.sp)
                }
                androidx.compose.material3.Switch(checked = cinematicEnabled, onCheckedChange = {
                    cinematicEnabled = it
                    InkShelf2CinematicSplash.setEnabled(context, it)
                })
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                TextButton(onClick = { artworkOpen = !artworkOpen }) {
                    Text(if (artworkOpen) "Hide splash artwork" else "ARC splash artwork",
                        color = InkShelf2Colors.AccentLight)
                }
                if (artworkOpen) {
                    val index = InkShelf2SplashArtwork.ARC_INDEX
                    val imported = remember(artworkEpoch) { InkShelf2SplashArtwork.has(context, index) }
                    val preview = remember(artworkEpoch) {
                        InkShelf2SplashArtwork.previewFile(context, index)
                            ?: InkShelf2SplashArtwork.bundledPreview(context, index)
                    }
                    if (preview != null) {
                        AsyncImage(model = preview, contentDescription = "ARC splash artwork",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(160.dp))
                    }
                    Text("One opening animation, about three seconds. Import a PNG, JPEG or WebP to replace the built-in ARC artwork. Previous custom artwork remains saved.",
                        color = InkShelf2Colors.Muted, fontSize = 12.sp)
                    Row {
                        TextButton(enabled = !importingArtwork, onClick = {
                            pendingArtwork = index
                            picker.launch("image/*")
                        }) { Text(if (imported) "Replace artwork" else "Choose artwork") }
                        if (imported) TextButton(onClick = {
                            InkShelf2SplashArtwork.reset(context, index)
                            artworkEpoch += 1
                        }) { Text("Reset") }
                    }
                }
            }
        }
        item {
            Text(
                "FOLLOW YOUR DEVICE",
                modifier = Modifier.padding(horizontal = 19.dp),
                color = InkShelf2Colors.AccentLight,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.3.sp,
            )
        }
        item {
            InkShelfPresetRow(
                InkShelf2Preset(InkShelf2Themes.SYSTEM_ID, "Follow system", "Spider-Gwen in light mode · Original in dark mode",
                    InkShelf2Themes.systemPalette(context.resources.configuration.uiMode)),
                selected = !editingCustom && savedThemeId == InkShelf2Themes.SYSTEM_ID,
                onClick = {
                    InkShelf2Themes.select(context, InkShelf2Themes.SYSTEM_ID)
                    resetDraft(InkShelf2Themes.current)
                },
            )
        }
        if (advanced && InkShelf2Themes.metallicSkin != null && InkShelf2Themes.eventSkin == null && !editingCustom) {
            item(key = "signature-background") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 19.dp)) {
                    Text("BACKGROUND STYLE", color = InkShelf2Colors.AccentLight,
                        fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                    Text("Choose a background for this theme.", color = InkShelf2Colors.Muted,
                        fontSize = 12.sp, lineHeight = 16.sp)
                    ArcSignatureBackground.entries.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { pattern ->
                                val chosen = InkShelf2Themes.signatureBackground == pattern
                                val shape = RoundedCornerShape(8.dp)
                                Box(
                                    Modifier.weight(1f).height(42.dp).clip(shape)
                                        .background(if (chosen) InkShelf2Colors.SurfaceRaised else InkShelf2Colors.Surface)
                                        .border(1.dp, if (chosen) InkShelf2Colors.Trim else InkShelf2Colors.Border.copy(alpha = 0.45f), shape)
                                        .clickable { InkShelf2Themes.selectSignatureBackground(context, pattern) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(if (chosen) "✓ " + pattern.label else pattern.label,
                                        color = InkShelf2Colors.Text, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 13.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
        item {
            Text("LIGHT THEMES", modifier = Modifier.padding(horizontal = 19.dp),
                color = InkShelf2Colors.AccentLight, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        }
        items(InkShelf2Themes.presets.filter { it.colors.isLight }, key = { it.id }) { preset ->
            InkShelfPresetRow(preset, !editingCustom && savedThemeId == preset.id, onClick = {
                InkShelf2Themes.select(context, preset.id)
                resetDraft(preset.colors)
            })
        }
        item {
            Text("DARK THEMES", modifier = Modifier.padding(horizontal = 19.dp),
                color = InkShelf2Colors.AccentLight, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        }
        items(InkShelf2Themes.presets.filter { !it.colors.isLight && it.id != InkShelf2Themes.DOOM_ID && !InkShelf2Themes.isSignature(it.id) }, key = { it.id }) { preset ->
            val selected = !editingCustom && savedThemeId == preset.id
            InkShelfPresetRow(
                preset,
                selected,
                onClick = {
                    InkShelf2Themes.select(context, preset.id)
                    resetDraft(preset.colors)
                },
            )
        }
        if (InkShelf2Themes.coverEditorEnabled) {
            item(key = "signature-heading") {
                Text("ARC SIGNATURE", modifier = Modifier.padding(horizontal = 19.dp),
                    color = InkShelf2Colors.AccentLight, fontSize = 12.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            }
            items(InkShelf2Themes.signaturePresets, key = { it.id }) { preset ->
                InkShelfPresetRow(preset, !editingCustom && savedThemeId == preset.id, onClick = {
                    InkShelf2Themes.select(context, preset.id)
                    resetDraft(preset.colors)
                })
            }
        }
        if (InkShelf2Themes.limitedThemesVisible) item(key = "doom-edition") {
            Text("LIMITED EDITION THEMES", modifier = Modifier.padding(horizontal = 19.dp),
                color = InkShelf2Colors.AccentLight, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Spacer(Modifier.height(10.dp))
            val doom = InkShelf2Themes.presets.first { it.id == InkShelf2Themes.DOOM_ID }
            InkShelfPresetRow(
                doom,
                !editingCustom && savedThemeId == doom.id,
                onClick = {
                    InkShelf2Themes.select(context, doom.id)
                    resetDraft(doom.colors)
                },
            )
            Text("The limited edition colours remain available. ARC now uses one universal opening animation.",
                modifier = Modifier.padding(horizontal = 19.dp, vertical = 8.dp),
                color = InkShelf2Colors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (InkShelf2Themes.hasSavedCustom(context)) {
            item(key = "saved-custom") {
                val saved = InkShelf2Themes.savedCustom(context)
                InkShelfPresetRow(
                    InkShelf2Preset("custom", "My Custom Theme", "Your saved colours", saved),
                    selected = !editingCustom && savedThemeId == "custom",
                    onClick = {
                        InkShelf2Themes.select(context, "custom")
                        resetDraft(saved)
                    },
                )
            }
        }
        if (!advanced) item(key = "custom-controls") { customControls() }
    }
}

@Composable
private fun InkShelfThemePreview(palette: InkShelf2Palette) {
    val shape = RoundedCornerShape(17.dp)
    Column(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(shape)
            .background(palette.background)
            .border(1.dp, palette.border, shape)
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Palette, null, tint = palette.highlight, modifier = Modifier.size(23.dp))
            Spacer(Modifier.width(8.dp))
            Text("ARC", color = palette.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("LIVE PREVIEW", color = palette.highlight, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Text("Discover your next comic", color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { index ->
                Box(
                    modifier = Modifier.weight(1f).height(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    if (index % 2 == 0) palette.accent.copy(alpha = 0.65f)
                                    else palette.highlight.copy(alpha = 0.58f),
                                    palette.surfaceRaised,
                                ),
                            ),
                        )
                        .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth()
                .background(palette.surface, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("HOME", color = palette.highlight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("DISCOVER", color = palette.text, fontSize = 11.sp)
            Text("LIBRARY", color = palette.text, fontSize = 11.sp)
            Text("MENU", color = palette.text, fontSize = 11.sp)
        }
    }
}

@Composable
private fun InkShelfPresetRow(
    preset: InkShelf2Preset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .clip(shape)
            .background(InkShelf2Colors.SurfaceRaised.copy(alpha = 0.84f))
            .border(
                if (selected) 1.7.dp else 1.dp,
                if (selected) InkShelf2Colors.AccentLight else InkShelf2Colors.Border.copy(alpha = 0.55f),
                shape,
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.width(83.dp).height(45.dp).clip(RoundedCornerShape(9.dp)),
        ) {
            Box(Modifier.weight(1f).fillMaxSize().background(preset.colors.background))
            Box(Modifier.weight(1f).fillMaxSize().background(preset.colors.accent))
            Box(Modifier.weight(1f).fillMaxSize().background(preset.colors.highlight))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(preset.title, color = InkShelf2Colors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(preset.description, color = InkShelf2Colors.Muted, fontSize = 11.sp)
        }
        if (selected) {
            Icon(Icons.Outlined.CheckCircle, "Selected theme", tint = InkShelf2Colors.AccentLight)
        } else {
            Icon(Icons.Outlined.ChevronRight, null, tint = InkShelf2Colors.Muted)
        }
    }
}

@Composable
private fun InkShelfColorSlot(label: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                .background(color)
                .border(1.dp, InkShelf2Colors.Border, RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = InkShelf2Colors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                String.format(Locale.US, "#%06X", color.toArgb() and 0xFFFFFF),
                color = InkShelf2Colors.Muted,
                fontSize = 11.sp,
            )
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = InkShelf2Colors.AccentLight)
    }
}

@Composable
private fun InkShelf2ColorEditor(
    label: String,
    initial: Color,
    onChange: (Color) -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val initialHsv = remember(label) {
        FloatArray(3).also { AndroidColor.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember(label) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(label) { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember(label) { mutableFloatStateOf(initialHsv[2]) }
    fun computed(h: Float, s: Float, v: Float) =
        Color(AndroidColor.HSVToColor(floatArrayOf(h, s, v)))
    val swatch = computed(hue, saturation, brightness)

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Choose $label Colour") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(58.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(swatch),
                )
                Text("Hue", color = InkShelf2Colors.Text, fontSize = 12.sp)
                Slider(
                    value = hue, onValueChange = {
                        hue = it
                        onChange(computed(it, saturation, brightness))
                    }, valueRange = 0f..359f,
                )
                Text("Saturation", color = InkShelf2Colors.Text, fontSize = 12.sp)
                Slider(
                    value = saturation, onValueChange = {
                        saturation = it
                        onChange(computed(hue, it, brightness))
                    }, valueRange = 0f..1f,
                )
                Text("Brightness", color = InkShelf2Colors.Text, fontSize = 12.sp)
                Slider(
                    value = brightness, onValueChange = {
                        brightness = it
                        onChange(computed(hue, saturation, it))
                    }, valueRange = 0f..1f,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun ArcThemeLivePreview(palette: InkShelf2Palette, page: String, onPage: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Text("LIVE PREVIEW", color = InkShelf2Colors.Text, fontSize = 11.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Home", "Library", "Details").forEach { name ->
                FilterChip(selected = page == name, onClick = { onPage(name) }, label = { Text(name) })
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(shape).background(palette.background)
                .border(1.dp, palette.border, shape),
        ) {
            Text(
                "ARC   /   $page",
                modifier = Modifier.fillMaxWidth().background(palette.headerBackground).padding(12.dp),
                color = palette.headerText, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            )
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when (page) {
                        "Library" -> "Continue Reading"
                        "Details" -> "The Incredible Hulk"
                        else -> "Pick up where you left off"
                    },
                    color = palette.headingText, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    repeat(if (page == "Details") 1 else 3) { index ->
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(palette.surface)
                                .border(1.dp, palette.border, RoundedCornerShape(8.dp)).padding(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.width(if (page == "Details") 38.dp else 13.dp).height(29.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (index % 2 == 0) palette.highlight else palette.accent),
                            )
                            if (page == "Details") {
                                Text("Issues  •  Reading progress", modifier = Modifier.padding(start = 9.dp),
                                    color = palette.text, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Use the same colour rules as actual ARC action buttons.
                    val main = palette.primaryButton
                    val alt = palette.secondaryButton
                    Box(Modifier.weight(1f).clip(InkShelf2Metrics.ButtonCorner)
                        .background(if (main != null) Brush.horizontalGradient(listOf(main, main))
                            else Brush.horizontalGradient(listOf(palette.accent, palette.highlight)))
                        .padding(horizontal = 4.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(if (page == "Library") "Resume" else "Read now",
                            color = main?.let { arcReadable(Color.Black, it) } ?: palette.onAccent,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.weight(1f).clip(InkShelf2Metrics.ButtonCorner)
                        .background(alt ?: palette.surfaceRaised)
                        .border(1.dp, palette.highlight, InkShelf2Metrics.ButtonCorner)
                        .padding(horizontal = 4.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(if (page == "Details") "Add to" else "Browse",
                            color = alt?.let { arcReadable(palette.text, it) } ?: palette.text,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArcThemeCoverPicker(
    library: List<InkShelf2LibraryItem>,
    onDismiss: () -> Unit,
    onFile: () -> Unit,
    onCover: (InkShelf2LibraryItem) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val sorted = remember(library) { library.sortedBy { it.manga.title.lowercase(Locale.ROOT) } }
    val matches = remember(sorted, query) {
        sorted.filter { it.manga.title.contains(query.trim(), ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick a cover") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (library.isNotEmpty()) {
                    OutlinedTextField(value = query, onValueChange = { query = it },
                        label = { Text("Search your Library") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                }
                if (matches.isEmpty()) Text(
                    if (library.isEmpty()) "Your Library is empty. You can use an image from your device instead."
                    else "No covers match this search.",
                )
                else LazyColumn(modifier = Modifier.fillMaxWidth().height(236.dp)) {
                    items(matches) { item ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onCover(item) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            InkShelf2LoadingArtwork(
                                model = item.manga, contentDescription = null,
                                modifier = Modifier.size(width = 38.dp, height = 53.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Text(item.manga.title, modifier = Modifier.padding(start = 10.dp), maxLines = 2)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onFile) { Text("From device") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
