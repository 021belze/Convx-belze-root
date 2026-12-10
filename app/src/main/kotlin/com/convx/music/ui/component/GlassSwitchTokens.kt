/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs

@Immutable
internal data class GlassSwitchTrackColors(
    val offColor: Color,
    val onColor: Color,
)

@Immutable
internal data class GlassSwitchThumbTransform(
    val scaleX: Float,
    val scaleY: Float,
    val fillAlpha: Float,
)

internal object GlassSwitchTokens {
    val TrackWidth: Dp = 62.dp
    val TrackHeight: Dp = 28.dp
    val ThumbWidth: Dp = 38.dp
    val ThumbHeight: Dp = 24.dp
    val ThumbPadding: Dp = 2.dp
    val MaxTravel: Dp = TrackWidth - ThumbWidth - ThumbPadding * 2

    private val LightOffColor = Color(0xFF787878).copy(alpha = 0.20f)
    private val LightOnColor = Color(0xFF34C759)
    private val DarkOffColor = Color(0xFF787880).copy(alpha = 0.36f)
    private val DarkOnColor = Color(0xFF30D158)

    fun resolveTrackColors(isLightTheme: Boolean, enabled: Boolean): GlassSwitchTrackColors {
        val baseOff = if (isLightTheme) LightOffColor else DarkOffColor
        val baseOn = if (isLightTheme) LightOnColor else DarkOnColor
        return if (enabled) {
            GlassSwitchTrackColors(offColor = baseOff, onColor = baseOn)
        } else {
            GlassSwitchTrackColors(
                offColor = baseOff.copy(alpha = baseOff.alpha * 0.42f),
                onColor = baseOn.copy(alpha = baseOn.alpha * 0.42f),
            )
        }
    }

    fun clampOvershootFraction(rawFraction: Float): Float =
        rawFraction.coerceIn(-0.10f, 1.10f)

    fun computeThumbTransform(
        pressProgress: Float,
        velocityPxPerSec: Float,
    ): GlassSwitchThumbTransform {
        val p = pressProgress.coerceIn(0f, 1f)
        val baseX = lerp(1f, 1.32f, p)
        val baseY = lerp(1f, 1.36f, p)
        val v = (velocityPxPerSec / 1600f).coerceIn(-1f, 1f)
        val jelloStretch = abs(v) * 0.16f
        val scaleX = (baseX + jelloStretch).coerceIn(0.90f, 1.48f)
        val scaleY = (baseY - jelloStretch * 0.62f).coerceIn(0.82f, 1.42f)
        val fillAlpha = lerp(1f, 0.22f, p)
        return GlassSwitchThumbTransform(
            scaleX = scaleX,
            scaleY = scaleY,
            fillAlpha = fillAlpha,
        )
    }
}
