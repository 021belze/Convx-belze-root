/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.lyrics

import android.content.Context
import com.music.lrclib.LrcLib
import com.convx.music.constants.EnableLrcLibKey
import com.convx.music.utils.dataStore
import com.convx.music.utils.get

object LrcLibLyricsProvider : LyricsProvider {
    override val name = "LrcLib"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableLrcLibKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = LrcLib.getLyrics(title, artist, duration, album)

    override suspend fun getAllLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
        callback: (String) -> Unit,
    ) {
        LrcLib.getAllLyrics(title, artist, duration, album, callback)
    }

    override suspend fun getAllLyricsResults(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
        callback: (LyricsResult) -> Unit,
    ) {
        LrcLib.getAllLyricsCandidates(title, artist, duration, album) { candidate ->
            callback(
                LyricsResult(
                    providerName = if (candidate.isAutoTempo) "LrcLib (Auto-Tempo)" else name,
                    lyrics = candidate.lyrics,
                    trackName = candidate.trackName,
                    artistName = candidate.artistName,
                    albumName = candidate.albumName,
                    durationSeconds = candidate.durationSeconds,
                    isWordSynced = candidate.isWordSynced,
                    isSynced = candidate.isSynced,
                    firstVocalSeconds = candidate.firstVocalSeconds,
                    variantTag = candidate.variantTag,
                    isAutoTempo = candidate.isAutoTempo,
                )
            )
        }
    }
}
