package com.convx.music.ui.player

import com.convx.music.ui.utils.fullResArtworkDiskCacheKey
import com.convx.music.ui.utils.resize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Guards the rung-by-rung walk and full-resolution disk cache key isolation.
 */
class ThumbnailFallbackTest {

    private val base = "https://i.ytimg.com/vi/abc123/"

    @Test
    fun `walks down one rung at a time`() {
        var url: String? = base + "maxresdefault.jpg"
        url = nextThumbnailFallback(url)
        assertEquals(base + "sddefault.jpg", url)
        url = nextThumbnailFallback(url)
        assertEquals(base + "hqdefault.jpg", url)
        url = nextThumbnailFallback(url)
        assertEquals(base + "mqdefault.jpg", url)
    }

    @Test
    fun `stops at the bottom rung instead of looping`() {
        assertNull(nextThumbnailFallback(base + "mqdefault.jpg"))
    }

    @Test
    fun `leaves non-ladder urls alone`() {
        // googleusercontent sizes are a parameter, not a filename ladder — retrying a
        // different rung there would just request the same image again.
        assertNull(nextThumbnailFallback("https://lh3.googleusercontent.com/x=w1200-h1200-p-l90-rj"))
        assertNull(nextThumbnailFallback(null))
    }

    @Test
    fun `namespaces full-res artwork disk cache keys separately from resized list urls`() {
        val raw = "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj"
        val fullUrl = raw.resize(1200, 1200)
        val gridUrl = raw.resize(544, 544)
        val listUrl = raw.resize(144, 144)

        val fullKey = fullResArtworkDiskCacheKey(fullUrl)
        assertEquals("fullres:$fullUrl", fullKey)
        assertNotEquals(fullUrl, fullKey)
        assertNotEquals(fullUrl, gridUrl)
        assertNotEquals(gridUrl, listUrl)
        assertNull(fullResArtworkDiskCacheKey(null))
        assertNull(fullResArtworkDiskCacheKey("   "))
    }
}
