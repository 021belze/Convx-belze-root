package com.convx.music.cast

import com.convx.music.db.entities.LyricsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Plan223CastLyricsAndConfigTest {

    private val defaultId = "CC1AD845"

    @Test
    fun resolveReceiverAppIdFallsBackToDefaultWhenBlankOrNull() {
        assertEquals(defaultId, resolveReceiverAppId(null, defaultId))
        assertEquals(defaultId, resolveReceiverAppId("", defaultId))
        assertEquals(defaultId, resolveReceiverAppId("   ", defaultId))
        assertEquals("A1B2C3D4", resolveReceiverAppId(" A1B2C3D4 ", defaultId))
    }

    @Test
    fun isCustomCastReceiverConfiguredDetectsCustomIdOnly() {
        assertFalse(isCustomCastReceiverConfigured(null, defaultId))
        assertFalse(isCustomCastReceiverConfigured("", defaultId))
        assertFalse(isCustomCastReceiverConfigured(defaultId, defaultId))
        assertTrue(isCustomCastReceiverConfigured("A1B2C3D4", defaultId))
    }

    @Test
    fun buildCastLyricsPayloadHidesPanelForEmptyAndPlainUnsyncedLyrics() {
        val emptyJson = buildCastLyricsPayloadJson("song-1", null)
        assertTrue(emptyJson.contains("\"synced\":false"))
        assertTrue(emptyJson.contains("\"lines\":[]"))

        val notFoundJson = buildCastLyricsPayloadJson("song-1", LyricsEntity.LYRICS_NOT_FOUND)
        assertTrue(notFoundJson.contains("\"synced\":false"))
        assertTrue(notFoundJson.contains("\"lines\":[]"))

        val plainLyrics = """
            Line without a hook
            Oh baby I am a wreck when I'm without you
            I need you here to stay
        """.trimIndent()
        val plainJson = buildCastLyricsPayloadJson("song-1", plainLyrics)
        assertTrue(plainJson.contains("\"synced\":false"))
        assertTrue(plainJson.contains("\"lines\":[]"))
    }

    @Test
    fun buildCastLyricsPayloadSerializesSyncedAndRichSyncLyricsWithEscaping() {
        val lrc = """
            [00:12.50]Hello "world"
            [00:18.00]Second line \ test
        """.trimIndent()
        val lrcJson = buildCastLyricsPayloadJson("id-2", lrc)
        assertTrue(lrcJson.contains("\"mediaId\":\"id-2\""))
        assertTrue(lrcJson.contains("\"synced\":true"))
        assertTrue(lrcJson.contains("\"t\":12500"))
        assertTrue(lrcJson.contains("Hello \\\"world\\\""))
        assertTrue(lrcJson.contains("Second line \\\\ test"))

        val richSync = "[00:10.00]<00:10.00>Hello <00:10.50>world"
        val richJson = buildCastLyricsPayloadJson("id-3", richSync)
        assertTrue(richJson.contains("\"synced\":true"))
        assertTrue(richJson.contains("\"words\":["))
        assertTrue(richJson.contains("\"w\":\"Hello\""))
        assertTrue(richJson.contains("\"w\":\"world\""))
    }

    @Test
    fun buildCastLyricsPayloadEnforcesUtf8ByteBudget() {
        val hugeLrc = buildString {
            for (i in 0 until 400) {
                val mins = i / 60
                val secs = i % 60
                append("[%02d:%02d.00]This is a long synced lyric line number %d with extra words\n".format(mins, secs, i))
            }
        }
        val capped = buildCastLyricsPayloadJson("song-big", hugeLrc, maxBytes = 2048)
        assertTrue(capped.toByteArray(Charsets.UTF_8).size <= 2048)
        assertTrue(capped.startsWith("{\"mediaId\":\"song-big\",\"synced\":true,\"lines\":["))
        assertTrue(capped.endsWith("]}"))
    }
}
