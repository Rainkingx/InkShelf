package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Personal, explicitly initiated API connectivity test; no background requests. */
internal object InkShelf2VerseDbApi {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun testConnection(token: String): String = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("https://versedb.com/api/v1/publishers")
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> if (JSONObject(response.body?.string().orEmpty()).optJSONArray("data") != null) {
                        "Connected to VerseDB. Public catalogue access verified."
                    } else {
                        "Unexpected API response."
                    }
                    401 -> "Token invalid or revoked. Check or replace it."
                    403 -> "Token lacks access. Check the read:public scope."
                    402 -> "This endpoint requires a paid account."
                    429 -> "Rate limit reached. Try again later."
                    else -> "VerseDB returned HTTP " + response.code + "."
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            "Unable to verify VerseDB. Check your internet connection."
        }
    }
}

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
        Text("ARC Dev only. Test your personal token before enabling comic metadata integration. Metron is unchanged.",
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
                val token = InkShelfVerseDbCredentials.get(context)
                if (token.isNullOrBlank()) {
                    status = "Token could not be unlocked. Save a fresh token."
                } else {
                    testing = true
                    scope.launch {
                        try {
                            status = InkShelf2VerseDbApi.testConnection(token)
                        } finally {
                            testing = false
                        }
                    }
                }
            },
        )
        if (hasToken) {
            TextButton(onClick = { removing = true }, enabled = !testing, modifier = Modifier.fillMaxWidth()) {
                Text("Remove Saved Token", color = InkShelf2Colors.Muted, fontSize = 12.sp)
            }
        }
        status?.let { Text(it, color = InkShelf2Colors.AccentLight, fontSize = 12.sp) }
        TextButton(onClick = {
            try { uriHandler.openUri("https://versedb.com/") } catch (_: Exception) { }
        }) { Text("Comic book data from VerseDB", color = InkShelf2Colors.Muted, fontSize = 11.sp) }
    }
}
