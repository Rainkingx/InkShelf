package eu.kanade.tachiyomi.data.cache

import org.junit.Assert.*
import org.junit.Test

class ArcComicIdentityPolicyTest {
    @Test fun differentYearsNeverShareIdentity() {
        assertNotEquals(ArcComicIdentityPolicy.key("Superman", 2024), ArcComicIdentityPolicy.key("Superman", 2025))
        assertNull(ArcComicIdentityPolicy.key("Superman", null))
        assertEquals(ArcComicIdentityPolicy.key("X-Men", 1991), ArcComicIdentityPolicy.key("x men", 1991))
    }
    @Test fun onlyCompleteUniqueEditionsArePersisted() {
        assertEquals(42, ArcComicIdentityPolicy.verifiedId(setOf(42), true, 2024))
        assertNull(ArcComicIdentityPolicy.verifiedId(setOf(42, 43), true, 2024))
        assertNull(ArcComicIdentityPolicy.verifiedId(setOf(42), false, 2024))
        assertNull(ArcComicIdentityPolicy.verifiedId(setOf(42), true, null))
    }
    @Test fun conflictsDoNotSilentlyReplaceBindings() {
        assertEquals(42, ArcComicIdentityPolicy.merge(0, 42))
        assertEquals(42, ArcComicIdentityPolicy.merge(42, 42))
        assertEquals(-1, ArcComicIdentityPolicy.merge(42, 43))
        assertEquals(-1, ArcComicIdentityPolicy.merge(-1, 42))
    }
}
