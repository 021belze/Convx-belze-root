/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.playback

import com.convx.music.eq.audio.BiquadFilter
import com.convx.music.eq.data.FilterType
import com.convx.music.lyrics.LyricsProviderRegistry
import com.convx.music.models.PersistPlayerState
import com.convx.music.ui.player.customize.PlayerIconSet
import com.convx.music.ui.player.customize.PlayerIconSlot
import com.convx.music.ui.screens.settings.isDiscordAuthenticatedAppUrl
import com.convx.music.utils.preset.PresetStore
import com.convx.music.viewmodels.isAuthenticatedYouTubeCookie
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InvalidClassException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.nio.ByteBuffer

class Session25BStabilizationTest {

    @Test
    fun compatObjectInputStreamReadsModelWhenSerialVersionUidDiffers() {
        val original = PersistPlayerState(
            playWhenReady = true,
            repeatMode = 2,
            shuffleModeEnabled = true,
            volume = 0.85f,
            currentPosition = 42_000L,
            currentMediaItemIndex = 3,
            playbackState = 3,
            timestamp = 1_700_000_000_000L,
        )
        val bytes = ByteArrayOutputStream().use { baos ->
            ObjectOutputStream(baos).use { it.writeObject(original) }
            baos.toByteArray()
        }

        val className = PersistPlayerState::class.java.name.toByteArray(Charsets.US_ASCII)
        val idx = bytes.indexOfSubArray(className)
        assertTrue("Serialized payload must contain class name", idx >= 0)

        // Immediately after the UTF-8 class name sits the 8-byte big-endian serialVersionUID (1L)
        val suidOffset = idx + className.size
        val currentSuid = ByteBuffer.wrap(bytes, suidOffset, 8).long
        assertEquals(1L, currentSuid)
        ByteBuffer.wrap(bytes, suidOffset, 8).putLong(999L)

        assertThrows(InvalidClassException::class.java) {
            ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() }
        }

        val restored = CompatObjectInputStream(ByteArrayInputStream(bytes)).use {
            it.readObject() as PersistPlayerState
        }
        assertEquals(original, restored)
    }

    @Test
    fun lyricsProviderRegistryRecognizesManualAndManualPrefixedProviders() {
        assertTrue(LyricsProviderRegistry.isManualProvider("Manual"))
        assertTrue(LyricsProviderRegistry.isManualProvider("Manual:LrcLib"))
        assertFalse(LyricsProviderRegistry.isManualProvider("LrcLib"))
        assertFalse(LyricsProviderRegistry.isManualProvider(null))
    }

    @Test
    fun biquadFilterUsesFinitePassthroughWhenParametersAreNonPositive() {
        val zeroQ = BiquadFilter(sampleRate = 48_000, frequency = 1_000.0, gain = 6.0, q = 0.0, filterType = FilterType.PK)
        val zeroFreq = BiquadFilter(sampleRate = 48_000, frequency = 0.0, gain = 6.0, q = 1.41, filterType = FilterType.PK)
        val zeroRate = BiquadFilter(sampleRate = 0, frequency = 1_000.0, gain = 6.0, q = 1.41, filterType = FilterType.PK)

        listOf(zeroQ, zeroFreq, zeroRate).forEach { filter ->
            val left = filter.processLeft(0.5)
            val right = filter.processRight(-0.25)
            assertTrue(left.isFinite())
            assertTrue(right.isFinite())
            assertEquals(0.5, left, 1e-12)
            assertEquals(-0.25, right, 1e-12)
        }
    }

    @Test
    fun presetStoreRejectsPathTraversalFileNames() {
        assertTrue(PresetStore.isSafeSingleFileName("play_custom.png"))
        assertFalse(PresetStore.isSafeSingleFileName(""))
        assertFalse(PresetStore.isSafeSingleFileName("../evil.png"))
        assertFalse(PresetStore.isSafeSingleFileName("dir/evil.png"))
        assertFalse(PresetStore.isSafeSingleFileName("dir\\evil.png"))
    }

    @Test
    fun authenticatedYouTubeCookieRequiresSessionTokenAndRejectsGuestCookies() {
        assertTrue(isAuthenticatedYouTubeCookie("VISITOR_INFO1_LIVE=xyz; SAPISID=abc123; YSC=def"))
        assertTrue(isAuthenticatedYouTubeCookie("__Secure-1PAPISID=token123; PREF=f6=400"))
        assertTrue(isAuthenticatedYouTubeCookie("__Secure-3PAPISID=token456"))
        assertFalse(isAuthenticatedYouTubeCookie("VISITOR_INFO1_LIVE=xyz; YSC=def; SOCS=ghi"))
        assertFalse(isAuthenticatedYouTubeCookie("   "))
        assertFalse(isAuthenticatedYouTubeCookie(null))
    }

    @Test
    fun playerIconSetFromJsonRejectsPathTraversalEntries() {
        val json = """
            {
              "PLAY": {"file": "play.png", "tint": true},
              "PAUSE": {"file": "../settings.preferences_pb", "tint": false},
              "NEXT": {"file": "sub/next.png", "tint": false},
              "PREVIOUS": {"file": "sub\\prev.png", "tint": false}
            }
        """.trimIndent()
        val parsed = PlayerIconSet.fromJson(json)
        assertEquals("play.png", parsed.overrides[PlayerIconSlot.PLAY]?.fileName)
        assertNull(parsed.overrides[PlayerIconSlot.PAUSE])
        assertNull(parsed.overrides[PlayerIconSlot.NEXT])
        assertNull(parsed.overrides[PlayerIconSlot.PREVIOUS])
    }

    @Test
    fun discordAuthenticatedUrlMatcherOnlyMatchesAppAndChannelsPaths() {
        assertTrue(isDiscordAuthenticatedAppUrl("https://discord.com/app"))
        assertTrue(isDiscordAuthenticatedAppUrl("https://discord.com/app/"))
        assertTrue(isDiscordAuthenticatedAppUrl("https://discord.com/channels/@me"))
        assertFalse(isDiscordAuthenticatedAppUrl("https://discord.com/login"))
        assertFalse(isDiscordAuthenticatedAppUrl("https://discord.com/apple"))
        assertFalse(isDiscordAuthenticatedAppUrl("https://discord.com/login?redirect_to=%2Fapp"))
        assertFalse(isDiscordAuthenticatedAppUrl(null))
    }

    private fun ByteArray.indexOfSubArray(target: ByteArray): Int {
        if (target.isEmpty() || size < target.size) return -1
        for (i in 0..(size - target.size)) {
            var matched = true
            for (j in target.indices) {
                if (this[i + j] != target[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
        }
        return -1
    }
}
