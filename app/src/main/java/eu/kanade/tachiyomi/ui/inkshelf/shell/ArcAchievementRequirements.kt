package eu.kanade.tachiyomi.ui.inkshelf.shell

/** Versioned, exact reading recipe for the first collectible cover. */
internal object ArcAchievementRequirements {
    const val HULK_SLUG = "world-war-hulk"
    const val HULK_COUNT = 7
    private val hulkIds = setOf(1, 2, 3, 20, 28, 33, 36)
    private val required by lazy {
        InkShelf2AdditionalEventOrders.events.single { it.slug == HULK_SLUG }.entries
            .map { it.issue }.filter { it.id in hulkIds }.associateBy { it.id }
    }

    fun essentialFinished(order: List<InkShelf2GuideIssue>, readIds: Set<String>): Boolean {
        val essential = order.filter { it.isEssential }
        return essential.isNotEmpty() && essential.all { !it.sourceUnavailable && it.id.toString() in readIds }
    }

    fun hulkFinished(order: List<InkShelf2GuideIssue>, readIds: Set<String>): Boolean {
        if (required.size != HULK_COUNT) return false
        val actual = order.groupBy { it.id }
        return required.all { (id, expected) ->
            val issue = actual[id]?.singleOrNull()
            id.toString() in readIds && issue != null && !issue.sourceUnavailable && issue.isEssential &&
                issue.series == expected.series && issue.number == expected.number &&
                issue.yearBegan == expected.yearBegan && issue.batcaveSeriesPath == expected.batcaveSeriesPath &&
                issue.explicitSource == null
        }
    }
}
