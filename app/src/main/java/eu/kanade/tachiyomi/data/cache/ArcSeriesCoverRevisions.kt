package eu.kanade.tachiyomi.data.cache

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** In-process versions for recently edited series covers; the files remain the source of truth. */
internal class ArcSeriesCoverRevisions(private val capacity: Int = 64) {
    init {
        require(capacity > 0)
    }

    private val changes = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val revisions = changes.asStateFlow()

    fun current(seriesId: Long?): Long = seriesId?.let { changes.value[it] } ?: 0L

    fun markChanged(seriesId: Long?) {
        if (seriesId == null) return
        changes.update { previous ->
            val next = (previous.values.maxOrNull() ?: 0L) + 1L
            val recent = (previous - seriesId + (seriesId to next))
            if (recent.size <= capacity) recent
            else recent - recent.keys.first()
        }
    }

    companion object {
        val shared = ArcSeriesCoverRevisions()
    }
}
