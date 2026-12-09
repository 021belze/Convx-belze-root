/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.convx.music.constants.LocalExcludedFoldersKey
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.AlbumEntity
import com.convx.music.db.entities.ArtistEntity
import com.convx.music.db.entities.SongAlbumMap
import com.convx.music.db.entities.SongArtistMap
import com.convx.music.db.entities.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

object LocalAudioScanner {

    private const val MIN_DURATION_MS = 15_000L // 15 seconds - skip ringtones, notifications

    data class ScanResult(
        val totalFound: Int,
        val newSongs: Int,
        val skippedExisting: Int,
    )

    /**
     * Excluded folders are read here rather than passed in. They used to be a parameter
     * defaulting to an empty set, and two of the four callers (Home's pull-to-refresh and
     * the auto-playlist scan) never passed it — so excluding a folder in settings dropped
     * its songs, and then the very next refresh imported every one of them straight back.
     * Reading the preference at the one place that acts on it makes every caller correct.
     */
    suspend fun scanAndInsert(
        context: Context,
        database: MusicDatabase,
    ): ScanResult =
        withContext(Dispatchers.IO) {
            val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
            if (ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) {
                Timber.tag("LocalAudioScanner").w("Skipping local audio scan: missing $permission")
                return@withContext ScanResult(totalFound = 0, newSongs = 0, skippedExisting = 0)
            }

            var totalFound = 0
            var newSongs = 0
            var skippedExisting = 0
            var queriedAnyCollection = false
            val foundSongIds = HashSet<String>()

            val excludedFolders = decodeExcludedFolders(
                context.dataStore.data.first()[LocalExcludedFoldersKey] ?: "",
            )

            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.DATE_MODIFIED,
                MediaStore.Audio.Media.YEAR,
                LocalFolderIndex.pathColumn,
            )

            // IS_MUSIC alone misses files whose scanner flag isn't set (common
            // for FLAC/OGG/OPUS from downloads) — accept anything with an
            // audio/* mime type too. Duration floor still filters ringtones.
            val selection =
                "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%')" +
                    " AND ${MediaStore.Audio.Media.DURATION} >= ?"
            val selectionArgs = arrayOf(MIN_DURATION_MS.toString())
            val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

            // EXTERNAL_CONTENT_URI only covers the primary shared volume, so
            // songs on an SD card / secondary volume were never found. Query
            // every mounted external volume (API 29+); pre-29 has just the one.
            val collections = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.getExternalVolumeNames(context).map { volume ->
                    MediaStore.Audio.Media.getContentUri(volume)
                }
            } else {
                listOf(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
            }

            data class PendingLocalTrack(
                val songEntity: SongEntity,
                val artistEntity: ArtistEntity,
                val songArtistMap: SongArtistMap,
                val albumEntity: AlbumEntity?,
                val songAlbumMap: SongAlbumMap?,
            )
            val pendingBatch = ArrayList<PendingLocalTrack>(50)

            suspend fun flushPendingBatch() {
                if (pendingBatch.isEmpty()) return
                val snapshot = pendingBatch.toList()
                pendingBatch.clear()
                try {
                    database.withTransaction {
                        snapshot.forEach { item ->
                            upsert(item.songEntity)
                            insert(item.artistEntity)
                            insert(item.songArtistMap)
                            item.albumEntity?.let { insert(it) }
                            item.songAlbumMap?.let { insert(it) }
                        }
                    }
                    snapshot.forEach { item ->
                        foundSongIds.add(item.songEntity.id)
                        newSongs++
                    }
                } catch (e: Exception) {
                    Timber.tag("LocalAudioScanner").w(e, "Batch insert failed (${snapshot.size} tracks); falling back per-row")
                    snapshot.forEach { item ->
                        try {
                            database.withTransaction {
                                upsert(item.songEntity)
                                insert(item.artistEntity)
                                insert(item.songArtistMap)
                                item.albumEntity?.let { insert(it) }
                                item.songAlbumMap?.let { insert(it) }
                            }
                            foundSongIds.add(item.songEntity.id)
                            newSongs++
                        } catch (rowErr: Exception) {
                            Timber.tag("LocalAudioScanner").w(rowErr, "Failed to insert ${item.songEntity.title}")
                        }
                    }
                }
            }

            val existingLocalIds = database.localSongIds().toHashSet()
            val missingInLibraryIds = database.localSongIdsMissingInLibrary().toHashSet()
            val queuedNewIds = HashSet<String>()
            val excludedIdsToDelete = ArrayList<String>()

            collections.forEach { collection ->
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )?.use { cursor ->
                queriedAnyCollection = true
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val dateModifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val yearColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val pathColumnIndex = cursor.getColumnIndexOrThrow(LocalFolderIndex.pathColumn)

                while (cursor.moveToNext()) {
                    totalFound++
                    val id = cursor.getLong(idColumn)
                    val title = cursor.getString(titleColumn) ?: "Unknown"
                    val artistName = cursor.getString(artistColumn) ?: "Unknown Artist"
                    val albumName = cursor.getString(albumColumn)
                        ?.trim()
                        ?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                    val albumId = cursor.getLong(albumIdColumn)
                    val durationMs = cursor.getLong(durationColumn)
                    val dateAdded = cursor.getLong(dateAddedColumn)
                    val dateModified = cursor.getLong(dateModifiedColumn)
                    val year = cursor.getInt(yearColumn)
                    val folderPath = cursor.getString(pathColumnIndex)
                        ?.let { LocalFolderIndex.folderPathOf(it) }
                        ?: ""

                    val contentUri = ContentUris.withAppendedId(
                        collection,
                        id,
                    ).toString()

                    val albumArtUri = if (albumId > 0) {
                        ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            albumId,
                        ).toString()
                    } else {
                        null
                    }

                    val songId = contentUri

                    // Prefix match, not equality: excluding "Music/Podcasts" has to take
                    // its subfolders with it, and a folder picked by hand in settings is
                    // usually a parent of the ones MediaStore actually reports.
                    if (folderPath != null && excludedFolders.any {
                            it.isNotBlank() && (folderPath == it || folderPath.startsWith("$it/"))
                        }
                    ) {
                        // Already imported from a folder that's since been excluded —
                        // remove it so toggling the folder off actually takes effect,
                        // not just "no new songs from here" going forward.
                        if (existingLocalIds.remove(songId)) {
                            excludedIdsToDelete.add(songId)
                        }
                        continue
                    }

                    if (songId in existingLocalIds) {
                        foundSongIds.add(songId)
                        // Rows written before the scanner recorded DATE_ADDED have a null
                        // inLibrary, and this branch used to skip them forever — so
                        // "Recently added" stayed a no-op for anyone whose library was
                        // scanned by an older build, however many times they rescanned.
                        // Backfill the dates only; everything else about the row is left
                        // alone so a rescan never clobbers user edits.
                        if (missingInLibraryIds.remove(songId)) {
                            val existingSong = database.getSongById(songId)
                            if (existingSong != null && existingSong.song.inLibrary == null) {
                                runCatching {
                                    database.withTransaction {
                                        upsert(
                                            existingSong.song.copy(
                                                inLibrary = java.time.Instant.ofEpochSecond(dateAdded)
                                                    .atZone(java.time.ZoneId.systemDefault())
                                                    .toLocalDateTime(),
                                                dateModified = existingSong.song.dateModified
                                                    ?: java.time.Instant.ofEpochSecond(dateModified)
                                                        .atZone(java.time.ZoneId.systemDefault())
                                                        .toLocalDateTime(),
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                        skippedExisting++
                        continue
                    }

                    if (!queuedNewIds.add(songId)) {
                        continue
                    }

                    val artistId = "local_artist_${artistName.hashCode()}"
                    val albumIdStr = albumName?.let { "local_album_${it.hashCode()}" }

                    // Insert song entity
                    val songEntity = SongEntity(
                        id = songId,
                        title = title,
                        duration = (durationMs / 1000).toInt(),
                        thumbnailUrl = albumArtUri,
                        albumId = albumIdStr,
                        albumName = albumName,
                        year = if (year > 0) year else null,
                        dateModified = java.time.Instant.ofEpochSecond(dateModified)
                            .atZone(java.time.ZoneId.systemDefault())
                            .toLocalDateTime(),
                        isLocal = true,
                        // The file's real MediaStore DATE_ADDED, not the scan time —
                        // scanning stamps every song with the same instant, which makes
                        // "Date added" sorting meaningless. dateAdded was already being
                        // read here and discarded.
                        inLibrary = java.time.Instant.ofEpochSecond(dateAdded)
                            .atZone(java.time.ZoneId.systemDefault())
                            .toLocalDateTime(),
                    )

                    pendingBatch.add(
                        PendingLocalTrack(
                            songEntity = songEntity,
                            artistEntity = ArtistEntity(
                                id = artistId,
                                name = artistName,
                                isLocal = true,
                            ),
                            songArtistMap = SongArtistMap(
                                songId = songId,
                                artistId = artistId,
                                position = 0,
                            ),
                            albumEntity = if (albumIdStr != null && albumName != null) {
                                AlbumEntity(
                                    id = albumIdStr,
                                    title = albumName,
                                    thumbnailUrl = albumArtUri,
                                    songCount = 1,
                                    duration = (durationMs / 1000).toInt(),
                                    year = if (year > 0) year else null,
                                    isLocal = true,
                                    inLibrary = java.time.LocalDateTime.now(),
                                )
                            } else null,
                            songAlbumMap = if (albumIdStr != null && albumName != null) {
                                SongAlbumMap(
                                    songId = songId,
                                    albumId = albumIdStr,
                                    index = 0,
                                )
                            } else null,
                        )
                    )
                    if (pendingBatch.size >= 50) {
                        flushPendingBatch()
                    }
                }
            }
            }
            flushPendingBatch()

            if (excludedIdsToDelete.isNotEmpty()) {
                excludedIdsToDelete.chunked(50).forEach { chunk ->
                    runCatching {
                        database.withTransaction {
                            chunk.forEach { id -> deleteSongById(id) }
                        }
                    }
                }
            }

            if (queriedAnyCollection) {
                val staleSongIds = existingLocalIds.filter { it !in foundSongIds }
                if (staleSongIds.isNotEmpty()) {
                    staleSongIds.chunked(50).forEach { chunk ->
                        runCatching {
                            database.withTransaction {
                                chunk.forEach { id -> deleteSongById(id) }
                            }
                        }
                    }
                }
                database.albumsLocalByRowIdAsc().first().forEach { album ->
                    val songs = database.albumSongs(album.id).first()
                    if (songs.isEmpty()) {
                        runCatching { database.delete(album.album) }
                    } else {
                        val totalDuration = songs.sumOf { it.song.duration.coerceAtLeast(0) }
                        if (album.album.songCount != songs.size || album.album.duration != totalDuration) {
                            runCatching {
                                database.update(
                                    album.album.copy(
                                        songCount = songs.size,
                                        duration = totalDuration,
                                    )
                                )
                            }
                        }
                    }
                }
                database.artistsLocalByRowIdAsc().first().forEach { artist ->
                    val songs = database.artistSongsByCreateDateAsc(artist.id).first()
                    if (songs.isEmpty()) {
                        runCatching { database.delete(artist.artist) }
                    }
                }
            }

            Timber.tag("LocalAudioScanner")
                .i("Scan complete: totalFound=$totalFound, newSongs=$newSongs, skippedExisting=$skippedExisting")

            ScanResult(
                totalFound = totalFound,
                newSongs = newSongs,
                skippedExisting = skippedExisting,
            )
        }
}
