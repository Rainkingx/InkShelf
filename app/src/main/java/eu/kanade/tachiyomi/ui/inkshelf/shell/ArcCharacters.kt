package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.manga.InkShelfMetronCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** One-character pilot. Read-only metadata; source resolution only on user tap. */
internal object ArcCharacters {
    const val NAME = "Wolverine"
    const val BIO = "James Howlett, better known as Logan, is a mutant with a powerful healing ability and heightened senses. The Weapon X programme bonded adamantium to his skeleton. He became a longtime member of the X-Men."
    const val FIRST = "The Incredible Hulk #180 (cameo), #181 (full appearance), 1974"
    const val CREDIT = "Len Wein, John Romita Sr. and Herb Trimpe"
    const val REFERENCE = "Marvel · The History of Wolverine"
    data class Profile(val id: Int, val image: String?, val bio: String, val aliases: String, val creators: String)
    data class Appearance(val id: Int, val series: String, val year: Int, val number: String, val image: String?)
    val essentials = listOf(
        InkShelf2Spotlight.Series("wolverine-1982", "Wolverine", 1982, "The original solo limited series"),
        InkShelf2Spotlight.Series("origin", "Origin", 2001, "Logan's early life", aliases = listOf("Wolverine: Origin", "Origin: The True Story of Wolverine", "Wolverine Origin")),
        InkShelf2Spotlight.Series("wolverine-2020", "Wolverine", 2020, "A modern solo run"),
    )

    private fun token(context: Context): String? =
        InkShelf2MetronTokenStore(context).read()?.takeIf { it.isNotBlank() }
            ?: InkShelfMetronCredentials.get(context)?.takeIf { it.isNotBlank() }

    private fun request(context: Context, path: String): JSONObject? {
        val auth = token(context) ?: return null
        val connection = (URL("https://metron.cloud/api/" + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 12000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer " + auth)
        }
        try {
            if (connection.responseCode != 200) return null
            return connection.inputStream.bufferedReader().use { reader ->
                val text = StringBuilder()
                val buffer = CharArray(4096)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    text.append(buffer, 0, count)
                    if (text.length > 750000) return null
                }
                JSONObject(text.toString())
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.clean(key: String): String =
        optString(key).trim().takeUnless { it == "null" }.orEmpty()

    private fun image(value: String): String? = runCatching {
        val url = URL(value)
        value.takeIf { url.protocol == "https" && url.host in setOf("static.metron.cloud", "metron.cloud") && url.userInfo == null }
    }.getOrNull()

    private fun parseProfile(obj: JSONObject): Profile {
        val aliases = obj.optJSONArray("alias")
        val creators = obj.optJSONArray("creators")
        return Profile(
            obj.optInt("id"),
            image(obj.clean("image")),
            obj.clean("desc").ifBlank { BIO },
            (0 until (aliases?.length() ?: 0)).mapNotNull { aliases?.optString(it) }.filter { it.isNotBlank() }.joinToString(" · "),
            (0 until (creators?.length() ?: 0)).mapNotNull { creators?.optJSONObject(it)?.clean("name") }.filter { it.isNotBlank() }.joinToString(", "),
        )
    }

    suspend fun profile(context: Context): Profile? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("arc_character_pilot", Context.MODE_PRIVATE)
        val cached = runCatching { JSONObject(prefs.getString("profile", null) ?: "") }.getOrNull()
        if (cached != null && System.currentTimeMillis() - prefs.getLong("profile_time", 0) < 24 * 60 * 60 * 1000L) {
            return@withContext parseProfile(cached)
        }
        try {
            val results = request(context, "character/?name=Wolverine")?.optJSONArray("results")
            val exact = (0 until (results?.length() ?: 0)).mapNotNull { results?.optJSONObject(it) }
                .filter { it.clean("name").equals(NAME, ignoreCase = true) }
            // Never select a similarly named alternate character automatically.
            val record = exact.singleOrNull()?.optInt("id")?.takeIf { it > 0 }
            val obj = record?.let { request(context, "character/" + it + "/") }
            if (obj != null && obj.optInt("id") == record) {
                prefs.edit().putString("profile", obj.toString()).putLong("profile_time", System.currentTimeMillis()).apply()
                parseProfile(obj)
            } else cached?.let(::parseProfile)
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { cached?.let(::parseProfile) }
    }

    suspend fun appearances(context: Context, id: Int): List<Appearance> = withContext(Dispatchers.IO) {
        if (id <= 0) return@withContext emptyList()
        try {
            val rows = request(context, "character/" + id + "/issue_list/")?.optJSONArray("results")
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
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { emptyList() }
    }
}

@Composable
private fun ArcCharacterCard(image: Any?, title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.width(105.dp).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(9.dp))
            .background(InkShelf2Colors.SurfaceRaised), contentAlignment = Alignment.Center) {
            Text(title.take(1), color = InkShelf2Colors.Muted, fontSize = 30.sp)
            AsyncImage(model = image, contentDescription = title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Spacer(Modifier.height(5.dp))
        Text(title, color = InkShelf2Colors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Text(subtitle, color = InkShelf2Colors.Muted, fontSize = 10.sp, maxLines = 2)
    }
}

@Composable
internal fun ArcCharacterShelf(onOpen: () -> Unit) {
    val context = LocalContext.current
    var profile by remember { mutableStateOf<ArcCharacters.Profile?>(null) }
    LaunchedEffect(Unit) { profile = ArcCharacters.profile(context) }
    Column {
        InkShelf2SectionHeading("Character Spotlight", onClick = onOpen, showSeeAll = false)
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ArcCharacterCard(profile?.image, ArcCharacters.NAME, "Marvel", onOpen) }
        }
    }
}

@Composable
internal fun ArcCharacterProfile(
    padding: PaddingValues,
    sources: List<CatalogueSource>,
    onBack: () -> Unit,
    onOpen: (Manga) -> Unit,
    onRead: (Manga, Chapter) -> Unit,
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val engine = remember { InkShelf2SourcesEngine() }
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<ArcCharacters.Profile?>(null) }
    var appearances by remember { mutableStateOf(emptyList<ArcCharacters.Appearance>()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var lookupJob by remember { mutableStateOf<Job?>(null) }
    var choices by remember { mutableStateOf(emptyList<InkShelf2SourcesEngine.SourceResult>()) }
    var pendingIssue by remember { mutableStateOf<ArcCharacters.Appearance?>(null) }
    val covers = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(Unit) {
        try {
            profile = ArcCharacters.profile(context)
            appearances = profile?.let { ArcCharacters.appearances(context, it.id) }.orEmpty()
        } finally { loading = false }
        for (series in ArcCharacters.essentials) {
            InkShelf2HeroArtwork.findCover(context, series.editionTitle)?.let { covers[series.id] = it }
        }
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
                    onRead(found.manga, found.chapter)
                } else message = "That source did not return issue #" + issue.number + ". Try another edition or source."
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Couldn't load the selected comic. Try again." }
            finally { busy = false }
        }
    }
    fun openSeries(series: InkShelf2Spotlight.Series) {
        if (busy) return
        pendingIssue = null
        choices = emptyList()
        lookupJob = scope.launch {
            busy = true
            message = "Finding " + series.editionTitle + "…"
            try {
                val found = withTimeoutOrNull(45_000L) { candidates(series) }.orEmpty()
                val verified = found.filter { InkShelf2GuideEdition.year(it.manga.title) == series.year }
                if (verified.isNotEmpty()) {
                    message = ""
                    onOpen(verified.first().manga)
                } else if (found.isNotEmpty()) {
                    choices = found
                    message = "Confirm the correct edition for " + series.editionTitle + "."
                } else message = "No matching series returned by your enabled comic sources."
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { message = "Couldn't match this comic. Try again." }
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
                    onRead(found.manga, found.chapter)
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
    if (message.isNotBlank()) {
        AlertDialog(
            onDismissRequest = {
                if (!busy) { message = ""; choices = emptyList() }
            },
            title = { Text(if (busy) "Finding comic" else if (choices.isNotEmpty()) "Choose edition" else "Comic unavailable") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(message)
                    if (busy) CircularProgressIndicator()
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
                }) { Text(if (busy) "Cancel" else "Close") }
            },
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                TextButton(onClick = onBack) { Text("‹ Home", color = InkShelf2Colors.AccentLight) }
                Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp))
                    .background(InkShelf2Colors.SurfaceRaised), contentAlignment = Alignment.Center) {
                    if (profile?.image == null) Text("W", color = InkShelf2Colors.Muted, fontSize = 64.sp)
                    AsyncImage(model = profile?.image, contentDescription = "Wolverine character artwork",
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Spacer(Modifier.height(12.dp))
                Text("MARVEL · CHARACTER SPOTLIGHT", color = InkShelf2Colors.AccentLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("Wolverine", color = InkShelf2Colors.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text(profile?.aliases?.takeIf { it.isNotBlank() } ?: "James Howlett · Logan", color = InkShelf2Colors.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                Text("First appearance", color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(ArcCharacters.FIRST, color = InkShelf2Colors.Text, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text("Creators", color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(profile?.creators?.takeIf { it.isNotBlank() } ?: ArcCharacters.CREDIT, color = InkShelf2Colors.Text, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Text("Biography", color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(profile?.bio ?: ArcCharacters.BIO, color = InkShelf2Colors.Text, fontSize = 14.sp, lineHeight = 21.sp)
                Text(if (profile != null) "Metron · " + ArcCharacters.REFERENCE else ArcCharacters.REFERENCE,
                    color = InkShelf2Colors.Muted, fontSize = 11.sp)
            }
        }
        item {
            Column {
                InkShelf2SectionHeading("Essential reading", showSeeAll = false, onClick = {})
                Spacer(Modifier.height(8.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ArcCharacters.essentials, key = { it.id }) { series ->
                        ArcCharacterCard(covers[series.id], series.title, series.year.toString()) { openSeries(series) }
                    }
                }
            }
        }
        item {
            Column {
                InkShelf2SectionHeading("Comic appearances", showSeeAll = false, onClick = {})
                Spacer(Modifier.height(8.dp))
                if (loading || appearances.isEmpty()) {
                    Text(if (loading) "Loading Metron appearances…" else "No appearances loaded. Check your Metron connection.",
                        modifier = Modifier.padding(horizontal = 16.dp), color = InkShelf2Colors.Muted, fontSize = 13.sp)
                } else {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(appearances, key = { it.id }) { issue ->
                            ArcCharacterCard(issue.image, issue.series + " #" + issue.number, issue.year.toString()) { openIssue(issue) }
                        }
                    }
                    Text("First page of Metron appearances", modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        color = InkShelf2Colors.Muted, fontSize = 11.sp)
                }
            }
        }
    }
}
