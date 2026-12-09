package com.music.innertube

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class InnerTubeRetryPolicyTest {

    @Test
    fun `withRetry fails fast on HttpRequestTimeoutException without retrying`() = runBlocking {
        val innerTube = InnerTube()
        var attempts = 0
        var thrown: Throwable? = null
        try {
            innerTube.withRetry(maxAttempts = 3, initialDelay = 1L) {
                attempts++
                throw HttpRequestTimeoutException("https://music.youtube.com/youtubei/v1/player", 15_000L)
            }
        } catch (t: Throwable) {
            thrown = t
        }
        assertEquals(1, attempts)
        assertTrue(thrown is HttpRequestTimeoutException)
    }

    @Test
    fun `withRetry fails fast on SocketTimeoutException and ConnectTimeoutException`() = runBlocking {
        val innerTube = InnerTube()
        var socketAttempts = 0
        try {
            innerTube.withRetry(maxAttempts = 3, initialDelay = 1L) {
                socketAttempts++
                throw SocketTimeoutException("Read timed out")
            }
        } catch (_: SocketTimeoutException) {
        }
        assertEquals(1, socketAttempts)

        var connectAttempts = 0
        try {
            innerTube.withRetry(maxAttempts = 3, initialDelay = 1L) {
                connectAttempts++
                throw ConnectTimeoutException("Connect timed out")
            }
        } catch (_: ConnectTimeoutException) {
        }
        assertEquals(1, connectAttempts)
    }

    @Test
    fun `withRetry retries transient non-timeout IOException up to maxAttempts`() = runBlocking {
        val innerTube = InnerTube()
        var attempts = 0
        val result = innerTube.withRetry(maxAttempts = 3, initialDelay = 1L) {
            attempts++
            if (attempts < 3) throw IOException("Connection reset by peer")
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(3, attempts)
    }
}
