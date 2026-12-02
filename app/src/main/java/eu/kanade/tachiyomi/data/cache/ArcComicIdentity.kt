package eu.kanade.tachiyomi.data.cache

import android.content.Context
import eu.kanade.tachiyomi.network.ArcMetronDiagnostics
import java.util.Locale

/** Provider-specific identity, separate from expiring artwork. Only complete
 * exact-edition searches may create a binding. Never promote partial lists or
 * title-only matches. A conflicting binding is disabled until manually reset.
 */
internal object ArcComicIdentityPolicy {
    fun key(title: String, year: Int?): String? {
        val name = title.lowercase(Locale.ROOT).replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
        return if (name.length >= 3 && year != null && year in 1900..2100) "metron|$name|$year" else null
    }

    fun verifiedId(ids: Set<Int>, complete: Boolean, year: Int?): Int? =
        if (complete && year != null && year in 1900..2100) ids.singleOrNull()?.takeIf { it > 0 } else null

    fun merge(previous: Int, candidate: Int): Int =
        when {
            candidate <= 0 -> previous
            previous == 0 || previous == candidate -> candidate
            else -> -1
        }
}

internal object ArcComicIdentity {
    private const val PREFS = "arc_comic_identity_v1"
    private val lock = Any()
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun get(context: Context, title: String, year: Int?): Int? {
        val key = ArcComicIdentityPolicy.key(title, year) ?: return null
        return synchronized(lock) { prefs(context).getInt(key, 0).takeIf { it > 0 } }
    }

    fun remember(context: Context, title: String, year: Int?, id: Int) {
        val key = ArcComicIdentityPolicy.key(title, year) ?: return
        if (id <= 0) return
        synchronized(lock) {
            val p = prefs(context)
            val previous = p.getInt(key, 0)
            val next = ArcComicIdentityPolicy.merge(previous, id)
            if (next != previous && p.edit().putInt(key, next).commit()) {
                ArcMetronDiagnostics.record(if (next > 0) "Verified identities saved" else "Identity conflicts")
            }
        }
    }

    /** Invalid ID is not retried in the same operation. Other errors preserve the binding. */
    fun invalidate(context: Context, title: String, year: Int?, id: Int) {
        val key = ArcComicIdentityPolicy.key(title, year) ?: return
        synchronized(lock) {
            val p = prefs(context)
            if (p.getInt(key, 0) == id) {
                p.edit().remove(key).commit()
                ArcMetronDiagnostics.record("Invalid identities removed")
            }
        }
    }

    fun count(context: Context): Int = synchronized(lock) {
        prefs(context).all.values.count { it is Int && it > 0 }
    }

    /** User-controlled reset. Does not touch artwork, tokens, or safety limits. */
    fun reset(context: Context) = synchronized(lock) { prefs(context).edit().clear().commit() }
}
