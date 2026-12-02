package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import androidx.compose.foundation.clickable
import eu.kanade.tachiyomi.data.database.models.Manga
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import eu.kanade.tachiyomi.ui.manga.InkShelfVerseDbCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Barcode-only service: no background jobs, metadata supplier or automatic retries. */
private object ArcBarcodeLookup {
    data class Result(val message: String, val issues: List<JSONObject> = emptyList())
    private val mutex = Mutex()
    private val cache = android.util.LruCache<String, Pair<Long, Result>>(24)
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(20, TimeUnit.SECONDS).build()
    fun clear() = cache.evictAll()
    suspend fun lookup(context: Context, code: String, isbn: Boolean): Result = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (code.any { it !in '0'..'9' } || (if (isbn) code.length !in listOf(10,13) else code.length !in 10..18))
                return@withLock Result("Check the printed barcode.")
            val token = InkShelfVerseDbCredentials.get(context) ?: return@withLock Result("Save your VerseDB token first.")
            val key = (if (isbn) "isbn/" else "upc/") + code
            val now = System.currentTimeMillis()
            cache.get(key)?.let { if (now - it.first in 0L until 3_600_000L) return@withLock it.second }
            // Reuse the archived guard's persisted history and cooldown, never reset on token change.
            val prefs = context.applicationContext.getSharedPreferences("arc_versedb_guard", Context.MODE_PRIVATE)
            val pausedUntil = prefs.getLong("pause_until", 0L)
            if (pausedUntil > now) return@withLock Result("VerseDB paused until " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(pausedUntil)) + ".")
            val history = prefs.getString("history", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.filter { it > now - 86_400_000L }
            // Preserve all prior metadata usage against the original aggregate cap,
            // but track new manual barcode actions in their own smaller allowance.
            val barcodeHistory = prefs.getString("barcode_history", "").orEmpty().split(',')
                .mapNotNull { it.toLongOrNull() }.filter { it > now - 86_400_000L }
            if (history.size >= 300 || history.count { it > now - 3_600_000L } >= 60)
                return@withLock Result("Combined VerseDB safety budget reached (60/hour, 300/day).")
            if (barcodeHistory.size >= 30 || barcodeHistory.count { it > now - 3_600_000L } >= 10)
                return@withLock Result("Manual barcode safety budget reached (10/hour, 30/day).")
            if ((history.maxOrNull() ?: 0L) + 6_000L > now) return@withLock Result("Wait at least six seconds between lookups.")
            if (!prefs.edit().putString("history", (history + now).joinToString(","))
                    .putString("barcode_history", (barcodeHistory + now).joinToString(",")).commit())
                return@withLock Result("Could not save safety state. Request not sent.")
            try {
                val request = Request.Builder().url("https://versedb.com/api/v1/lookup/" + key)
                    .header("Authorization", "Bearer " + token).header("Accept", "application/json").build()
                client.newCall(request).execute().use { response ->
                    val remaining = response.header("X-RateLimit-Remaining")?.toLongOrNull()
                    if (response.code == 429 || (remaining != null && remaining <= 2) || response.code in listOf(401,403) || response.code >= 500) {
                        val fallback = if (response.code == 429 || (remaining != null && remaining <= 2)) 86_400_000L else if (response.code in listOf(401,403)) 3_600_000L else 300_000L
                        val wait = response.header("Retry-After")?.toLongOrNull()?.takeIf { it in 0..604800 }?.times(1000)
                        prefs.edit().putLong("pause_until", System.currentTimeMillis() + maxOf(fallback, wait ?: 0L) + 2000L).commit()
                    }
                    if (response.code !in listOf(200,409)) return@use Result(when(response.code) {
                        401,403 -> "Token rejected or missing lookup:barcode permission."
                        404 -> "No comic found. Check the full printed code, including the five-digit suffix."
                        429 -> "Rate limited. Requests paused; no automatic retry."
                        else -> "VerseDB returned HTTP " + response.code
                    })
                    val bytes = response.peekBody(1_000_001L).bytes()
                    if (bytes.size > 1_000_000) return@use Result("Response too large.")
                    val json = JSONObject(String(bytes, Charsets.UTF_8))
                    val array = json.optJSONArray("matches") ?: json.optJSONArray("candidates") ?: json.optJSONArray("data") ?: json.optJSONObject("data")?.optJSONArray("matches") ?: json.optJSONObject("data")?.optJSONArray("candidates")
                    val records = if (array != null) (0 until minOf(array.length(), 25)).mapNotNull { array.optJSONObject(it) }
                        else if (response.code == 200) listOfNotNull(json.optJSONObject("data")) else emptyList()
                    val result = Result(if (response.code == 409) "Multiple issues match this series barcode. Compare the covers or append the printed five-digit suffix." else if (records.isEmpty()) "No readable issue returned." else "Comic identified.", records)
                    if (records.isNotEmpty()) cache.put(key, System.currentTimeMillis() to result)
                    result
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) {
                prefs.edit().putLong("pause_until", System.currentTimeMillis() + 300_000L).commit()
                Result("Lookup failed. Paused for five minutes; no automatic retry.")
            }
        }
    }
}

private fun JSONObject.field(key: String): String = optString(key).takeUnless { it == "null" }.orEmpty()

@Composable
internal fun ArcBarcodeDialog(
    onDismiss: () -> Unit,
    resolveSeries: suspend (String, Int?) -> Manga?,
    onOpenComic: (Manga) -> Unit,
    onSearchComic: (String, Int?) -> Unit,
) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var configured by remember { mutableStateOf(InkShelfVerseDbCredentials.isConfigured(context)) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf(emptyList<JSONObject>()) }
    var active by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { active = false } }
    fun openSeries(title: String, year: Int?) {
        if (busy || scanning || title.isBlank() || title == "Unknown title") return
        busy = true
        status = "Finding the matching series in your sources…"
        scope.launch {
            try {
                val comic = resolveSeries(title, year)
                if (comic != null) {
                    onDismiss()
                    onOpenComic(comic)
                } else {
                    onDismiss()
                    onSearchComic(title, year)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                status = "Could not resolve this series. Try again."
            } finally { busy = false }
        }
    }
    fun lookup(isbn: Boolean) {
        if (busy || scanning || !configured) return
        busy = true
        matches = emptyList()
        status = "Looking up comic…"
        scope.launch {
            try {
                val result = ArcBarcodeLookup.lookup(context, code, isbn)
                status = result.message
                matches = result.issues
            } finally { busy = false }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy && !scanning) onDismiss() },
        title = { Text("Scan Comic Barcode") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("VerseDB identification only. Nothing is automatically added to your library. No Metron requests.", fontSize = 12.sp)
                if (!configured) {
                    Text("A personal API token with lookup:barcode permission is required.", fontSize = 12.sp)
                    TextButton(onClick = { uri.openUri("https://versedb.com/my/apps") }) { Text("Get VerseDB token") }
                    OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("API token") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation())
                    Button(enabled = token.isNotBlank(), onClick = {
                        if (InkShelfVerseDbCredentials.save(context, token)) { configured = true; token = ""; ArcBarcodeLookup.clear() }
                        else status = "Unable to save token."
                    }) { Text("Save token") }
                } else {
                    TextButton(enabled = !busy && !scanning, onClick = {
                        InkShelfVerseDbCredentials.clear(context); ArcBarcodeLookup.clear(); configured = false; matches = emptyList()
                    }) { Text("Remove saved token") }
                    Button(enabled = !busy && !scanning, modifier = Modifier.fillMaxWidth(), onClick = {
                        scanning = true
                        status = ""
                        try {
                            val options = GmsBarcodeScannerOptions.Builder()
                                .setBarcodeFormats(Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8)
                                .enableAutoZoom().build()
                            GmsBarcodeScanning.getClient(context, options).startScan()
                                .addOnSuccessListener { barcode ->
                                    if (active) {
                                        code = barcode.rawValue.orEmpty().filter { it in '0'..'9' }.take(18)
                                        matches = emptyList()
                                        status = "Check the digits. Append the printed five-digit issue/variant suffix if the scan omitted it."
                                        scanning = false
                                    }
                                }
                                .addOnCanceledListener { if (active) scanning = false }
                                .addOnFailureListener { if (active) { scanning = false; status = "Camera scanner unavailable. Enter the printed digits instead." } }
                        } catch (_: Exception) { scanning = false; status = "Camera scanner unavailable. Enter the printed digits instead." }
                    }) { Text(if (scanning) "Opening camera…" else "Scan with camera") }
                    OutlinedTextField(value = code, onValueChange = { code = it.filter { c -> c in '0'..'9' }.take(18); matches = emptyList() },
                        label = { Text("Full UPC or ISBN") }, singleLine = true, enabled = !busy && !scanning,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    Button(enabled = !busy && !scanning && code.length in 10..18, modifier = Modifier.fillMaxWidth(), onClick = { lookup(false) }) { Text("Look up comic") }
                    TextButton(enabled = !busy && !scanning && code.length in listOf(10,13), onClick = { lookup(true) }) { Text("Look up ISBN instead") }
                }
                if (status.isNotBlank()) Text(status, fontSize = 12.sp)
                matches.forEach { issue ->
                    val series = issue.optJSONObject("series")
                    val name = series?.field("name").orEmpty().ifBlank { issue.field("series_name") }.ifBlank { issue.optJSONObject("title")?.field("name").orEmpty() }.ifBlank { issue.field("name").ifBlank { "Unknown title" } }
                    val year = series?.field("start_year").orEmpty().ifBlank { issue.field("start_year") }
                    val number = issue.field("issue_number")
                    val image = issue.optJSONObject("images")?.field("cover_sm").orEmpty().ifBlank { issue.field("cover_url") }
                    val knownYear = year.toIntOrNull()?.takeIf { it in 1900..2100 } ?: InkShelf2GuideEdition.year(name)
                    val canOpen = !busy && !scanning && name != "Unknown title" && name.isNotBlank()
                    Row(Modifier.fillMaxWidth().clickable(enabled = canOpen) { openSeries(name, knownYear) }.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (image.startsWith("https://")) AsyncImage(model = image, contentDescription = name, modifier = Modifier.size(64.dp, 92.dp))
                        Column(Modifier.weight(1f)) {
                            Text(listOf(name, year, number.takeIf { it.isNotBlank() }?.let { "#" + it }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "))
                            val detail = listOf(issue.field("name").takeUnless { it == name }.orEmpty(), issue.field("publisher_name"), issue.field("release_date"), issue.field("variant_name"), issue.field("upc")).filter { it.isNotBlank() }.joinToString(" · ")
                            if (detail.isNotBlank()) Text(detail, fontSize = 12.sp)
                            TextButton(enabled = canOpen, onClick = { openSeries(name, knownYear) }) { Text("Open comic details") }
                        }
                    }
                }
                Text("Comic information from VerseDB", fontSize = 11.sp)
            }
        },
        confirmButton = { TextButton(enabled = !busy && !scanning, onClick = onDismiss) { Text("Close") } },
    )
}
