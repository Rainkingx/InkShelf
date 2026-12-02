package eu.kanade.tachiyomi.data.cache

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.InputStream
import java.util.UUID

/** User artwork, not a disposable network cache. Source + series + chapter
 * URLs identify the exact issue even when database rows are refreshed. */
internal object ArcIssueCoverStore {
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()

    private fun directory(context: Context, manga: Manga, chapter: Chapter): File {
        val key = listOf(manga.source.toString(), manga.url, chapter.url)
            .joinToString("") { "${it.length}:$it" }
        return File(context.filesDir, "arc_issue_covers/" + DiskUtil.hashKeyForDisk(key))
    }

    @Synchronized
    fun coverUrl(context: Context, manga: Manga, chapter: Chapter): String? =
        directory(context, manga, chapter).listFiles()
            ?.filter { it.isFile && it.name.startsWith("cover-") && it.length() > 0L }
            ?.maxByOrNull { it.lastModified() }
            ?.let { Uri.fromFile(it).toString() }

    @Synchronized
    fun save(context: Context, manga: Manga, chapter: Chapter, input: InputStream) {
        require(manga.id != null && chapter.manga_id == manga.id && chapter.url.isNotBlank()) {
            "A stored issue belonging to this series is required"
        }
        val dir = directory(context, manga, chapter)
        check(dir.isDirectory || dir.mkdirs()) { "Unable to create issue artwork directory" }
        val id = UUID.randomUUID().toString()
        val temporary = File(dir, ".writing-$id")
        val target = File(dir, "cover-$id")
        try {
            temporary.outputStream().use { output ->
                // Guard against unbounded page streams while retaining original artwork.
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    check(total <= 64L * 1024 * 1024) { "Issue artwork is too large" }
                    output.write(buffer, 0, count)
                }
                check(total > 0) { "Empty issue artwork" }
                output.fd.sync()
            }
            check(temporary.renameTo(target)) { "Unable to save issue artwork" }
            // A new file name also invalidates Coil's cached image on replacement.
            dir.listFiles()?.filter { it != target && it.name.startsWith("cover-") }
                ?.forEach { it.delete() }
            changes.value += 1
        } finally {
            temporary.delete()
        }
    }
}
