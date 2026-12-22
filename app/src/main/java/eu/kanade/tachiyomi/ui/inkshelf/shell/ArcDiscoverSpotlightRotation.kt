package eu.kanade.tachiyomi.ui.inkshelf.shell

import java.time.LocalDate

internal object ArcDiscoverSpotlightRotation {
    enum class Shelf(val label: String) {
        NEW_THIS_WEEK("New This Week"),
        CRITICALLY_ACCLAIMED("Critically Acclaimed"),
        HIDDEN_GEMS("Hidden Gems"),
    }

    enum class EditorialCategory { CREATOR, CHARACTER, THEME, CURRENT_RUN }
    data class EditorialSlot(val category: EditorialCategory, val cycle: Long)

    /** Calendar-driven, independent of app launches, search, and feed refreshes. */
    fun editorialSlot(date: LocalDate): EditorialSlot {
        val day = date.toEpochDay() - LocalDate.of(2026, 12, 27).toEpochDay()
        val categories = EditorialCategory.entries
        return EditorialSlot(categories[Math.floorMod(day, categories.size.toLong()).toInt()],
            Math.floorDiv(day, categories.size.toLong()))
    }

    fun <T> editorialPick(items: List<T>, cycle: Long): T? =
        if (items.isEmpty()) null else items[Math.floorMod(cycle, items.size.toLong()).toInt()]

    data class Pick(val shelf: Shelf, val key: String, val seen: Set<String>, val nextShelf: Shelf)

    fun isChristmas(date: LocalDate): Boolean = date.monthValue == 12 && date.dayOfMonth <= 26

    /** All eligible titles are used before any repeat, even when a shelf runs out early. */
    fun choose(
        pools: Map<Shelf, List<String>>,
        first: Shelf = Shelf.NEW_THIS_WEEK,
        seen: Set<String> = emptySet(),
        last: String? = null,
    ): Pick? {
        val shelves = Shelf.entries
        val ordered = List(shelves.size) { shelves[(first.ordinal + it) % shelves.size] }
        val all = pools.values.flatten().toSet()
        if (all.isEmpty()) return null

        val history = if (all.any { it !in seen }) seen else emptySet()
        val unused = all - history
        val avoidLast = unused.size > 1
        for (shelf in ordered) {
            val key = pools[shelf].orEmpty().firstOrNull {
                it in unused && (!avoidLast || it != last)
            } ?: continue
            return Pick(shelf, key, history + key, shelves[(shelf.ordinal + 1) % shelves.size])
        }
        return null
    }
}
