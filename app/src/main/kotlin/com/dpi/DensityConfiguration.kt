package com.dpi

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.util.DisplayMetrics
import timber.log.Timber
import kotlin.math.abs

/**
 * Configuration class for adjusting screen density dynamically.
 * Applies density scaling to the entire application and maintains it across activity lifecycle events.
 */
internal class DensityConfiguration(
    @Volatile private var densityScale: Float
) : ActivityLifecycleManager() {

    private var originalDensityDpi: Int = 0

    /**
     * Applies the density scaling to the application context.
     * This method should be called once during initialization.
     */
    @SuppressLint("LogNotTimber")
    fun applyDensityScaling(context: Context) {
        try {
            val resources = context.resources
            val config = Configuration(resources.configuration)
            if (originalDensityDpi <= 0) {
                originalDensityDpi = config.densityDpi
            }
            registerWith(context)
            if (densityScale == 1.0f) return
            updateDensityDpi(config, resources)
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Failed to apply configuration")
        }
    }

    fun updateScale(context: Context, newScale: Float) {
        val clamped = newScale.coerceIn(0.55f, 1.25f)
        densityScale = clamped
        if (originalDensityDpi <= 0) {
            originalDensityDpi = context.resources.configuration.densityDpi
        }
        registerWith(context)
        runCatching {
            val resources = context.resources
            updateDensityDpi(Configuration(resources.configuration), resources)
            val appResources = context.applicationContext?.resources
            if (appResources != null && appResources !== resources) {
                updateDensityDpi(Configuration(appResources.configuration), appResources)
            }
        }
    }

    /**
     * Updates the density DPI in the configuration and applies it to resources.
     */
    private fun updateDensityDpi(config: Configuration, resources: Resources) {
        val base = if (originalDensityDpi > 0) originalDensityDpi else config.densityDpi
        if (base <= 0) return
        val newDensityDpi = DensityScaler.computeScaledDensityDpi(base, densityScale)
        val expectedDensity = newDensityDpi / 160f
        val dpiMatches = resources.configuration.densityDpi == newDensityDpi &&
            abs(resources.displayMetrics.density - expectedDensity) < 0.001f
        if (densityScale == 1.0f && dpiMatches) {
            return
        }
        val newWidthDp = DensityScaler.computeScaledDpDimension(resources.displayMetrics.widthPixels, expectedDensity)
        val newHeightDp = DensityScaler.computeScaledDpDimension(resources.displayMetrics.heightPixels, expectedDensity)
        val newSmallestDp = if (newWidthDp > 0 && newHeightDp > 0) minOf(newWidthDp, newHeightDp) else 0
        if (dpiMatches &&
            (newWidthDp <= 0 || resources.configuration.screenWidthDp == newWidthDp) &&
            (newHeightDp <= 0 || resources.configuration.screenHeightDp == newHeightDp) &&
            (newSmallestDp <= 0 || resources.configuration.smallestScreenWidthDp == newSmallestDp)
        ) {
            return
        }
        val updatedConfig = Configuration(config).apply {
            densityDpi = newDensityDpi
            if (newWidthDp > 0) screenWidthDp = newWidthDp
            if (newHeightDp > 0) screenHeightDp = newHeightDp
            if (newSmallestDp > 0) smallestScreenWidthDp = newSmallestDp
        }
        val updatedMetrics = DisplayMetrics().apply {
            setTo(resources.displayMetrics)
            densityDpi = newDensityDpi
            density = expectedDensity
            scaledDensity = expectedDensity * (updatedConfig.fontScale.takeIf { it > 0f } ?: 1f)
        }
        Timber.tag(TAG).i("Updated densityDpi to: $newDensityDpi")
        @Suppress("DEPRECATION")
        resources.updateConfiguration(updatedConfig, updatedMetrics)
    }

    override fun onAppConfigurationChanged(application: Application, newConfig: Configuration) {
        originalDensityDpi = DensityScaler.resolveOriginalDensityDpi(
            originalDensityDpi,
            newConfig.densityDpi,
            densityScale,
        )
        if (densityScale != 1.0f) {
            runCatching { updateDensityDpi(newConfig, application.resources) }
        }
    }

    fun applyToActivityConfig(activity: Activity, newConfig: Configuration) {
        originalDensityDpi = DensityScaler.resolveOriginalDensityDpi(
            originalDensityDpi,
            newConfig.densityDpi,
            densityScale,
        )
        val base = if (originalDensityDpi > 0) originalDensityDpi else newConfig.densityDpi
        if (base <= 0) return
        val targetDpi = DensityScaler.computeScaledDensityDpi(base, densityScale)
        if (densityScale != 1.0f) {
            newConfig.densityDpi = targetDpi
            val expectedDensity = targetDpi / 160f
            val metrics = activity.resources.displayMetrics
            val scaledW = DensityScaler.computeScaledDpDimension(metrics.widthPixels, expectedDensity)
            val scaledH = DensityScaler.computeScaledDpDimension(metrics.heightPixels, expectedDensity)
            if (scaledW > 0) newConfig.screenWidthDp = scaledW
            if (scaledH > 0) newConfig.screenHeightDp = scaledH
            if (scaledW > 0 && scaledH > 0) newConfig.smallestScreenWidthDp = minOf(scaledW, scaledH)
        }
        runCatching { updateDensityDpi(newConfig, activity.resources) }
    }

    fun scaledDensityOrNull(): Float? {
        if (densityScale == 1.0f || originalDensityDpi <= 0) return null
        return DensityScaler.computeScaledDensityDpi(originalDensityDpi, densityScale) / 160f
    }

    /**
     * Reapply density scaling when an activity is created.
     */
    override fun onActivityCreated(activity: Activity) {
        applyDensityToActivity(activity)
    }

    /**
     * Reapply density scaling when an activity is resumed.
     */
    override fun onActivityResumed(activity: Activity) {
        applyDensityToActivity(activity)
    }

    /**
     * Reapply density scaling when an activity is started.
     */
    override fun onActivityStarted(activity: Activity) {
        applyDensityToActivity(activity)
    }

    /**
     * Applies the density configuration to a specific activity's resources.
     */
    private fun applyDensityToActivity(activity: Activity) {
        try {
            updateDensityDpi(Configuration(activity.resources.configuration), activity.resources)
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Failed to update density for activity")
        }
    }

    companion object {
        private val TAG = DensityConfiguration::class.java.simpleName
    }
}
