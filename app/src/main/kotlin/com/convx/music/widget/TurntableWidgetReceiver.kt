/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.convx.music.BuildConfig
import com.convx.music.playback.MusicService

class TurntableWidgetReceiver : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        // Only trigger update through MusicService if it's already running
        // This prevents BackgroundServiceStartNotAllowedException on Android 14+
        if (MusicService.isRunning) {
            val intent = Intent(context, MusicService::class.java).apply {
                action = ACTION_UPDATE_TURNTABLE_WIDGET
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                attachIdleTurntableIntents(context, appWidgetManager, appWidgetIds)
            }
        } else {
            attachIdleTurntableIntents(context, appWidgetManager, appWidgetIds)
        }
    }

    private fun attachIdleTurntableIntents(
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
            Intent(context, TurntableWidgetReceiver::class.java).apply { this.action = action },
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val views = android.widget.RemoteViews(context.packageName, com.convx.music.R.layout.widget_turntable).apply {
            setOnClickPendingIntent(com.convx.music.R.id.widget_turntable_album_art, openAppPI)
            setOnClickPendingIntent(com.convx.music.R.id.widget_turntable_play_container, actionPI(ACTION_TURNTABLE_PLAY_PAUSE, 3))
            setOnClickPendingIntent(com.convx.music.R.id.widget_turntable_next_button, actionPI(ACTION_TURNTABLE_NEXT, 4))
            setOnClickPendingIntent(com.convx.music.R.id.widget_turntable_prev_button, actionPI(ACTION_TURNTABLE_PREVIOUS, 5))
        }
        appWidgetIds.forEach { widgetId ->
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_TURNTABLE_PLAY_PAUSE, ACTION_TURNTABLE_NEXT, ACTION_TURNTABLE_PREVIOUS -> {
                val serviceIntent = Intent(context, MusicService::class.java).apply {
                    action = when (intent.action) {
                        ACTION_TURNTABLE_PLAY_PAUSE -> MusicWidgetReceiver.ACTION_PLAY_PAUSE
                        ACTION_TURNTABLE_NEXT -> MusicWidgetReceiver.ACTION_NEXT
                        ACTION_TURNTABLE_PREVIOUS -> MusicWidgetReceiver.ACTION_PREVIOUS
                        else -> intent.action
                    }
                    putExtras(intent)
                }
                MusicWidgetReceiver.startWidgetServiceCommand(context, serviceIntent)
            }
        }
    }

    companion object {
        const val ACTION_TURNTABLE_PLAY_PAUSE = "${BuildConfig.APPLICATION_ID}.widget.TURNTABLE_PLAY_PAUSE"
        const val ACTION_TURNTABLE_NEXT = "${BuildConfig.APPLICATION_ID}.widget.TURNTABLE_NEXT"
        const val ACTION_TURNTABLE_PREVIOUS = "${BuildConfig.APPLICATION_ID}.widget.TURNTABLE_PREVIOUS"
        const val ACTION_UPDATE_TURNTABLE_WIDGET = "${BuildConfig.APPLICATION_ID}.widget.UPDATE_TURNTABLE_WIDGET"
    }
}
