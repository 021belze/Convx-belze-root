/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.convx.music.R
import com.convx.music.constants.LibraryViewType
import com.convx.music.ui.component.backdrop.backdrops.rememberLayerBackdrop

internal fun toggleLibraryViewType(current: LibraryViewType): LibraryViewType =
    when (current) {
        LibraryViewType.LIST -> LibraryViewType.GRID
        LibraryViewType.GRID -> LibraryViewType.LIST
    }

/**
 * Single-tap Liquid Glass toggle button replacing the legacy two-button Material 3
 * List/Grid segmented toggle across Library screens.
 *
 * Shows the icon of the mode tapping will switch into (grid icon while in List view,
 * list icon while in Grid view) with a spring scale-fade icon morph.
 */
@Composable
fun GlassViewToggleButton(
    viewType: LibraryViewType,
    onViewTypeChange: (LibraryViewType) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val nextMode = toggleLibraryViewType(viewType)
    val stateLabel = if (viewType == LibraryViewType.LIST) {
        stringResource(R.string.view_mode_list)
    } else {
        stringResource(R.string.view_mode_grid)
    }
    val actionLabel = if (nextMode == LibraryViewType.GRID) {
        stringResource(R.string.switch_to_grid_view)
    } else {
        stringResource(R.string.switch_to_list_view)
    }

    // In-list glass button sits inside MainActivity's `layerBackdrop(appBackdrop)`:
    // isolate with an unattached backdrop so Android 12+ never triggers a RenderNode cycle.
    val safeBackdrop = rememberLayerBackdrop()
    CompositionLocalProvider(LocalAppBackdrop provides safeBackdrop) {
        GlassCircleButton(
            onClick = { onViewTypeChange(nextMode) },
            size = size,
            modifier = modifier.semantics {
                role = Role.Button
                stateDescription = stateLabel
                contentDescription = actionLabel
            },
        ) {
            AnimatedContent(
                targetState = nextMode,
                transitionSpec = {
                    (fadeIn(tween(150)) + scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
                    )) togetherWith (fadeOut(tween(110)) + scaleOut(targetScale = 0.72f))
                },
                label = "glass_view_toggle_icon",
            ) { targetIconMode ->
                Icon(
                    painter = painterResource(
                        when (targetIconMode) {
                            LibraryViewType.LIST -> R.drawable.list
                            LibraryViewType.GRID -> R.drawable.grid_view
                        }
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
