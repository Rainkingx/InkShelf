package eu.kanade.tachiyomi.ui.inkshelf.shell

/** Bounded LIFO history for contextual navigation; root selection clears it. */
internal class ArcNavigationHistory<T>(private val limit: Int = 20) {
    private val entries = ArrayDeque<T>()

    init { require(limit > 0) }

    fun push(entry: T) {
        if (entries.size == limit) entries.removeFirst()
        entries.addLast(entry)
    }

    fun pop(): T? = if (entries.isEmpty()) null else entries.removeLast()

    fun clear() = entries.clear()
}
