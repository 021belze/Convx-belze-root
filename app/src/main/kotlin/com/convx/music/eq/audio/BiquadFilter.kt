package com.convx.music.eq.audio

import com.convx.music.eq.data.FilterType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Biquad filter implementation for EQ
 * Supports peaking (PK), low-shelf (LSC), high-shelf (HSC), low-pass (LPQ), and high-pass (HPQ) filters
 * Based on Robert Bristow-Johnson's Audio EQ Cookbook
 */
class BiquadFilter(
    private var sampleRate: Int,
    private var frequency: Double,
    private var gain: Double,
    private var q: Double = 1.41,
    private var filterType: FilterType = FilterType.PK
) {
    private data class Coeffs(
        val b0: Double = 1.0,
        val b1: Double = 0.0,
        val b2: Double = 0.0,
        val a1: Double = 0.0,
        val a2: Double = 0.0,
    )

    // Atomic coefficient snapshot published on updates and read lock-free on the audio thread.
    @Volatile
    private var coeffs = Coeffs()

    // State variables for filtering (per channel)
    private var x1L = 0.0
    private var x2L = 0.0
    private var y1L = 0.0
    private var y2L = 0.0

    private var x1R = 0.0
    private var x2R = 0.0
    private var y1R = 0.0
    private var y2R = 0.0

    init {
        calculateCoefficients()
    }

    /**
     * Updates parameters in-place without resetting delay-line state, avoiding audible clicks
     * while dragging EQ sliders.
     */
    @Synchronized
    fun updateParameters(
        sampleRate: Int,
        frequency: Double,
        gain: Double,
        q: Double = 1.41,
        filterType: FilterType = FilterType.PK,
    ) {
        this.sampleRate = sampleRate
        this.frequency = frequency
        this.gain = gain
        this.q = q
        this.filterType = filterType
        calculateCoefficients()
    }

    private fun setPassthrough() {
        coeffs = Coeffs()
    }

    private fun normalize(rawB0: Double, rawB1: Double, rawB2: Double, rawA0: Double, rawA1: Double, rawA2: Double) {
        if (rawA0 == 0.0 || !rawA0.isFinite()) {
            setPassthrough()
            return
        }
        val nb0 = rawB0 / rawA0
        val nb1 = rawB1 / rawA0
        val nb2 = rawB2 / rawA0
        val na1 = rawA1 / rawA0
        val na2 = rawA2 / rawA0
        if (!nb0.isFinite() || !nb1.isFinite() || !nb2.isFinite() || !na1.isFinite() || !na2.isFinite()) {
            setPassthrough()
            return
        }
        coeffs = Coeffs(b0 = nb0, b1 = nb1, b2 = nb2, a1 = na1, a2 = na2)
    }

    /**
     * Calculate biquad filter coefficients based on filter type
     * Based on Robert Bristow-Johnson's Audio EQ Cookbook
     */
    private fun calculateCoefficients() {
        if (sampleRate <= 0 ||
            !frequency.isFinite() ||
            !gain.isFinite() ||
            !q.isFinite() ||
            frequency < 1.0 ||
            frequency >= sampleRate * 0.499 ||
            q <= 0.0
        ) {
            setPassthrough()
            return
        }
        when (filterType) {
            FilterType.PK -> calculatePeakingCoefficients()
            FilterType.LSC -> calculateLowShelfCoefficients()
            FilterType.HSC -> calculateHighShelfCoefficients()
            FilterType.LPQ -> calculateLowPassCoefficients()
            FilterType.HPQ -> calculateHighPassCoefficients()
        }
    }

    /**
     * Calculate peaking EQ coefficients (PK)
     * Boosts or cuts around a center frequency
     */
    private fun calculatePeakingCoefficients() {
        val clampedGain = gain.coerceIn(-48.0, 48.0)
        val A = 10.0.pow(clampedGain / 40.0)
        val omega = 2.0 * PI * frequency / sampleRate
        val sinOmega = sin(omega)
        val cosOmega = cos(omega)
        val alpha = sinOmega / (2.0 * q)

        normalize(
            rawB0 = 1.0 + alpha * A,
            rawB1 = -2.0 * cosOmega,
            rawB2 = 1.0 - alpha * A,
            rawA0 = 1.0 + alpha / A,
            rawA1 = -2.0 * cosOmega,
            rawA2 = 1.0 - alpha / A,
        )
    }

    /**
     * Calculate low-shelf coefficients (LSC)
     * Boosts or cuts frequencies below the cutoff frequency
     */
    private fun calculateLowShelfCoefficients() {
        val clampedGain = gain.coerceIn(-48.0, 48.0)
        val A = sqrt(10.0.pow(clampedGain / 20.0))
        val omega = 2.0 * PI * frequency / sampleRate
        val sinOmega = sin(omega)
        val cosOmega = cos(omega)
        val alpha = sinOmega / (2.0 * q)
        val sqrtA = sqrt(A)

        val aPlusOne = A + 1.0
        val aMinusOne = A - 1.0
        val twoSqrtAAlpha = 2.0 * sqrtA * alpha

        normalize(
            rawB0 = A * (aPlusOne - aMinusOne * cosOmega + twoSqrtAAlpha),
            rawB1 = 2.0 * A * (aMinusOne - aPlusOne * cosOmega),
            rawB2 = A * (aPlusOne - aMinusOne * cosOmega - twoSqrtAAlpha),
            rawA0 = aPlusOne + aMinusOne * cosOmega + twoSqrtAAlpha,
            rawA1 = -2.0 * (aMinusOne + aPlusOne * cosOmega),
            rawA2 = aPlusOne + aMinusOne * cosOmega - twoSqrtAAlpha,
        )
    }

    /**
     * Calculate high-shelf coefficients (HSC)
     * Boosts or cuts frequencies above the cutoff frequency
     */
    private fun calculateHighShelfCoefficients() {
        val clampedGain = gain.coerceIn(-48.0, 48.0)
        val A = sqrt(10.0.pow(clampedGain / 20.0))
        val omega = 2.0 * PI * frequency / sampleRate
        val sinOmega = sin(omega)
        val cosOmega = cos(omega)
        val alpha = sinOmega / (2.0 * q)
        val sqrtA = sqrt(A)

        val aPlusOne = A + 1.0
        val aMinusOne = A - 1.0
        val twoSqrtAAlpha = 2.0 * sqrtA * alpha

        normalize(
            rawB0 = A * (aPlusOne + aMinusOne * cosOmega + twoSqrtAAlpha),
            rawB1 = -2.0 * A * (aMinusOne + aPlusOne * cosOmega),
            rawB2 = A * (aPlusOne + aMinusOne * cosOmega - twoSqrtAAlpha),
            rawA0 = aPlusOne - aMinusOne * cosOmega + twoSqrtAAlpha,
            rawA1 = 2.0 * (aMinusOne - aPlusOne * cosOmega),
            rawA2 = aPlusOne - aMinusOne * cosOmega - twoSqrtAAlpha,
        )
    }

    private fun calculateLowPassCoefficients() {
        val omega = 2.0 * PI * frequency / sampleRate
        val cosOmega = cos(omega)
        val alpha = sin(omega) / (2.0 * q)

        val rawB0 = (1.0 - cosOmega) / 2.0
        normalize(
            rawB0 = rawB0,
            rawB1 = 1.0 - cosOmega,
            rawB2 = rawB0,
            rawA0 = 1.0 + alpha,
            rawA1 = -2.0 * cosOmega,
            rawA2 = 1.0 - alpha,
        )
    }

    private fun calculateHighPassCoefficients() {
        val omega = 2.0 * PI * frequency / sampleRate
        val cosOmega = cos(omega)
        val alpha = sin(omega) / (2.0 * q)

        val rawB0 = (1.0 + cosOmega) / 2.0
        normalize(
            rawB0 = rawB0,
            rawB1 = -(1.0 + cosOmega),
            rawB2 = rawB0,
            rawA0 = 1.0 + alpha,
            rawA1 = -2.0 * cosOmega,
            rawA2 = 1.0 - alpha,
        )
    }

    private fun resetLeftState() {
        x1L = 0.0
        x2L = 0.0
        y1L = 0.0
        y2L = 0.0
    }

    private fun resetRightState() {
        x1R = 0.0
        x2R = 0.0
        y1R = 0.0
        y2R = 0.0
    }

    /**
     * Process a single sample (mono)
     */
    fun processSample(input: Double): Double = processLeft(input)

    /**
     * Process a single left-channel sample without allocating a Pair.
     */
    fun processLeft(input: Double): Double {
        if (!input.isFinite()) {
            resetLeftState()
            return 0.0
        }
        val c = coeffs
        val output = c.b0 * input + c.b1 * x1L + c.b2 * x2L - c.a1 * y1L - c.a2 * y2L
        if (!output.isFinite()) {
            resetLeftState()
            return input
        }
        x2L = x1L
        x1L = input
        y2L = y1L
        y1L = output
        return output
    }

    /**
     * Process a single right-channel sample without allocating a Pair.
     */
    fun processRight(input: Double): Double {
        if (!input.isFinite()) {
            resetRightState()
            return 0.0
        }
        val c = coeffs
        val output = c.b0 * input + c.b1 * x1R + c.b2 * x2R - c.a1 * y1R - c.a2 * y2R
        if (!output.isFinite()) {
            resetRightState()
            return input
        }
        x2R = x1R
        x1R = input
        y2R = y1R
        y1R = output
        return output
    }

    /**
     * Process stereo samples (left and right channels)
     */
    fun processStereo(inputLeft: Double, inputRight: Double): Pair<Double, Double> =
        Pair(processLeft(inputLeft), processRight(inputRight))

    /**
     * Reset filter state (clears history)
     */
    fun reset() {
        resetLeftState()
        resetRightState()
    }
}