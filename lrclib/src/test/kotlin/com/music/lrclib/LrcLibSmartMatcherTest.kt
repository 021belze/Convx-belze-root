package com.music.lrclib

import com.music.lrclib.models.Track
import com.music.lrclib.models.VariantKind
import com.music.lrclib.models.artistMatchScore
import com.music.lrclib.models.bestMatchingFor
import com.music.lrclib.models.bestMatchingResolvedFor
import com.music.lrclib.models.computeTempoScaleRatio
import com.music.lrclib.models.countSyncedVocalLines
import com.music.lrclib.models.evaluateVariantCompatibility
import com.music.lrclib.models.formatVariantTag
import com.music.lrclib.models.isLiveAlbum
import com.music.lrclib.models.isValidLrcForDuration
import com.music.lrclib.models.normalizeMatchText
import com.music.lrclib.models.parseArtists
import com.music.lrclib.models.parseTrackTitle
import com.music.lrclib.models.rescaleLrcTimestamps
import com.music.lrclib.models.timingFingerprint
import com.music.lrclib.models.titleMatchScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test
    fun `parseTrackListLenient preserves valid tracks when one item has null duration`() {
        val json = """
            [
              {"id": 1, "trackName": "KISS N TELL", "artistName": "aespa", "duration": null, "plainLyrics": "Null dur", "syncedLyrics": null},
              {"id": 2, "trackName": "Kiss & Tell", "artistName": "aespa", "duration": 182.0, "plainLyrics": "Valid", "syncedLyrics": "[00:10.00] Valid line"}
            ]
        """.trimIndent()
        val tracks = LrcLib.parseTrackListLenient(json)
        assertEquals(2, tracks.size)
        assertEquals(0.0, tracks[0].duration, 0.001)
        assertEquals(182.0, tracks[1].duration, 0.001)
    }

    @Test
    fun `normalizeMatchText unifies N conjunction while protecting abbreviations and non-Latin scripts`() {
        assertEquals("kiss and tell", normalizeMatchText("KISS N TELL"))
        assertEquals("kiss and tell", normalizeMatchText("Kiss & Tell"))
        assertEquals("kiss and tell", normalizeMatchText("Kiss and Tell"))
        assertEquals("guns and roses", normalizeMatchText("Guns N' Roses"))
        assertEquals("rock and roll", normalizeMatchText("Rock 'n' Roll"))

        assertEquals("n y state of mind", normalizeMatchText("N.Y. State of Mind"))
        assertEquals("n w a", normalizeMatchText("N.W.A"))
        assertEquals("d n a", normalizeMatchText("D.N.A."))
        assertEquals("n sync", normalizeMatchText("'N Sync"))

        // Preserves Latin diacritic folding AND non-Latin combining marks (Japanese dakuten, Hindi)
        assertEquals("beyonce", normalizeMatchText("Beyoncé"))
        assertEquals("がっこう", normalizeMatchText("がっこう"))
        assertTrue(normalizeMatchText("दिल से").contains('\u093F'))

        // Strips (with Guest) / (feat Guest) without dots
        assertEquals("Song Title", parseTrackTitle("Song Title (with Sabrina Carpenter)").baseTitle)
        assertEquals("Song Title", parseTrackTitle("Song Title (feat SZA)").baseTitle)
    }

    @Test
    fun `parseArtists protects slash and X band names`() {
        assertEquals("AC/DC", parseArtists("AC/DC").primaryQuery)
        assertEquals("K/DA", parseArtists("K/DA").primaryQuery)
        assertEquals("Lil Nas X", parseArtists("Lil Nas X").primaryQuery)
        assertEquals("Lil Nas X", parseArtists("Lil Nas X, Billy Ray Cyrus").primaryQuery)
        assertEquals("X Ambassadors", parseArtists("X Ambassadors").primaryQuery)
    }

    @Test
    fun `isValidLrcForDuration blocks compressed and tail-crushed LRC while allowing long-outro EDM and offset`() {
        // Compressed LRC (e.g. Dewa 19 ID 23781600): 20 lines crammed into 0:02..0:40 of a 296s song
        val compressed = (0 until 20).joinToString("\n") { i ->
            val sec = 2 + i * 2
            "[00:%02d.00] Line $i".format(sec)
        }
        assertFalse(isValidLrcForDuration(compressed, 296))

        // Tail-crushed LRC (e.g. ID 11410592): 12 normal lines + 4 tail lines jammed into 1.5s
        val tailCrushed = buildString {
            for (i in 0 until 12) {
                val sec = 10 + i * 15
                appendLine("[%02d:%02d.00] Normal line $i".format(sec / 60, sec % 60))
            }
            appendLine("[03:40.00] Tail 1")
            appendLine("[03:40.50] Tail 2")
            appendLine("[03:41.00] Tail 3")
            appendLine("[03:41.50] Tail 4")
        }
        assertFalse(isValidLrcForDuration(tailCrushed, 240))

        // Long-outro EDM / Pink Floyd (sparse lines avgGap >= 2.8s): must NOT be falsely rejected
        val sparseOutro = (0 until 12).joinToString("\n") { i ->
            val sec = 10 + i * 8
            "[%02d:%02d.00] Sparse vocal $i".format(sec / 60, sec % 60)
        }
        assertTrue(isValidLrcForDuration(sparseOutro, 360))

        // [offset:+5000] shifts timestamps earlier by 5s so a 184s timestamp fits a 180s song (effective 179s)
        val withPositiveOffset = "[offset:+5000]\n[00:10.00] Start\n[03:04.00] End"
        assertTrue(isValidLrcForDuration(withPositiveOffset, 180))
        // [offset:-15000] shifts timestamps later by 15s so 180s becomes 195s > 188s -> invalid
        val withNegativeOffset = "[offset:-15000]\n[00:10.00] Start\n[03:00.00] End"
        assertFalse(isValidLrcForDuration(withNegativeOffset, 180))
    }

    @Test
    fun `isLiveAlbum and extra-guest penalty protect studio songs without false positives`() {
        assertFalse(isLiveAlbum("Live Through This"))
        assertFalse(isLiveAlbum("Long.Live.A\$AP"))
        assertTrue(isLiveAlbum("MTV Unplugged in New York"))
        assertTrue(isLiveAlbum("Live at Wembley '86"))
        assertTrue(isLiveAlbum("Bintang Lima (Live Edition)"))

        val solo = Track(
            id = 1,
            trackName = "Bad Blood",
            artistName = "Taylor Swift",
            duration = 211.0,
            syncedLyrics = "[00:10.00] Cause baby now we got bad blood",
        )
        val guest = Track(
            id = 2,
            trackName = "Bad Blood",
            artistName = "Taylor Swift, Kendrick Lamar",
            duration = 211.0,
            syncedLyrics = "[00:10.00] Cause baby now we got bad blood",
        )
        val winner = listOf(guest, solo).bestMatchingFor(211, "Bad Blood", "Taylor Swift")
        assertEquals(1, winner?.id)
    }

    @Test
    fun `evaluateVariantCompatibility rejects unscaled Original for Slowed target`() {
        val check = evaluateVariantCompatibility(
            target = parseTrackTitle("Midnight City (Slowed)"),
            candidate = parseTrackTitle("Midnight City"),
            candidateInstrumental = false,
            durationDiffSec = 5,
        )
        assertFalse(check.compatible)
    }

    @Test
    fun `bestMatchingResolvedFor falls back to consensus syncedLyrics when lyricsfile is 16s off`() {
        val offWordSyncYaml = """
            version: '1.0'
            lines:
            - text: Separuh nafasku
              start_ms: 26000
              words:
              - text: 'Separuh '
                start_ms: 26000
              - text: nafasku
                start_ms: 26500
        """.trimIndent()
        val consensusLrc = "[00:10.00] Separuh nafasku\n[00:15.00] Terbang bersama dirimu\n[00:20.00] Saat kau tinggalkanku"

        val hybridTrack = Track(
            id = 10,
            trackName = "Separuh Nafas",
            artistName = "Dewa 19",
            duration = 296.0,
            syncedLyrics = consensusLrc,
            hasWordSync = true,
            lyricsfile = offWordSyncYaml,
        )
        val consensusPeer = Track(
            id = 11,
            trackName = "Separuh Nafas",
            artistName = "Dewa 19",
            duration = 296.0,
            syncedLyrics = consensusLrc,
        )

        val resolved = listOf(hybridTrack, consensusPeer).bestMatchingResolvedFor(
            duration = 296,
            trackName = "Separuh Nafas",
            artistName = "Dewa 19",
        )
        assertNotNull(resolved)
        assertFalse(resolved!!.second.contains("<00:26.000>"))
        assertTrue(resolved.second.contains("[00:10.00] Separuh nafasku"))
    }

    @Test
    fun `buildCandidateSignature separates karaoke from line-synced and distinguishes mid-end timing`() {
        val karaoke = "[00:10.000]<00:10.000>Hello <00:10.500>world\n[01:00.000]<01:00.000>Mid\n[02:00.000]<02:00.000>End"
        val lineSynced = "[00:10.00] Hello world\n[01:00.00] Mid\n[02:00.00] End"
        val shiftedEnd = "[00:10.00] Hello world\n[01:00.00] Mid\n[02:15.00] End"

        val sigKaraoke = LrcLib.buildCandidateSignature(karaoke, 180, isWordSynced = true)
        val sigLine = LrcLib.buildCandidateSignature(lineSynced, 180, isWordSynced = false)
        val sigShiftedEnd = LrcLib.buildCandidateSignature(shiftedEnd, 180, isWordSynced = false)

        assertNotEquals(sigKaraoke, sigLine)
        assertNotEquals(sigLine, sigShiftedEnd)
    }
}
