package com.convx.music.utils.potoken

import android.webkit.CookieManager
import com.convx.music.utils.cipher.CipherDeobfuscator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

class PoTokenGenerator {
    private val TAG = "PoTokenGenerator"

    private val webViewSupported by lazy { runCatching { CookieManager.getInstance() }.isSuccess }
    @Volatile
    private var webViewBadImpl = false // whether the system has a bad WebView implementation

    private val webPoTokenGenLock = Mutex()
    @Volatile
    private var webPoTokenSessionId: String? = null
    @Volatile
    private var webPoTokenStreamingPot: String? = null
    @Volatile
    private var webPoTokenGenerator: PoTokenWebView? = null

    suspend fun getWebClientPoToken(videoId: String, sessionId: String): PoTokenResult? {
        Timber.tag(TAG).d("getWebClientPoToken called: videoId=$videoId, sessionId=$sessionId")
        Timber.tag(TAG).d("WebView state: supported=$webViewSupported, badImpl=$webViewBadImpl")
        if (!webViewSupported || webViewBadImpl) {
            Timber.tag(TAG).d("WebView not available: supported=$webViewSupported, badImpl=$webViewBadImpl")
            return null
        }

        return try {
            withTimeoutOrNull(25_000L) {
                getWebClientPoTokenLocked(videoId, sessionId)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "poToken generation exception: ${e.javaClass.simpleName}: ${e.message}")
            when (e) {
                is BadWebViewException -> {
                    Timber.tag(TAG).e(e, "Could not obtain poToken because WebView is broken")
                    webViewBadImpl = true
                    null
                }
                else -> throw e // includes PoTokenException
            }
        }
    }

    suspend fun invalidate() {
        webPoTokenGenLock.withLock {
            webViewBadImpl = false
            closeAndClearLocked()
        }
    }

    private suspend fun closeAndClearLocked() {
        val existing = webPoTokenGenerator
        webPoTokenGenerator = null
        webPoTokenSessionId = null
        webPoTokenStreamingPot = null
        if (existing != null) {
            withContext(NonCancellable + Dispatchers.Main) {
                runCatching { existing.close() }
            }
        }
    }

    private suspend fun createAndGenerateLocked(videoId: String, sessionId: String): PoTokenResult? {
        Timber.tag(TAG).d("Creating new PoTokenWebView")
        closeAndClearLocked()

        // Full 15s budget for cold WebView creation + initial streaming & player PoTokens.
        // Never publish `created` until both tokens succeed so a wedged WebView is never reused.
        val coldResult = withTimeoutOrNull(15_000L) {
            val created = PoTokenWebView.getNewPoTokenGenerator(CipherDeobfuscator.appContext)
            try {
                val generatedStreamingPot = created.generatePoToken(sessionId)
                val playerPot = created.generatePoToken(videoId)
                Triple(created, generatedStreamingPot, playerPot)
            } catch (t: Throwable) {
                withContext(NonCancellable + Dispatchers.Main) {
                    runCatching { created.close() }
                }
                throw t
            }
        }
        if (coldResult == null) {
            Timber.tag(TAG).w("Cold PoTokenWebView initialization timed out after 15000ms")
            return null
        }
        val (created, generatedStreamingPot, playerPot) = coldResult
        webPoTokenSessionId = sessionId
        webPoTokenStreamingPot = generatedStreamingPot
        webPoTokenGenerator = created
        Timber.tag(TAG).d("poToken generated (cold): player=${playerPot.take(20)}..., streaming=${generatedStreamingPot.take(20)}...")
        return PoTokenResult(playerPot, generatedStreamingPot)
    }

    private suspend fun getWebClientPoTokenLocked(videoId: String, sessionId: String): PoTokenResult? {
        Timber.tag(TAG).d("Web poToken requested: videoId=$videoId, sessionId=$sessionId")

        return webPoTokenGenLock.withLock {
            val shouldRecreate =
                webPoTokenGenerator == null ||
                    webPoTokenGenerator!!.isClosed ||
                    webPoTokenGenerator!!.isExpired ||
                    webPoTokenSessionId != sessionId ||
                    webPoTokenStreamingPot == null

            if (shouldRecreate) {
                return@withLock createAndGenerateLocked(videoId, sessionId)
            }

            val activeGenerator = webPoTokenGenerator!!
            val streamingPot = webPoTokenStreamingPot!!
            val playerPot = try {
                withTimeoutOrNull(8_000L) {
                    activeGenerator.generatePoToken(videoId)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (throwable: Throwable) {
                // Retry in-lock so queued callers never inherit the broken WebView and never
                // clobber a concurrently recreated healthy generator.
                Timber.tag(TAG).e(throwable, "Failed to obtain poToken on warm WebView, retrying with fresh WebView")
                return@withLock createAndGenerateLocked(videoId, sessionId)
            }

            if (playerPot == null) {
                // Warm WebView wedged: invalidate right here while holding the lock so no queued
                // waiter reuses it and no concurrently recreated WebView can ever be clobbered.
                Timber.tag(TAG).w("Warm PoTokenWebView timed out after 8000ms; closing generator")
                closeAndClearLocked()
                return@withLock null
            }

            Timber.tag(TAG).d("poToken generated successfully: player=${playerPot.take(20)}..., streaming=${streamingPot.take(20)}...")
            PoTokenResult(playerPot, streamingPot)
        }
    }
}
