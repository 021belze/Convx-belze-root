package com.convx.music.utils.sabr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EjsSanitizeTest {
    @Test
    fun `sanitizeCoreScript guards unconditional globalThis location navigation`() {
        val raw = """
            if (typeof URL === "undefined") {
                globalThis.location = { href: "https://www.youtube.com/watch?v=yt-dlp-wins" };
            } else {
                globalThis.location = new URL("https://www.youtube.com/watch?v=yt-dlp-wins");
            }
            globalThis.window.location = globalThis.location;
        """.trimIndent()

        val sanitized = EjsNTransformSolver.sanitizeCoreScript(raw)
        assertTrue(sanitized.contains("""if (typeof globalThis.location === "undefined")"""))
        assertTrue(sanitized.contains("""if (globalThis.window && globalThis.window !== globalThis)"""))
        assertFalse(sanitized.contains("""} else {\n    globalThis.location = new URL"""))
    }
}
