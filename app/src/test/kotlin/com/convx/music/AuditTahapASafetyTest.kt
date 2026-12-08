package com.convx.music

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import com.convx.music.constants.AppBackgroundColorKey
import com.convx.music.constants.AppTextColorKey
import com.convx.music.constants.AppleMusicUiKey
import com.convx.music.constants.DensityScaleKey
import com.convx.music.constants.GridColumnsOverrideKey
import com.convx.music.constants.GridSpacingKey
import com.convx.music.constants.HomeBackgroundDimKey
import com.convx.music.constants.HomeBackgroundQualityKey
import com.convx.music.constants.HomeCardCornerRadiusOverrideKey
import com.convx.music.constants.HomeGridColumnsOverrideKey
import com.convx.music.constants.HomeHeroCardHeightOverrideKey
import com.convx.music.constants.LiquidGlassGlobalEnabledKey
import com.convx.music.constants.LiquidGlassLensHeightKey
import com.convx.music.constants.LiquidGlassPlayerEnabledKey
import com.convx.music.constants.LiquidGlassSurfaceOpacityKey
import com.convx.music.constants.MiniPlayerBackgroundStyleKey
import com.convx.music.constants.PlayerBackgroundStyle
import com.convx.music.constants.PresetKeys
import com.convx.music.constants.SpeedDialColumnsOverrideKey
import com.convx.music.constants.ThumbnailCornerRadiusKey
import com.convx.music.constants.presetKeyTypes
import com.convx.music.ui.component.computeGlassPoolMarginDp
import com.convx.music.ui.component.effectiveSideBarCollapsed
import com.convx.music.ui.screens.shouldFetchAlbumCanvas
import com.convx.music.ui.theme.isPlayerBackdropLight
import com.convx.music.ui.theme.isReadableTextContrast
import com.convx.music.ui.theme.isValidFontMagicBytes
import com.convx.music.ui.utils.IosOverscrollEffect
import com.convx.music.ui.utils.computePreferredRefreshRate
import com.convx.music.utils.AppIcon
import com.convx.music.utils.preset.PresetStore
import com.dpi.DensityScaler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditTahapASafetyTest {

    @Test
    fun `presetStore clampPresetFloat rejects NaN and Infinity and clamps bounds`() {
        assertNull(PresetStore.clampPresetFloat(HomeBackgroundDimKey.name, Double.NaN))
        assertNull(PresetStore.clampPresetFloat(LiquidGlassSurfaceOpacityKey.name, Double.POSITIVE_INFINITY))
        assertNull(PresetStore.clampPresetFloat(ThumbnailCornerRadiusKey.name, Double.NEGATIVE_INFINITY))

        assertEquals(0f, PresetStore.clampPresetFloat(HomeBackgroundDimKey.name, -0.5)!!, 0.001f)
        assertEquals(1f, PresetStore.clampPresetFloat(HomeBackgroundDimKey.name, 2.5)!!, 0.001f)
        assertEquals(0f, PresetStore.clampPresetFloat(LiquidGlassSurfaceOpacityKey.name, -1.0)!!, 0.001f)
        assertEquals(1f, PresetStore.clampPresetFloat(LiquidGlassSurfaceOpacityKey.name, 5.0)!!, 0.001f)
        assertEquals(0f, PresetStore.clampPresetFloat(ThumbnailCornerRadiusKey.name, -10.0)!!, 0.001f)
        assertEquals(45f, PresetStore.clampPresetFloat(ThumbnailCornerRadiusKey.name, 999.0)!!, 0.001f)
        assertEquals(0f, PresetStore.clampPresetFloat(LiquidGlassLensHeightKey.name, -1.0)!!, 0.001f)
        assertEquals(0.8f, PresetStore.clampPresetFloat(LiquidGlassLensHeightKey.name, 2.0)!!, 0.001f)
        assertEquals(0.3f, PresetStore.clampPresetFloat(HomeBackgroundQualityKey.name, 0.05)!!, 0.001f)
        assertEquals(1f, PresetStore.clampPresetFloat(HomeBackgroundQualityKey.name, 3.0)!!, 0.001f)
        assertEquals(0.55f, PresetStore.clampPresetFloat(DensityScaleKey.name, 0.1)!!, 0.001f)
        assertEquals(1.25f, PresetStore.clampPresetFloat(DensityScaleKey.name, 3.0)!!, 0.001f)
    }

    @Test
    fun `presetStore clampPresetInt clamps grid spacing and column overrides`() {
        assertEquals(4, PresetStore.clampPresetInt(GridSpacingKey.name, -12))
        assertEquals(32, PresetStore.clampPresetInt(GridSpacingKey.name, 500))
        assertEquals(0, PresetStore.clampPresetInt(GridColumnsOverrideKey.name, -1))
        assertEquals(6, PresetStore.clampPresetInt(GridColumnsOverrideKey.name, 99))
        assertEquals(4, PresetStore.clampPresetInt(HomeGridColumnsOverrideKey.name, 42))
        assertEquals(480, PresetStore.clampPresetInt(HomeHeroCardHeightOverrideKey.name, 470))
        assertEquals(36, PresetStore.clampPresetInt(HomeCardCornerRadiusOverrideKey.name, 99))
    }

    @Test
    fun `presetKeys excludes dangerous hidden and dead keys`() {
        assertNull(PresetKeys.keyOrNull(AppleMusicUiKey.name))
        assertNull(PresetKeys.keyOrNull(LiquidGlassGlobalEnabledKey.name))
        assertNull(PresetKeys.keyOrNull(LiquidGlassPlayerEnabledKey.name))
        assertNull(PresetKeys.keyOrNull(MiniPlayerBackgroundStyleKey.name))
        assertNull(PresetKeys.keyOrNull(SpeedDialColumnsOverrideKey.name))
        assertFalse(presetKeyTypes.containsKey(AppleMusicUiKey.name))
        assertFalse(presetKeyTypes.containsKey(LiquidGlassGlobalEnabledKey.name))
        assertFalse(presetKeyTypes.containsKey(LiquidGlassPlayerEnabledKey.name))
        assertFalse(presetKeyTypes.containsKey(MiniPlayerBackgroundStyleKey.name))
        assertFalse(presetKeyTypes.containsKey(SpeedDialColumnsOverrideKey.name))
        assertNotNull(PresetKeys.keyOrNull(AppBackgroundColorKey.name))
        assertNotNull(PresetKeys.keyOrNull(AppTextColorKey.name))
        assertNotNull(PresetKeys.keyOrNull(HomeBackgroundQualityKey.name))
        assertTrue(presetKeyTypes.containsKey(AppBackgroundColorKey.name))
        assertTrue(presetKeyTypes.containsKey(AppTextColorKey.name))
        assertTrue(presetKeyTypes.containsKey(HomeBackgroundQualityKey.name))
    }

    @Test
    fun `presetStore buildUniqueAssetName does not accumulate prefixes across cycles`() {
        val first = PresetStore.buildUniqueAssetName("homeBackgroundPath", "wallpaper.jpg")
        val second = PresetStore.buildUniqueAssetName("homeBackgroundPath", first)
        val third = PresetStore.buildUniqueAssetName("homeBackgroundPath", second)
        assertEquals("homeBackgroundPath_wallpaper.jpg", first)
        assertEquals(first, second)
        assertEquals(first, third)
        assertTrue(third.length <= 100)
    }

    @Test
    fun `magic byte validators accept valid headers and reject spoofed bytes`() {
        assertTrue(isValidFontMagicBytes(byteArrayOf(0x00, 0x01, 0x00, 0x00)))
        assertTrue(isValidFontMagicBytes("OTTO".toByteArray(Charsets.US_ASCII)))
        assertFalse(isValidFontMagicBytes("<html>not a font".toByteArray(Charsets.US_ASCII)))
        assertFalse(isValidFontMagicBytes(ByteArray(0)))

        assertTrue(PresetStore.isValidMediaMagicBytes("ttf", byteArrayOf(0x00, 0x01, 0x00, 0x00)))
        assertTrue(PresetStore.isValidMediaMagicBytes("gif", "GIF89a".toByteArray(Charsets.US_ASCII)))
        assertTrue(
            PresetStore.isValidMediaMagicBytes(
                "mp4",
                byteArrayOf(0x00, 0x00, 0x00, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
            )
        )
        assertTrue(PresetStore.isValidMediaMagicBytes("webm", byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())))
        assertFalse(PresetStore.isValidMediaMagicBytes("mp4", "not-mp4".toByteArray(Charsets.US_ASCII)))
        assertFalse(PresetStore.isValidMediaMagicBytes("gif", ByteArray(3)))
    }

    @Test
    fun `isReadableTextContrast blocks self lockout and handles translucent colors`() {
        assertFalse(isReadableTextContrast(0xFF000000.toInt(), 0xFF0A0A0A.toInt()))
        assertFalse(isReadableTextContrast(0xFFFFFFFF.toInt(), 0xFFF5F5F5.toInt()))
        assertTrue(isReadableTextContrast(0xFFFFFFFF.toInt(), 0xFF000000.toInt()))
        assertTrue(isReadableTextContrast(0xFF1C1C1E.toInt(), 0xFFFFFFFF.toInt()))
        assertTrue(isReadableTextContrast(0x80FFFFFF.toInt(), 0x80000000.toInt()))
    }

    @Test
    fun `shouldFetchAlbumCanvas respects DataSaver, global Canvas, and Album Canvas toggles`() {
        assertFalse(shouldFetchAlbumCanvas(dataSaverEnabled = true, enableCanvasPref = true, albumCanvasEnabledPref = true))
        assertFalse(shouldFetchAlbumCanvas(dataSaverEnabled = false, enableCanvasPref = false, albumCanvasEnabledPref = true))
        assertFalse(shouldFetchAlbumCanvas(dataSaverEnabled = false, enableCanvasPref = true, albumCanvasEnabledPref = false))
        assertTrue(shouldFetchAlbumCanvas(dataSaverEnabled = false, enableCanvasPref = true, albumCanvasEnabledPref = true))
    }

    @Test
    fun `densityScaler computes scaled dpi and preserves native base across rotations`() {
        assertEquals(440, DensityScaler.computeScaledDensityDpi(440, 1.0f))
        assertEquals(330, DensityScaler.computeScaledDensityDpi(440, 0.75f))
        assertEquals(120, DensityScaler.computeScaledDensityDpi(200, 0.55f))
        assertEquals(242, DensityScaler.computeScaledDensityDpi(440, 0.1f))
        assertEquals(550, DensityScaler.computeScaledDensityDpi(440, 3.0f))

        assertEquals(440, DensityScaler.resolveOriginalDensityDpi(440, 440, 0.75f))
        assertEquals(440, DensityScaler.resolveOriginalDensityDpi(440, 330, 0.75f))
        assertEquals(370, DensityScaler.resolveOriginalDensityDpi(420, 370, 0.75f))
        assertEquals(440, DensityScaler.resolveOriginalDensityDpi(440, 0, 0.75f))
    }

    @Test
    fun `glassPool margin expands for high blur or lens and caps at 128dp`() {
        assertEquals(32f, computeGlassPoolMarginDp(2f, 0.4f), 0.001f)
        assertEquals(36.8f, computeGlassPoolMarginDp(2f, 0.6f), 0.001f)
        assertEquals(112f, computeGlassPoolMarginDp(100f, 2.0f), 0.001f)
        assertEquals(128f, computeGlassPoolMarginDp(130f, 3.0f), 0.001f)
        assertEquals(32f, computeGlassPoolMarginDp(-5f, -1f), 0.001f)
    }

    @Test
    fun `effectiveSideBarCollapsed forces collapsed rail on narrow phone widths`() {
        assertTrue(effectiveSideBarCollapsed(userCollapsed = false, containerWidthDp = 360f))
        assertTrue(effectiveSideBarCollapsed(userCollapsed = false, containerWidthDp = 412f))
        assertTrue(effectiveSideBarCollapsed(userCollapsed = false, containerWidthDp = 599f))
        assertFalse(effectiveSideBarCollapsed(userCollapsed = false, containerWidthDp = 600f))
        assertTrue(effectiveSideBarCollapsed(userCollapsed = true, containerWidthDp = 900f))
    }

    @Test
    fun `computePreferredRefreshRate respects power saver and disable toggle`() {
        assertEquals(120f, computePreferredRefreshRate(true, false, 120f), 0.001f)
        assertEquals(0f, computePreferredRefreshRate(true, true, 120f), 0.001f)
        assertEquals(0f, computePreferredRefreshRate(false, false, 120f), 0.001f)
        assertEquals(0f, computePreferredRefreshRate(true, false, 0f), 0.001f)
    }

    @Test
    fun `iosOverscroll suppresses downward top pull when pull-to-refresh is active`() {
        val effect = IosOverscrollEffect(suppressTopPull = { true })
        effect.applyToScroll(Offset(0f, 50f), NestedScrollSource.UserInput) { Offset.Zero }
        assertFalse(effect.isInProgress)

        effect.applyToScroll(Offset(0f, -50f), NestedScrollSource.UserInput) { Offset.Zero }
        assertTrue(effect.isInProgress)
    }

    @Test
    fun `appIcon default Loopin variant uses black launcher background`() {
        assertEquals(R.color.ic_launcher_background, AppIcon.WHITE.backgroundRes)
        assertEquals(R.color.ic_launcher_tile, AppIcon.AZURE.backgroundRes)
    }

    @Test
    fun `playerGradient luminance detects light vs dark custom gradients`() {
        assertFalse(com.convx.music.ui.theme.isGradientLight(com.convx.music.ui.theme.DefaultGradientStops))
        assertFalse(com.convx.music.ui.theme.isGradientLight(emptyList()))
        assertTrue(
            com.convx.music.ui.theme.isGradientLight(
                listOf(
                    androidx.compose.ui.graphics.Color.White,
                    androidx.compose.ui.graphics.Color(0xFFE0E0E0),
                )
            )
        )
    }

    @Test
    fun `hasActiveAppBackdropConsumer tracks phone mini player glass preference`() {
        val configMiniOnly = com.convx.music.ui.component.GlassEffectConfig(
            globalEnabled = true,
            miniPlayerEnabled = true,
            navBarEnabled = false,
            sidePanelEnabled = false,
            playerEnabled = false,
        )
        assertTrue(
            com.convx.music.ui.component.hasActiveAppBackdropConsumer(
                config = configMiniOnly,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = true,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
                hasPhoneMiniPlayer = true,
            )
        )
        assertFalse(
            com.convx.music.ui.component.hasActiveAppBackdropConsumer(
                config = configMiniOnly.copy(miniPlayerEnabled = false),
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = true,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
                hasPhoneMiniPlayer = true,
            )
        )
    }

    @Test
    fun `lyricsResult preserves rich metadata defaults`() {
        val result = com.convx.music.lyrics.LyricsResult(
            providerName = "LrcLib (Auto-Tempo)",
            lyrics = "[00:12.00] Hello",
            trackName = "Song",
            artistName = "Artist",
            durationSeconds = 240,
            isWordSynced = false,
            isSynced = true,
            variantTag = "Slowed",
            isAutoTempo = true,
        )
        assertEquals("LrcLib (Auto-Tempo)", result.providerName)
        assertTrue(result.isSynced)
        assertTrue(result.isAutoTempo)
        assertEquals("Slowed", result.variantTag)
        assertEquals(240, result.durationSeconds)
    }

    @Test
    fun `isPlayerBackdropLight classifies all player background styles accurately`() {
        assertTrue(isPlayerBackdropLight(PlayerBackgroundStyle.DEFAULT, useDarkTheme = false, staticColorLuminance = 0f, customGradientIsLight = false))
        assertFalse(isPlayerBackdropLight(PlayerBackgroundStyle.DEFAULT, useDarkTheme = true, staticColorLuminance = 1f, customGradientIsLight = true))

        assertTrue(isPlayerBackdropLight(PlayerBackgroundStyle.STATIC, useDarkTheme = true, staticColorLuminance = 0.85f, customGradientIsLight = false))
        assertFalse(isPlayerBackdropLight(PlayerBackgroundStyle.STATIC, useDarkTheme = false, staticColorLuminance = 0.2f, customGradientIsLight = true))

        assertTrue(isPlayerBackdropLight(PlayerBackgroundStyle.CUSTOM_GRADIENT, useDarkTheme = true, staticColorLuminance = 0f, customGradientIsLight = true))
        assertFalse(isPlayerBackdropLight(PlayerBackgroundStyle.CUSTOM_GRADIENT, useDarkTheme = false, staticColorLuminance = 1f, customGradientIsLight = false))

        assertFalse(isPlayerBackdropLight(PlayerBackgroundStyle.BLUR, useDarkTheme = false, staticColorLuminance = 1f, customGradientIsLight = true))
        assertFalse(isPlayerBackdropLight(PlayerBackgroundStyle.GRADIENT, useDarkTheme = false, staticColorLuminance = 1f, customGradientIsLight = true))
        assertFalse(isPlayerBackdropLight(PlayerBackgroundStyle.GLOW_ANIMATED, useDarkTheme = false, staticColorLuminance = 1f, customGradientIsLight = true))
        assertFalse(isPlayerBackdropLight(PlayerBackgroundStyle.LIVE_MESH, useDarkTheme = false, staticColorLuminance = 1f, customGradientIsLight = true))
        assertFalse(isPlayerBackdropLight(PlayerBackgroundStyle.APPLE_MUSIC, useDarkTheme = false, staticColorLuminance = 1f, customGradientIsLight = true))
    }

    @Test
    fun `hasActiveAppBackdropConsumer respects playerEnabled and gated chrome visibility`() {
        val playerDisabledConfig = com.convx.music.ui.component.GlassEffectConfig(
            globalEnabled = true,
            navBarEnabled = false,
            miniPlayerEnabled = false,
            sidePanelEnabled = false,
            playerEnabled = false,
        )
        assertFalse(
            com.convx.music.ui.component.hasActiveAppBackdropConsumer(
                config = playerDisabledConfig,
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = true,
                hasPhoneMiniPlayer = false,
            )
        )
        assertTrue(
            com.convx.music.ui.component.hasActiveAppBackdropConsumer(
                config = playerDisabledConfig.copy(playerEnabled = true),
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = true,
                hasPhoneMiniPlayer = false,
            )
        )
        assertFalse(
            com.convx.music.ui.component.hasActiveAppBackdropConsumer(
                config = com.convx.music.ui.component.GlassEffectConfig(globalEnabled = true),
                glassAllowed = true,
                inWebViewRoute = false,
                showPhoneNavBar = false,
                showTabletSidebar = false,
                hasStandaloneMiniPlayer = false,
                hasTabletMiniPlayerPill = false,
                isTabletSearchOpen = false,
                hasPlayerDefaultGlass = false,
                hasPhoneMiniPlayer = false,
            )
        )
    }

    @Test
    fun `densityScaler computeScaledDpDimension scales pixels safely`() {
        assertEquals(360, DensityScaler.computeScaledDpDimension(1080, 3.0f))
        assertEquals(480, DensityScaler.computeScaledDpDimension(1080, 2.25f))
        assertEquals(0, DensityScaler.computeScaledDpDimension(0, 3.0f))
        assertEquals(0, DensityScaler.computeScaledDpDimension(1080, 0f))
        assertEquals(0, DensityScaler.computeScaledDpDimension(-100, 2.0f))
    }
}
