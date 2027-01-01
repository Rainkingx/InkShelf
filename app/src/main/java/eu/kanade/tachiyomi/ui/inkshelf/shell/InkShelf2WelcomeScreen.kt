package eu.kanade.tachiyomi.ui.inkshelf.shell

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** First-run and re-openable setup. Existing library, source, backup and token flows are reused. */
@Composable
internal fun InkShelf2WelcomeScreen(
    padding: PaddingValues,
    displayName: String,
    installedSourceCount: Int,
    step: Int,
    onStepChange: (Int) -> Unit,
    onNameChange: (String) -> Unit,
    onFinish: () -> Unit,
    onBrowseSources: () -> Unit,
    onSourcesChanged: () -> Unit,
    onBackupTools: () -> Unit,
    onImportComics: () -> Unit,
    onThemes: () -> Unit,
) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf(displayName) }
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    var metronOpen by rememberSaveable { mutableStateOf(false) }
    var sourceSetupOpen by rememberSaveable { mutableStateOf(false) }

    val steps = listOf(
        "Make it yours", "Find Comics", "Optional comic information",
        "Backup & Restore", "Get ready to read",
    )
    val current = step.coerceIn(0, steps.lastIndex)
    if (languageOpen) ArcAppLanguageDialog(onDismiss = { languageOpen = false })

    fun finishSetup() {
        if (current == 0) onNameChange(name)
        onFinish()
    }

    fun advance() {
        if (current == 0) onNameChange(name)
        if (current >= steps.lastIndex) onFinish() else onStepChange(current + 1)
    }

    Column(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere()
            .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 580.dp).fillMaxWidth().weight(1f),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        if (current > 0) onStepChange(current - 1) else finishSetup()
                    }) {
                        Icon(Icons.Outlined.ArrowBack,
                            contentDescription = arcUiLabel(if (current == 0) "Exit setup" else "Back"),
                            tint = InkShelf2Colors.Text)
                    }
                    Text(
                        arcUiLabel("WELCOME TO ARC"),
                        color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp, fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${current + 1} / ${steps.size}", color = InkShelf2Colors.Muted, fontSize = 12.sp)
                }
                Row(Modifier.fillMaxWidth().padding(top = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    steps.indices.forEach { index ->
                        Box(Modifier.weight(1f).height(4.dp).background(
                            if (index <= current) InkShelf2Colors.AccentLight else InkShelf2Colors.Border,
                            RoundedCornerShape(2.dp),
                        ))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(arcUiLabel(steps[current]), color = InkShelf2Colors.Text,
                    fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "body-$current") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (current) {
                            0 -> {
                                Text(arcUiLabel("Your comics. Your library."),
                                    color = InkShelf2Colors.Muted, fontSize = 15.sp)
                                Text(arcUiLabel("Choose a look you like. You can change everything later."),
                                    color = InkShelf2Colors.Muted, fontSize = 13.sp)
                                val samples = listOfNotNull(
                                    InkShelf2Themes.presets.firstOrNull { it.id == "original" },
                                    InkShelf2Themes.presets.firstOrNull { it.id == InkShelf2Themes.DEFAULT_LIGHT_ID },
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    samples.forEach { preset ->
                                        ArcThemeGalleryCard(preset, InkShelf2Themes.selectedId == preset.id,
                                            Modifier.weight(1f)) { InkShelf2Themes.select(context, preset.id) }
                                    }
                                }
                                InkShelf2ActionButton(
                                    label = "Follow device appearance",
                                    outlined = InkShelf2Themes.selectedId != InkShelf2Themes.SYSTEM_ID,
                                    onClick = { InkShelf2Themes.select(context, InkShelf2Themes.SYSTEM_ID) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                InkShelf2ActionButton("More themes", onClick = {
                                    onNameChange(name)
                                    onThemes()
                                }, outlined = true, modifier = Modifier.fillMaxWidth())
                                GuidePanel {
                                    Text(arcUiLabel("ARC follows your device language automatically."),
                                        color = InkShelf2Colors.Muted, fontSize = 13.sp)
                                    Spacer(Modifier.height(9.dp))
                                    InkShelf2ActionButton("App language", onClick = { languageOpen = true },
                                        outlined = true, modifier = Modifier.fillMaxWidth())
                                }
                                OutlinedTextField(
                                    value = name, onValueChange = { name = it.take(35) },
                                    label = { Text(arcUiLabel("Display name (optional)")) },
                                    placeholder = { Text(arcUiLabel("What should we call you?")) },
                                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                Text(arcUiLabel("Your name is optional and stays on this device. Change it later in Menu → Your Profile."),
                                    color = InkShelf2Colors.Muted, fontSize = 11.sp)
                            }
                            1 -> {
                                GuideText("Where do comics come from?",
                                    "ARC is a reader, not a comic provider. Add third-party sources you trust to find comics you can legally access, or import your own files.")
                                GuidePanel {
                                    GuideText("Import Comics", "Read comic files from your device")
                                    Spacer(Modifier.height(10.dp))
                                    InkShelf2ActionButton("Choose Comic Files", onClick = onImportComics,
                                        modifier = Modifier.fillMaxWidth())
                                }
                                GuidePanel {
                                    GuideText("Comic Sources", "Browse sources you trust for comics you can legally access.")
                                    Spacer(Modifier.height(10.dp))
                                    InkShelf2ActionButton("Manage Sources", onClick = { sourceSetupOpen = !sourceSetupOpen },
                                        outlined = true, modifier = Modifier.fillMaxWidth())
                                    if (sourceSetupOpen) {
                                        Spacer(Modifier.height(10.dp))
                                        InkShelf2RecommendedSourcesSetup(
                                            installedSourceCount = installedSourceCount,
                                            onManageSources = onBrowseSources,
                                            onSourcesChanged = onSourcesChanged,
                                        )
                                    }
                                }
                                Text(arcUiLabel("Android may ask for permission when you install a source or choose files. You can decide then."),
                                    color = InkShelf2Colors.Muted, fontSize = 12.sp)
                            }
                            2 -> {
                                GuidePanel {
                                    GuideText("No API key is required to read", "You can skip this step and connect optional services later.")
                                }
                                GuidePanel {
                                    GuideText("Metron", "Adds cover art, creators and comic information. It does not provide comics.")
                                    Spacer(Modifier.height(10.dp))
                                    Text(arcUiLabel("An API token is a private access code from your Metron account. Keep it private and paste it only into ARC's Metron settings."),
                                        color = InkShelf2Colors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                                    Spacer(Modifier.height(12.dp))
                                    InkShelf2ActionButton(
                                        label = if (metronOpen) "Hide setup instructions" else "Set up Metron",
                                        onClick = { metronOpen = !metronOpen },
                                        outlined = true, modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (metronOpen) {
                                        Spacer(Modifier.height(8.dp))
                                        InkShelf2MetronSettings(compact = true)
                                    }
                                }
                                GuidePanel {
                                    GuideText("Beyond the Panel", "Video links use ARC's shared catalogue. You do not need your own YouTube API key.")
                                }
                            }
                            3 -> {
                                GuideText("Keep your library safe",
                                    "A backup saves your library and reading progress. Restore one if you are moving from another compatible reader.")
                                GuidePanel {
                                    GuideText("Restore an existing backup", "Nothing is restored until you confirm.")
                                    Spacer(Modifier.height(10.dp))
                                    InkShelf2ActionButton("Backup & Restore", onClick = onBackupTools,
                                        modifier = Modifier.fillMaxWidth())
                                }
                                Text(arcUiLabel("You can set up automatic backups later from the Menu."),
                                    color = InkShelf2Colors.Muted, fontSize = 13.sp)
                            }
                            else -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.CheckCircle, null, tint = InkShelf2Colors.AccentLight)
                                    Spacer(Modifier.width(10.dp))
                                    Text(arcUiLabel("You're ready to explore ARC."), color = InkShelf2Colors.Text,
                                        fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                }
                                GuidePanel {
                                    GuideText("1. Discover", "Search for comics and explore recommendations.")
                                    Spacer(Modifier.height(12.dp))
                                    GuideText("2. Add to Library", "Your saved comics, reading progress and offline downloads.")
                                    Spacer(Modifier.height(12.dp))
                                    GuideText("3. Read", "Start a comic and pick it up here.")
                                }
                                GuidePanel {
                                    GuideText("Events", "Follow crossover stories in reading order.")
                                    Spacer(Modifier.height(10.dp))
                                    GuideText("Need help?", "Open Menu → Profile & Setup to revisit this guide.")
                                }
                            }
                        }
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                InkShelf2ActionButton(
                    label = if (current == steps.lastIndex) "Start Using ARC" else "Continue",
                    onClick = { advance() }, modifier = Modifier.fillMaxWidth(),
                )
                if (current != steps.lastIndex) {
                    TextButton(onClick = { finishSetup() }, modifier = Modifier.fillMaxWidth()) {
                        Text(arcUiLabel("Start using ARC now"), color = InkShelf2Colors.AccentLight, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideText(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(arcUiLabel(title), color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(arcUiLabel(description), color = InkShelf2Colors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun GuidePanel(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(InkShelf2Colors.SurfaceRaised, RoundedCornerShape(13.dp))
            .border(1.dp, InkShelf2Colors.Border, RoundedCornerShape(13.dp))
            .padding(15.dp),
    ) { content() }
}
