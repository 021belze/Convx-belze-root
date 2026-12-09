/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException

/**
 * Splits large `.googlevideo.com` downloads into bounded HTTP Range chunks (default 2 MB) to avoid
 * YouTube CDN single-connection bandwidth throttling on full-file requests. Non-GoogleVideo hosts
 * (e.g. Tidal/proxy/local) delegate untouched to [fallbackDataSourceFactory].
 */
@UnstableApi
class RangedUpstreamDataSource internal constructor(
    private val callFactory: Call.Factory,
    private val chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE_BYTES,
    private val fallbackDataSourceFactory: DataSource.Factory = OkHttpDataSource.Factory(callFactory),
    private val uriStringResolver: (DataSpec) -> String = { it.uri.toString() },
) : DataSource {

    constructor(
        callFactory: Call.Factory,
        chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE_BYTES,
    ) : this(
        callFactory = callFactory,
        chunkSizeBytes = chunkSizeBytes,
        fallbackDataSourceFactory = OkHttpDataSource.Factory(callFactory),
    )

    class Factory(
        private val callFactory: Call.Factory,
        private val chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE_BYTES,
        private val fallbackDataSourceFactory: DataSource.Factory = OkHttpDataSource.Factory(callFactory),
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            RangedUpstreamDataSource(
                callFactory = callFactory,
                chunkSizeBytes = chunkSizeBytes,
                fallbackDataSourceFactory = fallbackDataSourceFactory,
            )
    }

    private val stateLock = Any()
    private val transferListeners = mutableListOf<TransferListener>()
    private var fallbackDataSource: DataSource? = null
    private var usingFallback = false

    private var currentDataSpec: DataSpec? = null
    private var resolvedUrl: String = ""
    private var nextReadPos: Long = 0L
    private var bytesRemainingToRead: Long = C.LENGTH_UNSET.toLong()
    private var totalLength: Long = C.LENGTH_UNSET.toLong()
    private var bytesReadInCurrentChunk: Long = 0L
    private var singleStream200: Boolean = false
    private var opened: Boolean = false

    @Volatile
    private var closed: Boolean = false

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var currentResponse: Response? = null

    @Volatile
    private var currentStream: InputStream? = null

    override fun addTransferListener(transferListener: TransferListener) {
        if (!transferListeners.contains(transferListener)) {
            transferListeners.add(transferListener)
            fallbackDataSource?.addTransferListener(transferListener)
        }
    }

    override fun open(dataSpec: DataSpec): Long {
        val urlStr = uriStringResolver(dataSpec)
        val parsedHost = urlStr.toHttpUrlOrNull()?.host
        if (!isGoogleVideoHost(parsedHost)) {
            usingFallback = true
            val delegate = fallbackDataSource ?: fallbackDataSourceFactory.createDataSource().also { ds ->
                transferListeners.forEach { ds.addTransferListener(it) }
                fallbackDataSource = ds
            }
            return delegate.open(dataSpec)
        }

        usingFallback = false
        synchronized(stateLock) {
            closed = false
        }
        currentDataSpec = dataSpec
        resolvedUrl = urlStr
        nextReadPos = dataSpec.position.coerceAtLeast(0L)
        bytesRemainingToRead = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length.coerceAtLeast(0L)
        } else {
            C.LENGTH_UNSET.toLong()
        }
        totalLength = C.LENGTH_UNSET.toLong()
        bytesReadInCurrentChunk = 0L
        singleStream200 = false

        notifyTransferInitializing(dataSpec)
        val eofOnInitial = try {
            openNextChunk(dataSpec, urlStr, isInitial = true)
        } catch (e: IOException) {
            closeCurrentChunk()
            throw e
        }

        opened = true
        notifyTransferStarted(dataSpec)
        return if (eofOnInitial) {
            bytesRemainingToRead = 0L
            0L
        } else {
            bytesRemainingToRead
        }
    }

    /**
     * Executes [call] interruptibly via [Call.enqueue] + [CompletableFuture] so Media3
     * `DownloadManager` cancellation (`Thread.interrupt()`) aborts socket connect/headers
     * immediately instead of blocking until the 20s/30s HTTP timeout.
     */
    private fun executeInterruptibly(call: Call): Response {
        val future = CompletableFuture<Response>()
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                future.completeExceptionally(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (!future.complete(response)) {
                    runCatching { response.close() }
                }
            }
        })
        return try {
            future.get()
        } catch (e: InterruptedException) {
            call.cancel()
            val cancelled = future.cancel(true)
            if (!cancelled) {
                runCatching { future.getNow(null)?.close() }
            }
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Interrupted while executing ranged request").apply { initCause(e) }
        } catch (e: ExecutionException) {
            val cause = e.cause
            if (cause is IOException) throw cause
            throw IOException("Ranged request failed", cause ?: e)
        }
    }

    /**
     * Opens the next HTTP Range chunk starting at [nextReadPos].
     * Returns `true` if the server reported a clean EOF (416 at or past [totalLength]).
     */
    private fun openNextChunk(dataSpec: DataSpec, urlStr: String, isInitial: Boolean): Boolean {
        closeCurrentChunk()
        if (closed || urlStr.isBlank()) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                InterruptedIOException("DataSource closed"),
                dataSpec,
                if (isInitial) HttpDataSource.HttpDataSourceException.TYPE_OPEN
                else HttpDataSource.HttpDataSourceException.TYPE_READ,
            )
        }
        if (Thread.currentThread().isInterrupted) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                InterruptedIOException("Thread interrupted before opening next chunk"),
                dataSpec,
                if (isInitial) HttpDataSource.HttpDataSourceException.TYPE_OPEN
                else HttpDataSource.HttpDataSourceException.TYPE_READ,
            )
        }

        val remainingFromSpec = bytesRemainingToRead
        val chunkLen = if (remainingFromSpec != C.LENGTH_UNSET.toLong()) {
            minOf(chunkSizeBytes, remainingFromSpec)
        } else {
            chunkSizeBytes
        }
        if (chunkLen <= 0L) return true

        val maxEndInclusive = if (totalLength != C.LENGTH_UNSET.toLong()) {
            (totalLength - 1L).takeIf { it >= nextReadPos } ?: return true
        } else {
            null
        }
        val rangeHeader = buildChunkRangeHeader(nextReadPos, chunkLen, maxEndInclusive)

        val requestBuilder = Request.Builder().url(urlStr)
        var hasAcceptEncoding = false
        for ((name, value) in dataSpec.httpRequestHeaders) {
            if (!name.equals("Range", ignoreCase = true)) {
                if (name.equals("Accept-Encoding", ignoreCase = true)) {
                    hasAcceptEncoding = true
                }
                requestBuilder.header(name, value)
            }
        }
        if (!hasAcceptEncoding && !dataSpec.isFlagSet(DataSpec.FLAG_ALLOW_GZIP)) {
            requestBuilder.header("Accept-Encoding", "identity")
        }
        requestBuilder.header("Range", rangeHeader)

        val call = callFactory.newCall(requestBuilder.build())
        synchronized(stateLock) {
            if (closed) {
                call.cancel()
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    InterruptedIOException("DataSource closed"),
                    dataSpec,
                    if (isInitial) HttpDataSource.HttpDataSourceException.TYPE_OPEN
                    else HttpDataSource.HttpDataSourceException.TYPE_READ,
                )
            }
            activeCall = call
        }

        val response = try {
            executeInterruptibly(call)
        } catch (e: IOException) {
            synchronized(stateLock) {
                if (activeCall === call) activeCall = null
            }
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                if (isInitial) HttpDataSource.HttpDataSourceException.TYPE_OPEN
                else HttpDataSource.HttpDataSourceException.TYPE_READ,
            )
        }

        if (closed) {
            runCatching { response.close() }
            synchronized(stateLock) {
                if (activeCall === call) activeCall = null
            }
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                InterruptedIOException("DataSource closed during response"),
                dataSpec,
                if (isInitial) HttpDataSource.HttpDataSourceException.TYPE_OPEN
                else HttpDataSource.HttpDataSourceException.TYPE_READ,
            )
        }

        val code = response.code
        when (code) {
            206 -> {
                val parsedRange = parsePartialContentRange(response.header("Content-Range"))
                if (parsedRange == null ||
                    parsedRange.start != nextReadPos ||
                    parsedRange.end < parsedRange.start ||
                    (parsedRange.total != C.LENGTH_UNSET.toLong() && parsedRange.end >= parsedRange.total)
                ) {
                    runCatching { response.close() }
                    synchronized(stateLock) { if (activeCall === call) activeCall = null }
                    throw HttpDataSource.HttpDataSourceException(
                        "Invalid or mismatched 206 Content-Range '${response.header("Content-Range")}' for offset $nextReadPos",
                        dataSpec,
                        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                        if (isInitial) HttpDataSource.HttpDataSourceException.TYPE_OPEN
                        else HttpDataSource.HttpDataSourceException.TYPE_READ,
                    )
                }
                if (parsedRange.total != C.LENGTH_UNSET.toLong()) {
                    totalLength = parsedRange.total
                }
                val stream = response.body.byteStream()
                synchronized(stateLock) {
                    if (closed) {
                        runCatching { stream.close() }
                        runCatching { response.close() }
                        if (activeCall === call) activeCall = null
                        throw HttpDataSource.HttpDataSourceException.createForIOException(
                            InterruptedIOException("DataSource closed"),
                            dataSpec,
                            if (isInitial) HttpDataSource.HttpDataSourceException.TYPE_OPEN
                            else HttpDataSource.HttpDataSourceException.TYPE_READ,
                        )
                    }
                    currentResponse = response
                    currentStream = stream
                    bytesReadInCurrentChunk = 0L
                }
                if (isInitial && dataSpec.length == C.LENGTH_UNSET.toLong() && totalLength != C.LENGTH_UNSET.toLong()) {
                    bytesRemainingToRead = (totalLength - nextReadPos).coerceAtLeast(0L)
                }
                return false
            }

            200 -> {
                if (isInitial && nextReadPos == 0L) {
                    singleStream200 = true
                    val contentLen = response.header("Content-Length")?.toLongOrNull()
                    if (contentLen != null && contentLen >= 0L) {
                        totalLength = contentLen
                        if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                            bytesRemainingToRead = contentLen
                        }
                    }
                    val stream = response.body.byteStream()
                    synchronized(stateLock) {
                        if (closed) {
                            runCatching { stream.close() }
                            runCatching { response.close() }
                            if (activeCall === call) activeCall = null
                            throw HttpDataSource.HttpDataSourceException.createForIOException(
                                InterruptedIOException("DataSource closed"),
                                dataSpec,
                                HttpDataSource.HttpDataSourceException.TYPE_OPEN,
                            )
                        }
                        currentResponse = response
                        currentStream = stream
                        bytesReadInCurrentChunk = 0L
                    }
                    return false
                }
                runCatching { response.close() }
                synchronized(stateLock) { if (activeCall === call) activeCall = null }
                throw HttpDataSource.HttpDataSourceException(
                    "Unexpected 200 OK response for non-zero ranged offset $nextReadPos",
                    dataSpec,
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                    if (isInitial) HttpDataSource.HttpDataSourceException.TYPE_OPEN
                    else HttpDataSource.HttpDataSourceException.TYPE_READ,
                )
            }

            416 -> {
                val parsedTotal = parseContentRangeTotalLength(response.header("Content-Range"))
                val headersMap = response.headers.toMultimap()
                val msg = response.message
                runCatching { response.close() }
                synchronized(stateLock) { if (activeCall === call) activeCall = null }

                // Never allow a later 416 to shrink an already established totalLength into a fake EOF.
                val effectiveTotal = when {
                    totalLength != C.LENGTH_UNSET.toLong() && parsedTotal != C.LENGTH_UNSET.toLong() && parsedTotal < totalLength ->
                        C.LENGTH_UNSET.toLong()
                    totalLength != C.LENGTH_UNSET.toLong() -> totalLength
                    parsedTotal != C.LENGTH_UNSET.toLong() -> {
                        totalLength = parsedTotal
                        parsedTotal
                    }
                    else -> C.LENGTH_UNSET.toLong()
                }
                if (effectiveTotal != C.LENGTH_UNSET.toLong() && nextReadPos >= effectiveTotal) {
                    return true
                }
                throw HttpDataSource.InvalidResponseCodeException(
                    code,
                    msg,
                    DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE),
                    headersMap,
                    dataSpec,
                    Util.EMPTY_BYTE_ARRAY,
                )
            }

            else -> {
                val headersMap = response.headers.toMultimap()
                val msg = response.message
                runCatching { response.close() }
                synchronized(stateLock) { if (activeCall === call) activeCall = null }
                throw HttpDataSource.InvalidResponseCodeException(
                    code,
                    msg,
                    null,
                    headersMap,
                    dataSpec,
                    Util.EMPTY_BYTE_ARRAY,
                )
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (usingFallback) {
            return fallbackDataSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
        }
        if (length == 0) return 0
        if (bytesRemainingToRead == 0L) return C.RESULT_END_OF_INPUT
        val dataSpec = currentDataSpec ?: return C.RESULT_END_OF_INPUT
        val urlStr = resolvedUrl

        while (true) {
            if (closed || Thread.currentThread().isInterrupted) {
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    InterruptedIOException("Read aborted: closed=$closed"),
                    dataSpec,
                    HttpDataSource.HttpDataSourceException.TYPE_READ,
                )
            }
            val stream = currentStream
            if (stream == null) {
                if (singleStream200) return C.RESULT_END_OF_INPUT
                if (totalLength != C.LENGTH_UNSET.toLong() && nextReadPos >= totalLength) {
                    return C.RESULT_END_OF_INPUT
                }
                val eof = openNextChunk(dataSpec, urlStr, isInitial = false)
                if (eof) return C.RESULT_END_OF_INPUT
                continue
            }

            val bytesToRead = if (bytesRemainingToRead != C.LENGTH_UNSET.toLong()) {
                minOf(length.toLong(), bytesRemainingToRead).toInt()
            } else {
                length
            }
            if (bytesToRead <= 0) return C.RESULT_END_OF_INPUT

            val bytesRead = try {
                stream.read(buffer, offset, bytesToRead)
            } catch (e: IOException) {
                closeCurrentChunk()
                throw HttpDataSource.HttpDataSourceException.createForIOException(
                    e,
                    dataSpec,
                    HttpDataSource.HttpDataSourceException.TYPE_READ,
                )
            }

            if (bytesRead == -1) {
                val readFromChunk = bytesReadInCurrentChunk
                closeCurrentChunk()
                if (singleStream200) return C.RESULT_END_OF_INPUT
                if (totalLength != C.LENGTH_UNSET.toLong() && nextReadPos >= totalLength) {
                    return C.RESULT_END_OF_INPUT
                }
                if (readFromChunk == 0L) {
                    throw HttpDataSource.HttpDataSourceException(
                        "Empty 206 chunk at offset $nextReadPos before EOF",
                        dataSpec,
                        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                        HttpDataSource.HttpDataSourceException.TYPE_READ,
                    )
                }
                continue
            }

            bytesReadInCurrentChunk += bytesRead
            nextReadPos += bytesRead
            if (bytesRemainingToRead != C.LENGTH_UNSET.toLong()) {
                bytesRemainingToRead = (bytesRemainingToRead - bytesRead).coerceAtLeast(0L)
            }
            notifyBytesTransferred(dataSpec, bytesRead)
            return bytesRead
        }
    }

    override fun getUri(): Uri? {
        if (usingFallback) return fallbackDataSource?.uri
        return currentResponse?.request?.url?.toString()?.let { runCatching { it.toUri() }.getOrNull() }
            ?: currentDataSpec?.uri
    }

    override fun getResponseHeaders(): Map<String, List<String>> {
        if (usingFallback) return fallbackDataSource?.responseHeaders.orEmpty()
        return currentResponse?.headers?.toMultimap().orEmpty()
    }

    override fun close() {
        if (usingFallback) {
            usingFallback = false
            fallbackDataSource?.close()
            return
        }
        val specForEnd = currentDataSpec
        try {
            val callToCancel: Call?
            synchronized(stateLock) {
                closed = true
                callToCancel = activeCall
                activeCall = null
            }
            callToCancel?.cancel()
            closeCurrentChunk()
        } finally {
            currentDataSpec = null
            resolvedUrl = ""
            if (opened) {
                opened = false
                if (specForEnd != null) {
                    notifyTransferEnded(specForEnd)
                }
            }
        }
    }

    private fun closeCurrentChunk() {
        val stream: InputStream?
        val resp: Response?
        synchronized(stateLock) {
            stream = currentStream
            currentStream = null
            resp = currentResponse
            currentResponse = null
            activeCall = null
            bytesReadInCurrentChunk = 0L
        }
        if (stream != null) {
            runCatching { stream.close() }
        }
        if (resp != null) {
            runCatching { resp.close() }
        }
    }

    private fun notifyTransferInitializing(dataSpec: DataSpec) {
        for (i in 0 until transferListeners.size) {
            transferListeners[i].onTransferInitializing(this, dataSpec, true)
        }
    }

    private fun notifyTransferStarted(dataSpec: DataSpec) {
        for (i in 0 until transferListeners.size) {
            transferListeners[i].onTransferStart(this, dataSpec, true)
        }
    }

    private fun notifyBytesTransferred(dataSpec: DataSpec, bytesTransferred: Int) {
        for (i in 0 until transferListeners.size) {
            transferListeners[i].onBytesTransferred(this, dataSpec, true, bytesTransferred)
        }
    }

    private fun notifyTransferEnded(dataSpec: DataSpec) {
        for (i in 0 until transferListeners.size) {
            transferListeners[i].onTransferEnd(this, dataSpec, true)
        }
    }

    internal data class ParsedContentRange(
        val start: Long,
        val end: Long,
        val total: Long,
    )

    companion object {
        const val DEFAULT_CHUNK_SIZE_BYTES: Long = 2L * 1024L * 1024L

        private val PARTIAL_CONTENT_RANGE_REGEX =
            Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)
        private val CONTENT_RANGE_TOTAL_REGEX =
            Regex("""bytes\s+(?:\d+-\d+|\*)/(\d+)""", RegexOption.IGNORE_CASE)

        internal fun isGoogleVideoHost(host: String?): Boolean {
            if (host.isNullOrBlank()) return false
            val lower = host.lowercase()
            return lower == "googlevideo.com" || lower.endsWith(".googlevideo.com")
        }

        internal fun parsePartialContentRange(contentRange: String?): ParsedContentRange? {
            if (contentRange.isNullOrBlank()) return null
            val match = PARTIAL_CONTENT_RANGE_REGEX.matchEntire(contentRange.trim()) ?: return null
            val start = match.groupValues[1].toLongOrNull() ?: return null
            val end = match.groupValues[2].toLongOrNull() ?: return null
            val totalStr = match.groupValues[3]
            val total = if (totalStr == "*") C.LENGTH_UNSET.toLong()
            else totalStr.toLongOrNull()?.takeIf { it >= 0L } ?: return null
            return ParsedContentRange(start = start, end = end, total = total)
        }

        internal fun parseContentRangeTotalLength(contentRange: String?): Long {
            if (contentRange.isNullOrBlank()) return C.LENGTH_UNSET.toLong()
            val match = CONTENT_RANGE_TOTAL_REGEX.matchEntire(contentRange.trim()) ?: return C.LENGTH_UNSET.toLong()
            return match.groupValues[1].toLongOrNull()?.takeIf { it >= 0L } ?: C.LENGTH_UNSET.toLong()
        }

        internal fun buildChunkRangeHeader(
            start: Long,
            chunkSize: Long,
            maxEndInclusive: Long? = null,
        ): String {
            val safeStart = start.coerceAtLeast(0L)
            val safeChunk = chunkSize.coerceAtLeast(1L)
            val naturalEnd = safeStart + safeChunk - 1L
            val end = if (maxEndInclusive != null) minOf(naturalEnd, maxEndInclusive) else naturalEnd
            return "bytes=$safeStart-${end.coerceAtLeast(safeStart)}"
        }
    }
}
