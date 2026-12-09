/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.floor
import kotlin.random.Random

/**
 * Deterministic pseudo-waveform: [count] bar heights in 0..1, stable for a given
 * [seed] (e.g. a song's mediaId hash) so every play of the same song draws the
 * same shape. Not real amplitude data — a synthetic SoundCloud-style envelope.
 */
fun waveformBars(seed: Int, count: Int): FloatArray {
    val rnd = Random(seed)
    var prev = 0.5f
    return FloatArray(count) {
        // Random-walk so neighbouring bars relate (reads like audio, not white noise).
        prev = (prev + (rnd.nextFloat() - 0.5f) * 0.6f).coerceIn(0.12f, 1f)
        prev
    }
}

/**
 * A scrolling waveform that stays centered on the current playback position.
 * Shows only a fixed [visibleBars] window — bars scroll as the song plays.
 * Both edges fade out progressively via a horizontal alpha mask, so bars
 * dissolve into the background instead of popping in and out.
 * Bars are rounded pill shape.
 */
@Composable
fun ScrollingWaveformSeekBar(
    progress: () -> Float,
    onSeek: (Float) -> Unit,
    playedColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    totalBars: Int = 80,
    visibleBars: Int = 18,
    seed: Int = 0,
    edgeFade: Float = 0.22f,
) {
    val heights = remember(seed, totalBars) { waveformBars(seed, totalBars) }
    var dragOffset by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(seed) { dragOffset = null }
    val latestProgress by rememberUpdatedState(progress)
    val latestOnSeek by rememberUpdatedState(onSeek)

    Canvas(
        modifier = modifier
            .pointerInput(seed, totalBars, visibleBars) {
                detectTapGestures { o ->
                    if (size.width <= 0 || totalBars <= 0) return@detectTapGestures
                    val frac = (o.x / size.width).coerceIn(0f, 1f)
                    val shift = (frac - 0.5f) * visibleBars / totalBars
                    latestOnSeek(((dragOffset ?: latestProgress()) + shift).coerceIn(0f, 1f))
                }
            }
            .pointerInput(seed, totalBars, visibleBars) {
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        if (size.width <= 0 || totalBars <= 0) return@detectHorizontalDragGestures
                        val frac = (o.x / size.width).coerceIn(0f, 1f)
                        dragOffset = ((dragOffset ?: latestProgress()) + (frac - 0.5f) * visibleBars / totalBars).coerceIn(0f, 1f)
                    },
                    onDragEnd = { dragOffset?.let(latestOnSeek); dragOffset = null },
                    onDragCancel = { dragOffset = null },
                ) { change, _ ->
                    if (size.width <= 0 || totalBars <= 0) return@detectHorizontalDragGestures
                    val delta = -change.previousPosition.x + change.position.x
                    val shiftPerPx = visibleBars.toFloat() / totalBars / size.width
                    dragOffset = ((dragOffset ?: latestProgress()) + delta * shiftPerPx).coerceIn(0f, 1f)
                }
            }
    ) {
        val n = heights.size
        if (n == 0 || size.width <= 0f || size.height <= 0f) return@Canvas

        val currentProgress = (dragOffset ?: progress()).coerceIn(0f, 1f)
        val midY = size.height / 2f
        val minH = size.height * 0.15f

        // One fixed-width slot per visible bar. Bars are positioned from a
        // FRACTIONAL first index, so the window glides continuously instead of
        // jumping a whole bar at a time — that snapping is what read as lag.
        val slot = size.width / visibleBars
        val barWidth = slot * 0.55f
        val centerBar = currentProgress * (n - 1)
        val firstBar = centerBar - visibleBars / 2f
        val startIndex = floor(firstBar).toInt()

        for (i in startIndex..(startIndex + visibleBars + 1)) {
            if (i < 0 || i >= n) continue

            val x = (i - firstBar) * slot + slot / 2f
            if (x < -slot || x > size.width + slot) continue

            // Per-bar progressive edge fade replaces CompositingStrategy.Offscreen + DstIn
            // gradient mask: visually identical fade on both ends with zero offscreen FBO.
            val normX = (x / size.width).coerceIn(0f, 1f)
            val edgeAlpha = when {
                edgeFade <= 0f -> 1f
                normX < edgeFade -> (normX / edgeFade).coerceIn(0f, 1f)
                normX > 1f - edgeFade -> ((1f - normX) / edgeFade).coerceIn(0f, 1f)
                else -> 1f
            }
            if (edgeAlpha <= 0.005f) continue

            val h = (heights[i] * size.height * 0.9f).coerceAtLeast(minH)
            val baseColor = if (i <= centerBar) playedColor else trackColor
            val color = if (edgeAlpha < 0.999f) baseColor.copy(alpha = baseColor.alpha * edgeAlpha) else baseColor

            drawRoundRect(
                color = color,
                topLeft = Offset(x - barWidth / 2f, midY - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

@Composable
fun rememberPlaybackFraction(player: Player, isPlaying: Boolean): State<Float> {
    val fraction = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(player, isPlaying) {
        fun sample(minDelta: Float) {
            val duration = player.duration
            val next = if (duration > 0L) {
                (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f)
            } else {
                0f
            }
            if (kotlin.math.abs(next - fraction.floatValue) >= minDelta || next == 0f) {
                fraction.floatValue = next
            }
        }
        if (isPlaying) {
            sample(0f)
            while (isActive) {
                delay(PlayingPollIntervalMs)
                sample(MinPlayingDelta)
            }
        } else {
            while (isActive) {
                sample(0f)
                delay(PausedPollIntervalMs)
            }
        }
    }
    return fraction
}

/** 30 FPS cap with delta gating keeps gliding smooth without 120Hz glass/layer re-record churn. */
private const val PlayingPollIntervalMs = 33L
private const val MinPlayingDelta = 0.0004f

/** Slow enough to keep the app idle, fast enough that a scrub while paused tracks. */
private const val PausedPollIntervalMs = 250L
