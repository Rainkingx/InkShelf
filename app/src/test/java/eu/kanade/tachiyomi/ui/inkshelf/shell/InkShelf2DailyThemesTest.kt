package eu.kanade.tachiyomi.ui.inkshelf.shell

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InkShelf2DailyThemesTest {
    private fun accepted(day: Int, vararg titles: String) = titles.forEach {
        assertNotNull(it, InkShelf2DailyRotation.themeReason(day, it))
    }
    private fun rejected(day: Int, vararg titles: String) = titles.forEach {
        assertNull(it, InkShelf2DailyRotation.themeReason(day, it, "superhero, fantasy, magic, cosmic, action"))
    }

    @Test fun mutantMondayRejectsUnrelatedHeroes() {
        accepted(Calendar.MONDAY, "Uncanny X-Men (1981-2011)", "Wolverine", "Storm (2024-)", "X-23")
        rejected(Calendar.MONDAY, "Batman", "The Storm Riders", "Eight Billion Genies")
    }
    @Test fun indieTuesdayRequiresRecognisedTitleOrExplicitPublisher() {
        accepted(Calendar.TUESDAY, "Eight Billion Genies (2022-)", "Saga (2012-)", "Once & Future")
        rejected(Calendar.TUESDAY, "Batman", "Superman")
        assertNotNull(InkShelf2DailyRotation.themeReason(Calendar.TUESDAY, "New Independent Title", "action, Image Comics"))
    }
    @Test fun wednesdayRequiresLatestProvenance() {
        assertNull(InkShelf2DailyRotation.themeReason(Calendar.WEDNESDAY, "New Comic (2026)"))
        assertNotNull(InkShelf2DailyRotation.themeReason(Calendar.WEDNESDAY, "New Comic", fromLatest = true))
    }
    @Test fun thursdayRequiresKnownPre2000Year() {
        accepted(Calendar.THURSDAY, "Fantastic Four (1961-1996)", "Superman (1939)", "Hellboy (1994)")
        rejected(Calendar.THURSDAY, "Fantastic Four (2025)", "Superman", "Batman (2000)")
    }
    @Test fun fantasticFridayRejectsGenericFantasyAndCosmicHeroes() {
        accepted(Calendar.FRIDAY, "Fantastic Four (1961)", "Silver Surfer", "Doctor Doom", "Future Foundation", "The Thing", "FF (2011)")
        rejected(Calendar.FRIDAY, "Doctor Strange", "Thor", "Scarlet Witch", "Black Science", "Eight Billion Genies", "Swamp Thing")
    }
    @Test fun spiderSaturdayRejectsGenericSuperheroes() {
        accepted(Calendar.SATURDAY, "Midnight Spider-Man (2026-)", "Miles Morales", "Venom", "Spider-Gwen", "Silk", "Scarlet Spider")
        rejected(Calendar.SATURDAY, "Superman", "The Ultimates", "The Silk Road")
    }
    @Test fun superSundayMatchesSupermanFamilyOnly() {
        accepted(Calendar.SUNDAY, "Superman", "Action Comics (1938-)", "Supergirl", "Super Sons", "Lois Lane")
        rejected(Calendar.SUNDAY, "Eight Billion Genies (2022-)", "Midnight Spider-Man (2026-)", "The Ultimates (2002-2004)", "Batman", "Justice League")
    }

    @Test fun coverPaletteProducesSeparateLightAndDarkStartingPoints() {
        val green = 0xFF72BD43.toInt()
        val purple = 0xFF9F52CF.toInt()
        val colours = requireNotNull(arcCoverColours(listOf(green, purple, 0xFF25222B.toInt())))
        assertEquals(Color(green), colours.accent)
        assertEquals(Color(purple), colours.highlight)
        assertTrue(colours.background(light = false).luminance() <= 0.20f)
        assertTrue(colours.background(light = true).luminance() >= 0.45f)
        for (light in listOf(true, false)) {
            val style = colours.style(light)
            assertEquals(Color(green), style[ArcThemePart.PRIMARY_BUTTON])
            assertTrue(arcContrast(requireNotNull(style[ArcThemePart.HEADER_TEXT]),
                requireNotNull(style[ArcThemePart.HEADER_BACKGROUND])) >= 4.5f)
        }
        assertNull(arcCoverColours(emptyList()))
    }

    @Test fun independentColoursKeepSurfacesAndButtonsLegible() {
        val bright = Color(0xFFF8E8B2)
        val dark = Color(0xFF10101D)
        val base = InkShelf2Themes.custom(Color.Magenta, Color.Cyan, dark)
        val style = mapOf(
            ArcThemePart.CARDS to Color.White,
            ArcThemePart.HEADER_BACKGROUND to bright,
            ArcThemePart.HEADER_TEXT to Color.Yellow,
            ArcThemePart.PRIMARY_BUTTON to Color.Green,
            ArcThemePart.SECONDARY_BUTTON to Color.Blue,
        )
        val edited = InkShelf2Themes.custom(base.accent, base.highlight, base.background, style)
        assertEquals(dark, edited.background)
        assertEquals(base.accent, edited.accent)
        assertEquals(bright, edited.headerBackground)
        assertEquals(Color.Green, edited.primaryButton)
        assertEquals(Color.Blue, edited.secondaryButton)
        assertTrue(arcContrast(edited.headerText, bright) >= 4.5f)
        assertTrue(arcContrast(edited.surface, edited.text) >= 4.5f)
        assertTrue(arcContrast(edited.surfaceRaised, edited.text) >= 4.5f)
        assertTrue(arcContrast(arcReadable(Color.Black, Color.Blue), Color.Blue) >= 4.5f)
        assertEquals(base, InkShelf2Themes.custom(base.accent, base.highlight, base.background, emptyMap()))
    }

    @Test fun signatureColourwaysAreDistinctAndLegibleWithoutDoomEventContent() {
        val presets = InkShelf2Themes.signaturePresets
        assertEquals(5, presets.size)
        assertEquals(5, presets.map { it.id }.distinct().size)
        for (preset in presets) {
            assertTrue(InkShelf2Themes.isSignature(preset.id))
            assertTrue(!preset.colors.isLight)
            val skin = requireNotNull(InkShelf2Themes.signatureSkinFor(preset.id, preset.colors))
            assertEquals("The Pulse", skin.pulseTitle)
            assertEquals(preset.colors.border, skin.gold)
            assertTrue(arcContrast(skin.text, skin.metalLight) >= 4.5f)
            assertTrue(arcContrast(skin.gold, preset.colors.background) >= 4.5f)
            assertTrue(arcContrast(preset.colors.onAccent, preset.colors.accent) >= 4.5f)
            assertTrue(arcContrast(preset.colors.onAccent, preset.colors.highlight) >= 4.5f)
            assertNull(InkShelf2Themes.signatureSkinFor(preset.id, InkShelf2Themes.original))
        }
        assertNull(InkShelf2Themes.signatureSkinFor(InkShelf2Themes.DOOM_ID, presets.first().colors))
        assertTrue(!InkShelf2Themes.isSignature(InkShelf2Themes.DOOM_ID))
    }

    @Test fun characterSignatureThemesKeepIdsAndLightAndDarkContrast() {
        val characters = InkShelf2Themes.characterSignaturePresets
        assertEquals(15, characters.size)
        if (InkShelf2Themes.signatureThemesEnabled) {
            assertEquals(InkShelf2Themes.presets.size, InkShelf2Themes.presets.map { it.id }.distinct().size)
            for (character in characters) assertEquals(character, InkShelf2Themes.presets.first { it.id == character.id })
        }
        assertEquals(characters.size, characters.map { it.id }.distinct().size)
        assertEquals(7, characters.count { it.colors.isLight })
        assertTrue(characters.first { it.id == "god_emperor_doom" }.colors.isLight)
        for (preset in characters) {
            val palette = preset.colors
            val skin = requireNotNull(InkShelf2Themes.signatureSkinFor(preset.id, palette))
            assertEquals("The Pulse", skin.pulseTitle)
            assertTrue(preset.id, arcContrast(skin.text, skin.metalLight) >= 4.5f)
            assertTrue(preset.id, arcContrast(skin.gold, palette.background) >= 4.5f)
            assertTrue(preset.id, arcContrast(skin.gold, skin.metalLight) >= 3f)
            assertTrue(preset.id, arcContrast(palette.onAccent, palette.accent) >= 4.5f)
            assertTrue(preset.id, arcContrast(palette.onAccent, palette.highlight) >= 4.5f)
            assertNull(InkShelf2Themes.signatureSkinFor(preset.id, InkShelf2Themes.original))
        }
        assertEquals(ArcSignatureBackground.CLEAN,
            InkShelf2Themes.resolveSignatureBackground("god_emperor_doom", null))
        assertEquals(ArcSignatureBackground.BRUSHED_METAL,
            InkShelf2Themes.resolveSignatureBackground("iron_man", "invalid"))
        assertEquals(ArcSignatureBackground.FINE_GRID,
            InkShelf2Themes.resolveSignatureBackground("iron_man", "FINE_GRID"))
        assertEquals(ArcSignatureBackground.GEOMETRIC,
            InkShelf2Themes.resolveSignatureBackground("signature_emerald", null))
    }
    @Test fun reviewedAppearanceFeaturesAvailableInStandardAndDev() {
        assertTrue(InkShelf2Themes.signatureThemesEnabled)
        assertTrue(InkShelf2Themes.fineTuneEnabled)
        assertEquals(5, InkShelf2Themes.presets.count { InkShelf2Themes.isSignature(it.id) })
        assertEquals(15, InkShelf2Themes.characterSignaturePresets.size)
        assertEquals(eu.kanade.tachiyomi.BuildConfig.DEBUG && eu.kanade.tachiyomi.BuildConfig.FLAVOR == "dev", InkShelf2Themes.coverEditorEnabled)
        if (eu.kanade.tachiyomi.BuildConfig.FLAVOR == "standard") assertTrue(!InkShelf2Themes.coverEditorEnabled)
    }

    @Test fun themeGalleryFiltersPreserveSelectionsAndDoNotDuplicate() {
        val presets = InkShelf2Themes.presets
        val system = InkShelf2Preset(InkShelf2Themes.SYSTEM_ID, "Follow system", "", InkShelf2Themes.original)
        val custom = InkShelf2Preset("custom", "My Custom Theme", "", InkShelf2Themes.original)
        val all = presets + listOf(system, custom)
        val light = arcThemeGalleryPresets(all, "Light")
        val dark = arcThemeGalleryPresets(all, "Dark")
        val signature = arcThemeGalleryPresets(all, "Signature")
        assertTrue(light.isNotEmpty())
        assertTrue(dark.isNotEmpty())
        assertTrue(light.all { it.colors.isLight })
        assertTrue(dark.none { it.colors.isLight })
        assertTrue(light.any { it.id == "spider_gwen" })
        assertTrue(dark.any { it.id == "iron_man" })
        assertTrue(dark.any { it.id == InkShelf2Themes.DOOM_ID })
        assertEquals(presets.filter { InkShelf2Themes.isSignature(it.id) }, signature)
        val grouped = light + dark + signature
        assertEquals(presets.size, grouped.size)
        assertEquals(presets.map { it.id }.toSet(), grouped.map { it.id }.toSet())
        assertEquals(grouped.size, grouped.map { it.id }.distinct().size)
        assertTrue(grouped.none { it.id == system.id || it.id == custom.id })
    }

}
