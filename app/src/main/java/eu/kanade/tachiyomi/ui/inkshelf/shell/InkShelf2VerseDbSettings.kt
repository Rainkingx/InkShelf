package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.LocalDate
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.tachiyomi.ui.manga.InkShelfVerseDbCredentials
import kotlinx.coroutines.launch

@Composable
internal fun InkShelf2VerseDbSettings() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences("arc_versedb_settings", android.content.Context.MODE_PRIVATE)
    }
    var tokenInput by remember { mutableStateOf("") }
    var hasToken by remember { mutableStateOf(InkShelfVerseDbCredentials.isConfigured(context)) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("enabled", false)) }
    var testing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var testStatus by remember { mutableStateOf("Choose a test below.") }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<VerseDbEntry>()) }
    var usage by remember { mutableStateOf(InkShelf2VerseDbApi.usage(context)) }
    fun runTest(path: String, kind: String) {
        if (testing || !enabled) return
        testing = true
        testStatus = "Requesting " + kind + " data…"
        results = emptyList()
        scope.launch {
            try {
                val reply = InkShelf2VerseDbApi.get(context, path)
                status = reply.message
                if (kind != "connection") {
                    results = reply.body?.let { verseDbEntries(it, kind) }.orEmpty()
                    val total = reply.body?.optJSONObject("meta")?.optInt("total", -1) ?: -1
                    testStatus = reply.message + if (reply.body != null) {
                        " · " + results.size + " displayed" + (if (total >= 0) " / " + total + " total" else "") +
                            (if (results.isEmpty()) " · No matching records. Response fields: " + reply.body.keys().asSequence().take(12).joinToString(", ") else "")
                    } else ""
                } else testStatus = reply.message
                usage = InkShelf2VerseDbApi.usage(context)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                testStatus = "Unable to display response. No automatic retry."
                usage = InkShelf2VerseDbApi.usage(context)
            } finally {
                testing = false
            }
        }
    }

    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text("Remove VerseDB token?") },
            text = { Text("This removes the token from this device only.") },
            confirmButton = {
                TextButton(onClick = {
                    InkShelfVerseDbCredentials.clear(context)
                    prefs.edit().putBoolean("enabled", false).apply()
                    hasToken = false
                    enabled = false
                    tokenInput = ""
                    results = emptyList()
                    InkShelf2VerseDbApi.clearCache()
                    status = "Token removed."
                    removing = false
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancel") } },
        )
    }

    val shape = RoundedCornerShape(15.dp)
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(InkShelf2Colors.SurfaceRaised.copy(alpha = 0.78f), shape)
            .border(1.dp, InkShelf2Colors.Border, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Text("Connect VerseDB (experimental)", color = InkShelf2Colors.Text,
            fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("ARC Dev only. Enabling VerseDB also enables on-demand issue artwork. Metron settings are unchanged.",
            color = InkShelf2Colors.Muted, fontSize = 12.sp)
        InkShelf2ActionButton(
            label = "Create or manage API tokens",
            outlined = true,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                try {
                    uriHandler.openUri("https://versedb.com/my/apps")
                } catch (_: Exception) {
                    status = "Open versedb.com/my/apps in your browser."
                }
            },
        )
        Text("Create a token with read:public. Add lookup:barcode if you want to test barcode lookup later.",
            color = InkShelf2Colors.Text, fontSize = 12.sp)
        Text(if (hasToken) "API token saved on this device" else "No VerseDB token saved",
            color = InkShelf2Colors.Muted, fontSize = 12.sp)
        OutlinedTextField(
            value = tokenInput,
            onValueChange = { tokenInput = it; status = null },
            label = { Text(if (hasToken) "Replace API token" else "VerseDB API token") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            enabled = !testing,
            modifier = Modifier.fillMaxWidth(),
        )
        InkShelf2ActionButton(
            label = "Save Token",
            enabled = tokenInput.isNotBlank() && !testing,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (InkShelfVerseDbCredentials.save(context, tokenInput)) {
                    tokenInput = ""
                    hasToken = true
                    results = emptyList()
                    InkShelf2VerseDbApi.clearCache()
                    status = "Token encrypted and saved. Enable access to test."
                } else {
                    status = "Could not save the token securely. Check the token format."
                }
            },
        )
        InkShelf2ActionButton(
            label = if (enabled) "Disable VerseDB access" else "Enable VerseDB access",
            outlined = true,
            enabled = hasToken && !testing,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                enabled = !enabled
                prefs.edit().putBoolean("enabled", enabled).apply()
                status = if (enabled) "VerseDB test access enabled." else "VerseDB access disabled."
            },
        )
        InkShelf2ActionButton(
            label = if (testing) "Testing connection…" else "Test Connection",
            enabled = hasToken && enabled && !testing,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                runTest("publishers?limit=1", "connection")
            },
        )
        if (hasToken) {
            TextButton(onClick = { removing = true }, enabled = !testing, modifier = Modifier.fillMaxWidth()) {
                Text("Remove Saved Token", color = InkShelf2Colors.Muted, fontSize = 12.sp)
            }
        }
        Text("VerseDB Test Centre", color = InkShelf2Colors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(usage, color = InkShelf2Colors.Muted, fontSize = 12.sp)
        Text(testStatus, color = InkShelf2Colors.AccentLight, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text("On-demand artwork for visible comics. 60 requests/hour, 300/day; 10 hourly and 30 daily slots reserved for manual tests. Verified cover links and completed batch lookups are cached for 24 hours.",
            color = InkShelf2Colors.Muted, fontSize = 12.sp)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(120) },
            label = { Text("Comic title, character or barcode") },
            enabled = !testing,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val ready = hasToken && enabled && !testing
        val term = query.trim()
        fun searchPath(path: String): String {
            val url = ("https://versedb.com/api/v1/" + path).toHttpUrl().newBuilder()
                .addQueryParameter("q", term).addQueryParameter("limit", "10").build()
            return url.encodedPath.removePrefix("/api/v1/") + "?" + url.encodedQuery.orEmpty()
        }
        InkShelf2ActionButton(label = "Search Comics", enabled = ready && term.isNotBlank(),
            modifier = Modifier.fillMaxWidth(), onClick = {
                runTest(searchPath("series"), "series")
            })
        InkShelf2ActionButton(label = "Search Characters", enabled = ready && term.isNotBlank(),
            modifier = Modifier.fillMaxWidth(), onClick = {
                runTest(searchPath("characters"), "character")
            })
        InkShelf2ActionButton(label = "Upcoming Releases (14 days)", enabled = ready,
            modifier = Modifier.fillMaxWidth(), onClick = {
                val now = LocalDate.now()
                runTest("issues?release_date_from=" + now + "&release_date_to=" + now.plusDays(14) +
                    "&sort=release_date&direction=asc&limit=10", "issue")
            })
        val digits = term.filter { it in '0'..'9' }
        InkShelf2ActionButton(label = "Look Up Barcode", enabled = ready && digits.length in 10..18 &&
            term.all { it in '0'..'9' || it == ' ' || it == '-' },
            modifier = Modifier.fillMaxWidth(), onClick = { runTest("lookup/upc/" + digits, "detail") })
        status?.let { Text(it, color = InkShelf2Colors.AccentLight, fontSize = 12.sp) }
        if (results.isEmpty() && !testing) Text(testStatus, color = InkShelf2Colors.Muted, fontSize = 12.sp)
        results.forEach { entry ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top) {
                if (entry.image.isNotBlank()) {
                    AsyncImage(model = entry.image, contentDescription = entry.name,
                        modifier = Modifier.size(66.dp, 92.dp), contentScale = ContentScale.Fit)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.name, color = InkShelf2Colors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(entry.detail, color = InkShelf2Colors.Muted, fontSize = 12.sp)
                    Text(if (entry.image.isNotBlank()) "Artwork URL supplied" else "No artwork supplied",
                        color = InkShelf2Colors.Muted, fontSize = 11.sp)
                    if (entry.id > 0 && entry.kind == "character") {
                        TextButton(enabled = ready, onClick = {
                            runTest("issues?character_ids=" + entry.id +
                                "&sort=release_date&direction=asc&limit=3&medium=comic&include=series", "issue")
                        }) { Text("Earliest 3 recorded issues") }
                        TextButton(enabled = ready, onClick = {
                            runTest("issues?character_ids=" + entry.id +
                                "&key_issues_only=true&limit=10&medium=comic&include=series", "issue")
                        }) { Text("Key issues") }
                    } else if (entry.id > 0 && entry.kind == "series") {
                        TextButton(enabled = ready, onClick = {
                            runTest("series/" + entry.id + "/issues?limit=10", "issue")
                        }) { Text("View issues") }
                    } else if (entry.id > 0 && entry.kind == "issue") {
                        TextButton(enabled = ready, onClick = {
                            runTest("issues/" + entry.id, "detail")
                        }) { Text("View credits and details") }
                    }
                }
            }
        }
        TextButton(onClick = {
            try { uriHandler.openUri("https://versedb.com/") } catch (_: Exception) { }
        }) { Text("Comic book data from VerseDB", color = InkShelf2Colors.Muted, fontSize = 11.sp) }
    }
}
