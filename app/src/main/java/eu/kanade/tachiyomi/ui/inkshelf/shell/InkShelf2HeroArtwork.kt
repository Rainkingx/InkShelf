package eu.kanade.tachiyomi.ui.inkshelf.shell


import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.ui.manga.InkShelfMetronCovers
import eu.kanade.tachiyomi.data.database.models.Manga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Improved art for Discover's five featured comic cards, without changing the
 * source manga or reader. Metron covers are used only for an exact title match,
 * including the start year when available. Source thumbnails always remain the
 * immediate fallback if metadata is missing or the network fails.
 */
internal object InkShelf2HeroArtwork {
    private const val PREFS = "inkshelf2_hero_art_v1"

    private val yearTag = Regex(
        """\s*[\(\[]((?:19|20)\d{2})(?:\s*[-–—]\s*(?:(?:19|20)\d{2}|ongoing|present)?)?\s*[\)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val volumeTag = Regex("""\s+Vol(?:ume)?\.?\s*\d+\s*$""", RegexOption.IGNORE_CASE)

    private fun titleWithoutYear(value: String) =
        value.replace(yearTag, " ").replace(volumeTag, "").trim()

    private fun normalized(value: String) = value.lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()

    private fun publicationYear(value: String): Int? =
        yearTag.find(value)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun validMetronImage(url: String): Boolean {
        if (url.length > 2_048) return false
        return runCatching {
            val parsed = Uri.parse(url)
            parsed.scheme.equals("https", ignoreCase = true) &&
                parsed.host in setOf("static.metron.cloud", "metron.cloud") &&
                !parsed.authority.orEmpty().contains("@")
        }.getOrDefault(false)
    }

    /**
     * Cache-only editorial artwork lookup. Never requests the metadata API.
     */
    suspend fun findCover(context: Context, manga: Manga): String? =
        findCover(context, manga.title)

    /** Editorial series do not need a synthetic database Manga just to load an issue cover. */
    suspend fun findCover(context: Context, seriesTitle: String): String? = withContext(Dispatchers.IO) {
        val name = titleWithoutYear(seriesTitle)
        if (name.length < 3) return@withContext null
        val startYear = publicationYear(seriesTitle)
        if (startYear != null) InkShelfMetronCovers.cachedExactCover(context, name, startYear, 1)?.let { return@withContext it }
        val key = normalized(name) + "|" + (startYear?.toString() ?: "?")
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val cached = prefs.getString(key + ":image", null)?.takeIf(::validMetronImage)
        if (prefs.getLong(key + ":expires", 0L) > now) return@withContext cached
        // Editorial shelves must not trigger Metron API lookups. Source and bundled art remain fallback.
        null
    }
}
