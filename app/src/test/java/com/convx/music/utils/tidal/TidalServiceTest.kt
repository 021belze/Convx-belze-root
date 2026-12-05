package com.convx.music.utils.tidal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** Self-check for the base64 "bts" manifest decode — no live server needed. */
class TidalServiceTest {

    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())

    @Test
    fun bts_manifest_yields_direct_flac_url() {
        val url = "https://lgf.audio.tidal.com/mediatracks/abc/0.flac"
        val manifest = b64("""{"mimeType":"audio/flac","urls":["$url"]}""")
        assertEquals(url, TidalService.decodeManifestUrl(manifest, "application/vnd.tidal.bts"))
    }

    @Test
    fun dash_mimeType_is_not_decoded() {
        val manifest = b64("""{"mimeType":"audio/flac","urls":["https://x/y.flac"]}""")
        assertNull(TidalService.decodeManifestUrl(manifest, "application/dash+xml"))
    }

    @Test
    fun mpd_xml_payload_returns_null() {
        val manifest = b64("""<?xml version="1.0"?><MPD></MPD>""")
        assertNull(TidalService.decodeManifestUrl(manifest, "application/vnd.tidal.bts"))
    }

    @Test
    fun empty_or_garbage_returns_null() {
        assertNull(TidalService.decodeManifestUrl(null, "application/vnd.tidal.bts"))
        assertNull(TidalService.decodeManifestUrl("", "application/vnd.tidal.bts"))
        assertNull(TidalService.decodeManifestUrl("!!!not-base64!!!", "application/vnd.tidal.bts"))
    }

    @Test
    fun recordTimeoutFailure_opens_circuit_breaker_after_threshold() {
        TidalService.resetCircuitBreaker()
        try {
            assertFalse(TidalService.isCircuitOpen())
            TidalService.recordTimeoutFailure()
            assertFalse(TidalService.isCircuitOpen())
            TidalService.recordTimeoutFailure()
            assertTrue(TidalService.isCircuitOpen())
        } finally {
            TidalService.resetCircuitBreaker()
        }
    }

    @Test
    fun decodeManifestInfo_extracts_codecs_and_recordOutcome_manages_breaker() {
        val url = "https://lgf.audio.tidal.com/mediatracks/abc/0.m4a"
        val manifest = b64("""{"mimeType":"audio/mp4","codecs":"mp4a.40.2","urls":["$url"]}""")
        val decoded = TidalService.decodeManifestInfo(manifest, "application/vnd.tidal.bts")
        assertEquals(url, decoded?.url)
        assertEquals("audio/mp4", decoded?.mimeType)
        assertEquals("mp4a.40.2", decoded?.codecs)

        val mp4FlacManifest = b64("""{"mimeType":"audio/mp4","codecs":"flac","urls":["$url"]}""")
        val decodedMp4Flac = TidalService.decodeManifestInfo(mp4FlacManifest, "application/vnd.tidal.bts")
        assertEquals("audio/mp4", decodedMp4Flac?.mimeType)
        assertEquals("flac", decodedMp4Flac?.codecs)

        val blankCodecManifest = b64("""{"mimeType":"audio/flac","codecs":"  ","urls":["$url"]}""")
        val decodedBlank = TidalService.decodeManifestInfo(blankCodecManifest, "application/vnd.tidal.bts")
        assertNotNull(decodedBlank)
        assertNull(decodedBlank?.codecs)

        TidalService.resetCircuitBreaker()
        try {
            // Non-5xx/404 misses (neither HTTP success nor server/transport error) must not trip breaker.
            TidalService.recordOutcome(hadHttpSuccessResponse = false, hadTransportOrServerError = false)
            TidalService.recordOutcome(hadHttpSuccessResponse = false, hadTransportOrServerError = false)
            assertFalse(TidalService.isCircuitOpen())

            TidalService.recordOutcome(hadHttpSuccessResponse = false, hadTransportOrServerError = true)
            assertFalse(TidalService.isCircuitOpen())
            TidalService.recordOutcome(hadHttpSuccessResponse = false, hadTransportOrServerError = true)
            assertTrue(TidalService.isCircuitOpen())
            TidalService.recordOutcome(hadHttpSuccessResponse = true, hadTransportOrServerError = true)
            assertFalse(TidalService.isCircuitOpen())
        } finally {
            TidalService.resetCircuitBreaker()
        }
    }
}
