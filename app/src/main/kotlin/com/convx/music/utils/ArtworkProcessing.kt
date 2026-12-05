package com.convx.music.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Shared CPU budget for decorative artwork processing (blur baking & palette extraction).
 * Limits concurrency to 2 workers so UI/RenderThread and audio playback retain spare cores,
 * while coalescing simultaneous duplicate work for the same key via striped mutexes.
 */
object ArtworkProcessing {
    @OptIn(ExperimentalCoroutinesApi::class)
    val dispatcher = Dispatchers.Default.limitedParallelism(2)

    private val locks = Array(32) { Mutex() }

    internal fun stripeIndex(key: String): Int =
        (key.hashCode() and Int.MAX_VALUE) % locks.size

    suspend fun <T : Any> cached(
        key: String,
        lookup: () -> T?,
        compute: suspend () -> T?,
    ): T? {
        lookup()?.let { return it }
        return locks[stripeIndex(key)].withLock {
            lookup() ?: compute()
        }
    }
}
