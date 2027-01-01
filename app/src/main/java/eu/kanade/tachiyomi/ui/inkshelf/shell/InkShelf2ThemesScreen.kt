package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.graphics.Color as AndroidColor
import android.widget.Toast
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import eu.kanade.tachiyomi.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Native InkShelf 2.0 appearance picker, with live previews and saved colours. */
@Composable
internal fun InkShelf2ThemesScreen(
    padding: PaddingValues,
    onBack: () -> Unit,
    library: List<InkShelf2LibraryItem> = emptyList(),
) {
    val context = LocalContext.current
    var cinematicEnabled by remember(context) { mutableStateOf(InkShelf2CinematicSplash.enabled(context)) }
    var section by rememberSaveable { mutableStateOf("gallery") }
    var category by rememberSaveable {
        mutableStateOf(
            when {
                InkShelf2Themes.isSignature(InkShelf2Themes.selectedId) -> "Signature"
                InkShelf2Themes.current.isLight -> "Light"
                else -> "Dark"
            },
        )
    }
    val galleryScroll = rememberLazyListState()
    val editorScroll = rememberLazyListState()
    val openingScroll = rememberLazyListState()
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
    val advanced = InkShelf2Themes.fineTuneEnabled
    val coverEditorEnabled = InkShelf2Themes.coverEditorEnabled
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

    fun leaveSection() {
        if (section == "editor") {
            InkShelf2Themes.restore(context)
            resetDraft(InkShelf2Themes.current)
        }
        section = "gallery"
    }

    BackHandler(enabled = section != "gallery" && editorSlot == null && !coverPickerOpen) {
        leaveSection()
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
        if (coverEditorEnabled && uri != null) loadCover(uri, "Device image")
    }
    if (coverPickerOpen && coverEditorEnabled) {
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
            if (coverEditorEnabled) {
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
                        }, label = { Text(arcUiLabel("Dark")) })
                        FilterChip(selected = coverLight, onClick = {
                            if (!coverLight) applyCover(colours, true)
                        }, label = { Text(arcUiLabel("Light")) })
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
                    Text(arcUiLabel(if (fineTune) "Hide Fine-tune" else "Fine-tune"), color = InkShelf2Colors.AccentLight)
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
                    Text(arcUiLabel("Discard Preview"), color = InkShelf2Colors.Muted)
                }
            }
        }
    }
    val system = InkShelf2Preset(
        InkShelf2Themes.SYSTEM_ID, "Follow system", "Matches your device",
        InkShelf2Themes.systemPalette(context.resources.configuration.uiMode),
    )
    val saved = if (InkShelf2Themes.hasSavedCustom(context))
        InkShelf2Preset("custom", "My Custom Theme", "Your saved colours", InkShelf2Themes.savedCustom(context))
    else null
    val allPresets = listOf(system) + InkShelf2Themes.presets.filter {
        it.id != InkShelf2Themes.DOOM_ID || InkShelf2Themes.limitedThemesVisible
    }
    val current = if (savedThemeId == "custom") saved else allPresets.firstOrNull { it.id == savedThemeId }
    val visible = arcThemeGalleryPresets(allPresets, category)
    val listState = when (section) {
        "editor" -> editorScroll
        "opening" -> openingScroll
        else -> galleryScroll
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 4.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "theme-title") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (section == "gallery") onBack() else leaveSection() }) {
                    Icon(Icons.Outlined.ArrowBack, "Back", tint = InkShelf2Colors.Text)
                }
                InkShelf2PageHeading(
                    when (section) {
                        "editor" -> "Customise Theme"
                        "opening" -> "Opening Animation"
                        else -> "Appearance & Themes"
                    },
                    Modifier.weight(1f),
                )
            }
        }
        if (section == "opening") {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(arcUiLabel("Cinematic opening"), color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold)
                        Text(arcUiLabel("Animate the ARC logo on cold startup · tap to skip"), color = InkShelf2Colors.Muted, fontSize = 12.sp)
                    }
                    androidx.compose.material3.Switch(checked = cinematicEnabled, onCheckedChange = {
                        cinematicEnabled = it
                        InkShelf2CinematicSplash.setEnabled(context, it)
                    })
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                    Text(arcUiLabel("ARC splash artwork"), color = InkShelf2Colors.AccentLight,
                        fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            }) { Text(arcUiLabel(if (imported) "Replace artwork" else "Choose artwork")) }
                            if (imported) TextButton(onClick = {
                                InkShelf2SplashArtwork.reset(context, index)
                                artworkEpoch += 1
                            }) { Text(arcUiLabel("Reset")) }
                        }
                    }
                }
            }
        } else if (section == "editor") {
            if (InkShelf2Themes.signatureThemesEnabled && InkShelf2Themes.metallicSkin != null && InkShelf2Themes.eventSkin == null && !editingCustom) {
                item(key = "signature-background") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 19.dp)) {
                        Text(arcUiLabel("BACKGROUND STYLE"), color = InkShelf2Colors.AccentLight,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                        Text(arcUiLabel("Choose a background for this theme."), color = InkShelf2Colors.Muted,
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
            item(key = "custom-controls") { customControls() }
        } else {
            item(key = "current-theme") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(InkShelf2Colors.SurfaceRaised)
                        .border(1.dp, InkShelf2Colors.Border, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(arcUiLabel("CURRENT THEME"), color = InkShelf2Colors.AccentLight, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(current?.title ?: "ARC", Modifier.weight(1f),
                            color = InkShelf2Colors.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Icon(Icons.Outlined.CheckCircle, "Active theme", tint = InkShelf2Colors.AccentLight)
                    }
                    ArcThemePreviewPair(preview, savedThemeId, 142.dp)
                    InkShelf2ActionButton(
                        label = "Customise", onClick = { section = "editor" },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item(key = "category-tabs") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Light", "Dark", "Signature").filter { name ->
                        arcThemeGalleryPresets(allPresets, name).isNotEmpty()
                    }.forEach { name ->
                        FilterChip(
                            selected = category == name,
                            onClick = { category = name },
                            modifier = Modifier.weight(1f),
                            label = {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text(name, maxLines = 1)
                                }
                            },
                        )
                    }
                }
            }
            items(visible.chunked(2), key = { row -> row.joinToString("|") { it.id } }) { row ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { preset ->
                        ArcThemeGalleryCard(
                            preset = preset, selected = savedThemeId == preset.id,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                InkShelf2Themes.select(context, preset.id)
                                resetDraft(InkShelf2Themes.current)
                            },
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item(key = "personal-theme-settings") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(arcUiLabel("YOUR PREFERENCES"), color = InkShelf2Colors.Muted,
                        fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                    listOfNotNull(system, saved).forEach { preset ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(InkShelf2Colors.SurfaceRaised)
                                .clickable {
                                    InkShelf2Themes.select(context, preset.id)
                                    resetDraft(InkShelf2Themes.current)
                                }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(preset.title, color = InkShelf2Colors.Text, fontWeight = FontWeight.SemiBold)
                                Text(preset.description, color = InkShelf2Colors.Muted, fontSize = 12.sp)
                            }
                            if (savedThemeId == preset.id) {
                                Icon(Icons.Outlined.CheckCircle, "Selected theme", tint = InkShelf2Colors.AccentLight)
                            }
                        }
                    }
                }
            }
            item(key = "opening-settings") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(InkShelf2Colors.SurfaceRaised)
                        .clickable { section = "opening" }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(arcUiLabel("Opening animation & artwork"), color = InkShelf2Colors.Text,
                            fontWeight = FontWeight.SemiBold)
                        Text(arcUiLabel("Manage your ARC startup"), color = InkShelf2Colors.Muted, fontSize = 12.sp)
                    }
                    Icon(Icons.Outlined.ChevronRight, null, tint = InkShelf2Colors.AccentLight)
                }
            }
        }
    }
}

/** Each built-in palette belongs to exactly one category. System and custom are separate. */
internal fun arcThemeGalleryPresets(
    presets: List<InkShelf2Preset>, category: String,
): List<InkShelf2Preset> = presets.filter { preset ->
    preset.id != InkShelf2Themes.SYSTEM_ID && preset.id != "custom" &&
        when (category) {
            "Signature" -> InkShelf2Themes.isSignature(preset.id)
            "Light" -> !InkShelf2Themes.isSignature(preset.id) && preset.colors.isLight
            else -> !InkShelf2Themes.isSignature(preset.id) && !preset.colors.isLight
        }
}

@Composable
private fun ArcThemeGalleryCard(
    preset: InkShelf2Preset,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(13.dp)
    Column(modifier.clip(shape).background(InkShelf2Colors.SurfaceRaised)
        .border(if (selected) 2.dp else 1.dp,
            if (selected) InkShelf2Colors.AccentLight else InkShelf2Colors.Border.copy(alpha = 0.55f), shape)
        .clickable(onClick = onClick).padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ArcThemePreviewPair(preset.colors, preset.id, 108.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(preset.title, modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                color = InkShelf2Colors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                if (selected) Icon(Icons.Outlined.CheckCircle, "Selected theme",
                    tint = InkShelf2Colors.AccentLight, modifier = Modifier.size(18.dp))
            }
        }
        Text(preset.description, color = InkShelf2Colors.Muted, fontSize = 10.sp,
            modifier = Modifier.heightIn(min = 30.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Offline, palette-driven miniature screens. No external cover or screenshot requests. */
@Composable
private fun ArcThemePreviewPair(palette: InkShelf2Palette, id: String, height: androidx.compose.ui.unit.Dp) {
    val skin = InkShelf2Themes.signatureSkinFor(id, palette)
    val trim = if (id == InkShelf2Themes.DOOM_ID) Color(0xFFC2A66D) else skin?.gold
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(false, true).forEach { details ->
            val shape = RoundedCornerShape(7.dp)
            Column(Modifier.weight(1f).height(height).clip(shape).background(palette.background)
                .border(1.dp, palette.border, shape)) {
                Row(Modifier.fillMaxWidth().background(palette.headerBackground).padding(horizontal = 5.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("ARC", color = palette.headerText, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(5.dp).clip(RoundedCornerShape(3.dp)).background(palette.accent))
                }
                trim?.let { Box(Modifier.fillMaxWidth().height(1.dp).background(it)) }
                Column(Modifier.fillMaxWidth().weight(1f).padding(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (trim != null) Box(Modifier.width(2.dp).height(9.dp).background(trim))
                        Text(arcUiLabel(if (details) "Comic details" else "Home"), modifier = Modifier.padding(start = 3.dp),
                            color = palette.headingText, fontSize = 8.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (details) {
                        Image(painterResource(R.drawable.inkshelf_header_comic), null,
                            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(4.dp)),
                            contentScale = ContentScale.Crop)
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(Modifier.weight(1f).height(13.dp).clip(RoundedCornerShape(3.dp))
                                .background(palette.primaryButton ?: palette.accent), contentAlignment = Alignment.Center) {
                                Text(arcUiLabel("Read"), color = arcReadable(palette.onAccent, palette.primaryButton ?: palette.accent),
                                    fontSize = 7.sp, maxLines = 1)
                            }
                            Box(Modifier.weight(1f).height(13.dp).clip(RoundedCornerShape(3.dp))
                                .background(palette.secondaryButton ?: palette.surfaceRaised), contentAlignment = Alignment.Center) {
                                Text(arcUiLabel("Add"), color = arcReadable(palette.text, palette.secondaryButton ?: palette.surfaceRaised),
                                    fontSize = 7.sp, maxLines = 1)
                            }
                        }
                    } else {
                        Image(painterResource(R.drawable.inkshelf_header_comic), null,
                            Modifier.fillMaxWidth().weight(0.9f).clip(RoundedCornerShape(4.dp)),
                            contentScale = ContentScale.Crop)
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(3) { index ->
                                Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(3.dp))
                                    .background(Brush.verticalGradient(listOf(
                                        if (index % 2 == 0) palette.accent else palette.highlight, palette.surfaceRaised))))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().height(13.dp).background(palette.surface),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    repeat(4) { index ->
                        Box(Modifier.width(8.dp).height(3.dp).clip(RoundedCornerShape(2.dp))
                            .background(if (index == 0) palette.highlight else palette.muted.copy(alpha = 0.7f)))
                    }
                }
            }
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
        confirmButton = { TextButton(onClick = onDone) { Text(arcUiLabel("Done")) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(arcUiLabel("Cancel")) } },
    )
}

@Composable
private fun ArcThemeLivePreview(palette: InkShelf2Palette, page: String, onPage: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Text(arcUiLabel("LIVE PREVIEW"), color = InkShelf2Colors.Text, fontSize = 11.sp,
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
        dismissButton = { TextButton(onClick = onDismiss) { Text(arcUiLabel("Cancel")) } },
    )
}
