/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.component

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.convx.music.ui.component.shapes.ContinuousRoundedRectangle
import com.convx.music.ui.utils.bounceClick

private val GlassMenuSectionShape = ContinuousRoundedRectangle(18.dp)
private val GlassMenuThumbnailShape = ContinuousRoundedRectangle(14.dp)

/**
 * Shared transparent header for Large Glass Popups ([OverlayMenu]):
 * replaces boxy opaque [SongListItem]/[SwipeToSongBox] or Material3 [ListItem] backgrounds
 * with a clean, edge-aligned cover + title/subtitle + glass action pill.
 */
@Composable
fun GlassMenuHeader(
    thumbnailUrl: String?,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    thumbnailShape: Shape = GlassMenuThumbnailShape,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val contentColor = LocalContentColor.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        if (!thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(52.dp)
                    .clip(thumbnailShape),
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(),
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingContent != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailingContent()
        }
    }
}

/**
 * Translucent circular action button for menu headers (e.g. Like/Bookmark) that blends
 * naturally with the glass popup surface instead of painting a solid rectangle.
 */
@Composable
fun GlassMenuIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val contentColor = LocalContentColor.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(contentColor.copy(alpha = 0.10f), CircleShape)
            .border(0.5.dp, contentColor.copy(alpha = 0.14f), CircleShape)
            .bounceClick(onClick = onClick),
    ) {
        content()
    }
}

@Composable
fun Material3MenuGroup(
    items: List<Material3MenuItemData>
) {
    if (items.isEmpty()) return
    val isGlassPopup = LocalGlassPopupSurface.current
    if (isGlassPopup) {
        val palette = GlassPopupSurfaceDefaults.palette(LocalGlassPopupIsLight.current)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(GlassMenuSectionShape)
                .background(palette.sectionFill, GlassMenuSectionShape)
                .border(0.5.dp, palette.sectionBorder, GlassMenuSectionShape)
                .animateContentSize(),
        ) {
            items.forEachIndexed { index, item ->
                val customTint = item.cardColors?.containerColor?.takeIf { it.isSpecified }?.copy(alpha = 0.22f)
                val rowContentColor = item.cardColors?.contentColor?.takeIf { it.isSpecified } ?: palette.contentColor
                CompositionLocalProvider(LocalContentColor provides rowContentColor) {
                    Material3MenuItemRow(
                        item = item,
                        isGlassPopup = true,
                        modifier = if (customTint != null) Modifier.background(customTint) else Modifier,
                    )
                }
                if (index < items.lastIndex) {
                    PopoverDivider()
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEachIndexed { index, item ->
            val shape = when {
                items.size == 1 -> RoundedCornerShape(24.dp)
                index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                index == items.size - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
                else -> RoundedCornerShape(6.dp)
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
                shape = shape,
                colors = item.cardColors ?: CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Material3MenuItemRow(item = item, isGlassPopup = false)
            }
        }
    }
}

@Composable
private fun Material3MenuItemRow(
    item: Material3MenuItemData,
    isGlassPopup: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                enabled = item.onClick != null,
                onClick = { item.onClick?.invoke() }
            )
            .padding(
                horizontal = if (isGlassPopup) 16.dp else 20.dp,
                vertical = if (isGlassPopup) 13.dp else 16.dp,
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item.icon?.let { icon ->
            icon()
            Spacer(modifier = Modifier.width(if (isGlassPopup) 14.dp else 16.dp))
        }

        Column(
            modifier = Modifier.weight(1f)
        ) {
            ProvideTextStyle(
                if (isGlassPopup) {
                    MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        color = LocalContentColor.current,
                    )
                } else {
                    MaterialTheme.typography.titleMedium
                }
            ) {
                item.title()
            }

            item.description?.let { desc ->
                Spacer(modifier = Modifier.height(2.dp))
                val secondaryColor = if (isGlassPopup) {
                    GlassPopupSurfaceDefaults.palette(LocalGlassPopupIsLight.current).secondaryContentColor
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                ProvideTextStyle(
                    MaterialTheme.typography.bodyMedium.copy(
                        color = secondaryColor
                    )
                ) {
                    desc()
                }
            }
        }
        item.trailingContent?.let { trailing ->
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

data class Material3MenuItemData(
    val icon: (@Composable () -> Unit)? = null,
    val title: @Composable () -> Unit,
    val description: (@Composable () -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
    val cardColors: CardColors? = null,
    val trailingContent: (@Composable () -> Unit)? = null
)
