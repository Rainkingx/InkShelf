package eu.kanade.tachiyomi.ui.inkshelf.shell

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlin.math.abs

internal enum class ArcThemePart(val label: String, val preferenceKey: String) {
    HEADER_BACKGROUND("Header background", "custom_header_background"),
    HEADER_TEXT("Header text", "custom_header_text"),
    PRIMARY_BUTTON("Main buttons", "custom_main_button"),
    SECONDARY_BUTTON("Secondary buttons", "custom_secondary_button"),
    CARDS("Cards and panels", "custom_cards"),
    ;

    fun default(palette: InkShelf2Palette): Color = when (this) {
        HEADER_BACKGROUND -> palette.background
        HEADER_TEXT -> palette.text
        PRIMARY_BUTTON -> palette.accent
        SECONDARY_BUTTON -> palette.surfaceRaised
        CARDS -> palette.surface
    }
}

internal fun arcContrast(one: Color, other: Color): Float {
    val a = one.luminance()
    val b = other.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

/** Keep the chosen hue where possible, adjusting its brightness only as needed. */
internal fun arcReadable(chosen: Color, background: Color): Color {
    val opaque = chosen.copy(alpha = 1f)
    if (arcContrast(opaque, background) >= 4.5f) return opaque
    val target = if (arcContrast(Color.Black, background) >= arcContrast(Color.White, background))
        Color.Black else Color.White
    for (step in 1..20) {
        val tinted = lerp(opaque, target, step / 20f)
        if (arcContrast(tinted, background) >= 4.5f) return tinted
    }
    return target
}

/** Shell cards inherit the page's body-text colour; keep their contrast compatible. */
internal fun arcCardSurface(selected: Color, page: Color): Color = arcReadable(
    selected,
    if (page.luminance() > 0.35f) Color(0xFF24212B) else Color(0xFFFBF8FF),
)

internal data class ArcCoverColours(val accent: Color, val highlight: Color, val base: Color) {
    fun background(light: Boolean): Color =
        lerp(if (light) Color.White else Color(0xFF0E0D13), base, if (light) 0.09f else 0.22f)

    fun style(light: Boolean): Map<ArcThemePart, Color> {
        val page = background(light)
        val header = lerp(page, highlight, if (light) 0.27f else 0.35f)
        return mapOf(
            ArcThemePart.HEADER_BACKGROUND to header,
            ArcThemePart.HEADER_TEXT to arcReadable(highlight, header),
            ArcThemePart.PRIMARY_BUTTON to accent,
            ArcThemePart.SECONDARY_BUTTON to lerp(page, highlight, 0.35f),
            ArcThemePart.CARDS to lerp(page, base, 0.18f),
        )
    }
}

internal fun arcCoverColours(swatches: List<Int>): ArcCoverColours? {
    val colours = swatches.distinct().map { Color(it).copy(alpha = 1f) }
    val base = colours.firstOrNull() ?: return null
    fun chroma(c: Color) = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
    fun distance(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
    val accent = colours.firstOrNull { chroma(it) >= 0.20f && it.luminance() >= 0.11f }
        ?: colours.maxByOrNull { chroma(it) } ?: base
    val highlight = colours.firstOrNull { it != accent && chroma(it) >= 0.19f && distance(accent, it) >= 0.44f }
        ?: lerp(accent, Color.White, 0.42f)
    return ArcCoverColours(accent, highlight, base)
}

/** Reuse ARC's normal image loader; bound the decode and don't persist the artwork. */
internal suspend fun extractArcCoverColours(context: Context, model: Any): ArcCoverColours? {
    val result = context.imageLoader.execute(
        ImageRequest.Builder(context)
            .data(model)
            .size(128, 176)
            .allowHardware(false)
            .build(),
    ) as? SuccessResult ?: return null
    val drawable = result.drawable
    val width = drawable.intrinsicWidth.coerceIn(1, 128)
    val height = drawable.intrinsicHeight.coerceIn(1, 176)
    val bitmap = drawable.toBitmap(width, height)
    val palette = Palette.from(bitmap).clearFilters().maximumColorCount(14).generate()
    return arcCoverColours(palette.swatches.sortedByDescending { it.population }.map { it.rgb })
}
