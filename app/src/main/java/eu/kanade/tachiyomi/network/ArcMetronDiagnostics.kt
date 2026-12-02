package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.BuildConfig

/** Dev-only, process-local counters. No URLs, titles, tokens, payloads or telemetry. */
internal object ArcMetronDiagnostics {
    private val lock = Any()
    private val counts = linkedMapOf<String, Long>()
    private var started = System.currentTimeMillis()

    fun record(label: String) {
        if (!BuildConfig.DEBUG) return
        synchronized(lock) { counts[label] = (counts[label] ?: 0L) + 1L }
    }

    fun apiAttempt(feature: String) {
        if (!BuildConfig.DEBUG) return
        record("Metron API attempts")
        record("API feature: " + feature)
    }

    fun imageResponse(host: String) {
        if (!BuildConfig.DEBUG) return
        synchronized(lock) {
            val total = "HTTP image responses"
            counts[total] = (counts[total] ?: 0L) + 1L
            val domain = "Image host: " + host.lowercase(java.util.Locale.ROOT)
            val label = if (domain in counts || counts.keys.count { it.startsWith("Image host: ") } < 30)
                domain else "Image host: other"
            counts[label] = (counts[label] ?: 0L) + 1L
        }
    }

    fun snapshot(): Pair<Long, Map<String, Long>> = synchronized(lock) { started to counts.toMap() }

    // Only diagnostics reset. Never touch the persisted safety budget or cooldown.
    fun reset() = synchronized(lock) {
        counts.clear()
        started = System.currentTimeMillis()
    }
}
