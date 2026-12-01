package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.ui.Modifier

/** Static heroes: no entrance motion or fade. Keep call sites for easy A/B testing. */
@Suppress("UNUSED_PARAMETER")
internal fun Modifier.arcHeroEntrance(identity: Any? = Unit): Modifier = this
