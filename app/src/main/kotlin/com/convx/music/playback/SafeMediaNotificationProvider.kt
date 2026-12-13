/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import android.app.ForegroundServiceStartNotAllowedException
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import timber.log.Timber

/** Returns true on Android 12+ when [t] is a platform ForegroundServiceStartNotAllowedException. */
internal fun isForegroundServiceStartNotAllowed(t: Throwable): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t is ForegroundServiceStartNotAllowedException

/**
 * Guards Media3's async notification-update delivery so a late artwork callback after
 * [isDestroyed] is dropped and an Android 12+/14+ [ForegroundServiceStartNotAllowedException]
 * is caught and routed to [onFgsDenied] instead of crashing the process on the Main Looper.
 */
internal fun deliverNotificationUpdateSafely(
    isDestroyed: () -> Boolean,
    deliver: () -> Unit,
    onFgsDenied: (Throwable) -> Unit,
    isFgsDenied: (Throwable) -> Boolean = ::isForegroundServiceStartNotAllowed,
) {
    if (isDestroyed()) return
    try {
        deliver()
    } catch (e: IllegalStateException) {
        if (isFgsDenied(e)) {
            onFgsDenied(e)
        } else {
            throw e
        }
    }
}

/**
 * Wraps [MediaNotification.Provider] (specifically Media3's [androidx.media3.session.DefaultMediaNotificationProvider])
 * to close the upstream Media3 1.7.1 gap where [MediaNotification.Provider.Callback.onNotificationChanged]
 * invoked from `OnBitmapLoadedFutureCallback.onSuccess` calls `MediaNotificationManager.startForeground()`
 * with no `try/catch` for [ForegroundServiceStartNotAllowedException].
 *
 * Ensuring invocation happens on [Looper.getMainLooper] guarantees that `MediaNotificationManager`'s
 * `Util.postOrRun(mainHandler, ...)` executes synchronously inside our `try/catch`.
 */
@OptIn(UnstableApi::class)
internal class SafeMediaNotificationProvider(
    private val delegate: MediaNotification.Provider,
    private val isDestroyed: () -> Boolean,
    private val postFallbackNotification: (MediaNotification) -> Unit,
    private val onNotificationBuilt: (MediaNotification) -> Unit = {},
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) : MediaNotification.Provider {

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback,
    ): MediaNotification {
        val guardedCallback = MediaNotification.Provider.Callback { updatedNotification ->
            val deliverOnMain = {
                if (!isDestroyed()) {
                    onNotificationBuilt(updatedNotification)
                }
                deliverNotificationUpdateSafely(
                    isDestroyed = isDestroyed,
                    deliver = { onNotificationChangedCallback.onNotificationChanged(updatedNotification) },
                    onFgsDenied = { e ->
                        Timber.tag("MusicService")
                            .w(e, "Async notification FGS promotion refused by platform — posting non-FGS update")
                        postFallbackNotification(updatedNotification)
                    },
                )
            }
            if (Looper.myLooper() == mainHandler.looper) {
                deliverOnMain()
            } else {
                mainHandler.post(deliverOnMain)
            }
        }
        return delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            guardedCallback,
        ).also { created ->
            if (!isDestroyed()) {
                onNotificationBuilt(created)
            }
        }
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: Bundle,
    ): Boolean = delegate.handleCustomCommand(session, action, extras)
}
