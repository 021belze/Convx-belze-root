package com.dpi

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import timber.log.Timber
import kotlin.math.roundToInt

/**
 * DensityScaler - Main entry point for screen density scaling.
 *
 * Reads scale factor from user preferences with default of 1.0f (100% native).
 *
 * Supported scale factors:
 * - 1.0f (100%) - Native density (default)
 * - 0.75f (75%) - Compact
 * - 0.65f (65%) - Very Compact
 * - 0.55f (55%) - Ultra Compact
 */
class DensityScaler : BaseLifecycleContentProvider() {

    override fun onCreate(): Boolean {
        val context = context ?: return false
        val scaleFactor = getScaleFactorFromPreferences(context)
        val config = DensityConfiguration(scaleFactor)
        activeConfig = config
        config.applyDensityScaling(context)
        return true
    }

    companion object {
        private const val PREFS_NAME = "vivimusic_settings"
        private const val KEY_DENSITY_SCALE = "density_scale_factor"
        private const val DEFAULT_SCALE_FACTOR = 1.0f

        @Volatile
        private var activeConfig: DensityConfiguration? = null

        @Suppress("ApplySharedPref")
        fun syncScaleFactor(context: Context, scaleFactor: Float): Float {
            val clamped = scaleFactor.coerceIn(0.55f, 1.25f)
            runCatching {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putFloat(KEY_DENSITY_SCALE, clamped)
                    .commit()
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                activeConfig?.updateScale(context, clamped)
            } else {
                val appContext = context.applicationContext ?: context
                Handler(Looper.getMainLooper()).post {
                    activeConfig?.updateScale(appContext, clamped)
                }
            }
            return clamped
        }

        internal fun computeScaledDpDimension(pixels: Int, expectedDensity: Float): Int {
            if (pixels <= 0 || !expectedDensity.isFinite() || expectedDensity <= 0f) return 0
            return (pixels / expectedDensity).roundToInt().coerceAtLeast(1)
        }

        fun applyToActivityConfig(activity: Activity, newConfig: Configuration) {
            activeConfig?.applyToActivityConfig(activity, newConfig)
        }

        fun scaledDensityOrNull(): Float? = activeConfig?.scaledDensityOrNull()

        internal fun computeScaledDensityDpi(originalDpi: Int, scaleFactor: Float): Int {
            if (originalDpi <= 0) return originalDpi
            val clamped = scaleFactor.coerceIn(0.55f, 1.25f)
            return if (clamped == 1.0f) {
                originalDpi
            } else {
                (originalDpi * clamped).roundToInt().coerceAtLeast(120)
            }
        }

        internal fun resolveOriginalDensityDpi(
            currentOriginalDpi: Int,
            incomingDpi: Int,
            scaleFactor: Float,
        ): Int {
            if (incomingDpi <= 0) return currentOriginalDpi
            if (currentOriginalDpi <= 0) return incomingDpi
            val currentTarget = computeScaledDensityDpi(currentOriginalDpi, scaleFactor)
            return if (incomingDpi != currentTarget) incomingDpi else currentOriginalDpi
        }

        /**
         * Reads the density scale factor from SharedPreferences.
         * Uses SharedPreferences instead of DataStore for synchronous access during ContentProvider initialization.
         */
        private fun getScaleFactorFromPreferences(context: Context): Float {
            return try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.getFloat(KEY_DENSITY_SCALE, DEFAULT_SCALE_FACTOR)
            } catch (e: Exception) {
                Timber.tag("DensityScaler").w(e, "Failed to read scale factor from preferences")
                DEFAULT_SCALE_FACTOR
            }
        }
    }
}
