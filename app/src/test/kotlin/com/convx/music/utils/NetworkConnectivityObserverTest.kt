/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkConnectivityObserverTest {

    @Test
    fun rejectsStaleCapabilitiesCallbackForRecentlyLostNetwork() {
        val accepted = NetworkConnectivityObserver.shouldAcceptCapabilitiesUpdate(
            callbackNetwork = "wifi-1",
            currentDefault = null,
            lastLost = "wifi-1",
            isPlatformActiveNetwork = { true },
        )
        assertFalse(accepted)
    }

    @Test
    fun acceptsCapabilitiesCallbackForCurrentDefaultNetwork() {
        val accepted = NetworkConnectivityObserver.shouldAcceptCapabilitiesUpdate(
            callbackNetwork = "wifi-1",
            currentDefault = "wifi-1",
            lastLost = null,
            isPlatformActiveNetwork = { false },
        )
        assertTrue(accepted)
    }

    @Test
    fun rejectsCapabilitiesCallbackForNonDefaultSecondaryNetwork() {
        val accepted = NetworkConnectivityObserver.shouldAcceptCapabilitiesUpdate(
            callbackNetwork = "cell-2",
            currentDefault = "wifi-1",
            lastLost = null,
            isPlatformActiveNetwork = { true },
        )
        assertFalse(accepted)
    }

    @Test
    fun acceptsNewActiveNetworkAfterPreviousNetworkLost() {
        val accepted = NetworkConnectivityObserver.shouldAcceptCapabilitiesUpdate(
            callbackNetwork = "cell-2",
            currentDefault = null,
            lastLost = "wifi-1",
            isPlatformActiveNetwork = { true },
        )
        assertTrue(accepted)
    }

    @Test
    fun rejectsNonActiveNetworkWhenNoDefaultSet() {
        val accepted = NetworkConnectivityObserver.shouldAcceptCapabilitiesUpdate(
            callbackNetwork = "cell-2",
            currentDefault = null,
            lastLost = "wifi-1",
            isPlatformActiveNetwork = { false },
        )
        assertFalse(accepted)
    }

    @Test
    fun advancesGenerationOnFirstValidatedNetwork() {
        assertTrue(
            NetworkConnectivityObserver.shouldAdvanceNetworkGeneration(
                previousValidated = null,
                newNetwork = "wifi-1",
                isValidated = true,
            )
        )
    }

    @Test
    fun doesNotAdvanceGenerationForSameValidatedNetwork() {
        assertFalse(
            NetworkConnectivityObserver.shouldAdvanceNetworkGeneration(
                previousValidated = "wifi-1",
                newNetwork = "wifi-1",
                isValidated = true,
            )
        )
    }

    @Test
    fun doesNotAdvanceGenerationWhenNotValidated() {
        assertFalse(
            NetworkConnectivityObserver.shouldAdvanceNetworkGeneration(
                previousValidated = "wifi-1",
                newNetwork = "cell-2",
                isValidated = false,
            )
        )
    }

    @Test
    fun advancesGenerationWhenSwitchingFromWifiToCellular() {
        assertTrue(
            NetworkConnectivityObserver.shouldAdvanceNetworkGeneration(
                previousValidated = "wifi-1",
                newNetwork = "cell-2",
                isValidated = true,
            )
        )
    }

    @Test
    fun advancesGenerationWhenSameNetworkRecoversAfterLoss() {
        // onLost clears lastValidatedNetwork to null, so recovery advances generation.
        assertTrue(
            NetworkConnectivityObserver.shouldAdvanceNetworkGeneration(
                previousValidated = null,
                newNetwork = "wifi-1",
                isValidated = true,
            )
        )
    }
}
