/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.extensions

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.music.innertube.utils.parseCookieString
import com.convx.music.constants.InnerTubeCookieKey
import com.convx.music.constants.YtmSyncKey
import com.convx.music.utils.dataStore
import com.convx.music.utils.get

fun String?.hasAuthCookie(): Boolean {
    if (this.isNullOrBlank()) return false
    val parsed = parseCookieString(this)
    return "SAPISID" in parsed || "__Secure-1PAPISID" in parsed || "__Secure-3PAPISID" in parsed
}

fun Context.isSyncEnabled(): Boolean =
    dataStore.get(YtmSyncKey, true) && isUserLoggedIn()

fun Context.isUserLoggedIn(): Boolean {
    val cookie = dataStore[InnerTubeCookieKey] ?: ""
    return cookie.hasAuthCookie() && isInternetConnected()
}

fun Context.isInternetConnected(): Boolean {
    return try {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val networkCapabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
        networkCapabilities != null &&
            networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (_: Exception) {
        false
    }
}
