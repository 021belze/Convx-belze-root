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
 * The user's chosen accent color, provided app-wide. ONLY the nav bar uses this
 * as an accent; the rest of the UI is contrast-based (white/black by luminance).
 * Kept separate from [ColorScheme.primary], which is neutralized to white in the
 * dark Apple theme so generic M3 controls don't render red.
 */
val LocalAccentColor = androidx.compose.runtime.compositionLocalOf { DefaultThemeColor }

/**
 * The accent tuned for readable body text: same hue, lightened on dark
 * backgrounds and darkened on light ones, but never pushed to near-white or
 * near-black — so it reads as "coloured text," legible on either theme.
 * Consume via [LocalAccentTextColor].
 */
fun accentTextColor(accent: Color, dark: Boolean): Color {
    val blended = if (dark) {
        androidx.compose.ui.graphics.lerp(accent, Color.White, 0.35f)
    } else {
        androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.45f)
    }
    // A very dark or very pale accent can survive the blend and still be
    // unreadable against the surface, so clamp lightness rather than trust it.
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(blended.toArgb(), hsl)
    hsl[2] = if (dark) hsl[2].coerceAtLeast(0.72f) else hsl[2].coerceAtMost(0.32f)
    return Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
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
    val (appTextColorInt) = rememberPreference(AppTextColorKey, defaultValue = 0)
    val (appBackgroundColorInt) = rememberPreference(AppBackgroundColorKey, defaultValue = 0)
    val effectiveDark = if (appBackgroundColorInt != 0) {
        Color(appBackgroundColorInt).luminance() <= 0.5f
    } else {
        darkTheme
    }

    val baseColorScheme = rememberDynamicColorScheme(
        seedColor = themeColor,
        isDark = effectiveDark,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        style = PaletteStyle.TonalSpot,
    )

    val colorScheme = remember(baseColorScheme, pureBlack, effectiveDark, themeColor, appTextColorInt, appBackgroundColorInt) {
        val withApple = if (effectiveDark) baseColorScheme.appleSurfaces() else baseColorScheme.appleLightSurfaces()
        val withBlack = if (effectiveDark && pureBlack) withApple.pureBlack(true) else withApple
        val withBg = if (appBackgroundColorInt != 0) {
            val bg = Color(appBackgroundColorInt)
            val isBgLight = bg.luminance() > 0.5f
            val isNearPureWhite = bg.luminance() > 0.96f
            val containerLowest = if (isBgLight) {
                Color.White
            } else {
                androidx.compose.ui.graphics.lerp(bg, Color.Black, 0.2f)
            }
            val container = if (isBgLight) {
                if (isNearPureWhite) {
                    androidx.compose.ui.graphics.lerp(bg, Color(0xFF8E8E93), 0.05f)
                } else {
                    androidx.compose.ui.graphics.lerp(bg, Color.White, 0.55f)
                }
            } else {
                androidx.compose.ui.graphics.lerp(bg, Color.White, 0.07f)
            }
            val containerHigh = if (isBgLight) {
                if (isNearPureWhite) {
                    Color.White
                } else {
                    androidx.compose.ui.graphics.lerp(bg, Color.White, 0.78f)
                }
            } else {
                androidx.compose.ui.graphics.lerp(bg, Color.White, 0.12f)
            }
            val containerHighest = if (isBgLight) {
                androidx.compose.ui.graphics.lerp(bg, Color(0xFF8E8E93), 0.11f)
            } else {
                androidx.compose.ui.graphics.lerp(bg, Color.White, 0.18f)
            }
            withBlack.copy(
                surface = bg,
                background = bg,
                surfaceContainerLowest = containerLowest,
                surfaceContainerLow = bg,
                surfaceContainer = container,
                surfaceContainerHigh = containerHigh,
                surfaceContainerHighest = containerHighest,
                surfaceVariant = containerHighest,
            )
        } else withBlack
        val withAccentText = withBg.accentText(themeColor, effectiveDark)
        // Theme screen's explicit text color, when set and legible against the active background,
        // replaces the accent-tinted text roles everywhere they're read from MaterialTheme.colorScheme.
        val useCustomText = appTextColorInt != 0 &&
            isReadableTextContrast(appTextColorInt, withBg.background.toArgb())
        if (useCustomText) withAccentText.flatText(Color(appTextColorInt)) else withAccentText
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
        // Same override as flatText just above: the user's explicit text color,
        // when set, wins over the accent-derived one — this is what the shared
        // top bar (wordmark + every screen's title, including Settings) actually
        // reads, since it sits outside any screen's own theme scope.
        LocalAccentTextColor provides (
            if (appTextColorInt != 0 && isReadableTextContrast(appTextColorInt, colorScheme.background.toArgb())) {
                Color(appTextColorInt)
            } else {
                val effectiveDark = if (appBackgroundColorInt != 0) Color(appBackgroundColorInt).luminance() <= 0.5f else darkTheme
                accentTextColor(themeColor, effectiveDark)
            }
        ),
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
 * pureBlack is applied AFTER this and wins for surface/background when enabled.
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
    // primary/onPrimary set here are only a base — accentText runs afterwards and
    // gives them the contrast-clamped accent, so controls and link text carry the
    // theme colour rather than rendering flat white.
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = AppleTokens.CardSecondary,
    onPrimaryContainer = Color.White,
)

/**
 * Comfortable Apple iOS Light Mode surfaces: soft grouped grey canvas (#F2F2F7)
 * so white cards and solid floating pills lift crisply without harsh pure-white glare.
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
    primaryContainer = Color(0xFFE8E8ED),
    onPrimaryContainer = Color(0xFF1C1C1E),
    outline = Color(0xFF3C3C43).copy(alpha = 0.24f),
    outlineVariant = Color(0xFF3C3C43).copy(alpha = 0.12f),
)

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
internal fun isReadableTextContrast(
    textArgb: Int,
    backgroundArgb: Int,
    minRatio: Double = 2.0,
): Boolean {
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
    val l1 = relLuminance(textArgb or 0xFF000000.toInt())
    val l2 = relLuminance(backgroundArgb or 0xFF000000.toInt())
    val ratio = (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    return ratio >= minRatio
}

fun ColorScheme.flatText(color: Color) = copy(
    onSurface = color,
    onBackground = color,
    onSurfaceVariant = color.copy(alpha = 0.68f),
    onSecondaryContainer = color.copy(alpha = 0.80f),
    onTertiaryContainer = color.copy(alpha = 0.80f),
    onPrimaryContainer = color,
    onSecondary = color.copy(alpha = 0.72f),
    secondary = color.copy(alpha = 0.72f),
    primary = color,
    onPrimary = if (color.luminance() > 0.5f) Color.Black else Color.White,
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
    ) else this

val ColorSaver = object : Saver<Color, Int> {
    override fun restore(value: Int): Color = Color(value)
    override fun SaverScope.save(value: Color): Int = value.toArgb()
}
