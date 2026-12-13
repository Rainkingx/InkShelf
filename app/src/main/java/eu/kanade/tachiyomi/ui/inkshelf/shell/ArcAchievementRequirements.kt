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

    /** Only an unchanged, validated complete order can count. Actual issue read ticks are required. */
    fun completeFinished(
        canonical: List<InkShelf2GuideIssue>, order: List<InkShelf2GuideIssue>, actualReadIds: Set<String>,
    ): Boolean = canonical == order && canonical.map { it.id }.distinct().size == canonical.size &&
        canonical.any { it.isEssential } && canonical.any { !it.isEssential } &&
        canonical.all { !it.sourceUnavailable && it.explicitSource == null && it.id.toString() in actualReadIds }

    fun readingGoals(finished: Set<ArcSeriesAchievement>): Set<ArcCollectibleCover> {
        val verified = finished.filter { it.miniPublisher != null && it.numbers.size in 1..6 }
        val publishers = verified.mapNotNull { it.miniPublisher }.toSet()
        return buildSet {
            if (verified.size >= 3) add(ArcCollectibleCover.SHORT_BOX)
            if (publishers.size >= 3) add(ArcCollectibleCover.ACROSS)
        }
    }

    fun vaultFinished(armed: Boolean, stillOnHold: Boolean, alreadyComplete: Boolean, nowComplete: Boolean): Boolean =
        armed && !stillOnHold && !alreadyComplete && nowComplete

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
