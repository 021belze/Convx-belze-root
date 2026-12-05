/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/**
 * Thread-safe [CacheEvictor] whose byte limit can be resized live (including 0 = disabled and
 * -1 = unlimited) without restarting the app or evicting the currently playing track.
 */
@OptIn(UnstableApi::class)
class DynamicLruCacheEvictor(
    initialMaxBytes: Long,
) : CacheEvictor {

    @Volatile
    var maxBytes: Long = initialMaxBytes
        private set

    private val lock = Any()
    private val leastRecentlyUsed = TreeSet<CacheSpan> { lhs, rhs ->
        val cmp = compareValues(lhs.lastTouchTimestamp, rhs.lastTouchTimestamp)
        if (cmp != 0) cmp else lhs.compareTo(rhs)
    }
    private var currentSize: Long = 0L

    @Volatile
    private var persistentProtectedMediaIds: Set<String> = emptySet()

    fun setProtectedMediaIds(mediaIds: Set<String>) {
        persistentProtectedMediaIds = mediaIds.toSet()
    }

    fun isKeyProtected(key: String): Boolean = isProtectedKey(key, persistentProtectedMediaIds)

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {
        // No-op
    }

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        val required = if (length == C.LENGTH_UNSET.toLong()) 0L else length
        evictCache(cache, required)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        synchronized(lock) {
            if (leastRecentlyUsed.add(span)) {
                currentSize += span.length
            }
        }
        evictCache(cache, 0L)
    }

    private fun removeSpanLocked(span: CacheSpan): CacheSpan? {
        if (leastRecentlyUsed.remove(span)) return span
        val fallback = leastRecentlyUsed.firstOrNull { it.key == span.key && it.position == span.position }
            ?: return null
        leastRecentlyUsed.remove(fallback)
        return fallback
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        synchronized(lock) {
            val removed = removeSpanLocked(span) ?: return
            currentSize = (currentSize - removed.length).coerceAtLeast(0L)
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        synchronized(lock) {
            removeSpanLocked(oldSpan)?.let { removed ->
                currentSize = (currentSize - removed.length).coerceAtLeast(0L)
            }
            if (leastRecentlyUsed.add(newSpan)) {
                currentSize += newSpan.length
            }
        }
    }

    fun updateMaxBytes(cache: Cache, newMaxBytes: Long, protectedMediaId: String? = null) {
        maxBytes = newMaxBytes
        evictCache(cache, 0L, extraProtectedMediaId = protectedMediaId)
    }

    private fun isProtectedKey(key: String, protectedMediaIds: Set<String>): Boolean {
        if (protectedMediaIds.isEmpty()) return false
        return protectedMediaIds.any { id ->
            id.isNotBlank() && (key == id || key.startsWith("$id#"))
        }
    }

    private fun evictCache(cache: Cache, requiredSpace: Long, extraProtectedMediaId: String? = null) {
        while (true) {
            val limit = maxBytes
            if (limit < 0L) break
            val currentProtected = persistentProtectedMediaIds
            val effectiveProtected = if (extraProtectedMediaId.isNullOrBlank()) {
                currentProtected
            } else {
                currentProtected + extraProtectedMediaId
            }
            val candidate = synchronized(lock) {
                if (currentSize + requiredSpace <= limit || leastRecentlyUsed.isEmpty()) {
                    null
                } else {
                    leastRecentlyUsed.firstOrNull { !isProtectedKey(it.key, effectiveProtected) }
                }
            } ?: break
            runCatching { cache.removeSpan(candidate) }
            synchronized(lock) {
                if (leastRecentlyUsed.remove(candidate)) {
                    currentSize = (currentSize - candidate.length).coerceAtLeast(0L)
                }
            }
        }
    }
}
