package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import eu.kanade.tachiyomi.data.cache.ArcIssueCoverStore
import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.ui.manga.InkShelfIssueMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Reuse existing source metadata, without new source requests or downloading story pages. */
internal object InkShelf2CachedGuideArtwork {
    suspend fun load(context: Context, issues: List<InkShelf2GuideIssue>): Map<Int, String> = withContext(Dispatchers.IO) {
        if (issues.isEmpty()) return@withContext emptyMap()
        val db: DatabaseHelper = Injekt.get()
        val titles = issues.groupBy { InkShelf2GuideAutoMatch.key(it.series) }
        val local = db.getMangas().executeAsBlocking().filter { manga ->
            manga.id != null && titles[InkShelf2GuideAutoMatch.key(manga.title)].orEmpty()
                .any { InkShelf2GuideAutoMatch.rank(it, manga.title) == 3 }
        }
        val byTitle = local.groupBy { InkShelf2GuideAutoMatch.key(it.title) }
        val chapters = local.mapNotNull { it.id }.distinct().chunked(350)
            .flatMap { db.getChapters(it).executeAsBlocking() }.groupBy { it.manga_id }
        issues.mapNotNull { issue ->
            val matches = byTitle[InkShelf2GuideAutoMatch.key(issue.series)].orEmpty()
                .filter { InkShelf2GuideAutoMatch.rank(issue, it.title) == 3 }
                .sortedByDescending { it.favorite }
                .mapNotNull { manga ->
                    InkShelf2GuideChapterFinder.find(issue, chapters[manga.id].orEmpty())
                        ?.takeUnless { it.grouped }?.chapter?.let { manga to it }
                }
            val url = matches.firstNotNullOfOrNull { (manga, chapter) ->
                ArcIssueCoverStore.coverUrl(context, manga, chapter)
            } ?: matches.firstNotNullOfOrNull { (_, chapter) ->
                InkShelfIssueMetadata.from(chapter).coverUrl
            }
            url?.let { issue.id to it }
        }.toMap()
    }
}
