package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.data.database.models.Manga
import java.util.Locale

internal enum class ArcSearchTab(val label: String) {
    ALL("All"), SERIES("Series"), CHARACTERS("Characters"), GUIDES("Events & Guides"),
}

private val searchDelimiters = Regex("""[^\p{L}\p{N}]+""")
private val joinedSearchWords = Regex("""\b(spiderman|spiderverse|spidergwen|bat man|2000ad|2000 a d)\b""")
private val seriesYear = Regex("""\s*\(((?:19|20)\d{2}(?:\s*[-–—]\s*(?:\d{4})?)?)\)\s*$""")

private fun arcSearchKey(value: String): String =
    value.lowercase(Locale.ROOT).replace(searchDelimiters, " ").trim().replace(joinedSearchWords) {
        when (it.value) {
            "spiderman" -> "spider man"
            "spiderverse" -> "spider verse"
            "spidergwen" -> "spider gwen"
            "bat man" -> "batman"
            else -> "2000 ad"
        }
    }

// Exact names and whole phrases beat substring lookalikes. No loose OR matching.
internal fun arcSearchMatch(query: String, value: String): Int {
    val term = arcSearchKey(query)
    val label = arcSearchKey(value)
    if (term.length < 2) return 0
    return when {
        term == label -> 100
        label.startsWith("$term ") -> 75
        " $term " in " $label " -> 60
        !term.contains(' ') && term.length >= 3 &&
            label.split(' ').any { it.startsWith(term) } -> 25
        else -> 0
    }
}

internal fun arcSearchSourceQuery(query: String): String =
    when (arcSearchKey(query)) {
        "spider man" -> "Spider-Man"
        "spider verse" -> "Spider-Verse"
        "spider gwen" -> "Spider-Gwen"
        "batman" -> "Batman"
        "2000 ad" -> "2000 AD"
        else -> query.trim()
    }

internal fun arcSearchCharacters(query: String): List<ArcCharacters.Character> =
    ArcCharacters.characters.mapNotNull { character ->
        val primary = arcSearchMatch(query, character.name)
        val alias = (character.exactNames + character.aliases.split('·') + character.query +
            listOfNotNull(arcCharacterCanonicalName(character.id, character.name)))
            .maxOfOrNull { arcSearchMatch(query, it) } ?: 0
        val related = if (arcSearchKey(query) == "spider man" &&
            character.id in setOf("milesmorales", "spidergwen")) 65 else
            if (character.popular.any { arcSearchMatch(query, it.series) == 100 }) 20 else 0
        val score = maxOf(if (primary == 100) 120 else primary, alias, related)
        if (score > 0) character to score else null
    }.sortedByDescending { it.second }.map { it.first }

internal fun arcSearchCharacters(query: String, selectedCharacterId: String?): List<ArcCharacters.Character> {
    if (query.isBlank()) return emptyList()
    val selected = ArcCharacters.characters.firstOrNull {
        it.id == selectedCharacterId && arcSearchKey(it.name) == arcSearchKey(query)
    }
    return selected?.let { listOf(it) } ?: arcSearchCharacters(query)
}

internal data class ArcSearchGuideCard(
    val key: String,
    val title: String,
    val artwork: String?,
    val subtitle: String,
    val guideId: Int? = null,
    val spotlightId: String? = null,
    val characterId: String? = null,
    val eventGuide: InkShelf2Guide? = null,
    val matchTerms: List<String> = emptyList(),
)

internal fun arcSearchGuideScore(query: String, title: String): Int {
    val titleKey = arcSearchKey(title)
    val related = when (arcSearchKey(query)) {
        "spider man", "miles morales", "spider gwen" ->
            listOf("spider verse", "spider geddon")
        else -> emptyList()
    }
    return maxOf(arcSearchMatch(query, title),
        if (related.any { " $it " in " $titleKey " }) 50 else 0)
}

internal fun arcSearchGuides(query: String, guides: List<InkShelf2Guide>,
    spotlights: List<InkShelf2Spotlight.Event>): List<ArcSearchGuideCard> {
    val characterGuides = ArcCharacterGuides.all.map { guide ->
        ArcSearchGuideCard("character-guide:${guide.characterId}", guide.name, guide.artwork,
            "Reading Guide · ${guide.entries.size} issues", characterId = guide.characterId,
            matchTerms = listOf(guide.canonicalName) + if (guide.characterId == "spidergwen") listOf("Ghost-Spider", "Ghost Spider") else emptyList())
    }
    val cards = characterGuides + guides.map { guide ->
        ArcSearchGuideCard("guide:${guide.id}", guide.name,
            InkShelf2GuidesData.curatedEventArtwork(guide.batcaveSlug) ?: guide.imageUrl,
            if (guide.type == "EVENT" || guide.type == "CUSTOM") "Event" else "Reading Guide",
            guideId = guide.id, eventGuide = guide)
    } + spotlights.map { spotlight ->
        ArcSearchGuideCard("spotlight:${spotlight.id}", spotlight.title, spotlight.artworkUrl,
            "Reading Collection", spotlightId = spotlight.id)
    }
    if (query.isBlank()) return cards.distinctBy { arcSearchKey(it.title) }
    return cards.mapNotNull {
        val score = maxOf(arcSearchGuideScore(query, it.title), it.matchTerms.maxOfOrNull { term -> arcSearchMatch(query, term) } ?: 0)
        if (score > 0) it to score else null
    }.sortedByDescending { it.second }.map { it.first }.distinctBy { arcSearchKey(it.title) }
}

@Composable
internal fun ArcSearchTabBar(selectedTab: ArcSearchTab, onSelect: (ArcSearchTab) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ArcSearchTab.entries, key = { it.name }) { tab ->
            val active = tab == selectedTab
            Column(
                modifier = Modifier.semantics { selected = active }
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .heightIn(min = 48.dp).padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(tab.label,
                    color = if (active) InkShelf2Colors.Text else InkShelf2Colors.Muted,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp))
                Box(Modifier.width(28.dp).height(2.dp)
                    .background(if (active) InkShelf2Colors.AccentLight else InkShelf2Colors.Background))
            }
        }
    }
}

@Composable
internal fun <T> ArcSearchGridRow(row: List<T>, columns: Int, item: @Composable (T, Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        row.forEach { item(it, Modifier.weight(1f)) }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
internal fun ArcSearchSeriesCard(result: InkShelf2SourcesEngine.SourceResult, modifier: Modifier,
    onOpen: (Manga) -> Unit) {
    val title = result.manga.title
    val dates = seriesYear.find(title)
    Column(modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onOpen(result.manga) },
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        InkShelf2LoadingArtwork(result.manga, null,
            Modifier.fillMaxWidth().aspectRatio(ARC_COMIC_COVER_RATIO).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Fit, arcFallback = true)
        Text(if (dates == null) title else title.substring(0, dates.range.first).trim().ifBlank { title },
            color = InkShelf2Colors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        dates?.let { Text(it.groupValues[1], color = InkShelf2Colors.Muted, fontSize = 11.sp) }
        Text(result.sourceName, color = InkShelf2Colors.Muted, fontSize = 10.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ArcSearchPortraitShelf(people: List<ArcCharacters.Character>, onOpen: (String) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(people, key = { it.id }) { person ->
            ArcSearchPortraitCard(person, Modifier.width(96.dp), onOpen)
        }
    }
}

@Composable
internal fun ArcSearchPortraitCard(character: ArcCharacters.Character, modifier: Modifier, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var portrait by remember(character.id) { mutableStateOf<String?>(null) }
    var cachedArtwork by remember(character.id) { mutableStateOf<String?>(null) }
    var portraitFailed by remember(character.id) { mutableStateOf(false) }
    LaunchedEffect(character.id) {
        cachedArtwork = ArcCharacters.cardProfile(context, character)?.image
        portrait = ArcRemotePortraits.portrait(context, character.id)
    }
    Column(modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onOpen(character.id) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(58.dp).clip(CircleShape).background(InkShelf2Colors.SurfaceRaised),
            contentAlignment = Alignment.Center) {
            Text(character.name.split(' ', '-').filter { it.isNotBlank() }.take(2)
                .joinToString("") { it.take(1).uppercase(Locale.ROOT) },
                color = InkShelf2Colors.AccentLight, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            val art = portrait?.takeUnless { portraitFailed } ?: cachedArtwork
            if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop, onError = { if (art == portrait) portraitFailed = true })
        }
        Text(character.name, color = InkShelf2Colors.Text, textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Only composed cards look up disk/cache entries. No event artwork requests are triggered here. */
@Composable
internal fun rememberArcSearchGuideArtwork(guide: ArcSearchGuideCard?): String? {
    val context = LocalContext.current
    return remember(context, guide) {
        guide?.let { card -> resolveArcSearchGuideArtwork(card) { InkShelf2GuidesData.cachedEventCover(context, it) } }
    }
}

internal fun resolveArcSearchGuideArtwork(guide: ArcSearchGuideCard, cachedCover: (InkShelf2Guide) -> String?): String? =
    guide.eventGuide?.let(cachedCover) ?: guide.artwork

@Composable
internal fun ArcSearchGuideTile(guide: ArcSearchGuideCard, modifier: Modifier, onOpen: (ArcSearchGuideCard) -> Unit) {
    val artwork = rememberArcSearchGuideArtwork(guide)
    Column(modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onOpen(guide) },
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2.2f).clip(RoundedCornerShape(8.dp))
            .background(InkShelf2Colors.SurfaceRaised), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.AutoStories, null, tint = InkShelf2Colors.AccentLight)
            if (!artwork.isNullOrBlank()) AsyncImage(artwork, null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
        }
        Text(guide.title, color = InkShelf2Colors.Text, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(guide.subtitle, color = InkShelf2Colors.Muted, fontSize = 10.sp,
            lineHeight = 12.sp, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ArcSearchBrowseTile(title: String, modifier: Modifier, artwork: String?, onOpen: () -> Unit) {
    Box(modifier.heightIn(min = 78.dp).clip(RoundedCornerShape(10.dp))
        .background(InkShelf2Colors.SurfaceRaised).clickable(role = Role.Button, onClick = onOpen)
        .padding(12.dp)) {
        if (!artwork.isNullOrBlank()) AsyncImage(artwork, null,
            Modifier.align(Alignment.BottomEnd).size(48.dp).clip(RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Crop, alpha = 0.72f)
        Text(title, color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(end = if (artwork == null) 0.dp else 34.dp))
    }
}
