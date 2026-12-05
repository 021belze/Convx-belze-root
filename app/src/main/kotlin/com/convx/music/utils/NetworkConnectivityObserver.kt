/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks the app's active default network using registerDefaultNetworkCallback (API 24+),
 * avoiding stale activeNetwork reads during onLost() and late onCapabilitiesChanged() callbacks
 * delivered for an already-lost network.
 */
class NetworkConnectivityObserver(context: Context) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    @Volatile
    private var currentDefaultNetwork: Network? = null
    @Volatile
    private var lastLostNetwork: Network? = null
    @Volatile
    private var lastValidatedNetwork: Network? = null
    @Volatile
    private var isCallbackRegistered: Boolean = false
    private val _networkStatus = MutableStateFlow(isCurrentlyConnected())
    val networkStatus: StateFlow<Boolean> = _networkStatus.asStateFlow()
    private val _networkGeneration = MutableStateFlow(0L)
    val networkGeneration: StateFlow<Long> = _networkGeneration.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (lastLostNetwork == network) {
                lastLostNetwork = null
            }
            currentDefaultNetwork = network
            val caps = runCatching { connectivityManager.getNetworkCapabilities(network) }.getOrNull()
            val validated = caps != null && hasValidatedInternet(caps)
            _networkStatus.value = validated
            updateValidatedNetwork(network, validated)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val activeNet = currentDefaultNetwork
            val validated = hasValidatedInternet(networkCapabilities)
            if (shouldAcceptCapabilitiesUpdate(
                    callbackNetwork = network,
                    currentDefault = activeNet,
                    lastLost = lastLostNetwork,
                    isPlatformActiveNetwork = {
                        runCatching { connectivityManager.activeNetwork == network }.getOrDefault(false)
                    },
                )
            ) {
                currentDefaultNetwork = network
                _networkStatus.value = validated
                updateValidatedNetwork(network, validated)
            }
        }

        override fun onLost(network: Network) {
            // Do NOT query connectivityManager.activeNetwork here: Android often still returns
            // the just-lost Wi-Fi network until after onLost() finishes, which left status stuck true.
            lastLostNetwork = network
            if (currentDefaultNetwork == null || currentDefaultNetwork == network) {
                currentDefaultNetwork = null
                lastValidatedNetwork = null
                _networkStatus.value = false
            }
        }

        override fun onUnavailable() {
            currentDefaultNetwork = null
            lastValidatedNetwork = null
            _networkStatus.value = false
        }
    }

    init {
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
            isCallbackRegistered = true
        } catch (e: Exception) {
            isCallbackRegistered = false
            // Fallback: use synchronous check if callback registration fails
            _networkStatus.value = isCurrentlyConnected()
        }

        // Sync initial state
        refreshNow()
    }

    fun unregister() {
        if (!isCallbackRegistered) return
        isCallbackRegistered = false
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
    }

    /**
     * Synchronously re-evaluates platform default network state and updates [networkStatus].
     */
    fun refreshNow(): Boolean {
        val active = runCatching { connectivityManager.activeNetwork }.getOrNull()
        val connected = if (active == null) {
            false
        } else {
            val caps = runCatching { connectivityManager.getNetworkCapabilities(active) }.getOrNull()
            caps != null && hasValidatedInternet(caps)
        }
        currentDefaultNetwork = if (connected) active else null
        if (connected && lastLostNetwork == active) {
            lastLostNetwork = null
        }
        _networkStatus.value = connected
        updateValidatedNetwork(if (connected) active else null, connected)
        return connected
    }

    private fun updateValidatedNetwork(network: Network?, validated: Boolean) {
        if (validated && network != null) {
            if (shouldAdvanceNetworkGeneration(lastValidatedNetwork, network, true)) {
                lastValidatedNetwork = network
                _networkGeneration.value = _networkGeneration.value + 1L
            }
        } else if (network == null || lastValidatedNetwork == network) {
            lastValidatedNetwork = null
        }
    }

    private fun hasValidatedInternet(capabilities: NetworkCapabilities): Boolean =
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

    /**
     * Check current connectivity state synchronously
     */
    fun isCurrentlyConnected(): Boolean {
        return try {
            val activeNetwork = connectivityManager.activeNetwork
            val networkCapabilities = connectivityManager.getNetworkCapabilities(activeNetwork)
            networkCapabilities != null && hasValidatedInternet(networkCapabilities)
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        internal fun <T> shouldAdvanceNetworkGeneration(
            previousValidated: T?,
            newNetwork: T?,
            isValidated: Boolean,
        ): Boolean = isValidated && newNetwork != null && previousValidated != newNetwork

        /**
         * Pure guard used by [onCapabilitiesChanged] so a late capability callback for an
         * already-lost network (delivered after [onLost] cleared [currentDefault]) cannot flip
         * connectivity status back to true.
         */
        internal fun <T> shouldAcceptCapabilitiesUpdate(
            callbackNetwork: T,
            currentDefault: T?,
            lastLost: T?,
            isPlatformActiveNetwork: () -> Boolean,
        ): Boolean {
            if (currentDefault != null) {
                return currentDefault == callbackNetwork
            }
            if (lastLost != null && lastLost == callbackNetwork) {
                return false
            }
            return isPlatformActiveNetwork()
        }
    }
}
