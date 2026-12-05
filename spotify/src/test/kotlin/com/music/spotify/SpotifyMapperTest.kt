package com.music.spotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class SpotifyMapperTest {

    @Test
    fun nonLatinDifferentTitlesDoNotFalseMatch() {
        val japaneseMismatch = SpotifyMapper.matchScore(
            spotifyTitle = "夜に駆ける",
            spotifyArtist = "YOASOBI",
            spotifyDurationMs = 261_000,
            candidateTitle = "群青",
            candidateArtist = "米津玄師",
            candidateDurationSec = 261,
        )
        assertTrue("Expected low score for unrelated Japanese songs, got $japaneseMismatch", japaneseMismatch < SpotifyMapper.minMatchThreshold())

        val koreanMismatch = SpotifyMapper.matchScore(
            spotifyTitle = "봄날",
            spotifyArtist = "방탄소년단",
            spotifyDurationMs = 274_000,
            candidateTitle = "사랑을 했다",
            candidateArtist = "아이콘",
            candidateDurationSec = 210,
        )
        assertTrue("Expected low score for unrelated Korean songs, got $koreanMismatch", koreanMismatch < SpotifyMapper.minMatchThreshold())

        val arabicMismatch = SpotifyMapper.matchScore(
            spotifyTitle = "تملي معاك",
            spotifyArtist = "عمرو دياب",
            spotifyDurationMs = 270_000,
            candidateTitle = "حبيبي يا نور العين",
            candidateArtist = "كاظم الساهر",
            candidateDurationSec = 270,
        )
        assertTrue("Expected low score for unrelated Arabic songs, got $arabicMismatch", arabicMismatch < SpotifyMapper.minMatchThreshold())
    }

    @Test
    fun nonLatinIdenticalTitlesMatchWithHighScore() {
        val japaneseExact = SpotifyMapper.matchScore(
            spotifyTitle = "夜に駆ける",
            spotifyArtist = "YOASOBI",
            spotifyDurationMs = 261_000,
            candidateTitle = "夜に駆ける",
            candidateArtist = "YOASOBI",
            candidateDurationSec = 261,
        )
        assertEquals(1.0, japaneseExact, 0.001)

        val koreanExact = SpotifyMapper.matchScore(
            spotifyTitle = "봄날",
            spotifyArtist = "방탄소년단",
            spotifyDurationMs = 274_000,
            candidateTitle = "봄날",
            candidateArtist = "방탄소년단",
            candidateDurationSec = 274,
        )
        assertEquals(1.0, koreanExact, 0.001)
    }

    @Test
    fun emptyOrPunctuationOnlyTitlesReturnZeroTextScore() {
        val score = SpotifyMapper.matchScore(
            spotifyTitle = "!!!",
            spotifyArtist = "???",
            spotifyDurationMs = 180_000,
            candidateTitle = "---",
            candidateArtist = "...",
            candidateDurationSec = 180,
        )
        // Only duration component (0.20 * 1.0) should contribute; text components must be 0.0
        assertEquals(0.20, score, 0.001)
    }

    @Test
    fun concurrentMatchingIsThreadSafe() {
        val executor = Executors.newFixedThreadPool(8)
        try {
            val tasks = (0 until 400).map { idx ->
                Callable {
                    val title = "トラック番号 $idx (Remastered)"
                    val artist = "アーティスト $idx"
                    SpotifyMapper.matchScore(
                        spotifyTitle = title,
                        spotifyArtist = artist,
                        spotifyDurationMs = 200_000,
                        candidateTitle = "トラック番号 $idx",
                        candidateArtist = artist,
                        candidateDurationSec = 200,
                    )
                }
            }
            val results = executor.invokeAll(tasks).map { it.get() }
            assertTrue(results.all { it >= 0.95 })
        } finally {
            executor.shutdownNow()
        }
    }
}
