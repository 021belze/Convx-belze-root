package com.convx.music.cast

import android.content.Context
import androidx.mediarouter.media.MediaRouteSelector
import com.convx.music.BuildConfig
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.MediaIntentReceiver
import com.google.android.gms.cast.framework.media.NotificationOptions

/**
 * Single source of truth for Google Cast Receiver App ID & route selector across GMS classes.
 * Safely falls back to Google's Default Media Receiver until `LOOPIN_CAST_APP_ID` is configured.
 */
object LoopinCastConfig {
    fun receiverAppId(): String = resolveReceiverAppId(
        configuredId = BuildConfig.LOOPIN_CAST_APP_ID,
        defaultReceiverId = CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID,
    )

    fun isCustomReceiverConfigured(): Boolean = isCustomCastReceiverConfigured(
        configuredId = BuildConfig.LOOPIN_CAST_APP_ID,
        defaultReceiverId = CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID,
    )

    fun buildCastRouteSelector(): MediaRouteSelector = MediaRouteSelector.Builder()
        .addControlCategory(CastMediaControlIntent.categoryForCast(receiverAppId()))
        .build()
}

/**
 * CastOptionsProvider for Google Cast integration.
 * This class provides the Cast options for the app.
 */
class CastOptionsProvider : OptionsProvider {

    override fun getCastOptions(context: Context): CastOptions {
        val notificationOptions = NotificationOptions.Builder()
            .setActions(
                listOf(
                    MediaIntentReceiver.ACTION_SKIP_PREV,
                    MediaIntentReceiver.ACTION_TOGGLE_PLAYBACK,
                    MediaIntentReceiver.ACTION_SKIP_NEXT,
                    MediaIntentReceiver.ACTION_STOP_CASTING
                ),
                intArrayOf(1, 2) // Indices of actions for compact view
            )
            .build()

        val mediaOptions = CastMediaOptions.Builder()
            .setNotificationOptions(notificationOptions)
            .build()

        return CastOptions.Builder()
            .setReceiverApplicationId(LoopinCastConfig.receiverAppId())
            .setCastMediaOptions(mediaOptions)
            .setStopReceiverApplicationWhenEndingSession(true)
            .build()
    }

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? {
        return null
    }
}
