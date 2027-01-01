package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.runtime.collectAsState
import eu.kanade.tachiyomi.network.ArcMetronGate
import eu.kanade.tachiyomi.data.cache.ArcSharedArtwork
import eu.kanade.tachiyomi.data.cache.ArcIssueCoverStore
import eu.kanade.tachiyomi.network.ArcMetronException

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.preference.InkShelfDataSaver
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.manga.InkShelfMetronCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Character catalogue pilot. Verify popular picks before display; never add favourites. */
internal object ArcCharacters {
    const val NAME = "Wolverine"
    const val BIO = "James Howlett, better known as Logan, is a mutant with a powerful healing ability and heightened senses. The Weapon X programme bonded adamantium to his skeleton. He became a longtime member of the X-Men."
    const val FIRST = "The Incredible Hulk #180 (cameo), #181 (full appearance), 1974"
    const val CREDIT = "Len Wein, John Romita Sr. and Herb Trimpe"
    const val REFERENCE = "Marvel · The History of Wolverine"
    data class Profile(val id: Int, val image: String?, val bio: String, val aliases: String, val creators: String)
    data class Appearance(val id: Int, val series: String, val year: Int, val number: String, val image: String?)
    data class PopularPick(
        val id: String, val label: String, val series: String, val year: Int, val number: String,
        val aliases: List<String> = emptyList(), val featuringPath: String? = null,
        val featureSeries: Boolean = false,
    )
    data class VerifiedPick(val pick: PopularPick, val resolved: InkShelf2GuideAutoReader.Resolved, val cover: String?)
    private val wolverinePicks = listOf(
        PopularPick("solo82", "Wolverine", "Wolverine", 1982, "1", featureSeries = true),
        PopularPick("solo88", "Wolverine", "Wolverine", 1988, "1"),
        PopularPick("weaponx", "Weapon X", "Marvel Comics Presents", 1988, "72"),
        PopularPick("xmen91", "X-Men", "X-Men", 1991, "1"),
        PopularPick("origin", "Wolverine: The Origin", "Wolverine: The Origin", 2001, "1", listOf("Origin", "Wolverine: Origin", "Origin: The True Story of Wolverine"), featuringPath = "/31653-wolverine-the-origin-2001-2002.html", featureSeries = true),
        PopularPick("oldman", "Old Man Logan", "Old Man Logan", 2016, "1", featureSeries = true),
        PopularPick("solo20", "Wolverine", "Wolverine", 2020, "1"),
        PopularPick("uncanny", "Days of Future Past", "Uncanny X-Men", 1963, "141", listOf("The Uncanny X-Men", "X-Men")),
        PopularPick("death", "Death of Wolverine", "Death of Wolverine", 2014, "1"),
        PopularPick("astonishing", "Astonishing X-Men", "Astonishing X-Men", 2004, "1"),
        PopularPick("uncannyforce", "Uncanny X-Force", "Uncanny X-Force", 2010, "1"),
        PopularPick("school", "Wolverine and the X-Men", "Wolverine and the X-Men", 2011, "1", listOf("Wolverine & the X-Men")),
        PopularPick("return", "Return of Wolverine", "Return of Wolverine", 2018, "1"),
        PopularPick("solo03", "Wolverine", "Wolverine", 2003, "1"),
        PopularPick("xforce", "X-Force", "X-Force", 2008, "1"),
        PopularPick("solo24", "Wolverine", "Wolverine", 2024, "1"),
        PopularPick("solo10", "Wolverine", "Wolverine", 2010, "1"),
        PopularPick("blackwhite", "Wolverine: Black, White & Blood", "Wolverine: Black, White & Blood", 2020, "1"),
        PopularPick("originii", "Origin II", "Origin II", 2013, "1", listOf("Wolverine: Origin II")),
        PopularPick("solo14", "Wolverine", "Wolverine", 2014, "1"),
    )

    private val doomPicks = listOf(
        PopularPick("doomsolo", "Doctor Doom", "Doctor Doom", 2019, "1", featureSeries = true),
        PopularPick("books", "Books of Doom", "Books of Doom", 2005, "1", featureSeries = true),
        PopularPick("oneworld", "One World Under Doom", "One World Under Doom", 2025, "1", featureSeries = true),
        PopularPick("secret15", "Secret Wars", "Secret Wars", 2015, "1"),
        PopularPick("infamous", "Infamous Iron Man", "Infamous Iron Man", 2016, "1"),
        PopularPick("doomwar", "Doomwar", "Doomwar", 2010, "1"),
        PopularPick("secret84", "Secret Wars", "Marvel Super Heroes Secret Wars", 1984, "1", listOf("Secret Wars", "Marvel Super-Heroes Secret Wars")),
        PopularPick("ff67", "The Power of Doom", "Fantastic Four", 1961, "57"),
        PopularPick("ff500", "Unthinkable", "Fantastic Four", 1998, "67"),
        PopularPick("doom24", "Doom", "Doom", 2024, "1"),
        PopularPick("doomquest", "Doomquest", "Doomquest", 2026, "1"),
        PopularPick("ironman", "Doomquest", "Iron Man", 1968, "149"),
        PopularPick("ffannual", "Doctor Doom's Origin", "Fantastic Four Annual", 1963, "2"),
        PopularPick("ff22", "Fantastic Four", "Fantastic Four", 2022, "7"),
    )
    private val batmanPicks = listOf(
        PopularPick("yearone", "Batman: Year One", "Batman", 1940, "404"),
        PopularPick("longhalloween", "The Long Halloween", "Batman: The Long Halloween", 1996, "1", featuringPath = "/9219-batman-the-long-halloween.html"),
        PopularPick("darkvictory", "Dark Victory", "Batman: Dark Victory", 1999, "1", featuringPath = "/9060-batman-dark-victory-1999.html"),
        PopularPick("hush", "Hush", "Batman", 1940, "608"),
        PopularPick("court", "Court of Owls", "Batman", 2011, "1"),
        PopularPick("darkknight", "The Dark Knight Returns", "Batman: The Dark Knight Returns", 1986, "1", listOf("Batman: The Dark Knight")),
        PopularPick("absolute", "Absolute Batman", "Absolute Batman", 2024, "1", featuringPath = "/33051-absolute-batman-2024.html"),
        PopularPick("batman16", "Batman", "Batman", 2016, "1"),
        PopularPick("detective16", "Detective Comics", "Detective Comics", 2016, "934"),
        PopularPick("knightfall", "Knightfall", "Batman", 1940, "492"),
        PopularPick("ego", "Batman: Ego", "Batman: Ego", 2000, "1"),
        PopularPick("whiteknight", "White Knight", "Batman: White Knight", 2017, "1"),
        PopularPick("lastknight", "Last Knight on Earth", "Batman: Last Knight on Earth", 2019, "1"),
        PopularPick("blackmirror", "The Black Mirror", "Detective Comics", 1937, "871"),
        PopularPick("gothambygaslight", "Gotham by Gaslight", "Batman: Gotham by Gaslight", 1989, "1"),
        PopularPick("universe", "Batman: Universe", "Batman: Universe", 2019, "1"),
    )
    data class Character(
        val id: String, val name: String, val query: String, val exactNames: Set<String>,
        val bio: String, val first: String, val credit: String, val aliases: String,
        val reference: String, val popular: List<PopularPick>, val publisher: String = "Marvel",
    )
    val characters = listOf(
        Character("wolverine", NAME, "Wolverine", setOf("Wolverine"), BIO, FIRST, CREDIT,
            "James Howlett · Logan", REFERENCE, wolverinePicks),
        Character("doom", "Doctor Doom", "Doom", setOf("Doctor Doom", "Dr. Doom", "Doctor Doom (Victor von Doom)", "Doctor Doom (Victor Von Doom)"),
            "Victor von Doom rules Latveria. A brilliant scientist and skilled sorcerer, he wears powerful armour and pursues his own vision of order, often clashing with Reed Richards and the Fantastic Four.",
            "Fantastic Four #5 (1962)", "Stan Lee and Jack Kirby", "Victor von Doom",
            "Marvel · Fantastic Four's First Major Villains", doomPicks),
        Character("batman", "Batman", "Batman", setOf("Batman", "Batman (Bruce Wayne)"),
            "Bruce Wayne fights crime in Gotham City as Batman. A skilled detective and martial artist, he relies on training, technology and determination rather than superpowers.",
            "Detective Comics #27 (1939)", "Bob Kane and Bill Finger", "Bruce Wayne",
            "DC · Batman", batmanPicks, publisher = "DC"),
    ) + arcAdditionalCharacters()

    fun dailyCharacters(day: Long = System.currentTimeMillis() / 86_400_000L): List<Character> =
        listOf("Marvel", "DC", "Indie").mapNotNull { publisher ->
            val group = characters.filter { it.publisher == publisher }
            if (group.isEmpty()) null else group[Math.floorMod(day, group.size.toLong()).toInt()]
        }

    // Exact, public publisher-hosted portrait fallback, used when the manifest has no portrait.
    fun curatedPortrait(id: String): String? = when (id) {
        "batman" -> "https://static.dc.com/dc/files/default_images/Char_Thumb_Batman_20190116_5c3fc4b40fae42.85141247.jpg?w=640"
        "superman" -> "https://static.dc.com/dc/files/default_images/Char_Thumb_Superman_5c3fc2758f6984.90100206.jpg?w=640"
        "wonderwoman" -> "https://static.dc.com/dc/files/default_images/Char_Thumb_WonderWoman_20190116_5c3fc6aa51d064.76155401.jpg?w=640"
        "aquaman" -> "https://static.dc.com/dc/files/default_images/Char_Thumb_Aquaman_5c411a95e70ff5.50429372.jpg?w=640"
        else -> null
    }

    private val artworkRequests = kotlinx.coroutines.sync.Semaphore(2)

    suspend fun cardProfile(context: Context, character: Character): Profile? {
        artworkRequests.acquire()
        try {
            return profile(context, character, allowNetwork = false)
        } finally { artworkRequests.release() }
    }

    /** Check exact edition, issue and a nonempty page list before publishing a card.
     * Cache only successful source links for six hours; never add favourites. */
    suspend fun verifiedPopular(
        context: Context,
        engine: InkShelf2SourcesEngine,
        sources: List<CatalogueSource>,
        character: Character,
        onVerified: (VerifiedPick) -> Unit,
    ) {
        val prefs = context.getSharedPreferences(if (character.id == "wolverine") "arc_character_popular_v1" else "arc_character_popular_" + character.id, Context.MODE_PRIVATE)
        val preferred = InkShelf2Spotlight.preferredSource(sources)
        val ordered = (listOfNotNull(preferred) + sources.filterNot { it.id == preferred?.id }).distinctBy { it.id }.take(5)
        if (ordered.isEmpty()) return
        var count = 0
        for (pick in character.popular) {
            if (count >= 10) break
            val result = withTimeoutOrNull(40_000L) {
                withContext(Dispatchers.IO) {
                    val requested = InkShelf2GuideIssue(0, 1, pick.series, null, pick.number, "", yearBegan = pick.year)
                    val names = (listOf(pick.series) + pick.aliases).map(InkShelf2GuideAutoMatch::key).toSet()
                    fun exact(title: String): Boolean =
                        InkShelf2GuideAutoMatch.key(title) in names && InkShelf2GuideAutoMatch.year(title) == pick.year
                    suspend fun check(comic: Manga, checkPages: Boolean): InkShelf2GuideAutoReader.Resolved? {
                        val source = ordered.firstOrNull { it.id == comic.source } ?: return null
                        if (!exact(comic.title)) return null
                        return try {
                            val (manga, chapters) = engine.ensureIssues(comic)
                            val chapter = InkShelf2GuideChapterFinder.find(requested, chapters)?.takeUnless { it.grouped }?.chapter
                                ?: return null
                            if (chapter.id == null) return null
                            if (checkPages && withTimeoutOrNull(10_000L) { source.getPageList(chapter).isNotEmpty() } != true) return null
                            InkShelf2GuideAutoReader.Resolved(manga, chapter)
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (_: Exception) { null }
                    }
                    val cached = runCatching { JSONObject(prefs.getString(pick.id, null) ?: "") }.getOrNull()
                    if (cached != null && System.currentTimeMillis() - cached.optLong("time") in 0L until 6 * 60 * 60 * 1000L) {
                        val source = ordered.firstOrNull { it.id == cached.optLong("source") }
                        if (source != null && cached.optString("url").isNotBlank()) {
                            val manga = Manga.create(cached.optString("url"), cached.optString("title"), source.id)
                            val saved = check(manga, false)
                            if (saved != null) return@withContext VerifiedPick(pick, saved, InkShelf2GuidesData.issueArtworkKey(requested)?.let { InkShelf2GuidesData.cachedIssueCover(context, it) })
                        }
                    }
                    val queries = (listOf(pick.series + " (" + pick.year + ")", pick.series) + pick.aliases).distinct()
                    val seen = mutableSetOf<Pair<Long, String>>()
                    for (query in queries) {
                        val matches = engine.searchAcross(ordered, query).results
                            .filter { exact(it.manga.title) }
                            .sortedBy { candidate -> ordered.indexOfFirst { it.id == candidate.manga.source } }
                        for (candidate in matches) {
                            if (!seen.add(candidate.manga.source to candidate.manga.url)) continue
                            val resolved = check(candidate.manga, true) ?: continue
                            val cover = InkShelf2GuidesData.issueArtworkKey(requested)?.let { InkShelf2GuidesData.cachedIssueCover(context, it) }
                            prefs.edit().putString(pick.id, JSONObject().apply {
                                put("source", resolved.manga.source)
                                put("url", resolved.manga.url)
                                put("title", candidate.manga.title)
                                put("cover", cover ?: "")
                                put("time", System.currentTimeMillis())
                            }.toString()).apply()
                            return@withContext VerifiedPick(pick, resolved, cover)
                        }
                    }
                    null
                }
            }
            if (result != null) {
                onVerified(result)
                count++
            }
        }
    }

    private fun token(context: Context): String? =
        InkShelf2MetronTokenStore(context).read()?.takeIf { it.isNotBlank() }
            ?: InkShelfMetronCredentials.get(context)?.takeIf { it.isNotBlank() }

    private suspend fun request(context: Context, path: String): JSONObject? {
        val auth = token(context) ?: return null
        return JSONObject(ArcMetronGate.get(context, "https://metron.cloud/api/" + path, auth, 750_000, feature = "Characters"))
    }

    private fun JSONObject.clean(key: String): String =
        optString(key).trim().takeUnless { it == "null" }.orEmpty()

    private fun image(value: String): String? = runCatching {
        val url = URL(value)
        value.takeIf { url.protocol == "https" && url.host in setOf("static.metron.cloud", "metron.cloud") && url.userInfo == null }
    }.getOrNull()

    private fun parseProfile(obj: JSONObject, character: Character): Profile {
        val aliases = obj.optJSONArray("alias")
        val creators = obj.optJSONArray("creators")
        return Profile(
            obj.optInt("id"),
            image(obj.clean("image")),
            obj.clean("desc").ifBlank { character.bio },
            (0 until (aliases?.length() ?: 0)).mapNotNull { aliases?.optString(it) }.filter { it.isNotBlank() }.joinToString(" · "),
            (0 until (creators?.length() ?: 0)).mapNotNull { creators?.optJSONObject(it)?.clean("name") }.filter { it.isNotBlank() }.joinToString(", "),
        )
    }

    suspend fun profile(context: Context, character: Character, allowNetwork: Boolean = true): Profile? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(if (character.id == "wolverine") "arc_character_pilot" else "arc_character_" + character.id, Context.MODE_PRIVATE)
        val cached = runCatching { JSONObject(prefs.getString("profile", null) ?: "") }.getOrNull()
        if (cached != null && System.currentTimeMillis() - prefs.getLong("profile_time", 0) < 24 * 60 * 60 * 1000L) {
            return@withContext parseProfile(cached, character)
        }
        if (!allowNetwork) return@withContext cached?.let { parseProfile(it, character) }
        val now = System.currentTimeMillis()
        val lastAttempt = prefs.getLong("profile_attempt", 0L)
        if (lastAttempt > 0L && now - lastAttempt in 0L until 15L * 60L * 1000L) {
            return@withContext cached?.let { parseProfile(it, character) }
        }
        // Failed lookups are throttled, but never overwrite a known-good profile.
        if (token(context) == null) return@withContext cached?.let { parseProfile(it, character) }
        prefs.edit().putLong("profile_attempt", now).apply()
        try {
            val results = request(context, "character/?name=" + java.net.URLEncoder.encode(character.query, "UTF-8"))?.optJSONArray("results")
            val exact = (0 until (results?.length() ?: 0)).mapNotNull { results?.optJSONObject(it) }
                .filter { record -> character.exactNames.any { it.equals(record.clean("name"), ignoreCase = true) } }
            // Never select a similarly named alternate character automatically.
            val record = (exact.singleOrNull() ?: exact.singleOrNull { it.clean("name").equals(character.name, ignoreCase = true) })?.optInt("id")?.takeIf { it > 0 }
            val obj = record?.let { request(context, "character/" + it + "/") }
            if (obj != null && obj.optInt("id") == record) {
                prefs.edit().putString("profile", obj.toString()).putLong("profile_time", System.currentTimeMillis()).apply()
                parseProfile(obj, character)
            } else cached?.let { parseProfile(it, character) }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { cached?.let { parseProfile(it, character) } }
    }

    suspend fun appearances(context: Context, id: Int): List<Appearance> = withContext(Dispatchers.IO) {
        if (id <= 0) return@withContext emptyList()
        val prefs = context.getSharedPreferences("arc_character_appearances_v1", Context.MODE_PRIVATE)
        val key = id.toString()
        fun parse(rows: org.json.JSONArray?): List<Appearance> =
            (0 until (rows?.length() ?: 0)).mapNotNull { index ->
                val item = rows?.optJSONObject(index) ?: return@mapNotNull null
                val series = item.optJSONObject("series") ?: return@mapNotNull null
                val title = series.clean("name")
                val year = series.optInt("year_began")
                val number = item.clean("number")
                val issueId = item.optInt("id")
                if (title.isBlank() || year < 1900 || number.isBlank() || issueId <= 0) null
                else Appearance(issueId, title, year, number, image(item.clean("image")))
            }.distinctBy { it.id }.take(30)

        val cached = runCatching {
            parse(org.json.JSONArray(prefs.getString(key, null).orEmpty()))
        }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        val updated = prefs.getLong("$key:updated", 0L)
        if (cached.isNotEmpty() && updated > 0L && now - updated in 0L until 24L * 60L * 60L * 1000L) {
            return@withContext cached
        }
        val attempted = prefs.getLong("$key:attempted", 0L)
        if (token(context) == null ||
            (attempted > 0L && now - attempted in 0L until 15L * 60L * 1000L)) return@withContext cached
        prefs.edit().putLong("$key:attempted", now).apply()
        try {
            val rows = request(context, "character/" + id + "/issue_list/")?.optJSONArray("results")
            val fresh = parse(rows)
            if (fresh.isNotEmpty() && rows != null) {
                ArcSharedArtwork.rememberRows(context, rows, now)
                // Retain only the small, validated list used by the UI.
                val saved = org.json.JSONArray()
                fresh.forEach { issue ->
                    saved.put(JSONObject().put("id", issue.id).put("number", issue.number)
                        .put("image", issue.image ?: "")
                        .put("series", JSONObject().put("name", issue.series).put("year_began", issue.year)))
                }
                prefs.edit().putString(key, saved.toString()).putLong("$key:updated", now).apply()
                fresh
            } else cached
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { cached }
    }
}

/** Public editorial portrait catalogue, independent of Metron credentials. */
internal object ArcRemotePortraits {
    private const val BASE = "https://raw.githubusercontent.com/Rainkingx/Arc-artwork-/main/"
    private const val TTL = 15 * 60 * 1000L

    // Exact, verified public character records only. No profile scraping,
    // sign-in, cookies or remotely supplied provider paths.
    private const val PROVIDER_BASE = "https://batcave.biz/uploads/characters/"
    private val providerPortraitIds = mapOf(
        "nightwing" to 384,
        "ironman" to 215,
        "hulk" to 757,
        "thor" to 758,
        "punisher" to 263,
        "joker" to 390,
        "deadpool" to 4486,
        "strange" to 216,
        "daredevil" to 16886,
        "harley" to 386,
        "catwoman" to 388,
        "flash" to 15662,
        "greenarrow" to 3364,
        "hellboy" to 3022,
        "constantine" to 1448,
        "judgedredd" to 20143,
        "invincible" to 2827,
        "savagedragon" to 2826,
        "doom" to 227,
    )
    private val manifestFilename = Regex("[a-z0-9_-]+\\.webp")

    internal fun resolvePortrait(id: String, manifestFile: String, version: Int): String? =
        when {
            version > 0 && manifestFilename.matches(manifestFile) -> BASE + manifestFile + "?v=" + version
            else -> ArcCharacters.curatedPortrait(id) ?: providerPortraitIds[id]?.let { "$PROVIDER_BASE$it.webp" }
        }
    private val mutex = Mutex()
    private var lastAttempt = 0L
    private var manifest: JSONObject? = null

    private fun readManifest(): JSONObject? {
        val connection = (URL(BASE + "manifest.json").openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 4000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            useCaches = false
        }
        try {
            if (connection.responseCode != 200) return null
            val body = connection.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(2048)
                val result = StringBuilder()
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    result.append(buffer, 0, count)
                    if (result.length > 32768) return null
                }
                result.toString()
            }
            val obj = JSONObject(body)
            return obj.takeIf { it.optInt("version") > 0 && it.optJSONObject("characters") != null }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun portrait(context: Context, id: String): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val prefs = context.getSharedPreferences("arc_remote_portraits_v1", Context.MODE_PRIVATE)
            if (manifest == null) {
                manifest = runCatching { JSONObject(prefs.getString("manifest", null).orEmpty()) }.getOrNull()
            }
            val now = System.currentTimeMillis()
            if ((manifest == null || (InkShelfDataSaver.allowsAutomaticNetwork(context) &&
                    now - prefs.getLong("updated", 0L) >= TTL)) &&
                (lastAttempt == 0L || now - lastAttempt >= 5 * 60 * 1000L)
            ) {
                lastAttempt = now
                val fresh = try { readManifest() }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { null }
                if (fresh != null) {
                    manifest = fresh
                    prefs.edit().putString("manifest", fresh.toString()).putLong("updated", now).apply()
                }
            }
            val obj = manifest
            val file = obj?.optJSONObject("characters")?.optString(id).orEmpty()
            resolvePortrait(id, file, obj?.optInt("version") ?: 0)
        }
    }
}

@Composable
private fun ArcPortraitArtwork(primary: Any?, fallback: Any?, title: String, hero: Boolean = false,
    compactCrop: Boolean = false,
    onPrimaryError: () -> Unit = {}) {
    var primaryFailed by remember(primary) { mutableStateOf(false) }
    var fallbackFailed by remember(primary, fallback) { mutableStateOf(false) }
    val usePrimary = primary != null && !primaryFailed
    val art = if (usePrimary) primary else fallback.takeUnless { fallbackFailed }
    if (art == null) {
        Text(title.take(1), color = InkShelf2Colors.Muted, fontSize = if (hero) 64.sp else 30.sp)
    } else {
        if (!compactCrop) {
            AsyncImage(model = art, contentDescription = null,
                modifier = Modifier.fillMaxSize().blur(if (hero) 24.dp else 14.dp), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (hero) 0.32f else 0.22f)))
        }
        AsyncImage(model = art, contentDescription = title, modifier = Modifier.fillMaxSize(),
            contentScale = if (compactCrop) ContentScale.Crop else ContentScale.Fit, onError = {
                if (usePrimary) {
                    primaryFailed = true
                    onPrimaryError()
                } else fallbackFailed = true
            })
    }
}

@Composable
private fun ArcCharacterCard(image: Any?, title: String, subtitle: String, fallback: Any? = null,
    onPrimaryError: () -> Unit = {}, width: Dp = 105.dp, onClick: () -> Unit) {
    Column(Modifier.width(width).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(9.dp))
            .background(InkShelf2Colors.SurfaceRaised), contentAlignment = Alignment.Center) {
            ArcPortraitArtwork(image, fallback, title, onPrimaryError = onPrimaryError)
        }
        Spacer(Modifier.height(5.dp))
        Text(title, color = InkShelf2Colors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Text(subtitle, color = InkShelf2Colors.Muted, fontSize = 10.sp, maxLines = 2)
    }
}

@Composable
private fun ArcDirectoryCard(character: ArcCharacters.Character, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var profile by remember(character.id) { mutableStateOf<ArcCharacters.Profile?>(null) }
    var portrait by remember(character.id) { mutableStateOf<String?>(null) }
    var portraitResolved by remember(character.id) { mutableStateOf(false) }
    var portraitFailed by remember(character.id, portrait) { mutableStateOf(false) }
    LaunchedEffect(character.id) {
        portrait = ArcRemotePortraits.portrait(context, character.id)
        portraitResolved = true
    }
    LaunchedEffect(character.id, portraitResolved, portraitFailed) {
        if (portraitResolved && (portrait == null || portraitFailed)) {
            profile = ArcCharacters.cardProfile(context, character)
        }
    }
    ArcCharacterCard(portrait, character.name, character.publisher, fallback = profile?.image,
        onPrimaryError = { portraitFailed = true }) { onOpen(character.id) }
}

@Composable
internal fun ArcCharacterShelf(
    onOpen: (String) -> Unit,
    onSeeAll: () -> Unit,
    onOpenGuide: (String) -> Unit,
) {
    val featured = ArcCharacters.dailyCharacters()
    Column {
        InkShelf2SectionHeading("Character Spotlight", onClick = onSeeAll, showSeeAll = true)
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(featured, key = { it.id }) { character ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ArcDirectoryCard(character, onOpen)
                    if (ArcCharacterGuides.forCharacter(character.id) != null) {
                        InkShelf2TextAction("Start reading", onClick = { onOpenGuide(character.id) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArcCharacterDirectory(padding: PaddingValues, onBack: () -> Unit, onOpen: (String) -> Unit) {
    BackHandler { onBack() }
    var query by rememberSaveable { mutableStateOf("") }
    var publisher by rememberSaveable { mutableStateOf("All") }
    val visible = remember(query, publisher) {
        val term = query.trim()
        ArcCharacters.characters.filter {
            (publisher == "All" || it.publisher == publisher) &&
                (it.name.contains(term, ignoreCase = true) || it.aliases.contains(term, ignoreCase = true))
        }.sortedBy { it.name }
    }
    Column(Modifier.fillMaxSize().inkShelf2Atmosphere().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            InkShelf2TextAction("‹ Home", onClick = onBack)
            InkShelf2PageHeading("Characters")
            Spacer(Modifier.height(8.dp))
            InkShelf2SearchField(
                value = query, onValueChange = { query = it },
                placeholderText = "Search characters",
            )
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(listOf("All", "Marvel", "DC", "Indie")) { group ->
                TextButton(onClick = { publisher = group }) {
                    Text(group, color = if (publisher == group) InkShelf2Colors.AccentLight else InkShelf2Colors.Muted,
                        fontWeight = if (publisher == group) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Text(visible.size.toString() + " characters", modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            color = InkShelf2Colors.Muted, fontSize = 12.sp)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(105.dp), modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            gridItems(visible, key = { it.id }) { character ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    ArcDirectoryCard(character, onOpen)
                }
            }
        }
    }
}

@Composable
internal fun ArcCharacterProfile(
    character: ArcCharacters.Character,
    padding: PaddingValues,
    sources: List<CatalogueSource>,
    onBack: () -> Unit,
    onOpen: (Manga) -> Unit,
    onSearch: (String) -> Unit,
    backLabel: String = "Home",
    onOpenGuideIssue: (InkShelf2GuideAutoReader.Resolved) -> Unit,
    jumpToGuide: Boolean = false,
    onGuideShown: () -> Unit = {},
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val engine = remember { InkShelf2SourcesEngine() }
    val scope = rememberCoroutineScope()
    var aboutExpanded by rememberSaveable(character.id) { mutableStateOf(false) }
    var profile by remember { mutableStateOf<ArcCharacters.Profile?>(null) }
    var portrait by remember(character.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(character.id) { portrait = ArcRemotePortraits.portrait(context, character.id) }
    var appearances by remember { mutableStateOf(emptyList<ArcCharacters.Appearance>()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var lookupJob by remember { mutableStateOf<Job?>(null) }
    var choices by remember { mutableStateOf(emptyList<InkShelf2SourcesEngine.SourceResult>()) }
    var pendingIssue by remember { mutableStateOf<ArcCharacters.Appearance?>(null) }
    val featuredPicks = remember(character.id) { character.featuringPicks() }
    var featuredSeries by remember(character.id, sources.map { it.id }) {
        mutableStateOf(emptyList<InkShelf2SourcesEngine.SourceResult>())
    }
    val popularPicks = remember(sources.map { it.id }) { mutableStateListOf<ArcCharacters.VerifiedPick>() }
    var popularLoading by remember(sources.map { it.id }) { mutableStateOf(true) }
    val foreground by ArcMetronGate.foreground.collectAsState()
    val readingGuide = ArcCharacterGuides.forCharacter(character.id)
    // All character guide rows reuse local exact-issue artwork, just as Events do.
    // Refresh after saving a cover or when the popular lookup has filled the local chapter cache.
    val coverRevision by ArcIssueCoverStore.revision.collectAsState()
    var guideLocalCovers by remember(readingGuide) { mutableStateOf(emptyMap<Int, String>()) }
    LaunchedEffect(readingGuide, coverRevision, popularLoading) {
        val issues = readingGuide?.let { guide ->
            guide.entries.map { it.issue } + listOfNotNull(guide.readNext?.issue)
        }.orEmpty()
        try {
            guideLocalCovers = InkShelf2CachedGuideArtwork.load(context, issues)
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { /* Leave Metron fallback available. */ }
    }
    val canonicalName = arcCharacterCanonicalName(character.id, character.name)
    val profileScroll = rememberLazyListState()
    LaunchedEffect(jumpToGuide, readingGuide) {
        if (jumpToGuide && readingGuide != null) {
            profileScroll.scrollToItem(1)
            onGuideShown()
        }
    }
    LaunchedEffect(character.id, foreground) {
        if (!foreground) return@LaunchedEffect
        try {
            profile = ArcCharacters.profile(context, character)
            appearances = profile?.let { ArcCharacters.appearances(context, it.id) }.orEmpty()
        } finally { loading = false }
    }
    LaunchedEffect(character.id, sources.map { it.id }) {
        popularPicks.clear()
        featuredSeries = emptyList()
        popularLoading = true
        try {
            if (featuredPicks.isNotEmpty()) {
                featuredSeries = arcResolveFeaturingSeries(engine, sources, featuredPicks)
            }
            ArcCharacters.verifiedPopular(context, engine, sources, character) { popularPicks.add(it) }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { /* Preserve any verified picks already shown. */ }
        finally { popularLoading = false }
    }
    suspend fun candidates(series: InkShelf2Spotlight.Series): List<InkShelf2SourcesEngine.SourceResult> {
        val preferred = InkShelf2Spotlight.preferredSource(sources)
        val ordered = (listOfNotNull(preferred) + sources.filterNot { it.id == preferred?.id }).take(5)
        val names = series.searchTerms.map(InkShelf2GuideAutoMatch::key).toSet()
        val matches = mutableListOf<InkShelf2SourcesEngine.SourceResult>()
        for (query in (series.searchTerms + series.editionTitle).distinct().take(5)) {
            val found = engine.searchAcross(ordered, query).results.filter {
                InkShelf2GuideAutoMatch.key(it.manga.title) in names &&
                    InkShelf2GuideEdition.year(it.manga.title).let { year ->
                        year == null || kotlin.math.abs(year - series.year) <= 1
                    }
            }
            matches.addAll(found)
            if (matches.any { InkShelf2GuideEdition.year(it.manga.title) == series.year }) break
        }
        return matches.distinctBy { it.manga.source to it.manga.url }.take(12)
    }
    fun choose(candidate: InkShelf2SourcesEngine.SourceResult) {
        val issue = pendingIssue
        choices = emptyList()
        if (issue == null) {
            message = ""
            onOpen(candidate.manga)
            return
        }
        lookupJob = scope.launch {
            busy = true
            message = "Checking " + candidate.manga.title + " #" + issue.number + "…"
            try {
                val requested = InkShelf2GuideIssue(issue.id, 1, issue.series, null, issue.number, "", yearBegan = issue.year)
                val found = withTimeoutOrNull(45_000L) {
                    val (manga, chapters) = engine.ensureIssues(candidate.manga)
                    val chapter = InkShelf2GuideChapterFinder.find(requested, chapters)?.chapter
                    if (chapter?.id != null) InkShelf2GuideAutoReader.Resolved(manga, chapter)
                    else {
                        val (fresh, refreshed) = engine.ensureIssues(manga, refreshCached = true)
                        val retry = InkShelf2GuideChapterFinder.find(requested, refreshed)?.chapter
                        if (retry?.id != null) InkShelf2GuideAutoReader.Resolved(fresh, retry) else null
                    }
                }
                if (found != null) {
                    message = ""
                    onOpen(found.manga)
                } else message = "That source did not return issue #" + issue.number + ". Try another edition or source."
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Couldn't load the selected comic. Try again." }
            finally { busy = false }
        }
    }
    fun openIssue(issue: ArcCharacters.Appearance) {
        if (busy) return
        pendingIssue = issue
        choices = emptyList()
        lookupJob = scope.launch {
            busy = true
            message = "Finding " + issue.series + " #" + issue.number + "…"
            try {
                val requested = InkShelf2GuideIssue(issue.id, 1, issue.series, null, issue.number, "", yearBegan = issue.year)
                val found = withTimeoutOrNull(45_000L) {
                    InkShelf2GuideAutoReader.resolve(context, engine, sources, requested)
                }
                if (found != null) {
                    message = ""
                    onOpen(found.manga)
                } else {
                    val alternatives = withTimeoutOrNull(30_000L) {
                        candidates(InkShelf2Spotlight.Series(issue.id.toString(), issue.series, issue.year, ""))
                    }.orEmpty()
                    if (alternatives.isNotEmpty()) {
                        choices = alternatives
                        message = "Choose the correct edition for " + issue.series + " (" + issue.year + ") #" + issue.number + "."
                    } else message = "Couldn't find issue #" + issue.number + " in your enabled comic sources."
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Couldn't match this issue. Try again." }
            finally { busy = false }
        }
    }
    fun openReadingGuideIssue(issue: InkShelf2GuideIssue) {
        if (busy) return
        pendingIssue = null
        choices = emptyList()
        busy = true
        message = "Finding " + issue.displayName + "…"
        lookupJob = scope.launch {
            try {
                val found = withTimeoutOrNull(45_000L) {
                    InkShelf2GuideAutoReader.resolve(context, engine, sources, issue, requireExactEdition = true)
                }
                if (found != null) {
                    message = ""
                    onOpenGuideIssue(found)
                } else {
                    message = if (sources.isEmpty()) "Enable a comic source to open " + issue.displayName + "."
                    else "Couldn't verify " + issue.displayName + " in your enabled sources."
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Couldn't open " + issue.displayName + ". Try again." }
            finally { busy = false }
        }
    }
    if (message.isNotBlank()) {
        AlertDialog(
            onDismissRequest = {
                if (!busy) { message = ""; choices = emptyList() }
            },
            title = { Text(if (busy) "Finding comic" else if (choices.isNotEmpty()) "Choose edition" else "Comic unavailable") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(message)
                    if (busy) InkShelf2LoadingIndicator()
                    if (!busy && choices.isNotEmpty()) {
                        LazyColumn(Modifier.heightIn(max = 300.dp)) {
                            items(choices) { candidate ->
                                TextButton(onClick = { choose(candidate) }) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(candidate.manga.title)
                                        Text(candidate.sourceName, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    lookupJob?.cancel()
                    busy = false
                    message = ""
                    choices = emptyList()
                }) { Text(arcUiLabel(if (busy) "Cancel" else "Close")) }
            },
        )
    }
    LazyColumn(
        state = profileScroll,
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                InkShelf2TextAction("‹ " + backLabel, onClick = onBack)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(88.dp).height(116.dp).arcHeroEntrance(character.id).clip(RoundedCornerShape(8.dp))
                        .background(InkShelf2Colors.SurfaceRaised), contentAlignment = Alignment.Center) {
                        ArcPortraitArtwork(portrait, profile?.image, character.name + " character artwork", compactCrop = true)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        InkShelf2LinkHeading(character.name, onClick = { onSearch(character.name) },
                            clickLabel = "Search comics for " + character.name, fontSize = 26.sp)
                        canonicalName?.let {
                            Text(it, color = InkShelf2Colors.AccentLight, fontSize = 13.sp)
                        }
                        Text(profile?.bio?.takeIf { it.isNotBlank() } ?: character.bio,
                            color = InkShelf2Colors.Muted, fontSize = 13.sp, lineHeight = 17.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Box(
                            Modifier.heightIn(min = 36.dp)
                                .clickable(role = androidx.compose.ui.semantics.Role.Button,
                                    onClickLabel = if (aboutExpanded) "Collapse character biography" else "Expand character biography",
                                    onClick = { aboutExpanded = !aboutExpanded })
                                .padding(end = 8.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(arcUiLabel(if (aboutExpanded) "Read less" else "Read more"),
                                color = InkShelf2Colors.AccentLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (aboutExpanded) {
                    Spacer(Modifier.height(10.dp))
                    ArcCharacterExpandedBio(character, profile, canonicalName)
                }
            }
        }
        if (readingGuide != null) {
            item(key = "character-reading-guide-heading") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text("READING GUIDE", color = InkShelf2Colors.AccentLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Start here: ${readingGuide.entries.size} essential issues", color = InkShelf2Colors.Text,
                        fontWeight = FontWeight.Bold, fontSize = 21.sp)
                    readingGuide.intro?.let {
                        Text(it, color = InkShelf2Colors.Muted, fontSize = 13.sp)
                    }
                }
            }
            items(readingGuide.entries, key = { "character-guide-issue:${it.issue.id}" }) { entry ->
                ArcCharacterGuideIssueRow(entry, guideLocalCovers[entry.issue.id]) { openReadingGuideIssue(entry.issue) }
            }
            readingGuide.readNext?.let { next ->
                item(key = "character-guide-read-next:${next.issue.id}") {
                    Column {
                        InkShelf2SectionHeading("Read next", showSeeAll = false, onClick = null)
                        ArcCharacterGuideIssueRow(next, guideLocalCovers[next.issue.id]) { openReadingGuideIssue(next.issue) }
                    }
                }
            }
        }
        item {
            Column {
                InkShelf2SectionHeading("First Appearances", showSeeAll = false, onClick = null)
                Spacer(Modifier.height(8.dp))
                if (loading || appearances.isEmpty()) {
                    if (loading) {
                        Row(Modifier.padding(horizontal = InkShelf2Metrics.PageGutter),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InkShelf2LoadingIndicator(Modifier.size(18.dp))
                            Text("Loading Metron appearances…", color = InkShelf2Colors.Muted, fontSize = 13.sp)
                        }
                    } else {
                        InkShelf2EmptyShelf("No appearances loaded. Check your Metron connection.")
                    }
                } else {
                    ArcComicCoverShelf(wideCoverWidth = 105.dp) { coverWidth ->
                        items(appearances.take(3), key = { it.id }) { issue ->
                            ArcCharacterCard(issue.image, issue.series + " #" + issue.number, issue.year.toString(), width = coverWidth) { openIssue(issue) }
                        }
                    }
                }
            }
        }
        if (readingGuide != null) {
            item(key = "character-beyond-panels") {
                ArcBeyondPanelsShelf(character.name, ArcVideoSubject.CHARACTER,
                    subjectId = character.id, modifier = Modifier.padding(horizontal = 16.dp),
                    contextText = character.bio, relatedTitles = character.popular.map { it.series })
            }
        }
        if (featuredSeries.isNotEmpty()) item(key = "character-start-series") {
            Column {
                InkShelf2SectionHeading("Start a series", showSeeAll = false, onClick = null)
                Spacer(Modifier.height(8.dp))
                ArcComicCoverShelf(wideCoverWidth = 105.dp) { coverWidth ->
                    items(featuredSeries, key = { "${it.manga.source}:${it.manga.url}" }) { result ->
                        ArcSearchSeriesCard(result, Modifier.width(coverWidth), onOpen)
                    }
                }
            }
        }
        item {
            Column {
                InkShelf2SectionHeading("Popular Picks", showSeeAll = false, onClick = null)
                Spacer(Modifier.height(8.dp))
                val otherPicks = popularPicks.filterNot { verified ->
                    featuredSeries.any { featured ->
                        arcFeaturingAlreadyShown(verified.pick, featured.manga.title, featured.manga.url,
                            featured.sourceName.contains("batcave", ignoreCase = true))
                    }
                }
                if (otherPicks.isNotEmpty()) {
                    ArcComicCoverShelf(wideCoverWidth = 105.dp) { coverWidth ->
                        items(otherPicks, key = { it.pick.id }) { verified ->
                            ArcCharacterCard(verified.cover ?: verified.resolved.manga, verified.pick.label,
                                verified.pick.year.toString() + " · #" + verified.pick.number, width = coverWidth) {
                                onOpen(verified.resolved.manga)
                            }
                        }
                    }
                }
                if (popularLoading || (otherPicks.isEmpty() && featuredSeries.isEmpty())) {
                    Text(if (popularLoading) "Checking comic sources…" else "No verified picks available in your enabled sources.",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        color = InkShelf2Colors.Muted, fontSize = 12.sp)
                }
            }
        }
        if (readingGuide == null) {
            item(key = "character-beyond-panels") {
                ArcBeyondPanelsShelf(character.name, ArcVideoSubject.CHARACTER,
                    subjectId = character.id, modifier = Modifier.padding(horizontal = 16.dp),
                    contextText = character.bio, relatedTitles = character.popular.map { it.series })
            }
        }
    }
}

@Composable
private fun ArcCharacterGuideIssueRow(entry: ArcCharacterGuides.Entry, localCover: String?, onRead: () -> Unit) {
    val context = LocalContext.current
    val issue = entry.issue
    var fallbackCover by remember(issue) { mutableStateOf<String?>(null) }
    LaunchedEffect(issue, localCover) {
        if (localCover == null) fallbackCover = InkShelf2GuidesData.issueCover(context, issue)
    }
    val cover = localCover ?: fallbackCover
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = "Read " + issue.displayName, onClick = onRead).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(62.dp).height(94.dp).clip(RoundedCornerShape(4.dp)).background(InkShelf2Colors.SurfaceRaised),
            contentAlignment = Alignment.Center,
        ) {
            Text("#" + issue.number, color = InkShelf2Colors.AccentLight, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(issue.displayName, color = InkShelf2Colors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(entry.reason, color = InkShelf2Colors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}


@Composable
private fun ArcCharacterAboutField(label: String, value: String) {
    Column {
        Text(label, color = InkShelf2Colors.AccentLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = InkShelf2Colors.Text, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun ArcCharacterExpandedBio(
    character: ArcCharacters.Character,
    profile: ArcCharacters.Profile?,
    canonicalName: String?,
) {
    val aliases = listOfNotNull(profile?.aliases, character.aliases)
        .flatMap { it.split('·') }.map(String::trim)
        .filter { it.isNotBlank() && !it.equals(canonicalName, ignoreCase = true) }
        .distinctBy { it.lowercase(java.util.Locale.ROOT) }.joinToString(" · ")
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(InkShelf2Colors.SurfaceRaised)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(profile?.bio?.takeIf { it.isNotBlank() } ?: character.bio,
            color = InkShelf2Colors.Text, fontSize = 13.sp, lineHeight = 19.sp)
        if (aliases.isNotBlank()) ArcCharacterAboutField("Also known as", aliases)
        ArcCharacterAboutField("First appearance", character.first)
        ArcCharacterAboutField("Creators", profile?.creators?.takeIf { it.isNotBlank() } ?: character.credit)
        val attribution = ArcCharacterGuides.attribution(character.reference, hasMetron = profile != null)
        if (attribution.isNotBlank()) Text(attribution, color = InkShelf2Colors.Muted, fontSize = 11.sp)
    }
}
