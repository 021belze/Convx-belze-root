package com.music.innertube

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * onBehalfOfUser only accepts a bare id — a DATASYNC_ID still carrying "||"
 * makes every authenticated request fail with HTTP 500, which is what broke login.
 */
class DataSyncIdTest {
    @Test
    fun normalizesDataSyncId() {
        val innerTube = InnerTube()

        innerTube.dataSyncId = "AbCd1234||"          // primary account
        assertEquals("AbCd1234", innerTube.dataSyncId)

        // Leading half, not trailing: the trailing half is the Google account, the
        // same value for every channel on it, so keeping it reverts channel switches.
        innerTube.dataSyncId = "AbCd1234||EfGh5678"  // second/brand channel
        assertEquals("AbCd1234", innerTube.dataSyncId)

        innerTube.dataSyncId = "AbCd1234"            // already clean
        assertEquals("AbCd1234", innerTube.dataSyncId)

        innerTube.dataSyncId = "null"
        assertEquals(null, innerTube.dataSyncId)

        innerTube.dataSyncId = ""
        assertEquals(null, innerTube.dataSyncId)
    }

    @Test
    fun parsesCookiesWithoutSpacesAndSupportsSecurePapisid() {
        val raw = "VISITOR_INFO1_LIVE=abc;__Secure-1PAPISID=tok123 ; PREF=f6=40000000; __Secure-3PAPISID=tok456 ;"
        val parsed = com.music.innertube.utils.parseCookieString(raw)

        assertEquals("abc", parsed["VISITOR_INFO1_LIVE"])
        assertEquals("tok123", parsed["__Secure-1PAPISID"])
        assertEquals("f6=40000000", parsed["PREF"])
        assertEquals("tok456", parsed["__Secure-3PAPISID"])
    }

    @Test
    fun buildsCorrectSapisidAuthorizationSchemes() {
        val innerTube = InnerTube()
        innerTube.cookie = "SAPISID=s1; __Secure-1PAPISID=p1; __Secure-3PAPISID=p3"
        val header = innerTube.buildAuthorizationHeader(currentTimeSeconds = 1700000000L)!!
        val tokens = header.split(" ")
        assertEquals(6, tokens.size)
        org.junit.Assert.assertEquals("SAPISIDHASH", tokens[0])
        org.junit.Assert.assertTrue(tokens[1].startsWith("1700000000_"))
        org.junit.Assert.assertEquals("SAPISID1PHASH", tokens[2])
        org.junit.Assert.assertTrue(tokens[3].startsWith("1700000000_"))
        org.junit.Assert.assertEquals("SAPISID3PHASH", tokens[4])
        org.junit.Assert.assertTrue(tokens[5].startsWith("1700000000_"))

        innerTube.cookie = "__Secure-1PAPISID=only1"
        val only1 = innerTube.buildAuthorizationHeader(currentTimeSeconds = 1700000000L)!!
        org.junit.Assert.assertTrue(only1.startsWith("SAPISID1PHASH 1700000000_"))
        org.junit.Assert.assertFalse(only1.contains("SAPISIDHASH "))
    }
}
