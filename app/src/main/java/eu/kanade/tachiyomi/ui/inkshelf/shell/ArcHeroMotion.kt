package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** One restrained Home-style hero entrance; never animate ordinary shelves or controls. */
@Composable
internal fun Modifier.arcHeroEntrance(identity: Any? = Unit): Modifier {
    val allowed = android.os.Build.VERSION.SDK_INT < 26 ||
        android.animation.ValueAnimator.areAnimatorsEnabled()
    var played by rememberSaveable(identity) { mutableStateOf(false) }
    val progress = remember(identity, allowed) {
        Animatable(if (allowed && !played) 0f else 1f)
    }
    LaunchedEffect(identity, allowed) {
        if (allowed && !played) {
            // Mark at the start so scrolling away or restoring state does not replay it.
            played = true
            progress.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
        } else {
            played = true
            progress.snapTo(1f)
        }
    }
    return graphicsLayer {
        val remaining = 1f - progress.value
        alpha = 1f - 0.60f * remaining
        translationY = 18.dp.toPx() * remaining
    }
}
