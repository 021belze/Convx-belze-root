package com.convx.music.utils.cipher

import android.content.Context
import android.net.Uri
import com.convx.music.utils.sabr.EjsNTransformSolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

object CipherDeobfuscator {
    private const val TAG = "vivimusic_CipherDeobfusc"
    private val webViewMutex = Mutex()

    lateinit var appContext: Context
        private set

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * Build the EJS AST solver before the first stream needs it, so the
     * player-JS download + WebView spin-up never sits on the first-play path.
     * Best-effort: any failure just means the lazy path takes over later.
     */
    suspend fun prewarm() {
        try {
            EjsNTransformSolver.prewarm()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Cipher solver prewarm failed: ${e.message}")
        }
    }

    suspend fun invalidate(clearOta: Boolean = false) {
        PlayerJsFetcher.invalidateCache()
        EjsNTransformSolver.invalidate(clearOta = clearOta)
        webViewMutex.withLock {
            closeWebView()
        }
    }

    private var cipherWebView: CipherWebView? = null
    private var currentPlayerHash: String? = null

    suspend fun deobfuscateStreamUrl(signatureCipher: String, videoId: String): String? {
        val ejsResult = com.convx.music.utils.sabr.EjsNTransformSolver.deobfuscateStreamUrl(signatureCipher, videoId)
        if (ejsResult != null) return ejsResult

        Timber.tag(TAG).w("EJS AST deobfuscation returned null for $videoId; trying legacy CipherWebView fallback")
        return webViewMutex.withLock {
            try {
                var timedOut = true
                val result = withTimeoutOrNull(8_000L) {
                    val out = deobfuscateInternal(signatureCipher, videoId, isRetry = false)
                    timedOut = false
                    out
                }
                if (result == null && timedOut) {
                    Timber.tag(TAG).w("Cipher deobfuscation timed out after 8000ms; closing WebView")
                    closeWebView()
                }
                result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Cipher deobfuscation failed, retrying with fresh JS: ${e.message}")
                // Invalidate cache and retry once with fresh player JS
                try {
                    var retryTimedOut = true
                    val retryResult = withTimeoutOrNull(8_000L) {
                        PlayerJsFetcher.invalidateCache()
                        closeWebView()
                        val out = deobfuscateInternal(signatureCipher, videoId, isRetry = true)
                        retryTimedOut = false
                        out
                    }
                    if (retryResult == null && retryTimedOut) {
                        Timber.tag(TAG).w("Cipher deobfuscation retry timed out after 8000ms; closing WebView")
                        closeWebView()
                    }
                    retryResult
                } catch (retryE: CancellationException) {
                    throw retryE
                } catch (retryE: Exception) {
                    Timber.tag(TAG).e(retryE, "Cipher deobfuscation retry also failed: ${retryE.message}")
                    null
                }
            }
        }
    }

    private suspend fun deobfuscateInternal(signatureCipher: String, videoId: String, isRetry: Boolean): String? {
        // Parse the signatureCipher query string
        val params = parseQueryParams(signatureCipher)
        val obfuscatedSig = params["s"]
        val sigParam = params["sp"] ?: "signature"
        val baseUrl = params["url"]

        if (obfuscatedSig == null || baseUrl == null) {
            Timber.tag(TAG).e("Could not parse signatureCipher params: s=${obfuscatedSig != null}, url=${baseUrl != null}")
            return null
        }

        Timber.tag(TAG).d("Deobfuscating cipher for $videoId: sig=${obfuscatedSig.take(20)}..., sp=$sigParam")

        val webView = getOrCreateWebView(forceRefresh = isRetry)
            ?: return null

        // Deobfuscate signature
        val deobfuscatedSig = webView.deobfuscateSignature(obfuscatedSig)

        // Build the URL with deobfuscated signature
        val separator = if ("?" in baseUrl) "&" else "?"
        val finalUrl = "$baseUrl${separator}${sigParam}=${Uri.encode(deobfuscatedSig)}"

        Timber.tag(TAG).d("Custom cipher deobfuscation succeeded for $videoId")
        return finalUrl
    }

    /**
     * Transform the 'n' parameter in a streaming URL to avoid throttling/403.
     * Uses the runtime-discovered n-function from the player JS WebView.
     * Returns the URL with the transformed 'n' value, or the original URL if transform fails.
     */
    suspend fun transformNParamInUrl(url: String): String {
        return webViewMutex.withLock {
            try {
                val transformed = withTimeoutOrNull(8_000L) {
                    transformNInternal(url)
                }
                if (transformed == null) {
                    Timber.tag(TAG).w("Cipher n-transform timed out after 8000ms; closing WebView")
                    closeWebView()
                    url
                } else {
                    transformed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "N-transform failed, returning original URL: ${e.message}")
                url
            }
        }
    }

    private suspend fun transformNInternal(url: String): String {
        // Extract the 'n' parameter value from the URL
        val nMatch = Regex("[?&]n=([^&]+)").find(url)
        if (nMatch == null) {
            Timber.tag(TAG).d("No 'n' parameter found in URL, skipping transform")
            return url
        }
        val nValue = Uri.decode(nMatch.groupValues[1])
        Timber.tag(TAG).d("N-param found: $nValue")

        val webView = getOrCreateWebView(forceRefresh = false, requireSigInfo = false) ?: return url

        if (!webView.nFunctionAvailable) {
            Timber.tag(TAG).e("N-transform function was not discovered at init time")
            return url
        }

        val transformedN = webView.transformN(nValue)
        Timber.tag(TAG).d("N-param transformed: $nValue -> $transformedN")

        // Replace n= parameter in URL
        return url.replaceFirst(
            Regex("([?&])n=[^&]+"),
            "$1n=${Uri.encode(transformedN)}"
        )
    }

    private suspend fun getOrCreateWebView(
        forceRefresh: Boolean,
        requireSigInfo: Boolean = true,
    ): CipherWebView? {
        val existing = cipherWebView
        if (!forceRefresh && existing != null) {
            if (requireSigInfo && !existing.sigFunctionAvailable) {
                return null
            }
            return existing
        }

        // Close existing WebView if any
        if (cipherWebView != null) {
            closeWebView()
        }

        // Fetch player JS
        val result = PlayerJsFetcher.getPlayerJs(forceRefresh = forceRefresh)
        if (result == null) {
            Timber.tag(TAG).e("Failed to get player JS")
            return null
        }
        val (playerJs, hash) = result

        // Extract signature function info
        val sigInfo = FunctionNameExtractor.extractSigFunctionInfo(playerJs)
        if (requireSigInfo && sigInfo == null) {
            Timber.tag(TAG).e("Could not extract signature function info from player JS")
            return null
        }

        // Extract n-transform function info (for throttle avoidance / 403 fix)
        val nFuncInfo = FunctionNameExtractor.extractNFunctionInfo(playerJs)
        if (nFuncInfo == null) {
            Timber.tag(TAG).e("Could not extract n-function info from player JS (will try brute-force)")
        }

        Timber.tag(TAG).d("Creating CipherWebView with sig=${sigInfo?.name}, constantArg=${sigInfo?.constantArg}, nFunc=${nFuncInfo?.name}[${nFuncInfo?.arrayIndex}]")

        // Create WebView — n-function is exported to window if found, with brute-force fallback
        val webView = CipherWebView.create(
            context = appContext,
            playerJs = playerJs,
            sigInfo = sigInfo,
            nFuncInfo = nFuncInfo,
        )

        cipherWebView = webView
        currentPlayerHash = hash
        return webView
    }

    private suspend fun closeWebView() {
        val existing = cipherWebView
        cipherWebView = null
        currentPlayerHash = null
        if (existing != null) {
            withContext(NonCancellable + Dispatchers.Main) {
                existing.close()
            }
        }
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        for (pair in query.split("&")) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = Uri.decode(pair.substring(0, idx))
                val value = Uri.decode(pair.substring(idx + 1))
                result[key] = value
            }
        }
        return result
    }
}
