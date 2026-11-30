package eu.kanade.tachiyomi.ui.inkshelf.shell

/** Counts describe the known issue list, not an entire ongoing publication. */
internal fun arcOfflineLabel(saved: Int, total: Int, local: Boolean = false): String = when {
    local -> "Available offline · Local comic"
    saved <= 0 -> "Not downloaded"
    total > 0 -> "$saved of $total known issues downloaded"
    else -> "$saved issues downloaded"
}
