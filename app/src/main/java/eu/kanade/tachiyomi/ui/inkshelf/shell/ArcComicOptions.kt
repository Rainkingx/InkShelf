package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal const val ArcChangeReadingStatusLabel = "Change reading status"

@Composable
internal fun ArcComicOptionsButton(
    comicTitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onCover: Boolean = false,
) {
    IconButton(modifier = modifier.size(48.dp), onClick = onClick) {
        Box(
            modifier = if (onCover) {
                Modifier.size(30.dp).background(Color.Black.copy(alpha = 0.76f), CircleShape)
            } else {
                Modifier.size(30.dp)
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.MoreHoriz,
                contentDescription = "Options for ${comicTitle}",
                tint = if (onCover) Color.White else InkShelf2Colors.Text,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun ArcReadingStatusDialog(
    comicTitle: String,
    onDismiss: () -> Unit,
    onSelect: (ArcReadingStatus) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(arcUiLabel(ArcChangeReadingStatusLabel)) },
        text = {
            Column {
                Text(comicTitle, color = InkShelf2Colors.Muted)
                ArcReadingStatus.entries.forEach { choice ->
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelect(choice) },
                    ) { Text(arcUiLabel(choice.label)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(arcUiLabel("Cancel")) } },
    )
}
