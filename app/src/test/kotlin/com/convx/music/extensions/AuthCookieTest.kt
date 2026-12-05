/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */
package com.convx.music.extensions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthCookieTest {

    @Test
    fun `hasAuthCookie recognizes SAPISID and Secure APISID variants`() {
        assertTrue("PREF=tz=Asia.Jakarta; SAPISID=abc123/xyz".hasAuthCookie())
        assertTrue("__Secure-1PAPISID=token1; HSID=foo".hasAuthCookie())
        assertTrue("VISITOR_INFO1_LIVE=xyz; __Secure-3PAPISID=token3".hasAuthCookie())
    }

    @Test
    fun `hasAuthCookie rejects null empty and anonymous cookies`() {
        assertFalse((null as String?).hasAuthCookie())
        assertFalse("".hasAuthCookie())
        assertFalse("   ".hasAuthCookie())
        assertFalse("PREF=f1=50000000; VISITOR_INFO1_LIVE=anon; SOCS=CAESHAgBEhJnd3NfMjAyNDAxMDE".hasAuthCookie())
    }
}
