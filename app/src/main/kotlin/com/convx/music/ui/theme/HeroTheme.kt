package com.convx.music.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.convx.music.constants.AppTextColorKey
import com.convx.music.ui.component.LocalAppBackdrop
import com.convx.music.ui.component.LocalGlassEffectConfig
import com.convx.music.ui.component.backdrop.Backdrop
import com.convx.music.utils.rememberPreference

/** saturation floor shared with [AppleTokens.shiftedForContrast] (0.08f). */
internal fun Color.isHueless(): Boolean {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(toArgb(), hsl)
    return hsl[1] < 0.08f
}

/**
 * Wraps [content] in a nested [MaterialTheme] whose colour scheme is derived from
 * the screen's own hero [tint], so every `MaterialTheme.colorScheme` read on that
 * screen agrees with the background plane.
 *
 * When [tint] is hueless (grey / black / near-white), the app-wide scheme is kept
 * intact — re-theming from a grey produces a strictly worse result.
 *
 * Also provides [LocalAppBackdrop], [LocalContentColor] and [LocalAccentTextColor]
 * so glass chrome and explicit colour references stay in sync.
 */
@Composable
fun HeroTintedContent(
    tint: Color,
    backdrop: Backdrop,
    content: @Composable () -> Unit,
) {
    val base = MaterialTheme.colorScheme
    val onDark = tint.luminance() <= 0.5f
    val globalThemeIsDark = base.background.luminance() <= 0.5f
    val globalGlassConfig = LocalGlassEffectConfig.current
    val adaptedGlassConfig = remember(globalGlassConfig, onDark, globalThemeIsDark) {
        when {
            onDark && !globalThemeIsDark -> globalGlassConfig.forPlayerSurface(darkBackdrop = true)
            !onDark && globalThemeIsDark -> globalGlassConfig.forPlayerSurface(darkBackdrop = false)
            else -> globalGlassConfig
        }
    }

    // Theme screen's explicit text color, when set, wins over the tint-derived
    // hero text colors below — same override vivimusicTheme's own flatText
    // already applies to plain MaterialTheme.colorScheme reads, extended to
    // this screen-local system so hero screens (Home, Search, Library) agree
    // with it too instead of always following their artwork tint.
    val (appTextColorInt) = rememberPreference(AppTextColorKey, defaultValue = 0)

    // Was `base.accentText(tint, onDark)` alone, so any screen under this — Album,
    // Artist, Library, Search, every playlist screen — that reads
    // MaterialTheme.colorScheme.onSurface/onSurfaceVariant/secondary directly
    // (rather than through LocalContentColor/LocalAccentTextColor below) fell back
    // to the hero-tint-derived color and ignored the global text color setting.
    // flatText is the same override vivimusicTheme applies at the root; it has to
    // be re-applied here because this MaterialTheme rebuilds the scheme from scratch.
    val resolvedCustomText = remember(appTextColorInt, tint) {
        if (appTextColorInt != 0) {
            resolveAdaptiveCustomTextColor(appTextColorInt, tint.toArgb())
        } else {
            null
        }
    }

    val globalAccentColor = LocalAccentColor.current
    val scheme = remember(base, tint, onDark, globalThemeIsDark, resolvedCustomText, globalAccentColor) {
        val surfaceAdaptedBase = when {
            onDark && !globalThemeIsDark -> {
                val containerLow = androidx.compose.ui.graphics.lerp(tint, Color.Black, 0.18f)
                val container = androidx.compose.ui.graphics.lerp(tint, Color.White, 0.08f)
                val containerHigh = androidx.compose.ui.graphics.lerp(tint, Color.White, 0.14f)
                val containerHighest = androidx.compose.ui.graphics.lerp(tint, Color.White, 0.20f)
                base.copy(
                    surface = tint,
                    background = tint,
                    surfaceContainerLowest = containerLow,
                    surfaceContainerLow = containerLow,
                    surfaceContainer = container,
                    surfaceContainerHigh = containerHigh,
                    surfaceContainerHighest = containerHighest,
                    surfaceVariant = containerHighest,
                    primaryContainer = containerHigh,
                    secondaryContainer = containerHigh,
                    tertiaryContainer = container,
                    surfaceTint = Color.Transparent,
                    outline = Color.White.copy(alpha = 0.28f),
                    outlineVariant = Color.White.copy(alpha = 0.16f),
                )
            }
            !onDark && globalThemeIsDark -> {
                // Reuses applyCuratedBackground (with near-pure-white container separation &
                // neutral dark text) + Light-Mode tuned accent so Dark Mode pastel primary
                // never leaks onto a bright artwork surface.
                base.applyCuratedBackground(tint).applyAccentIcons(globalAccentColor, dark = false)
            }
            else -> base
        }
        val tinted = if (tint.isHueless()) {
            if (onDark) {
                surfaceAdaptedBase.flatText(Color.White).copy(surfaceTint = Color.Transparent)
            } else {
                surfaceAdaptedBase
            }
        } else {
            surfaceAdaptedBase.accentText(tint, onDark)
        }
        if (resolvedCustomText != null) tinted.flatText(resolvedCustomText) else tinted
    }
    val contentColor = resolvedCustomText ?: AppleTokens.onColor(tint)
    val headingColor = resolvedCustomText ?: AppleTokens.onColorHeading(tint)

    if (tint.isHueless() && onDark == globalThemeIsDark) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalAppBackdrop provides backdrop,
            LocalGlassEffectConfig provides adaptedGlassConfig,
            LocalContentColor provides contentColor,
            LocalAccentTextColor provides headingColor,
        ) {
            content()
        }
    } else {
        MaterialTheme(
            colorScheme = scheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalAppBackdrop provides backdrop,
                LocalGlassEffectConfig provides adaptedGlassConfig,
                LocalContentColor provides contentColor,
                LocalAccentTextColor provides headingColor,
            ) {
                content()
            }
        }
    }
}
