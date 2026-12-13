package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import eu.kanade.tachiyomi.BuildConfig

internal enum class ArcAchievementSection(val label: String) {
    FIRSTS("Firsts"),
    EVENTS("Events"),
    READING("Reading Challenges"),
    CHARACTER_STORIES("Character Stories"),
}

internal enum class ArcCollectibleCover(val key: String, val title: String, val requirement: String, asset: String) {
    HULK("hulk_smash_v1", "Hulk Smash!", "Read all 7 Essential issues of World War Hulk.", "hulk"),
    COLLECTION("collection_v1", "The Collection Begins", "Add your first comic to the Library.", "collection"),
    EDITOR("editor_v1", "Editor-in-Chief", "Create an event and add its first issue.", "editor"),
    MAIN_EVENT("main_event_v1", "The Main Event", "Finish the Essential reading order for an event.", "main_event"),
    OFFLINE("take_it_offline_v1", "Take It Offline", "Finish downloading an issue.", "offline"),
    ORIGIN("origin_story_v1", "Origin Story", "Finish reading an issue.", "origin"),
    WOLVERINE("snikt_v1", "SNIKT! SNIKT!", "Wolverine (1982) #1–4", "wolverine"),
    BATMAN("i_am_the_night_v1", "I Am the Night", "Batman: Year One • 4 parts", "batman"),
    DREDD("i_am_the_law_v1", "I Am the Law", "America: Megazine 1.01–1.07", "dredd"),
    HELLBOY("right_hand_of_doom_v1", "Right Hand of Doom", "Hellboy: Seed of Destruction #1–4", "hellboy"),
    INVINCIBLE("family_matters_v1", "Family Matters", "Invincible (2003) #1–4", "invincible"),
    HALO("anyone_could_have_done_it_v1", "Anyone Could Have Done It", "Halo Jones: Book One • 2000 AD #376–385", "halo"),
    LONG_WAY("long_way_round_v1", "The Long Way Round", "Read a supported Complete event, including tie-ins.", "round"),
    ACROSS("across_multiverse_v1", "Across the Multiverse", "Finish verified stories from Marvel, DC and Dark Horse.", "across"),
    VAULT("back_from_vault_v1", "Back From the Vault", "Move an eligible started series off On Hold, then finish it.", "vault"),
    SHORT_BOX("short_box_v1", "Short Box", "Finish three eligible miniseries of six issues or fewer.", "short"),
    CAP("i_can_do_this_all_day_v1", "I Can Do This All Day", "Captain America: Man Out of Time #1–5", "cap"),
    IRON("i_am_iron_man_v1", "I Am Iron Man", "Extremis • The Invincible Iron Man (2004) #1–6", "iron"),
    SUPERMAN("look_up_v1", "Look Up", "Superman For All Seasons (1998) #1–4", "superman"),
    WONDER("great_hera_v1", "Great Hera!", "Wonder Woman: Dead Earth (2019) #1–4", "wonder"),
    KLAUS("i_see_dead_people_v1", "I See Dead People", "You Look Like Death (2020) #1–6", "klaus"),
    SPAWN("back_from_hell_v1", "Back From Hell", "Spawn (1992) • First four issues", "spawn"),
    ;

    val section get() = when (this) {
        COLLECTION, ORIGIN, OFFLINE, EDITOR -> ArcAchievementSection.FIRSTS
        MAIN_EVENT, HULK, LONG_WAY -> ArcAchievementSection.EVENTS
        ACROSS, VAULT, SHORT_BOX -> ArcAchievementSection.READING
        WOLVERINE, BATMAN, DREDD, HELLBOY, INVINCIBLE, HALO, CAP, IRON, SUPERMAN, WONDER, KLAUS, SPAWN -> ArcAchievementSection.CHARACTER_STORIES
    }

    val artwork = "file:///android_asset/arc_" + asset + "_achievement_v1.webp"

    companion object {
        fun get(key: String?) = entries.firstOrNull { it.key == key }
        fun forSeries(challenge: ArcSeriesAchievement) = when (challenge) {
            ArcSeriesAchievement.WOLVERINE -> WOLVERINE
            ArcSeriesAchievement.BATMAN -> BATMAN
            ArcSeriesAchievement.DREDD -> DREDD
            ArcSeriesAchievement.HELLBOY -> HELLBOY
            ArcSeriesAchievement.INVINCIBLE -> INVINCIBLE
            ArcSeriesAchievement.HALO -> HALO
            ArcSeriesAchievement.CAP -> CAP
            ArcSeriesAchievement.IRON -> IRON
            ArcSeriesAchievement.SUPERMAN -> SUPERMAN
            ArcSeriesAchievement.WONDER -> WONDER
            ArcSeriesAchievement.KLAUS -> KLAUS
            ArcSeriesAchievement.SPAWN -> SPAWN
        }
        fun seriesFor(cover: ArcCollectibleCover) = ArcSeriesAchievement.entries.firstOrNull { forSeries(it) == cover }
    }
}

internal fun visibleArcAchievementSections(
    earned: Set<ArcCollectibleCover>,
    filter: String,
): Map<ArcAchievementSection, List<ArcCollectibleCover>> {
    val visible = ArcCollectibleCover.entries.filter {
        when (filter) {
            "Earned" -> it in earned
            "Locked" -> it !in earned
            else -> true
        }
    }.groupBy { it.section }
    return ArcAchievementSection.entries.mapNotNull { section ->
        visible[section]?.let { section to it }
    }.toMap()
}

internal object ArcAchievementShelf {
    val enabled = BuildConfig.DEBUG && BuildConfig.FLAVOR == "dev"
    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("arc_achievement_covers_v1", Context.MODE_PRIVATE)

    fun earned(context: Context): Set<ArcCollectibleCover> =
        ArcCollectibleCover.entries.filterTo(mutableSetOf()) { prefs(context).getBoolean(it.key, false) }

    fun recordEarned(context: Context, covers: List<ArcCollectibleCover>) {
        val edit = prefs(context).edit()
        covers.forEach { edit.putBoolean(it.key, true).remove("pending_" + it.key) }
        edit.apply()
    }

    // Download and reader workers may finish while the ARC shell is paused or closed.
    // Persist one boolean per cover; do not store a comic title, path or reading history.
    fun recordSignal(context: Context, cover: ArcCollectibleCover) {
        if (!enabled) return
        val prefs = prefs(context)
        val pending = "pending_" + cover.key
        if (!prefs.getBoolean(cover.key, false) && !prefs.getBoolean(pending, false)) {
            prefs.edit().putBoolean(pending, true).apply()
        }
    }

    fun pending(context: Context): List<ArcCollectibleCover> {
        val prefs = prefs(context)
        return ArcCollectibleCover.entries.filter {
            prefs.getBoolean("pending_" + it.key, false) && !prefs.getBoolean(it.key, false)
        }
    }

    fun listenForSignals(context: Context, callback: () -> Unit): () -> Unit {
        val prefs = prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key?.startsWith("pending_") == true) callback()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /**
     * Store only bounded recipe keys, not reading history or source URLs. A
     * second source for the same story cannot count as another miniseries.
     */
    @Synchronized
    fun finishStory(context: Context, story: ArcSeriesAchievement): Set<ArcCollectibleCover> {
        if (!enabled || story.miniPublisher == null) return emptySet()
        val prefs = prefs(context)
        val previous = prefs.getStringSet("finished_verified_minis_v1", emptySet()).orEmpty()
        val stories = previous + story.name
        if (story.name !in previous) prefs.edit().putStringSet("finished_verified_minis_v1", stories).apply()
        return ArcAchievementRequirements.readingGoals(ArcSeriesAchievement.entries.filter { it.name in stories }.toSet())
    }

    fun wasOnHold(context: Context, mangaId: Long, story: ArcSeriesAchievement) =
        enabled && prefs(context).getBoolean("vault_paused_v1_${mangaId}_${story.name}", false)

    fun rememberOnHold(context: Context, mangaId: Long, story: ArcSeriesAchievement) {
        if (enabled && story.miniPublisher != null && !wasOnHold(context, mangaId, story)) {
            prefs(context).edit().putBoolean("vault_paused_v1_${mangaId}_${story.name}", true).apply()
        }
    }

    fun showLogoHint(context: Context) = !prefs(context).getBoolean("logo_hint_seen", false)
    fun dismissLogoHint(context: Context) {
        prefs(context).edit().putBoolean("logo_hint_seen", true).apply()
    }
}

@Composable
internal fun ArcAchievementsScreen(
    padding: PaddingValues,
    earned: Set<ArcCollectibleCover>,
    previewCount: Int?,
    openingCover: ArcCollectibleCover?,
    onBack: () -> Unit,
    onReadChallenge: (ArcCollectibleCover) -> Unit,
    onPreview: (Int?) -> Unit,
) {
    val shownEarned = when (previewCount) {
        null -> earned
        ArcAchievementRequirements.HULK_COUNT -> earned + ArcCollectibleCover.HULK
        else -> earned - ArcCollectibleCover.HULK
    }
    var filter by rememberSaveable { mutableStateOf("All") }
    val visibleSections = remember(shownEarned, filter) { visibleArcAchievementSections(shownEarned, filter) }
    val columns = if (ArcCollectibleCover.entries.size >= 8 &&
        LocalConfiguration.current.screenWidthDp >= 360 && LocalDensity.current.fontScale <= 1.15f
    ) 3 else 2
    var fullCover by rememberSaveable { mutableStateOf<String?>(null) }
    ArcCollectibleCover.get(fullCover)?.takeIf { it in shownEarned }?.let {
        ArcFullCoverViewer(it.artwork, it.title) { fullCover = null }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().inkShelf2Atmosphere(),
        contentPadding = PaddingValues(
            start = 18.dp, end = 18.dp,
            top = padding.calculateTopPadding() + 10.dp,
            bottom = padding.calculateBottomPadding() + 18.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Outlined.ArrowBack, "Back", tint = InkShelf2Colors.Text)
                }
                InkShelf2PageHeading("Achievements")
            }
        }
        item(key = "cover-filters") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Earned", "Locked").forEach { option ->
                    FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option) })
                }
            }
        }
        if (visibleSections.isEmpty()) {
            item(key = "empty-filter") { Text("No covers here yet.", color = InkShelf2Colors.Muted) }
        }
        visibleSections.forEach { (section, sectionCovers) ->
            item(key = "cover-section-${section.name}") {
                Text(
                    section.label,
                    color = InkShelf2Colors.AccentLight,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(top = 6.dp).semantics { heading() },
                )
            }
            sectionCovers.chunked(columns).forEach { covers ->
                item(key = covers.first().key) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        covers.forEach { cover ->
                            val collected = cover in shownEarned
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val shape = RoundedCornerShape(12.dp)
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                                        .clip(shape)
                                        .border(1.dp, InkShelf2Colors.Border, shape)
                                        .clickable(
                                            enabled = openingCover == null,
                                            role = Role.Button,
                                            onClickLabel = if (collected) "View cover full-screen" else "Open reading challenge",
                                        ) { if (collected) fullCover = cover.key else onReadChallenge(cover) },
                                ) {
                                    ArcCollectibleArtwork(cover, Modifier.fillMaxSize(), dimmed = !collected)
                                    if (!collected) {
                                        Text(if (openingCover == cover) "Finding…" else "Locked", color = Color.White, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                                                .background(Color.Black.copy(alpha = 0.84f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 8.dp, vertical = 5.dp))
                                    }
                                }
                                Text(cover.title, color = InkShelf2Colors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(if (collected) "Collected" else cover.requirement,
                                    color = InkShelf2Colors.Muted, fontSize = 12.sp)
                            }
                        }
                        repeat(columns - covers.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().background(InkShelf2Colors.SurfaceRaised, RoundedCornerShape(12.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Dev preview", color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.Bold)
                Text("Simulated progress only. No comics or earned covers are changed.",
                    color = InkShelf2Colors.Muted, fontSize = 13.sp)
                previewCount?.let { Text("Preview: ${it} of 7", color = InkShelf2Colors.Text) }
                InkShelf2ActionButton("Preview 6 of 7", onClick = { onPreview(6) }, outlined = true)
                InkShelf2ActionButton("Preview Hulk unlock", onClick = { onPreview(7) })
                if (previewCount != null) {
                    InkShelf2ActionButton("Reset preview", onClick = { onPreview(null) }, outlined = true)
                }
            }
        }
    }
}

@Composable
private fun ArcCollectibleArtwork(cover: ArcCollectibleCover, modifier: Modifier, dimmed: Boolean = false) {
    val muted = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.12f) }) }
    AsyncImage(
        model = cover.artwork,
        contentDescription = cover.title,
        modifier = modifier,
        contentScale = ContentScale.Fit,
        alpha = if (dimmed) 0.48f else 1f,
        colorFilter = if (dimmed) muted else null,
    )
}

@Composable
internal fun ArcCoverUnlockDialog(
    covers: List<ArcCollectibleCover>,
    preview: Boolean,
    teachLogo: Boolean,
    onClose: () -> Unit,
    onViewCovers: () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }
    val scale by animateFloatAsState(if (revealed) 1f else 0.93f, tween(260), label = "Cover reveal")
    Dialog(onDismissRequest = onClose) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(InkShelf2Colors.Surface)
                .border(1.dp, InkShelf2Colors.AccentLight, RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(if (preview) "Preview · cover unlocked" else "Cover unlocked",
                color = InkShelf2Colors.AccentLight, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            ArcCollectibleArtwork(
                covers.first(),
                Modifier.widthIn(max = 224.dp).fillMaxWidth().aspectRatio(2f / 3f)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
            )
            if (covers.size > 1) {
                Text("Also unlocked: " + covers.drop(1).joinToString { it.title },
                    color = InkShelf2Colors.Muted, fontSize = 13.sp)
            }
            InkShelf2ActionButton("View my covers", onClick = onViewCovers, modifier = Modifier.fillMaxWidth())
            if (teachLogo || preview) {
                Text("Next time, tap the ARC logo to open your covers.",
                    color = InkShelf2Colors.Muted, fontSize = 13.sp)
            }
            InkShelf2ActionButton(if (preview || covers.first() == ArcCollectibleCover.HULK) "Back to Event Details" else "Keep browsing", onClick = onClose, outlined = true,
                modifier = Modifier.fillMaxWidth())
        }
    }
}
