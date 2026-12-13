package eu.kanade.tachiyomi.ui.inkshelf.shell

import java.time.LocalDate

/** Publication years come from the existing verified event artwork catalogue.
 * Same-publisher suggestions are nearby releases, not claimed story sequels.
 */
internal object InkShelf2EventTimeline {
    fun ordered(guides: List<InkShelf2Guide>): List<InkShelf2Guide> =
        guides.sortedWith(compareBy<InkShelf2Guide> {
            InkShelf2GuidesData.publicationYear(it) ?: Int.MAX_VALUE
        }.thenBy { it.publisher }.thenBy { it.name })

    private const val MODERN_START_YEAR = 2015

    /** A daily rotation through verified events. Selection only uses the local catalogue. */
    fun spotlight(guides: List<InkShelf2Guide>, date: LocalDate = LocalDate.now()): List<InkShelf2Guide> {
        val editorial = guides.filter { it.type != "CUSTOM" && !it.batcaveSlug.isNullOrBlank() }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<InkShelf2Guide> {
                InkShelf2GuidesData.publicationYear(it) ?: 0
            }.thenBy { it.name }.thenBy { it.id })
        val day = date.toEpochDay()
        fun pick(pool: List<InkShelf2Guide>): InkShelf2Guide? =
            if (pool.isEmpty()) null else pool[Math.floorMod(day, pool.size.toLong()).toInt()]

        val classic = pick(editorial.filter {
            (InkShelf2GuidesData.publicationYear(it) ?: Int.MAX_VALUE) < MODERN_START_YEAR
        })
        fun publisherPick(publisher: String): InkShelf2Guide? {
            val pool = editorial.filter { it.id != classic?.id && it.publisher.equals(publisher, true) }
            val modern = pool.filter {
                (InkShelf2GuidesData.publicationYear(it) ?: 0) >= MODERN_START_YEAR
            }
            return pick(modern.ifEmpty { pool })
        }

        return listOfNotNull(publisherPick("Marvel"), publisherPick("DC"), classic)
    }

    fun related(current: InkShelf2Guide, guides: List<InkShelf2Guide>): List<InkShelf2Guide> {
        val year = InkShelf2GuidesData.publicationYear(current)
        return guides.filter { it.id != current.id && it.publisher.equals(current.publisher, true) }
            .sortedWith(compareBy<InkShelf2Guide> { guide ->
                val otherYear = InkShelf2GuidesData.publicationYear(guide)
                if (year == null || otherYear == null) Int.MAX_VALUE else kotlin.math.abs(otherYear - year)
            }.thenBy { InkShelf2GuidesData.publicationYear(it) ?: Int.MAX_VALUE }.thenBy { it.name })
            .take(4)
    }
}
