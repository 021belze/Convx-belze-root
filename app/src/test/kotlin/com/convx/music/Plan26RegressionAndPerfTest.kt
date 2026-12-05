/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.convx.music.constants.AlbumSortDescendingKey
import com.convx.music.constants.MixSortDescendingKey
import com.convx.music.eq.audio.BiquadFilter
import com.convx.music.eq.data.FilterType
import com.convx.music.lyrics.LyricsUtils
import com.convx.music.playback.audio.LosslessStallWatchdogAudioProcessor
import com.convx.music.ui.component.cropSize
import com.convx.music.ui.component.resolveScrollRailHeaderOffset
import com.convx.music.utils.tidal.TidalService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@OptIn(UnstableApi::class)
class Plan26RegressionAndPerfTest {

    @Test
    fun losslessStallWatchdogReusesDirectBufferAndRestoresByteOrder() {
        var stallCount = 0
        val processor = LosslessStallWatchdogAudioProcessor(
            minStallDurationUs = 10_000L, // 10ms = 480 frames @ 48kHz
            silenceThreshold = 4,
            onStallDetected = { stallCount++ },
        )
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.armed = true

        val frame1 = ByteBuffer.allocateDirect(64 * 4).order(ByteOrder.BIG_ENDIAN).apply {
            repeat(64 * 2) { putShort(1_000) }
            flip()
        }
        processor.queueInput(frame1)
        val out1 = processor.getOutput()
        assertEquals(ByteOrder.BIG_ENDIAN, frame1.order())
        assertEquals(64 * 4, out1.remaining())

        val frame2 = ByteBuffer.allocateDirect(64 * 4).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(64 * 2) { putShort(2_000) }
            flip()
        }
        processor.queueInput(frame2)
        val out2 = processor.getOutput()
        assertEquals(ByteOrder.LITTLE_ENDIAN, frame2.order())
        assertEquals(64 * 4, out2.remaining())
        // Reuses the same internal direct ByteBuffer instead of allocating off-heap per audio frame.
        assertTrue(out1 === out2)
        assertEquals(0, stallCount)
    }

    @Test
    fun losslessStallWatchdogHandles24BitSignedPcmAndTriggersOnSilence() {
        var stallCount = 0
        val processor = LosslessStallWatchdogAudioProcessor(
            minStallDurationUs = 10_000L, // 100 frames @ 10kHz
            silenceThreshold = 4,
            onStallDetected = { stallCount++ },
        )
        processor.configure(AudioProcessor.AudioFormat(10_000, 1, C.ENCODING_PCM_24BIT))
        processor.armed = true

        // 24-bit signed -1 in little-endian is [0xFF, 0xFF, 0xFF] -> near-zero silence, NOT max positive!
        val silent24Bit = ByteBuffer.allocateDirect(120 * 3).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(120) {
                put(0xFF.toByte())
                put(0xFF.toByte())
                put(0xFF.toByte())
            }
            flip()
        }
        processor.queueInput(silent24Bit)
        processor.getOutput()
        assertEquals(1, stallCount)

        // Loud 24-bit sample resets tracking and does not fire again.
        val loud24Bit = ByteBuffer.allocateDirect(10 * 3).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(10) {
                put(0x00.toByte())
                put(0x00.toByte())
                put(0x40.toByte())
            }
            flip()
        }
        processor.queueInput(loud24Bit)
        processor.getOutput()
        assertEquals(1, stallCount)
    }

    @Test
    fun tidalCircuitBreakerIgnoresEmpty200CatalogMisses() {
        TidalService.resetCircuitBreakerForTest()
        try {
            // Multiple HTTP 200 catalog misses (track simply not on Tidal) must never trip the breaker.
            repeat(5) {
                TidalService.recordOutcome(
                    hadHttpSuccessResponse = true,
                    hadTransportOrServerError = false,
                )
            }
            assertFalse(TidalService.isCircuitBreakerOpenForTest())

            // Two consecutive real transport/server outages must open the circuit breaker.
            TidalService.recordOutcome(hadHttpSuccessResponse = false, hadTransportOrServerError = true)
            assertFalse(TidalService.isCircuitBreakerOpenForTest())
            TidalService.recordOutcome(hadHttpSuccessResponse = false, hadTransportOrServerError = true)
            assertTrue(TidalService.isCircuitBreakerOpenForTest())

            // A subsequent healthy response closes and resets it.
            TidalService.recordOutcome(hadHttpSuccessResponse = true, hadTransportOrServerError = false)
            assertFalse(TidalService.isCircuitBreakerOpenForTest())
        } finally {
            TidalService.resetCircuitBreakerForTest()
        }
    }

    @Test
    fun mixSortDescendingKeyDoesNotCollideWithAlbumSortDescendingKey() {
        assertNotEquals(AlbumSortDescendingKey.name, MixSortDescendingKey.name)
        assertEquals("mixSortDescending", MixSortDescendingKey.name)
    }

    @Test
    fun shelfBiquadFiltersRespectQParameterAndStayFinite() {
        val lowQ = BiquadFilter(sampleRate = 48_000, frequency = 120.0, gain = 6.0, q = 0.5, filterType = FilterType.LSC)
        val highQ = BiquadFilter(sampleRate = 48_000, frequency = 120.0, gain = 6.0, q = 1.4, filterType = FilterType.LSC)
        val hiLowQ = BiquadFilter(sampleRate = 48_000, frequency = 8_000.0, gain = -6.0, q = 0.5, filterType = FilterType.HSC)
        val hiHighQ = BiquadFilter(sampleRate = 48_000, frequency = 8_000.0, gain = -6.0, q = 1.4, filterType = FilterType.HSC)

        var maxDiffLow = 0.0
        var maxDiffHigh = 0.0
        for (i in 0 until 64) {
            val impulse = if (i == 0) 1.0 else 0.0
            val l1 = lowQ.processSample(impulse)
            val l2 = highQ.processSample(impulse)
            val h1 = hiLowQ.processSample(impulse)
            val h2 = hiHighQ.processSample(impulse)
            assertTrue(l1.isFinite() && l2.isFinite() && h1.isFinite() && h2.isFinite())
            maxDiffLow = maxOf(maxDiffLow, abs(l1 - l2))
            maxDiffHigh = maxOf(maxDiffHigh, abs(h1 - h2))
        }
        assertTrue("LSC Q parameter had no effect (diff=$maxDiffLow)", maxDiffLow > 1e-4)
        assertTrue("HSC Q parameter had no effect (diff=$maxDiffHigh)", maxDiffHigh > 1e-4)
    }

    @Test
    fun scrollRailExplicitHeaderCountIgnoresTrailingFooterSpacers() {
        // 100 items + 2 headers + 1 trailing bottom_spacer = 103 total items.
        // Without explicitHeaderCount it drifts to 3; explicitHeaderCount = 2 stays exact.
        assertEquals(3, resolveScrollRailHeaderOffset(totalItemsCount = 103, itemCount = 100, explicitHeaderCount = null))
        assertEquals(2, resolveScrollRailHeaderOffset(totalItemsCount = 103, itemCount = 100, explicitHeaderCount = 2))
        assertEquals(0, resolveScrollRailHeaderOffset(totalItemsCount = 51, itemCount = 50, explicitHeaderCount = 0))
    }

    @Test
    fun wordSyncedLyricsNeverProduceInvertedWordIntervals() {
        // Second line starts earlier than the last word on line 1 (malformed LRC).
        val lrc = """
            [00:10.00]<00:10.00>Hello <00:12.50>world
            [00:11.00]<00:11.00>Next
        """.trimIndent()
        val parsed = LyricsUtils.parseLyrics(lrc)
        assertTrue(parsed.isNotEmpty())
        parsed.forEach { entry ->
            entry.words?.forEach { word ->
                assertTrue(
                    "Word '${word.text}' has inverted interval: ${word.startTime}..${word.endTime}",
                    word.endTime >= word.startTime,
                )
            }
        }
    }

    @Test
    fun blurredBackdropCropSizeHandlesNonFiniteAndZeroDimensionsSafely() {
        assertEquals(1 to 1, cropSize(0, 0, Float.NaN))
        assertEquals(1 to 1, cropSize(0, 100, 1.5f))
        assertEquals(100 to 100, cropSize(100, 100, Float.NaN))
        assertEquals(100 to 100, cropSize(100, 100, Float.POSITIVE_INFINITY))
        assertEquals(100 to 100, cropSize(100, 100, 0f))
        assertEquals(100 to 100, cropSize(100, 100, -1f))
    }
}
