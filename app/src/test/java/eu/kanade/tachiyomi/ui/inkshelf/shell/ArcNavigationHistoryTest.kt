package eu.kanade.tachiyomi.ui.inkshelf.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArcNavigationHistoryTest {
    @Test fun contextualBackRestoresMostRecentRoute() {
        val history = ArcNavigationHistory<String>()
        history.push("home/characters/wolverine")
        history.push("discover/wolverine")
        assertEquals("discover/wolverine", history.pop())
        assertEquals("home/characters/wolverine", history.pop())
        assertNull(history.pop())
    }

    @Test fun rootSelectionDiscardsNestedHistory() {
        val history = ArcNavigationHistory<String>()
        history.push("home")
        history.push("library")
        history.clear()
        assertNull(history.pop())
    }

    @Test fun historyIsBounded() {
        val history = ArcNavigationHistory<String>(2)
        history.push("old")
        history.push("middle")
        history.push("new")
        assertEquals("new", history.pop())
        assertEquals("middle", history.pop())
        assertNull(history.pop())
    }
}
