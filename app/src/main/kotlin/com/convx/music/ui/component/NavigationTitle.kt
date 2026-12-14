/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.convx.music.R
import com.convx.music.ui.theme.AppleTokens

/**
 * Apple Music-style section header (Plan 2.25-3):
 * - Fixed theme ink ([LocalContentColor]) so custom icon accents never tint headings.
 * - Clear typography hierarchy: subtle uppercase-feel overtitle [label], bold tight-tracked
 *   [title], Law-of-Proximity spacing (more room above than below).
 * - Compact icon affordances instead of verbose "See all" / "Play all" text:
 *   inline chevron beside [title] when [onClick] is set, and a crisp circular play button
 *   on the trailing edge when [onPlayAllClick] is set.
 */
@Composable
fun NavigationTitle(
    title: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    thumbnail: (@Composable () -> Unit)? = null,
    color: Color? = null,
    onClick: (() -> Unit)? = null,
    onPlayAllClick: (() -> Unit)? = null,
) {
    val titleColor = color ?: LocalContentColor.current

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.see_all),
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            )
            .padding(
                start = AppleTokens.Gutter,
                end = if (onPlayAllClick != null) AppleTokens.Gutter - 6.dp else AppleTokens.Gutter,
                top = if (onPlayAllClick != null && label.isNullOrBlank()) 8.dp else 14.dp,
                bottom = if (onPlayAllClick != null && label.isNullOrBlank()) 0.dp else 4.dp,
            ),
    ) {
        thumbnail?.invoke()

        Column(
            verticalArrangement = Arrangement.spacedBy(1.dp),
            modifier = Modifier.weight(1f),
        ) {
            label?.takeIf { it.isNotBlank() }?.let { overtitle ->
                Text(
                    text = overtitle,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.04.em,
                    color = titleColor.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    fontSize = AppleTokens.SectionHeader,
                    lineHeight = AppleTokens.SectionHeaderLineHeight,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.025).em,
                    color = titleColor,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )

                if (onClick != null) {
                    Icon(
                        painter = painterResource(R.drawable.chevron_right_px),
                        contentDescription = null,
                        tint = titleColor.copy(alpha = 0.50f),
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(18.dp),
                    )
                }
            }
        }

        if (onPlayAllClick != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClick = onPlayAllClick,
                    ),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(titleColor.copy(alpha = 0.10f), CircleShape),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.play_applemusic),
                        contentDescription = stringResource(R.string.play_all),
                        tint = titleColor,
                        modifier = Modifier
                            .padding(start = 1.5.dp)
                            .size(13.dp),
                    )
                }
            }
        }
    }
}
