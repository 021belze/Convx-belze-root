/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.utils

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp

fun Modifier.fadingEdge(
    left: Dp? = null,
    top: Dp? = null,
    right: Dp? = null,
    bottom: Dp? = null,
) = graphicsLayer(alpha = 0.99f)
    .drawWithCache {
        val topBrush = top?.let {
            val endY = it.toPx()
            if (endY > 0f) {
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = 0f,
                    endY = endY,
                )
            } else null
        }
        val bottomBrush = bottom?.let {
            val startY = size.height - it.toPx()
            if (size.height > startY) {
                Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startY = startY,
                    endY = size.height,
                )
            } else null
        }
        val leftBrush = left?.let {
            val endX = it.toPx()
            if (endX > 0f) {
                Brush.horizontalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startX = 0f,
                    endX = endX,
                )
            } else null
        }
        val rightBrush = right?.let {
            val startX = size.width - it.toPx()
            if (size.width > startX) {
                Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startX = startX,
                    endX = size.width,
                )
            } else null
        }
        onDrawWithContent {
            drawContent()
            topBrush?.let { drawRect(brush = it, blendMode = BlendMode.DstIn) }
            bottomBrush?.let { drawRect(brush = it, blendMode = BlendMode.DstIn) }
            leftBrush?.let { drawRect(brush = it, blendMode = BlendMode.DstIn) }
            rightBrush?.let { drawRect(brush = it, blendMode = BlendMode.DstIn) }
        }
    }

fun Modifier.fadingEdge(
    horizontal: Dp? = null,
    vertical: Dp? = null,
) = fadingEdge(
    left = horizontal,
    right = horizontal,
    top = vertical,
    bottom = vertical,
)
