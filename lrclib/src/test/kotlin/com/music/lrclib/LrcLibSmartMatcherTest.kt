package com.music.lrclib

import com.music.lrclib.models.Track
import com.music.lrclib.models.VariantKind
import com.music.lrclib.models.artistMatchScore
import com.music.lrclib.models.bestMatchingFor
import com.music.lrclib.models.computeTempoScaleRatio
import com.music.lrclib.models.countSyncedVocalLines
import com.music.lrclib.models.formatVariantTag
import com.music.lrclib.models.parseArtists
import com.music.lrclib.models.parseTrackTitle
import com.music.lrclib.models.rescaleLrcTimestamps
import com.music.lrclib.models.timingFingerprint
import com.music.lrclib.models.titleMatchScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLibSmartMatcherTest {

    @Test
    fun `parseTrackTitle keeps official variants while stripping pure noise and preserving standalone titles`() {
        val slowed = parseTrackTitle("Die With A Smile (Slowed + Reverb) [Official Audio]")
        assertEquals("Die With A Smile", slowed.baseTitle)
        assertTrue(VariantKind.SLOWED in slowed.variants)
        assertTrue(slowed.queryTitleWithVariant.contains("Slowed", ignoreCase = true))

        val remix = parseTrackTitle("After Hours - Chromatics Remix (Official Video)")
        assertEquals("After Hours", remix.baseTitle)
        assertTrue(VariantKind.REMIX in remix.variants)
        assertTrue("chromatics" in remix.remixers)

        val standaloneSlow = parseTrackTitle("Slow Down")
        assertTrue(standaloneSlow.variants.isEmpty())
        assertEquals("Slow Down", standaloneSlow.baseTitle)

        val standaloneLive = parseTrackTitle("Live Forever (Remastered 2014)")
        assertTrue(standaloneLive.variants.isEmpty())
        assertEquals("Live Forever", standaloneLive.baseTitle)
    }

    @Test
    fun `parseArtists preserves Tyler The Creator and strips Topic and VEVO`() {
        val tyler = parseArtists("Tyler, The Creator, Kali Uchis")
        assertEquals("Tyler, The Creator", tyler.primaryQuery)
        assertTrue(tyler.normalizedTokens.contains("tyler the creator"))
        assertTrue(tyler.normalizedTokens.contains("kali uchis"))

        val topic = parseArtists("Hindia - Topic")
        assertEquals("Hindia", topic.primaryQuery)

        val vevo = parseArtists("TaylorSwiftVEVO")
        assertEquals("TaylorSwift", vevo.primaryQuery)
    }

    @Test
    fun `variant isolation prevents remix slowed live or instrumental from hijacking original`() {
        val ori = Track(
            id = 1,
            trackName = "Blinding Lights",
            artistName = "The Weeknd",
            duration = 200.0,
            plainLyrics = null,
            syncedLyrics = "[00:10.00] I've been tryna call",
            albumName = "After Hours",
        )
        val remix = Track(
            id = 2,
            trackName = "Blinding Lights (Chromatics Remix)",
            artistName = "The Weeknd",
            duration = 200.0,
            plainLyrics = null,
            syncedLyrics = "[00:10.00] Remix",
            hasWordSync = true,
        )
        val instrumental = Track(
            id = 3,
            trackName = "Blinding Lights",
            artistName = "The Weeknd",
            duration = 200.0,
            plainLyrics = null,
            syncedLyrics = "[00:10.00] Instrumental",
            instrumental = true,
        )

        val oriWinner = listOf(remix, instrumental, ori).bestMatchingFor(
            duration = 200,
            trackName = "Blinding Lights",
            artistName = "The Weeknd",
            albumName = "After Hours",
        )
        assertEquals(1, oriWinner?.id)

        val remixWinner = listOf(ori, remix).bestMatchingFor(
            duration = 200,
            trackName = "Blinding Lights (Chromatics Remix)",
            artistName = "The Weeknd",
        )
        assertEquals(2, remixWinner?.id)

        val wrongRemixer = listOf(remix).bestMatchingFor(
            duration = 200,
            trackName = "Blinding Lights (Major Lazer Remix)",
            artistName = "The Weeknd",
        )
        assertNull(wrongRemixer)
    }

    @Test
    fun `strict title and artist matching blocks lookalike songs and substring collisions`() {
        assertEquals(0.0, titleMatchScore(parseTrackTitle("Love"), parseTrackTitle("Lover")), 0.001)
        assertEquals(0.0, titleMatchScore(parseTrackTitle("Love"), parseTrackTitle("Beloved")), 0.001)
        assertEquals(0.0, titleMatchScore(parseTrackTitle("Star"), parseTrackTitle("Starboy")), 0.001)
        assertEquals(0.0, titleMatchScore(parseTrackTitle("Memories"), parseTrackTitle("Melodies")), 0.001)

        assertEquals(0.0, artistMatchScore(parseArtists("Lana"), parseArtists("Solana")), 0.001)
        assertEquals(0.0, artistMatchScore(parseArtists("NIKI"), parseArtists("Nikita")), 0.001)
        assertTrue(artistMatchScore(parseArtists("Beyoncé"), parseArtists("Beyonce")) >= 0.99)
    }

    @Test
    fun `ori precision prefers exact duration album consensus over 4s-off MV word-sync`() {
        val mvWordSyncYaml = """
            version: '1.0'
            lines:
            - text: First real vocal line
              start_ms: 14000
              words:
              - text: 'First '
                start_ms: 14000
              - text: line
                start_ms: 14500
        """.trimIndent()

        val mvWordSync = Track(
            id = 50,
            trackName = "Night Changes",
            artistName = "One Direction",
            duration = 230.0,
            plainLyrics = null,
            syncedLyrics = "[00:14.00] First real vocal line",
            hasWordSync = true,
            lyricsfile = mvWordSyncYaml,
            albumName = "Music Video",
        )
        val ori1 = Track(
            id = 51,
            trackName = "Night Changes",
            artistName = "One Direction",
            duration = 226.0,
            plainLyrics = null,
            syncedLyrics = "[00:10.00] First real vocal line\n[00:15.00] Second line\n[00:20.00] Third line",
            albumName = "FOUR (Deluxe)",
        )
        val ori2 = ori1.copy(id = 52)

        val winner = listOf(mvWordSync, ori1, ori2).bestMatchingFor(
            duration = 226,
            trackName = "Night Changes",
            artistName = "One Direction",
            albumName = "FOUR",
        )
        assertNotNull(winner)
        assertTrue(winner!!.id in setOf(51, 52))
    }

    @Test
    fun `timingFingerprint skips credit headers and aligns word-sync with line-sync`() {
        val lineLrc = """
            [00:00.00] Hindia - Evaluasi
            [00:01.00] Synced by User
            [00:12.40] Yang tak terucapkan
            [00:16.20] Di dalam hati
            [00:20.10] Sampai nanti
        """.trimIndent()
        val wordLrc = """
            [00:12.50]<00:12.50>Yang <00:12.90>tak <00:13.20>terucapkan
            [00:16.30]<00:16.30>Di <00:16.70>dalam <00:17.10>hati
            [00:20.20]<00:20.20>Sampai <00:20.80>nanti
        """.trimIndent()

        assertEquals(timingFingerprint(lineLrc), timingFingerprint(wordLrc))
    }

    @Test
    fun `computeTempoScaleRatio validates slowed and sped up bounds strictly`() {
        val slowed = setOf(VariantKind.SLOWED)
        val spedUp = setOf(VariantKind.SPED_UP)

        assertEquals(1.20, computeTempoScaleRatio(slowed, 240, 200)!!, 0.001)
        assertNull(computeTempoScaleRatio(slowed, 204, 200))
        assertNull(computeTempoScaleRatio(slowed, 360, 200))

        assertEquals(0.80, computeTempoScaleRatio(spedUp, 160, 200)!!, 0.001)
        assertNull(computeTempoScaleRatio(spedUp, 196, 200))
        assertNull(computeTempoScaleRatio(spedUp, 100, 200))

        assertNull(computeTempoScaleRatio(emptySet(), 240, 200))
        assertNull(computeTempoScaleRatio(setOf(VariantKind.SLOWED, VariantKind.SPED_UP), 240, 200))
    }

    @Test
    fun `rescaleLrcTimestamps scales line word and offset tags accurately`() {
        val original = """
            [offset:+500]
            [00:10.00] Hello <00:10.50>world
            [01:00.000] Second line
        """.trimIndent()

        val slowed = rescaleLrcTimestamps(original, 1.2)
        assertTrue(slowed.contains("[offset:+600]"))
        assertTrue(slowed.contains("[00:12.00] Hello <00:12.60>world"))
        assertTrue(slowed.contains("[01:12.000] Second line"))

        val spedUp = rescaleLrcTimestamps(original, 0.8)
        assertTrue(spedUp.contains("[offset:+400]"))
        assertTrue(spedUp.contains("[00:08.00] Hello <00:08.40>world"))
        assertTrue(spedUp.contains("[00:48.000] Second line"))
    }

    @Test
    fun `countSyncedVocalLines skips credits and symbols and formatVariantTag maps variants`() {
        val lrc = """
            [00:01.00] Lyrics by Tester
            [00:03.00] ♪
            [00:10.00] Real line one
            [00:14.00] Real line two
        """.trimIndent()
        assertEquals(2, countSyncedVocalLines(lrc))
        assertEquals("Slowed", formatVariantTag(setOf(VariantKind.SLOWED)))
        assertEquals("Sped Up", formatVariantTag(setOf(VariantKind.SPED_UP)))
        assertNull(formatVariantTag(emptySet()))
    }

    @Test
    fun `buildAutoTempoCandidate scales exact original track for slowed song and rejects short tracks`() {
        val longOriginalLrc = (1..8).joinToString("\n") { i ->
            val sec = (i * 10).toString().padStart(2, '0')
            "[00:$sec.00] Line number $i"
        }
        val shortOriginalLrc = "[00:10.00] Only one\n[00:15.00] Two lines"

        val origTrack = Track(
            id = 1,
            trackName = "Midnight City",
            artistName = "M83",
            albumName = "Hurry Up",
            duration = 200.0,
            plainLyrics = null,
            syncedLyrics = longOriginalLrc,
        )
        val shortTrack = Track(
            id = 2,
            trackName = "Midnight City",
            artistName = "M83",
            albumName = "Hurry Up",
            duration = 200.0,
            plainLyrics = null,
            syncedLyrics = shortOriginalLrc,
        )

        assertNull(LrcLib.buildAutoTempoCandidate(listOf(shortTrack), "Midnight City (Slowed)", "M83", 240, null))

        val candidate = LrcLib.buildAutoTempoCandidate(listOf(origTrack), "Midnight City (Slowed)", "M83", 240, "Hurry Up")
        assertNotNull(candidate)
        assertTrue(candidate!!.isAutoTempo)
        assertEquals("Slowed", candidate.variantTag)
        assertEquals(240, candidate.durationSeconds)
        assertTrue(candidate.lyrics.contains("[00:12.00] Line number 1"))
    }
}
