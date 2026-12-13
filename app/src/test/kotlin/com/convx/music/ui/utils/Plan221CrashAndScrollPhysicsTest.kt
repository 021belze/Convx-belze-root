/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.utils

import androidx.compose.ui.graphics.Color
import com.convx.music.constants.LibraryBackgroundMode
import com.convx.music.playback.deliverNotificationUpdateSafely
import com.convx.music.ui.screens.library.resolveLibraryMixBackgroundTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan221CrashAndScrollPhysicsTest {

    // --- 2.21-D1: SafeMediaNotificationProvider async FGS guard ---

    @Test
    fun `deliverNotificationUpdateSafely skips delivery once service is destroyed`() {
        var delivered = false
        var fgsDeniedCalled = false
        deliverNotificationUpdateSafely(
            isDestroyed = { true },
            deliver = { delivered = true },
            onFgsDenied = { fgsDeniedCalled = true },
        )
        assertFalse("Destroyed service must drop late async artwork callbacks", delivered)
        assertFalse(fgsDeniedCalled)
    }

    @Test
    fun `deliverNotificationUpdateSafely catches FGS denied exception and invokes fallback without crashing`() {
        var fallbackError: Throwable? = null
        val simulatedFgsDenied = IllegalStateException("mAllowStartForeground false")
        deliverNotificationUpdateSafely(
            isDestroyed = { false },
            deliver = { throw simulatedFgsDenied },
            onFgsDenied = { fallbackError = it },
            isFgsDenied = { it === simulatedFgsDenied },
        )
        assertEquals(simulatedFgsDenied, fallbackError)
    }

    @Test(expected = IllegalStateException::class)
    fun `deliverNotificationUpdateSafely rethrows unrelated IllegalStateException`() {
        deliverNotificationUpdateSafely(
            isDestroyed = { false },
            deliver = { throw IllegalStateException("unrelated state bug") },
            onFgsDenied = {},
            isFgsDenied = { false },
        )
    }

    // --- 2.21-U1: Library background stays solid following theme color ---

    @Test
    fun `resolveLibraryMixBackgroundTint keeps solid theme background even when THUMBNAIL_BLUR is stored`() {
        val themeBg = Color(0xFF121212)
        val appBg = Color(0xFF202020)
        val themeWash = Color(0xFF3A1B22)

        assertEquals(
            themeBg,
            resolveLibraryMixBackgroundTint(
                isDarkTheme = true,
                pureBlackHero = false,
                customBackground = false,
                libraryBackgroundMode = LibraryBackgroundMode.THUMBNAIL_BLUR,
                themeBackground = themeBg,
                appBackgroundColor = appBg,
                themeWashColor = themeWash,
            ),
        )
        // Custom wallpaper takes precedence even when pureBlackHero is enabled in Dark Mode.
        assertEquals(
            appBg,
            resolveLibraryMixBackgroundTint(
                isDarkTheme = true,
                pureBlackHero = true,
                customBackground = true,
                libraryBackgroundMode = LibraryBackgroundMode.PLAIN,
                themeBackground = themeBg,
                appBackgroundColor = appBg,
                themeWashColor = themeWash,
            ),
        )
        assertEquals(
            themeWash,
            resolveLibraryMixBackgroundTint(
                isDarkTheme = true,
                pureBlackHero = false,
                customBackground = false,
                libraryBackgroundMode = LibraryBackgroundMode.THEME,
                themeBackground = themeBg,
                appBackgroundColor = appBg,
                themeWashColor = themeWash,
            ),
        )
    }

    // --- 2.21-U2: heroPullZoom pre-fling velocity guard ---

    @Test
    fun `shouldHeroPreFlingConsume does not swallow upward flick into content when residual top pull exists`() {
        assertFalse(shouldHeroPreFlingConsume(rawPull = 0f, availableVelocityY = -2000f))
        assertFalse(
            "Residual top pull (+12px) with upward flick (-1800px/s) must let list fling",
            shouldHeroPreFlingConsume(rawPull = 12f, availableVelocityY = -1800f),
        )
        assertFalse(
            "Residual bottom pull (-12px) with downward flick (+1800px/s) must let list fling",
            shouldHeroPreFlingConsume(rawPull = -12f, availableVelocityY = 1800f),
        )
        assertTrue(
            "Releasing a top pull at rest (0 velocity) must spring return",
            shouldHeroPreFlingConsume(rawPull = 60f, availableVelocityY = 0f),
        )
        assertTrue(
            "Flicking deeper into top edge must run edge bounce spring",
            shouldHeroPreFlingConsume(rawPull = 60f, availableVelocityY = 900f),
        )
    }

    // --- 2.21-U3: Smooth fling friction & FAB scroll direction hysteresis ---

    @Test
    fun `resolveSmoothFlingFriction applies lighter iOS decay only when iOS overscroll is enabled`() {
        assertEquals(SmoothIosFlingFrictionMultiplier, resolveSmoothFlingFriction(true), 0.0001f)
        assertEquals(1.0f, resolveSmoothFlingFriction(false), 0.0001f)
        assertTrue(SmoothIosFlingFrictionMultiplier < 1.0f)
    }

    @Test
    fun `computeIsScrollingUpWithHysteresis ignores micro-jitter below threshold and flips cleanly beyond it`() {
        // Micro-jitter (< 28px) keeps previous direction (true).
        assertTrue(
            computeIsScrollingUpWithHysteresis(
                previousIndex = 2,
                previousOffset = 100,
                currentIndex = 2,
                currentOffset = 115,
                lastScrollingUp = true,
            ),
        )
        // Deliberate downward scroll (>= 28px) flips to false.
        assertFalse(
            computeIsScrollingUpWithHysteresis(
                previousIndex = 2,
                previousOffset = 100,
                currentIndex = 2,
                currentOffset = 132,
                lastScrollingUp = true,
            ),
        )
        // Crossing item index boundary flips immediately.
        assertTrue(
            computeIsScrollingUpWithHysteresis(
                previousIndex = 3,
                previousOffset = 0,
                currentIndex = 2,
                currentOffset = 200,
                lastScrollingUp = false,
            ),
        )
    }
}
