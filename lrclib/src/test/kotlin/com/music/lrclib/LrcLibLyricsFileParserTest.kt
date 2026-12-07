package com.music.lrclib

import com.music.lrclib.models.Track
import com.music.lrclib.models.bestMatchingFor
import com.music.lrclib.models.parseLyricsFileToRichLrc
import com.music.lrclib.models.resolveLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLibLyricsFileParserTest {

    @Test
    fun `parses Hindia lyricsfile with hyphenated word merge and exact ms`() {
        val yaml = """
            version: '1.0'
            metadata:
              title: Bayangkan Jika Kita Tidak Menyerah
              artist: Hindia
              duration_ms: 194000
            lines:
            - text: Pernah kau bayangkan jika kita menikah?
              start_ms: 590
              end_ms: 5329
              words:
              - text: 'Pernah '
                start_ms: 590
              - text: 'kau '
                start_ms: 1064
              - text: 'bayangkan '
                start_ms: 1301
              - text: 'jika '
                start_ms: 1883
              - text: 'kita '
                start_ms: 2296
              - text: menikah?
                start_ms: 2702
            - text: Selucu apa anak-anak karena ibunya manis sekali?
              start_ms: 5520
              end_ms: 12781
              words:
              - text: 'Selucu '
                start_ms: 5520
              - text: 'apa '
                start_ms: 7019
              - text: anak-
                start_ms: 7433
              - text: 'anak '
                start_ms: 7827
              - text: 'karena '
                start_ms: 8219
            plain: |-
              Pernah kau bayangkan jika kita menikah?
        """.trimIndent()

        val lrc = parseLyricsFileToRichLrc(yaml)
        assertNotNull(lrc)
        val lines = lrc!!.lines()
        assertEquals(2, lines.size)
        assertEquals(
            "[00:00.590]<00:00.590>Pernah <00:01.064>kau <00:01.301>bayangkan <00:01.883>jika <00:02.296>kita <00:02.702>menikah?",
            lines[0],
        )
        assertEquals(
            "[00:05.520]<00:05.520>Selucu <00:07.019>apa <00:07.433>anak-anak <00:08.219>karena",
            lines[1],
        )
    }

    @Test
    fun `parses Rihanna quotes and apostrophes cleanly`() {
        val yaml = """
            version: '1.0'
            lines:
            - text: But I'm the only one who needed saving
              start_ms: 173460
              end_ms: 176668
              words:
              - text: 'But '
                start_ms: 173460
              - text: 'I''m '
                start_ms: 173564
              - text: '"the" '
                start_ms: 173740
              - text: saving
                start_ms: 175166
            - text: '''Cause when you never see the light'
              start_ms: 179720
              end_ms: 181518
              words:
              - text: '''Cause '
                start_ms: 179720
              - text: "\"light\""
                start_ms: 181404
        """.trimIndent()

        val lrc = parseLyricsFileToRichLrc(yaml)
        assertNotNull(lrc)
        val lines = lrc!!.lines()
        assertTrue(lines[0].contains("<02:53.564>I'm "))
        assertTrue(lines[0].contains("<02:53.740>\"the\" "))
        assertTrue(lines[1].contains("<02:59.720>'Cause "))
        assertTrue(lines[1].endsWith("<03:01.404>\"light\""))
    }

    @Test
    fun `parses Japanese non-Latin words cleanly`() {
        val yaml = """
            version: '1.0'
            lines:
            - text: 夢を見ている
              start_ms: 12050
              words:
              - text: '夢を '
                start_ms: 12050
              - text: 見ている
                start_ms: 13100
        """.trimIndent()

        val lrc = parseLyricsFileToRichLrc(yaml)
        assertEquals("[00:12.050]<00:12.050>夢を <00:13.100>見ている", lrc)
    }

    @Test
    fun `returns null on empty or non-word-synced input and Track resolveLyrics falls back safely`() {
        assertNull(parseLyricsFileToRichLrc(null))
        assertNull(parseLyricsFileToRichLrc("version: '1.0'\nplain: hello"))

        val fallbackTrack = Track(
            id = 1,
            trackName = "Test",
            artistName = "Artist",
            duration = 120.0,
            plainLyrics = "Plain",
            syncedLyrics = "[00:05.00] Line synced",
            hasWordSync = false,
            lyricsfile = "invalid yaml",
        )
        assertEquals("[00:05.00] Line synced", fallbackTrack.resolveLyrics(120))
    }

    @Test
    fun `bestMatchingFor decisively favors word-synced track over line-synced consensus`() {
        val wordSyncYaml = """
            version: '1.0'
            lines:
            - text: Hello world
              start_ms: 5000
              words:
              - text: 'Hello '
                start_ms: 5000
              - text: world
                start_ms: 5500
            - text: Singing karaoke now
              start_ms: 10000
              words:
              - text: 'Singing '
                start_ms: 10000
              - text: 'karaoke '
                start_ms: 10400
              - text: now
                start_ms: 11000
        """.trimIndent()

        val lineSyncedLines = (1..22).joinToString("\n") { i ->
            val sec = i * 5
            val mm = "%02d".format(sec / 60)
            val ss = "%02d".format(sec % 60)
            "[$mm:$ss.00] Line $i"
        }

        val lineTrack1 = Track(
            id = 1,
            trackName = "Test Song",
            artistName = "Test Artist",
            duration = 120.0,
            plainLyrics = null,
            syncedLyrics = lineSyncedLines,
        )
        val lineTrack2 = lineTrack1.copy(id = 2)
        val wordTrack = Track(
            id = 3,
            trackName = "Test Song",
            artistName = "Test Artist",
            duration = 122.0,
            plainLyrics = null,
            syncedLyrics = "[00:05.00] Hello world",
            hasWordSync = true,
            lyricsfile = wordSyncYaml,
        )

        val winner = listOf(lineTrack1, lineTrack2, wordTrack).bestMatchingFor(
            duration = 120,
            trackName = "Test Song",
            artistName = "Test Artist",
        )
        assertEquals(3, winner?.id)
    }

    @Test
    fun `bestMatchingFor prefers exact-duration line-synced over 10s-off word-synced track`() {
        val wordSyncYaml = """
            version: '1.0'
            lines:
            - text: Hello world
              start_ms: 5000
              words:
              - text: 'Hello '
                start_ms: 5000
              - text: world
                start_ms: 5500
            - text: Singing karaoke now
              start_ms: 10000
              words:
              - text: 'Singing '
                start_ms: 10000
              - text: 'karaoke '
                start_ms: 10400
              - text: now
                start_ms: 11000
        """.trimIndent()

        val lineSyncedLines = (1..22).joinToString("\n") { i ->
            val sec = i * 5
            val mm = "%02d".format(sec / 60)
            val ss = "%02d".format(sec % 60)
            "[$mm:$ss.00] Line $i"
        }

        val lineTrack = Track(
            id = 10,
            trackName = "Test Song",
            artistName = "Test Artist",
            duration = 120.0,
            plainLyrics = null,
            syncedLyrics = lineSyncedLines,
        )
        val wordTrackOffDuration = Track(
            id = 11,
            trackName = "Test Song",
            artistName = "Test Artist",
            duration = 130.0,
            plainLyrics = null,
            syncedLyrics = "[00:05.00] Hello world",
            hasWordSync = true,
            lyricsfile = wordSyncYaml,
        )

        val winner = listOf(lineTrack, wordTrackOffDuration).bestMatchingFor(
            duration = 120,
            trackName = "Test Song",
            artistName = "Test Artist",
        )
        assertEquals(10, winner?.id)
    }

    @Test
    fun `bestMatchingFor prefers word-synced track when duration and metadata both match closely`() {
        val wordSyncYaml = """
            version: '1.0'
            lines:
            - text: Hello world
              start_ms: 5000
              words:
              - text: 'Hello '
                start_ms: 5000
              - text: world
                start_ms: 5500
            - text: Singing karaoke now
              start_ms: 10000
              words:
              - text: 'Singing '
                start_ms: 10000
              - text: 'karaoke '
                start_ms: 10400
              - text: now
                start_ms: 11000
        """.trimIndent()

        val lineTrack = Track(
            id = 20,
            trackName = "Test Song",
            artistName = "Test Artist",
            duration = 120.0,
            plainLyrics = null,
            syncedLyrics = "[00:05.00] Hello world\n[00:10.00] Line 2",
        )
        val wordTrack = Track(
            id = 21,
            trackName = "Test Song",
            artistName = "Test Artist",
            duration = 120.0,
            plainLyrics = null,
            syncedLyrics = "[00:05.00] Hello world",
            hasWordSync = true,
            lyricsfile = wordSyncYaml,
        )

        val winner = listOf(lineTrack, wordTrack).bestMatchingFor(
            duration = 120,
            trackName = "Test Song",
            artistName = "Test Artist",
        )
        assertEquals(21, winner?.id)
    }

    @Test
    fun `bestMatchingFor does not pick word-synced track with mismatched title`() {
        val wordSyncYaml = """
            version: '1.0'
            lines:
            - text: Hello world
              start_ms: 5000
              words:
              - text: 'Hello '
                start_ms: 5000
              - text: world
                start_ms: 5500
        """.trimIndent()

        val lineTrack = Track(
            id = 30,
            trackName = "Test Song",
            artistName = "Test Artist",
            duration = 120.0,
            plainLyrics = null,
            syncedLyrics = "[00:05.00] Hello world\n[00:10.00] Line 2",
        )
        val wrongTitleWordTrack = Track(
            id = 31,
            trackName = "Completely Different Track",
            artistName = "Test Artist",
            duration = 120.0,
            plainLyrics = null,
            syncedLyrics = "[00:05.00] Hello world",
            hasWordSync = true,
            lyricsfile = wordSyncYaml,
        )

        val winner = listOf(lineTrack, wrongTitleWordTrack).bestMatchingFor(
            duration = 120,
            trackName = "Test Song",
            artistName = "Test Artist",
        )
        assertEquals(30, winner?.id)
    }

    @Test
    fun `parses 2-space indented YAML lyricsfile cleanly`() {
        val yaml = """
            version: '1.0'
            lines:
              - text: Hello world
                start_ms: 1000
                words:
                  - text: 'Hello '
                    start_ms: 1000
                  - text: world
                    start_ms: 1500
              - text: Second line
                start_ms: 3000
                words:
                  - text: 'Second '
                    start_ms: 3000
                  - text: line
                    start_ms: 3600
        """.trimIndent()

        val lrc = parseLyricsFileToRichLrc(yaml)
        assertNotNull(lrc)
        val lines = lrc!!.lines()
        assertEquals(2, lines.size)
        assertEquals("[00:01.000]<00:01.000>Hello <00:01.500>world", lines[0])
        assertEquals("[00:03.000]<00:03.000>Second <00:03.600>line", lines[1])
    }

    @Test
    fun `bestMatchingFor rejects unrelated artists, huge duration gaps, and short substring collisions`() {
        val wrongArtist = Track(
            id = 100,
            trackName = "Midnight",
            artistName = "Completely Other Artist",
            duration = 180.0,
            plainLyrics = "Some lyrics",
            syncedLyrics = "[00:10.00] Some lyrics",
        )
        val wrongDurationPlain = Track(
            id = 101,
            trackName = "Midnight",
            artistName = "Target Artist",
            duration = 320.0,
            plainLyrics = "Long mix plain lyrics",
            syncedLyrics = null,
        )
        val shortSubstringMatch = Track(
            id = 102,
            trackName = "Up",
            artistName = "Target Artist",
            duration = 180.0,
            plainLyrics = "Wrong short song",
            syncedLyrics = "[00:05.00] Wrong short song",
        )

        assertNull(
            listOf(wrongArtist, wrongDurationPlain).bestMatchingFor(
                duration = 180,
                trackName = "Midnight",
                artistName = "Target Artist",
            ),
        )
        assertNull(
            listOf(shortSubstringMatch).bestMatchingFor(
                duration = 180,
                trackName = "Wake Up In The Morning",
                artistName = "Target Artist",
            ),
        )
    }

    @Test
    fun `bestMatchingFor matches multi-artist collaborators without allowing unrelated artists`() {
        val collaboratorTrack = Track(
            id = 200,
            trackName = "Ocean Eyes",
            artistName = "Hindia",
            duration = 200.0,
            plainLyrics = null,
            syncedLyrics = "[00:12.00] Ocean eyes",
        )

        val winner = listOf(collaboratorTrack).bestMatchingFor(
            duration = 202,
            trackName = "Ocean Eyes",
            artistName = "Hindia, Baskara Putra",
        )
        assertEquals(200, winner?.id)
    }

    @Test
    fun `parseLyricsFileToRichLrc inserts bare end_ms timestamp only for gaps at least 5 seconds`() {
        val yaml = """
            version: '1.0'
            lines:
            - text: First line
              start_ms: 1000
              end_ms: 4000
              words:
              - text: 'First '
                start_ms: 1000
              - text: line
                start_ms: 2000
            - text: After long solo
              start_ms: 12000
              end_ms: 15000
              words:
              - text: 'After '
                start_ms: 12000
              - text: solo
                start_ms: 13000
        """.trimIndent()

        val lrc = parseLyricsFileToRichLrc(yaml)
        assertNotNull(lrc)
        val lines = lrc!!.lines()
        // Gap between line 0 end (4000ms) and line 1 start (12000ms) is 8000ms >= 5000ms -> bare marker inserted
        // No bare marker inserted after last line!
        assertEquals(3, lines.size)
        assertEquals("[00:04.000]", lines[1])
    }

    @Test
    fun `buildAutoTempoCandidate supports word-synced lyricsfile`() {
        val wordYaml = buildString {
            appendLine("version: '1.0'")
            appendLine("lines:")
            for (i in 1..8) {
                val ms = i * 10_000
                appendLine("- text: Line $i")
                appendLine("  start_ms: $ms")
                appendLine("  words:")
                appendLine("  - text: 'Line '")
                appendLine("    start_ms: $ms")
                appendLine("  - text: '$i'")
                appendLine("    start_ms: ${ms + 500}")
            }
        }
        val orig = Track(
            id = 99,
            trackName = "Nightcall",
            artistName = "Kavinsky",
            duration = 200.0,
            hasWordSync = true,
            lyricsfile = wordYaml,
        )
        val candidate = LrcLib.buildAutoTempoCandidate(listOf(orig), "Nightcall (Slowed)", "Kavinsky", 240, null)
        assertNotNull(candidate)
        assertTrue(candidate!!.isWordSynced)
        assertTrue(candidate.isAutoTempo)
        assertTrue(candidate.lyrics.contains("[00:12.000]<00:12.000>Line"))
    }
}
