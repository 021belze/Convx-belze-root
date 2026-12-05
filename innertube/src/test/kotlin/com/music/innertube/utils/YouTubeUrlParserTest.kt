package com.music.innertube.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeUrlParserTest {

    @Test
    fun `parse browse MPRE url returns Album`() {
        val result = YouTubeUrlParser.parse("https://music.youtube.com/browse/MPREb_abc123XYZ")
        assertEquals(YouTubeUrlParser.ParsedUrl.Album("MPREb_abc123XYZ"), result)
    }

    @Test
    fun `parse music channel url returns Artist`() {
        val result = YouTubeUrlParser.parse("https://music.youtube.com/channel/UC1234567890abcdef")
        assertEquals(YouTubeUrlParser.ParsedUrl.Artist("UC1234567890abcdef"), result)
    }

    @Test
    fun `parse watch, shorts, v, embed, youtu_be, and vnd_youtube urls return Video`() {
        assertEquals(
            YouTubeUrlParser.ParsedUrl.Video("K8v_DaCcORQ"),
            YouTubeUrlParser.parse("https://www.youtube.com/watch?v=K8v_DaCcORQ")
        )
        assertEquals(
            YouTubeUrlParser.ParsedUrl.Video("K8v_DaCcORQ"),
            YouTubeUrlParser.parse("https://youtube.com/shorts/K8v_DaCcORQ")
        )
        assertEquals(
            YouTubeUrlParser.ParsedUrl.Video("K8v_DaCcORQ"),
            YouTubeUrlParser.parse("https://www.youtube.com/v/K8v_DaCcORQ")
        )
        assertEquals(
            YouTubeUrlParser.ParsedUrl.Video("K8v_DaCcORQ"),
            YouTubeUrlParser.parse("https://www.youtube.com/embed/K8v_DaCcORQ")
        )
        assertEquals(
            YouTubeUrlParser.ParsedUrl.Video("K8v_DaCcORQ"),
            YouTubeUrlParser.parse("https://youtu.be/K8v_DaCcORQ")
        )
        assertEquals(
            YouTubeUrlParser.ParsedUrl.Video("K8v_DaCcORQ"),
            YouTubeUrlParser.parse("vnd.youtube:K8v_DaCcORQ?t=10")
        )
    }

    @Test
    fun `parse unknown text returns null`() {
        assertNull(YouTubeUrlParser.parse("midnight city m83"))
    }
}
