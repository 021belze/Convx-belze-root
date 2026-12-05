package com.convx.music.eq.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.convx.music.eq.data.ParametricEQ
import com.convx.music.eq.data.ParametricEQBand
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Custom audio processor for ExoPlayer that applies parametric EQ using biquad filters.
 * Extends [BaseAudioProcessor] so gapless format changes are staged in [onConfigure]
 * and promoted safely in [onFlush] after the previous track finishes draining.
 */
@UnstableApi
class CustomEqualizerAudioProcessor : BaseAudioProcessor() {

    private data class EqState(
        val enabled: Boolean = false,
        val preampGain: Double = 1.0,
        val sampleRate: Int = 0,
        val filters: List<BiquadFilter> = emptyList(),
    )

    private var activeFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var pendingFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var hasPendingFormat = false

    @Volatile
    private var sampleRate = 0
    private var channelCount = 0
    private var encoding = C.ENCODING_INVALID
    private var bytesPerSample = 0
    private var isBigEndian = false

    @Volatile
    private var eqState = EqState()

    @Volatile
    private var activeProfile: ParametricEQ? = null

    companion object {
        private const val TAG = "CustomEqualizerAudioProcessor"
    }

    @Synchronized
    fun applyProfile(parametricEQ: ParametricEQ) {
        activeProfile = parametricEQ
        val sr = sampleRate
        if (sr <= 0) {
            Timber.tag(TAG).d("Audio processor not configured yet. Stored profile for ${parametricEQ.bands.size} bands")
            return
        }
        eqState = buildOrUpdateEqState(sr, parametricEQ, eqState)
        Timber.tag(TAG).d("Applied EQ profile with ${eqState.filters.size} bands and ${parametricEQ.preamp} dB preamp")
    }

    @Synchronized
    fun disable() {
        activeProfile = null
        eqState = EqState()
        Timber.tag(TAG).d("Equalizer disabled")
    }

    fun isEnabled(): Boolean = eqState.enabled

    private fun validBandsForRate(rate: Int, bands: List<ParametricEQBand>): List<ParametricEQBand> {
        if (rate <= 0) return emptyList()
        return bands.filter { band ->
            band.enabled &&
                band.frequency.isFinite() &&
                band.gain.isFinite() &&
                band.q.isFinite() &&
                band.frequency >= 1.0 &&
                band.frequency < rate * 0.499 &&
                band.q > 0.0
        }
    }

    private fun buildOrUpdateEqState(rate: Int, profile: ParametricEQ, current: EqState): EqState {
        val safePreamp = if (profile.preamp.isFinite()) profile.preamp.coerceIn(-36.0, 24.0) else 0.0
        val gain = 10.0.pow(safePreamp / 20.0)
        val validBands = validBandsForRate(rate, profile.bands)

        if (current.enabled && current.sampleRate == rate && current.filters.size == validBands.size) {
            if (gain < current.preampGain) {
                eqState = current.copy(preampGain = gain)
            }
            current.filters.forEachIndexed { index, filter ->
                val band = validBands[index]
                filter.updateParameters(
                    sampleRate = rate,
                    frequency = band.frequency,
                    gain = band.gain,
                    q = band.q,
                    filterType = band.filterType,
                )
            }
            return EqState(enabled = true, preampGain = gain, sampleRate = rate, filters = current.filters)
        }

        val built = validBands.map { band ->
            BiquadFilter(
                sampleRate = rate,
                frequency = band.frequency,
                gain = band.gain,
                q = band.q,
                filterType = band.filterType,
            )
        }
        return EqState(enabled = true, preampGain = gain, sampleRate = rate, filters = built)
    }

    private fun formatMeta(encoding: Int): Pair<Int, Boolean> = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2 to false
        C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2 to true
        C.ENCODING_PCM_24BIT -> 3 to false
        C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3 to true
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4 to false
        C.ENCODING_PCM_32BIT_BIG_ENDIAN -> 4 to true
        else -> 0 to false
    }

    @Synchronized
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val (bps, _) = formatMeta(inputAudioFormat.encoding)
        if (bps == 0 || inputAudioFormat.channelCount !in 1..2 || inputAudioFormat.sampleRate <= 0) {
            Timber.tag(TAG).w(
                "Unsupported format for EQ: sampleRate=${inputAudioFormat.sampleRate}, channels=${inputAudioFormat.channelCount}, encoding=${inputAudioFormat.encoding}. EQ will be bypassed."
            )
            pendingFormat = AudioProcessor.AudioFormat.NOT_SET
            hasPendingFormat = true
            return AudioProcessor.AudioFormat.NOT_SET
        }
        pendingFormat = inputAudioFormat
        hasPendingFormat = true
        if (activeFormat == AudioProcessor.AudioFormat.NOT_SET) {
            promoteFormatLocked(pendingFormat, resetFilterState = false)
            hasPendingFormat = false
        }
        return inputAudioFormat
    }

    @Synchronized
    override fun onFlush() {
        val target = if (hasPendingFormat) {
            hasPendingFormat = false
            pendingFormat
        } else {
            activeFormat
        }
        promoteFormatLocked(target, resetFilterState = true)
    }

    @Synchronized
    override fun onReset() {
        activeFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingFormat = AudioProcessor.AudioFormat.NOT_SET
        hasPendingFormat = false
        sampleRate = 0
        channelCount = 0
        encoding = C.ENCODING_INVALID
        bytesPerSample = 0
        isBigEndian = false
        eqState = EqState()
    }

    private fun promoteFormatLocked(format: AudioProcessor.AudioFormat, resetFilterState: Boolean) {
        if (format == AudioProcessor.AudioFormat.NOT_SET) {
            activeFormat = AudioProcessor.AudioFormat.NOT_SET
            sampleRate = 0
            channelCount = 0
            encoding = C.ENCODING_INVALID
            bytesPerSample = 0
            isBigEndian = false
            eqState = EqState()
            return
        }
        val (bps, bigEndian) = formatMeta(format.encoding)
        val rateChanged = sampleRate != format.sampleRate
        activeFormat = format
        sampleRate = format.sampleRate
        channelCount = format.channelCount
        encoding = format.encoding
        bytesPerSample = bps
        isBigEndian = bigEndian

        val profile = activeProfile
        if (profile != null && (rateChanged || !eqState.enabled)) {
            eqState = buildOrUpdateEqState(sampleRate, profile, eqState)
        } else if (resetFilterState) {
            eqState.filters.forEach { it.reset() }
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val output = replaceOutputBuffer(remaining)
        val state = eqState
        val activeEncoding = encoding
        val activeChannels = channelCount
        val activeBps = bytesPerSample

        if (!state.enabled || (state.filters.isEmpty() && state.preampGain == 1.0) || activeBps <= 0 || activeChannels !in 1..2) {
            output.put(inputBuffer)
            output.flip()
            return
        }

        val previousInputOrder = inputBuffer.order()
        val previousOutputOrder = output.order()
        val pcmOrder = if (isBigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
        inputBuffer.order(pcmOrder)
        output.order(pcmOrder)
        try {
            processAudioBuffer(inputBuffer, output, state, activeEncoding, activeChannels, activeBps)
        } finally {
            inputBuffer.order(previousInputOrder)
            output.order(previousOutputOrder)
        }
        output.flip()
    }

    private fun processAudioBuffer(
        input: ByteBuffer,
        output: ByteBuffer,
        state: EqState,
        activeEncoding: Int,
        activeChannels: Int,
        activeBps: Int,
    ) {
        val frameSize = activeBps * activeChannels
        val frameCount = input.remaining() / frameSize
        val filters = state.filters
        val preamp = state.preampGain

        when (activeChannels) {
            1 -> repeat(frameCount) {
                var processed = readNormalizedSample(input, activeEncoding)
                for (i in filters.indices) {
                    processed = filters[i].processSample(processed)
                }
                writeNormalizedSample(output, activeEncoding, processed * preamp)
            }
            2 -> repeat(frameCount) {
                var processedLeft = readNormalizedSample(input, activeEncoding)
                var processedRight = readNormalizedSample(input, activeEncoding)
                for (i in filters.indices) {
                    val filter = filters[i]
                    processedLeft = filter.processLeft(processedLeft)
                    processedRight = filter.processRight(processedRight)
                }
                writeNormalizedSample(output, activeEncoding, processedLeft * preamp)
                writeNormalizedSample(output, activeEncoding, processedRight * preamp)
            }
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
    }

    private fun readNormalizedSample(input: ByteBuffer, activeEncoding: Int): Double = when (activeEncoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> input.short.toDouble() / 32768.0
        C.ENCODING_PCM_24BIT -> {
            val b0 = input.get().toInt() and 0xFF
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt()
            ((b2 shl 16) or (b1 shl 8) or b0).toDouble() / 8388608.0
        }
        C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
            val b0 = input.get().toInt()
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt() and 0xFF
            ((b0 shl 16) or (b1 shl 8) or b2).toDouble() / 8388608.0
        }
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> input.int.toDouble() / 2147483648.0
        C.ENCODING_PCM_FLOAT -> input.float.toDouble()
        else -> 0.0
    }

    private fun writeNormalizedSample(output: ByteBuffer, activeEncoding: Int, value: Double) {
        when (activeEncoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> {
                output.putShort((value * 32768.0).coerceIn(-32768.0, 32767.0).toInt().toShort())
            }
            C.ENCODING_PCM_24BIT -> {
                val v = (value.coerceIn(-1.0, 1.0) * 8388607.0).roundToInt().coerceIn(-8388608, 8388607)
                output.put((v and 0xFF).toByte())
                output.put(((v shr 8) and 0xFF).toByte())
                output.put(((v shr 16) and 0xFF).toByte())
            }
            C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
                val v = (value.coerceIn(-1.0, 1.0) * 8388607.0).roundToInt().coerceIn(-8388608, 8388607)
                output.put(((v shr 16) and 0xFF).toByte())
                output.put(((v shr 8) and 0xFF).toByte())
                output.put((v and 0xFF).toByte())
            }
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> {
                val clamped = value.coerceIn(-1.0, 1.0)
                val v = if (clamped >= 1.0) Int.MAX_VALUE else if (clamped <= -1.0) Int.MIN_VALUE else (clamped * 2147483647.0).roundToInt()
                output.putInt(v)
            }
            C.ENCODING_PCM_FLOAT -> {
                output.putFloat(value.coerceIn(-1.0, 1.0).toFloat())
            }
        }
    }
}
