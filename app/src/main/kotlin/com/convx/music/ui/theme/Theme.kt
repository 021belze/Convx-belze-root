/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.theme

import android.graphics.Bitmap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.palette.graphics.Palette
import com.convx.music.constants.AppBackgroundColorKey
import com.convx.music.constants.AppFont
import com.convx.music.constants.AppTextColorKey
import com.convx.music.constants.SelectedFontKey
import com.convx.music.utils.rememberPreference
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme
import com.materialkolor.score.Score

val DefaultThemeColor = AppleTokens.AccentRed

/**
 * Convx Signature Presets for Dark, Light, and Pure Black themes.
 * Provides the highest contrast, eye comfort, and sleek aesthetics.
 */
object ConvxThemePresets {
    // Light Mode: sleek, eye-comfort Apple Music style
    val LightBackground = Color(0xFFF6F7F9)
    val LightText = Color(0xFF1C1C1E)

    // Dark Mode: modern dark slate, ultra clean, high contrast
    val DarkBackground = Color(0xFF121214)
    val DarkText = Color(0xFFFFFFFF)

    // Pure Black (OLED): absolute pitch black with crisp white
    val PureBlackBackground = Color(0xFF000000)
    val PureBlackText = Color(0xFFFFFFFF)
}

/**
 * Curated surface presets offered in Loopin's simplified theme screen.
 * Each preset is strictly bound to its Light or Dark polarity so switching
 * modes never leaves a dark preset stranded on Light Mode (or vice versa).
 */
data class LoopinSurfacePreset(
    val name: String,
    val background: Color,
    val isDark: Boolean,
)

data class LoopinAccentPreset(
    val name: String,
    val color: Color,
)

object LoopinThemeCatalog {
    val LightPresets: List<LoopinSurfacePreset> = listOf(
        LoopinSurfacePreset(name = "Clean Frost", background = Color(0xFFF6F7F9), isDark = false),
        LoopinSurfacePreset(name = "Warm Ivory", background = Color(0xFFFBF9F5), isDark = false),
        LoopinSurfacePreset(name = "Pure White", background = Color(0xFFFFFFFF), isDark = false),
    )

    val DarkPresets: List<LoopinSurfacePreset> = listOf(
        LoopinSurfacePreset(name = "Midnight Slate", background = Color(0xFF121214), isDark = true),
        LoopinSurfacePreset(name = "OLED Pitch", background = Color(0xFF000000), isDark = true),
        LoopinSurfacePreset(name = "Deep Navy", background = Color(0xFF0D1117), isDark = true),
    )

    val AccentPresets: List<LoopinAccentPreset> = listOf(
        LoopinAccentPreset(name = "Loopin", color = DefaultThemeColor),
        LoopinAccentPreset(name = "Blue", color = Color(0xFF007AFF)),
        LoopinAccentPreset(name = "Emerald", color = Color(0xFF30D158)),
        LoopinAccentPreset(name = "Indigo", color = Color(0xFF5E5CE6)),
        LoopinAccentPreset(name = "Amber", color = Color(0xFFFF9F0A)),
        LoopinAccentPreset(name = "Teal", color = Color(0xFF32ADE6)),
    )
}

/**
 * Validates a persisted [AppBackgroundColorKey] value against the curated preset list
 * for the active [isDark] polarity. Legacy free-picked colors or presets from the
 * opposite polarity return `null` so the theme falls back cleanly to Convx Default.
 */
fun resolveCuratedBackgroundColor(savedArgb: Int, isDark: Boolean): Color? {
    if (savedArgb == 0) return null
    val opaque = savedArgb or 0xFF000000.toInt()
    val candidates = if (isDark) LoopinThemeCatalog.DarkPresets else LoopinThemeCatalog.LightPresets
    return candidates.firstOrNull { it.background.toArgb() == opaque }?.background
}

/**
 * The user's chosen accent color, provided app-wide for active icons, navbar selection,
 * sliders, and interactive highlights — never for body text, cards, or screen backgrounds.
 */
val LocalAccentColor = androidx.compose.runtime.compositionLocalOf { DefaultThemeColor }

/**
 * The accent tuned for readable contrast on active icons and controls: preserves the
 * user's chosen hue vividly while clamping HSL lightness so extreme picks (e.g. bright
 * yellow on light or deep navy on dark) stay legible on either theme.
 * Consume via [LocalAccentTextColor].
 */
fun accentTextColor(accent: Color, dark: Boolean): Color {
    val blended = if (dark) {
        androidx.compose.ui.graphics.lerp(accent, Color.White, 0.22f)
    } else {
        androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.18f)
    }
    val hsl = FloatArray(3)
    argbToHsl(blended.toArgb(), hsl)
    hsl[2] = if (dark) hsl[2].coerceAtLeast(0.65f) else hsl[2].coerceAtMost(0.40f)
    return Color(hslToArgb(hsl))
}

/** Accent-contrast text color, provided app-wide from the current accent + theme. */
val LocalAccentTextColor = androidx.compose.runtime.compositionLocalOf { DefaultThemeColor }

/**
 * The dynamic theme color extracted from the currently-playing song's artwork.
 *
 * Intentionally scoped to the player only — providing it at [vivimusicTheme] root would
 * rebuild [MaterialTheme] on every song change and recompose the entire UI tree (Home,
 * Library, Settings, etc.) every time the track changes. Instead, [MainActivity] injects
 * it here via [CompositionLocalProvider] wrapping only [BottomSheetPlayer], so the rest
 * of the app is completely isolated from per-song palette churn.
 *
 * Falls back to [DefaultThemeColor] when no song is playing.
 */
val LocalDynamicPlayerThemeColor = androidx.compose.runtime.compositionLocalOf { DefaultThemeColor }

@Composable
fun vivimusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    pureBlack: Boolean = true,
    themeColor: Color = DefaultThemeColor,
    content: @Composable () -> Unit,
) {
    val (appTextColorInt, onAppTextColorChange) = rememberPreference(AppTextColorKey, defaultValue = 0)
    val (appBackgroundColorInt) = rememberPreference(AppBackgroundColorKey, defaultValue = 0)
    val effectiveDark = darkTheme
    val curatedBg = remember(appBackgroundColorInt, effectiveDark) {
        resolveCuratedBackgroundColor(appBackgroundColorInt, effectiveDark)
    }

    // One-shot migration: custom free-text color was retired in Plan 2.24 in favor of
    // neutral readable typography + customizable icon accents. Clearing any legacy value
    // once keeps downstream readers (FloatingNavBar, Lyrics, Player) clean automatically.
    androidx.compose.runtime.LaunchedEffect(appTextColorInt) {
        if (appTextColorInt != 0) {
            onAppTextColorChange(0)
        }
    }

    val baseColorScheme = rememberDynamicColorScheme(
        seedColor = themeColor,
        isDark = effectiveDark,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        style = PaletteStyle.TonalSpot,
    )

    val colorScheme = remember(baseColorScheme, pureBlack, effectiveDark, themeColor, curatedBg) {
        val withApple = if (effectiveDark) baseColorScheme.appleSurfaces() else baseColorScheme.appleLightSurfaces()
        val withBlack = if (effectiveDark && pureBlack) withApple.pureBlack(true) else withApple
        val withBg = when {
            curatedBg == Color.Black -> withApple.pureBlack(true)
            curatedBg != null -> withBlack.applyCuratedBackground(curatedBg)
            else -> withBlack
        }
        withBg.applyAccentIcons(themeColor, effectiveDark)
    }

    val resolvedAccentTextColor = remember(themeColor, effectiveDark) {
        accentTextColor(themeColor, effectiveDark)
    }

    val (selectedFont) = rememberPreference(SelectedFontKey, defaultValue = AppFont.SYSTEM.value)
    val customFont = rememberCustomFontFamily()

    val appFont = remember(selectedFont, customFont) {
        customFont ?: when (AppFont.fromValue(selectedFont)) {
            AppFont.SYSTEM -> FontFamily.Default
            AppFont.GOOGLE_SANS -> GoogleSansFontFamily
            AppFont.SANS_FLEX -> SansFlexFontFamily
            AppFont.OUTFIT -> OutfitFontFamily
            AppFont.PLUS_JAKARTA_SANS -> PlusJakartaSansFontFamily
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalAccentColor provides themeColor,
        // Contrast-tuned accent color used by active navigation icons and controls.
        LocalAccentTextColor provides resolvedAccentTextColor,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = remember(appFont) { AppTypography(appFont) },
            shapes = AppShapes,
            content = content
        )
    }
}

fun Bitmap.extractThemeColor(): Color {
    val swatches = Palette.from(this)
        .maximumColorCount(8)
        .generate()
        .swatches

    // Material's Score falls back to Google Blue (0xff4285f4) when no swatch is
    // chromatic enough to seed a scheme — which is exactly what a black and white
    // cover produces. The result was a blue theme for a greyscale sleeve. Detect
    // that case up front and seed with the artwork's own grey instead, so a
    // monochrome cover yields a monochrome theme.
    if (swatches.isAchromatic()) return neutralSeed(swatches)

    val rankedColors = Score.score(swatches.associate { it.rgb to it.population })
    return Color(rankedColors.first())
}

/** True when the artwork carries no usable hue. Shares the tested rule in
 *  [com.convx.music.ui.theme.PlayerColorExtractor.isAchromatic]. */
private fun List<Palette.Swatch>.isAchromatic(): Boolean {
    if (isEmpty()) return true
    val hsv = FloatArray(3)
    val saturations = FloatArray(size)
    val values = FloatArray(size)
    val populations = IntArray(size)
    forEachIndexed { i, swatch ->
        android.graphics.Color.colorToHSV(swatch.rgb, hsv)
        saturations[i] = hsv[1]
        values[i] = hsv[2]
        populations[i] = swatch.population
    }
    return PlayerColorExtractor.isAchromatic(saturations, values, populations)
}

/** Strips hue from [argb] and pins its brightness, for greyscale gradients. */
private fun desaturate(argb: Int, value: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    hsv[1] = 0f
    hsv[2] = value
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * A mid grey taken from the artwork's own dominant tone. Used as a scheme seed for
 * greyscale covers: a pure neutral would give Material nothing to build a tonal
 * palette from, so keep a trace of chroma while staying visually grey.
 */
private fun neutralSeed(swatches: List<Palette.Swatch>): Color {
    val dominant = swatches.maxByOrNull { it.population }?.rgb ?: return Color(0xFF6E6E6E)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(dominant, hsv)
    hsv[1] = 0.04f
    hsv[2] = hsv[2].coerceIn(0.35f, 0.70f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Grabs one frame from a canvas video URL and runs the same extraction as
 * [Bitmap.extractThemeColor] on it — canvas videos are often more colorful/
 * representative than the still cover art. Best-effort: HLS (.m3u8) frame
 * extraction isn't reliable on every device/Android version, so callers
 * should fall back to the static artwork on a null result. Blocking — call
 * from a background dispatcher.
 */
fun extractThemeColorFromVideoFrame(videoUrl: String): Color? {
    if (videoUrl.isBlank() || videoUrl.contains(".m3u8", ignoreCase = true)) return null
    val retriever = android.media.MediaMetadataRetriever()
    return try {
        retriever.setDataSource(videoUrl, emptyMap())
        // A second or so in tends to avoid a black/fade-in first frame.
        val frame = retriever.getFrameAtTime(1_000_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        frame?.extractThemeColor()
    } catch (e: Exception) {
        null
    } finally {
        retriever.release()
    }
}

fun Bitmap.extractGradientColors(): List<Color> {
    val swatches = Palette.from(this)
        .maximumColorCount(64)
        .generate()
        .swatches

    // Same Google-Blue fallback trap as extractThemeColor: on greyscale artwork
    // Score returns 0xff4285f4 and the gradient comes out blue. Hand back greys
    // drawn from the image instead.
    if (swatches.isAchromatic()) {
        val ordered = swatches.sortedByDescending { Color(it.rgb).luminance() }
        val light = ordered.firstOrNull()?.rgb?.let { desaturate(it, 0.62f) } ?: Color(0xFF595959)
        val dark = ordered.lastOrNull()?.rgb?.let { desaturate(it, 0.16f) } ?: Color(0xFF0D0D0D)
        return listOf(light, dark)
    }

    val extractedColors = swatches.associate { it.rgb to it.population }

    val orderedColors = Score.score(extractedColors, 2, 0xff4285f4.toInt(), true)
        .sortedByDescending { Color(it).luminance() }

    return if (orderedColors.size >= 2)
        listOf(Color(orderedColors[0]), Color(orderedColors[1]))
    else
        listOf(Color(0xFF595959), Color(0xFF0D0D0D))
}

/**
 * Apple-dark surface overrides applied unconditionally in dark mode.
 * Neutralizes every M3 container & surfaceTint slot so TonalSpot pink never leaks
 * onto chips, dialogs, pills, or scrollbars.
 */
fun ColorScheme.appleSurfaces() = copy(
    background = AppleTokens.Bg,
    surface = AppleTokens.Bg,
    surfaceContainerLowest = AppleTokens.Bg,
    surfaceContainerLow = AppleTokens.BgElevated,
    surfaceContainer = AppleTokens.Card,
    surfaceContainerHigh = AppleTokens.Card,
    surfaceContainerHighest = AppleTokens.CardSecondary,
    surfaceVariant = AppleTokens.CardSecondary,
    onSurface = Color.White,
    onBackground = Color.White,
    onSurfaceVariant = Color(0xFF8E8E93),
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = AppleTokens.CardSecondary,
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF8E8E93),
    onSecondary = Color.White,
    secondaryContainer = AppleTokens.CardSecondary,
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF8E8E93),
    onTertiary = Color.White,
    tertiaryContainer = AppleTokens.Card,
    onTertiaryContainer = Color.White,
    surfaceTint = Color.Transparent,
    outline = Color.White.copy(alpha = 0.24f),
    outlineVariant = Color.White.copy(alpha = 0.12f),
)

/**
 * Comfortable Apple iOS Light Mode surfaces: soft grouped grey canvas (#F2F2F7)
 * so white cards and solid floating pills lift crisply without harsh pure-white glare
 * and with zero M3 TonalSpot pink bleed.
 */
fun ColorScheme.appleLightSurfaces() = copy(
    background = Color(0xFFF2F2F7),
    surface = Color(0xFFF2F2F7),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7FA),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE8E8ED),
    surfaceVariant = Color(0xFFE8E8ED),
    onSurface = Color(0xFF1C1C1E),
    onBackground = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF6C6C70),
    primary = Color(0xFF1C1C1E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8E8ED),
    onPrimaryContainer = Color(0xFF1C1C1E),
    secondary = Color(0xFF6C6C70),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E8ED),
    onSecondaryContainer = Color(0xFF1C1C1E),
    tertiary = Color(0xFF6C6C70),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEFEFF4),
    onTertiaryContainer = Color(0xFF1C1C1E),
    surfaceTint = Color.Transparent,
    outline = Color(0xFF3C3C43).copy(alpha = 0.24f),
    outlineVariant = Color(0xFF3C3C43).copy(alpha = 0.12f),
)

/**
 * Applies a curated Loopin background preset while keeping clean neutral containers,
 * zero surfaceTint bleed, and crisp card/BottomSheet separation even on "Pure White".
 */
fun ColorScheme.applyCuratedBackground(bg: Color): ColorScheme {
    val isBgLight = bg.luminance() > 0.5f
    val isNearPureWhite = bg.luminance() > 0.96f
    val containerLowest = if (isBgLight) {
        Color.White
    } else {
        androidx.compose.ui.graphics.lerp(bg, Color.Black, 0.2f)
    }
    val containerLow = if (isBgLight) {
        if (isNearPureWhite) Color(0xFFFAFAFC) else androidx.compose.ui.graphics.lerp(bg, Color.White, 0.30f)
    } else {
        bg
    }
    val container = if (isBgLight) {
        if (isNearPureWhite) Color(0xFFF5F5F7) else androidx.compose.ui.graphics.lerp(bg, Color.White, 0.55f)
    } else {
        androidx.compose.ui.graphics.lerp(bg, Color.White, 0.07f)
    }
    val containerHigh = if (isBgLight) {
        if (isNearPureWhite) Color(0xFFEFEFF4) else androidx.compose.ui.graphics.lerp(bg, Color.White, 0.78f)
    } else {
        androidx.compose.ui.graphics.lerp(bg, Color.White, 0.12f)
    }
    val containerHighest = if (isBgLight) {
        if (isNearPureWhite) Color(0xFFE5E5EA) else androidx.compose.ui.graphics.lerp(bg, Color(0xFF8E8E93), 0.11f)
    } else {
        androidx.compose.ui.graphics.lerp(bg, Color.White, 0.18f)
    }
    val bgOutline = if (isBgLight) Color.Black.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.24f)
    val bgOutlineVariant = if (isBgLight) Color.Black.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.12f)
    val bgOnSurface = if (isBgLight) Color(0xFF1C1C1E) else Color.White
    val bgSecondary = if (isBgLight) Color(0xFF6C6C70) else Color(0xFF8E8E93)
    return copy(
        surface = bg,
        background = bg,
        surfaceContainerLowest = containerLowest,
        surfaceContainerLow = containerLow,
        surfaceContainer = container,
        surfaceContainerHigh = containerHigh,
        surfaceContainerHighest = containerHighest,
        surfaceVariant = containerHighest,
        onSurface = bgOnSurface,
        onBackground = bgOnSurface,
        onSurfaceVariant = bgSecondary,
        secondary = bgSecondary,
        onSecondary = if (isBgLight) Color.White else Color.Black,
        primaryContainer = containerHigh,
        onPrimaryContainer = bgOnSurface,
        secondaryContainer = containerHigh,
        onSecondaryContainer = bgOnSurface,
        tertiary = bgSecondary,
        onTertiary = if (isBgLight) Color.White else Color.Black,
        tertiaryContainer = container,
        onTertiaryContainer = bgOnSurface,
        outline = bgOutline,
        outlineVariant = bgOutlineVariant,
        surfaceTint = Color.Transparent,
        inverseSurface = bgOnSurface,
        inverseOnSurface = bg,
    )
}

/**
 * Applies the user's chosen accent color strictly to interactive control/icon slots
 * ([primary], [onPrimary], [inversePrimary]) while keeping body text, subtitles, cards,
 * and containers strictly neutral so changing the icon accent never tints prose or cards.
 */
fun ColorScheme.applyAccentIcons(accent: Color, dark: Boolean): ColorScheme {
    val tuned = accentTextColor(accent, dark)
    val tunedArgb = tuned.toArgb()
    val blackContrast = colorContrastRatio(Color.Black.toArgb(), tunedArgb)
    val whiteContrast = colorContrastRatio(Color.White.toArgb(), tunedArgb)
    return copy(
        primary = tuned,
        onPrimary = if (blackContrast >= whiteContrast) Color.Black else Color.White,
        inversePrimary = tuned,
    )
}

/**
 * Swaps Material's neutral text roles for accent-contrast ones, so every screen
 * picks it up from `MaterialTheme.colorScheme` without being edited.
 *
 * Body text keeps only a whisper of the accent — it has to stay readable over
 * long lists — while secondary text carries it plainly, which is what replaces
 * M3's washed-out grey. Tune the two lerp amounts to taste; they are the whole
 * calibration.
 */
fun ColorScheme.accentText(accent: Color, dark: Boolean): ColorScheme {
    val body = if (dark) {
        androidx.compose.ui.graphics.lerp(accent, Color.White, 0.86f)
    } else {
        androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.86f)
    }
    val secondary = accentTextColor(accent, dark)
    val metadataVariant = if (dark) {
        secondary
    } else {
        androidx.compose.ui.graphics.lerp(Color(0xFF6C6C70), secondary, 0.22f)
    }
    return copy(
        onSurface = body,
        onBackground = body,
        onSurfaceVariant = metadataVariant,
        onSecondaryContainer = metadataVariant,
        onTertiaryContainer = metadataVariant,
        onPrimaryContainer = secondary,
        onSecondary = metadataVariant,
        // The subtitle role: the artist name under a song or album title reads
        // through this everywhere in the app.
        secondary = metadataVariant,
        // `primary` is the app's second-largest text/icon role after
        // onSurfaceVariant — links, selected states, section actions. appleSurfaces
        // had pinned it to flat white in dark mode, which is most of what still
        // read as untinted Material. It doubles as a fill (buttons, sliders), so
        // onPrimary flips to the opposite extreme to keep those legible.
        primary = secondary,
        onPrimary = if (dark) Color.Black else Color.White,
    )
}

/**
 * Flattens every text role [accentText] tints to one explicit user-chosen color —
 * the Theme screen's "Text Color" override.
 *
 * `primary` is included, and it has to be: [accentText] deliberately routes the app's
 * second-largest text role through it (links, "See All" actions, selected states,
 * every settings screen's highlighted label), so leaving it accent-derived meant a
 * user who picked a text color still saw red text across Settings, About and section
 * actions. It doubles as a button/slider fill, so `onPrimary` is derived from the
 * picked color's own luminance rather than the theme's — a dark text color picked in
 * dark mode would otherwise leave black-on-dark button labels.
 */
internal fun colorContrastRatio(
    foregroundArgb: Int,
    backgroundArgb: Int,
): Double {
    fun linearize(channel: Int): Double {
        val c = (channel and 0xFF) / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }
    fun relLuminance(argb: Int): Double {
        val r = linearize(argb ushr 16)
        val g = linearize(argb ushr 8)
        val b = linearize(argb)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }
    val l1 = relLuminance(foregroundArgb or 0xFF000000.toInt())
    val l2 = relLuminance(backgroundArgb or 0xFF000000.toInt())
    return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
}

internal fun isReadableTextContrast(
    textArgb: Int,
    backgroundArgb: Int,
    minRatio: Double = 2.0,
): Boolean = colorContrastRatio(textArgb, backgroundArgb) >= minRatio

/**
 * Resolves a user-picked custom text color against [backgroundArgb] while preserving the
 * user's chosen hue: returns the exact color when contrast is already readable, or adjusts
 * only HSL lightness away from the background until [minRatio] is reached so custom text
 * never silently snaps back to the default accent pink.
 */
internal fun argbToHsl(argb: Int, outHsl: FloatArray) {
    val r = ((argb ushr 16) and 0xFF) / 255f
    val g = ((argb ushr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    val l = (max + min) * 0.5f
    val h: Float
    val s: Float
    if (d == 0f) {
        h = 0f
        s = 0f
    } else {
        s = d / (1f - kotlin.math.abs(2f * l - 1f))
        h = when (max) {
            r -> ((g - b) / d) % 6f
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
    }
    outHsl[0] = ((h % 360f) + 360f) % 360f
    outHsl[1] = s.coerceIn(0f, 1f)
    outHsl[2] = l.coerceIn(0f, 1f)
}

internal fun hslToArgb(hsl: FloatArray): Int {
    val h = ((hsl[0] % 360f) + 360f) % 360f
    val s = hsl[1].coerceIn(0f, 1f)
    val l = hsl[2].coerceIn(0f, 1f)
    val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = l - c * 0.5f
    val (rf, gf, bf) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((rf + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val g = ((gf + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val b = ((bf + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

internal fun resolveAdaptiveCustomTextColor(
    textArgb: Int,
    backgroundArgb: Int,
    minRatio: Double = 4.5,
): Color {
    val opaqueText = textArgb or 0xFF000000.toInt()
    val opaqueBg = backgroundArgb or 0xFF000000.toInt()
    if (colorContrastRatio(opaqueText, opaqueBg) >= minRatio) {
        return Color(opaqueText)
    }

    val baseHsl = FloatArray(3)
    argbToHsl(opaqueText, baseHsl)

    fun tuneToward(lighter: Boolean): Pair<Int, Double> {
        val hsl = baseHsl.copyOf()
        val targetL = if (lighter) 0.96f else 0.07f
        val step = if (lighter) 0.035f else -0.035f
        var bestArgb = hslToArgb(hsl)
        var bestRatio = colorContrastRatio(bestArgb, opaqueBg)
        repeat(28) {
            if (bestRatio >= minRatio) return bestArgb to bestRatio
            hsl[2] = if (lighter) {
                (hsl[2] + step).coerceAtMost(targetL)
            } else {
                (hsl[2] + step).coerceAtLeast(targetL)
            }
            val candidate = hslToArgb(hsl)
            val ratio = colorContrastRatio(candidate, opaqueBg)
            if (ratio > bestRatio) {
                bestArgb = candidate
                bestRatio = ratio
            }
            if (hsl[2] == targetL) return bestArgb to bestRatio
        }
        return bestArgb to bestRatio
    }

    val preferLighter = Color(opaqueBg).luminance() <= 0.42f
    val primary = tuneToward(lighter = preferLighter)
    if (primary.second >= minRatio) return Color(primary.first)

    val alternate = tuneToward(lighter = !preferLighter)
    val winner = if (alternate.second > primary.second) alternate else primary
    return Color(winner.first)
}

fun ColorScheme.flatText(color: Color) = copy(
    onSurface = color,
    onBackground = color,
    onSurfaceVariant = color.copy(alpha = 0.78f),
    onSecondaryContainer = color.copy(alpha = 0.80f),
    onTertiaryContainer = color.copy(alpha = 0.80f),
    onPrimaryContainer = color,
    onSecondary = color.copy(alpha = 0.72f),
    secondary = color.copy(alpha = 0.72f),
    primary = color,
    onPrimary = if (color.luminance() > 0.5f) Color.Black else Color.White,
    primaryContainer = androidx.compose.ui.graphics.lerp(surfaceContainerHigh, color, 0.18f),
    secondaryContainer = androidx.compose.ui.graphics.lerp(surfaceContainerHigh, color, 0.14f),
    tertiary = color.copy(alpha = 0.84f),
    onTertiary = if (color.luminance() > 0.5f) Color.Black else Color.White,
    tertiaryContainer = androidx.compose.ui.graphics.lerp(surfaceContainer, color, 0.14f),
    inversePrimary = color,
    outline = color.copy(alpha = 0.34f),
    outlineVariant = color.copy(alpha = 0.16f),
    surfaceTint = color,
)

fun ColorScheme.pureBlack(apply: Boolean) =
    if (apply) copy(
        surface = Color.Black,
        background = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color(0xFF0A0A0A),
        surfaceContainerHigh = Color(0xFF121212),
        surfaceContainerHighest = Color(0xFF1A1A1A),
        surfaceVariant = Color(0xFF1A1A1A),
        primaryContainer = Color(0xFF161616),
        onPrimaryContainer = Color.White,
        secondaryContainer = Color(0xFF161616),
        onSecondaryContainer = Color.White,
        tertiaryContainer = Color(0xFF121212),
        onTertiaryContainer = Color.White,
        surfaceTint = Color.Transparent,
    ) else this

val ColorSaver = object : Saver<Color, Int> {
    override fun restore(value: Int): Color = Color(value)
    override fun SaverScope.save(value: Color): Int = value.toArgb()
}
