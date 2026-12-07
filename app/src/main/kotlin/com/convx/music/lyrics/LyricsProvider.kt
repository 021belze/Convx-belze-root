/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.lyrics

import android.content.Context

interface LyricsProvider {
    val name: String

    fun isEnabled(context: Context): Boolean

    suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
    ): Result<String>

    suspend fun getAllLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
        callback: (String) -> Unit,
    ) {
        getLyrics(id, title, artist, duration, album)
            .onSuccess(callback)
            .onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (LyricsHelper.isTransientLyricsError(error)) throw error
            }
    }

    suspend fun getAllLyricsResults(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String? = null,
        callback: (LyricsResult) -> Unit,
    ) {
        getAllLyrics(id, title, artist, duration, album) { lyrics ->
            callback(
                LyricsResult(
                    providerName = name,
                    lyrics = lyrics,
                    isWordSynced = lyrics.contains("<"),
                    isSynced = LyricsUtils.TIME_REGEX.containsMatchIn(lyrics),
                )
            )
        }
    }
}
