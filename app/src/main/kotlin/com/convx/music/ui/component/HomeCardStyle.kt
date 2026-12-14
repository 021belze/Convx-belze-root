/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.convx.music.constants.HomeCardCornerRadiusOverrideKey
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.theme.AppleTokens
import com.convx.music.utils.rememberPreference

/**
 * Pure policy for Home card hairline rims across Light & Dark themes.
 */
internal object HomeCardStylePolicy {
    fun rimColor(isDarkSurface: Boolean): Color = if (isDarkSurface) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
}

/**
 * Shared squircle card shape for Home hero, community, and discover cards,
 * respecting the user's [HomeCardCornerRadiusOverrideKey] when set.
 */
@Composable
fun rememberHomeCardShape(): Shape {
    val (cornerOverride) = rememberPreference(HomeCardCornerRadiusOverrideKey, 0)
    return remember(cornerOverride) {
        val radius = if (cornerOverride > 0) cornerOverride.dp else AppleTokens.CardCornerLarge
        ContinuousRoundedRectangle(radius)
    }
}

/**
 * Subtle Apple-style 0.75dp hairline rim that lifts Home cards cleanly off both
 * dark and light (including Pure White) surfaces without heavy Material elevation shadows.
 */
@Composable
fun Modifier.homeCardRim(shape: Shape): Modifier {
    val isDark = MaterialTheme.colorScheme.background.luminance() <= 0.5f
    val rimColor = HomeCardStylePolicy.rimColor(isDark)
    return this.border(width = 0.75.dp, color = rimColor, shape = shape)
}
