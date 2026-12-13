/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.convx.music.BuildConfig
import com.convx.music.playback.MusicService

open class MusicWidgetReceiver : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        // Only trigger update through MusicService if it's already running
        // This prevents BackgroundServiceStartNotAllowedException on Android 14+
        if (MusicService.isRunning) {
            val intent = Intent(context, MusicService::class.java).apply {
                action = ACTION_UPDATE_WIDGET
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                attachIdleClickIntents(context, appWidgetManager, appWidgetIds)
            }
        } else {
            // Attach click PendingIntents to the static idle layout so newly added or post-reboot
            // widgets respond when tapped without starting a background service.
            attachIdleClickIntents(context, appWidgetManager, appWidgetIds)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        // Trigger widget update when size changes
        if (MusicService.isRunning) {
            val intent = Intent(context, MusicService::class.java).apply {
                action = ACTION_UPDATE_WIDGET
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                attachIdleClickIntents(context, appWidgetManager, intArrayOf(appWidgetId))
            }
        } else {
            attachIdleClickIntents(context, appWidgetManager, intArrayOf(appWidgetId))
        }
    }

    private fun attachIdleClickIntents(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val openAppPI = android.app.PendingIntent.getActivity(
            context,
            0,
            Intent(context, com.convx.music.MainActivity::class.java),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        fun actionPI(action: String, code: Int) = android.app.PendingIntent.getBroadcast(
            context,
            code,
            Intent(context, MusicWidgetReceiver::class.java).apply { this.action = action },
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val playPI = actionPI(ACTION_PLAY_PAUSE, 1)
        val likePI = actionPI(ACTION_LIKE, 2)
        val nextPI = actionPI(ACTION_NEXT, 5)
        val prevPI = actionPI(ACTION_PREVIOUS, 6)

        appWidgetIds.forEach { widgetId ->
            val views = when (this) {
                is LyricsWidgetReceiver -> android.widget.RemoteViews(context.packageName, com.convx.music.R.layout.widget_lyrics).apply {
                    setOnClickPendingIntent(com.convx.music.R.id.widget_lyr_bg, openAppPI)
                    setOnClickPendingIntent(com.convx.music.R.id.widget_lyr_play_pause, playPI)
                    setOnClickPendingIntent(com.convx.music.R.id.widget_lyr_skip_next, nextPI)
                    setOnClickPendingIntent(com.convx.music.R.id.widget_lyr_skip_prev, prevPI)
                }
                is NowPlayingWidgetReceiver -> {
                    val opts = appWidgetManager.getAppWidgetOptions(widgetId)
                    val minW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                    val minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                    when {
                        minH < 100 -> android.widget.RemoteViews(context.packageName, com.convx.music.R.layout.widget_now_playing_row).apply {
                            setOnClickPendingIntent(com.convx.music.R.id.widget_np_row_bg, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_np_row_play_pause, playPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_np_row_next, nextPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_np_row_prev, prevPI)
                        }
                        minW < 180 -> android.widget.RemoteViews(context.packageName, com.convx.music.R.layout.widget_now_playing_square).apply {
                            setOnClickPendingIntent(com.convx.music.R.id.widget_np_sq_bg, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_np_sq_pill, playPI)
                        }
                        else -> android.widget.RemoteViews(context.packageName, com.convx.music.R.layout.widget_now_playing_wide).apply {
                            setOnClickPendingIntent(com.convx.music.R.id.widget_np_wide_bg, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_np_wide_pill, playPI)
                        }
                    }
                }
                else -> {
                    val opts = appWidgetManager.getAppWidgetOptions(widgetId)
                    val minW = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                    val minH = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                    when {
                        minW < 180 && minH < 100 -> android.widget.RemoteViews(context.packageName, com.convx.music.R.layout.widget_compact_square).apply {
                            setOnClickPendingIntent(com.convx.music.R.id.widget_compact_bg, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_compact_album_art, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_compact_play_container, playPI)
                        }
                        minW >= 180 && minH < 100 -> android.widget.RemoteViews(context.packageName, com.convx.music.R.layout.widget_compact_wide).apply {
                            setOnClickPendingIntent(com.convx.music.R.id.widget_wide_bg, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_wide_album_art, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_wide_play_pause, playPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_wide_like_button, likePI)
                        }
                        else -> android.widget.RemoteViews(context.packageName, com.convx.music.R.layout.widget_music_player).apply {
                            setOnClickPendingIntent(com.convx.music.R.id.widget_player_bg, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_album_art, openAppPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_play_pause_container, playPI)
                            setOnClickPendingIntent(com.convx.music.R.id.widget_like_button, likePI)
                        }
                    }
                }
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_PLAY_PAUSE, ACTION_LIKE, ACTION_NEXT, ACTION_PREVIOUS -> {
                val serviceIntent = Intent(context, MusicService::class.java).apply {
                    action = intent.action
                    putExtras(intent)
                }
                startWidgetServiceCommand(context, serviceIntent)
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "${BuildConfig.APPLICATION_ID}.widget.PLAY_PAUSE"
        const val ACTION_LIKE = "${BuildConfig.APPLICATION_ID}.widget.LIKE"
        const val ACTION_NEXT = "${BuildConfig.APPLICATION_ID}.widget.NEXT"
        const val ACTION_PREVIOUS = "${BuildConfig.APPLICATION_ID}.widget.PREVIOUS"
        const val ACTION_UPDATE_WIDGET = "${BuildConfig.APPLICATION_ID}.widget.UPDATE_WIDGET"
        const val EXTRA_STARTED_AS_FOREGROUND = "extra_started_as_foreground"

        internal fun startWidgetServiceCommand(context: Context, serviceIntent: Intent) {
            val mayStartPlayback = serviceIntent.action in setOf(
                ACTION_PLAY_PAUSE,
                ACTION_NEXT,
                ACTION_PREVIOUS,
            )
            if (mayStartPlayback && !MusicService.isRunning) {
                // Cold-starting playback from a widget PendingIntent carries an Android 12+/14+
                // FGS exemption; pass a copy so we never mutate serviceIntent on failure.
                val fgsIntent = Intent(serviceIntent).putExtra(EXTRA_STARTED_AS_FOREGROUND, true)
                runCatching {
                    ContextCompat.startForegroundService(context, fgsIntent)
                }
                return
            }
            if (MusicService.isRunning) {
                try {
                    context.startService(serviceIntent)
                    return
                } catch (_: IllegalStateException) {
                    // App process is backgrounded with FGS restrictions; fall through to FGS launch.
                } catch (_: Exception) {
                    return
                }
            }
            val fgsIntent = Intent(serviceIntent).putExtra(EXTRA_STARTED_AS_FOREGROUND, true)
            runCatching {
                ContextCompat.startForegroundService(context, fgsIntent)
            }
        }
    }
}
