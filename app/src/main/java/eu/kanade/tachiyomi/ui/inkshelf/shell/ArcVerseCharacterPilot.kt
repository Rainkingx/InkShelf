package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import org.json.JSONObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Dev-only manual pilot. No background searches or provider-ID crossover. */
internal object ArcVerseCharacterPilot {
    data class Identity(val id: Int, val image: String?)
    data class Keys(val picks: List<ArcCharacters.PopularPick>, val covers: Map<String, String>, val message: String)

    private fun JSONObject.text(key: String): String =
        opt(key).let { if (it is String) it.trim() else "" }

    private fun image(value: String): String? =
        value.toHttpUrlOrNull()?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }?.toString()

    private fun rows(body: JSONObject?): List<JSONObject> {
        val array = body?.optJSONArray("data") ?: return emptyList()
        return (0 until minOf(array.length(), 30)).mapNotNull { array.optJSONObject(it) }
    }

    suspend fun identity(context: Context): Pair<Identity?, String> {
        val reply = InkShelf2VerseDbApi.get(context, "characters?q=Wolverine&limit=20", waitForGap = true)
        if (reply.body == null) return null to reply.message
        val match = rows(reply.body).filter {
            it.text("name").equals("Wolverine", true) &&
                it.text("real_name").equals("James Howlett", true) &&
                it.text("publisher_name").lowercase() in setOf("marvel", "marvel comics") &&
                it.optInt("id") > 0
        }.singleOrNull() ?: return null to (reply.message + " · No unique Logan identity.")
        val artwork = match.optJSONObject("images")?.text("profile_md").orEmpty()
        return Identity(match.optInt("id"), image(artwork) ?: image(match.text("image_url"))) to
            "Logan verified. Tap Load VerseDB key issues when ready."
    }

    suspend fun keyIssues(context: Context, id: Int): Keys {
        val reply = InkShelf2VerseDbApi.get(context,
            "issues?character_ids=" + id + "&key_issues_only=true&medium=comic&languages=en&include=series&hide_unreleased=true&limit=20", waitForGap = true)
        if (reply.body == null) return Keys(emptyList(), emptyMap(), reply.message)
        val picks = mutableListOf<ArcCharacters.PopularPick>()
        val covers = mutableMapOf<String, String>()
        val seen = mutableSetOf<String>()
        for (item in rows(reply.body)) {
            if (item.optBoolean("is_reprint") || item.optBoolean("is_unreleased")) continue
            val series = item.optJSONObject("series") ?: continue
            if (series.text("publisher_name").lowercase() !in setOf("marvel", "marvel comics")) continue
            val title = series.text("name")
            val year = series.optInt("start_year")
            val number = item.text("issue_number")
            val issueId = item.optInt("id")
            if (title.isBlank() || year !in 1900..2100 || number.isBlank() || issueId <= 0) continue
            if (!seen.add(title.lowercase() + "|" + year + "|" + number)) continue
            val key = "verse-" + issueId
            picks.add(ArcCharacters.PopularPick(key, title, title, year, number))
            val cover = item.optJSONObject("images")?.text("cover_sm").orEmpty()
            (image(cover) ?: image(item.text("cover_url")))?.let { url ->
                covers[key] = url
                number.toIntOrNull()?.let { ArcVerseCovers.remember(context, title, year, it, url) }
            }
            if (picks.size >= 10) break
        }
        return Keys(picks, covers, reply.message + " · " + picks.size + " eligible original Marvel issues.")
    }
}
