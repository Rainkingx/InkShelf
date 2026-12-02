package eu.kanade.tachiyomi.data.cache

import android.content.Context
import android.net.Uri
import coil.imageLoader
import eu.kanade.tachiyomi.network.ArcMetronDiagnostics
import eu.kanade.tachiyomi.util.storage.DiskUtil
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * A bounded, disposable priority cache for already-loaded issue artwork in
 * saved series. No HTTP client, prefetch, metadata lookup or image decoding.
 * Copies only successful Coil disk entries, never changes their original age.
 * Manual artwork and downloaded comics are deliberately separate.
 */
internal object ArcLibraryIssueArtwork {
    private const val BUDGET = 64L * 1024 * 1024
    private const val MAX_IMAGE = 4L * 1024 * 1024
    private val ttl = TimeUnit.DAYS.toMillis(7)
    private val lock = Any()
    private fun directory(context: Context) = File(context.applicationContext.cacheDir, "arc_library_issue_art_v1")
    private fun target(context: Context, url: String) = File(directory(context), DiskUtil.hashKeyForDisk(url))
    private fun validUrl(url: String): Boolean = url.toHttpUrlOrNull()?.let {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty()
    } == true

    private fun valid(file: File, now: Long): Boolean =
        file.isFile && file.length() in 1L..MAX_IMAGE &&
            now - file.lastModified() in 0L until ttl

    fun cached(context: Context, url: String): String? = synchronized(lock) {
        if (!validUrl(url)) return@synchronized null
        val file = target(context, url)
        if (!valid(file, System.currentTimeMillis())) {
            if (file.isFile) file.delete()
            return@synchronized null
        }
        ArcMetronDiagnostics.record("Library issue image cache hits")
        Uri.fromFile(file).toString()
    }

    fun forget(context: Context, url: String) {
        if (validUrl(url)) synchronized(lock) { target(context, url).delete() }
    }

    fun promote(context: Context, url: String, diskKey: String?) {
        if (diskKey.isNullOrBlank() || !validUrl(url)) return
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val file = target(context, url)
            if (valid(file, now)) return
            val dir = directory(context)
            if (!dir.isDirectory && !dir.mkdirs()) return
            val disk = context.applicationContext.imageLoader.diskCache ?: return
            val snapshot = disk[diskKey] ?: return
            try {
                val original = File(snapshot.data.toString())
                if (!valid(original, now)) return
                val timestamp = original.lastModified()
                val temporary = File(dir, ".writing")
                try {
                    original.copyTo(temporary, overwrite = true)
                    if (temporary.length() !in 1L..MAX_IMAGE) return
                    // Do not refresh the original age just by copying or viewing.
                    if (!temporary.setLastModified(timestamp)) return
                    if (file.exists() && !file.delete()) return
                    if (temporary.renameTo(file)) {
                        ArcMetronDiagnostics.record("Library issue images retained")
                        trim(context, now)
                    }
                } finally { temporary.delete() }
            } finally { snapshot.close() }
        }
    }

    private fun trim(context: Context, now: Long) {
        val files = directory(context).listFiles().orEmpty().filter { it.isFile }
        files.filterNot { valid(it, now) }.forEach { it.delete() }
        val retained = files.filter { valid(it, now) }.sortedBy { it.lastModified() }
        var size = retained.sumOf { it.length() }
        for (file in retained) {
            if (size <= BUDGET) break
            val length = file.length()
            if (file.delete()) size -= length
        }
    }

    fun bytes(context: Context): Long = synchronized(lock) {
        trim(context, System.currentTimeMillis())
        directory(context).listFiles().orEmpty().filter { it.isFile }.sumOf { it.length() }
    }
}
