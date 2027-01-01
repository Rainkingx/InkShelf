package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** An empty destination should explain what happened and offer a meaningful next step. */
@Composable
internal fun ArcEmptyAction(
    title: String,
    message: String,
    action: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier.padding(horizontal = 16.dp),
) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(arcUiLabel(title), color = InkShelf2Colors.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Text(arcUiLabel(message), color = InkShelf2Colors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        InkShelf2ActionButton(label = action, onClick = onAction, outlined = true,
            modifier = Modifier.fillMaxWidth())
    }
}
