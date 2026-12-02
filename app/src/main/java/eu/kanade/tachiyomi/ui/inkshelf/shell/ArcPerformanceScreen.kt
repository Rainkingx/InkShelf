package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.TrafficStats
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader
import eu.kanade.tachiyomi.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Local, process-only measurements. No analytics, storage or network requests. */
internal object ArcPerformance {
    data class Snapshot(
        val totalMs: Long,
        val libraryQueryMs: Long,
        val discoverMs: Long,
        val homeMs: Long,
        val libraryMs: Long,
        val complete: Boolean,
    )

    data class Launch(
        val startedAt: Long,
        val readyMs: Long? = null,
        val firstSnapshot: Snapshot? = null,
        val lastSnapshot: Snapshot? = null,
        val initialRx: Long = -1L,
        val initialTx: Long = -1L,
        val milestones: Map<String, Long> = emptyMap(),
        val curationMs: Long? = null,
    )

    @Volatile private var launch: Launch? = null

    fun begin(startedAt: Long) {
        launch = Launch(startedAt, initialRx = rx(), initialTx = tx())
    }

    fun mark(startedAt: Long, label: String) {
        val previous = launch?.takeIf { it.startedAt == startedAt } ?: return
        if (label !in previous.milestones) {
            launch = previous.copy(milestones = previous.milestones +
                (label to (SystemClock.elapsedRealtime() - startedAt)))
        }
    }

    fun recordCuration(startedAt: Long, durationMs: Long) {
        val previous = launch?.takeIf { it.startedAt == startedAt } ?: return
        launch = previous.copy(curationMs = durationMs)
    }

    fun recordSnapshot(startedAt: Long, snapshot: Snapshot) {
        val previous = launch?.takeIf { it.startedAt == startedAt } ?: return
        launch = previous.copy(firstSnapshot = previous.firstSnapshot ?: snapshot, lastSnapshot = snapshot)
    }

    fun recordReady(startedAt: Long) {
        val previous = launch?.takeIf { it.startedAt == startedAt } ?: return
        if (previous.readyMs == null) launch = previous.copy(readyMs = SystemClock.elapsedRealtime() - startedAt)
    }

    private fun rx() = TrafficStats.getUidRxBytes(Process.myUid())
    private fun tx() = TrafficStats.getUidTxBytes(Process.myUid())

    data class Report(
        val launch: Launch?,
        val heapUsed: Long,
        val heapMax: Long,
        val pssBytes: Long?,
        val imageCacheBytes: Long?,
        val libraryIssueCacheBytes: Long?,
        val imageMemoryBytes: Long?,
        val imageMemoryMax: Long?,
        val rxBytes: Long?,
        val txBytes: Long?,
        val sessionRx: Long?,
        val sessionTx: Long?,
    )

    suspend fun sample(context: Context): Report = withContext(Dispatchers.IO) {
        val current = launch
        val runtime = Runtime.getRuntime()
        val receive = rx()
        val sent = tx()
        val loader = context.applicationContext.imageLoader
        fun delta(value: Long, baseline: Long?) =
            if (baseline != null && baseline >= 0 && value >= baseline) value - baseline else null
        Report(
            launch = current,
            heapUsed = runtime.totalMemory() - runtime.freeMemory(),
            heapMax = runtime.maxMemory(),
            pssBytes = runCatching { Debug.getPss().takeIf { it > 0 }?.times(1024L) }.getOrNull(),
            imageCacheBytes = runCatching { loader.diskCache?.size }.getOrNull(),
            libraryIssueCacheBytes = runCatching { eu.kanade.tachiyomi.data.cache.ArcLibraryIssueArtwork.bytes(context) }.getOrNull(),
            imageMemoryBytes = runCatching { loader.memoryCache?.size?.toLong() }.getOrNull(),
            imageMemoryMax = runCatching { loader.memoryCache?.maxSize?.toLong() }.getOrNull(),
            rxBytes = receive.takeIf { it >= 0 },
            txBytes = sent.takeIf { it >= 0 },
            sessionRx = delta(receive, current?.initialRx),
            sessionTx = delta(sent, current?.initialTx),
        )
    }
}

private fun milliseconds(value: Long?) = value?.let { "${it} ms" } ?: "Not measured"
private fun bytes(value: Long?): String = when {
    value == null -> "Unavailable"
    value < 1024L -> "$value B"
    value < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KiB", value / 1024.0)
    else -> String.format(Locale.ROOT, "%.2f MiB", value / (1024.0 * 1024.0))
}

private data class DiagnosticSection(val title: String, val rows: List<Pair<String, String>>, val note: String)

private fun sections(report: ArcPerformance.Report): List<DiagnosticSection> {
    val first = report.launch?.firstSnapshot
    val last = report.launch?.lastSnapshot
    return listOf(
        DiagnosticSection("Startup", listOf(
            "Activity to shell ready" to milliseconds(report.launch?.readyMs),
            "First local snapshot" to milliseconds(first?.totalMs),
            "Shared library query" to milliseconds(first?.libraryQueryMs),
            "Discover preparation" to milliseconds(first?.discoverMs),
            "Home preparation" to milliseconds(first?.homeMs),
            "Library preparation" to milliseconds(first?.libraryMs),
            "First snapshot status" to (first?.let { if (it.complete) "Complete" else "Partial" } ?: "Not measured"),
            "Latest local snapshot" to milliseconds(last?.totalMs),
            "Discover collections (background)" to milliseconds(report.launch?.curationMs),
        ) + report.launch?.milestones.orEmpty().map { (label, elapsed) -> "$label (elapsed)" to milliseconds(elapsed) }, "Milestones are cumulative from Activity entry, not individual durations. Measured from Activity creation, not process launch. Shell readiness excludes the remaining splash animation and image downloads. Snapshot timings include local data preparation, not just SQL."),
        DiagnosticSection("Memory", listOf(
            "Managed heap used" to bytes(report.heapUsed),
            "Managed heap limit" to bytes(report.heapMax),
            "Process memory (PSS)" to bytes(report.pssBytes),
            "Image memory cache" to bytes(report.imageMemoryBytes),
            "Image memory cache limit" to bytes(report.imageMemoryMax),
        ), "A snapshot, not peak usage. Image cache is part of app memory, not additional memory."),
        DiagnosticSection("Artwork cache", listOf(
            "Coil disk cache" to bytes(report.imageCacheBytes),
            "Priority library issue images" to bytes(report.libraryIssueCacheBytes),
        ), "Shared image cache and separate 64 MiB library issue artwork cache. Excludes downloaded comics and manual covers."),
        DiagnosticSection("Network", listOf(
            "Received since Activity opened" to bytes(report.sessionRx),
            "Sent since Activity opened" to bytes(report.sessionTx),
            "Received since device boot" to bytes(report.rxBytes),
            "Sent since device boot" to bytes(report.txBytes),
        ), "Android UID totals include Wi-Fi, mobile data, browsing, reading and background work. Not a mobile-only or foreground-only measurement. Session totals restart when the Activity is recreated."),
    )
}

@Composable
internal fun ArcPerformanceScreen(padding: PaddingValues, onBack: () -> Unit) {
    val context = LocalContext.current
    var report by remember { mutableStateOf<ArcPerformance.Report?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(refresh) {
        loading = true
        failed = false
        try {
            report = ArcPerformance.sample(context)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
    val data = remember(report) { report?.let(::sections).orEmpty() }
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = padding.calculateTopPadding() + 4.dp,
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, "Back to Advanced Settings", tint = InkShelf2Colors.Text)
                }
                InkShelf2PageHeading("Performance diagnostics")
            }
            Text("ARC ${BuildConfig.VERSION_NAME} · On-device measurements. Nothing is uploaded.",
                color = InkShelf2Colors.Muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InkShelf2ActionButton("Refresh", { refresh++ }, Modifier.weight(1f), enabled = !loading)
                InkShelf2ActionButton("Copy report", {
                    val output = buildString {
                        appendLine("ARC ${BuildConfig.VERSION_NAME} · Performance diagnostics")
                        data.forEach { section ->
                            appendLine()
                            appendLine(section.title)
                            section.rows.forEach { (name, value) -> appendLine("$name: $value") }
                            appendLine(section.note)
                        }
                    }
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("ARC diagnostics", output))
                    if (clipboard != null) Toast.makeText(context, "Diagnostics copied", Toast.LENGTH_SHORT).show()
                }, Modifier.weight(1f), outlined = true, enabled = report != null && !loading)
            }
            if (loading) Text("Collecting measurements…", color = InkShelf2Colors.Muted, fontSize = 12.sp)
            if (failed) Text("Unable to sample all diagnostics. Try Refresh.", color = InkShelf2Colors.Muted, fontSize = 12.sp)
        }
        data.forEach { section ->
            item(key = section.title) {
                Column(
                    Modifier.fillMaxWidth().background(InkShelf2Colors.Surface, RoundedCornerShape(12.dp))
                        .border(1.dp, InkShelf2Colors.Border, RoundedCornerShape(12.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    InkShelf2SectionHeading(section.title, onClick = null)
                    section.rows.forEach { (name, value) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), color = InkShelf2Colors.Muted, fontSize = 12.sp)
                            Text(value, color = InkShelf2Colors.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                    Text(section.note, color = InkShelf2Colors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
        }
    }
}
