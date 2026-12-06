package com.convx.music.utils

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers the decision YTPlayerUtils.playbackData's retry-and-rotate path relies
 * on: whether a playback failure is worth retrying at all. A geo-restricted
 * video fails identically on retry (guest session rotation or a signed-in
 * bare retry can't fix a region block), so both retry paths gate on this.
 */
class BotDetectionMitigatorTest {

    @Test
    fun `geo error signatures are detected`() {
        assertTrue(BotDetectionMitigator.isGeoError("This video is not available in your country"))
        assertTrue(BotDetectionMitigator.isGeoError("Content is geo-restricted"))
        assertTrue(BotDetectionMitigator.isGeoError("NOT_AVAILABLE_IN_THIS_COUNTRY"))
    }

    @Test
    fun `geo error detection is case-insensitive`() {
        assertTrue(BotDetectionMitigator.isGeoError("NOT AVAILABLE IN YOUR REGION"))
    }

    @Test
    fun `null or unrelated messages are not geo errors`() {
        assertFalse(BotDetectionMitigator.isGeoError(null))
        assertFalse(BotDetectionMitigator.isGeoError("Missing stream expire time"))
        assertFalse(BotDetectionMitigator.isGeoError("Bad stream player response"))
    }

    @Test
    fun `bot detection signatures are detected`() {
        assertTrue(BotDetectionMitigator.isBotDetectionError("Sign in to confirm you're not a bot"))
        assertTrue(BotDetectionMitigator.isBotDetectionError("Error 2000"))
    }

    @Test
    fun `notifyPlaybackFailure returns false for logged-in users`() {
        // Signed-in users never trigger guest-session rotation logic — there's
        // no guest session to rotate — but they DO still get the plain retry
        // added in this fix; that path doesn't call notifyPlaybackFailure at all.
        assertFalse(BotDetectionMitigator.notifyPlaybackFailure(isLoggedIn = true, errorMessage = "Bad stream player response"))
    }

    @Test
    fun `notifyPlaybackFailure returns false for a geo-restricted guest failure`() {
        assertFalse(BotDetectionMitigator.notifyPlaybackFailure(isLoggedIn = false, errorMessage = "geo-restricted"))
    }

    @Test
    fun `notifyPlaybackFailure returns true for a non-geo guest failure`() {
        assertTrue(BotDetectionMitigator.notifyPlaybackFailure(isLoggedIn = false, errorMessage = "Missing stream expire time"))
    }

    @Test
    fun `TimeoutCancellationException is classified as network or timeout error`() {
        val timeoutErr = runBlocking {
            try {
                withTimeout(1L) {
                    kotlinx.coroutines.delay(5_000L)
                }
                null
            } catch (t: Throwable) {
                t
            }
        }
        assertTrue(BotDetectionMitigator.isNetworkOrTimeoutError(timeoutErr))
        assertTrue(BotDetectionMitigator.isNetworkOrTimeoutError(RuntimeException("wrapped", timeoutErr)))
    }

    @Test
    fun `permanent playability errors are detected accurately`() {
        assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("Video unavailable"))
        assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("This video is private"))
        assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("Private video"))
        assertTrue(BotDetectionMitigator.isPermanentPlayabilityError("Join this channel to get access to members-only content"))

        assertFalse(BotDetectionMitigator.isPermanentPlayabilityError(null))
        assertFalse(BotDetectionMitigator.isPermanentPlayabilityError("Sign in to confirm you're not a bot"))
        assertFalse(BotDetectionMitigator.isPermanentPlayabilityError("HTTP 403 Forbidden"))
    }

    @Test
    fun `bot detection avoids age and device restriction false positives and respects playability priority`() {
        assertFalse(BotDetectionMitigator.isBotDetectionError("Sign in to confirm your age"))
        assertFalse(BotDetectionMitigator.isBotDetectionError("This content isn't available on this device"))

        val geoPrio = BotDetectionMitigator.playabilityPriority("UNPLAYABLE", "This video is not available in your country")
        val privatePrio = BotDetectionMitigator.playabilityPriority("LOGIN_REQUIRED", "This video is private")
        val agePrio = BotDetectionMitigator.playabilityPriority("LOGIN_REQUIRED", "Sign in to confirm your age")
        val botPrio = BotDetectionMitigator.playabilityPriority("LOGIN_REQUIRED", "Sign in to confirm you're not a bot")
        val unavailablePrio = BotDetectionMitigator.playabilityPriority("ERROR", "Video unavailable")
        val genericPrio = BotDetectionMitigator.playabilityPriority("UNPLAYABLE", "Something went wrong")

        assertTrue(geoPrio == privatePrio)
        assertTrue(geoPrio > agePrio)
        assertTrue(agePrio > botPrio)
        assertTrue(botPrio > unavailablePrio)
        assertTrue(unavailablePrio > genericPrio)

        assertTrue(BotDetectionMitigator.isAgeOrContentCheckError("AGE_CHECK_REQUIRED", "Login untuk mengonfirmasi usia Anda"))
        assertTrue(BotDetectionMitigator.isAgeOrContentCheckError("CONTENT_CHECK_REQUIRED", "Offensive content"))
        assertTrue(BotDetectionMitigator.isAgeOrContentCheckError(null, "Sign in to confirm your age"))
        assertFalse(BotDetectionMitigator.isAgeOrContentCheckError("LOGIN_REQUIRED", "Sign in to confirm you're not a bot"))
    }
}
