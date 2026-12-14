package com.convx.music.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.convx.music.R
import com.convx.music.constants.ThumbnailRoundedShape
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.theme.AppleTokens
import com.convx.music.ui.utils.bounceClick

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RandomizeGridItem(
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadiusDp: Int = 0,
    label: String = stringResource(R.string.shuffle),
) {
    // When isLoading is true, multiplier goes to 0 (moving dots to center)
    // When isLoading is false, multiplier goes to 1 (moving dots to corners)
    val dotOffsetMultiplier by animateFloatAsState(
        targetValue = if (isLoading) 0f else 1f,
        animationSpec = tween(durationMillis = 600),
        label = "dotOffset"
    )

    val loadingAlpha by animateFloatAsState(
        targetValue = if (isLoading) 1f else 0f,
        animationSpec = tween(durationMillis = 400),
        label = "loadingAlpha"
    )

    val shape =
        if (cornerRadiusDp > 0) ContinuousRoundedRectangle(cornerRadiusDp.dp) else ThumbnailRoundedShape

    // Uses the exact same Column + weight(1f).aspectRatio(1f) + 2-line caption geometry
    // as SpeedDialGridItem so the Shuffle tile is pixel-identical in size to every song tile.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .bounceClick(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .aspectRatio(1f)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .homeCardRim(shape),
            contentAlignment = Alignment.Center
        ) {
            // Die Dots (5-pattern) scaled proportionally to the tile so extreme fontScale
            // or compact height overrides never clip corner dots or the loader.
            val dotColor = MaterialTheme.colorScheme.onSurface
            val tileMinDim = minOf(maxWidth, maxHeight)
            val dotSize = (tileMinDim * 0.11f).coerceIn(6.dp, 12.dp)
            val padding = (tileMinDim * 0.20f).coerceIn(10.dp, 22.dp)
            val loaderSize = (tileMinDim * 0.42f).coerceIn(22.dp, 42.dp)

            // Top Left
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset((-padding * dotOffsetMultiplier).roundToPx(), (-padding * dotOffsetMultiplier).roundToPx()) }
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            // Top Right
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset((padding * dotOffsetMultiplier).roundToPx(), (-padding * dotOffsetMultiplier).roundToPx()) }
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            // Center
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            // Bottom Left
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset((-padding * dotOffsetMultiplier).roundToPx(), (padding * dotOffsetMultiplier).roundToPx()) }
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            // Bottom Right
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset { IntOffset((padding * dotOffsetMultiplier).roundToPx(), (padding * dotOffsetMultiplier).roundToPx()) }
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
            )

            // Composed only while visible so Material3's LoadingIndicator never ticks at idle.
            if (loadingAlpha > 0f) {
                Box(modifier = Modifier.graphicsLayer { alpha = loadingAlpha }) {
                    LoadingIndicator(
                        modifier = Modifier.size(loaderSize),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Text(
            text = label,
            fontSize = AppleTokens.Caption,
            lineHeight = AppleTokens.CaptionLineHeight,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            minLines = 2,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = AppleTokens.TextGap * 3)
                .fillMaxWidth(),
        )
    }
}
