package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale

/** Use Android/AppCompat's locale pipeline, and retain the existing J2K preference on older Android. */
@Composable
internal fun ArcAppLanguageDialog(onDismiss: () -> Unit) {
    val prefs: PreferencesHelper = remember { Injekt.get() }
    val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore(',')
    val active = when {
        current.isBlank() -> ""
        current.equals("pt-BR", ignoreCase = true) -> "pt-BR"
        else -> Locale.forLanguageTag(current).language
    }
    val choices = listOf(
        "" to arcUiLabel("Follow device language"),
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch",
        "it" to "Italiano",
        "pt-BR" to "Português (Brasil)",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(arcUiLabel("App language")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(choices, key = { it.first }) { (tag, label) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (tag.isBlank()) prefs.appLanguage().delete()
                            else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) prefs.appLanguage().set(tag)
                            onDismiss()
                            AppCompatDelegate.setApplicationLocales(
                                if (tag.isBlank()) LocaleListCompat.getEmptyLocaleList()
                                else LocaleListCompat.forLanguageTags(tag),
                            )
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = active == tag, onClick = null)
                        Text(label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(arcUiLabel("Close")) } },
    )
}

/** Source preferences are independent of the app's display language. */
@Composable
internal fun ArcSourceLanguageDialog(
    availableCodes: Set<String>,
    selected: Set<String>,
    onApply: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by remember(selected) { mutableStateOf(selected) }
    val langs = remember(availableCodes) {
        availableCodes.filter { it.isNotBlank() && it != "all" }.map { code ->
            val locale = Locale.forLanguageTag(code.replace('_', '-'))
            val name = locale.getDisplayName(locale).ifBlank { code }
                .replaceFirstChar { it.uppercase(locale) }
            code to name
        }.sortedBy { it.second.lowercase() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(arcUiLabel("Source languages")) },
        text = {
            Column {
                Text(arcUiLabel("Choose the languages of comics you want to discover."))
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(langs, key = { it.first }) { (code, name) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                chosen = if (code in chosen) chosen - code else chosen + code
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = code in chosen, onCheckedChange = null)
                            Text(name, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(chosen) }) { Text(arcUiLabel("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(arcUiLabel("Cancel")) } },
    )
}
