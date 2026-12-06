package com.convx.music.utils.sabr

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.convx.music.utils.cipher.CipherDeobfuscator
import com.convx.music.utils.cipher.PlayerJsFetcher
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Standalone EJS-based solver for SABR n-parameter transforms and AST-based signatureCipher
 * deobfuscation. Uses meriyah + astring + yt.solver.core.js in a headless WebView.
 */
object EjsNTransformSolver {
    private const val TAG = "vivimusic_EjsNSolver"
    private const val SOLVER_TIMEOUT_MS = 15_000L
    private const val OTA_COOLDOWN_MS = 6 * 60 * 60 * 1000L
    private const val OTA_DIR_NAME = "solver_ota"
    private const val EJS_RELEASES_API = "https://api.github.com/repos/yt-dlp/ejs/releases/latest"
    private val SOLVER_FILES = listOf("yt.solver.lib.min.js", "yt.solver.core.min.js")

    private val solverMutex = Mutex()
    private var solverWebView: SolverWebView? = null
    private var currentPlayerHash: String? = null
    private var lastOtaAttemptHash: String? = null
    private var lastOtaAttemptAtMs: Long = 0L

    private val otaHttpClientLazy = lazy {
        OkHttpClient.Builder()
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
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val otaHttpClient: OkHttpClient
        get() = otaHttpClientLazy.value

    fun evictConnectionPool() {
        if (otaHttpClientLazy.isInitialized()) {
            runCatching { otaHttpClientLazy.value.connectionPool.evictAll() }
        }
    }

    private suspend fun awaitResponse(call: Call): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (!cont.isActive) {
                    runCatching { response.close() }
                    return
                }
                cont.resume(response) { _, res, _ -> runCatching { res.close() } }
            }
        })
    }

    internal fun sanitizeCoreScript(script: String): String {
        var sanitized = script.replace(
            Regex("""globalThis\.location\s*=\s*new URL\([^)]*\);?"""),
            """if (typeof globalThis.location === "undefined") { globalThis.location = new URL("https://www.youtube.com/watch?v=yt-dlp-wins"); }"""
        )
        sanitized = sanitized.replace(
            Regex("""globalThis\.window\.location\s*=\s*globalThis\.location;?"""),
            """if (globalThis.window && globalThis.window !== globalThis) { globalThis.window.location = globalThis.location; }"""
        )
        return sanitized
    }

    suspend fun prewarm() {
        solverMutex.withLock {
            try {
                withTimeoutOrNull(SOLVER_TIMEOUT_MS) {
                    getOrCreateSolver()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "EJS solver prewarm failed: ${e.message}")
            }
        }
    }

    /**
     * Transform the 'n' parameter in a streaming URL.
     * Returns the URL with the transformed 'n' value, or the original URL if transform fails.
     */
    suspend fun transformNParamInUrl(url: String): String {
        val nMatch = Regex("[?&]n=([^&]+)").find(url)
        if (nMatch == null) {
            Timber.tag(TAG).d("No 'n' parameter in SABR URL")
            return url
        }
        val nValue = Uri.decode(nMatch.groupValues[1])
        Timber.tag(TAG).d("SABR n-param: $nValue")

        return solverMutex.withLock {
            try {
                val transformedUrl = withTimeoutOrNull(SOLVER_TIMEOUT_MS) {
                    val solver = getOrCreateSolver() ?: return@withTimeoutOrNull url
                    if (!solver.nFunctionAvailable) {
                        Timber.tag(TAG).e("EJS n-solver not available")
                        return@withTimeoutOrNull url
                    }
                    val transformed = solver.transformN(nValue)
                    Timber.tag(TAG).d("SABR n-param transformed: $nValue -> $transformed")
                    url.replaceFirst(
                        Regex("([?&])n=[^&]+"),
                        "$1n=${Uri.encode(transformed)}"
                    )
                }
                if (transformedUrl == null) {
                    Timber.tag(TAG).w("EJS n-transform timed out after ${SOLVER_TIMEOUT_MS}ms; closing solver")
                    closeCurrentSolverLocked()
                    url
                } else {
                    transformedUrl
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "SABR n-transform failed: ${e.message}")
                if (e.message?.contains("no solutions", ignoreCase = true) == true) {
                    closeCurrentSolverLocked()
                }
                url
            }
        }
    }

    /**
     * Primary AST-based signatureCipher deobfuscation via EJS solver.
     * Returns the full signed stream URL or null if extraction/decryption failed.
     */
    suspend fun deobfuscateStreamUrl(signatureCipher: String, videoId: String): String? {
        val params = parseQueryParams(signatureCipher)
        val obfuscatedSig = params["s"]
        val sigParam = params["sp"] ?: "signature"
        val baseUrl = params["url"]

        if (obfuscatedSig == null || baseUrl == null) {
            Timber.tag(TAG).e("Could not parse signatureCipher params for EJS solver ($videoId)")
            return null
        }

        return solverMutex.withLock {
            try {
                var timedOut = true
                val deobfuscatedUrl = withTimeoutOrNull(SOLVER_TIMEOUT_MS) {
                    val solver = getOrCreateSolver() ?: run {
                        timedOut = false
                        return@withTimeoutOrNull null
                    }
                    if (!solver.sigFunctionAvailable) {
                        Timber.tag(TAG).e("EJS sig-solver not available for $videoId")
                        timedOut = false
                        return@withTimeoutOrNull null
                    }
                    val deobfuscatedSig = solver.deobfuscateSignature(obfuscatedSig)
                    timedOut = false
                    val separator = if ("?" in baseUrl) "&" else "?"
                    val finalUrl = "$baseUrl${separator}${sigParam}=${Uri.encode(deobfuscatedSig)}"
                    Timber.tag(TAG).d("EJS AST signatureCipher deobfuscation succeeded for $videoId")
                    finalUrl
                }
                if (deobfuscatedUrl == null && timedOut) {
                    Timber.tag(TAG).w("EJS sig-deobfuscation timed out after ${SOLVER_TIMEOUT_MS}ms; closing solver")
                    closeCurrentSolverLocked()
                }
                deobfuscatedUrl
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "EJS sig-deobfuscation failed for $videoId: ${e.message}")
                if (e.message?.contains("no solutions", ignoreCase = true) == true) {
                    closeCurrentSolverLocked()
                }
                null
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

    private suspend fun closeCurrentSolverLocked() {
        val existing = solverWebView
        solverWebView = null
        currentPlayerHash = null
        if (existing != null) {
            withContext(NonCancellable + Dispatchers.Main) {
                existing.close()
            }
        }
    }

    private suspend fun getOrCreateSolver(): SolverWebView? {
        val result = PlayerJsFetcher.getPlayerJs(forceRefresh = false)
        if (result == null) {
            Timber.tag(TAG).e("Failed to get player JS for EJS solver")
            return solverWebView
        }
        val (playerJs, hash) = result
        solverWebView?.let { existing ->
            if (currentPlayerHash == hash) {
                return existing
            }
            Timber.tag(TAG).d("Player JS hash changed ($currentPlayerHash -> $hash); recreating EJS solver")
            closeCurrentSolverLocked()
        }

        val context = CipherDeobfuscator.appContext
        Timber.tag(TAG).d("Creating EJS solver (player hash=$hash, ${playerJs.length} chars)")

        val created = tryCreateSolver(context, playerJs, preferOta = true)
        if (created != null) {
            solverWebView = created
            currentPlayerHash = hash
            return created
        }

        // Fallback 1: If OTA files were present and broke init, clear OTA and retry bundled assets.
        if (hasValidOtaFiles(context)) {
            Timber.tag(TAG).w("EJS solver failed with OTA files; clearing OTA and retrying bundled assets")
            clearOtaFiles(context)
            val bundledFallback = tryCreateSolver(context, playerJs, preferOta = false)
            if (bundledFallback != null) {
                solverWebView = bundledFallback
                currentPlayerHash = hash
                return bundledFallback
            }
        }

        // Fallback 2: Local solver failed on new player.js; attempt lightweight verified OTA update.
        val otaDownloaded = tryDownloadOtaUpdate(context, hash)
        if (otaDownloaded) {
            val otaRetry = tryCreateSolver(context, playerJs, preferOta = true)
            if (otaRetry != null) {
                solverWebView = otaRetry
                currentPlayerHash = hash
                return otaRetry
            }
            clearOtaFiles(context)
        }
        return null
    }

    private suspend fun tryCreateSolver(
        context: Context,
        playerJs: String,
        preferOta: Boolean,
    ): SolverWebView? {
        return try {
            val sv = SolverWebView.create(context, playerJs, preferOta)
            if (!sv.nFunctionAvailable && !sv.sigFunctionAvailable) {
                Timber.tag(TAG).e("EJS solver initialized with neither n nor sig function; discarding instance")
                withContext(NonCancellable + Dispatchers.Main) {
                    sv.close()
                }
                return null
            }
            sv
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to create EJS solver: ${e.message}")
            null
        }
    }

    private fun getOtaDir(context: Context): File = File(context.filesDir, OTA_DIR_NAME)

    private fun hasValidOtaFiles(context: Context): Boolean {
        val dir = getOtaDir(context)
        return SOLVER_FILES.all { name ->
            val file = File(dir, name)
            file.exists() && file.length() > 1_024L
        }
    }

    private suspend fun clearOtaFiles(context: Context) = withContext(NonCancellable + Dispatchers.IO) {
        runCatching {
            val dir = getOtaDir(context)
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private suspend fun tryDownloadOtaUpdate(context: Context, failedPlayerHash: String): Boolean {
        val now = System.currentTimeMillis()
        if (lastOtaAttemptHash == failedPlayerHash && now - lastOtaAttemptAtMs < OTA_COOLDOWN_MS) {
            Timber.tag(TAG).d("Skipping EJS OTA download; cooldown active for hash=$failedPlayerHash")
            return false
        }
        lastOtaAttemptHash = failedPlayerHash
        lastOtaAttemptAtMs = now

        return withContext(Dispatchers.IO) {
            try {
                val releaseReq = Request.Builder()
                    .url(EJS_RELEASES_API)
                    .header("User-Agent", "Convx-Music")
                    .header("Accept", "application/vnd.github+json")
                    .build()

                val releaseJson = awaitResponse(otaHttpClient.newCall(releaseReq)).use { resp ->
                    if (!resp.isSuccessful) {
                        Timber.tag(TAG).w("EJS OTA check HTTP ${resp.code}")
                        return@withContext false
                    }
                    resp.body?.string() ?: return@withContext false
                }

                val root = JSONObject(releaseJson)
                val tag = root.optString("tag_name")
                val assets = root.optJSONArray("assets") ?: return@withContext false
                val assetUrls = mutableMapOf<String, Pair<String, Long>>()
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    if (name in SOLVER_FILES) {
                        val url = asset.optString("browser_download_url")
                        val size = asset.optLong("size", -1L)
                        if (url.startsWith("https://")) {
                            assetUrls[name] = url to size
                        }
                    }
                }
                if (!assetUrls.keys.containsAll(SOLVER_FILES)) {
                    Timber.tag(TAG).w("EJS OTA release $tag missing required assets")
                    return@withContext false
                }

                val otaDir = getOtaDir(context)
                otaDir.mkdirs()

                val downloaded = mutableMapOf<String, ByteArray>()
                for ((name, meta) in assetUrls) {
                    val (url, expectedSize) = meta
                    val bytes = awaitResponse(
                        otaHttpClient.newCall(
                            Request.Builder().url(url).header("User-Agent", "Convx-Music").build()
                        )
                    ).use { resp ->
                        if (!resp.isSuccessful) return@withContext false
                        resp.body?.bytes() ?: return@withContext false
                    }
                    if (expectedSize > 0 && bytes.size.toLong() != expectedSize) {
                        Timber.tag(TAG).w("EJS OTA size mismatch for $name: ${bytes.size} vs $expectedSize")
                        return@withContext false
                    }
                    val text = bytes.toString(Charsets.UTF_8)
                    val valid = when (name) {
                        "yt.solver.core.min.js" -> bytes.size in 2_000..500_000 && text.contains("jsc")
                        "yt.solver.lib.min.js" -> bytes.size in 20_000..2_000_000 &&
                            text.contains("meriyah") && text.contains("astring")
                        else -> false
                    }
                    if (!valid) {
                        Timber.tag(TAG).w("EJS OTA content verification failed for $name")
                        return@withContext false
                    }
                    downloaded[name] = bytes
                }

                val metaSummary = StringBuilder("tag=$tag\nplayerHash=$failedPlayerHash\n")
                val digest = MessageDigest.getInstance("SHA-256")
                for ((name, bytes) in downloaded) {
                    val tmpFile = File(otaDir, "$name.tmp")
                    val finalFile = File(otaDir, name)
                    tmpFile.writeBytes(bytes)
                    if (!tmpFile.renameTo(finalFile)) {
                        tmpFile.copyTo(finalFile, overwrite = true)
                        tmpFile.delete()
                    }
                    val shaHex = digest.digest(bytes).joinToString("") { "%02x".format(it) }
                    metaSummary.append("$name=$shaHex\n")
                }
                File(otaDir, "ota_meta.txt").writeText(metaSummary.toString())
                Timber.tag(TAG).i("EJS OTA solver updated to $tag")
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "EJS OTA update failed: ${e.message}")
                false
            }
        }
    }

    suspend fun invalidate(clearOta: Boolean = false) {
        solverMutex.withLock {
            closeCurrentSolverLocked()
            if (clearOta) {
                clearOtaFiles(CipherDeobfuscator.appContext)
            }
        }
    }

    suspend fun close() {
        invalidate(clearOta = false)
    }

    class SolverWebView private constructor(
        context: Context,
        private val initContinuation: CancellableContinuation<SolverWebView>,
    ) {
        private val initResumed = AtomicBoolean(false)
        private val closed = AtomicBoolean(false)
        private val webView = WebView(context)
        private val nContinuation = AtomicReference<CancellableContinuation<String>?>(null)
        private val sigContinuation = AtomicReference<CancellableContinuation<String>?>(null)

        @Volatile
        var nFunctionAvailable: Boolean = false
            private set

        @Volatile
        var sigFunctionAvailable: Boolean = false
            private set

        init {
            val settings = webView.settings
            @Suppress("SetJavaScriptEnabled")
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = true
            settings.blockNetworkLoads = true

            webView.addJavascriptInterface(this, "EjsBridge")

            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    Timber.tag(TAG).w("Blocked WebView navigation to ${request?.url}")
                    return true
                }

                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    Timber.tag(TAG).w("Blocked WebView navigation to $url")
                    return true
                }
            }

            webView.webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    val msg = m.message()
                    if (msg.contains("Uncaught")) {
                        Timber.tag(TAG).e("EJS WebView error: $msg at ${m.sourceId()}:${m.lineNumber()}")
                    }
                    return super.onConsoleMessage(m)
                }
            }
        }

        private fun loadSolverHtml(cacheDir: File) {
            val html = """<!DOCTYPE html>
<html><head>
<script src="yt.solver.lib.min.js"></script>
<script>
if (typeof structuredClone === 'undefined') {
    globalThis.structuredClone = function(v) { return v === undefined ? undefined : JSON.parse(JSON.stringify(v)); };
}
var _libRoot = (typeof lib !== 'undefined' && lib)
    ? (lib.meriyah ? lib : (lib.lib || lib.default || lib))
    : {};
var meriyah = _libRoot.meriyah;
var astring = _libRoot.astring;
function require(name) {
    if (_libRoot && _libRoot[name]) return _libRoot[name];
    if (typeof lib !== 'undefined' && lib && lib[name]) return lib[name];
    throw new Error('Unknown module: ' + name);
}
</script>
<script src="yt.solver.core.min.js"></script>
<script>
var _nSolver = null;
var _sigSolver = null;

function initSolver() {
    try {
        var jscFn = (typeof jsc === 'function') ? jsc : (jsc && jsc.default);
        if (typeof jscFn !== 'function') {
            EjsBridge.onSolverError('EJS jsc entry function missing');
            return;
        }
        EjsBridge.onLog('Reading player.js via XHR...');
        var xhr = new XMLHttpRequest();
        xhr.open('GET', 'player.js', true);
        xhr.onload = function() {
            try {
                var playerCode = xhr.responseText;
                if (!playerCode || playerCode.length < 1000) {
                    EjsBridge.onSolverError('Player JS too small: ' + (playerCode ? playerCode.length : 0));
                    return;
                }
                EjsBridge.onLog('Preprocessing with EJS solver (' + playerCode.length + ' chars)...');

                var result = jscFn({
                    type: 'player',
                    player: playerCode,
                    requests: [],
                    output_preprocessed: true
                });

                if (result.type === 'error') {
                    EjsBridge.onSolverError('EJS preprocess: ' + result.error);
                    return;
                }

                EjsBridge.onLog('Evaluating preprocessed code...');
                var resultObj = {n: null, sig: null};
                (new Function('_result', result.preprocessed_player))(resultObj);

                _nSolver = resultObj.n;
                _sigSolver = resultObj.sig;
                // Probe with real dummy inputs: yt.solver.core.min.js wraps even empty extractor
                // lists in a function that throws "no solutions" at call time, so typeof alone
                // would mask broken extractors and prevent OTA rollback/self-healing.
                var nOk = false;
                if (typeof _nSolver === 'function') {
                    try {
                        var nProbe = _nSolver('test_n_probe_0');
                        nOk = (typeof nProbe === 'string' && nProbe.length > 0 && nProbe !== 'test_n_probe_0');
                    } catch(e) {
                        nOk = false;
                    }
                }
                var sigOk = false;
                if (typeof _sigSolver === 'function') {
                    try {
                        var sProbe = _sigSolver('0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ');
                        sigOk = (typeof sProbe === 'string' && sProbe.length > 0);
                    } catch(e) {
                        sigOk = false;
                    }
                }
                EjsBridge.onSolverReady(nOk.toString(), sigOk.toString());
            } catch(e) {
                EjsBridge.onSolverError(e.toString() + '\n' + (e.stack || ''));
            }
        };
        xhr.onerror = function() {
            EjsBridge.onSolverError('XHR failed to read player.js');
        };
        xhr.send();
    } catch(e) {
        EjsBridge.onSolverError(e.toString() + '\n' + (e.stack || ''));
    }
}

function transformN(nValue) {
    try {
        if (!_nSolver) {
            EjsBridge.onNError('N solver not available');
            return;
        }
        var result = _nSolver(nValue);
        if (result === undefined || result === null) {
            EjsBridge.onNError('N solver returned null/undefined');
            return;
        }
        EjsBridge.onNResult(String(result));
    } catch(e) {
        EjsBridge.onNError(e.toString() + '\n' + (e.stack || ''));
    }
}

function deobfuscateSig(sigValue) {
    try {
        if (!_sigSolver) {
            EjsBridge.onSigError('Sig solver not available');
            return;
        }
        var result = _sigSolver(sigValue);
        if (result === undefined || result === null) {
            EjsBridge.onSigError('Sig solver returned null/undefined');
            return;
        }
        EjsBridge.onSigResult(String(result));
    } catch(e) {
        EjsBridge.onSigError(e.toString() + '\n' + (e.stack || ''));
    }
}
</script>
</head><body onload="initSolver()"></body></html>"""

            webView.loadDataWithBaseURL(
                "file://${cacheDir.absolutePath}/",
                html, "text/html", "utf-8", null
            )
        }

        @JavascriptInterface
        fun onLog(message: String) {
            Timber.tag(TAG).d(message)
        }

        @JavascriptInterface
        fun onSolverReady(nAvailable: String, sigAvailable: String) {
            nFunctionAvailable = nAvailable == "true"
            sigFunctionAvailable = sigAvailable == "true"
            Timber.tag(TAG).d("EJS solver ready: n=$nFunctionAvailable, sig=$sigFunctionAvailable")
            if (initResumed.compareAndSet(false, true)) {
                initContinuation.resume(this) { _, sv, _ ->
                    Handler(Looper.getMainLooper()).post { sv.close() }
                }
            }
        }

        @JavascriptInterface
        fun onSolverError(error: String) {
            Timber.tag(TAG).e("EJS solver error: $error")
            if (initResumed.compareAndSet(false, true)) {
                initContinuation.resume(this) { _, sv, _ ->
                    Handler(Looper.getMainLooper()).post { sv.close() }
                }
            }
        }

        suspend fun transformN(nValue: String): String {
            if (!nFunctionAvailable) {
                throw SabrException("EJS n-transform not available")
            }

            return withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    if (closed.get()) {
                        cont.resumeWithException(SabrException("SolverWebView closed"))
                        return@suspendCancellableCoroutine
                    }
                    nContinuation.getAndSet(cont)?.let { prev ->
                        if (prev.isActive) {
                            prev.resumeWithException(SabrException("Superseded by newer transformN call"))
                        }
                    }
                    cont.invokeOnCancellation {
                        nContinuation.compareAndSet(cont, null)
                    }
                    webView.evaluateJavascript(
                        "transformN('${escapeJsString(nValue)}')",
                        null
                    )
                }
            }
        }

        @JavascriptInterface
        fun onNResult(result: String) {
            Timber.tag(TAG).d("N-transform result: ${result.take(50)}")
            nContinuation.getAndSet(null)?.let { cont ->
                if (cont.isActive) cont.resume(result)
            }
        }

        @JavascriptInterface
        fun onNError(error: String) {
            Timber.tag(TAG).e("N-transform error: $error")
            nContinuation.getAndSet(null)?.let { cont ->
                if (cont.isActive) cont.resumeWithException(SabrException("EJS n-transform failed: $error"))
            }
        }

        suspend fun deobfuscateSignature(obfuscatedSig: String): String {
            if (!sigFunctionAvailable) {
                throw SabrException("EJS sig-deobfuscation not available")
            }

            return withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    if (closed.get()) {
                        cont.resumeWithException(SabrException("SolverWebView closed"))
                        return@suspendCancellableCoroutine
                    }
                    sigContinuation.getAndSet(cont)?.let { prev ->
                        if (prev.isActive) {
                            prev.resumeWithException(SabrException("Superseded by newer deobfuscateSignature call"))
                        }
                    }
                    cont.invokeOnCancellation {
                        sigContinuation.compareAndSet(cont, null)
                    }
                    webView.evaluateJavascript(
                        "deobfuscateSig('${escapeJsString(obfuscatedSig)}')",
                        null
                    )
                }
            }
        }

        @JavascriptInterface
        fun onSigResult(result: String) {
            Timber.tag(TAG).d("EJS sig deobfuscated: ${result.take(30)}...")
            sigContinuation.getAndSet(null)?.let { cont ->
                if (cont.isActive) cont.resume(result)
            }
        }

        @JavascriptInterface
        fun onSigError(error: String) {
            Timber.tag(TAG).e("EJS sig deobfuscation error: $error")
            sigContinuation.getAndSet(null)?.let { cont ->
                if (cont.isActive) cont.resumeWithException(SabrException("EJS sig failed: $error"))
            }
        }

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            nContinuation.getAndSet(null)?.let { cont ->
                if (cont.isActive) cont.resumeWithException(SabrException("SolverWebView closed"))
            }
            sigContinuation.getAndSet(null)?.let { cont ->
                if (cont.isActive) cont.resumeWithException(SabrException("SolverWebView closed"))
            }
            runCatching {
                webView.stopLoading()
                webView.removeJavascriptInterface("EjsBridge")
                webView.clearHistory()
                webView.loadUrl("about:blank")
                webView.onPause()
                webView.removeAllViews()
                webView.destroy()
            }
            Timber.tag(TAG).d("EJS solver WebView closed")
        }

        private fun escapeJsString(s: String): String {
            return s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
        }

        companion object {
            private suspend fun prepareSolverDir(
                context: Context,
                playerJs: String,
                preferOta: Boolean,
            ): File = withContext(Dispatchers.IO) {
                val cacheDir = File(context.cacheDir, "ejs_solver")
                cacheDir.mkdirs()

                val otaDir = File(context.filesDir, OTA_DIR_NAME)
                val useOta = preferOta && SOLVER_FILES.all {
                    val f = File(otaDir, it)
                    f.exists() && f.length() > 1_024L
                }

                val assetManager = context.assets
                for (file in SOLVER_FILES) {
                    val rawText = if (useOta) {
                        File(otaDir, file).readText()
                    } else {
                        assetManager.open("solver/$file").bufferedReader().use { it.readText() }
                    }
                    val finalContent = if (file == "yt.solver.core.min.js") {
                        sanitizeCoreScript(rawText)
                    } else {
                        rawText
                    }
                    File(cacheDir, file).writeText(finalContent)
                }

                File(cacheDir, "player.js").writeText(playerJs)
                Timber.tag(TAG).d("EJS solver assets written on IO (ota=$useOta, ${playerJs.length} chars)")
                cacheDir
            }

            suspend fun create(
                context: Context,
                playerJs: String,
                preferOta: Boolean = true,
            ): SolverWebView {
                val cacheDir = prepareSolverDir(context, playerJs, preferOta)
                return withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine { cont ->
                        val sv = SolverWebView(context, cont)
                        cont.invokeOnCancellation {
                            sv.initResumed.set(true)
                            Handler(Looper.getMainLooper()).post { sv.close() }
                        }
                        sv.loadSolverHtml(cacheDir)
                    }
                }
            }
        }
    }
}
