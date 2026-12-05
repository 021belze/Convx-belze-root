package com.convx.music.utils.potoken

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.collection.ArrayMap
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import com.convx.music.BuildConfig
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import timber.log.Timber
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class PoTokenWebView private constructor(
    context: Context,
    // to be used exactly once only during initialization!
    private val continuation: CancellableContinuation<PoTokenWebView>,
) {
    private val initResumed = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    val isClosed: Boolean get() = closed.get()
    private val webView = WebView(context)
    private val scope = MainScope()
    private val continuationsLock = Any()
    private val poTokenContinuations = HashMap<String, MutableList<Continuation<String>>>()
    private val exceptionHandler = CoroutineExceptionHandler { _, t ->
        onInitializationErrorCloseAndCancel(t)
    }
    private lateinit var expirationInstant: Instant

    //region Initialization
    init {
        val webViewSettings = webView.settings
        //noinspection SetJavaScriptEnabled we want to use JavaScript!
        webViewSettings.javaScriptEnabled = true
        webViewSettings.userAgentString = USER_AGENT
        webViewSettings.blockNetworkLoads = true // the WebView does not need internet access

        // so that we can run async functions and get back the result
        webView.addJavascriptInterface(this, JS_INTERFACE)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                val msg = m.message()
                // Log all console messages for debugging
                when (m.messageLevel()) {
                    ConsoleMessage.MessageLevel.ERROR -> Timber.tag(TAG).e("JS: $msg")
                    ConsoleMessage.MessageLevel.WARNING -> Timber.tag(TAG).w("JS: $msg")
                    else -> Timber.tag(TAG).d("JS: $msg")
                }

                if (msg.contains("Uncaught")) {
                    val fmt = "\"$msg\", source: ${m.sourceId()} (${m.lineNumber()})"
                    val exception = PoTokenException("WebView JS error: $fmt")
                    Timber.tag(TAG).e("JS runtime error during PoToken generation: $fmt")

                    popAllPoTokenContinuations().forEach { cont ->
                        runCatching { cont.resumeWithException(exception) }
                    }
                    onInitializationErrorCloseAndCancel(exception)
                }
                return super.onConsoleMessage(m)
            }
        }
    }

    /**
     * Must be called right after instantiating [PoTokenWebView] to perform the actual
     * initialization. This will asynchronously go through all the steps needed to load BotGuard,
     * run it, and obtain an `integrityToken`.
     */
    private fun loadHtmlAndObtainBotguard() {
        Timber.tag(TAG).d("loadHtmlAndObtainBotguard() called")

        scope.launch(exceptionHandler) {
            val html = withContext(Dispatchers.IO) {
                webView.context.assets.open("po_token.html").bufferedReader().use { it.readText() }
            }

            // calls downloadAndRunBotguard() when the page has finished loading
            val data = html.replaceFirst("</script>", "\n$JS_INTERFACE.downloadAndRunBotguard()</script>")
            webView.loadDataWithBaseURL("https://www.youtube.com", data, "text/html", "utf-8", null)
        }
    }

    /**
     * Called during initialization by the JavaScript snippet appended to the HTML page content in
     * [loadHtmlAndObtainBotguard] after the WebView content has been loaded.
     */
    @JavascriptInterface
    fun downloadAndRunBotguard() {
        Timber.tag(TAG).d("downloadAndRunBotguard() called")

        makeBotguardServiceRequest(
            "https://www.youtube.com/api/jnn/v1/Create",
            "[ \"$REQUEST_KEY\" ]",
        ) { responseBody ->
            val parsedChallengeData = parseChallengeData(responseBody)
            webView.evaluateJavascript(
                """try {
                    data = $parsedChallengeData
                    runBotGuard(data).then(function (result) {
                        this.webPoSignalOutput = result.webPoSignalOutput
                        $JS_INTERFACE.onRunBotguardResult(result.botguardResponse)
                    }, function (error) {
                        $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                    })
                } catch (error) {
                    $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                }""",
                null
            )
        }
    }

    /**
     * Called during initialization by the JavaScript snippets from either
     * [downloadAndRunBotguard] or [onRunBotguardResult].
     */
    @JavascriptInterface
    fun onJsInitializationError(error: String) {
        if (BuildConfig.DEBUG) {
            Timber.tag(TAG).e("Initialization error from JavaScript: $error")
        }
        onInitializationErrorCloseAndCancel(buildExceptionForJsError(error))
    }

    /**
     * Called during initialization by the JavaScript snippet from [downloadAndRunBotguard] after
     * obtaining the BotGuard execution output [botguardResponse].
     */
    @JavascriptInterface
    fun onRunBotguardResult(botguardResponse: String) {
        Timber.tag(TAG).d("botguardResponse: $botguardResponse")
        makeBotguardServiceRequest(
            "https://www.youtube.com/api/jnn/v1/GenerateIT",
            "[ \"$REQUEST_KEY\", \"$botguardResponse\" ]",
        ) { responseBody ->
            Timber.tag(TAG).d("GenerateIT response: $responseBody")
            try {
                val (integrityToken, expirationTimeInSeconds) = parseIntegrityTokenData(responseBody)
                Timber.tag(TAG).d("Parsed integrityToken (${integrityToken.take(50)}...), expires in $expirationTimeInSeconds sec")

                // leave 10 minutes of margin just to be sure
                expirationInstant = Instant.now().plusSeconds(expirationTimeInSeconds).minus(10, ChronoUnit.MINUTES)

                // Store integrityToken and create the minter callback ONCE
                // NOTE: createPoTokenMinter is now async, so we use .then()
                Timber.tag(TAG).d("Evaluating createPoTokenMinter JavaScript...")
                webView.evaluateJavascript(
                    """try {
                        console.log('[JS] Setting integrityToken and calling createPoTokenMinter...');
                        this.integrityToken = $integrityToken
                        console.log('[JS] integrityToken set, now calling createPoTokenMinter...');
                        createPoTokenMinter(webPoSignalOutput, integrityToken).then(function() {
                            console.log('[JS] createPoTokenMinter .then() resolved!');
                            $JS_INTERFACE.onMinterCreated()
                        }).catch(function(error) {
                            console.log('[JS] createPoTokenMinter .catch() error: ' + error);
                            $JS_INTERFACE.onJsInitializationError(error + "\n" + (error.stack || ''))
                        })
                    } catch (error) {
                        console.log('[JS] createPoTokenMinter SYNC error: ' + error);
                        $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                    }""",
                    null
                )
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to parse integrity token data: ${e.message}")
                onInitializationErrorCloseAndCancel(PoTokenException("parseIntegrityTokenData failed: ${e.message}"))
            }
        }
    }
    /**
     * Called during initialization after the poToken minter has been created successfully.
     */
    @JavascriptInterface
    fun onMinterCreated() {
        Timber.tag(TAG).d("poToken minter created successfully, initialization complete")
        if (initResumed.compareAndSet(false, true)) {
            continuation.resume(this) { _, wv, _ ->
                Handler(Looper.getMainLooper()).post { wv.close() }
            }
        }
    }
    //endregion

    //region Obtaining poTokens
    suspend fun generatePoToken(identifier: String): String {
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                if (isClosed) {
                    cont.resumeWithException(PoTokenException("PoTokenWebView closed"))
                    return@suspendCancellableCoroutine
                }
                Timber.tag(TAG).d("generatePoToken() called with identifier $identifier")
                val shouldEvaluateJs = addPoTokenEmitter(identifier, cont)
                cont.invokeOnCancellation {
                    removePoTokenContinuation(identifier, cont)
                }
                if (!shouldEvaluateJs) return@suspendCancellableCoroutine
                val escapedId = JSONObject.quote(identifier)
                // NOTE: obtainPoToken is now async, so we use .then()
                webView.evaluateJavascript(
                    """try {
                        const identifier = $escapedId;
                        const u8Identifier = ${stringToU8(identifier)};
                        obtainPoToken(u8Identifier).then(function(poTokenU8) {
                            const poTokenU8String = poTokenU8.join(",");
                            $JS_INTERFACE.onObtainPoTokenResult(identifier, poTokenU8String);
                        }).catch(function(error) {
                            $JS_INTERFACE.onObtainPoTokenError(identifier, error + "\n" + (error.stack || ''));
                        });
                    } catch (error) {
                        $JS_INTERFACE.onObtainPoTokenError($escapedId, error + "\n" + (error.stack || ''));
                    }""",
                    null
                )
            }
        }
    }

    /**
     * Called by the JavaScript snippet from [generatePoToken] when an error occurs in calling the
     * JavaScript `obtainPoToken()` function.
     */
    @JavascriptInterface
    fun onObtainPoTokenError(identifier: String, error: String) {
        if (BuildConfig.DEBUG) {
            Timber.tag(TAG).e("obtainPoToken error from JavaScript: $error")
        }
        val exception = buildExceptionForJsError(error)
        popPoTokenContinuations(identifier).forEach { cont ->
            runCatching { cont.resumeWithException(exception) }
        }
    }

    /**
     * Called by the JavaScript snippet from [generatePoToken] with the original identifier and the
     * result of the JavaScript `obtainPoToken()` function.
     */
    @JavascriptInterface
    fun onObtainPoTokenResult(identifier: String, poTokenU8: String) {
        Timber.tag(TAG).d("Generated poToken (before decoding): identifier=$identifier poTokenU8=$poTokenU8")
        val poToken = try {
            u8ToBase64(poTokenU8)
        } catch (t: Throwable) {
            popPoTokenContinuations(identifier).forEach { cont ->
                runCatching { cont.resumeWithException(t) }
            }
            return
        }

        Timber.tag(TAG).d("Generated poToken: identifier=$identifier poToken=$poToken")
        popPoTokenContinuations(identifier).forEach { cont ->
            runCatching { cont.resume(poToken) }
        }
    }

    val isExpired: Boolean
        get() = Instant.now().isAfter(expirationInstant)
    //endregion

    //region Handling multiple emitters
    /** Registers [continuation] for [identifier]; returns true if this is the first waiter (caller should run JS). */
    private fun addPoTokenEmitter(identifier: String, continuation: Continuation<String>): Boolean =
        synchronized(continuationsLock) {
            val list = poTokenContinuations.getOrPut(identifier) { mutableListOf() }
            val first = list.isEmpty()
            list.add(continuation)
            first
        }

    private fun removePoTokenContinuation(identifier: String, continuation: Continuation<String>) {
        synchronized(continuationsLock) {
            val list = poTokenContinuations[identifier] ?: return
            list.remove(continuation)
            if (list.isEmpty()) poTokenContinuations.remove(identifier)
        }
    }

    private fun popPoTokenContinuations(identifier: String): List<Continuation<String>> =
        synchronized(continuationsLock) {
            poTokenContinuations.remove(identifier)?.toList().orEmpty()
        }

    private fun popAllPoTokenContinuations(): List<Continuation<String>> =
        synchronized(continuationsLock) {
            val result = poTokenContinuations.values.flatten()
            poTokenContinuations.clear()
            result
        }
    //endregion

    //region Utils
    private fun makeBotguardServiceRequest(
        url: String,
        data: String,
        handleResponseBody: (String) -> Unit,
    ) {
        scope.launch(exceptionHandler) {
            val requestBuilder = okhttp3.Request.Builder()
                .post(data.toRequestBody())
                .headers(mapOf(
                    "User-Agent" to USER_AGENT,
                    "Accept" to "application/json",
                    "Content-Type" to "application/json+protobuf",
                    "x-goog-api-key" to GOOGLE_API_KEY,
                    "x-user-agent" to "grpc-web-javascript/0.1",
                ).toHeaders())
                .url(url)
            val call = httpClient.newCall(requestBuilder.build())
            val response = suspendCancellableCoroutine<Response> { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response) { _, res, _ -> runCatching { res.close() } }
                        } else {
                            response.close()
                        }
                    }
                })
            }
            response.use { res ->
                val httpCode = res.code
                if (httpCode != 200) {
                    onInitializationErrorCloseAndCancel(PoTokenException("Invalid response code: $httpCode"))
                } else {
                    val body = withContext(Dispatchers.IO) {
                        res.body!!.string()
                    }
                    handleResponseBody(body)
                }
            }
        }
    }

    private fun onInitializationErrorCloseAndCancel(error: Throwable) {
        if (initResumed.compareAndSet(false, true) && continuation.isActive) {
            continuation.resumeWithException(error)
        }
        scope.launch(Dispatchers.Main.immediate) {
            close()
        }
    }

    @MainThread
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        scope.cancel()
        val closeError = PoTokenException("PoTokenWebView closed")
        popAllPoTokenContinuations().forEach { cont ->
            runCatching { cont.resumeWithException(closeError) }
        }

        runCatching {
            webView.stopLoading()
            webView.removeJavascriptInterface(JS_INTERFACE)
            webView.clearHistory()

            webView.loadUrl("about:blank")

            webView.onPause()
            webView.removeAllViews()
            webView.destroy()
        }
    }
    //endregion

    companion object {
        private const val TAG = "PoTokenWebView"
        private const val GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
        private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
        private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val JS_INTERFACE = "PoTokenWebView"

        private val httpClient = OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val addresses = Dns.SYSTEM.lookup(hostname)
                    return when (YouTube.ipVersion) {
                        IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                        IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                        IpVersion.AUTO -> addresses
                    }
                }
            })
            .proxySelector(object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> = listOf(YouTube.proxy ?: Proxy.NO_PROXY)
                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {}
            })
            .proxyAuthenticator { _, response ->
                val proxyAuth = YouTube.proxyAuth ?: return@proxyAuthenticator null
                if (response.request.header("Proxy-Authorization") != null) return@proxyAuthenticator null
                response.request.newBuilder()
                    .header("Proxy-Authorization", proxyAuth)
                    .build()
            }
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        fun evictConnectionPool() {
            runCatching { httpClient.connectionPool.evictAll() }
        }

        suspend fun getNewPoTokenGenerator(context: Context): PoTokenWebView {
            return withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val potWv = try {
                        PoTokenWebView(context, cont)
                    } catch (t: Throwable) {
                        if (cont.isActive) {
                            cont.resumeWithException(BadWebViewException(t.message ?: "Failed to initialize WebView"))
                        }
                        return@suspendCancellableCoroutine
                    }
                    cont.invokeOnCancellation {
                        potWv.initResumed.set(true)
                        Handler(Looper.getMainLooper()).post { potWv.close() }
                    }
                    potWv.loadHtmlAndObtainBotguard()
                }
            }
        }
    }
}
