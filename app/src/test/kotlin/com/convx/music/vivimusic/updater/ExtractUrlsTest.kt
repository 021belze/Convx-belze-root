package com.convx.music.vivimusic.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractUrlsTest {

    @Test
    fun extractUrlsStopsAtWhitespaceAndTrailingPunctuation() {
        val text = "See https://convx.app/changelog?v=1.5.3, and www.example.org/docs for notes!"
        val matches = text.extractUrls()

        assertEquals(2, matches.size)
        assertEquals("https://convx.app/changelog?v=1.5.3", matches[0].second)
        assertEquals("https://www.example.org/docs", matches[1].second)

        val firstSpan = text.substring(matches[0].first.first, matches[0].first.last + 1)
        val secondSpan = text.substring(matches[1].first.first, matches[1].first.last + 1)
        assertEquals("https://convx.app/changelog?v=1.5.3", firstSpan)
        assertEquals("www.example.org/docs", secondSpan)
    }

    @Test
    fun extractUrlsValidBoundsAfterTrim() {
        val raw = "  Download at https://github.com/convx/app/releases/tag/v1.5.3   "
        val trimmed = raw.trim()
        val matches = trimmed.extractUrls()

        assertEquals(1, matches.size)
        val range = matches[0].first
        assertTrue(range.last < trimmed.length)
        assertEquals("https://github.com/convx/app/releases/tag/v1.5.3", matches[0].second)
    }
}
