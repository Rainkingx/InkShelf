package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Intent
import android.app.SearchManager
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.updater.AppUpdateChecker
import eu.kanade.tachiyomi.data.updater.AppUpdateNotifier
import eu.kanade.tachiyomi.data.updater.AppUpdateResult
import android.os.Bundle
import androidx.core.content.pm.PackageInfoCompat
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.util.storage.getUriCompat
import kotlinx.coroutines.ensureActive
import java.io.File
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.os.SystemClock
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadJob
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.preference.InkShelfDataSaver
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.LocalSource
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.ui.source.browse.BrowseSourceController
import eu.kanade.tachiyomi.ui.more.AboutController
import eu.kanade.tachiyomi.ui.security.SecureActivityDelegate
import eu.kanade.tachiyomi.ui.source.InkShelfDiscoverRefreshWorker
import eu.kanade.tachiyomi.util.system.isConnectedToWifi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * A genuinely separate Compose activity: no MainActivity XML, toolbar,
 * old Conductor controllers, legacy bottom navigation or header overlays.
 *
 * The single InkShelf launcher. The original reader and domain services
 * remain shared with existing app data and Android background integrations.
 */
class InkShelf2Activity : AppCompatActivity() {
    companion object {
        const val ACTION_SHOW_DOWNLOADS = "eu.kanade.tachiyomi.inkshelf2.SHOW_DOWNLOADS"
        const val ACTION_SHOW_MANGA = "eu.kanade.tachiyomi.inkshelf2.SHOW_MANGA"
        const val ACTION_SHOW_EXTENSIONS = "eu.kanade.tachiyomi.inkshelf2.SHOW_EXTENSIONS"
        const val ACTION_SHOW_LIBRARY = "eu.kanade.tachiyomi.inkshelf2.SHOW_LIBRARY"
        const val ACTION_SHOW_RELEASE_RADAR = "eu.kanade.tachiyomi.inkshelf2.SHOW_RELEASE_RADAR"
        const val ACTION_SHOW_UPDATES = "eu.kanade.tachiyomi.inkshelf2.SHOW_UPDATES"
        const val ACTION_SHOW_APP_UPDATE = "eu.kanade.tachiyomi.inkshelf2.APP_UPDATE"
    }
    private var pendingEntryIntent by mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        cinematicSplash?.dismiss()
        cinematicSplash = null
        pendingEntryIntent = intent
    }
    private val engine by lazy { InkShelf2Engine(applicationContext) }
    private val sourcesEngine by lazy { InkShelf2SourcesEngine() }
    private val downloadManager: DownloadManager by lazy { Injekt.get() }
    private val sourceManager: SourceManager by lazy { Injekt.get() }
    private val extensionManager: ExtensionManager by lazy { Injekt.get() }
    private val preferences: PreferencesHelper by lazy { Injekt.get() }
    private val profileStore by lazy { InkShelf2ProfileStore(applicationContext) }
    private var refreshEpoch by mutableIntStateOf(0)
    private var shellForeground by mutableStateOf(false)
    private var lastBackAtMillis = 0L
    private var readerOpenInProgress by mutableStateOf(false)
    private var guideIssueOpenInProgress = false
    private var downloadStoragePrompt by mutableStateOf(false)
    private var appUpdateProgress by mutableStateOf<Int?>(null)

    private fun installPublicUpdate(url: String, onStarted: () -> Unit) {
        if (appUpdateProgress != null) return
        val uri = Uri.parse(url)
        if (!BuildConfig.INCLUDE_UPDATER || uri.scheme != "https" ||
            !uri.host.equals("github.com", true) ||
            uri.path?.startsWith("/Rainkingx/InkShelf/releases/download/") != true ||
            uri.path?.endsWith("/InkShelf.apk") != true
        ) {
            Toast.makeText(this, "Invalid update download address", Toast.LENGTH_LONG).show()
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow ARC to install unknown apps, then return and tap Download & Install again.", Toast.LENGTH_LONG).show()
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                Toast.makeText(this, "Enable Install unknown apps for ARC in Android settings.", Toast.LENGTH_LONG).show()
            }
            return
        }
        onStarted()
        appUpdateProgress = 0
        lifecycleScope.launch {
            val apk = File(cacheDir, "inkshelf-update.apk")
            val partial = File(cacheDir, "inkshelf-update.apk.part")
            try {
                withContext(Dispatchers.IO) {
                    apk.delete()
                    partial.delete()
                    val network = Injekt.get<NetworkHelper>()
                    network.client.newCall(GET(url)).execute().use { response ->
                        if (!response.isSuccessful) error("Download failed (HTTP ${response.code})")
                        val body = response.body
                        val total = body.contentLength()
                        var received = 0L
                        var lastProgress = -1
                        body.byteStream().use { input ->
                            partial.outputStream().buffered().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    output.write(buffer, 0, count)
                                    received += count
                                    val progress = if (total > 0) ((received * 100) / total).toInt().coerceIn(0, 99) else -1
                                    if (progress != lastProgress) {
                                        lastProgress = progress
                                        withContext(Dispatchers.Main) { appUpdateProgress = progress }
                                    }
                                }
                            }
                        }
                        if (received == 0L || (total > 0 && received != total)) error("Incomplete update download")
                    }
                    if (!partial.renameTo(apk)) error("Could not save update")
                    @Suppress("DEPRECATION")
                    val archive = packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
                        ?: error("Downloaded file is not a valid APK")
                    if (archive.packageName != packageName ||
                        PackageInfoCompat.getLongVersionCode(archive) <= BuildConfig.VERSION_CODE.toLong()
                    ) error("The APK is not a newer ARC public release")
                }
                // The Android installer performs the final signature and upgrade checks.
                startActivity(
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(apk.getUriCompat(this@InkShelf2Activity), "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Toast.makeText(this@InkShelf2Activity, "Update failed: ${error.message ?: "Unknown error"}. Check for updates to retry.", Toast.LENGTH_LONG).show()
            } finally {
                partial.delete()
                appUpdateProgress = null
            }
        }
    }
    private val legacyStoragePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Toast.makeText(this, if (granted) "Storage access granted. Tap download again."
            else "Storage access is needed for offline downloads.", Toast.LENGTH_LONG).show()
    }

    private fun hasDownloadStorageAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    /** Prompt only when the user tries to download, not while browsing or reading online. */
    private fun requireDownloadStorageAccess(): Boolean {
        if (hasDownloadStorageAccess()) return true
        downloadStoragePrompt = true
        return false
    }

    private fun openDownloadStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: Exception) {
                    Toast.makeText(this, "Open Android Settings > Special access > All files access.",
                        Toast.LENGTH_LONG).show()
                }
            }
        } else {
            legacyStoragePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    // Read from Android's native splash condition on the UI thread. The splash
    // remains until the initial Home, Library and Discover snapshot is ready.
    @Volatile private var initialShellReady = false
    private var cinematicSplash: InkShelf2CinematicSplash? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val activityStartedAt = SystemClock.elapsedRealtime()
        super.onCreate(savedInstanceState)
        initialShellReady = false
        ArcPerformance.begin(activityStartedAt)
        ArcPerformance.mark(activityStartedAt, "Activity initialization")
        val splashStartedAt = SystemClock.elapsedRealtime()
        val firstProcessLaunch = InkShelf2CinematicSplash.claimColdStart()
        val motionAllowed = android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled()
        val cinematic = firstProcessLaunch && savedInstanceState == null &&
            intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            motionAllowed && InkShelf2CinematicSplash.enabled(this)
        // Prevent the first Activity draw until initial Home content is
        // hydrated. On Android 12+ the system launch splash remains visible;
        // older Android keeps its normal starting window. No extra library or
        // simulated full-screen screen is needed.
        val splashRoot = window.decorView
        splashRoot.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val keepSplash = !cinematic && !initialShellReady &&
                        SystemClock.elapsedRealtime() - splashStartedAt < 8_000L
                    if (keepSplash) return false
                    if (splashRoot.viewTreeObserver.isAlive) {
                        splashRoot.viewTreeObserver.removeOnPreDrawListener(this)
                    }
                    return true
                }
            },
        )
        // The timeout needs a draw request even if a broken source never
        // finishes loading. Never leave the opening screen stuck forever.
        splashRoot.postDelayed({
            splashRoot.postInvalidateOnAnimation()
        }, 8_000L)
        pendingEntryIntent = intent
        SecureActivityDelegate.setSecure(this)
        // Restore the selected 2.0 palette before first composition (no purple flash).
        InkShelf2Themes.restore(this)
        // Existing workers remain scheduled. Register/update them after the
        // first local snapshot, away from the startup/UI thread. The timeout
        // also covers a failed or exceptionally slow first snapshot.
        lifecycleScope.launch {
            while (!initialShellReady && SystemClock.elapsedRealtime() - activityStartedAt < 8_000L) {
                delay(100L)
            }
            withContext(Dispatchers.IO) {
                val app = applicationContext
                InkShelfDiscoverRefreshWorker.schedule(app)
                InkShelf2ReleaseRadarWorker.schedule(app)
                if (BuildConfig.INCLUDE_UPDATER) eu.kanade.tachiyomi.data.updater.AppUpdateJob.setupTask(app)
                eu.kanade.tachiyomi.extension.ExtensionUpdateJob.setupTask(app)
                eu.kanade.tachiyomi.data.library.LibraryUpdateJob.setupTask(app, keepExisting = true)
            }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        ArcPerformance.mark(activityStartedAt, "Before composition")
        setContent {
            val pageState = rememberSaveableStateHolder()
            val openedFromDownloadNotice = intent.action == ACTION_SHOW_DOWNLOADS
            var tab by rememberSaveable {
                mutableStateOf(if (openedFromDownloadNotice) InkShelf2Tab.ACCOUNT else InkShelf2Tab.HOME)
            }
            var profileName by remember { mutableStateOf(profileStore.displayName()) }
            var welcomeOpen by rememberSaveable {
                mutableStateOf(!profileStore.hasCompletedWelcome())
            }
            var welcomeStep by rememberSaveable { mutableIntStateOf(0) }
            var searchFocusEpoch by rememberSaveable { mutableIntStateOf(0) }
            var discoverSearchPreset by rememberSaveable { mutableStateOf("") }
            var guideIssueSearch by remember { mutableStateOf<InkShelf2GuideIssue?>(null) }
            var guideIssuePicker by remember { mutableStateOf<InkShelf2GuideIssue?>(null) }
            var guideOpeningId by remember { mutableStateOf<Int?>(null) }
            var guideReadError by remember { mutableStateOf<String?>(null) }
            var guideCollectedOffer by remember { mutableStateOf<Pair<Int, ArcGuideCollections.Offer>?>(null) }
            var savedGuideIds by remember { mutableStateOf(InkShelf2GuidesData.savedGuideIds(applicationContext)) }
            var libraryGuideId by rememberSaveable { mutableStateOf<Int?>(null) }
            var downloadingGuideId by remember { mutableStateOf<Int?>(null) }
            var guideCollectionPicker by remember {
                mutableStateOf<InkShelf2GuideCollections.Collection?>(null)
            }
            // Each explicit search has its own saved composition state.
            var discoverSearchSession by rememberSaveable { mutableIntStateOf(0) }
            var nextDiscoverSession by rememberSaveable { mutableIntStateOf(0) }
            val discoverSessions = remember { mutableSetOf(discoverSearchSession) }
            fun clearDiscoverSearch() {
                discoverSearchPreset = ""
                guideIssueSearch = null
                searchFocusEpoch = 0
                nextDiscoverSession += 1
                discoverSearchSession = nextDiscoverSession
                discoverSessions.add(discoverSearchSession)
            }
            var sourceHubOpen by rememberSaveable { mutableStateOf(false) }
            var metronOpen by rememberSaveable { mutableStateOf(false) }
            var themesOpen by rememberSaveable { mutableStateOf(false) }
            var downloadsOpen by rememberSaveable { mutableStateOf(openedFromDownloadNotice) }
            var historyOpen by rememberSaveable { mutableStateOf(false) }
            var updatesOpen by rememberSaveable { mutableStateOf(false) }
            var backupOpen by rememberSaveable { mutableStateOf(false) }
            var importOpen by rememberSaveable { mutableStateOf(false) }
            var settingsOpen by rememberSaveable { mutableStateOf(false) }
            var notificationsOpen by rememberSaveable { mutableStateOf(false) }
            var achievementsOpen by rememberSaveable { mutableStateOf(false) }
            var achievementLookup by remember { mutableStateOf<ArcSeriesAchievement?>(null) }
            var readingChallengePicker by remember { mutableStateOf<ArcCollectibleCover?>(null) }
            var fromAchievementCover by remember { mutableStateOf(false) }
            var earnedCovers by remember {
                mutableStateOf(if (ArcAchievementShelf.enabled) ArcAchievementShelf.earned(applicationContext) else emptySet())
            }
            var achievementLibrarySeen by remember { mutableStateOf(false) }
            var achievementCreateRequested by rememberSaveable { mutableStateOf(false) }
            var hulkPreviewCount by rememberSaveable { mutableStateOf<Int?>(null) }
            var hulkPreviewRevealed by rememberSaveable { mutableStateOf(false) }
            var coverReveal by rememberSaveable { mutableStateOf<String?>(null) }
            var radarOpen by rememberSaveable { mutableStateOf(false) }
            var sourceHubMode by rememberSaveable { mutableStateOf("Sources") }
            var updateAllExtensionsRequested by remember { mutableStateOf(false) }
            var externalRepoDraft by rememberSaveable { mutableStateOf("") }
            var updateNotes by remember { mutableStateOf<Pair<String, String>?>(null) }
            val appNoticePrefs = remember {
                applicationContext.getSharedPreferences("inkshelf_app_update_notice_${BuildConfig.VERSION_CODE}", android.content.Context.MODE_PRIVATE)
            }
            var availableAppUpdate by remember {
                mutableStateOf(appNoticePrefs.getString("version", null))
            }
            fun savedAppUpdateNotes(): Pair<String, String>? {
                val notes = appNoticePrefs.getString("notes", null) ?: return null
                val url = appNoticePrefs.getString("url", null) ?: return null
                return notes to url
            }
            var checkingAppUpdate by remember { mutableStateOf(false) }
            val updateScope = rememberCoroutineScope()
            val appUpdateChecker = remember { AppUpdateChecker() }

            fun checkAppUpdate(manual: Boolean) {
                if (!BuildConfig.INCLUDE_UPDATER || checkingAppUpdate ||
                    (!manual && !InkShelfDataSaver.allowsAutomaticNetwork(applicationContext))) return
                checkingAppUpdate = true
                updateScope.launch {
                    try {
                        val result = appUpdateChecker.checkForUpdate(
                            applicationContext,
                            isUserPrompt = manual,
                            doExtrasAfterNewUpdate = false,
                        )
                        if (result is AppUpdateResult.NewUpdate) {
                            val release = result.release
                            val uri = Uri.parse(release.downloadLink)
                            if (uri.scheme == "https" && uri.host.equals("github.com", true) &&
                                uri.path?.startsWith("/Rainkingx/InkShelf/releases/download/") == true &&
                                uri.path?.endsWith("/InkShelf.apk") == true
                            ) {
                                val notice = ("New version: " + release.version + "\n\n" +
                                    release.info).take(12_000) to release.downloadLink
                                availableAppUpdate = release.version
                                appNoticePrefs.edit().putString("version", release.version)
                                    .putString("notes", notice.first).putString("url", notice.second).apply()
                                // Automatic checks leave a persistent bell notice instead of interrupting reading.
                                if (manual) updateNotes = notice
                                AppUpdateNotifier.releasePageUrl = release.releaseLink
                                // Keep the foreground dialog useful even when Android
                                // notification permission is disabled.
                                runCatching { AppUpdateNotifier(this@InkShelf2Activity).promptUpdate(release) }
                            } else if (manual) {
                                Toast.makeText(this@InkShelf2Activity, "No verified update APK found", Toast.LENGTH_LONG).show()
                            }
                        } else if (manual) {
                            availableAppUpdate = null
                            appNoticePrefs.edit().clear().apply()
                            Toast.makeText(this@InkShelf2Activity, "You're up to date", Toast.LENGTH_SHORT).show()
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        if (manual) Toast.makeText(this@InkShelf2Activity,
                            "Could not check for updates. Try again later.", Toast.LENGTH_LONG).show()
                    } finally {
                        checkingAppUpdate = false
                    }
                }
            }

            LaunchedEffect(refreshEpoch, welcomeOpen) {
                // The existing updater rate-limits automatic checks to once per day.
                // Avoid interrupting first-run setup and never upgrade debug APKs.
                if (!welcomeOpen && BuildConfig.INCLUDE_UPDATER) {
                    delay(1_500)
                    checkAppUpdate(manual = false)
                }
            }
            var activeSourceId by rememberSaveable { mutableStateOf<Long?>(null) }
            var selectedDay by remember { mutableStateOf<InkShelf2Engine.Day?>(null) }
            // Character destinations belong to the shell, not to Home's composition.
            var characterId by rememberSaveable { mutableStateOf("") }
            var jumpToCharacterGuide by rememberSaveable { mutableStateOf(false) }
            var characterDirectoryOpen by rememberSaveable { mutableStateOf(false) }
            var characterFromSearch by rememberSaveable { mutableStateOf(false) }
            val activeCharacter = ArcCharacters.characters.firstOrNull { it.id == characterId }
            fun closeCharacterRoutes() {
                characterId = ""
                characterDirectoryOpen = false
                characterFromSearch = false
            }
            var selectedDiscoverShelf by rememberSaveable { mutableStateOf<String?>(null) }
            // Owned by the shell so reselecting the already-active Home tab
            // closes The Pulse instead of being ignored by bottom navigation.
            var pulseExpanded by rememberSaveable { mutableStateOf(false) }
            var pulseStartsWithVideos by rememberSaveable { mutableStateOf(false) }
            var discoverBarcodeOpen by rememberSaveable { mutableStateOf(false) }
            var pulseReturnToTab by rememberSaveable { mutableStateOf("") }
            var pulseHasNewStories by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                // A cached headline can light the dot even when launched into
                // Library/Discover. Home's feed callback updates it on refresh.
                pulseHasNewStories = InkShelf2PulseStatus.hasUnread(
                    applicationContext, InkShelf2PulseFeed.cached(applicationContext),
                )
            }
            // MangaImpl.equals compares only URL and source, so an updated
            // database row may be 'equal' despite having new synopsis/cover
            // metadata. Use identity changes to refresh the Compose details.
            var selected by remember {
                mutableStateOf<Manga?>(null, referentialEqualityPolicy())
            }
            // Related-comic clicks keep a native Details back stack. This is
            // navigation state only; source URLs and reader data are untouched.
            var comicBackStack by remember { mutableStateOf<List<Manga>>(emptyList()) }
            var loadingIssues by remember { mutableStateOf(false) }
            var issuesError by remember { mutableStateOf<String?>(null) }
            var sourceLinkError by remember { mutableStateOf<String?>(null) }

            // Cross-destination navigation owns the return route. Child pages
            // retain their existing local Back handlers and saveable scroll state.
            val returnRoutes = remember { ArcNavigationHistory<() -> Unit>() }
            fun captureReturnRoute(): () -> Unit {
                val saved_tab = tab
                val saved_characterId = characterId
                val saved_characterFromSearch = characterFromSearch
                val saved_characterDirectoryOpen = characterDirectoryOpen
                val saved_selectedDiscoverShelf = selectedDiscoverShelf
                val saved_selectedDay = selectedDay
                val saved_pulseExpanded = pulseExpanded
                val saved_pulseStartsWithVideos = pulseStartsWithVideos
                val saved_notificationsOpen = notificationsOpen
                val saved_achievementsOpen = achievementsOpen
                val saved_fromAchievementCover = fromAchievementCover
                val saved_radarOpen = radarOpen
                val saved_sourceHubOpen = sourceHubOpen
                val saved_sourceHubMode = sourceHubMode
                val saved_activeSourceId = activeSourceId
                val saved_metronOpen = metronOpen
                val saved_themesOpen = themesOpen
                val saved_downloadsOpen = downloadsOpen
                val saved_historyOpen = historyOpen
                val saved_updatesOpen = updatesOpen
                val saved_backupOpen = backupOpen
                val saved_importOpen = importOpen
                val saved_settingsOpen = settingsOpen
                val saved_libraryGuideId = libraryGuideId
                val saved_guideReadError = guideReadError
                val saved_discoverSearchSession = discoverSearchSession
                val saved_discoverSearchPreset = discoverSearchPreset
                val saved_searchFocusEpoch = searchFocusEpoch
                val saved_guideIssueSearch = guideIssueSearch
                val saved_selected = selected
                val saved_comicBackStack = comicBackStack
                return {
                    tab = saved_tab
                    characterId = saved_characterId
                    characterFromSearch = saved_characterFromSearch
                    characterDirectoryOpen = saved_characterDirectoryOpen
                    selectedDiscoverShelf = saved_selectedDiscoverShelf
                    selectedDay = saved_selectedDay
                    pulseExpanded = saved_pulseExpanded
                    pulseStartsWithVideos = saved_pulseStartsWithVideos
                    notificationsOpen = saved_notificationsOpen
                    achievementsOpen = saved_achievementsOpen
                    fromAchievementCover = saved_fromAchievementCover
                    radarOpen = saved_radarOpen
                    sourceHubOpen = saved_sourceHubOpen
                    sourceHubMode = saved_sourceHubMode
                    activeSourceId = saved_activeSourceId
                    metronOpen = saved_metronOpen
                    themesOpen = saved_themesOpen
                    downloadsOpen = saved_downloadsOpen
                    historyOpen = saved_historyOpen
                    updatesOpen = saved_updatesOpen
                    backupOpen = saved_backupOpen
                    importOpen = saved_importOpen
                    settingsOpen = saved_settingsOpen
                    libraryGuideId = saved_libraryGuideId
                    guideReadError = saved_guideReadError
                    discoverSearchSession = saved_discoverSearchSession
                    discoverSearchPreset = saved_discoverSearchPreset
                    searchFocusEpoch = saved_searchFocusEpoch
                    guideIssueSearch = saved_guideIssueSearch
                    selected = saved_selected
                    comicBackStack = saved_comicBackStack
                    sourceLinkError = null
                    issuesError = null
                    loadingIssues = selected != null
                }
            }

            fun returnToPreviousRoute(): Boolean {
                val restore = returnRoutes.pop() ?: return false
                val oldSession = discoverSearchSession
                restore()
                if (oldSession != discoverSearchSession) {
                    pageState.removeState("discover:$oldSession")
                    discoverSessions.remove(oldSession)
                }
                lastBackAtMillis = 0L
                return true
            }

            fun openTab(destination: InkShelf2Tab, root: Boolean = false) {
                lastBackAtMillis = 0L
                if (root) {
                    returnRoutes.clear()
                    discoverSessions.forEach { pageState.removeState("discover:$it") }
                    discoverSessions.clear()
                } else {
                    returnRoutes.push(captureReturnRoute())
                }
                closeCharacterRoutes()
                if (tab == InkShelf2Tab.GUIDES) {
                    libraryGuideId = null
                    guideIssuePicker = null
                    guideCollectionPicker = null
                    guideCollectedOffer = null
                }
                if (destination == InkShelf2Tab.DISCOVER) clearDiscoverSearch()
                tab = destination
                selected = null
                comicBackStack = emptyList()
                sourceLinkError = null
                issuesError = null
                loadingIssues = false
                sourceHubOpen = false
                updateAllExtensionsRequested = false
                metronOpen = false
                themesOpen = false
                downloadsOpen = false
                historyOpen = false
                updatesOpen = false
                backupOpen = false
                importOpen = false
                settingsOpen = false
                notificationsOpen = false
                achievementsOpen = false
                achievementLookup = null
                readingChallengePicker = null
                fromAchievementCover = false
                achievementCreateRequested = false
                radarOpen = false
                activeSourceId = null
                selectedDay = null
                selectedDiscoverShelf = null
                pulseExpanded = false
            }

            fun openComicSearch(query: String = "") {
                openTab(InkShelf2Tab.DISCOVER)
                discoverSearchPreset = query
                searchFocusEpoch += 1
            }

            fun openHulkChallenge() {
                val event = InkShelf2PersonalEvents.catalogue(applicationContext)
                    .firstOrNull { it.batcaveSlug == ArcAchievementRequirements.HULK_SLUG }
                if (event == null) {
                    openComicSearch("World War Hulk")
                } else {
                    openTab(InkShelf2Tab.GUIDES)
                    libraryGuideId = event.id
                    guideReadError = null
                }
            }

            fun awardCovers(candidates: List<ArcCollectibleCover>, reveal: Boolean = true) {
                if (!ArcAchievementShelf.enabled) return
                val newCovers = candidates.distinct().filterNot { it in earnedCovers }
                if (newCovers.isEmpty()) return
                ArcAchievementShelf.recordEarned(applicationContext, newCovers)
                earnedCovers = earnedCovers + newCovers
                if (reveal && coverReveal != "preview") {
                    val pending = coverReveal.orEmpty().split(',').filter(String::isNotBlank)
                    coverReveal = (pending + newCovers.map { it.key }).distinct().joinToString(",")
                }
            }

            fun onEventAchievementProgress(
                guide: InkShelf2Guide, order: List<InkShelf2GuideIssue>, readIds: Set<String>, actualReadIds: Set<String>,
            ) {
                if (!ArcAchievementShelf.enabled || achievementsOpen) return
                val hulk = guide.batcaveSlug == ArcAchievementRequirements.HULK_SLUG
                val previewCount = hulkPreviewCount
                if (previewCount != null && hulk) {
                    if (previewCount == ArcAchievementRequirements.HULK_COUNT && !hulkPreviewRevealed) {
                        hulkPreviewRevealed = true
                        coverReveal = "preview"
                    }
                    return
                }
                awardCovers(buildList {
                    if (hulk && ArcAchievementRequirements.hulkFinished(order, readIds)) add(ArcCollectibleCover.HULK)
                    if (guide.type == "CUSTOM" && order.isNotEmpty()) add(ArcCollectibleCover.EDITOR)
                    if (guide.type != "CUSTOM" && ArcAchievementRequirements.essentialFinished(order, readIds)) {
                        add(ArcCollectibleCover.MAIN_EVENT)
                    }
                    if (ArcCollectibleCover.LONG_WAY !in earnedCovers && ArcAchievementRequirements.completeFinished(
                            InkShelf2PersonalEvents.completeAchievementOrder(applicationContext, guide), order, actualReadIds,
                        )
                    ) add(ArcCollectibleCover.LONG_WAY)
                })
            }

            var achievementSignals by remember { mutableIntStateOf(0) }
            DisposableEffect(Unit) {
                val stop = if (ArcAchievementShelf.enabled) {
                    ArcAchievementShelf.listenForSignals(applicationContext) { achievementSignals++ }
                } else null
                onDispose { stop?.invoke() }
            }
            LaunchedEffect(shellForeground, welcomeOpen, coverReveal, achievementSignals) {
                if (ArcAchievementShelf.enabled && shellForeground && !welcomeOpen && coverReveal == null) {
                    awardCovers(ArcAchievementShelf.pending(applicationContext))
                }
            }

            fun closeCoverReveal() {
                if (coverReveal != null && coverReveal != "preview") ArcAchievementShelf.dismissLogoHint(applicationContext)
                coverReveal = null
            }

            fun openPulse(videos: Boolean = false) {
                // The shortcut is a route to the existing full Pulse screen,
                // not a fifth tab or a second/duplicated feed.
                // Pulse is an overlay route: leave the current tab and child
                // destination untouched so Back returns to exactly that page.
                pulseStartsWithVideos = videos
                pulseExpanded = true
                if (!videos) {
                    InkShelf2PulseStatus.markViewed(applicationContext)
                    pulseHasNewStories = false
                }
            }
            fun closePulse() {
                pulseExpanded = false
                pulseReturnToTab = ""
            }
            val installedExtensions by extensionManager.installedExtensionsFlow.collectAsState()
            val availableExtensions by extensionManager.availableExtensionsFlow.collectAsState()
            val untrustedExtensions by extensionManager.untrustedExtensionsFlow.collectAsState()
            val pausedExtensionPackages = preferences.inkShelf2PausedExtensions().get()
            val extensionUpdates = installedExtensions
                .filterNot { it.pkgName in pausedExtensionPackages }
                .mapNotNull { installed ->
                availableExtensions.firstOrNull { available ->
                    available.pkgName == installed.pkgName &&
                        (available.versionCode > installed.versionCode || available.libVersion > installed.libVersion)
                }?.let { installed to it }
            }.sortedBy { it.first.name.lowercase() }
            var checkingExtensionUpdates by remember { mutableStateOf(false) }
            val notificationScope = rememberCoroutineScope()
            // Populate the 2.0 bell when the app starts; use the existing
            // extension repository manager, not a duplicate HTTP client.
            LaunchedEffect(Unit) {
                while (!initialShellReady && SystemClock.elapsedRealtime() - activityStartedAt < 8_000L) {
                    delay(100L)
                }
                if (InkShelfDataSaver.allowsAutomaticNetwork(applicationContext) && preferences.extensionRepos().get().isNotEmpty()) {
                    checkingExtensionUpdates = true
                    try {
                        extensionManager.findAvailableExtensions()
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        // An unavailable repository should not block Home.
                    } finally {
                        checkingExtensionUpdates = false
                    }
                }
            }
            val catalogueSources by sourceManager.catalogueSources.collectAsState(initial = emptyList())
            val enabledLanguages = preferences.enabledLanguages().get()
            val hiddenSources = preferences.hiddenSources().get()
            val pausedIds = InkShelf2ExtensionPause.pausedSourceIds()
            val enabledSources = catalogueSources.filter {
                it.id != LocalSource.ID && it.lang in enabledLanguages &&
                    it.id.toString() !in hiddenSources && it.id !in pausedIds
            }
            val enabledSourceIds = enabledSources.map { it.id }.toSet()
            val batCaveCatalogue = enabledSources.firstOrNull {
                it.name.contains("batcave", ignoreCase = true)
            }
            val liveShelf = selectedDiscoverShelf?.takeIf {
                it == "New This Week" || it == "Trending Right Now"
            }
            val discoverPager = remember(batCaveCatalogue, liveShelf) {
                val source = batCaveCatalogue
                when {
                    source == null -> null
                    liveShelf == "New This Week" && source.supportsLatest ->
                        InkShelf2DiscoverPager(source, sourcesEngine, latest = true)
                    liveShelf == "Trending Right Now" ->
                        InkShelf2DiscoverPager(source, sourcesEngine, latest = false)
                    else -> null
                }
            }
            val curatedPager = remember(batCaveCatalogue, selectedDiscoverShelf) {
                val terms = InkShelf2DiscoverCuration.seeAllSearchTerms(selectedDiscoverShelf.orEmpty())
                if (batCaveCatalogue == null || terms.isEmpty()) null
                else InkShelf2CuratedPager(batCaveCatalogue, sourcesEngine, terms)
            }
            // A result is emitted only by the event end-of-issue button.
            var eventAdvance by rememberSaveable { mutableStateOf<String?>(null) }
            val eventReader = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                val data = result.data
                if (result.resultCode == RESULT_OK && data != null && data.hasExtra(ReaderActivity.EVENT_GUIDE_ID)) {
                    eventAdvance = "${data.getIntExtra(ReaderActivity.EVENT_GUIDE_ID, 0)}:" +
                        "${data.getIntExtra(ReaderActivity.EVENT_ISSUE_ID, 0)}:" +
                        data.getBooleanExtra(ReaderActivity.EVENT_ESSENTIAL, true).toString()
                }
                refreshEpoch += 1
            }
            fun openGuideIssue(guideId: Int, requestedIssue: InkShelf2GuideIssue, essentialMode: Boolean) {
                if (guideOpeningId == null) {
                    guideOpeningId = requestedIssue.id
                    guideReadError = null
                    guideCollectedOffer = null
                    lifecycleScope.launch {
                        try {
                            val collectionScope = ArcGuideCollections.eventScope(guideId)
                            val chosen = ArcGuideCollections.selected(applicationContext, collectionScope, requestedIssue)
                            if (chosen != null) {
                                val manga = ArcGuideCollections.openSelection(sourcesEngine, enabledSources, requestedIssue, chosen)
                                if (manga != null && tab == InkShelf2Tab.GUIDES) {
                                    // Normal collection details: deliberately no event reader/progress binding.
                                    comicBackStack = emptyList()
                                    sourceLinkError = null
                                    issuesError = null
                                    loadingIssues = true
                                    selected = manga
                                } else if (manga == null) {
                                    guideReadError = getString(eu.kanade.tachiyomi.R.string.arc_l10n_saved_collection_unavailable)
                                }
                                return@launch
                            }
                            var matchDiagnostic = ""
                            val local = try {
                                val guide = InkShelf2PersonalEvents.catalogue(applicationContext).firstOrNull { it.id == guideId }
                                if (guide == null) null else InkShelf2GuideProgress.load(applicationContext, listOf(guide))[guideId]
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Exception) { null }
                            val savedTarget = local?.let {
                                InkShelf2GuideProgress.resumeTarget(applicationContext, guideId, requestedIssue.id, it,
                                    if (requestedIssue.explicitSource == LocalSource.ID) enabledSourceIds + LocalSource.ID else enabledSourceIds)
                            }
                            val offlineTarget = local?.let {
                                try {
                                    InkShelf2GuideDownloads.offlineTarget(it, requestedIssue.id, downloadManager)
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Exception) { null }
                            }
                            // The pinned source owns the saved page; offline duplicates are fallback only.
                            val resume = savedTarget ?: offlineTarget
                            val cachedCollection = if (resume == null && requestedIssue.explicitSource == null)
                                ArcGuideCollections.find(applicationContext, sourcesEngine, enabledSources, requestedIssue, cachedOnly = true)
                                else null
                            val reading = resume?.let { InkShelf2GuideAutoReader.Resolved(it.manga, it.chapter) }
                                ?: if (requestedIssue.explicitSource != null || cachedCollection != null) null else InkShelf2GuideAutoReader.resolve(
                                applicationContext,
                                sourcesEngine, enabledSources, requestedIssue,
                                onDiagnostic = { matchDiagnostic = it },
                            )
                            val localFallback = if (reading == null && !requestedIssue.sourceUnavailable) {
                                local?.issues?.get(requestedIssue.id)?.targets.orEmpty()
                                    .filter { it.manga.source in enabledSourceIds && it.chapter.id != null }
                                    .distinctBy { it.chapter.id }.singleOrNull()
                            } else null
                            val resolvedReading = reading ?: localFallback?.let {
                                InkShelf2GuideAutoReader.Resolved(it.manga, it.chapter)
                            }
                            if (resolvedReading != null) {
                                InkShelf2GuidesData.start(
                                    applicationContext, guideId, requestedIssue.id,
                                )
                                val mangaId = resolvedReading.manga.id
                                val chapterId = resolvedReading.chapter.id
                                if (mangaId != null && chapterId != null) {
                                    InkShelf2GuidesData.rememberChapter(
                                        applicationContext, guideId, requestedIssue.id, mangaId, chapterId,
                                    )
                                }
                                eventReader.launch(ReaderActivity.newIntent(this@InkShelf2Activity, resolvedReading.manga, resolvedReading.chapter).apply {
                                    putExtra(ReaderActivity.EVENT_GUIDE_ID, guideId)
                                    putExtra(ReaderActivity.EVENT_ISSUE_ID, requestedIssue.id)
                                    putExtra(ReaderActivity.EVENT_ESSENTIAL, essentialMode)
                                })
                            } else {
                                val offer = cachedCollection ?: ArcGuideCollections.find(
                                    applicationContext, sourcesEngine, enabledSources, requestedIssue,
                                )
                                if (offer != null && tab == InkShelf2Tab.GUIDES) {
                                    guideCollectedOffer = guideId to offer
                                } else {
                                    guideReadError =
                                        "Could not match " + requestedIssue.displayName +
                                        " to a readable issue in the installed extensions. " +
                                        "The guide order is unchanged." +
                                        if (matchDiagnostic.isBlank()) "" else "\n" + matchDiagnostic
                                }
                            }
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            guideReadError =
                                "Could not open this issue from your sources. Try again later."
                        } finally {
                            guideOpeningId = null
                        }
                    }
                }
            }
            LaunchedEffect(Unit) { InkShelf2EditorialEvents.loadCached(applicationContext) }
            LaunchedEffect(eventAdvance) {
                val advance = eventAdvance ?: return@LaunchedEffect
                val fields = advance.split(':')
                val guideId = fields.getOrNull(0)?.toIntOrNull() ?: return@LaunchedEffect
                val issueId = fields.getOrNull(1)?.toIntOrNull() ?: return@LaunchedEffect
                val essential = fields.getOrNull(2) == "true"
                InkShelf2EditorialEvents.loadCached(applicationContext)
                val guide = InkShelf2PersonalEvents.catalogue(applicationContext).firstOrNull { it.id == guideId } ?: return@LaunchedEffect
                val all = InkShelf2PersonalEvents.order(applicationContext, guide)
                val order = InkShelf2GuideReadingSelection.issuesForMode(all, essential)
                val state = try {
                    InkShelf2GuideProgress.load(applicationContext, listOf(guide))[guideId] ?: InkShelf2GuideProgress.EventState()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) { InkShelf2GuideProgress.EventState() }
                val read = InkShelf2GuideProgress.effectiveRead(applicationContext, guideId, state)
                val next = InkShelf2GuideReadingSelection.after(order, issueId, read)
                InkShelf2GuidesData.setEssentialMode(applicationContext, guideId, essential)
                if (next != null) openGuideIssue(guideId, next, essential)
                else Toast.makeText(this@InkShelf2Activity, "End of selected reading order", Toast.LENGTH_SHORT).show()
                // Clearing the effect key before the suspended database read would cancel the advance.
                eventAdvance = null
            }

            var home by remember { mutableStateOf<InkShelf2Engine.Home?>(null) }
            val eventCoverUpdates = emptyMap<Int, String>()
            var eventCatalogueVisible by remember { mutableStateOf(false) }
            // No bulk Metron prefetch; visible cards use cached or on-demand artwork.
            var library by remember { mutableStateOf<List<InkShelf2LibraryItem>>(emptyList()) }
            var discover by remember { mutableStateOf<InkShelf2Engine.Discover?>(null) }
            // CPU-heavy editorial ranking must never run in composition or
            // compete with the first Home frame. Retain the last shelves on
            // refresh, but immediately discard them when enabled sources change.
            var curatedShelves by remember(enabledSourceIds) {
                mutableStateOf<List<InkShelf2DiscoverCuration.Shelf>>(emptyList())
            }
            var curatedLoading by remember(enabledSourceIds) { mutableStateOf(true) }
            val curationDay = InkShelf2DailyRotation.localDayStamp()
            LaunchedEffect(discover, library, enabledSourceIds, curationDay) {
                curatedLoading = true
                try {
                    while (!initialShellReady && SystemClock.elapsedRealtime() - activityStartedAt < 8_000L) {
                        delay(100L)
                    }
                    val cachedDiscover = discover
                    val cachedLibrary = library
                    val started = SystemClock.elapsedRealtime()
                    val shelves = withContext(Dispatchers.Default) {
                        InkShelf2DiscoverCuration.build(cachedDiscover, cachedLibrary, enabledSourceIds)
                    }
                    curatedShelves = shelves
                    ArcPerformance.recordCuration(activityStartedAt, SystemClock.elapsedRealtime() - started)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    android.util.Log.w("InkShelf2", "Discover collection preparation failed", error)
                } finally {
                    curatedLoading = false
                }
            }
            var chapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }
            var manualRefreshEpoch by remember { mutableIntStateOf(0) }
            var refreshingDetails by remember { mutableStateOf(false) }
            var requestedRefresh by remember { mutableStateOf<Pair<Long, String>?>(null) }
            var detailsRevision by remember { mutableIntStateOf(0) }
            var downloadQueue by remember { mutableStateOf<List<InkShelf2QueueEntry>>(emptyList()) }
            var offlineSeries by remember { mutableStateOf<List<InkShelf2SavedSeries>>(emptyList()) }
            var downloadsWifiRequired by remember { mutableStateOf(false) }
            var downloadsPaused by remember { mutableStateOf(false) }
            var downloadsChecked by remember { mutableStateOf(false) }
            var readingHistory by remember { mutableStateOf<List<InkShelf2HistoryEntry>>(emptyList()) }
            var recentIssueUpdates by remember { mutableStateOf<List<InkShelf2RecentUpdate>>(emptyList()) }

            LaunchedEffect(downloadsOpen, library, shellForeground) {
                if (!downloadsOpen) downloadsChecked = false
                if (downloadsOpen && shellForeground) {
                    downloadManager.awaitDownloadCacheReady()
                    var lastScan = 0L
                    var lastQueueState: List<Pair<Long?, Download.State>>? = null
                    while (true) {
                        downloadQueue = downloadManager.queue.map { job ->
                            InkShelf2QueueEntry(
                                manga = job.manga,
                                chapter = job.chapter,
                                status = job.status,
                                percent = job.progress.coerceIn(0, 100),
                            )
                        }
                        val queueState = downloadQueue.map { it.chapter.id to it.status }
                        val now = SystemClock.elapsedRealtime()
                        if (queueState != lastQueueState || now - lastScan >= 30_000L) {
                            offlineSeries = withContext(Dispatchers.IO) {
                                library.mapNotNull { item ->
                                    val count = downloadManager.getDownloadCount(item.manga)
                                    if (count > 0) InkShelf2SavedSeries(item.manga, count) else null
                                }.sortedBy { it.manga.title.lowercase() }
                            }
                            lastQueueState = queueState
                            lastScan = now
                            downloadsChecked = true
                        }
                        downloadsWifiRequired = preferences.downloadOnlyOverWifi() &&
                            !applicationContext.isConnectedToWifi()
                        downloadsPaused = downloadManager.isPaused()
                        delay(if (downloadQueue.isEmpty()) 5_000L else 1_500L)
                    }
                }
            }
            LaunchedEffect(historyOpen, radarOpen, refreshEpoch) {
                if (historyOpen || radarOpen) readingHistory = engine.loadHistory()
            }
            LaunchedEffect(updatesOpen, refreshEpoch) {
                if (updatesOpen) recentIssueUpdates = engine.recentUpdates()
            }

            LaunchedEffect(refreshEpoch, enabledSourceIds) {
                // Share one local snapshot across all three screens. If one
                // query fails, preserve the existing independent error recovery.
                val snapshotStarted = SystemClock.elapsedRealtime()
                ArcPerformance.mark(activityStartedAt, "First snapshot started")
                val libraryRows = try {
                    engine.loadLibraryRows()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    android.util.Log.w("InkShelf2", "Shared library snapshot unavailable", error)
                    null
                }
                val rowsFinished = SystemClock.elapsedRealtime()
                val refreshedDiscover = try {
                    engine.loadDiscover(enabledSourceIds, libraryRows)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    android.util.Log.w("InkShelf2", "Discover refresh failed", error)
                    null
                }
                val discoverFinished = SystemClock.elapsedRealtime()
                val refreshedHome = try {
                    engine.loadHome(enabledSourceIds, refreshedDiscover, libraryRows)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    android.util.Log.w("InkShelf2", "Home refresh failed", error)
                    null
                }
                val homeFinished = SystemClock.elapsedRealtime()
                val refreshedLibrary = try {
                    engine.loadLibrary(libraryRows)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    android.util.Log.w("InkShelf2", "Library refresh failed", error)
                    null
                }
                val snapshotFinished = SystemClock.elapsedRealtime()
                ArcPerformance.recordSnapshot(activityStartedAt, ArcPerformance.Snapshot(
                    totalMs = snapshotFinished - snapshotStarted,
                    libraryQueryMs = rowsFinished - snapshotStarted,
                    discoverMs = discoverFinished - rowsFinished,
                    homeMs = homeFinished - discoverFinished,
                    libraryMs = snapshotFinished - homeFinished,
                    complete = libraryRows != null && refreshedDiscover != null &&
                        refreshedHome != null && refreshedLibrary != null,
                ))
                if (BuildConfig.DEBUG) {
                    android.util.Log.d("ArcPerformance", "Local shell snapshot: ${snapshotFinished - snapshotStarted}ms")
                }

                if (refreshedHome != null) home = refreshedHome
                if (refreshedLibrary != null) {
                    library = refreshedLibrary
                    if (ArcAchievementShelf.enabled && libraryRows != null) {
                        if (refreshedLibrary.isNotEmpty()) {
                            // Existing collections earn the cover quietly on upgrade.
                            awardCovers(listOf(ArcCollectibleCover.COLLECTION), reveal = achievementLibrarySeen && !welcomeOpen)
                        }
                        if (ArcCollectibleCover.VAULT !in earnedCovers) {
                            lifecycleScope.launch {
                                try {
                                    engine.observePausedAchievements(refreshedLibrary)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    android.util.Log.w("InkShelf2", "Could not observe paused reading challenges", e)
                                }
                            }
                        }
                        achievementLibrarySeen = true
                    }
                }
                if (refreshedDiscover != null) discover = refreshedDiscover

                if (!initialShellReady) {
                    ArcPerformance.mark(activityStartedAt, "Snapshot published")
                    // The visible Coil image request loads artwork on demand.
                    // Never delay entry for a network image or decode it twice.
                    // Give the static first frame a chance to compose.
                    withFrameNanos { }
                    initialShellReady = true
                    ArcPerformance.recordReady(activityStartedAt)
                    // A plain readiness flag does not recompose on its own.
                    // Schedule the frame that releases the pre-draw gate.
                    window.decorView.postInvalidateOnAnimation()
                }

                // An extension pause can leave every cached Discover card
                // pointing at XOXO. Rebuild missing shelves from the other
                // enabled extensions AFTER the first UI frame; never delay the
                // splash, hijack a saved comic or create library favourites.
                if (refreshedDiscover != null && enabledSourceIds.isNotEmpty() &&
                    InkShelfDataSaver.allowsAutomaticNetwork(applicationContext)) {
                    val missing = InkShelf2RecommendationRecovery.missing(
                        refreshedDiscover, enabledSourceIds,
                    )
                    if (InkShelf2RecommendationRecovery.claimAttempt(
                            applicationContext, enabledSourceIds, missing,
                        )
                    ) {
                        try {
                            InkShelf2RecommendationRecovery.refresh(applicationContext, missing)
                            // The network can fail independently per source; use
                            // whatever successful cache entries were recovered.
                            val updated = engine.loadDiscover(enabledSourceIds)
                            discover = updated
                            home = engine.loadHome(enabledSourceIds, updated)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (error: Exception) {
                            android.util.Log.w("InkShelf2", "Recommendation source recovery failed", error)
                        }
                    }
                }
            }
            // Replenish all themed shelves after Home is ready, never block startup.
            LaunchedEffect(home != null, enabledSourceIds, refreshEpoch, shellForeground) {
                if (!shellForeground || home == null || enabledSourceIds.isEmpty() ||
                    !InkShelfDataSaver.allowsAutomaticNetwork(applicationContext)) return@LaunchedEffect
                try {
                    if (engine.refreshCuratedPicks(enabledSourceIds)) {
                        val updated = engine.loadDiscover(enabledSourceIds)
                        home = engine.loadHome(enabledSourceIds, updated)
                        discover = updated
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    android.util.Log.w("InkShelf2", "Curated daily picks refresh failed", error)
                }
            }
            // InkShelf 1's flow: show Comic Details immediately, then fetch
            // its metadata and issue list asynchronously. Do not block the
            // navigation with a multi-extension search or a loading page.
            LaunchedEffect(selected?.source, selected?.url, refreshEpoch, manualRefreshEpoch) {
                val comic = selected
                issuesError = null
                if (comic == null) {
                    chapters = emptyList()
                    loadingIssues = false
                    refreshingDetails = false
                    return@LaunchedEffect
                }

                if (requestedRefresh == (comic.source to comic.url)) {
                    requestedRefresh = null
                    loadingIssues = true
                    refreshingDetails = true
                    try {
                        val result = sourcesEngine.refreshDetails(comic)
                        if (selected?.source == comic.source && selected?.url == comic.url) {
                            chapters = result.chapters
                            selected = result.manga
                            sourceLinkError = null
                            detailsRevision += 1
                            Toast.makeText(this@InkShelf2Activity, result.message,
                                Toast.LENGTH_SHORT).show()
                            // A secondary Home/Library cache error must not
                            // turn an already successful issue refresh into a failure.
                            try {
                                library = engine.loadLibrary()
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (failure: Exception) {
                                android.util.Log.w("InkShelf2Refresh", "Library snapshot refresh failed", failure)
                            }
                            try {
                                home = engine.loadHome(enabledSourceIds)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (failure: Exception) {
                                android.util.Log.w("InkShelf2Refresh", "Home snapshot refresh failed", failure)
                            }
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        android.util.Log.w("InkShelf2", "Manual details refresh failed", failure)
                        // Keep the already visible chapters if the cache itself is unavailable.
                        val explanation = (failure as? InkShelf2SourcesEngine.DetailsRefreshFailure)?.explanation
                            ?: "Could not refresh this comic. Check your connection and try again."
                        issuesError = if (chapters.isNotEmpty())
                            "$explanation Your existing issues are still available."
                        else explanation
                    } finally {
                        loadingIssues = false
                        refreshingDetails = false
                    }
                    return@LaunchedEffect
                }

                chapters = emptyList()
                val cached = try {
                    engine.chapters(comic)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    android.util.Log.w("InkShelf2", "Cached issues unavailable", error)
                    issuesError = "The saved issue list could not be loaded. Try fetching the issues again."
                    loadingIssues = false
                    return@LaunchedEffect
                }
                chapters = cached
                // On return from the reader, refresh progress from J2K
                // without repeatedly searching the network for a ready comic.
                if (cached.isNotEmpty() && !comic.description.isNullOrBlank()) {
                    loadingIssues = false
                    return@LaunchedEffect
                }

                loadingIssues = cached.isEmpty()
                try {
                    // The existing source is checked first. Only stale or
                    // missing entries need a search across installed sources.
                    val match = sourcesEngine.resolveReadableComic(comic)
                    if (selected?.source != comic.source || selected?.url != comic.url) {
                        return@LaunchedEffect
                    }
                    sourceLinkError = match.problem
                    // Keep the exact 2.0 design while replacing the card's
                    // potentially partial cache row with J2K's fully updated
                    // database row. The identity policy above makes this
                    // recompose even when source+URL are unchanged.
                    chapters = engine.chapters(match.manga)
                    if (match.manga.source != comic.source || match.manga.url != comic.url) {
                        Toast.makeText(this@InkShelf2Activity,
                            "Using verified edition from ${match.sourceName ?: "another source"}. Saved library unchanged.",
                            Toast.LENGTH_LONG).show()
                    }
                    selected = match.manga
                    detailsRevision += 1
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    issuesError = "Could not load this comic from its source. Check your connection and try again."
                } finally {
                    loadingIssues = false
                }
            }

            // One immediate route for EVERY comic card, just like InkShelf 1.
            val openComicDetails: (Manga) -> Unit = { manga ->
                // Details is a child route, not a new Discover visit.
                // Keep its parent query, Spotlight and list position intact.
                comicBackStack = emptyList()
                sourceLinkError = null
                issuesError = null
                loadingIssues = true
                selected = manga
            }
            if (tab == InkShelf2Tab.GUIDES && selected == null) {
                guideCollectedOffer?.let { (guideId, offer) ->
                    ArcGuideCollectionDialog(offer, onDismiss = { guideCollectedOffer = null }, onOpen = {
                        guideCollectedOffer = null
                        ArcGuideCollections.rememberSelection(applicationContext, ArcGuideCollections.eventScope(guideId), offer)
                        // Do not start the event reader or mark the original issue read.
                        openComicDetails(offer.manga)
                    })
                }
            }
            // All external intents navigate into 2.0; no old Conductor screen is mounted.
            LaunchedEffect(pendingEntryIntent) {
                val entry = pendingEntryIntent ?: return@LaunchedEffect
                val action = entry.action
                if (action != null && action != Intent.ACTION_MAIN) {
                    welcomeOpen = false // Leave setup available next time.
                }
                val notificationId = entry.getIntExtra("notificationId", -1)
                // Extension notifications use negative IDs. Only -1 means absent.
                if (notificationId != -1) {
                    NotificationReceiver.dismissNotification(
                        applicationContext, notificationId, entry.getIntExtra("groupId", 0),
                    )
                }
                when (action) {
                    ACTION_SHOW_RELEASE_RADAR -> {
                        selected = null
                        comicBackStack = emptyList()
                        openTab(InkShelf2Tab.DISCOVER)
                        radarOpen = true
                    }
                    ACTION_SHOW_DOWNLOADS, MainActivity.SHORTCUT_DOWNLOADS -> {
                        openTab(InkShelf2Tab.ACCOUNT)
                        downloadsOpen = true
                    }
                    MainActivity.SHORTCUT_RECENTLY_READ -> {
                        openTab(InkShelf2Tab.ACCOUNT)
                        historyOpen = true
                    }
                    ACTION_SHOW_LIBRARY, MainActivity.SHORTCUT_LIBRARY -> openTab(InkShelf2Tab.LIBRARY)
                    ACTION_SHOW_UPDATES, MainActivity.SHORTCUT_RECENTLY_UPDATED -> {
                        openTab(InkShelf2Tab.ACCOUNT)
                        updatesOpen = true
                    }
                    MainActivity.SHORTCUT_RECENTS -> {
                        openTab(InkShelf2Tab.ACCOUNT)
                        historyOpen = true
                    }
                    ACTION_SHOW_EXTENSIONS, MainActivity.SHORTCUT_EXTENSIONS -> {
                        openTab(InkShelf2Tab.ACCOUNT)
                        sourceHubMode = "Extensions"
                        sourceHubOpen = true
                        updateAllExtensionsRequested = entry.getBooleanExtra(
                            MainActivity.EXTRA_UPDATE_ALL_EXTENSIONS, false,
                        )
                    }
                    MainActivity.SHORTCUT_SOURCE -> {
                        val sourceId = entry.getLongExtra(BrowseSourceController.SOURCE_ID_KEY, 0L)
                        if (sourceId > 0L) {
                            openTab(InkShelf2Tab.ACCOUNT)
                            sourceHubMode = "Sources"
                            sourceHubOpen = true
                            activeSourceId = sourceId
                        }
                    }
                    ACTION_SHOW_MANGA, MainActivity.SHORTCUT_MANGA, MainActivity.SHORTCUT_MANGA_BACK -> {
                        val mangaId = entry.getLongExtra(MangaDetailsController.MANGA_EXTRA, 0L)
                        val manga = engine.mangaById(mangaId)
                        if (manga != null) openComicDetails(manga)
                        else Toast.makeText(this@InkShelf2Activity, "Comic not found", Toast.LENGTH_SHORT).show()
                    }
                    ACTION_SHOW_APP_UPDATE, MainActivity.SHORTCUT_UPDATE_NOTES -> {
                        val body = entry.getStringExtra(AboutController.NewUpdateDialogController.BODY_KEY).orEmpty()
                        val downloadUrl = entry.getStringExtra(AboutController.NewUpdateDialogController.URL_KEY).orEmpty()
                        updateNotes = body.take(12_000) to downloadUrl
                    }
                    Intent.ACTION_SEARCH, "com.google.android.gms.actions.SEARCH_ACTION",
                    Intent.ACTION_SEND, MainActivity.INTENT_SEARCH -> {
                        openTab(InkShelf2Tab.DISCOVER)
                        discoverSearchPreset = (
                            entry.getStringExtra(SearchManager.QUERY)
                                ?: entry.getStringExtra(MainActivity.INTENT_SEARCH_QUERY)
                                ?: entry.getStringExtra(Intent.EXTRA_TEXT)
                        ).orEmpty().take(300)
                        searchFocusEpoch += 1
                    }
                    MainActivity.SHORTCUT_BROWSE -> openTab(InkShelf2Tab.DISCOVER)
                    MainActivity.SHORTCUT_READER_SETTINGS, MainActivity.SHORTCUT_MENU_SETTINGS,
                    Intent.ACTION_APPLICATION_PREFERENCES -> {
                        openTab(InkShelf2Tab.ACCOUNT)
                        settingsOpen = true
                    }
                    MainActivity.SHORTCUT_BACKUP_TOOLS -> {
                        openTab(InkShelf2Tab.ACCOUNT)
                        backupOpen = true
                    }
                    MainActivity.SHORTCUT_LOCAL_COMIC_IMPORT -> {
                        openTab(InkShelf2Tab.ACCOUNT)
                        importOpen = true
                    }
                    Intent.ACTION_VIEW -> {
                        val link = entry.data
                        if ((link?.scheme == "tachiyomi" && link.host == "add-repo") ||
                            (link?.scheme == "mihon" && link.host == "extension-store")
                        ) {
                            val candidate = link?.getQueryParameter("url").orEmpty().take(1024)
                            val url = Uri.parse(candidate)
                            if (url.scheme == "https" && !url.host.isNullOrBlank()) {
                                openTab(InkShelf2Tab.ACCOUNT)
                                externalRepoDraft = candidate
                                sourceHubMode = "Repos"
                                sourceHubOpen = true
                            }
                        }
                    }
                }
                // Do not invalidate the effect while a manga lookup is suspended.
                if (pendingEntryIntent === entry) pendingEntryIntent = null
            }
            fun backFromComicDetails() {
                val previousComic = comicBackStack.lastOrNull()
                comicBackStack = comicBackStack.dropLast(1)
                sourceLinkError = null
                issuesError = null
                loadingIssues = previousComic != null
                selected = previousComic
                if (previousComic == null && fromAchievementCover) {
                    fromAchievementCover = false
                    returnToPreviousRoute()
                }
            }

            // Register at the shell root, so Back always navigates inside
            // InkShelf 2.0 (including Library, Account and Discover), rather
            // than immediately finishing the preview Activity on those tabs.
            BackHandler(enabled = true) {
                when {
                    cinematicSplash?.parent != null -> {
                        cinematicSplash?.dismiss()
                        cinematicSplash = null
                    }
                    achievementsOpen && achievementLookup != null -> achievementLookup = null
                    achievementsOpen -> achievementsOpen = false
                    pulseExpanded -> closePulse()
                    radarOpen && selected != null -> backFromComicDetails()
                    radarOpen -> radarOpen = false
                    notificationsOpen -> notificationsOpen = false
                    selected != null -> backFromComicDetails()
                    selectedDiscoverShelf != null -> selectedDiscoverShelf = null
                    selectedDay != null -> selectedDay = null
                    tab == InkShelf2Tab.HOME && characterId.isNotBlank() -> {
                        if (!characterFromSearch || !returnToPreviousRoute()) {
                            characterId = ""
                            characterFromSearch = false
                        }
                    }
                    tab == InkShelf2Tab.HOME && characterDirectoryOpen -> {
                        if (!returnToPreviousRoute()) characterDirectoryOpen = false
                    }
                    activeSourceId != null -> activeSourceId = null
                    sourceHubOpen -> {
                        updateAllExtensionsRequested = false
                        sourceHubOpen = false
                    }
                    metronOpen -> metronOpen = false
                    themesOpen -> themesOpen = false
                    downloadsOpen -> downloadsOpen = false
                    historyOpen -> historyOpen = false
                    updatesOpen -> updatesOpen = false
                    backupOpen -> backupOpen = false
                    importOpen -> importOpen = false
                    settingsOpen -> settingsOpen = false
                    welcomeOpen -> {
                        welcomeStep = 0
                        profileStore.completeWelcome()
                        welcomeOpen = false
                    }
                    returnToPreviousRoute() -> Unit
                    tab != InkShelf2Tab.HOME -> openTab(InkShelf2Tab.HOME, root = true)
                    else -> {
                        // At the root there is no previous page. Require an
                        // intentional second Back instead of an accidental exit.
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastBackAtMillis < 2_000L) {
                            finish()
                        } else {
                            lastBackAtMillis = now
                            Toast.makeText(
                                this@InkShelf2Activity,
                                "Press Back again to exit ARC",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
            }
            if (downloadStoragePrompt) {
                AlertDialog(
                    onDismissRequest = { downloadStoragePrompt = false },
                    title = { Text("Allow download storage access") },
                    text = {
                        Text("ARC needs storage access to save and read offline comics. " +
                            "Allow access in Android settings, then return and tap download again. " +
                            "You can still browse and read online without this permission.")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            downloadStoragePrompt = false
                            openDownloadStoragePermission()
                        }) { Text("Allow storage access") }
                    },
                    dismissButton = {
                        TextButton(onClick = { downloadStoragePrompt = false }) { Text("Not now") }
                    },
                )
            }
            val progress = appUpdateProgress
            if (progress != null) {
                InkShelf2UpdateDialog(
                    notes = "",
                    progress = progress,
                    onInstall = {},
                    onDismiss = {},
                )
            } else {
                updateNotes?.let { (notes, url) ->
                    val parsed = Uri.parse(url)
                    val isTrustedApk = parsed.scheme == "https" &&
                        parsed.host.equals("github.com", ignoreCase = true) &&
                        parsed.path?.startsWith("/Rainkingx/InkShelf/releases/download/") == true &&
                        parsed.path?.endsWith("/InkShelf.apk") == true
                    InkShelf2UpdateDialog(
                        notes = notes,
                        canInstall = isTrustedApk,
                        onInstall = { installPublicUpdate(url) { updateNotes = null } },
                        onDismiss = { updateNotes = null },
                    )
                }
            }
            fun leaveComicDetails() {
                if (selected == null) return
                selected = null
                comicBackStack = emptyList()
                sourceLinkError = null
                issuesError = null
                loadingIssues = false
            }

            // Share the same verified resolution and search fallback across both scanner entry points.
            val resolveBarcodeSeries: suspend (String, Int?) -> Manga? = { title, suppliedYear ->
                            val expected = suppliedYear ?: InkShelf2GuideEdition.year(title)
                            val name = InkShelf2GuideEdition.titleKey(title)
                            val enabledIds = enabledSources.map { it.id }.toSet()
                            fun exact(pool: List<Manga>): Manga? {
                                if (expected == null) return null
                                val matches = pool.filter {
                                    it.source in enabledIds && it.url.isNotBlank() &&
                                        InkShelf2GuideEdition.titleKey(it.title) == name &&
                                        InkShelf2GuideEdition.year(it.title) == expected
                                }.distinctBy { it.source to it.url }
                                if (matches.groupBy { it.source }.any { it.value.size > 1 }) return null
                                return matches.firstOrNull()
                            }
                            exact(library.map { it.manga } + readingHistory.map { it.manga }) ?: if (expected != null) {
                                val query = title.replace(Regex("""\s*\((?:19|20)\d{2}[^)]*\)\s*$"""), "").trim()
                                exact(sourcesEngine.searchAcross(enabledSources, query).results.map { it.manga })
                            } else null
                        }
            val searchBarcodeComic: (String, Int?) -> Unit = { title, year ->
                            openComicSearch(title.replace(Regex("""\s*\((?:19|20)\d{2}[^)]*\)\s*$"""), "").trim())
                            Toast.makeText(this@InkShelf2Activity, "Choose the correct series edition" + (year?.let { " ($it)" } ?: ""), Toast.LENGTH_LONG).show()
                        }
            if (discoverBarcodeOpen) {
                ArcBarcodeDialog(
                    onDismiss = { discoverBarcodeOpen = false },
                    resolveSeries = resolveBarcodeSeries,
                    onOpenComic = openComicDetails,
                    onSearchComic = searchBarcodeComic,
                )
            }

            val batCaveAchievementSources = remember(enabledSources) {
                enabledSources.filter { it.name.contains("batcave", ignoreCase = true) }.map { it.id }.toSet()
            }
            readingChallengePicker?.takeIf { achievementsOpen }?.let { goal ->
                AlertDialog(
                    onDismissRequest = { readingChallengePicker = null },
                    title = { Text(goal.title) },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(goal.requirement)
                            ArcSeriesAchievement.entries.filter { it.miniPublisher != null }.forEach { story ->
                                TextButton(onClick = {
                                    readingChallengePicker = null
                                    achievementLookup = story
                                }) {
                                    Text("${story.title} · ${story.miniPublisher}")
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { readingChallengePicker = null }) { Text("Close") } },
                )
            }

            // Lookups are user-initiated, cancel when the shelf closes, and
            // never auto-add a comic or open a chapter in the reader.
            LaunchedEffect(achievementsOpen, achievementLookup, enabledSourceIds, shellForeground) {
                val challenge = achievementLookup ?: return@LaunchedEffect
                if (!achievementsOpen || !shellForeground) return@LaunchedEffect
                val allowed = enabledSourceIds + LocalSource.ID
                val local = challenge.directMatch(library.map { it.manga }, allowed, batCaveAchievementSources)
                    ?: challenge.directMatch(readingHistory.map { it.manga }, allowed, batCaveAchievementSources)
                val exact = local ?: challenge.directMatch(
                    sourcesEngine.searchAcross(enabledSources.take(4), challenge.searchQuery, sourceTimeoutMillis = 4_500L)
                        .results.map { it.manga },
                    enabledSourceIds,
                    batCaveAchievementSources,
                )
                if (!achievementsOpen || achievementLookup != challenge || !shellForeground) return@LaunchedEffect
                achievementLookup = null
                if (exact != null) {
                    openTab(InkShelf2Tab.LIBRARY)
                    fromAchievementCover = true
                    openComicDetails(exact)
                } else {
                    openComicSearch(challenge.searchQuery)
                    Toast.makeText(this@InkShelf2Activity, challenge.searchHint, Toast.LENGTH_LONG).show()
                }
            }

            coverReveal?.let { keys ->
                val preview = keys == "preview"
                val covers = if (preview) listOf(ArcCollectibleCover.HULK)
                    else keys.split(',').mapNotNull { ArcCollectibleCover.get(it) }
                if (covers.isNotEmpty()) {
                    ArcCoverUnlockDialog(
                        covers = covers,
                        preview = preview,
                        teachLogo = ArcAchievementShelf.showLogoHint(applicationContext),
                        onClose = { closeCoverReveal() },
                        onViewCovers = {
                            closeCoverReveal()
                            achievementsOpen = true
                        },
                    )
                }
            }

            InkShelf2Shell(
                onAchievements = if (ArcAchievementShelf.enabled) ({ achievementsOpen = true }) else null,
                currentTab = tab,
                showHeader = !welcomeOpen,
                // Comic details keeps the same four-tab bar. The original
                // full-screen reader still runs in its separate Activity.
                showBottomNav = !welcomeOpen,
                onTabSelected = { destination -> openTab(destination, root = true) },
                onSearch = { openComicSearch() },
                onNotifications = { notificationsOpen = true },
                onPulse = { openPulse() },
                onGuides = { openTab(InkShelf2Tab.GUIDES) },
                guidesActive = tab == InkShelf2Tab.GUIDES,
                pulseActive = pulseExpanded && !pulseStartsWithVideos,
                pulseHasNewStories = pulseHasNewStories,
                notificationCount = extensionUpdates.size + if (BuildConfig.INCLUDE_UPDATER && availableAppUpdate != null) 1 else 0,
            ) { padding ->
                val comic = selected
                val trendingRank = remember(discover, enabledSourceIds) {
                    discover?.trending.orEmpty()
                        .filter { it.source in enabledSourceIds }
                        .mapIndexed { index, manga ->
                            "${manga.source}:${manga.url}" to index
                        }
                        .toMap()
                }
                when {
                    ArcAchievementShelf.enabled && achievementsOpen -> pageState.SaveableStateProvider("achievement-shelf") {
                        ArcAchievementsScreen(
                            padding = padding,
                            earned = earnedCovers,
                            previewCount = hulkPreviewCount,
                            openingCover = achievementLookup?.let { ArcCollectibleCover.forSeries(it) },
                            onBack = {
                                if (achievementLookup != null) achievementLookup = null else achievementsOpen = false
                            },
                            onReadChallenge = { cover ->
                                when (cover) {
                                    ArcCollectibleCover.HULK -> openHulkChallenge()
                                    ArcCollectibleCover.COLLECTION -> openTab(InkShelf2Tab.DISCOVER)
                                    ArcCollectibleCover.OFFLINE, ArcCollectibleCover.ORIGIN -> openTab(InkShelf2Tab.LIBRARY)
                                    ArcCollectibleCover.WOLVERINE, ArcCollectibleCover.BATMAN, ArcCollectibleCover.DREDD,
                                    ArcCollectibleCover.HELLBOY, ArcCollectibleCover.INVINCIBLE, ArcCollectibleCover.HALO,
                                    ArcCollectibleCover.CAP, ArcCollectibleCover.IRON, ArcCollectibleCover.SUPERMAN,
                                    ArcCollectibleCover.WONDER, ArcCollectibleCover.KLAUS, ArcCollectibleCover.SPAWN ->
                                        achievementLookup = ArcCollectibleCover.seriesFor(cover)
                                    ArcCollectibleCover.ACROSS, ArcCollectibleCover.SHORT_BOX -> readingChallengePicker = cover
                                    ArcCollectibleCover.VAULT -> {
                                        openTab(InkShelf2Tab.LIBRARY)
                                        Toast.makeText(this@InkShelf2Activity,
                                            "Finish a started, verified miniseries after moving it off On Hold.",
                                            Toast.LENGTH_LONG).show()
                                    }
                                    ArcCollectibleCover.EDITOR -> {
                                        openTab(InkShelf2Tab.GUIDES)
                                        libraryGuideId = null
                                        achievementCreateRequested = true
                                    }
                                    ArcCollectibleCover.MAIN_EVENT, ArcCollectibleCover.LONG_WAY -> {
                                        openTab(InkShelf2Tab.GUIDES)
                                        libraryGuideId = null
                                    }
                                }
                            },
                            onPreview = { count ->
                                hulkPreviewCount = count
                                hulkPreviewRevealed = false
                                if (count == ArcAchievementRequirements.HULK_COUNT) openHulkChallenge()
                            },
                        )
                    }
                    radarOpen && comic == null -> pageState.SaveableStateProvider("release-radar") {
                        InkShelf2ReleaseRadarScreen(
                            padding = padding, library = library, history = readingHistory,
                            discover = discover, sources = enabledSources, onOpen = openComicDetails,
                            onSearch = { issue ->
                                openComicSearch(issue.title)
                                Toast.makeText(this@InkShelf2Activity,
                                    "Choose the correct series edition" + if (issue.year > 0) " (${issue.year})" else "",
                                    Toast.LENGTH_LONG).show()
                            },
                            onBack = { radarOpen = false },
                            onMetron = { openTab(InkShelf2Tab.ACCOUNT); metronOpen = true },
                        )
                    }
                    comic != null && !pulseExpanded && (!notificationsOpen || radarOpen) -> pageState.SaveableStateProvider("comic:${comic.source}:${comic.url}") {
                        LaunchedEffect(comic.id, chapters, loadingIssues, shellForeground) {
                            if (shellForeground && !loadingIssues && chapters.isNotEmpty()) {
                                engine.markFollowingIssuesSeen(comic, chapters)
                            }
                        }
                        if (ArcAchievementShelf.enabled && !loadingIssues && chapters.isNotEmpty() && shellForeground) {
                            val challenge = ArcSeriesAchievement.fromManga(comic, batCaveAchievementSources)
                            val cover = challenge?.let { ArcCollectibleCover.forSeries(it) }
                            if (challenge != null && cover != null) {
                                LaunchedEffect(comic.source, comic.url, chapters, refreshEpoch) {
                                    if (withContext(Dispatchers.Default) {
                                            challenge.finished(comic, chapters, batCaveAchievementSources)
                                        }
                                    ) {
                                        val milestones = ArcAchievementShelf.finishStory(applicationContext, challenge)
                                        awardCovers(listOf(cover) + milestones)
                                    }
                                }
                            }
                        }
                        var downloadedIds by remember(comic.source, comic.url) {
                            mutableStateOf<Set<Long>>(emptySet())
                        }
                        var queuedIds by remember(comic.source, comic.url) {
                            mutableStateOf<Set<Long>>(emptySet())
                        }
                        var downloadStates by remember(comic.source, comic.url) {
                            mutableStateOf<Map<Long, InkShelf2IssueDownloadInfo>>(emptyMap())
                        }
                        var offlineChecked by remember(comic.source, comic.url) { mutableStateOf(false) }
                        var waitingForWifi by remember { mutableStateOf(false) }
                        var downloadsPaused by remember { mutableStateOf(false) }
                        // Read the existing J2K download cache and queue. The
                        // worker can leave items queued when Wi-Fi-only is on.
                        LaunchedEffect(comic.source, comic.url, chapters, shellForeground) {
                            if (!shellForeground) return@LaunchedEffect
                            offlineChecked = false
                            if (chapters.isNotEmpty()) {
                                downloadManager.awaitDownloadCacheReady()
                                var lastScan = 0L
                                var lastQueueState: List<Pair<Long?, Download.State>>? = null
                                while (true) {
                                    // Checking local chapter files can touch disk;
                                    // keep this work off the Compose/UI thread.
                                    val queued = downloadManager.queue.filter {
                                        it.manga.source == comic.source && it.manga.url == comic.url
                                    }
                                    val queueState = queued.map { it.chapter.id to it.status }
                                    val now = SystemClock.elapsedRealtime()
                                    if (queueState != lastQueueState || now - lastScan >= 5_000L) {
                                        downloadedIds = withContext(Dispatchers.IO) {
                                            chapters.filter {
                                                it.id != null && downloadManager.isChapterDownloaded(it, comic)
                                            }.mapNotNull { it.id }.toSet()
                                        }
                                        lastQueueState = queueState
                                        lastScan = now
                                    }
                                    downloadStates = queued.mapNotNull { entry ->
                                        entry.chapter.id?.let { id ->
                                            id to InkShelf2IssueDownloadInfo(
                                                status = entry.status,
                                                progress = entry.progress.coerceIn(0, 100),
                                            )
                                        }
                                    }.toMap()
                                    queuedIds = queued.filter {
                                        it.status != Download.State.ERROR &&
                                            it.status != Download.State.NOT_DOWNLOADED
                                    }.mapNotNull { it.chapter.id }.toSet()
                                    waitingForWifi = preferences.downloadOnlyOverWifi() &&
                                        !applicationContext.isConnectedToWifi()
                                    downloadsPaused = downloadManager.isPaused()
                                    offlineChecked = true
                                    // Small delay keeps queue progress responsive
                                    // without scanning every issue every second.
                                    delay(if (queued.isEmpty()) 5_000L else 2_500L)
                                }
                            } else {
                                downloadedIds = emptySet()
                                queuedIds = emptySet()
                                downloadStates = emptyMap()
                            }
                        }
                        val similarPicks = remember(detailsRevision, comic.source, comic.url, discover, library, enabledSources) {
                            // All candidates originate from the EXISTING J2K
                            // Discover cache or Library. No synthetic URLs and
                            // no additional extension searches on page opening.
                            InkShelf2MoreLikeThis.select(
                                focus = comic,
                                candidates = buildList {
                                    addAll(discover?.recommendationDetails.orEmpty().map { it.manga })
                                    addAll(discover?.trending.orEmpty())
                                    addAll(discover?.newest.orEmpty())
                                    addAll(library.map { it.manga })
                                },
                                enabledSources = enabledSources.map { it.id }.toSet(),
                            )
                        }
                        InkShelf2DetailsScreen(
                        manga = comic,
                        chapters = chapters,
                        padding = padding,
                        onBack = { backFromComicDetails() },
                        onRead = { openReader(comic) },
                        sourceName = sourceManager.get(comic.source)?.name,
                        sourceLinkError = sourceLinkError,
                        onFindSource = {
                            openComicSearch(comic.title)
                        },
                        isOpeningReader = readerOpenInProgress,
                        isLoadingIssues = loadingIssues,
                        isRefreshingDetails = refreshingDetails,
                        onRefresh = {
                            if (!loadingIssues) {
                                requestedRefresh = comic.source to comic.url
                                manualRefreshEpoch += 1
                            }
                        },
                        issuesError = issuesError,
                        onChapter = { openChapter(comic, it) },
                        onDownload = { requested -> downloadIssues(comic, requested) },
                        canDownload = sourceManager.get(comic.source) is HttpSource && sourceLinkError == null,
                        offlineChecked = offlineChecked,
                        isLocalComic = sourceManager.get(comic.source) is LocalSource,
                        downloadedChapterIds = downloadedIds,
                        queuedChapterIds = queuedIds,
                        downloadStates = downloadStates,
                        waitingForWifi = waitingForWifi,
                        downloadsPaused = downloadsPaused,
                        onResumeDownloads = { resumeDownloads() },
                        onDeleteIssueDownload = { chapter -> removeOfflineIssue(comic, chapter) },
                        onSave = { saveComic(comic) },
                        onChangeReadingStatus = { status -> changeComicReadingStatus(comic, status) },
                        onEventChanged = { refreshEpoch += 1 },
                        onResetReading = { chapterId ->
                            lifecycleScope.launch {
                                try {
                                    val count = InkShelf2ReadingReset.comic(comic, chapterId)
                                    refreshEpoch += 1
                                    Toast.makeText(this@InkShelf2Activity, "Reset $count issue(s)", Toast.LENGTH_SHORT).show()
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Exception) {
                                    Toast.makeText(this@InkShelf2Activity, "Could not reset progress", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        similarComics = similarPicks,
                        onSimilarComic = { related ->
                            // This is exactly the same source-aware navigation
                            // as Home, Library and Discover. Preserve the
                            // previous Details page when a related cover opens.
                            if (related.source != comic.source || related.url != comic.url) {
                                comicBackStack = (comicBackStack + comic).takeLast(12)
                                sourceLinkError = null
                                issuesError = null
                                loadingIssues = true
                                selected = related
                            }
                        },
                    )
                    }
                    pulseExpanded -> pageState.SaveableStateProvider("pulse:$pulseStartsWithVideos") {
                        InkShelf2HomeScreen(
                            home = home,
                            library = library,
                            profileName = profileName,
                            padding = padding,
                            pulseExpanded = true,
                            initialPulseVideos = pulseStartsWithVideos,
                            onPulseExpandedChange = { expanded -> if (!expanded) closePulse() },
                            onPulseArticlesUpdated = { articles ->
                                pulseHasNewStories = (!pulseExpanded || pulseStartsWithVideos) &&
                                    InkShelf2PulseStatus.hasUnread(applicationContext, articles)
                            },
                            onOpen = openComicDetails,
                            onSave = { saveComic(it) },
                            onDiscover = { openTab(InkShelf2Tab.DISCOVER) },
                            onLibrary = { openTab(InkShelf2Tab.LIBRARY) },
                            onDayPicks = { selectedDay = it },
                            onTrendingSeeAll = { selectedDiscoverShelf = "Trending Right Now" },
                        )
                    }
                    notificationsOpen -> InkShelf2NotificationsScreen(
                        padding = padding,
                        updates = extensionUpdates,
                        checking = checkingExtensionUpdates,
                        hasRepositories = preferences.extensionRepos().get().isNotEmpty(),
                        appUpdatesEnabled = BuildConfig.INCLUDE_UPDATER,
                        availableAppUpdate = availableAppUpdate,
                        checkingAppUpdate = checkingAppUpdate,
                        onAppUpdate = {
                            val notice = savedAppUpdateNotes()
                            if (notice != null) updateNotes = notice
                            else checkAppUpdate(manual = true)
                        },
                        onCheckAppUpdate = { checkAppUpdate(manual = true) },
                        onBack = { notificationsOpen = false },
                        onReleaseRadar = { leaveComicDetails(); radarOpen = true },
                        onExtensions = {
                            openTab(InkShelf2Tab.ACCOUNT)
                            sourceHubMode = "Extensions"
                            sourceHubOpen = true
                            activeSourceId = null
                        },
                        onRefresh = {
                            if (!checkingExtensionUpdates) {
                                notificationScope.launch {
                                    checkingExtensionUpdates = true
                                    try {
                                        extensionManager.findAvailableExtensions()
                                    } catch (cancel: CancellationException) {
                                        throw cancel
                                    } catch (_: Exception) {
                                        Toast.makeText(
                                            this@InkShelf2Activity,
                                            "Could not check extensions. Try again later.",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    } finally {
                                        checkingExtensionUpdates = false
                                    }
                                }
                            }
                        },
                    )
                    selectedDiscoverShelf != null -> pageState.SaveableStateProvider("shelf:${selectedDiscoverShelf}") {
                        val sharedTheme = ArcThemeSpotlights.forCollection(selectedDiscoverShelf)
                        if (sharedTheme != null) {
                            InkShelf2SpotlightEventScreen(event = sharedTheme, sources = enabledSources,
                                padding = padding, onBack = { selectedDiscoverShelf = null }, onOpen = openComicDetails,
                                additionalComics = curatedShelves.firstOrNull { it.title == selectedDiscoverShelf }?.comics.orEmpty(),
                                additionalPager = curatedPager)
                        } else InkShelf2DiscoverShelfScreen(
                        title = selectedDiscoverShelf!!,
                        comics = when (selectedDiscoverShelf) {
                            "New This Week" -> discover?.newest.orEmpty()
                                .filter { it.source in enabledSourceIds }
                            "Picks for You" -> discover?.recommendationDetails.orEmpty()
                                .map { it.manga }.filter { it.source in enabledSourceIds }
                            "Trending Right Now" -> discover?.trending.orEmpty()
                                .filter { it.source in enabledSourceIds }
                            else -> curatedShelves.firstOrNull {
                                it.title == selectedDiscoverShelf
                            }?.comics.orEmpty()
                        },
                        recommendationReasons = when (selectedDiscoverShelf) {
                            "Picks for You" ->
                                discover?.recommendationDetails.orEmpty().associate {
                                    "${it.manga.source}:${it.manga.url}" to it.reason
                                }
                            else -> curatedShelves.firstOrNull {
                                it.title == selectedDiscoverShelf
                            }?.reasons.orEmpty()
                        },
                        trendingRanks = trendingRank,
                        discoverPager = discoverPager,
                        curatedPager = curatedPager,
                        loading = curatedLoading && selectedDiscoverShelf !in
                            setOf("New This Week", "Picks for You", "Trending Right Now"),
                        padding = padding,
                        onBack = { selectedDiscoverShelf = null },
                        onOpen = openComicDetails,
                    )
                    }
                    selectedDay != null -> pageState.SaveableStateProvider("daily-picks") {
                        InkShelf2DailyPicksScreen(
                        day = home?.days?.firstOrNull { it.calendarDay == selectedDay?.calendarDay } ?: selectedDay!!,
                        padding = padding,
                        onBack = { selectedDay = null },
                        onOpen = openComicDetails,
                    )
                    }
                    welcomeOpen &&
                        (tab != InkShelf2Tab.ACCOUNT ||
                            (!sourceHubOpen && !metronOpen && !themesOpen && !backupOpen && !importOpen)) ->
                        InkShelf2WelcomeScreen(
                        padding = padding,
                        displayName = profileName,
                        installedSourceCount = enabledSources.size,
                        step = welcomeStep,
                        onStepChange = { welcomeStep = it },
                        onNameChange = { chosenName ->
                            profileStore.setName(chosenName)
                            profileName = profileStore.displayName()
                        },
                        onFinish = {
                            welcomeStep = 0
                            profileStore.completeWelcome()
                            welcomeOpen = false
                            openTab(InkShelf2Tab.HOME, root = true)
                        },
                        onBrowseSources = {
                            openTab(InkShelf2Tab.ACCOUNT)
                            sourceHubMode = "Sources"
                            sourceHubOpen = true
                            activeSourceId = null
                        },
                        onSourcesChanged = { refreshEpoch += 1 },
                        onBackupTools = {
                            openTab(InkShelf2Tab.ACCOUNT)
                            backupOpen = true
                        },
                        onImportComics = {
                            openTab(InkShelf2Tab.ACCOUNT)
                            importOpen = true
                        },
                        onThemes = {
                            openTab(InkShelf2Tab.ACCOUNT)
                            themesOpen = true
                        },
                    )
                    tab == InkShelf2Tab.HOME && activeCharacter != null -> pageState.SaveableStateProvider("character:${activeCharacter.id}") {
                        ArcCharacterProfile(
                            character = activeCharacter,
                            padding = padding,
                            sources = enabledSources,
                            onBack = {
                                if (!characterFromSearch || !returnToPreviousRoute()) {
                                    characterId = ""
                                    characterFromSearch = false
                                }
                            },
                            onOpen = openComicDetails,
                            onSearch = { name -> openComicSearch(name) },
                            onOpenGuideIssue = { resolved -> openChapter(resolved.manga, resolved.chapter) },
                            jumpToGuide = jumpToCharacterGuide,
                            onGuideShown = { jumpToCharacterGuide = false },
                            backLabel = if (characterFromSearch) "Discover" else if (characterDirectoryOpen) "Characters" else "Home",
                        )
                    }
                    tab == InkShelf2Tab.HOME && characterDirectoryOpen -> pageState.SaveableStateProvider("characters") {
                        ArcCharacterDirectory(padding, { if (!returnToPreviousRoute()) characterDirectoryOpen = false }, {
                            jumpToCharacterGuide = false
                            characterId = it
                        })
                    }
                    tab == InkShelf2Tab.HOME -> pageState.SaveableStateProvider("home") {
                        InkShelf2HomeScreen(
                        home = home,
                        library = library,
                        profileName = profileName,
                        padding = padding,
                        pulseExpanded = pulseExpanded,
                        onPulseExpandedChange = { expanded ->
                            if (expanded) openPulse() else closePulse()
                        },
                        onPulseArticlesUpdated = { articles ->
                            pulseHasNewStories = !pulseExpanded &&
                                InkShelf2PulseStatus.hasUnread(applicationContext, articles)
                        },
                        onOpen = openComicDetails,
                        onSave = { saveComic(it) },
                        onDiscover = { openTab(InkShelf2Tab.DISCOVER) },
                        onLibrary = { openTab(InkShelf2Tab.LIBRARY) },
                        onDayPicks = { selectedDay = it },
                        onTrendingSeeAll = { selectedDiscoverShelf = "Trending Right Now" },
                        onComicScan = { discoverBarcodeOpen = true },
                        onReleaseRadar = { radarOpen = true },
                        onBeyondPanels = { openPulse(videos = true) },
                    )
                    }
                    tab == InkShelf2Tab.ACCOUNT && sourceHubOpen -> pageState.SaveableStateProvider("sourceHub:$sourceHubMode") {
                        InkShelf2SourceHub(
                        padding = padding,
                        sources = catalogueSources,
                        installed = installedExtensions,
                        available = availableExtensions,
                        untrusted = untrustedExtensions,
                        selectedSourceId = activeSourceId,
                        onSourceSelected = { activeSourceId = it },
                        onClose = {
                            activeSourceId = null
                            sourceHubOpen = false
                        },
                        initialMode = sourceHubMode,
                        initialRepoUrl = externalRepoDraft,
                        updateAllOnOpen = updateAllExtensionsRequested,
                        onUpdateAllHandled = { updateAllExtensionsRequested = false },
                        onExtensionStateChanged = { refreshEpoch += 1 },
                        onOpenComic = openComicDetails,
                    )
                    }
                    tab == InkShelf2Tab.DISCOVER -> pageState.SaveableStateProvider("discover:$discoverSearchSession") {
                        val localEvents by InkShelf2EditorialEvents.snapshot.collectAsState()
                        val searchableGuides = remember(localEvents, refreshEpoch) {
                            InkShelf2PersonalEvents.catalogue(applicationContext)
                        }
                        InkShelf2DiscoverScreen(
                        searchableGuides = searchableGuides,
                        onSearchGuide = { id ->
                            openTab(InkShelf2Tab.GUIDES)
                            libraryGuideId = id
                            guideReadError = null
                        },
                        onSearchCharacter = { id ->
                            openTab(InkShelf2Tab.HOME)
                            characterId = id
                            characterFromSearch = true
                            jumpToCharacterGuide = false
                        },
                        onSearchCharacterGuide = { id ->
                            openTab(InkShelf2Tab.HOME)
                            characterId = id
                            characterFromSearch = true
                            jumpToCharacterGuide = true
                        },
                        searchSession = discoverSearchSession,
                        onCharactersSeeAll = {
                            openTab(InkShelf2Tab.HOME)
                            characterDirectoryOpen = true
                        },
                        discover = discover,
                        curatedShelves = curatedShelves,
                        curatedLoading = curatedLoading,
                        padding = padding,
                        onOpen = openComicDetails,
                        sources = enabledSources,
                        onOpenSearchResult = { candidate ->
                            val issue = guideIssueSearch
                            if (issue != null &&
                                InkShelf2GuideEdition.classify(issue, candidate.title) !=
                                InkShelf2GuideEdition.Match.MATCHING
                            ) {
                                Toast.makeText(
                                    this@InkShelf2Activity,
                                    "This edition is not verified for " + issue.displayName +
                                        ". Check the year and issue list before reading.",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                            // Always use the established InkShelf 2.0 details
                            // route. Selecting a series must never launch its
                            // reader directly or add a second library favourite.
                            guideIssueSearch = null
                            openComicDetails(candidate)
                        },
                        onAutoOpenGuideMatch = { candidate, issue ->
                            if (!guideIssueOpenInProgress) {
                                guideIssueOpenInProgress = true
                                lifecycleScope.launch {
                                    try {
                                        // A matching title/year is not enough:
                                        // the requested issue must exist in this
                                        // extension's real chapter list.
                                        val (resolved, chapters) = sourcesEngine.ensureIssues(candidate)
                                        if (InkShelf2GuideChapterFinder.find(issue, chapters) != null) {
                                            guideIssueSearch = null
                                            openComicDetails(resolved)
                                        } else {
                                            Toast.makeText(
                                                this@InkShelf2Activity,
                                                "The series matches, but issue #" + issue.number +
                                                    " was not found. Choose a source below.",
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    } catch (cancel: CancellationException) {
                                        throw cancel
                                    } catch (_: Exception) {
                                        Toast.makeText(
                                            this@InkShelf2Activity,
                                            "Couldn't check this source's issue list. Select a result to inspect it.",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    } finally {
                                        guideIssueOpenInProgress = false
                                    }
                                }
                            }
                        },
                        searchFocusToken = searchFocusEpoch,
                        onOpenDiscoverSearch = { openComicSearch() },
                        onBackFromExplicitSearch = {
                            if (!returnToPreviousRoute()) openTab(InkShelf2Tab.HOME, root = true)
                        },
                        initialSearchQuery = discoverSearchPreset,
                        guideIssueTarget = guideIssueSearch,
                        onClearGuideTarget = { guideIssueSearch = null },
                        onManageSources = {
                            openTab(InkShelf2Tab.ACCOUNT)
                            sourceHubMode = "Sources"
                            sourceHubOpen = true
                            activeSourceId = null
                        },
                        onSetUpSources = {
                            openTab(InkShelf2Tab.ACCOUNT)
                            welcomeStep = 1
                            welcomeOpen = true
                        },
                        onSeeAll = { selectedDiscoverShelf = it },
                        onRecommendationsUpdated = {
                            val updated = engine.loadDiscover(enabledSourceIds)
                            discover = updated
                            home = engine.loadHome(enabledSourceIds, updated)
                        },
                    )
                    }
                    tab == InkShelf2Tab.GUIDES -> pageState.SaveableStateProvider("events:$libraryGuideId") {
                        InkShelf2GuidesScreen(
                        padding = padding,
                        onMetronSettings = {
                            openTab(InkShelf2Tab.ACCOUNT)
                            metronOpen = true
                        },
                        openingIssueId = guideOpeningId,
                        readingError = guideReadError,
                        refreshEpoch = refreshEpoch,
                        prefetchedEventCovers = eventCoverUpdates,
                        onCatalogueVisibleChange = { eventCatalogueVisible = it },
                        onAchievementProgress = if (ArcAchievementShelf.enabled) (::onEventAchievementProgress) else null,
                        createRequested = achievementCreateRequested,
                        onCreateRequestHandled = { achievementCreateRequested = false },
                        initialGuideId = libraryGuideId,
                        onCloseInitialGuide = {
                            pageState.removeState("events:$libraryGuideId")
                            libraryGuideId = null
                            if (!returnToPreviousRoute()) openTab(InkShelf2Tab.LIBRARY, root = true)
                        },
                        savedGuideIds = savedGuideIds,
                        onSaveGuide = { guideId, save ->
                            savedGuideIds = InkShelf2GuidesData.setSaved(applicationContext, guideId, save)
                        },
                        enabledSourceIds = enabledSourceIds,
                        downloadingGuideId = downloadingGuideId,
                        onDownloadIssues = { guideId, issues ->
                            if (downloadingGuideId == null && requireDownloadStorageAccess()) {
                                downloadingGuideId = guideId
                                lifecycleScope.launch {
                                    try {
                                        val result = queueMatchedEventIssues(guideId, issues, enabledSourceIds)
                                        if (result > 0) {
                                            savedGuideIds = InkShelf2GuidesData.setSaved(applicationContext, guideId, true)
                                            refreshEpoch += 1
                                        }
                                        Toast.makeText(
                                            this@InkShelf2Activity,
                                            if (result > 0) "$result issue(s) queued or retried" else "No new matched issues available to queue",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    } catch (cancel: CancellationException) {
                                        throw cancel
                                    } catch (_: Exception) {
                                        Toast.makeText(this@InkShelf2Activity, "Could not queue event issues", Toast.LENGTH_LONG).show()
                                    } finally {
                                        downloadingGuideId = null
                                    }
                                }
                            }
                        },
                        onReadIssue = { guideId, requestedIssue ->
                            openGuideIssue(guideId, requestedIssue, InkShelf2GuidesData.essentialMode(applicationContext, guideId))
                        },
                        // Guide details now resolve issues automatically. There
                        // is no user-facing collection/source search stage.
                        onFindCollection = { },
                    )
                    }
                    tab == InkShelf2Tab.LIBRARY -> pageState.SaveableStateProvider("library") {
                        val editorialEvents by InkShelf2EditorialEvents.snapshot.collectAsState()
                        val eventCatalogue = remember(editorialEvents, savedGuideIds, refreshEpoch) {
                            InkShelf2PersonalEvents.catalogue(applicationContext).filter { it.id in savedGuideIds }
                        }
                        InkShelf2LibraryScreen(
                        library = library,
                        onDiscover = { openTab(InkShelf2Tab.DISCOVER) },
                        savedGuides = eventCatalogue
                            .map { it.copy(imageUrl = InkShelf2GuidesData.cachedEventCover(applicationContext, it) ?: eventCoverUpdates[it.id]) },
                        onOpenGuide = { guideId ->
                            openTab(InkShelf2Tab.GUIDES)
                            libraryGuideId = guideId
                            guideReadError = null
                        },
                        readingHistory = home?.history.orEmpty(),
                        padding = padding,
                        onRead = { openReader(it) },
                        onResumeIssue = { manga, chapter -> openChapter(manga, chapter) },
                        onOpen = openComicDetails,
                        loadFollowingUpdates = { engine.followingUpdates() },
                        loadOfflineStatus = { manga ->
                            downloadManager.awaitDownloadCacheReady()
                            val source = sourceManager.get(manga.source)
                            val queued = downloadManager.queue.count {
                                it.manga.source == manga.source && it.manga.url == manga.url &&
                                    it.status != Download.State.NOT_DOWNLOADED
                            }
                            val count = withContext(Dispatchers.IO) {
                                downloadManager.getDownloadCount(manga)
                            }
                            ArcOfflineStatus(count, queued, source is HttpSource, source is LocalSource)
                        },
                        foreground = shellForeground,
                        loadOfflineStatuses = { comics ->
                            downloadManager.awaitDownloadCacheReady()
                            val queued = downloadManager.queue.filter { it.status != Download.State.NOT_DOWNLOADED }
                                .groupingBy { it.manga.source to it.manga.url }.eachCount()
                            withContext(Dispatchers.IO) {
                                comics.associate { manga ->
                                    val key = manga.source to manga.url
                                    val source = sourceManager.get(manga.source)
                                    key to ArcOfflineStatus(
                                        downloadManager.getDownloadCount(manga), queued[key] ?: 0,
                                        source is HttpSource, source is LocalSource,
                                    )
                                }
                            }
                        },
                        onDownload = { manga, choice -> downloadFromLibrary(manga, choice) },
                        onComicAction = { manga, removeFromLibrary, deleteDownloads ->
                            manageComic(manga, removeFromLibrary, deleteDownloads)
                        },
                        onChangeReadingStatus = ::changeComicReadingStatus,
                    )
                    }
                    tab == InkShelf2Tab.ACCOUNT && settingsOpen && !themesOpen && !downloadsOpen && !backupOpen -> InkShelf2AdvancedSettingsScreen(
                        padding = padding,
                        onBack = { settingsOpen = false },
                        onThemes = { themesOpen = true },
                        onDownloads = { downloadsOpen = true },
                        onBackup = { backupOpen = true },
                    )
                    tab == InkShelf2Tab.ACCOUNT && importOpen -> InkShelf2LocalImportScreen(
                        padding = padding,
                        onBack = { importOpen = false },
                        onImported = { refreshEpoch += 1 },
                    )
                    tab == InkShelf2Tab.ACCOUNT && backupOpen -> InkShelf2BackupScreen(
                        padding = padding,
                        onBack = { backupOpen = false },
                        onRestoreQueued = { backupOpen = false },
                    )
                    tab == InkShelf2Tab.ACCOUNT && downloadsOpen -> InkShelf2DownloadsScreen(
                        padding = padding,
                        queued = downloadQueue,
                        saved = offlineSeries,
                        wifiRequired = downloadsWifiRequired,
                        paused = downloadsPaused,
                        loading = !downloadsChecked,
                        onBrowseLibrary = { openTab(InkShelf2Tab.LIBRARY) },
                        onBack = { downloadsOpen = false },
                        onPause = { downloadManager.pauseDownloads() },
                        onResume = { resumeDownloads() },
                        onCancel = { entry ->
                            downloadManager.getChapterDownloadOrNull(entry.chapter)?.let {
                                downloadManager.deletePendingDownloads(it)
                            }
                        },
                        onOpen = openComicDetails,
                    )
                    tab == InkShelf2Tab.ACCOUNT && updatesOpen -> InkShelf2RecentUpdatesScreen(
                        padding = padding,
                        updates = recentIssueUpdates,
                        onBack = { updatesOpen = false },
                        onOpen = openComicDetails,
                        onRead = { manga, chapter -> openChapter(manga, chapter) },
                    )
                    tab == InkShelf2Tab.ACCOUNT && historyOpen -> InkShelf2HistoryScreen(
                        padding = padding,
                        history = readingHistory,
                        onBack = { historyOpen = false },
                        onOpen = openComicDetails,
                        onRead = { manga, chapter -> openChapter(manga, chapter) },
                    )
                    tab == InkShelf2Tab.ACCOUNT && metronOpen -> InkShelf2MenuMetronScreen(
                        padding = padding,
                        onBack = { metronOpen = false },
                    )
                    tab == InkShelf2Tab.ACCOUNT && themesOpen -> InkShelf2ThemesScreen(
                        padding = padding,
                        library = library,
                        onBack = { themesOpen = false },
                    )
                    else -> InkShelf2MenuScreen(
                        padding = padding,
                        onAchievements = if (ArcAchievementShelf.enabled) ({ achievementsOpen = true }) else null,
                        onBrowseSources = {
                            sourceHubMode = "Sources"
                            sourceHubOpen = true
                            activeSourceId = null
                        },
                        onExtensions = {
                            sourceHubMode = "Extensions"
                            sourceHubOpen = true
                            activeSourceId = null
                        },
                        onRepositories = {
                            sourceHubMode = "Repos"
                            sourceHubOpen = true
                            activeSourceId = null
                        },
                        onMetron = { metronOpen = true },
                        resolveBarcodeSeries = resolveBarcodeSeries,
                        onOpenBarcodeComic = openComicDetails,
                        onSearchBarcodeComic = searchBarcodeComic,
                        onThemes = { themesOpen = true },
                        extensionUpdateCount = extensionUpdates.size,
                        onNotifications = { notificationsOpen = true },
                        profileName = profileName,
                        onProfile = {
                            welcomeStep = 0
                            welcomeOpen = true
                        },
                        onImportComics = { importOpen = true },
                        onBackupTools = { backupOpen = true },
                        onDownloads = {
                            historyOpen = false
                            downloadsOpen = true
                        },
                        onHistory = {
                            downloadsOpen = false
                            historyOpen = true
                        },
                        onSettings = { settingsOpen = true },
                        appUpdateEnabled = BuildConfig.INCLUDE_UPDATER,
                        checkingAppUpdate = checkingAppUpdate,
                        appVersion = BuildConfig.VERSION_NAME,
                        onCheckAppUpdate = { checkAppUpdate(manual = true) },
                    )
                }
            }
        }
        if (cinematic) {
            val splash = InkShelf2CinematicSplash(this, { initialShellReady }, splashStartedAt)
            cinematicSplash = splash
            addContentView(splash, android.view.ViewGroup.LayoutParams(-1, -1))
        }
    }

    override fun onDestroy() {
        cinematicSplash?.dismiss()
        cinematicSplash = null
        super.onDestroy()
    }

    override fun onPause() {
        eu.kanade.tachiyomi.network.ArcMetronGate.setForeground(false)
        shellForeground = false
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        shellForeground = true
        eu.kanade.tachiyomi.network.ArcMetronGate.setForeground(true)
        InkShelf2Themes.refreshScheduledEvent(this)
        SecureActivityDelegate.promptLockIfNeeded(this)
        refreshEpoch += 1
    }

    private fun openReader(manga: Manga) {
        if (readerOpenInProgress) return
        readerOpenInProgress = true
        lifecycleScope.launch {
            try {
                var local = manga
                var chapter = engine.nextChapter(local)
                if (chapter == null) {
                    // The first read must fetch the series' issue list, not
                    // require the user to visit the old J2K interface first.
                    val match = sourcesEngine.resolveReadableComic(manga)
                    local = match.manga
                    if (match.problem == null) {
                        if (local.source != manga.source || local.url != manga.url) {
                            Toast.makeText(this@InkShelf2Activity,
                                "Using verified edition from ${match.sourceName ?: "another source"}. Saved library unchanged.",
                                Toast.LENGTH_LONG).show()
                        }
                        chapter = engine.nextChapter(local)
                    } else {
                        Toast.makeText(this@InkShelf2Activity, match.problem, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                }
                if (chapter != null) {
                    openChapter(local, chapter)
                } else {
                    Toast.makeText(
                        this@InkShelf2Activity,
                        "No issues available from this comic source",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } catch (_: CancellationException) {
                // Activity was left while loading; no user-facing error needed.
            } catch (_: Exception) {
                Toast.makeText(
                    this@InkShelf2Activity,
                    "Could not load issues. Check the source and try again.",
                    Toast.LENGTH_LONG,
                ).show()
            } finally {
                readerOpenInProgress = false
            }
        }
    }

    private fun openChapter(manga: Manga, chapter: Chapter) {
        startActivity(ReaderActivity.newIntent(this, manga, chapter))
    }

    /** No remote matching sweep, synthetic manga, or automatic duplicate favourites. */
    private suspend fun queueMatchedEventIssues(
        guideId: Int,
        issues: List<InkShelf2GuideIssue>,
        enabledSourceIds: Set<Long>,
    ): Int {
        val guide = InkShelf2PersonalEvents.catalogue(applicationContext).firstOrNull { it.id == guideId } ?: return 0
        val progress = InkShelf2GuideProgress.load(applicationContext, listOf(guide))[guideId] ?: return 0
        downloadManager.awaitDownloadCacheReady()
        val chosen = withContext(Dispatchers.IO) {
            issues.filterNot { it.sourceUnavailable }.mapNotNull { issue ->
                val targets = progress.issues[issue.id]?.targets.orEmpty()
                if (targets.any { downloadManager.isChapterDownloaded(it.chapter, it.manga) }) return@mapNotNull null
                if (targets.any {
                    downloadManager.getChapterDownloadOrNull(it.chapter)?.status?.let { status ->
                        status != Download.State.ERROR && status != Download.State.NOT_DOWNLOADED
                    } == true
                }) return@mapNotNull null
                targets.firstOrNull {
                    InkShelf2GuideDownloads.eligible(it, sourceManager, enabledSourceIds)
                }?.let { issue.id to it }
            }.distinctBy { it.second.chapter.id }
        }
        var queued = 0
        chosen.groupBy { it.second.manga.id }.values.forEach { entries ->
            val manga = entries.first().second.manga
            val chapters = entries.map { it.second.chapter }
            val retries = chapters.filter { downloadManager.getChapterDownloadOrNull(it)?.status == Download.State.ERROR }
            retries.forEach { downloadManager.startDownloadNow(it) }
            val new = chapters.filter { downloadManager.getChapterDownloadOrNull(it) == null }
            if (new.isNotEmpty()) downloadManager.downloadChapters(manga, new)
            queued += retries.size + new.size
            entries.forEach { (issueId, target) ->
                val mangaId = target.manga.id
                val chapterId = target.chapter.id
                if (mangaId != null && chapterId != null && InkShelf2GuidesData.matchedChapter(applicationContext, guideId, issueId) == null) {
                    InkShelf2GuidesData.rememberChapter(applicationContext, guideId, issueId, mangaId, chapterId)
                }
            }
        }
        return queued
    }

    /** Quick Library downloads share the existing issue resolver and download manager. */
    private fun downloadFromLibrary(manga: Manga, choice: ArcDownloadChoice) {
        lifecycleScope.launch {
            try {
                Toast.makeText(this@InkShelf2Activity, "Checking available issues…", Toast.LENGTH_SHORT).show()
                val (resolved, chapters) = sourcesEngine.ensureIssues(manga)
                downloadManager.awaitDownloadCacheReady()
                val remaining = withContext(Dispatchers.IO) {
                    chapters.filter {
                        it.id != null && !downloadManager.isChapterDownloaded(it, resolved) &&
                            (downloadManager.getChapterDownloadOrNull(it)?.let { job ->
                                job.status == Download.State.ERROR
                            } ?: true)
                    }
                }
                val requested = when (choice) {
                    ArcDownloadChoice.ALL -> remaining
                    ArcDownloadChoice.UNREAD -> remaining.filterNot { it.read }
                    ArcDownloadChoice.NEXT_UNREAD -> listOfNotNull(remaining.filterNot { it.read }
                        .minByOrNull { if (it.chapter_number >= 0f) it.chapter_number else Float.MAX_VALUE })
                }
                if (requested.isEmpty()) {
                    Toast.makeText(this@InkShelf2Activity, "No additional matching issues to download", Toast.LENGTH_SHORT).show()
                } else {
                    downloadIssues(resolved, requested)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(this@InkShelf2Activity, "Could not load issues for download. Try comic details.", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Queue through InkShelf 1's existing source-backed offline download manager. */
    private fun downloadIssues(manga: Manga, chapters: List<Chapter>) {
        val eligible = chapters.filter { it.id != null }
        if (eligible.isEmpty()) {
            Toast.makeText(this, "No downloadable issues are loaded", Toast.LENGTH_SHORT).show()
            return
        }
        if (sourceManager.get(manga.source) !is HttpSource) {
            Toast.makeText(this, "This comic source cannot download issues", Toast.LENGTH_LONG).show()
            return
        }
        if (!requireDownloadStorageAccess()) return
        lifecycleScope.launch {
            try {
                // Downloaded issues must remain reachable from the Library.
                val newlySaved = !manga.favorite
                if (newlySaved) {
                    val save = engine.addToLibrary(manga)
                    if (!save.saved && save.existing == null) {
                        Toast.makeText(
                            this@InkShelf2Activity, "Could not add comic to your library", Toast.LENGTH_LONG,
                        ).show()
                        return@launch
                    }
                    // An alternate source can still be downloaded without
                    // becoming a second Library favourite.
                }
                // Restart failed jobs; simply re-queuing them is a no-op.
                val retries = eligible.filter {
                    downloadManager.getChapterDownloadOrNull(it)?.status == Download.State.ERROR
                }
                retries.forEach { downloadManager.startDownloadNow(it) }
                val toQueue = eligible.filter {
                    downloadManager.getChapterDownloadOrNull(it) == null &&
                        !downloadManager.isChapterDownloaded(it, manga)
                }
                if (toQueue.isNotEmpty()) downloadManager.downloadChapters(manga, toQueue)
                if (newlySaved) refreshEpoch += 1
                Toast.makeText(
                    this@InkShelf2Activity,
                    when {
                        retries.isNotEmpty() && toQueue.isEmpty() -> "Retrying downloads"
                        else -> "Added ${toQueue.size} issue${if (toQueue.size == 1) "" else "s"} to downloads"
                    },
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(
                    this@InkShelf2Activity, "Unable to queue download", Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun resumeDownloads() {
        if (!requireDownloadStorageAccess()) return
        if (preferences.downloadOnlyOverWifi() && !applicationContext.isConnectedToWifi()) {
            Toast.makeText(this, "Waiting for Wi-Fi. Change Wi-Fi-only in Download settings to use mobile data.", Toast.LENGTH_LONG).show()
            return
        }
        if (downloadManager.hasQueue()) {
            DownloadJob.start(applicationContext)
            Toast.makeText(this, "Resuming downloads", Toast.LENGTH_SHORT).show()
        }
    }

    private fun removeOfflineIssue(manga: Manga, chapter: Chapter) {
        val source = sourceManager.get(manga.source) ?: return
        downloadManager.deleteChapters(listOf(chapter), manga, source, force = true)
        Toast.makeText(this, "Removing offline issue", Toast.LENGTH_SHORT).show()
    }

    private fun manageComic(manga: Manga, removeFromLibrary: Boolean, deleteDownloads: Boolean) {
        lifecycleScope.launch {
            try {
                if (deleteDownloads) {
                    val source = sourceManager.get(manga.source)
                    if (source == null) {
                        Toast.makeText(this@InkShelf2Activity, "Comic source unavailable; downloads unchanged", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    withContext(Dispatchers.IO) { downloadManager.deleteManga(manga, source) }
                }
                if (removeFromLibrary && !engine.removeFromLibrary(manga)) {
                    Toast.makeText(this@InkShelf2Activity, "Could not remove comic from Library", Toast.LENGTH_LONG).show()
                    return@launch
                }
                refreshEpoch += 1
                Toast.makeText(
                    this@InkShelf2Activity,
                    when {
                        removeFromLibrary && deleteDownloads -> "Removed from Library and deleted offline issues"
                        removeFromLibrary -> "Removed from Library; offline files kept"
                        else -> "Offline issues deleted; comic kept in Library"
                    },
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(this@InkShelf2Activity, "Could not update comic", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun changeComicReadingStatus(manga: Manga, status: ArcReadingStatus) {
        lifecycleScope.launch {
            try {
                engine.changeReadingStatus(manga, status)
                refreshEpoch += 1
                Toast.makeText(this@InkShelf2Activity, "Reading status: ${status.label}", Toast.LENGTH_SHORT).show()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                android.util.Log.w("InkShelf2", "Could not change reading status", error)
                Toast.makeText(this@InkShelf2Activity, "Could not change reading status", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveComic(manga: Manga) {
        lifecycleScope.launch {
            val result = engine.addToLibrary(manga)
            if (result.saved) refreshEpoch += 1
            Toast.makeText(
                this@InkShelf2Activity,
                when {
                    result.saved -> "Saved to library"
                    result.existing != null -> "Already in your library — no duplicate added"
                    else -> "Could not save comic"
                },
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}
