/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import com.convx.music.constants.AppBarHeight

private val DarkChromeScrimGradientBrush = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.55f),
    0.35f to Color.Black.copy(alpha = 0.4f),
    0.7f to Color.Black.copy(alpha = 0.12f),
    1f to Color.Transparent,
)

@Composable
private fun rememberChromeScrimBrush(): Brush {
    val bgColor = MaterialTheme.colorScheme.background
    val contentIsLight = LocalContentColor.current.luminance() > 0.5f
    val isDark = bgColor.luminance() <= 0.5f || contentIsLight
    return remember(isDark, bgColor) {
        if (isDark) {
            DarkChromeScrimGradientBrush
        } else {
            Brush.verticalGradient(
                0f to bgColor.copy(alpha = 0.78f),
                0.35f to bgColor.copy(alpha = 0.45f),
                0.7f to bgColor.copy(alpha = 0.12f),
                1f to Color.Transparent,
            )
        }
    }
}

/**
 * How far a hero-header list has scrolled past its art, 0..1 — feeds
 * [ChromeScrim]'s intensity. Shared by Artist/Album/Playlist screens so the
 * floating back/share button row stays legible over regular content, not
 * just the hero art it starts over.
 */
@Composable
fun rememberChromeScrimProgressState(lazyListState: LazyListState, thresholdPx: Float = 300f): State<Float> {
    return remember(lazyListState, thresholdPx) {
        derivedStateOf {
            val scrolledPx = if (lazyListState.firstVisibleItemIndex == 0) {
                lazyListState.firstVisibleItemScrollOffset.toFloat()
            } else {
                thresholdPx
            }
            (scrolledPx / thresholdPx).coerceIn(0f, 1f)
        }
    }
}

@Composable
fun rememberChromeScrimProgress(lazyListState: LazyListState, thresholdPx: Float = 300f): Float {
    val progress by rememberChromeScrimProgressState(lazyListState, thresholdPx)
    return progress
}

@Composable
fun rememberChromeScrimProgressState(lazyGridState: LazyGridState, thresholdPx: Float = 300f): State<Float> {
    return remember(lazyGridState, thresholdPx) {
        derivedStateOf {
            val scrolledPx = if (lazyGridState.firstVisibleItemIndex == 0) {
                lazyGridState.firstVisibleItemScrollOffset.toFloat()
            } else {
                thresholdPx
            }
            (scrolledPx / thresholdPx).coerceIn(0f, 1f)
        }
    }
}

@Composable
fun rememberChromeScrimProgress(lazyGridState: LazyGridState, thresholdPx: Float = 300f): Float {
    val progress by rememberChromeScrimProgressState(lazyGridState, thresholdPx)
    return progress
}

/**
 * Progressive dark scrim behind a hero screen's floating back/share chrome —
 * transparent at the very top (over the hero art), fading to a dark shade
 * once scrolled past it. Uses a single cached vertical gradient modulated via
 * [graphicsLayer] alpha so scrolling never allocates a new Brush per frame.
 */
@Composable
fun ChromeScrim(progress: Float, modifier: Modifier = Modifier) {
    val scrimBrush = rememberChromeScrimBrush()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AppBarHeight * 2.5f)
            .graphicsLayer { alpha = progress.coerceIn(0f, 1f) }
            .background(scrimBrush)
    )
}

/** Zero-recomposition overload: reads [progressState] strictly inside the draw phase. */
@Composable
fun ChromeScrim(progressState: State<Float>, modifier: Modifier = Modifier) {
    val scrimBrush = rememberChromeScrimBrush()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AppBarHeight * 2.5f)
            .graphicsLayer { alpha = progressState.value.coerceIn(0f, 1f) }
            .background(scrimBrush)
    )
}

/** Zero-recomposition overload: reads [lazyListState] strictly inside the draw phase. */
@Composable
fun ChromeScrim(
    lazyListState: LazyListState,
    modifier: Modifier = Modifier,
    thresholdPx: Float = 300f,
) {
    val scrimBrush = rememberChromeScrimBrush()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AppBarHeight * 2.5f)
            .graphicsLayer {
                val scrolledPx = if (lazyListState.firstVisibleItemIndex == 0) {
                    lazyListState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    thresholdPx
                }
                alpha = (scrolledPx / thresholdPx).coerceIn(0f, 1f)
            }
            .background(scrimBrush)
    )
}
