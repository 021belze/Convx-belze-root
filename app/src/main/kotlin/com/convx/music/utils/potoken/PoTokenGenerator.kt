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

        val currentGen = webPoTokenGenerator
        val coldInit = currentGen == null ||
            currentGen.isClosed ||
            webPoTokenSessionId != sessionId ||
            webPoTokenStreamingPot == null ||
            runCatching { currentGen.isExpired }.getOrDefault(true)
        val timeoutMs = if (coldInit) 15_000L else 8_000L
        return try {
            val result = withTimeoutOrNull(timeoutMs) {
                getWebClientPoToken(videoId, sessionId, forceRecreate = false)
            }
            if (result == null && !coldInit) {
                Timber.tag(TAG).w("Warm PoTokenWebView timed out after ${timeoutMs}ms; invalidating generator")
                invalidate()
            }
            result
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
            val existing = webPoTokenGenerator
            webPoTokenGenerator = null
            webPoTokenSessionId = null
            webPoTokenStreamingPot = null
            if (existing != null) {
                withContext(NonCancellable + Dispatchers.Main) {
                    existing.close()
                }
            }
        }
    }

    /**
     * @param forceRecreate whether to force the recreation of [webPoTokenGenerator], to be used in
     * case the current [webPoTokenGenerator] threw an error last time
     * [PoTokenWebView.generatePoToken] was called
     */
    private suspend fun getWebClientPoToken(videoId: String, sessionId: String, forceRecreate: Boolean): PoTokenResult {
        Timber.tag(TAG).d("Web poToken requested: videoId=$videoId, sessionId=$sessionId")

        var shouldRetryWithRecreate = false
        try {
            return webPoTokenGenLock.withLock {
                val shouldRecreate =
                    forceRecreate ||
                        webPoTokenGenerator == null ||
                        webPoTokenGenerator!!.isClosed ||
                        webPoTokenGenerator!!.isExpired ||
                        webPoTokenSessionId != sessionId ||
                        webPoTokenStreamingPot == null

                if (shouldRecreate) {
                    Timber.tag(TAG).d("Creating new PoTokenWebView (forceRecreate=$forceRecreate)")
                    webPoTokenSessionId = sessionId

                    val existing = webPoTokenGenerator
                    webPoTokenGenerator = null
                    webPoTokenStreamingPot = null
                    if (existing != null) {
                        withContext(NonCancellable + Dispatchers.Main) {
                            existing.close()
                        }
                    }

                    // Create and warm a new PoTokenWebView before publishing it to shared fields;
                    // if generatePoToken(sessionId) times out or throws, close it cleanly so the
                    // generator is never left non-null with a null streamingPoToken.
                    val created = PoTokenWebView.getNewPoTokenGenerator(CipherDeobfuscator.appContext)
                    val generatedStreamingPot = try {
                        created.generatePoToken(sessionId)
                    } catch (t: Throwable) {
                        withContext(NonCancellable + Dispatchers.Main) {
                            runCatching { created.close() }
                        }
                        throw t
                    }
                    webPoTokenGenerator = created
                    webPoTokenStreamingPot = generatedStreamingPot
                    Timber.tag(TAG).d("Streaming poToken generated for sessionId=${sessionId.take(20)}...")
                }

                val activeGenerator = webPoTokenGenerator!!
                val streamingPot = webPoTokenStreamingPot!!
                val playerPot = try {
                    activeGenerator.generatePoToken(videoId)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (throwable: Throwable) {
                    if (shouldRecreate) {
                        throw throwable
                    }
                    Timber.tag(TAG).e(throwable, "Failed to obtain poToken, retrying with fresh WebView")
                    shouldRetryWithRecreate = true
                    throw throwable
                }

                Timber.tag(TAG).d("poToken generated successfully: player=${playerPot.take(20)}..., streaming=${streamingPot.take(20)}...")
                PoTokenResult(playerPot, streamingPot)
            }
        } catch (t: Throwable) {
            if (shouldRetryWithRecreate && !forceRecreate) {
                return getWebClientPoToken(videoId = videoId, sessionId = sessionId, forceRecreate = true)
            }
            throw t
        }
    }
}
