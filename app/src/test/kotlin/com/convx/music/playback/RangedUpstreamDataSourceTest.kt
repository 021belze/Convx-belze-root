/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import android.net.TestUri
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.reflect.KClass

@UnstableApi
class RangedUpstreamDataSourceTest {

    private class FakeCall(
        private val req: Request,
        private val handler: (Request) -> Response,
    ) : Call {
        val cancelled = AtomicBoolean(false)
        private val executed = AtomicBoolean(false)

        override fun request(): Request = req
        override fun execute(): Response {
            executed.set(true)
            return handler(req)
        }

        override fun enqueue(responseCallback: Callback) {
            executed.set(true)
            if (cancelled.get()) {
                responseCallback.onFailure(this, IOException("Canceled"))
                return
            }
            try {
                responseCallback.onResponse(this, handler(req))
            } catch (e: IOException) {
                responseCallback.onFailure(this, e)
            }
        }

        override fun cancel() {
            cancelled.set(true)
        }

        override fun isExecuted(): Boolean = executed.get()
        override fun isCanceled(): Boolean = cancelled.get()
        override fun timeout(): Timeout = Timeout.NONE
        override fun clone(): Call = FakeCall(req, handler)
        override fun <T : Any> tag(type: KClass<T>): T? = null
        override fun <T> tag(type: Class<out T>): T? = null
        override fun <T : Any> tag(type: KClass<T>, computeIfAbsent: () -> T): T = computeIfAbsent()
        override fun <T : Any> tag(type: Class<T>, computeIfAbsent: () -> T): T = computeIfAbsent()
    }

    private fun buildSpec(
        url: String = "https://rr1---sn-test.googlevideo.com/videoplayback",
        position: Long = 0L,
        length: Long = C.LENGTH_UNSET.toLong(),
        headers: Map<String, String> = mapOf("User-Agent" to "ConvxTest/1.0", "Range" to "bytes=999-1000"),
    ): DataSpec = DataSpec.Builder()
        .setUri(TestUri(url))
        .setPosition(position)
        .setLength(length)
        .setHttpRequestHeaders(headers)
        .build()

    private fun readAll(ds: DataSource): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(17)
        while (true) {
            val n = ds.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    @Test
    fun `splits googlevideo download into bounded chunks preserving User-Agent and stripping old Range`() {
        val payload = ByteArray(25) { (it + 1).toByte() }
        val seenRanges = mutableListOf<String?>()
        val seenUas = mutableListOf<String?>()
        val factory = Call.Factory { req ->
            FakeCall(req) { r ->
                seenRanges += r.header("Range")
                seenUas += r.header("User-Agent")
                val match = Regex("""bytes=(\d+)-(\d+)""").matchEntire(r.header("Range")!!)!!
                val start = match.groupValues[1].toInt()
                val end = minOf(match.groupValues[2].toInt(), payload.lastIndex)
                val slice = payload.copyOfRange(start, end + 1)
                Response.Builder()
                    .request(r)
                    .protocol(Protocol.HTTP_1_1)
                    .code(206)
                    .message("Partial Content")
                    .header("Content-Range", "bytes $start-$end/${payload.size}")
                    .body(slice.toResponseBody("audio/webm".toMediaType()))
                    .build()
            }
        }

        val ds = RangedUpstreamDataSource(
            callFactory = factory,
            chunkSizeBytes = 10L,
            uriStringResolver = { "https://rr3---sn-test.googlevideo.com/videoplayback?id=abc" },
        )
        val total = ds.open(buildSpec())
        val bytes = readAll(ds)
        ds.close()

        assertEquals(25L, total)
        assertArrayEquals(payload, bytes)
        assertEquals(listOf("bytes=0-9", "bytes=10-19", "bytes=20-24"), seenRanges)
        assertTrue(seenUas.all { it == "ConvxTest/1.0" })
    }

    @Test
    fun `200 OK at offset 0 reads once to EOF and at non-zero offset throws`() {
        val payload = byteArrayOf(10, 20, 30, 40, 50)
        val requestCount = AtomicInteger(0)
        val factory = Call.Factory { req ->
            FakeCall(req) { r ->
                requestCount.incrementAndGet()
                Response.Builder()
                    .request(r)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Length", payload.size.toString())
                    .body(payload.toResponseBody("audio/webm".toMediaType()))
                    .build()
            }
        }

        val ds0 = RangedUpstreamDataSource(
            callFactory = factory,
            chunkSizeBytes = 2L,
            uriStringResolver = { "https://rr1---sn-test.googlevideo.com/videoplayback" },
        )
        assertEquals(5L, ds0.open(buildSpec(position = 0L)))
        assertArrayEquals(payload, readAll(ds0))
        ds0.close()
        assertEquals(1, requestCount.get())

        val dsOffset = RangedUpstreamDataSource(
            callFactory = factory,
            chunkSizeBytes = 2L,
            uriStringResolver = { "https://rr1---sn-test.googlevideo.com/videoplayback" },
        )
        try {
            dsOffset.open(buildSpec(position = 2L))
            fail("Expected HttpDataSourceException for 200 OK at non-zero offset")
        } catch (_: HttpDataSource.HttpDataSourceException) {
            // expected
        } finally {
            dsOffset.close()
        }
    }

    @Test
    fun `416 at exact EOF returns clean EOF while premature 416 throws InvalidResponseCodeException`() {
        val eofFactory = Call.Factory { req ->
            FakeCall(req) { r ->
                Response.Builder()
                    .request(r)
                    .protocol(Protocol.HTTP_1_1)
                    .code(416)
                    .message("Range Not Satisfiable")
                    .header("Content-Range", "bytes */100")
                    .body(ByteArray(0).toResponseBody(null))
                    .build()
            }
        }

        val dsEof = RangedUpstreamDataSource(
            callFactory = eofFactory,
            chunkSizeBytes = 10L,
            uriStringResolver = { "https://rr1---sn-test.googlevideo.com/videoplayback" },
        )
        assertEquals(0L, dsEof.open(buildSpec(position = 100L)))
        assertEquals(C.RESULT_END_OF_INPUT, dsEof.read(ByteArray(8), 0, 8))
        dsEof.close()

        val dsPremature = RangedUpstreamDataSource(
            callFactory = eofFactory,
            chunkSizeBytes = 10L,
            uriStringResolver = { "https://rr1---sn-test.googlevideo.com/videoplayback" },
        )
        try {
            dsPremature.open(buildSpec(position = 50L))
            fail("Expected InvalidResponseCodeException for premature 416")
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            assertEquals(416, e.responseCode)
        } finally {
            dsPremature.close()
        }
    }

    @Test
    fun `0-byte 206 chunk throws instead of infinite looping and mismatched Content-Range start is rejected`() {
        val empty206Factory = Call.Factory { req ->
            FakeCall(req) { r ->
                Response.Builder()
                    .request(r)
                    .protocol(Protocol.HTTP_1_1)
                    .code(206)
                    .message("Partial Content")
                    .header("Content-Range", "bytes 0-9/100")
                    .body(ByteArray(0).toResponseBody("audio/webm".toMediaType()))
                    .build()
            }
        }
        val dsEmpty = RangedUpstreamDataSource(
            callFactory = empty206Factory,
            chunkSizeBytes = 10L,
            uriStringResolver = { "https://rr1---sn-test.googlevideo.com/videoplayback" },
        )
        dsEmpty.open(buildSpec())
        try {
            dsEmpty.read(ByteArray(8), 0, 8)
            fail("Expected HttpDataSourceException on empty 206 chunk")
        } catch (_: HttpDataSource.HttpDataSourceException) {
            // expected
        } finally {
            dsEmpty.close()
        }

        val wrongStartFactory = Call.Factory { req ->
            FakeCall(req) { r ->
                Response.Builder()
                    .request(r)
                    .protocol(Protocol.HTTP_1_1)
                    .code(206)
                    .message("Partial Content")
                    .header("Content-Range", "bytes 0-9/100")
                    .body(ByteArray(10).toResponseBody("audio/webm".toMediaType()))
                    .build()
            }
        }
        val dsWrongStart = RangedUpstreamDataSource(
            callFactory = wrongStartFactory,
            chunkSizeBytes = 10L,
            uriStringResolver = { "https://rr1---sn-test.googlevideo.com/videoplayback" },
        )
        try {
            dsWrongStart.open(buildSpec(position = 10L))
            fail("Expected HttpDataSourceException on mismatched Content-Range start")
        } catch (_: HttpDataSource.HttpDataSourceException) {
            // expected
        } finally {
            dsWrongStart.close()
        }
    }

    @Test
    fun `non-googlevideo host delegates to fallback and close cancels active call`() {
        val fallbackOpened = AtomicBoolean(false)
        val listenerCalls = AtomicInteger(0)
        val fallbackDataSource = object : DataSource {
            private val listeners = mutableListOf<TransferListener>()
            override fun addTransferListener(transferListener: TransferListener) {
                listeners.add(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                fallbackOpened.set(true)
                listeners.forEach { it.onTransferStart(this, dataSpec, true) }
                return 0L
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT
            override fun getUri(): Uri? = null
            override fun close() {}
        }

        val dsFallback = RangedUpstreamDataSource(
            callFactory = Call.Factory { throw AssertionError("Should not hit ranged callFactory for Tidal host") },
            fallbackDataSourceFactory = DataSource.Factory { fallbackDataSource },
        )
        dsFallback.addTransferListener(object : TransferListener {
            override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
            override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                listenerCalls.incrementAndGet()
            }

            override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {}
            override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        })
        dsFallback.open(buildSpec(url = "https://sp-pr-fa.audio.tidal.com/mediatracks/track.flac"))
        dsFallback.close()
        assertTrue(fallbackOpened.get())
        assertEquals(1, listenerCalls.get())

        var createdCall: FakeCall? = null
        val cancelFactory = Call.Factory { req ->
            FakeCall(req) { r ->
                Response.Builder()
                    .request(r)
                    .protocol(Protocol.HTTP_1_1)
                    .code(206)
                    .message("Partial Content")
                    .header("Content-Range", "bytes 0-9/100")
                    .body(ByteArray(10).toResponseBody("audio/webm".toMediaType()))
                    .build()
            }.also { createdCall = it }
        }
        val dsCancel = RangedUpstreamDataSource(
            callFactory = cancelFactory,
            chunkSizeBytes = 10L,
            uriStringResolver = { "https://rr2---sn-test.googlevideo.com/videoplayback" },
        )
        dsCancel.open(buildSpec())
        assertFalse(createdCall!!.isCanceled())
        dsCancel.close()
        assertTrue(createdCall!!.isCanceled())
    }
}
