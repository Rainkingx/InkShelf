package eu.kanade.tachiyomi.ui.reader.settings

/** Resolve the user's global mode without silently letting legacy source guesses override it. */
internal object ArcReadingModePolicy {
    fun preferred(mode: Int): Int =
        mode.takeIf { it in ReadingModeType.LEFT_TO_RIGHT.flagValue..ReadingModeType.CONTINUOUS_VERTICAL.flagValue }
            ?: ReadingModeType.LEFT_TO_RIGHT.flagValue

    fun effective(global: Int, perComic: Boolean, stored: Int?): Int =
        if (perComic && stored != null && stored in ReadingModeType.LEFT_TO_RIGHT.flagValue..ReadingModeType.CONTINUOUS_VERTICAL.flagValue)
            stored else preferred(global)
}
