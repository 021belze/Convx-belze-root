/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.viewmodels

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.convx.music.MainActivity
import com.convx.music.R
import com.convx.music.db.InternalDatabase
import com.convx.music.db.MusicDatabase
import com.convx.music.db.entities.ArtistEntity
import com.convx.music.db.entities.Song
import com.convx.music.db.entities.SongEntity
import com.convx.music.extensions.div
import com.convx.music.extensions.tryOrNull
import com.convx.music.extensions.zipInputStream
import com.convx.music.extensions.zipOutputStream
import com.convx.music.playback.MusicService
import com.convx.music.playback.MusicService.Companion.PERSISTENT_AUTOMIX_FILE
import com.convx.music.playback.MusicService.Companion.PERSISTENT_PLAYER_STATE_FILE
import com.convx.music.playback.MusicService.Companion.PERSISTENT_QUEUE_FILE
import com.convx.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import javax.inject.Inject
import kotlin.system.exitProcess

data class CsvImportState(
    val previewRows: List<List<String>> = emptyList(),
    val artistColumnIndex: Int = 0,
    val titleColumnIndex: Int = 1,
    val urlColumnIndex: Int = -1,
    val hasHeader: Boolean = true,
)

data class ConvertedSongLog(
    val title: String,
    val artists: String,
)

@HiltViewModel
class BackupRestoreViewModel @Inject constructor(
    val database: MusicDatabase,
) : ViewModel() {
    fun backup(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val out = appContext.contentResolver.openOutputStream(uri)
                    ?: error("Could not open output stream")
                out.use {
                    it.buffered().zipOutputStream().use { outputStream ->
                        (appContext.filesDir / "datastore" / SETTINGS_FILENAME).inputStream().buffered()
                            .use { inputStream ->
                                outputStream.putNextEntry(ZipEntry(SETTINGS_FILENAME))
                                inputStream.copyTo(outputStream)
                            }
                        database.checkpoint()
                        FileInputStream(database.openHelper.writableDatabase.path).use { inputStream ->
                            outputStream.putNextEntry(ZipEntry(InternalDatabase.DB_NAME))
                            inputStream.copyTo(outputStream)
                        }
                        // The Home background image/video itself is a plain file in
                        // filesDir, not a DataStore value — settings.preferences_pb
                        // above only carries the *path string* pointing at it. Without
                        // this, a restore on a fresh install left HomeBackgroundPathKey
                        // pointing at a file that no longer exists, so the background
                        // (and whatever color customization was derived from it)
                        // silently failed to show even though every other setting
                        // came back correctly.
                        appContext.filesDir.listFiles { file -> file.name.startsWith(HOME_BACKGROUND_FILE_PREFIX) }
                            ?.forEach { bgFile ->
                                bgFile.inputStream().use { inputStream ->
                                    outputStream.putNextEntry(ZipEntry("$HOME_BACKGROUND_ZIP_DIR/${bgFile.name}"))
                                    inputStream.copyTo(outputStream)
                                }
                            }
                    }
                }
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, R.string.backup_create_success, Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                reportException(it)
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, R.string.backup_create_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun restore(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            val stagingDir = File(appContext.cacheDir, "restore_staging_${System.currentTimeMillis()}")
            try {
                stagingDir.mkdirs()
                Timber.tag("RESTORE").i("Starting restore from URI: $uri")
                val stagedSettings = File(stagingDir, SETTINGS_FILENAME)
                val stagedDb = File(stagingDir, InternalDatabase.DB_NAME)
                val stagedBgFiles = mutableListOf<File>()
                var hasSettings = false
                var hasDb = false

                val raw = appContext.contentResolver.openInputStream(uri)
                    ?: error("Could not open input stream for uri: $uri")
                raw.use { stream ->
                    stream.zipInputStream().use { inputStream ->
                        var entry = tryOrNull { inputStream.nextEntry } // prevent ZipException
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                Timber.tag("RESTORE").i("Found zip entry: ${entry.name}")
                                when (entry.name) {
                                    SETTINGS_FILENAME -> {
                                        hasSettings = true
                                        stagedSettings.outputStream().use { outputStream ->
                                            inputStream.copyTo(outputStream)
                                        }
                                    }
                                    InternalDatabase.DB_NAME -> {
                                        hasDb = true
                                        stagedDb.outputStream().use { outputStream ->
                                            inputStream.copyTo(outputStream)
                                        }
                                    }
                                    else -> if (entry.name.startsWith("$HOME_BACKGROUND_ZIP_DIR/")) {
                                        val relative = entry.name.removePrefix("$HOME_BACKGROUND_ZIP_DIR/")
                                        val rootCanonical = appContext.filesDir.canonicalPath + File.separator
                                        val resolvedTarget = File(appContext.filesDir, relative)
                                        if (relative.isNotBlank() &&
                                            !relative.contains("..") &&
                                            resolvedTarget.canonicalPath.startsWith(rootCanonical)
                                        ) {
                                            val stagedBg = File(stagingDir, resolvedTarget.name)
                                            stagedBg.outputStream().use { outputStream ->
                                                inputStream.copyTo(outputStream)
                                            }
                                            stagedBgFiles.add(stagedBg)
                                        } else {
                                            Timber.tag("RESTORE").w("Blocked invalid zip entry path: ${entry.name}")
                                        }
                                    } else {
                                        Timber.tag("RESTORE").i("Skipping unexpected entry: ${entry.name}")
                                    }
                                }
                            }
                            entry = tryOrNull { inputStream.nextEntry } // prevent ZipException
                        }
                    }
                }

                if (!hasSettings && !hasDb && stagedBgFiles.isEmpty()) {
                    Timber.tag("RESTORE").w("No expected entries found in archive")
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, R.string.restore_failed, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                if (hasDb && !isValidSqliteFile(stagedDb)) {
                    Timber.tag("RESTORE").w("Staged database failed SQLite header validation")
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, R.string.restore_failed, Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                // Stop playback service before replacing DataStore/SQLite files.
                appContext.stopService(Intent(appContext, MusicService::class.java))

                if (hasSettings) {
                    Timber.tag("RESTORE").i("Restoring settings to datastore")
                    val targetSettings = appContext.filesDir / "datastore" / SETTINGS_FILENAME
                    targetSettings.parentFile?.mkdirs()
                    stagedSettings.copyTo(targetSettings, overwrite = true)
                }

                var databaseClosed = false
                try {
                    withContext(kotlinx.coroutines.NonCancellable) {
                        if (hasDb) {
                            Timber.tag("RESTORE").i("Restoring DB")
                            val dbPath = database.openHelper.writableDatabase.path
                            runCatching { database.checkpoint() }
                            com.convx.music.utils.CrashHandler.isRestoringDatabase = true
                            database.close()
                            databaseClosed = true
                            com.convx.music.db.clearArtistIdCache()
                            if (dbPath != null) {
                                File("$dbPath-wal").delete()
                                File("$dbPath-shm").delete()
                                stagedDb.copyTo(File(dbPath), overwrite = true)
                            }
                        }

                        stagedBgFiles.forEach { stagedBg ->
                            stagedBg.copyTo(appContext.filesDir.resolve(stagedBg.name), overwrite = true)
                        }

                        appContext.filesDir.resolve(PERSISTENT_QUEUE_FILE).delete()
                        appContext.filesDir.resolve(PERSISTENT_AUTOMIX_FILE).delete()
                        appContext.filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE).delete()
                        runCatching { stagingDir.deleteRecursively() }
                        appContext.startActivity(
                            Intent(appContext, MainActivity::class.java).addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            )
                        )
                        exitProcess(0)
                    }
                } catch (t: Throwable) {
                    if (databaseClosed) {
                        // DB singleton & executors are irreversibly closed; restart cleanly so
                        // the app never continues running with a dead database.
                        runCatching {
                            appContext.startActivity(
                                Intent(appContext, MainActivity::class.java).addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                )
                            )
                        }
                        exitProcess(0)
                    }
                    com.convx.music.utils.CrashHandler.isRestoringDatabase = false
                    throw t
                }
            } catch (e: Exception) {
                com.convx.music.utils.CrashHandler.isRestoringDatabase = false
                reportException(e)
                Timber.tag("RESTORE").e(e, "Restore failed")
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, R.string.restore_failed, Toast.LENGTH_SHORT).show()
                }
            } finally {
                stagingDir.deleteRecursively()
            }
        }
    }

    fun previewCsvFile(context: Context, uri: Uri): CsvImportState {
        val previewRows = mutableListOf<List<String>>()
        val csvState: CsvImportState
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val lines = stream.bufferedReader().readLines()
                val rowsToPreview = lines.take(6).map { parseCsvLine(it) }
                previewRows.addAll(rowsToPreview)

                val hasHeader = lines.isNotEmpty() && lines[0].contains(",")
                csvState = CsvImportState(
                    previewRows = previewRows,
                    hasHeader = hasHeader,
                )
                return csvState
            }
        }.onFailure {
            reportException(it)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(context.applicationContext, "Failed to preview CSV file", Toast.LENGTH_SHORT).show()
            }
        }
        return CsvImportState()
    }

    fun importPlaylistFromCsv(
        context: Context,
        uri: Uri,
        columnMapping: CsvImportState,
        onProgress: (Int) -> Unit = {},
        onLogUpdate: (List<ConvertedSongLog>) -> Unit = {},
    ): ArrayList<Song> {
        val songs = arrayListOf<Song>()
        val recentLogs = mutableListOf<ConvertedSongLog>()

        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val lines = stream.bufferedReader().readLines()
                val startIndex = if (columnMapping.hasHeader) 1 else 0
                val totalLines = lines.size - startIndex

                lines.drop(startIndex).forEachIndexed { index, line ->
                    val parts = parseCsvLine(line)

                    if (parts.isNotEmpty()) {
                        if (columnMapping.artistColumnIndex < parts.size && columnMapping.titleColumnIndex < parts.size) {
                            val title = parts[columnMapping.titleColumnIndex].trim()
                            val artistStr = parts[columnMapping.artistColumnIndex].trim()
                            val url = if (columnMapping.urlColumnIndex >= 0 && columnMapping.urlColumnIndex < parts.size) {
                                parts[columnMapping.urlColumnIndex].trim()
                            } else {
                                ""
                            }

                            if (title.isNotEmpty() && artistStr.isNotEmpty()) {
                                val artists = artistStr.split(";", ",").map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .map { ArtistEntity(id = "", name = it) }

                                val mockSong = Song(
                                    song = SongEntity(
                                        id = "",
                                        title = title,
                                    ),
                                    artists = artists,
                                )
                                songs.add(mockSong)

                                // Update log with last 3 songs
                                val logEntry = ConvertedSongLog(
                                    title = title,
                                    artists = artists.joinToString(", ") { it.name },
                                )
                                recentLogs.add(0, logEntry)
                                if (recentLogs.size > 3) {
                                    recentLogs.removeAt(recentLogs.size - 1)
                                }
                                onLogUpdate(recentLogs.toList())
                            }
                        }
                    }

                    // Update progress
                    val progress = ((index + 1) * 100) / totalLines
                    onProgress(progress.coerceIn(0, 99))
                }
            }
        }.onFailure {
            reportException(it)
            Timber.tag("CSV_IMPORT").e(it, "CSV import failed")
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(
                    context.applicationContext,
                    "Failed to import CSV file",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        if (songs.isEmpty()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(
                    context.applicationContext,
                    "No songs found. Invalid file, or perhaps no song matches were found.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        return songs
    }

    fun importPlaylistFromCsv(context: Context, uri: Uri): ArrayList<Song> {
        // Legacy method for compatibility
        return importPlaylistFromCsv(context, uri, CsvImportState())
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        var current = StringBuilder()
        var inQuotes = false

        for (char in line) {
            when {
                char == '"' -> inQuotes = !inQuotes
                char == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current = StringBuilder()
                }
                else -> current.append(char)
            }
        }
        result.add(current.toString())
        return result.map { it.trim().trim('"') }
    }

    fun loadM3UOnline(
        context: Context,
        uri: Uri,
    ): ArrayList<Song> {
        val songs = ArrayList<Song>()

        runCatching {
            context.applicationContext.contentResolver.openInputStream(uri)?.use { stream ->
                val lines = stream.bufferedReader().readLines()
                if (lines.first().startsWith("#EXTM3U")) {
                    lines.forEachIndexed { _, rawLine ->
                        if (rawLine.startsWith("#EXTINF:")) {
                            // maybe later write this to be more efficient
                            val artists =
                                rawLine.substringAfter("#EXTINF:").substringAfter(',').substringBefore(" - ").split(';')
                            val title = rawLine.substringAfter("#EXTINF:").substringAfter(',').substringAfter(" - ")

                            val mockSong = Song(
                                song = SongEntity(
                                    id = "",
                                    title = title,
                                ),
                                artists = artists.map { ArtistEntity("", it) },
                            )
                            songs.add(mockSong)

                        }
                    }
                }
            }
        }

        if (songs.isEmpty()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(
                    context.applicationContext,
                    "No songs found. Invalid file, or perhaps no song matches were found.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        return songs
    }

    private fun isValidSqliteFile(file: File): Boolean {
        if (!file.isFile || file.length() < 16L) return false
        val header = ByteArray(16)
        val read = file.inputStream().use { it.read(header) }
        return read == 16 && header.contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII))
    }

    companion object {
        const val SETTINGS_FILENAME = "settings.preferences_pb"

        // Matches HomeBackgroundSettings.kt's copyBackgroundMedia filename convention
        // ("home_background_<timestamp>.<ext>").
        private const val HOME_BACKGROUND_FILE_PREFIX = "home_background_"
        private const val HOME_BACKGROUND_ZIP_DIR = "home_background_files"
    }
}
