/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import androidx.datastore.preferences.core.edit
import com.music.innertube.YouTube
import com.convx.music.constants.VisitorDataKey
import com.convx.music.utils.cipher.CipherDeobfuscator
import com.convx.music.utils.PlaybackLogManager
import com.convx.music.utils.PlaybackLogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.atomic.AtomicInteger

/**
 * Manages bot detection mitigation by tracking playback failures and
 * rotating guest identities (visitorData) when necessary.
 *
 * Key improvements:
 * - Locale preservation: snapshot region/language before rotation and restore it
 *   to ensure new visitorData is issued for the user's correct country.
 * - Immediate rotation: removed thresholds/cooldowns for faster playback recovery.
 * - Surgical rotation: only clears visitorData, not the entire session.
 */
object BotDetectionMitigator {
    private const val TAG = "BotDetectionMitigator"

    private val failureCount = AtomicInteger(0)

    // Guards rotateGuestSession(): several concurrent playback/download failures
    // can each call it at once (e.g. DownloadUtil launches one coroutine per
    // queued song). Without this, each caller independently nulls out then
    // re-fetches visitorData in parallel — a slower fetch can clobber a faster
    // one's freshly-issued token, and requests in between see a null window.
    private val rotationMutex = Mutex()

    // Error reasons that indicate geographic restriction – NOT a bot signal.
    // IMPORTANT: Keep these specific to avoid false positives.
    private val GEO_ERROR_SIGNATURES = listOf(
        "not available in your country",
        "not available in your region",
        "not available in this country",
        "not available in this region",
        "geo-restricted",
        "GEO_RESTRICTED",
        "NOT_AVAILABLE_IN_THIS_COUNTRY",
        "only available in certain countries",
        "country restriction",
        "region restriction",
    )

    // Error reasons that strongly suggest bot / IP flagging by YouTube.
    // Deliberately exclude bare "Sign in to confirm" (matches "Sign in to confirm your age")
    // and "This content isn't available on this device" (normal VR/TV client restriction).
    private val BOT_ERROR_SIGNATURES = listOf(
        "confirm you're not a bot",
        "automated queries",
        "Error 2000",
        "403",
    )

    private val AGE_OR_CONTENT_CHECK_STATUSES = setOf(
        "AGE_CHECK_REQUIRED",
        "AGE_VERIFICATION_REQUIRED",
        "CONTENT_CHECK_REQUIRED",
    )

    /**
     * Call this when a playback error occurs.
     * Returns true if rotation might help (looks like bot detection).
     */
    fun notifyPlaybackFailure(isLoggedIn: Boolean, errorMessage: String? = null): Boolean {
        if (isLoggedIn) return false
        if (isGeoError(errorMessage)) return false

        failureCount.incrementAndGet()
        return true
    }

    /**
     * Call this when a track starts playing successfully.
     */
    fun notifyPlaybackSuccess() {
        failureCount.set(0)
    }

    /**
     * Rotates the guest session by obtaining a fresh visitorData token while preserving locale.
     */
    suspend fun rotateGuestSession() = rotationMutex.withLock {
        Timber.tag(TAG).i("Rotating guest session to bypass bot detection...")
        PlaybackLogManager.log(
            PlaybackLogLevel.BOT,
            "Rotating guest session",
            "Bypassing bot detection by refreshing visitorData (locale preserved)"
        )

        withContext(Dispatchers.IO) {
            // Snapshot locale so the new token is issued for the user's actual region.
            // Keep existing visitorData intact while refreshing so concurrent requests
            // never observe a null visitorData window mid-flight.
            val currentLocale = YouTube.locale
            val previousVisitorData = YouTube.visitorData

            YouTube.refreshVisitorData().onSuccess { newData ->
                Timber.tag(TAG).i("New visitorData obtained successfully for region ${currentLocale.gl}.")

                // Persist to DataStore
                CipherDeobfuscator.appContext?.dataStore?.edit { settings ->
                    settings[VisitorDataKey] = newData
                }
            }.onFailure { e ->
                Timber.tag(TAG).e(e, "Failed to refresh visitorData during rotation")
                // Restore locale context and previous visitorData if refresh failed
                YouTube.locale = currentLocale
                YouTube.visitorData = previousVisitorData
            }
        }

        failureCount.set(0)
    }

    private val DEFINITIVE_PERMANENT_SIGNATURES = listOf(
        "private video",
        "this video is private",
        "members-only",
        "join this channel",
    )

    private val PERMANENT_PLAYABILITY_SIGNATURES = listOf(
        "video unavailable",
    ) + DEFINITIVE_PERMANENT_SIGNATURES

    fun isDefinitivePermanentPlayabilityError(message: String?): Boolean {
        if (message == null) return false
        val lower = message.lowercase(java.util.Locale.ROOT)
        return DEFINITIVE_PERMANENT_SIGNATURES.any { lower.contains(it) }
    }

    fun isAgeOrContentCheckError(status: String?, message: String?): Boolean {
        if (status != null && status in AGE_OR_CONTENT_CHECK_STATUSES) return true
        if (message == null) return false
        val lower = message.lowercase(java.util.Locale.ROOT)
        return lower.contains("confirm your age") ||
            lower.contains("age-restricted") ||
            status == null && AGE_OR_CONTENT_CHECK_STATUSES.any { lower.contains(it.lowercase(java.util.Locale.ROOT)) }
    }

    fun isPermanentPlayabilityError(message: String?): Boolean {
        if (message == null) return false
        val lower = message.lowercase(java.util.Locale.ROOT)
        return PERMANENT_PLAYABILITY_SIGNATURES.any { lower.contains(it) }
    }

    /**
     * Explicit precedence for choosing the most actionable playability status/reason across
     * YouTube fallback clients:
     * 5: Geo-restricted or definitive permanent (private / members-only)
     * 4: Age/content check (including "Sign in to confirm your age")
     * 3: True bot detection (outranks noisy fallback "Video unavailable" so session rotation runs)
     * 2: Generic "Video unavailable" permanent fallback
     * 1: Any other status with a non-blank reason
     * 0: Any status with null/blank reason
     * -1: No status yet
     */
    fun playabilityPriority(status: String?, reason: String?): Int {
        if (status == null) return -1
        val lowerReason = reason?.lowercase(java.util.Locale.ROOT)
        return when {
            isGeoError(reason) || isDefinitivePermanentPlayabilityError(reason) -> 5
            status in AGE_OR_CONTENT_CHECK_STATUSES ||
                (lowerReason != null && lowerReason.contains("confirm your age")) -> 4
            isBotDetectionError(reason) -> 3
            isPermanentPlayabilityError(reason) -> 2
            !reason.isNullOrBlank() -> 1
            else -> 0
        }
    }

    /**
     * Returns true if message matches known geographic restriction patterns.
     */
    fun isGeoError(message: String?): Boolean {
        if (message == null) return false
        val lower = message.lowercase(java.util.Locale.ROOT)
        return GEO_ERROR_SIGNATURES.any { lower.contains(it.lowercase(java.util.Locale.ROOT)) }
    }

    /**
     * Returns true if message matches known bot-detection signatures.
     */
    fun isBotDetectionError(message: String?): Boolean {
        if (message == null) return false
        val lower = message.lowercase(java.util.Locale.ROOT)
        return BOT_ERROR_SIGNATURES.any { lower.contains(it.lowercase(java.util.Locale.ROOT)) }
    }

    /**
     * Returns true if error (or any cause in its chain) represents a network/timeout failure
     * rather than YouTube bot detection.
     */
    fun isNetworkOrTimeoutError(error: Throwable?): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 10) {
            if (current is java.net.SocketTimeoutException ||
                current is java.net.ConnectException ||
                current is java.net.UnknownHostException ||
                current is kotlinx.coroutines.TimeoutCancellationException
            ) {
                return true
            }
            if (current::class.java.simpleName.contains("Timeout", ignoreCase = true)) {
                return true
            }
            if (current is java.io.IOException) {
                val msg = current.message?.lowercase(java.util.Locale.ROOT).orEmpty()
                if (msg.contains("timeout") ||
                    msg.contains("timed out") ||
                    msg.contains("unable to resolve host") ||
                    msg.contains("failed to connect") ||
                    msg.contains("network is unreachable")
                ) {
                    return true
                }
            }
            current = current.cause
            depth++
        }
        return false
    }

    fun reset() {
        failureCount.set(0)
    }
}
