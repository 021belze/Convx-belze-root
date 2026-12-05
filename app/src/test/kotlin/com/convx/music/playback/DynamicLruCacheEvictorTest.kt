/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class DynamicLruCacheEvictorTest {

    private fun fakeCache(onRemoveSpan: (CacheSpan) -> Unit): Cache =
        Proxy.newProxyInstance(
            Cache::class.java.classLoader,
            arrayOf(Cache::class.java),
        ) { _, method, args ->
            if (method.name == "removeSpan" && args != null && args.isNotEmpty()) {
                onRemoveSpan(args[0] as CacheSpan)
            }
            null
        } as Cache

    @Test
    fun comparatorOrdersTimeUnsetBeforeEpochMsWithoutUnderflow() {
        val removed = mutableListOf<String>()
        val evictor = DynamicLruCacheEvictor(1_000L)
        lateinit var cache: Cache
        cache = fakeCache { span ->
            removed.add(span.key)
            evictor.onSpanRemoved(cache, span)
        }

        // C.TIME_UNSET (~Long.MIN_VALUE + 1) vs recent epochMs would overflow signed Long subtraction.
        val timeUnsetSpan = CacheSpan("unset_key", 0L, 600L)
        val epochSpan = CacheSpan("epoch_key", 0L, 600L, 1_750_000_000_000L, File("epoch_key"))

        evictor.onSpanAdded(cache, epochSpan)
        evictor.onSpanAdded(cache, timeUnsetSpan)

        // Adding both (1200 bytes > 1000) must evict the older C.TIME_UNSET span first, never overflow.
        assertEquals(listOf("unset_key"), removed)
    }

    @Test
    fun staleSpanRemovedAfterTouchFindsUpdatedEntryAndAvoidsDoubleDecrement() {
        val removed = mutableListOf<String>()
        val evictor = DynamicLruCacheEvictor(10_000L)
        lateinit var cache: Cache
        cache = fakeCache { span ->
            removed.add(span.key)
            evictor.onSpanRemoved(cache, span)
        }

        val initial = CacheSpan("track_a", 0L, 500L, 1_000L, File("track_a"))
        val touched = CacheSpan("track_a", 0L, 500L, 2_000L, File("track_a"))
        val other = CacheSpan("track_b", 0L, 500L, 1_500L, File("track_b"))

        evictor.onSpanAdded(cache, initial)
        evictor.onSpanAdded(cache, other)
        evictor.onSpanTouched(cache, initial, touched)

        // Simulate TOCTOU race where a stale pre-touch CacheSpan reference is passed to onSpanRemoved.
        evictor.onSpanRemoved(cache, initial)
        // Calling onSpanRemoved again for the touched reference must be a safe no-op.
        evictor.onSpanRemoved(cache, touched)

        // Only track_b (500 bytes) remains, so lowering limit to 500 bytes must trigger zero evictions.
        evictor.updateMaxBytes(cache, 500L)
        assertTrue(removed.isEmpty())

        // Lowering limit to 0 bytes now evicts track_b once cleanly.
        evictor.updateMaxBytes(cache, 0L)
        assertEquals(listOf("track_b"), removed)
    }

    @Test
    fun persistentProtectedMediaIdsProtectActiveFadingSecondaryAndProbeTracks() {
        val removed = mutableListOf<String>()
        val evictor = DynamicLruCacheEvictor(10_000L)
        lateinit var cache: Cache
        cache = fakeCache { span ->
            removed.add(span.key)
            evictor.onSpanRemoved(cache, span)
        }

        evictor.setProtectedMediaIds(setOf("active1", "fading2", "sec3", "probe4"))

        val sActive = CacheSpan("active1#flac", 0L, 1_000L, 100L, File("a"))
        val sFading = CacheSpan("fading2#stream_AUTO_itag_251", 0L, 1_000L, 200L, File("b"))
        val sSec = CacheSpan("sec3#stream_HIGH", 0L, 1_000L, 300L, File("c"))
        val sProbe = CacheSpan("probe4", 0L, 1_000L, 400L, File("d"))
        val sEvictable = CacheSpan("oldTrack#stream_HIGH", 0L, 1_000L, 500L, File("e"))

        listOf(sActive, sFading, sSec, sProbe, sEvictable).forEach {
            evictor.onSpanAdded(cache, it)
        }

        evictor.updateMaxBytes(cache, 0L)
        assertEquals(listOf("oldTrack#stream_HIGH"), removed)
        assertFalse(removed.contains("active1#flac"))
        assertFalse(removed.contains("fading2#stream_AUTO_itag_251"))
    }
}
