package com.music.innertube

import com.music.innertube.models.PlaylistPanelRenderer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistPanelWrapperTest {

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Test
    fun `videoRenderer unwraps playlistPanelVideoWrapperRenderer primaryRenderer and counterpart`() {
        val primaryJson = """
            {
              "playlistPanelVideoWrapperRenderer": {
                "primaryRenderer": {
                  "playlistPanelVideoRenderer": {
                    "videoId": "9aZFcosBTaQ",
                    "selected": true,
                    "thumbnail": { "thumbnails": [] },
                    "navigationEndpoint": {}
                  }
                }
              }
            }
        """.trimIndent()
        val primaryContent = json.decodeFromString(PlaylistPanelRenderer.Content.serializer(), primaryJson)
        val primary = primaryContent.videoRenderer()
        assertNotNull(primary)
        assertEquals("9aZFcosBTaQ", primary?.videoId)
        assertTrue(primary?.selected == true)

        val counterpartJson = """
            {
              "playlistPanelVideoWrapperRenderer": {
                "counterpart": [
                  {
                    "counterpartRenderer": {
                      "playlistPanelVideoRenderer": {
                        "videoId": "dX3k_QDnzHE",
                        "selected": false,
                        "thumbnail": { "thumbnails": [] },
                        "navigationEndpoint": {}
                      }
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val counterpartContent = json.decodeFromString(PlaylistPanelRenderer.Content.serializer(), counterpartJson)
        val counterpart = counterpartContent.videoRenderer()
        assertNotNull(counterpart)
        assertEquals("dX3k_QDnzHE", counterpart?.videoId)
    }
}
