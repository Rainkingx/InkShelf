package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.network.ArcMetronGate
import eu.kanade.tachiyomi.network.ArcMetronDiagnostics
import eu.kanade.tachiyomi.data.cache.ArcComicIdentity
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.network.ArcMetronException

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * The user can paste a token straight from the phone into this field.
 * We never pre-fill it with the stored secret or show it as plain text.
 */
@Composable
internal fun InkShelf2MetronSettings(compact: Boolean = false) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val store = remember(context) { InkShelf2MetronTokenStore(context) }
    val scope = rememberCoroutineScope()
    var tokenInput by remember { mutableStateOf("") }
    var hasToken by remember { mutableStateOf(store.hasToken() || eu.kanade.tachiyomi.ui.manga.InkShelfMetronCredentials.isConfigured(context)) }
    var testing by remember { mutableStateOf(false) }
    var networkEnabled by remember { mutableStateOf(ArcMetronGate.enabled(context)) }
    var status by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    var setupExpanded by rememberSaveable { mutableStateOf(!hasToken) }
    var tokenExpanded by rememberSaveable { mutableStateOf(!hasToken) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var diagnosticsExpanded by rememberSaveable { mutableStateOf(false) }

    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text("Remove Metron token?") },
            text = { Text("This removes the saved API token from this device only.") },
            confirmButton = {
                TextButton(onClick = {
                    store.clear()
                    eu.kanade.tachiyomi.ui.manga.InkShelfMetronCredentials.clear(context)
                    ArcMetronGate.setEnabled(context, false)
                    networkEnabled = false
                    tokenInput = ""
                    hasToken = false
                    status = "Metron token removed."
                    removing = false
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { removing = false }) { Text("Cancel") }
            },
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
        if (!compact) Text(arcUiLabel("Metron"), color = InkShelf2Colors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(arcUiLabel("Optional comic artwork and information."), color = InkShelf2Colors.Muted, fontSize = 12.sp)
        Text(
            arcUiLabel(when {
                !hasToken -> "Not connected"
                networkEnabled -> "Network access enabled"
                else -> "Network access paused"
            }),
            color = InkShelf2Colors.AccentLight, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        )
        if (hasToken) {
            val (used, limit) = ArcMetronGate.dailyUsage(context)
            Text(ArcMetronGate.statusText(context), color = InkShelf2Colors.Muted, fontSize = 12.sp)
            if (BuildConfig.DEBUG) {
                LinearProgressIndicator(
                    progress = { (used.toFloat() / limit).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    color = InkShelf2Colors.AccentLight, trackColor = InkShelf2Colors.Surface,
                )
                if (!networkEnabled) Text("$used / $limit requests in the last 24 hours",
                    color = InkShelf2Colors.Muted, fontSize = 11.sp)
            }
        }
        if (hasToken || !compact) InkShelf2ActionButton(
            label = if (networkEnabled) "Pause Metron" else "Enable Metron",
            enabled = hasToken && !testing,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                networkEnabled = !networkEnabled
                ArcMetronGate.setEnabled(context, networkEnabled)
                status = ArcMetronGate.statusText(context)
            },
        )
        TextButton(onClick = { setupExpanded = !setupExpanded }, modifier = Modifier.fillMaxWidth()) {
            Text(arcUiLabel(if (setupExpanded) "Hide setup instructions" else "Account setup"), color = InkShelf2Colors.AccentLight)
        }
        if (setupExpanded) {
        InkShelf2ActionButton(
            label = "Open metron.cloud",
            outlined = true,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                try {
                    uriHandler.openUri("https://metron.cloud/")
                } catch (_: Exception) {
                    status = "Could not open the website. Visit https://metron.cloud/ in your browser."
                }
            },
        )
        Text(
            arcUiLabel("1. Sign in or create a Metron account.\n2. Find API Tokens on your account page.\n3. Create and copy a token.\n4. Paste it below and save.\n5. Enable Metron and test the connection."),
            color = InkShelf2Colors.Text, fontSize = 13.sp, lineHeight = 19.sp,
        )
        }
        Text(
            arcUiLabel(if (hasToken) "API token saved on this device" else "No Metron token saved"),
            color = if (hasToken) InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        TextButton(onClick = { tokenExpanded = !tokenExpanded }, modifier = Modifier.fillMaxWidth()) {
            Text(arcUiLabel(if (tokenExpanded) "Hide token settings" else "Manage API token"), color = InkShelf2Colors.AccentLight)
        }
        if (tokenExpanded || !hasToken) {
        OutlinedTextField(
            value = tokenInput,
            onValueChange = {
                tokenInput = it
                status = null
            },
            label = { Text(arcUiLabel(if (hasToken) "Replace API token" else "Metron API token")) },
            placeholder = { Text(arcUiLabel("Paste your Metron token here")) },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        InkShelf2ActionButton(
            label = "Save Token",
            enabled = tokenInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                try {
                    store.save(tokenInput)
                    tokenInput = ""
                    hasToken = true
                    tokenExpanded = false
                    setupExpanded = false
                    networkEnabled = ArcMetronGate.enabled(context)
                    status = if (networkEnabled) {
                        "Token encrypted and saved. Test the connection below."
                    } else {
                        "Token encrypted and saved. Enable Metron network access to connect."
                    }
                } catch (_: Exception) {
                    status = "Could not save the token securely on this device."
                }
            },
        )
        if (hasToken) {
            TextButton(onClick = { removing = true }, modifier = Modifier.fillMaxWidth()) {
                Text(arcUiLabel("Remove Saved Token"), color = InkShelf2Colors.Muted, fontSize = 12.sp)
            }
        }
        Text(arcUiLabel("Keep your token private. It is stored securely on this device."), color = InkShelf2Colors.Muted, fontSize = 11.sp)
        }
        if (hasToken || !compact) InkShelf2ActionButton(
            label = if (testing) "Testing connection…" else "Test Connection",
            outlined = true,
            enabled = hasToken && networkEnabled && !testing,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val saved = store.read() ?: eu.kanade.tachiyomi.ui.manga.InkShelfMetronCredentials.get(context)
                if (saved.isNullOrBlank()) {
                    status = "Token could not be unlocked. Save a fresh token."
                    return@InkShelf2ActionButton
                }
                scope.launch {
                    testing = true
                    try {
                        status = when (val result = InkShelf2MetronApi.testConnection(context, saved)) {
                            InkShelf2MetronApi.ConnectionResult.Connected ->
                                "Connected to Metron successfully."
                            InkShelf2MetronApi.ConnectionResult.InvalidToken ->
                                "Metron rejected the token. Check or replace it."
                            InkShelf2MetronApi.ConnectionResult.RateLimited ->
                                ArcMetronGate.statusText(context)
                            is InkShelf2MetronApi.ConnectionResult.Error ->
                                result.message
                        }
                    } finally {
                        testing = false
                    }
                }
            },
        )
        status?.let {
            Text(arcUiLabel(it), color = InkShelf2Colors.AccentLight, fontSize = 12.sp)
        }
        if (!compact) TextButton(onClick = { advancedExpanded = !advancedExpanded }, modifier = Modifier.fillMaxWidth()) {
            Text(if (advancedExpanded) "Hide advanced" else "Advanced", color = InkShelf2Colors.AccentLight)
        }
        if (!compact && advancedExpanded) {
            Text("Use one ARC installation per Metron account for live requests. Changing tokens does not bypass safety pauses.",
                color = InkShelf2Colors.Muted, fontSize = 12.sp)
            ArcComicIdentityPanel()
        }
        if (!compact && BuildConfig.DEBUG) {
            TextButton(onClick = { diagnosticsExpanded = !diagnosticsExpanded }, modifier = Modifier.fillMaxWidth()) {
                Text(if (diagnosticsExpanded) "Hide diagnostics" else "Metron & artwork diagnostics", color = InkShelf2Colors.AccentLight)
            }
            if (diagnosticsExpanded) ArcMetronDiagnosticsPanel()
        }
    }
}

/** Local identity controls: no live search, no change to artwork or rate limits. */
@Composable
private fun ArcComicIdentityPanel() {
    val context = LocalContext.current
    var count by remember { mutableStateOf(ArcComicIdentity.count(context)) }
    var confirm by remember { mutableStateOf(false) }
    Text("Saved comic identities", color = InkShelf2Colors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    Text("$count verified series links. ARC remembers exact title and year matches independently of artwork expiry.",
        color = InkShelf2Colors.Muted, fontSize = 12.sp)
    InkShelf2ActionButton(label = "Reset saved identities", outlined = true,
        modifier = Modifier.fillMaxWidth(), onClick = { confirm = true })
    if (confirm) {
        AlertDialog(onDismissRequest = { confirm = false },
            title = { Text("Reset comic identities?") },
            text = { Text("Forget saved Metron series links. Existing artwork, library, token and request limits will remain unchanged.") },
            confirmButton = { TextButton(onClick = {
                ArcComicIdentity.reset(context)
                count = ArcComicIdentity.count(context)
                confirm = false
            }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    }
}

/** Snapshot on entry or button press; no polling or network work. */
@Composable
private fun ArcMetronDiagnosticsPanel() {
    var snapshot by remember { mutableStateOf(ArcMetronDiagnostics.snapshot()) }
    val counts = snapshot.second
    val labels = listOf(
        "Metron API attempts", "Metron API outside gate (network attempts)",
        "Blocked API calls", "Suppressed eligibility checks",
        "Blocked Metron API outside gate", "Metron image/cache-only requests", "Blocked Metron network downloads",
        "Shared artwork URL cache hits",
        "Library issue image cache hits", "Library issue images retained",
        "Saved series identity hits", "Verified identities saved", "Identity conflicts", "Invalid identities removed",
        "Issue artwork URL cache hits", "Event artwork URL cache hits",
        "Coil result: MEMORY_CACHE", "Coil result: MEMORY",
        "Coil result: DISK", "Coil result: NETWORK", "HTTP image responses",
    )
    Text("Metron & artwork diagnostics", color = InkShelf2Colors.Text, fontSize = 16.sp,
        fontWeight = FontWeight.Bold)
    Text("Since " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(snapshot.first)) +
        " · Dev process only. API attempts and HTTP image responses are separate. Coil results count successful loads, not unique images.",
        color = InkShelf2Colors.Muted, fontSize = 12.sp)
    (labels + counts.keys.filterNot { it in labels }.sorted()).forEach { label ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f), color = InkShelf2Colors.Muted, fontSize = 12.sp)
            Text((counts[label] ?: 0L).toString(), color = InkShelf2Colors.Text, fontSize = 13.sp)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InkShelf2ActionButton(label = "Refresh counts", modifier = Modifier.weight(1f),
            onClick = { snapshot = ArcMetronDiagnostics.snapshot() })
        InkShelf2ActionButton(label = "Reset counts", modifier = Modifier.weight(1f), outlined = true,
            onClick = { ArcMetronDiagnostics.reset(); snapshot = ArcMetronDiagnostics.snapshot() })
    }
    Text("Reset only clears this report, not caches or rate limits. Suppressed checks are not HTTP requests. Image hosts count successful image HTTP responses through ARC's shared client, not all app traffic.",
        color = InkShelf2Colors.Muted, fontSize = 11.sp)
}
