package com.convx.music.ui.utils

internal fun computePreferredRefreshRate(
    enableHighRefreshRate: Boolean,
    isPowerSaveMode: Boolean,
    maxSupportedRefreshRate: Float,
): Float = if (enableHighRefreshRate && !isPowerSaveMode && maxSupportedRefreshRate > 0f) {
    maxSupportedRefreshRate
} else {
    0f
}
