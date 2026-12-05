/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes

class SleepTimer(
    var player: Player,
    private val onPausePlayback: (() -> Unit)? = null,
) : Player.Listener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var sleepTimerJob: Job? = null
    @Volatile
    private var elapsedDeadlineMs = -1L
    var triggerTime by mutableLongStateOf(-1L)
        private set
    var pauseWhenSongEnd by mutableStateOf(false)
        private set
    val isActive: Boolean
        get() = triggerTime != -1L || elapsedDeadlineMs != -1L || pauseWhenSongEnd

    fun remainingTimeMs(): Long =
        if (elapsedDeadlineMs > 0L) {
            (elapsedDeadlineMs - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        } else {
            0L
        }

    fun displayRemainingMs(playerDurationMs: Long, playerPositionMs: Long): Long =
        computeDisplayRemainingMs(
            isActive = isActive,
            pauseWhenSongEnd = pauseWhenSongEnd,
            playerDurationMs = playerDurationMs,
            playerPositionMs = playerPositionMs,
            timedRemainingMs = remainingTimeMs(),
        )

    companion object {
        fun computeDisplayRemainingMs(
            isActive: Boolean,
            pauseWhenSongEnd: Boolean,
            playerDurationMs: Long,
            playerPositionMs: Long,
            timedRemainingMs: Long,
        ): Long {
            if (!isActive) return 0L
            return if (pauseWhenSongEnd) {
                if (playerDurationMs != C.TIME_UNSET && playerDurationMs > 0L) {
                    (playerDurationMs - playerPositionMs.coerceAtLeast(0L)).coerceAtLeast(0L)
                } else {
                    0L
                }
            } else {
                timedRemainingMs.coerceAtLeast(0L)
            }
        }
    }

    private fun pausePlayback() {
        onPausePlayback?.invoke() ?: player.pause()
    }

    fun start(minute: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minute == -1) {
            pauseWhenSongEnd = true
            elapsedDeadlineMs = -1L
            triggerTime = -1L
        } else if (minute <= 0) {
            clear()
        } else {
            scheduleTimedDuration(minute.minutes.inWholeMilliseconds)
        }
    }

    fun extendByMinutes(extraMinutes: Int) {
        if (extraMinutes <= 0) return
        val newDurationMs = remainingTimeMs() + extraMinutes.minutes.inWholeMilliseconds
        scheduleTimedDuration(newDurationMs)
    }

    private fun scheduleTimedDuration(durationMs: Long) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (durationMs <= 0L) {
            clear()
            return
        }
        pauseWhenSongEnd = false
        val deadline = android.os.SystemClock.elapsedRealtime() + durationMs
        elapsedDeadlineMs = deadline
        triggerTime = System.currentTimeMillis() + durationMs
        sleepTimerJob =
            scope.launch {
                while (true) {
                    val remainingMs = deadline - android.os.SystemClock.elapsedRealtime()
                    if (remainingMs <= 0L) break
                    delay(minOf(remainingMs, 30_000L))
                }
                elapsedDeadlineMs = -1L
                triggerTime = -1L
                pausePlayback()
            }
    }

    /**
     * Notify the sleep timer that a song transition has occurred outside of normal
     * player callbacks (e.g. during crossfade player swap). If "end of song" mode
     * is active, this will pause the player and deactivate the timer.
     */
    fun notifySongTransition() {
        if (pauseWhenSongEnd) {
            pauseWhenSongEnd = false
            pausePlayback()
        }
    }

    fun clear() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        pauseWhenSongEnd = false
        elapsedDeadlineMs = -1L
        triggerTime = -1L
    }

    fun release() {
        clear()
        scope.cancel()
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        if (pauseWhenSongEnd &&
            (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
        ) {
            pauseWhenSongEnd = false
            pausePlayback()
        }
    }

    override fun onPlaybackStateChanged(
        @Player.State playbackState: Int,
    ) {
        if (playbackState == Player.STATE_ENDED && pauseWhenSongEnd) {
            pauseWhenSongEnd = false
            pausePlayback()
        }
    }
}
