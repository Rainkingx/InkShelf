package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.outlined.PlayCircleOutline
import eu.kanade.tachiyomi.data.database.models.Manga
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * InkShelf 2.0's own navigation destination for utilities and configuration.
 * Do not embed J2K's old settings controllers beneath the Compose app shell.
 * The remaining classic tools launch in their original activity until migrated.
 */
@Composable
internal fun InkShelf2MenuScreen(
    padding: PaddingValues,
    onBrowseSources: () -> Unit,
    onExtensions: () -> Unit,
    onRepositories: () -> Unit,
    onMetron: () -> Unit,
    resolveBarcodeSeries: suspend (String, Int?) -> Manga?,
    onOpenBarcodeComic: (Manga) -> Unit,
    onSearchBarcodeComic: (String, Int?) -> Unit,
    onThemes: () -> Unit,
    extensionUpdateCount: Int,
    onNotifications: () -> Unit = {},
    onProfile: () -> Unit,
    onImportComics: () -> Unit,
    onBackupTools: () -> Unit,
    profileName: String,
    onDownloads: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    appUpdateEnabled: Boolean = false,
    checkingAppUpdate: Boolean = false,
    appVersion: String = "",
    onCheckAppUpdate: () -> Unit = {},
    onAchievements: (() -> Unit)? = null,
) {
    var expanded by rememberSaveable { mutableStateOf("") }
    var barcodeOpen by rememberSaveable { mutableStateOf(false) }
    var videoSettingsOpen by rememberSaveable { mutableStateOf(false) }
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    if (languageOpen) ArcAppLanguageDialog(onDismiss = { languageOpen = false })
    BackHandler(enabled = videoSettingsOpen) { videoSettingsOpen = false }
    if (videoSettingsOpen) {
        ArcBeyondPanelsSettings(padding, onBack = { videoSettingsOpen = false })
        return
    }
    if (barcodeOpen) ArcBarcodeDialog(
        onDismiss = { barcodeOpen = false },
        resolveSeries = resolveBarcodeSeries,
        onOpenComic = onOpenBarcodeComic,
        onSearchComic = onSearchBarcodeComic,
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 8.dp,
            bottom = padding.calculateBottomPadding() + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "heading") {
            Column(Modifier.padding(horizontal = 18.dp)) {
                InkShelf2PageHeading("Menu")
            }
        }
        item(key = "reading") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MenuSectionLabel("Quick access", modifier = Modifier.padding(start = 4.dp))
                val shape = RoundedCornerShape(14.dp)
                Column(
                    Modifier.fillMaxWidth()
                        .clip(shape)
                        .background(InkShelf2Colors.SurfaceRaised.copy(alpha = 0.55f))
                        .border(1.dp, InkShelf2Colors.Border.copy(alpha = 0.35f), shape),
                ) {
                    MenuEntry("Downloads", null, Icons.Outlined.Download, onDownloads, inPanel = true)
                    MenuDivider()
                    MenuEntry("Scan Comic Barcode", null, Icons.Outlined.QrCodeScanner,
                        { barcodeOpen = true }, inPanel = true)
                    MenuDivider()
                    MenuEntry("Reading History", null, Icons.Outlined.History, onHistory, inPanel = true)
                    MenuDivider()
                    MenuEntry(
                        "Notifications",
                        if (extensionUpdateCount > 0) arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_update_count, extensionUpdateCount) else null,
                        Icons.Outlined.NotificationsNone,
                        onNotifications,
                        inPanel = true,
                    )
                    if (onAchievements != null) {
                        MenuDivider()
                        MenuEntry("Achievements", null, Icons.Outlined.AutoStories, onAchievements, inPanel = true)
                    }
                }
            }
        }
        item(key = "manage-heading") {
            MenuSectionLabel("Manage ARC", modifier = Modifier.padding(start = 18.dp, top = 12.dp))
        }
        item(key = "personalisation") {
            ArcMenuGroup("Personalisation", null, Icons.Outlined.Palette,
                expanded == "personal", { expanded = if (expanded == "personal") "" else "personal" }) {
                MenuEntry("Themes", "Change ARC's appearance", Icons.Outlined.Palette, onThemes)
                MenuEntry("Profile & Setup", if (profileName.isBlank()) "Your name and guided setup" else arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_edit_profile, profileName),
                    Icons.Outlined.PersonOutline, onProfile)
            }
        }
        item(key = "sources") {
            ArcMenuGroup("Comic Sources", if (extensionUpdateCount > 0) arcUiFormat(eu.kanade.tachiyomi.R.string.arc_l10n_fmt_update_count_short, extensionUpdateCount) else null,
                Icons.Outlined.AutoStories, expanded == "sources",
                { expanded = if (expanded == "sources") "" else "sources" }) {
                MenuEntry("Browse Sources", "Explore installed comic sources", Icons.Outlined.AutoStories, onBrowseSources)
                MenuEntry("Manage Sources", "Install or update source add-ons", Icons.Outlined.Extension, onExtensions)
                MenuEntry("Import Comics", "Read comic files from your device", Icons.Outlined.FileUpload, onImportComics)
                MenuEntry("Metron", "Optional comic information service", Icons.Outlined.Key, onMetron)
                MenuEntry("Source Repositories", "Advanced: manage source lists", Icons.Outlined.Storage, onRepositories)
            }
        }
        item(key = "settings") {
            ArcMenuGroup("Settings", null, Icons.Outlined.Settings,
                expanded == "settings", { expanded = if (expanded == "settings") "" else "settings" }) {
                MenuEntry("Reading & App Settings", "Reader, library and downloads", Icons.Outlined.Settings, onSettings)
                MenuEntry("App language", "Choose the language of ARC's interface", Icons.Outlined.Settings, { languageOpen = true })
                MenuEntry("Beyond the Panel", "Video preferences", Icons.Outlined.PlayCircleOutline, { videoSettingsOpen = true })
                MenuEntry("Backup & Restore", "Protect your library and progress", Icons.Outlined.Backup, onBackupTools)
                if (appUpdateEnabled) {
                    MenuEntry(if (checkingAppUpdate) "Checking for updates…" else "Check for Updates",
                        "ARC $appVersion", Icons.Outlined.Download,
                        { if (!checkingAppUpdate) onCheckAppUpdate() })
                }
            }
        }
        item(key = "version") {
            Text("ARC $appVersion" + if (appUpdateEnabled) "" else " · " + androidx.compose.ui.res.stringResource(eu.kanade.tachiyomi.R.string.arc_l10n_txt_development_build),
                modifier = Modifier.padding(horizontal = 18.dp),
                color = InkShelf2Colors.Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ArcMenuGroup(title: String, subtitle: String?, icon: ImageVector,
    expanded: Boolean, toggle: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        MenuEntry(title, subtitle, icon, toggle, expanded = expanded)
        if (expanded) {
            Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                content()
            }
        }
    }
}

@Composable
internal fun InkShelf2MenuMetronScreen(
    padding: PaddingValues,
    onBack: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding() + 3.dp,
            bottom = padding.calculateBottomPadding() + 18.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 7.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "Back to Menu", tint = InkShelf2Colors.Text)
                }
                InkShelf2PageHeading("Metron", modifier = Modifier.weight(1f))
            }
        }
        item {
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                InkShelf2MetronSettings()
            }
        }
    }
}

@Composable
private fun MenuSectionLabel(title: String, modifier: Modifier = Modifier) {
    Text(
        arcUiLabel(title),
        modifier = modifier,
        color = InkShelf2Colors.AccentLight,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
    )
}

@Composable
private fun MenuDivider() {
    Spacer(
        Modifier.fillMaxWidth()
            .padding(start = 50.dp, end = 14.dp)
            .height(1.dp)
            .background(InkShelf2Colors.Border.copy(alpha = 0.40f)),
    )
}

@Composable
private fun MenuEntry(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    expanded: Boolean? = null,
    inPanel: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    val surface = if (inPanel) Modifier else Modifier
        .clip(shape)
        .background(InkShelf2Colors.SurfaceRaised.copy(alpha = 0.62f))
        .border(1.dp, InkShelf2Colors.Border.copy(alpha = 0.38f), shape)
    Row(
        modifier = Modifier.fillMaxWidth()
            .then(surface)
            .heightIn(min = 54.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(23.dp),
            tint = InkShelf2Colors.AccentLight,
        )
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(arcUiLabel(title), color = InkShelf2Colors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(arcUiLabel(subtitle), color = InkShelf2Colors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            when (expanded) { true -> Icons.Outlined.ExpandLess; false -> Icons.Outlined.ExpandMore; null -> Icons.Outlined.ChevronRight },
            contentDescription = if (expanded == null) null else if (expanded) "Collapse" else "Expand",
            modifier = Modifier.size(20.dp),
            tint = InkShelf2Colors.Muted,
        )
    }
}
