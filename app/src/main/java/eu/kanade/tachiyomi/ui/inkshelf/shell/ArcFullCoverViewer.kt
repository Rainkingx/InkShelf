package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.R

@Composable
internal fun ArcDetailCoverThumbnail(
    image: Any?,
    title: String,
    modifier: Modifier,
    onOpen: (() -> Unit)?,
) {
    val openable = if (image != null && onOpen != null) {
        Modifier.clickable(
            onClickLabel = stringResource(R.string.arc_open_full_cover),
            role = Role.Button,
            onClick = onOpen,
        )
    } else {
        Modifier
    }
    InkShelf2LoadingArtwork(
        model = image,
        contentDescription = stringResource(R.string.arc_cover_of, title),
        modifier = modifier.then(openable),
        contentScale = ContentScale.Crop,
    )
}

@Composable
internal fun ArcFullCoverViewer(image: Any, title: String, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            if (window != null) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        var coverError by remember(image) { mutableStateOf(false) }
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = image,
                contentDescription = stringResource(R.string.arc_cover_of, title),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { coverError = false },
                onError = { coverError = true },
            )
            if (coverError) {
                Text(stringResource(R.string.arc_full_cover_unavailable), color = Color.White)
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding()
                    .padding(8.dp).background(Color.Black.copy(alpha = 0.7f), CircleShape),
            ) {
                Icon(Icons.Outlined.Close, stringResource(R.string.arc_close_full_cover), tint = Color.White)
            }
        }
    }
}
