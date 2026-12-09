/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.player

import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

/**
 * Priority tiers for decorative hardware-decoded video surfaces.
 * At most one ExoPlayer video surface holds a prepared MediaCodec at any time.
 */
enum class CanvasDecoderPriority(val rank: Int) {
    HOME_BACKGROUND(1),
    FOREGROUND_SCREEN(2),
    PLAYER(3),
}

/**
 * Single-slot hardware video decoder arbitrator.
 *
 * `playWhenReady = false` does NOT release Android's hardware MediaCodec.
 * Every decorative video composable (`CanvasArtworkPlayer`, `BackgroundVideoView`,
 * `ArtistVideo`, `HomeVideoBackground`) acquires a lease here when it wants playback
 * and calls `exoPlayer.stop()` whenever it does not hold [activeOwnerId].
 */
object CanvasDecoderArbitrator {
    private data class Request(
        val ownerId: Long,
        val priority: CanvasDecoderPriority,
        val sequence: Long,
    )

    private val lock = Any()
    private val nextId = AtomicLong(0L)
    private val nextSequence = AtomicLong(0L)
    private val requests = LinkedHashMap<Long, Request>()

    private val _activeOwnerId = MutableStateFlow<Long?>(null)
    val activeOwnerId: StateFlow<Long?> = _activeOwnerId.asStateFlow()

    fun nextOwnerId(): Long = nextId.incrementAndGet()

    fun acquire(ownerId: Long, priority: CanvasDecoderPriority) {
        synchronized(lock) {
            val existing = requests[ownerId]
            if (existing != null && existing.priority == priority) {
                return
            }
            requests[ownerId] = Request(
                ownerId = ownerId,
                priority = priority,
                sequence = nextSequence.incrementAndGet(),
            )
            recomputeLocked()
        }
    }

    fun release(ownerId: Long) {
        synchronized(lock) {
            if (requests.remove(ownerId) != null) {
                recomputeLocked()
            }
        }
    }

    private fun recomputeLocked() {
        var best: Request? = null
        for (req in requests.values) {
            if (best == null ||
                req.priority.rank > best.priority.rank ||
                (req.priority.rank == best.priority.rank && req.sequence > best.sequence)
            ) {
                best = req
            }
        }
        _activeOwnerId.value = best?.ownerId
    }

    @VisibleForTesting
    internal fun resetForTest() {
        synchronized(lock) {
            requests.clear()
            _activeOwnerId.value = null
        }
    }
}
