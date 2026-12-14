/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.convx.music.LocalPlayerAwareWindowInsets
import com.convx.music.R
import com.convx.music.ui.utils.isScrollingUp

private val FabEnterTransition =
    slideInVertically(spring(dampingRatio = 0.8f, stiffness = 380f)) { it / 2 } +
        fadeIn(tween(180)) +
        scaleIn(spring(dampingRatio = 0.8f, stiffness = 380f), initialScale = 0.8f)

private val FabExitTransition =
    slideOutVertically(spring(dampingRatio = 1.0f, stiffness = 400f)) { it / 2 } +
        fadeOut(tween(150)) +
        scaleOut(spring(dampingRatio = 1.0f, stiffness = 400f), targetScale = 0.8f)

@Composable
private fun FabColumn(
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    onRecognitionClick: (() -> Unit)?,
    useBackdropGlass: Boolean,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp)
    ) {
        if (onRecognitionClick != null) {
            GlassCircleButton(
                onClick = onRecognitionClick,
                forceFlat = !useBackdropGlass,
            ) {
                Icon(
                    painter = painterResource(R.drawable.mic),
                    contentDescription = stringResource(R.string.recognize_music),
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        GlassCircleButton(
            onClick = onClick,
            size = 56.dp,
            forceFlat = !useBackdropGlass,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
            )
        }
    }
}

@Composable
fun BoxScope.HideOnScrollFAB(
    visible: Boolean = true,
    lazyListState: LazyListState,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    onRecognitionClick: (() -> Unit)? = null,
    useBackdropGlass: Boolean = false,
) {
    AnimatedVisibility(
        visible = visible && lazyListState.isScrollingUp(),
        enter = FabEnterTransition,
        exit = FabExitTransition,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
    ) {
        FabColumn(
            icon = icon,
            onClick = onClick,
            onRecognitionClick = onRecognitionClick,
            useBackdropGlass = useBackdropGlass,
        )
    }
}

@Composable
fun BoxScope.HideOnScrollFAB(
    visible: Boolean = true,
    lazyListState: LazyGridState,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    onRecognitionClick: (() -> Unit)? = null,
    useBackdropGlass: Boolean = false,
) {
    AnimatedVisibility(
        visible = visible && lazyListState.isScrollingUp(),
        enter = FabEnterTransition,
        exit = FabExitTransition,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
    ) {
        FabColumn(
            icon = icon,
            onClick = onClick,
            onRecognitionClick = onRecognitionClick,
            useBackdropGlass = useBackdropGlass,
        )
    }
}

@Composable
fun BoxScope.HideOnScrollFAB(
    visible: Boolean = true,
    scrollState: ScrollState,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    onRecognitionClick: (() -> Unit)? = null,
    useBackdropGlass: Boolean = false,
) {
    AnimatedVisibility(
        visible = visible && scrollState.isScrollingUp(),
        enter = FabEnterTransition,
        exit = FabExitTransition,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
    ) {
        FabColumn(
            icon = icon,
            onClick = onClick,
            onRecognitionClick = onRecognitionClick,
            useBackdropGlass = useBackdropGlass,
        )
    }
}
