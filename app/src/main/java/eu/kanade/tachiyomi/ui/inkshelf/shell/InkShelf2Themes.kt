package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import eu.kanade.tachiyomi.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * InkShelf 2.0 appearance is independent from the legacy J2K theme.
 * The selected palette is snapshot state so ALL Compose destinations update immediately.
 * Only colours change: comic engines, screen layouts, extensions and reader are untouched.
 */
internal data class InkShelf2Palette(
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val accent: Color,
    val highlight: Color,
    val border: Color,
    val customStyle: Map<ArcThemePart, Color> = emptyMap(),
) {
    val isLight: Boolean get() = background.luminance() > 0.35f
    val text: Color get() = if (isLight) Color(0xFF24212B) else Color(0xFFFBF8FF)
    val muted: Color get() = if (isLight) Color(0xFF514B5C) else Color(0xFFBCB1C7)
    val onAccent: Color get() = if (isLight) Color.White else Color(0xFF08060D)
    val headerBackground: Color get() = customStyle[ArcThemePart.HEADER_BACKGROUND] ?: background
    val headerText: Color get() = if (hasCustomHeader) {
        arcReadable(customStyle[ArcThemePart.HEADER_TEXT] ?: text, headerBackground)
    } else text
    val hasCustomHeader: Boolean get() =
        customStyle.keys.any { it == ArcThemePart.HEADER_BACKGROUND || it == ArcThemePart.HEADER_TEXT }
    val primaryButton: Color? get() = customStyle[ArcThemePart.PRIMARY_BUTTON]
    val secondaryButton: Color? get() = customStyle[ArcThemePart.SECONDARY_BUTTON]
    val headingText: Color get() = customStyle[ArcThemePart.HEADER_TEXT]?.let { arcReadable(it, background) } ?: text
}

internal data class InkShelf2Preset(
    val id: String,
    val title: String,
    val description: String,
    val colors: InkShelf2Palette,
)

internal data class InkShelf2EventSkin(
    val metal: Color, val metalLight: Color, val gold: Color,
    val text: Color, val muted: Color, val energy: Color, val pulseTitle: String,
)

internal enum class ArcSignatureBackground(val label: String) {
    GEOMETRIC("Geometric"),
    FINE_GRID("Fine grid"),
    BRUSHED_METAL("Brushed metal"),
    CLEAN("Clean"),
}

internal object InkShelf2Themes {
    const val DOOM_ID = "doom_latveria"
    const val SYSTEM_ID = "system"
    // Reviewed appearance features ship in both standard and Dev builds.
    const val signatureThemesEnabled = true
    const val fineTuneEnabled = true
    // Automatic colour extraction from cover images remains experimental.
    val coverEditorEnabled: Boolean get() = BuildConfig.DEBUG && BuildConfig.FLAVOR == "dev"
    const val DEFAULT_LIGHT_ID = "spider_gwen"
    private val doomSkin = InkShelf2EventSkin(
        Color(0xFF20252B), Color(0xFF353C43), Color(0xFFC2A66D),
        Color(0xFFE5E8EB), Color(0xFFB4BDC4), Color(0xFF36E88A), "The Latverian Times",
    )
    private const val PREFS = "inkshelf_2_theme_v1"
    private const val SELECTED = "selected"
    private const val DOOM_ACTIVATED = "doom_december_2026_auto_activated"
    private const val DOOM_START = "2026-12-01"
    private const val DOOM_END = "2026-12-31"

    private fun todayUtc(): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())

    var limitedThemesVisible by mutableStateOf(false)
        private set

    // One automatic activation per installation during December. Later user
    // selections remain respected, and the edition stays available afterwards.
    fun refreshScheduledEvent(context: Context) {
        val today = todayUtc()
        limitedThemesVisible = today >= DOOM_START
        val prefs = preferences(context)
        if (today < DOOM_START || today > DOOM_END || prefs.getBoolean(DOOM_ACTIVATED, false)) return
        // An explicit system choice must not be overridden by the seasonal event.
        if (prefs.getString(SELECTED, "original") == SYSTEM_ID) {
            prefs.edit().putBoolean(DOOM_ACTIVATED, true).apply()
            return
        }
        val doom = presets.first { it.id == DOOM_ID }
        prefs.edit().putString(SELECTED, DOOM_ID).putBoolean(DOOM_ACTIVATED, true).apply()
        selectedId = DOOM_ID
        current = doom.colors
    }
    private const val CUSTOM_PRIMARY = "custom_primary"
    private const val CUSTOM_HIGHLIGHT = "custom_highlight"
    private const val CUSTOM_BACKGROUND = "custom_background"

    private fun preset(
        id: String,
        title: String,
        description: String,
        bg: Long,
        surface: Long,
        raised: Long,
        primary: Long,
        highlight: Long,
        border: Long,
    ) = InkShelf2Preset(
        id, title, description,
        InkShelf2Palette(
            Color(bg.toInt()), Color(surface.toInt()), Color(raised.toInt()),
            Color(primary.toInt()), Color(highlight.toInt()), Color(border.toInt()),
        ),
    )

    // Signature colourways are ordinary selectable themes, not seasonal events.
    // Reviewed on a phone and available in the public appearance gallery.
    val signaturePresets = listOf(
        preset(
            "signature_emerald", "Emerald & Gold", "Deep emerald · brushed gold",
            0xFF090C10, 0xFF1A2025, 0xFF30373F, 0xFF37CB7B, 0xFF80F3B3, 0xFFC2A66D,
        ),
        preset(
            "signature_midnight", "Midnight & Silver", "Midnight blue · polished silver",
            0xFF080D19, 0xFF172334, 0xFF2B394F, 0xFF6EA9F8, 0xFFA8D2FF, 0xFFB7C7DA,
        ),
        preset(
            "signature_amethyst", "Purple & Platinum", "Amethyst · cool platinum",
            0xFF100B18, 0xFF21182F, 0xFF392D48, 0xFFBA85F2, 0xFFDFC2FF, 0xFFCDD0DF,
        ),
        preset(
            "signature_crimson", "Crimson & Bronze", "Deep crimson · warm bronze",
            0xFF140B10, 0xFF281A20, 0xFF422A32, 0xFFFF8492, 0xFFFFB7BC, 0xFFCC9B73,
        ),
        preset(
            "signature_ice", "Charcoal & Ice Blue", "Graphite · frosted blue",
            0xFF0B1015, 0xFF1B252C, 0xFF303C45, 0xFF74D1EE, 0xFFB7EDFA, 0xFF91C9DC,
        ),
    )

    // Existing character IDs persist; no duplicate rows, migration or lost selection.
    val characterSignaturePresets = listOf(
        preset("iron_man", "Iron Man", "Armour red · brushed gold",
            0xFF15090C, 0xFF2C161B, 0xFF47242B, 0xFFF4777E, 0xFFFFB6AD, 0xFFD9B56F),
        preset("x_men", "X-Men", "Royal blue · golden yellow",
            0xFF080F20, 0xFF14243F, 0xFF293B5B, 0xFF74ADF9, 0xFFB4D4FF, 0xFFE4C355),
        preset("hulk", "Hulk", "Deep purple · gamma green",
            0xFF100A19, 0xFF251630, 0xFF3C284E, 0xFF80D866, 0xFFC1F49F, 0xFFD19EF0),
        preset("batman", "Batman", "Graphite · antique gold",
            0xFF08090D, 0xFF1B1D23, 0xFF333640, 0xFFE2B93F, 0xFFF8DD87, 0xFFC4A467),
        preset("spider_man", "Spider-Man", "Midnight blue · crimson",
            0xFF090F20, 0xFF18243C, 0xFF2B3551, 0xFFF47782, 0xFFFFA7B1, 0xFFEF8791),
        preset("wolverine", "Wolverine", "Midnight · amber yellow",
            0xFF080F1C, 0xFF142338, 0xFF2C3D55, 0xFFE9B74A, 0xFFFFDF93, 0xFFCBAB63),
        preset("venom", "Venom", "Jet black · polished silver",
            0xFF050609, 0xFF17191F, 0xFF2B3039, 0xFFBCC6D1, 0xFFE6EBF0, 0xFFADB8C5),
        preset("green_lantern", "Green Lantern", "Black · emerald energy",
            0xFF07110D, 0xFF14251E, 0xFF293D34, 0xFF64DE9D, 0xFFB5F6CC, 0xFF91CCA6),
        preset("god_emperor_doom", "God Emperor Doom", "Porcelain white · champagne gold",
            0xFFFCFBF7, 0xFFF5F0E4, 0xFFECE5D5, 0xFF79591F, 0xFF88672C, 0xFF8B671F),
        preset("moon_knight", "Moon Knight", "Ivory · brushed silver",
            0xFFFAFAF5, 0xFFF2F2ED, 0xFFE4E6E8, 0xFF505D6B, 0xFF525C68, 0xFF536171),
        preset("fantastic_four", "Fantastic Four", "Ice white · cobalt & silver",
            0xFFFFFFFF, 0xFFF0F7FF, 0xFFE3EFFC, 0xFF1763B5, 0xFF2256A3, 0xFF4E6784),
        preset("spider_gwen", "Spider-Gwen", "Porcelain · pink & turquoise",
            0xFFFFFFFF, 0xFFFFF3F8, 0xFFF9E7F0, 0xFFB31861, 0xFFA52164, 0xFF00756F),
        preset("storm", "Storm", "Pearl white · violet & gold",
            0xFFFAF9F6, 0xFFF5F1FA, 0xFFECE6F4, 0xFF6841A5, 0xFF5C3998, 0xFF84601A),
        preset("captain_america", "Captain America", "White · navy & crimson",
            0xFFFFFFFF, 0xFFF1F5FC, 0xFFE6ECF6, 0xFF193D80, 0xFF244E91, 0xFFAD233B),
        preset("she_hulk", "She-Hulk", "White · emerald & purple",
            0xFFFFFFFF, 0xFFF1F8F1, 0xFFE4F1E6, 0xFF23743D, 0xFF246D3E, 0xFF7836A5),
    )

    fun isSignature(id: String): Boolean = signaturePresets.any { it.id == id }

    fun defaultSignatureBackground(id: String): ArcSignatureBackground = when (id) {
        "iron_man", "wolverine", "moon_knight", "venom" -> ArcSignatureBackground.BRUSHED_METAL
        "x_men", "spider_man", "fantastic_four", "captain_america" -> ArcSignatureBackground.FINE_GRID
        "god_emperor_doom", "spider_gwen" -> ArcSignatureBackground.CLEAN
        else -> ArcSignatureBackground.GEOMETRIC
    }

    fun resolveSignatureBackground(id: String, stored: String?): ArcSignatureBackground =
        ArcSignatureBackground.entries.firstOrNull { it.name == stored } ?: defaultSignatureBackground(id)

    private val signatureSkins = (signaturePresets + characterSignaturePresets).associate { preset ->
        val palette = preset.colors
        preset.id to (palette to InkShelf2EventSkin(
            palette.surface, palette.surfaceRaised, palette.border,
            if (palette.isLight) Color(0xFF26252A) else Color(0xFFE5E8EB),
            if (palette.isLight) Color(0xFF57525C) else Color(0xFFB4BDC4),
            palette.accent, "The Pulse",
        ))
    }

    fun signatureSkinFor(id: String, palette: InkShelf2Palette): InkShelf2EventSkin? {
        val entry = signatureSkins[id] ?: return null
        return if (entry.first == palette) entry.second else null
    }

    private val standardPresets = listOf(
        preset(
            "original", "ARC Original", "Signature purple & black",
            0xFF08060D, 0xFF150E21, 0xFF21132D, 0xFFB72AF2, 0xFFE169F7, 0xFF744686,
        ),
        preset(
            "iron_man", "Iron Man", "Armour red & gold",
            0xFF140A0C, 0xFF231114, 0xFF35191B, 0xFFE24A43, 0xFFF8C642, 0xFF87512D,
        ),
        preset(
            "x_men", "X-Men", "Mutant yellow & blue",
            0xFF080F20, 0xFF111D36, 0xFF192B4D, 0xFF377CF4, 0xFFFFCF31, 0xFF566D9E,
        ),
        preset(
            "hulk", "Hulk", "Gamma green & purple",
            0xFF100A19, 0xFF1B1026, 0xFF28153A, 0xFF6BCD47, 0xFFBE83ED, 0xFF5D4580,
        ),
        preset(
            "batman", "Batman", "Gotham black & gold",
            0xFF08090D, 0xFF15171D, 0xFF23252E, 0xFFE2B93F, 0xFFFFDC61, 0xFF6D6450,
        ),
        preset(
            "spider_man", "Spider-Man", "Web-slinger red & blue",
            0xFF090F20, 0xFF151B32, 0xFF1D2B49, 0xFFE84B51, 0xFF5394FF, 0xFF6B527F,
        ),
        preset(
            DOOM_ID, "Doom — Reign of Latveria", "December special · Emerald runes & cinematic opening",
            0xFF090C10, 0xFF1A2025, 0xFF30373F, 0xFF37CB7B, 0xFF80F3B3, 0xFF68747D,
        ),
        preset(
            "amoled", "AMOLED Black", "Pure black & electric violet",
            0xFF000000, 0xFF0D0A12, 0xFF17101E, 0xFFAE48F4, 0xFFE68AFF, 0xFF513762,
        ),
        preset(
            "spider_gwen", "Spider-Gwen", "White, pink & turquoise",
            0xFFFFFFFF, 0xFFFFF3F8, 0xFFF9E7F0, 0xFFC21869, 0xFF007773, 0xFFE1B7CB,
        ),
        preset(
            "fantastic_four", "Fantastic Four", "Ice white & electric blue",
            0xFFFFFFFF, 0xFFF0F7FF, 0xFFE3EFFC, 0xFF1763B5, 0xFF2256A3, 0xFFB5CBE5,
        ),
        preset(
            "moon_knight", "Moon Knight", "Ivory, silver & charcoal",
            0xFFFAFAF5, 0xFFF2F2ED, 0xFFE4E6E8, 0xFF505D6B, 0xFF525C68, 0xFFC4C8CD,
        ),
        preset(
            "captain_america", "Captain America", "White, navy & crimson",
            0xFFFFFFFF, 0xFFF1F5FC, 0xFFE6ECF6, 0xFF193D80, 0xFFB82038, 0xFFB9C7E2,
        ),
        preset(
            "storm", "Storm", "Pearl white, gold & violet",
            0xFFFAF9F6, 0xFFF5F1FA, 0xFFECE6F4, 0xFF6841A5, 0xFF806000, 0xFFD1C4DF,
        ),
        preset(
            "she_hulk", "She-Hulk", "White, emerald & purple",
            0xFFFFFFFF, 0xFFF1F8F1, 0xFFE4F1E6, 0xFF23743D, 0xFF7836A5, 0xFFB8D4BE,
        ),
    )

    val presets = if (signatureThemesEnabled) {
        val byId = characterSignaturePresets.associateBy { it.id }
        standardPresets.map { byId[it.id] ?: it } +
            characterSignaturePresets.filter { character -> standardPresets.none { it.id == character.id } } +
            signaturePresets
    } else standardPresets

    fun systemPalette(uiMode: Int): InkShelf2Palette =
        if (uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) original
        else presets.first { it.id == DEFAULT_LIGHT_ID }.colors

    fun updateSystem(uiMode: Int) {
        if (selectedId == SYSTEM_ID) current = systemPalette(uiMode)
    }

    val original: InkShelf2Palette get() = presets.first().colors

    var current by mutableStateOf(original)
        private set

    var selectedId by mutableStateOf("original")
        private set

    val eventSkin: InkShelf2EventSkin?
        get() = if (selectedId == DOOM_ID && current == presets.first { it.id == DOOM_ID }.colors)
            doomSkin else null

    // The event skin remains exclusive to Doom: greetings, loading rune and
    // Latverian content must not follow the reusable metallic styling.
    val metallicSkin: InkShelf2EventSkin?
        get() = eventSkin ?: if (signatureThemesEnabled) signatureSkinFor(selectedId, current) else null

    var signatureBackground by mutableStateOf(ArcSignatureBackground.GEOMETRIC)
        private set

    private fun restoreSignatureBackground(context: Context) {
        signatureBackground = resolveSignatureBackground(selectedId,
            preferences(context).getString("signature_background_" + selectedId, null))
    }

    fun selectSignatureBackground(context: Context, background: ArcSignatureBackground) {
        if (!signatureThemesEnabled || signatureSkinFor(selectedId, current) == null) return
        preferences(context).edit().putString("signature_background_" + selectedId, background.name).apply()
        signatureBackground = background
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun customColor(context: Context, key: String, fallback: Color): Color {
        val stored = preferences(context).getInt(key, fallback.toArgb())
        return Color(stored)
    }

    fun savedCustom(context: Context): InkShelf2Palette = custom(
        customColor(context, CUSTOM_PRIMARY, original.accent),
        customColor(context, CUSTOM_HIGHLIGHT, original.highlight),
        customColor(context, CUSTOM_BACKGROUND, original.background),
        if (fineTuneEnabled) {
            val prefs = preferences(context)
            ArcThemePart.entries.mapNotNull { part ->
                val key = part.preferenceKey
                if (prefs.contains(key)) part to Color(prefs.getInt(key, 0)) else null
            }.toMap()
        } else emptyMap(),
    )

    fun custom(
        primary: Color,
        secondary: Color,
        bg: Color,
        style: Map<ArcThemePart, Color> = emptyMap(),
    ): InkShelf2Palette {
        val card = style[ArcThemePart.CARDS]
        return InkShelf2Palette(
            background = bg,
            surface = card?.let { arcCardSurface(it, bg) } ?: lerp(bg, primary, 0.11f).copy(alpha = 1f),
            surfaceRaised = card?.let {
                arcCardSurface(lerp(it, primary, 0.12f), bg)
            } ?: lerp(bg, primary, 0.19f).copy(alpha = 1f),
            accent = primary,
            highlight = secondary,
            border = lerp(bg, secondary, 0.48f).copy(alpha = 1f),
            customStyle = style.toMap(),
        )
    }

    fun restore(context: Context) {
        refreshScheduledEvent(context)
        val requested = preferences(context).getString(SELECTED, "original").orEmpty()
        val chosen = when (requested) {
            "custom" -> savedCustom(context)
            SYSTEM_ID -> systemPalette(context.resources.configuration.uiMode)
            else -> presets.firstOrNull { it.id == requested }?.colors ?: original
        }
        selectedId = if (requested == "custom" || requested == SYSTEM_ID || presets.any { it.id == requested }) requested else "original"
        current = chosen
        restoreSignatureBackground(context)
    }

    fun hasSavedCustom(context: Context): Boolean =
        preferences(context).contains(CUSTOM_PRIMARY)

    fun select(context: Context, id: String) {
        if (id == DOOM_ID && !limitedThemesVisible) return
        if (id == SYSTEM_ID) {
            preferences(context).edit().putString(SELECTED, SYSTEM_ID).apply()
            selectedId = SYSTEM_ID
            current = systemPalette(context.resources.configuration.uiMode)
            return
        }
        if (id == "custom") {
            if (!hasSavedCustom(context)) return
            preferences(context).edit().putString(SELECTED, "custom").apply()
            selectedId = "custom"
            current = savedCustom(context)
            return
        }
        val chosen = presets.firstOrNull { it.id == id } ?: return
        preferences(context).edit().putString(SELECTED, chosen.id).apply()
        selectedId = chosen.id
        current = chosen.colors
        restoreSignatureBackground(context)
    }

    /** Unsaved editor changes affect only the running Compose preview. */
    fun previewCustom(primary: Color, secondary: Color, background: Color, style: Map<ArcThemePart, Color>) {
        current = custom(primary, secondary, background, style)
    }

    fun saveCustom(
        context: Context, primary: Color, secondary: Color, background: Color, style: Map<ArcThemePart, Color>,
    ) {
        val editor = preferences(context).edit()
            .putInt(CUSTOM_PRIMARY, primary.toArgb())
            .putInt(CUSTOM_HIGHLIGHT, secondary.toArgb())
            .putInt(CUSTOM_BACKGROUND, background.toArgb())
            .putString(SELECTED, "custom")
        if (fineTuneEnabled) ArcThemePart.entries.forEach { part ->
            val colour = style[part]
            if (colour == null) editor.remove(part.preferenceKey)
            else editor.putInt(part.preferenceKey, colour.toArgb())
        }
        editor.apply()
        selectedId = "custom"
        current = custom(primary, secondary, background, style)
    }
}
