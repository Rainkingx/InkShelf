package eu.kanade.tachiyomi.ui.inkshelf.shell

import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.database.models.Category
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.database.models.MangaCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

internal enum class ArcReadingStatus(val label: String) {
    READING("Reading"),
    ON_HOLD("On Hold"),
    COMPLETED("Completed"),
    AUTOMATIC("Automatic (from progress)"),
}

internal fun arcCategoryReadingStatus(name: String): ArcReadingStatus? =
    when (name.lowercase(Locale.ROOT).replace(Regex("[^a-z]"), "")) {
        "reading", "currentlyreading" -> ArcReadingStatus.READING
        "onhold", "paused" -> ArcReadingStatus.ON_HOLD
        "completed", "finished" -> ArcReadingStatus.COMPLETED
        else -> null
    }

internal fun resolveArcReadingState(
    memberships: Set<ArcReadingStatus>,
    total: Int,
    read: Int,
    partial: Double,
): InkShelf2ReadingState = when {
    ArcReadingStatus.ON_HOLD in memberships -> InkShelf2ReadingState.ON_HOLD
    ArcReadingStatus.COMPLETED in memberships -> InkShelf2ReadingState.COMPLETED
    ArcReadingStatus.READING in memberships -> InkShelf2ReadingState.READING
    total > 0 && read >= total -> InkShelf2ReadingState.COMPLETED
    read > 0 || partial > 0 -> InkShelf2ReadingState.READING
    else -> InkShelf2ReadingState.UNSTARTED
}

/** Keep every ordinary shelf; replace only status memberships. */
internal fun arcReadingStatusMemberships(
    existing: Map<Int, String>,
    selectedStatusCategory: Int?,
): Set<Int> = existing.filterValues { arcCategoryReadingStatus(it) == null }.keys.toSet() +
    listOfNotNull(selectedStatusCategory)

private val arcReadingStatusMutex = Mutex()

internal suspend fun setArcReadingStatus(
    database: DatabaseHelper,
    manga: Manga,
    status: ArcReadingStatus,
): Unit = withContext(Dispatchers.IO) {
    arcReadingStatusMutex.withLock {
        val saved = database.getManga(requireNotNull(manga.id)).executeAsBlocking()
        check(saved?.favorite == true) { "Comic is no longer saved" }
        val allCategories = database.getCategories().executeAsBlocking()
        val memberships = database.getCategoriesForManga(manga).executeAsBlocking()
            .mapNotNull { category -> category.id?.let { it to category.name } }.toMap()
        val targetId = if (status == ArcReadingStatus.AUTOMATIC) {
            null
        } else {
            allCategories.firstOrNull { it.name.equals(status.label, ignoreCase = true) }?.id
                ?: allCategories.firstOrNull { arcCategoryReadingStatus(it.name) == status }?.id
                ?: run {
                    val category = Category.create(status.label).apply {
                        order = (allCategories.maxOfOrNull { it.order } ?: 0) + 1
                    }
                    checkNotNull(database.insertCategory(category).executeAsBlocking().insertedId()).toInt()
                }
        }
        val target = arcReadingStatusMemberships(memberships, targetId)
        if (target != memberships.keys) {
            database.setMangaCategories(
                target.map { id ->
                    MangaCategory().apply {
                        manga_id = requireNotNull(manga.id)
                        category_id = id
                    }
                },
                listOf(manga),
            )
        }
    }
}
