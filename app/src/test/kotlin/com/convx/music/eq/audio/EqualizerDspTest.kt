package com.convx.music.eq.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.convx.music.eq.data.FilterType
import com.convx.music.eq.data.ParametricEQ
import com.convx.music.eq.data.ParametricEQBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class EqualizerDspTest {

    @Test
    fun processLeftAndRightMatchProcessStereoExactly() {
        val filterStereo = BiquadFilter(
            sampleRate = 48_000,
            frequency = 1_000.0,
            gain = 6.0,
            q = 1.41,
            filterType = FilterType.PK,
        )
        val filterUnboxed = BiquadFilter(
            sampleRate = 48_000,
            frequency = 1_000.0,
            gain = 6.0,
            q = 1.41,
            filterType = FilterType.PK,
        )

        val samples = listOf(0.25 to -0.5, -0.4 to 0.75, 0.9 to 0.1, -0.15 to -0.8)
        for ((left, right) in samples) {
            val (expectedL, expectedR) = filterStereo.processStereo(left, right)
            val actualL = filterUnboxed.processLeft(left)
            val actualR = filterUnboxed.processRight(right)
            assertEquals(expectedL, actualL, 1e-12)
            assertEquals(expectedR, actualR, 1e-12)
        }
    }

    @Test
    fun recalculatesFiltersWhenSampleRateChangesToHiResAndReusesBuffer() {
        val processor = CustomEqualizerAudioProcessor()
        val profile = ParametricEQ(
            preamp = -3.0,
            bands = listOf(
                ParametricEQBand(frequency = 1_000.0, gain = 4.0, q = 1.41, filterType = FilterType.PK),
                // Above 44.1kHz Nyquist (22,050 Hz), valid only after switching to 96kHz.
                ParametricEQBand(frequency = 30_000.0, gain = 6.0, q = 1.41, filterType = FilterType.HSC),
            ),
        )
        processor.applyProfile(profile)

        processor.configure(AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        assertTrue(processor.isEnabled())

        val buf1 = makeStereoPcmBuffer(sampleCount = 64)
        processor.queueInput(buf1)
        val out1 = processor.getOutput()
        assertEquals(128, out1.remaining())

        // Switch track to 96kHz Hi-Res; gapless staging takes effect on flush().
        processor.configure(AudioProcessor.AudioFormat(96_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        assertTrue(processor.isEnabled())

        val buf2 = makeStereoPcmBuffer(sampleCount = 64)
        processor.queueInput(buf2)
        val out2 = processor.getOutput()
        assertEquals(128, out2.remaining())
        // Reused internal direct ByteBuffer instance for same-sized frames.
        assertTrue(out1 === out2)

        var nonZero = false
        while (out2.remaining() >= 2) {
            if (abs(out2.getShort().toInt()) > 0) {
                nonZero = true
            }
        }
        assertTrue(nonZero)
    }

    @Test
    fun gaplessConfigurePreservesCurrentFormatUntilFlushAndHandlesUnsupportedTransition() {
        val processor = CustomEqualizerAudioProcessor()
        val profile = ParametricEQ(
            preamp = 0.0,
            bands = listOf(ParametricEQBand(frequency = 1_000.0, gain = 4.0, q = 1.41, filterType = FilterType.PK)),
        )
        processor.applyProfile(profile)

        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        // Pre-configure next track as 24-bit 96kHz mono without flushing yet:
        processor.configure(AudioProcessor.AudioFormat(96_000, 1, C.ENCODING_PCM_24BIT))

        // Remaining Track A buffer (2ch 16-bit = 4 bytes/frame) must still drain cleanly without underflow.
        val tailA = makeStereoPcmBuffer(sampleCount = 32)
        processor.queueInput(tailA)
        val drainedA = processor.getOutput()
        assertEquals(64, drainedA.remaining())

        // Promote Track B on flush, then feed 24-bit 3-byte mono samples (20 frames = 60 bytes).
        processor.flush()
        val trackB = ByteBuffer.allocateDirect(60).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(20) { i ->
                val v = if (i % 2 == 0) 200_000 else -200_000
                put((v and 0xFF).toByte())
                put(((v shr 8) and 0xFF).toByte())
                put(((v shr 16) and 0xFF).toByte())
            }
            flip()
        }
        processor.queueInput(trackB)
        assertEquals(60, processor.getOutput().remaining())

        // Pre-configure next track as unsupported 6-channel PCM -> flush must clear active format cleanly.
        val cfgUnsupported = processor.configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, cfgUnsupported)
        processor.flush()
        assertFalse(processor.isEnabled())
    }

    @Test
    fun biquadFilterGuardsInvalidParamsImplementsLpqHpqAndResetsNaN() {
        val nanFilter = BiquadFilter(48_000, Double.NaN, 6.0, 1.0, FilterType.PK)
        assertEquals(0.25, nanFilter.processLeft(0.25), 1e-12)

        val nyquistFilter = BiquadFilter(48_000, 24_000.0, 6.0, 1.0, FilterType.PK)
        assertEquals(-0.4, nyquistFilter.processLeft(-0.4), 1e-12)

        val badRateFilter = BiquadFilter(0, 1_000.0, 6.0, 1.0, FilterType.PK)
        assertEquals(0.7, badRateFilter.processLeft(0.7), 1e-12)

        // NaN input resets delay state cleanly
        val pk = BiquadFilter(48_000, 1_000.0, 6.0, 1.41, FilterType.PK)
        assertEquals(0.0, pk.processLeft(Double.NaN), 1e-12)
        val recovered = pk.processLeft(0.5)
        assertTrue(recovered.isFinite() && abs(recovered) > 0.0)

        // LPQ passes low frequencies and attenuates high frequencies
        val lpq = BiquadFilter(48_000, 1_000.0, 0.0, 0.707, FilterType.LPQ)
        var lowEnergyLpq = 0.0
        var highEnergyLpq = 0.0
        repeat(480) { n ->
            val lowSample = sin(2.0 * PI * 100.0 * n / 48_000.0)
            lowEnergyLpq += abs(lpq.processLeft(lowSample))
            val highSample = sin(2.0 * PI * 15_000.0 * n / 48_000.0)
            highEnergyLpq += abs(lpq.processRight(highSample))
        }
        assertTrue(lowEnergyLpq > highEnergyLpq * 4.0)

        // HPQ passes high frequencies and attenuates low frequencies
        val hpq = BiquadFilter(48_000, 3_000.0, 0.0, 0.707, FilterType.HPQ)
        var lowEnergyHpq = 0.0
        var highEnergyHpq = 0.0
        repeat(480) { n ->
            val lowSample = sin(2.0 * PI * 100.0 * n / 48_000.0)
            lowEnergyHpq += abs(hpq.processLeft(lowSample))
            val highSample = sin(2.0 * PI * 15_000.0 * n / 48_000.0)
            highEnergyHpq += abs(hpq.processRight(highSample))
        }
        assertTrue(highEnergyHpq > lowEnergyHpq * 4.0)

        // updateParameters keeps filter state instead of zeroing history
        val continuous = BiquadFilter(48_000, 1_000.0, 6.0, 1.0, FilterType.PK)
        continuous.processLeft(0.8)
        continuous.updateParameters(48_000, 1_200.0, 6.0, 1.0, FilterType.PK)
        val afterUpdate = continuous.processLeft(0.0)
        assertTrue(abs(afterUpdate) > 1e-4)
    }

    @Test
    fun processesFloatPcmWithoutTruncation() {
        val processor = CustomEqualizerAudioProcessor()
        processor.applyProfile(
            ParametricEQ(
                preamp = 0.0,
                bands = listOf(ParametricEQBand(1_000.0, 6.0, 1.41, FilterType.PK)),
            )
        )
        processor.configure(AudioProcessor.AudioFormat(96_000, 2, C.ENCODING_PCM_FLOAT))
        val input = ByteBuffer.allocateDirect(16 * 8).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(16) {
                putFloat(0.25f)
                putFloat(-0.25f)
            }
            flip()
        }
        processor.queueInput(input)
        val out = processor.getOutput().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16 * 8, out.remaining())
        val firstSample = out.float
        assertTrue(firstSample.isFinite() && abs(firstSample) > 0f)
    }

    @Test
    fun concurrentBiquadUpdatesYieldFiniteOutputsAndPreampOnlyProfileIsNotBypassed() {
        val filter = BiquadFilter(48_000, 1_000.0, 6.0, 1.41, FilterType.PK)
        val errors = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val writerReady = java.util.concurrent.CountDownLatch(1)
        val startGate = java.util.concurrent.CountDownLatch(1)
        val writer = Thread {
            writerReady.countDown()
            startGate.await()
            runCatching {
                for (i in 0 until 4_000) {
                    val freq = 1_000.0 + (i % 8) * 150.0
                    val gain = ((i % 13) - 6).toDouble()
                    filter.updateParameters(48_000, freq, gain, 1.41, FilterType.PK)
                }
            }.onFailure { errors.compareAndSet(null, it) }
        }
        writer.start()
        assertTrue(writerReady.await(2, java.util.concurrent.TimeUnit.SECONDS))
        startGate.countDown()
        var modifiedCount = 0
        for (i in 0 until 20_000) {
            val inL = sin(2.0 * PI * 1_000.0 * i / 48_000.0) * 0.25
            val inR = sin(2.0 * PI * 2_000.0 * i / 48_000.0) * 0.25
            val l = filter.processLeft(inL)
            val r = filter.processRight(inR)
            assertTrue("Non-finite left sample at $i", l.isFinite())
            assertTrue("Non-finite right sample at $i", r.isFinite())
            assertTrue("Exploding left sample $l at $i", abs(l) < 10.0)
            assertTrue("Exploding right sample $r at $i", abs(r) < 10.0)
            if (abs(l - inL) > 1e-4 || abs(r - inR) > 1e-4) {
                modifiedCount++
            }
        }
        writer.join(5_000)
        assertFalse("Writer thread did not finish in time", writer.isAlive)
        assertEquals(null, errors.get())
        assertTrue("Expected real filtered samples, got $modifiedCount", modifiedCount > 100)

        // Preamp-only profile (0 filter bands, -6 dB preamp) must still attenuate (~0.5x) instead of bypassing.
        val processor = CustomEqualizerAudioProcessor()
        processor.applyProfile(ParametricEQ(preamp = -6.0, bands = emptyList()))
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        val input = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).apply {
            repeat(8) {
                putShort(16_000)
                putShort(-16_000)
            }
            flip()
        }
        processor.queueInput(input)
        val out = processor.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(8 * 4, out.remaining())
        val firstLeft = abs(out.short.toInt())
        val firstRight = abs(out.short.toInt())
        assertTrue("Expected attenuated left (~8000), got $firstLeft", firstLeft in 7_500..8_500)
        assertTrue("Expected attenuated right (~8000), got $firstRight", firstRight in 7_500..8_500)
    }

    private fun makeStereoPcmBuffer(sampleCount: Int): ByteBuffer =
        ByteBuffer.allocateDirect(sampleCount * 2).order(ByteOrder.nativeOrder()).apply {
            for (i in 0 until sampleCount) {
                putShort(if (i % 4 < 2) 8_000 else -8_000)
            }
            flip()
        }
}
