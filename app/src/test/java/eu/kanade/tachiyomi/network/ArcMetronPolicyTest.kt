package eu.kanade.tachiyomi.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArcMetronPolicyTest {
    private val now = 1_800_000_000_000L
    private fun block(code: Int, vararg headers: Pair<String, String>): Long {
        val map = headers.toMap()
        return ArcMetronPolicy.blockUntil(now, code) { map[it] }
    }

    @Test fun healthyResponseDoesNotPause() {
        assertEquals(0L, block(200, "X-RateLimit-Burst-Remaining" to "15", "X-RateLimit-Sustained-Remaining" to "450"))
    }

    @Test fun reserveBurstHeadroomBefore429() {
        assertEquals(now + 62_000L, block(200, "X-RateLimit-Burst-Remaining" to "2",
            "X-RateLimit-Burst-Reset" to ((now + 60_000L) / 1000).toString()))
    }

    @Test fun longerWindowWins() {
        val reset = now + 6 * ArcMetronPolicy.HOUR
        assertEquals(reset + 2000, block(200, "X-RateLimit-Burst-Remaining" to "0",
            "X-RateLimit-Sustained-Remaining" to "1", "X-RateLimit-Sustained-Reset" to (reset / 1000).toString()))
    }

    @Test fun throttleHonoursRetryAfterAndLongerSafetyPause() {
        assertEquals(now + ArcMetronPolicy.HOUR + 2000, block(429, "Retry-After" to "42"))
        assertEquals(now + 7200_000L + 2000, block(429, "Retry-After" to "7200"))
    }

    @Test fun missingHeadersFailClosed() {
        assertEquals(now + ArcMetronPolicy.DAY + 2000, block(429))
        assertEquals(now + ArcMetronPolicy.DAY + 2000, block(200, "X-RateLimit-Sustained-Remaining" to "0"))
    }

    @Test fun rollingBudgetSurvivesDateBoundaryAndClockRollback() {
        assertEquals(listOf(now - 1000, now, now + 1000), ArcMetronPolicy.recent(
            listOf(now - ArcMetronPolicy.DAY, now - 1000, now, now + 1000), now))
        assertTrue(block(503) > now)
    }
}
