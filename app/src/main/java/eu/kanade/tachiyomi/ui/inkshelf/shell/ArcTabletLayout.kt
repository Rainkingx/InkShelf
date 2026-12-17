package eu.kanade.tachiyomi.ui.inkshelf.shell

/** Adapt the Compose shell to tablet windows without changing landscape phones. */
internal object ArcTabletLayout {
    private const val TABLET_MIN_DP = 600
    private const val WIDE_HOME_DP = 840
    private const val LIBRARY_SIDE_PADDING_DP = 14
    private const val LIBRARY_GAP_DP = 9
    private const val COVER_MIN_WIDTH_DP = 136

    fun useCompactHero(widthDp: Int, heightDp: Int, smallestWidthDp: Int): Boolean =
        smallestWidthDp >= TABLET_MIN_DP && widthDp >= WIDE_HOME_DP && widthDp > heightDp

    fun libraryColumns(widthDp: Int, smallestWidthDp: Int): Int {
        if (smallestWidthDp < TABLET_MIN_DP || widthDp < TABLET_MIN_DP) return 3
        val available = widthDp - 2 * LIBRARY_SIDE_PADDING_DP
        return ((available + LIBRARY_GAP_DP) / (COVER_MIN_WIDTH_DP + LIBRARY_GAP_DP)).coerceIn(3, 10)
    }
}
