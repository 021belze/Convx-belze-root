package com.convx.music.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.convx.music.ui.component.NavBarMaterialTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan224SimplifiedThemePolicyTest {

    @Test
    fun `resolveCuratedBackgroundColor accepts only polarity-matching curated presets and drops legacy free colors`() {
        for (preset in LoopinThemeCatalog.LightPresets) {
            assertEquals(preset.background, resolveCuratedBackgroundColor(preset.background.toArgb(), isDark = false))
            assertNull("Light preset ${preset.name} must not leak into Dark Mode", resolveCuratedBackgroundColor(preset.background.toArgb(), isDark = true))
        }
        for (preset in LoopinThemeCatalog.DarkPresets) {
            assertEquals(preset.background, resolveCuratedBackgroundColor(preset.background.toArgb(), isDark = true))
            assertNull("Dark preset ${preset.name} must not leak into Light Mode", resolveCuratedBackgroundColor(preset.background.toArgb(), isDark = false))
        }

        // Unset & legacy arbitrary green/purple backgrounds fall back cleanly to Convx Default (null)
        assertNull(resolveCuratedBackgroundColor(0, isDark = false))
        assertNull(resolveCuratedBackgroundColor(0, isDark = true))
        assertNull(resolveCuratedBackgroundColor(0xFF1B5E20.toInt(), isDark = false))
        assertNull(resolveCuratedBackgroundColor(0xFF1B5E20.toInt(), isDark = true))
    }

    @Test
    fun `appleSurfaces appleLightSurfaces and pureBlack neutralize surfaceTint and M3 pink containers`() {
        val pinkSeed = Color(0xFFFFB0C0)
        val darkSeeded = darkColorScheme(
            secondaryContainer = pinkSeed,
            tertiaryContainer = pinkSeed,
            surfaceTint = pinkSeed,
        )
        val lightSeeded = lightColorScheme(
            secondaryContainer = pinkSeed,
            tertiaryContainer = pinkSeed,
            surfaceTint = pinkSeed,
        )

        val darkApple = darkSeeded.appleSurfaces()
        assertEquals(Color.Transparent, darkApple.surfaceTint)
        assertNotEquals(pinkSeed, darkApple.secondaryContainer)
        assertNotEquals(pinkSeed, darkApple.tertiaryContainer)

        val lightApple = lightSeeded.appleLightSurfaces()
        assertEquals(Color.Transparent, lightApple.surfaceTint)
        assertNotEquals(pinkSeed, lightApple.secondaryContainer)
        assertNotEquals(pinkSeed, lightApple.tertiaryContainer)

        val oled = darkApple.pureBlack(true)
        assertEquals(Color.Black, oled.background)
        assertEquals(Color.Transparent, oled.surfaceTint)
        assertNotEquals(pinkSeed, oled.secondaryContainer)
    }

    @Test
    fun `applyCuratedBackground Pure White keeps cards and BottomSheet separated from canvas`() {
        val pureWhiteScheme = lightColorScheme().appleLightSurfaces().applyCuratedBackground(Color.White)
        assertEquals(Color.White, pureWhiteScheme.background)
        assertNotEquals(Color.White, pureWhiteScheme.surfaceContainer)
        assertNotEquals(Color.White, pureWhiteScheme.surfaceContainerHigh)
        assertEquals(Color.Transparent, pureWhiteScheme.surfaceTint)
    }

    @Test
    fun `applyAccentIcons tints primary only while preserving neutral text and high onPrimary contrast`() {
        val appleBlue = Color(0xFF007AFF)
        val teal = Color(0xFF32ADE6)

        val darkBase = darkColorScheme().appleSurfaces()
        val darkBlue = darkBase.applyAccentIcons(appleBlue, dark = true)
        assertEquals(darkBase.onSurface, darkBlue.onSurface)
        assertEquals(darkBase.onSurfaceVariant, darkBlue.onSurfaceVariant)
        assertEquals(darkBase.secondary, darkBlue.secondary)
        assertEquals(darkBase.surfaceContainerHigh, darkBlue.surfaceContainerHigh)
        assertNotEquals(darkBase.primary, darkBlue.primary)
        assertTrue(
            "Dark Blue primary/onPrimary contrast must be >= 4.5:1",
            colorContrastRatio(darkBlue.onPrimary.toArgb(), darkBlue.primary.toArgb()) >= 4.5,
        )

        val darkTeal = darkBase.applyAccentIcons(teal, dark = true)
        assertTrue(
            "Dark Teal primary/onPrimary contrast must be >= 4.5:1",
            colorContrastRatio(darkTeal.onPrimary.toArgb(), darkTeal.primary.toArgb()) >= 4.5,
        )

        val lightBase = lightColorScheme().appleLightSurfaces()
        val lightBlue = lightBase.applyAccentIcons(appleBlue, dark = false)
        assertEquals(lightBase.onSurface, lightBlue.onSurface)
        assertEquals(lightBase.onSurfaceVariant, lightBlue.onSurfaceVariant)
        assertEquals(lightBase.secondary, lightBlue.secondary)
        assertTrue(
            "Light Blue primary/onPrimary contrast must be >= 4.5:1",
            colorContrastRatio(lightBlue.onPrimary.toArgb(), lightBlue.primary.toArgb()) >= 4.5,
        )
    }

    @Test
    fun `accentTextColor keeps all curated icon accents readable in NavBarMaterialTokens on Light and Dark`() {
        for (preset in LoopinThemeCatalog.AccentPresets) {
            val tunedDark = accentTextColor(preset.color, dark = true)
            val navDark = NavBarMaterialTokens.resolveNavBarSurfaceColors(
                useGlass = false,
                solidSurfaceColor = Color(0xFF1C1C1E),
                surfaceTintColor = Color.Unspecified,
                surfaceOpacity = 0.5f,
                fallbackBackgroundLuminance = 0.01f,
                customPuckColor = Color.Unspecified,
                configuredPuckOpacity = 0.2f,
                baseContentColor = Color.White,
                accentColor = tunedDark,
            )
            assertEquals("Dark navbar should preserve accent ${preset.name}", tunedDark, navDark.selectedContentColor)

            val tunedLight = accentTextColor(preset.color, dark = false)
            val navLight = NavBarMaterialTokens.resolveNavBarSurfaceColors(
                useGlass = false,
                solidSurfaceColor = Color.White,
                surfaceTintColor = Color.Unspecified,
                surfaceOpacity = 0.5f,
                fallbackBackgroundLuminance = 0.95f,
                customPuckColor = Color.Unspecified,
                configuredPuckOpacity = 0.2f,
                baseContentColor = Color(0xFF1C1C1E),
                accentColor = tunedLight,
            )
            assertEquals("Light navbar should preserve accent ${preset.name}", tunedLight, navLight.selectedContentColor)
        }
    }
}
