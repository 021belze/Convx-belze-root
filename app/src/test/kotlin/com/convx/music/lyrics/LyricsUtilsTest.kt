package com.convx.music.lyrics

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsUtilsTest {

    @Test
    fun katakanaToRomajiDoublesConsonantForSokuonWithinAndAcrossTokens() {
        assertEquals("kakko", LyricsUtils.katakanaToRomaji("カッコ"))
        assertEquals("matte", LyricsUtils.katakanaToRomaji("マッテ"))
        assertEquals("kippu", LyricsUtils.katakanaToRomaji("キップ"))
        assertEquals("issho", LyricsUtils.katakanaToRomaji("イッショ"))
        assertEquals("kak", LyricsUtils.katakanaToRomaji("カッ", "コ"))
    }

    @Test
    fun romanizeCyrillicRoutesBulgarianBeforeRussian() = runBlocking {
        val bulgarian = LyricsUtils.romanizeCyrillic("България")
        assertEquals("Balgariya", bulgarian)

        val russian = LyricsUtils.romanizeCyrillic("Объект")
        assertEquals("Obʺekt", russian)
    }

    @Test
    fun parseLyricsHandlesSingleDigitMinuteBlankInstrumentalAndQuotes() {
        val lrc = """
            [0:15.20] First line with "quote"
            [00:30.00]
            [01:05.5] She said "goodbye"
        """.trimIndent()

        val entries = LyricsUtils.parseLyrics(lrc)
        assertEquals(3, entries.size)
        assertEquals(15_200L, entries[0].time)
        assertEquals("First line with \"quote\"", entries[0].text)
        assertEquals(30_000L, entries[1].time)
        assertEquals("", entries[1].text)
        assertEquals(65_500L, entries[2].time)
        assertEquals("She said \"goodbye\"", entries[2].text)
    }

    @Test
    fun parseLyricsPreservesFirstWordInEnhancedLrc() {
        val enhancedLrc = "[00:12.00] First <00:12.50> second <00:13.00> third"
        val entries = LyricsUtils.parseLyrics(enhancedLrc)
        assertEquals(1, entries.size)
        assertEquals("First second third", entries[0].text)
        val words = entries[0].words
        assertNotNull(words)
        assertEquals(listOf("First", "second", "third"), words!!.map { it.text })
        assertTrue(words[0].startTime <= 12.01 && words[0].endTime >= 12.49)
    }

    @Test
    fun parseRichSyncLyricsSkipsBlankTimestampLines() {
        val richSync = """
            [00:10.00]<00:10.00>Hello <00:10.50>world
            [00:20.00]<00:20.00>
            [00:30.00]<00:30.00>Second <00:30.50>line
        """.trimIndent()
        val entries = LyricsUtils.parseLyrics(richSync)
        assertEquals(2, entries.size)
        assertEquals("Hello world", entries[0].text)
        assertEquals("Second line", entries[1].text)
    }

    @Test
    fun parseLyricsAppliesStandardLrcOffsetSignCorrectly() {
        val positiveOffset = """
            [offset:+500]
            [00:10.00] Line one
        """.trimIndent()
        val positiveEntries = LyricsUtils.parseLyrics(positiveOffset)
        assertEquals(9_500L, positiveEntries.single().time)

        val negativeOffset = """
            [offset:-500]
            [00:10.00] Line one
        """.trimIndent()
        val negativeEntries = LyricsUtils.parseLyrics(negativeOffset)
        assertEquals(10_500L, negativeEntries.single().time)

        val richPositive = """
            [offset:+500]
            [00:10.00]<00:10.00>Hello <00:10.60>world
        """.trimIndent()
        val richEntries = LyricsUtils.parseLyrics(richPositive)
        assertEquals(9_500L, richEntries.single().time)
        assertEquals(9.5, richEntries.single().words!![0].startTime, 0.01)
        assertEquals(10.1, richEntries.single().words!![1].startTime, 0.01)
    }

    @Test
    fun lyricsHelperCacheKeySeparatesDurationsAndDetectsLocalIds() {
        val mvKey = LyricsHelper.buildCacheKey("One Direction", "Night Changes", duration = 230, providerOrder = "LrcLib")
        val oriKey = LyricsHelper.buildCacheKey("One Direction", "Night Changes", duration = 226, providerOrder = "LrcLib")
        assertTrue(mvKey != oriKey)

        assertTrue(LyricsHelper.isLocalMediaId("local_123"))
        assertTrue(LyricsHelper.isLocalMediaId("content://media/external/audio/media/42"))
        assertTrue(LyricsHelper.isLocalMediaId("file:///storage/emulated/0/Music/song.mp3"))
        assertTrue(LyricsHelper.isLocalMediaId("/storage/emulated/0/Music/song.mp3"))
        assertTrue(!LyricsHelper.isLocalMediaId("dQw4w9WgXcQ"))
    }

    @Test
    fun parseRichSyncLyricsEmitsBlankOnlyForBareInstrumentalMarker() {
        val richSyncWithBreak = """
            [00:10.000]<00:10.000>Hello <00:10.500>world
            [00:14.000]
            [00:25.000]<00:25.000>After <00:25.500>break
        """.trimIndent()
        val entries = LyricsUtils.parseLyrics(richSyncWithBreak)
        assertEquals(3, entries.size)
        assertEquals("Hello world", entries[0].text)
        assertEquals(14_000L, entries[1].time)
        assertEquals("", entries[1].text)
        assertEquals("After break", entries[2].text)
    }
}
