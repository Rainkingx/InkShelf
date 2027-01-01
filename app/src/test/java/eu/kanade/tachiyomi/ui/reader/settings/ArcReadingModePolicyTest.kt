package eu.kanade.tachiyomi.ui.reader.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ArcReadingModePolicyTest {
    private val ltr = ReadingModeType.LEFT_TO_RIGHT.flagValue
    private val rtl = ReadingModeType.RIGHT_TO_LEFT.flagValue
    private val webtoon = ReadingModeType.WEBTOON.flagValue

    @Test
    fun globalModeWinsAcrossAllComicsAndLegacyFlags() {
        for (saved in listOf(null, -1, 0, ltr, rtl, webtoon, 7)) {
            assertEquals(ltr, ArcReadingModePolicy.effective(ltr, perComic = false, stored = saved))
            assertEquals(rtl, ArcReadingModePolicy.effective(rtl, perComic = false, stored = saved))
            assertEquals(webtoon, ArcReadingModePolicy.effective(webtoon, perComic = false, stored = saved))
        }
    }

    @Test
    fun explicitPerComicModeRespectsStoredChoiceButDefaultsSafely() {
        assertEquals(rtl, ArcReadingModePolicy.effective(ltr, perComic = true, stored = rtl))
        assertEquals(webtoon, ArcReadingModePolicy.effective(ltr, perComic = true, stored = webtoon))
        assertEquals(ltr, ArcReadingModePolicy.effective(ltr, perComic = true, stored = 0))
        assertEquals(ltr, ArcReadingModePolicy.effective(ltr, perComic = true, stored = 7))
    }

    @Test
    fun invalidGlobalModeFallsBackToWesternReadingDirection() {
        assertEquals(ltr, ArcReadingModePolicy.preferred(0))
        assertEquals(ltr, ArcReadingModePolicy.preferred(-1))
        assertEquals(ltr, ArcReadingModePolicy.preferred(7))
    }
}
