package eu.kanade.tachiyomi.ui.inkshelf.shell

import java.util.Locale

/** Bounds transient and cached genre metadata without altering a comic's saved tags. */
internal object InkShelf2CurationTags {
    private const val MAX_INPUT_CHARS = 4096
    private const val MAX_TAGS = 32
    private const val MAX_TAG_CHARS = 96

    fun combine(current: String?, original: String?): String {
        val tags = linkedMapOf<String, String>()
        for (raw in listOfNotNull(current, original)) {
            val end = when {
                raw.length <= MAX_INPUT_CHARS -> raw.length
                raw[MAX_INPUT_CHARS] == ',' -> MAX_INPUT_CHARS
                else -> raw.lastIndexOf(',', MAX_INPUT_CHARS - 1).coerceAtLeast(0)
            }
            // Both input scans are bounded before splitting, even for old bloated metadata.
            for (segment in raw.substring(0, end).split(',')) {
                val tag = segment.trim()
                if (tag.isEmpty() || tag.length > MAX_TAG_CHARS) continue
                tags.putIfAbsent(tag.lowercase(Locale.ROOT), tag)
                if (tags.size == MAX_TAGS) return tags.values.joinToString(", ")
            }
        }
        return tags.values.joinToString(", ")
    }
}
