/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.getSystemService
import com.convx.music.constants.AudioQuality
import com.convx.music.db.MusicDatabase
import com.music.innertube.models.YouTubeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.nio.ByteBuffer

data class ResolvedRingtoneSource(
    val uri: String,
    val userAgent: String? = null,
    val localPath: String? = null,
)

object RingtoneHelper {

    suspend fun resolveStreamSource(
        context: Context,
        songId: String,
        database: MusicDatabase? = null,
    ): ResolvedRingtoneSource? = withContext(Dispatchers.IO) {
        try {
            val isDirectLocalUri = songId.startsWith("content://") || songId.startsWith("file://")
            val songEntity = database?.song(songId)?.first()?.song
            if (isDirectLocalUri || songEntity?.isLocal == true) {
                val localSource = songId
                val uriStr = if (localSource.startsWith("content://") || localSource.startsWith("file://")) {
                    localSource
                } else {
                    File(localSource).toURI().toString()
                }
                return@withContext ResolvedRingtoneSource(
                    uri = uriStr,
                    userAgent = null,
                    localPath = localSource,
                )
            }

            val connectivityManager = context.getSystemService<ConnectivityManager>() ?: return@withContext null
            val audioQuality = AudioQuality.LOW

            val result = YTPlayerUtils.playerResponseForPlayback(
                videoId = songId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
            )
            val data = result.getOrNull() ?: return@withContext null
            val url = data.streamUrl ?: return@withContext null
            ResolvedRingtoneSource(
                uri = url,
                userAgent = data.clientUserAgent,
                localPath = null,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun getStreamUrl(context: Context, songId: String): String? =
        resolveStreamSource(context, songId)?.uri

    suspend fun downloadAndTrimAsRingtone(
        context: Context,
        songId: String,
        title: String,
        artist: String,
        startMs: Long,
        endMs: Long,
        onProgress: (Float, String) -> Unit,
        onComplete: (Boolean, String, Uri?) -> Unit,
        database: MusicDatabase? = null,
    ) = withContext(Dispatchers.IO) {
        val safeSongId = run {
            val cleaned = songId.replace(Regex("[^A-Za-z0-9_-]"), "_").trim('_').takeLast(32).ifBlank { "track" }
            if (cleaned == songId) cleaned
            else "${cleaned}_${(songId.hashCode().toLong() and 0xffffffffL).toString(16)}"
        }
        val tempFile = File(context.cacheDir, "temp_ringtone_source_$safeSongId")
        var trimmedFile: File? = null
        try {
            if (endMs <= startMs + 250L) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Selected ringtone duration is too short", null)
                }
                return@withContext
            }

            withContext(Dispatchers.Main) {
                onProgress(0.05f, "Getting audio stream...")
            }

            val source = resolveStreamSource(context, songId, database)
            if (source == null) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Failed to get audio stream", null)
                }
                return@withContext
            }

            withContext(Dispatchers.Main) {
                onProgress(0.1f, "Fetching audio...")
            }

            if (source.localPath != null) {
                val inputStream = when {
                    source.localPath.startsWith("content://") || source.localPath.startsWith("file://") ->
                        context.contentResolver.openInputStream(Uri.parse(source.localPath))
                    else ->
                        File(source.localPath).takeIf { it.exists() }?.inputStream()
                }
                if (inputStream == null) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "Failed to read local audio file", null)
                    }
                    return@withContext
                }
                inputStream.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                withContext(Dispatchers.Main) {
                    onProgress(0.5f, "Local audio loaded")
                }
            } else {
                val connection = (java.net.URL(source.uri).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", source.userAgent ?: YouTubeClient.USER_AGENT_WEB)
                    if ((source.userAgent ?: "").contains("Mozilla", ignoreCase = true)) {
                        setRequestProperty("Origin", YouTubeClient.ORIGIN_YOUTUBE_MUSIC)
                        setRequestProperty("Referer", YouTubeClient.REFERER_YOUTUBE_MUSIC)
                    }
                }
                try {
                    connection.connect()
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        throw IOException("HTTP $code downloading audio stream")
                    }
                    val contentLength = connection.contentLengthLong

                    connection.inputStream.use { input ->
                        tempFile.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            var bytesRead: Int
                            var totalBytesRead = 0L

                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                output.write(buffer, 0, bytesRead)
                                totalBytesRead += bytesRead

                                if (contentLength > 0L) {
                                    val progress = 0.1f + (totalBytesRead.toFloat() / contentLength) * 0.4f
                                    withContext(Dispatchers.Main) {
                                        onProgress(progress, "Downloading... ${(progress * 100).toInt()}%")
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            }

            if (!tempFile.exists() || tempFile.length() == 0L) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Failed to prepare source file", null)
                }
                return@withContext
            }

            withContext(Dispatchers.Main) {
                onProgress(0.6f, "Processing audio...")
            }

            trimmedFile = trimAudio(tempFile, context.cacheDir, "trimmed_ringtone_$safeSongId", startMs, endMs)
            val (outputFile, outputMimeType, outputExt) = if (trimmedFile != null && trimmedFile.exists() && trimmedFile.length() > 0L) {
                val ext = trimmedFile.extension.lowercase()
                val mime = when (ext) {
                    "ogg" -> "audio/ogg"
                    "m4a", "mp4" -> "audio/mp4"
                    else -> detectAudioContainer(trimmedFile).second
                }
                Triple(trimmedFile, mime, ext)
            } else {
                // Fallback to untrimmed source using its ACTUAL container extension & MIME
                // (never mislabel WebM/MP3/OGG bytes as .m4a!).
                val (detectedExt, detectedMime) = detectAudioContainer(tempFile)
                val fallbackFile = File(context.cacheDir, "trimmed_ringtone_$safeSongId.$detectedExt")
                tempFile.copyTo(fallbackFile, overwrite = true)
                trimmedFile = fallbackFile
                Triple(fallbackFile, detectedMime, detectedExt)
            }

            if (!outputFile.exists() || outputFile.length() == 0L) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "Failed to process audio or output is empty", null)
                }
                return@withContext
            }

            withContext(Dispatchers.Main) {
                onProgress(0.85f, "Saving ringtone...")
            }

            val safeTitle = title.replace(Regex("[^\\p{L}\\p{N}\\s_-]"), "").trim().ifBlank { "ringtone" }
            val fileName = "${safeTitle}_trimmed_$safeSongId.$outputExt"

            val ringtoneUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, outputMimeType)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES)
                    put(MediaStore.Audio.Media.IS_RINGTONE, true)
                    put(MediaStore.Audio.Media.IS_NOTIFICATION, true)
                    put(MediaStore.Audio.Media.IS_ALARM, true)
                    put(MediaStore.Audio.Media.TITLE, "$title (Ringtone)")
                    put(MediaStore.Audio.Media.ARTIST, artist)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }

                val uri = context.contentResolver.insert(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    contentValues
                ) ?: throw IOException("Failed to create MediaStore entry")

                try {
                    val outStream = context.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Failed to open MediaStore output stream")
                    val copiedBytes = outStream.use { outputStream ->
                        outputFile.inputStream().use { inputStream ->
                            inputStream.copyTo(outputStream)
                        }
                    }
                    if (copiedBytes <= 0L) {
                        throw IOException("Zero bytes written to MediaStore ringtone")
                    }

                    contentValues.clear()
                    contentValues.put(MediaStore.Audio.Media.IS_PENDING, 0)
                    context.contentResolver.update(uri, contentValues, null, null)
                    uri
                } catch (e: Exception) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    throw e
                }
            } else {
                if (androidx.core.content.ContextCompat.checkSelfPermission(
                        context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    throw Exception("Storage permission required to save ringtones on this Android version")
                }
                val ringtonesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES)
                if (!ringtonesDir.exists()) ringtonesDir.mkdirs()

                val file = File(ringtonesDir, fileName)
                outputFile.copyTo(file, overwrite = true)

                val contentValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.DATA, file.absolutePath)
                    put(MediaStore.Audio.Media.TITLE, "$title (Ringtone)")
                    put(MediaStore.Audio.Media.ARTIST, artist)
                    put(MediaStore.Audio.Media.MIME_TYPE, outputMimeType)
                    put(MediaStore.Audio.Media.IS_RINGTONE, true)
                    put(MediaStore.Audio.Media.IS_NOTIFICATION, true)
                    put(MediaStore.Audio.Media.IS_ALARM, true)
                }

                context.contentResolver.insert(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    contentValues
                ) ?: Uri.fromFile(file)
            }

            withContext(Dispatchers.Main) {
                onProgress(0.95f, "Song saved to Ringtones...")
                onProgress(1f, "Done!")
                onComplete(true, "\"$title\" added to system ringtones. Please select it from settings.", ringtoneUri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            withContext(Dispatchers.Main) {
                onComplete(false, "Error: ${e.message}", null)
            }
        } finally {
            runCatching { tempFile.delete() }
            runCatching { trimmedFile?.delete() }
        }
    }

    private fun detectAudioContainer(file: File): Pair<String, String> {
        val header = ByteArray(12)
        val read = runCatching {
            file.inputStream().use { it.read(header) }
        }.getOrDefault(0)
        if (read >= 4) {
            // EBML / WebM / Matroska
            if (header[0] == 0x1A.toByte() && header[1] == 0x45.toByte() &&
                header[2] == 0xDF.toByte() && header[3] == 0xA3.toByte()
            ) {
                return "webm" to "audio/webm"
            }
            // OggS
            if (header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() &&
                header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte()
            ) {
                return "ogg" to "audio/ogg"
            }
            // fLaC
            if (header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
            ) {
                return "flac" to "audio/flac"
            }
            // ID3 or MP3 frame sync
            if ((header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()) ||
                (header[0] == 0xFF.toByte() && (header[1].toInt() and 0xE0) == 0xE0)
            ) {
                return "mp3" to "audio/mpeg"
            }
            // RIFF/WAVE
            if (header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte()
            ) {
                return "wav" to "audio/wav"
            }
        }
        if (read >= 8 &&
            header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
        ) {
            return "m4a" to "audio/mp4"
        }
        return "m4a" to "audio/mp4"
    }

    private suspend fun trimAudio(
        inputFile: File,
        outputDir: File,
        baseName: String,
        startMs: Long,
        endMs: Long,
    ): File? = withContext(Dispatchers.IO) {
        if (endMs <= startMs + 250L) return@withContext null
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var outputFile: File? = null
        try {
            extractor.setDataSource(inputFile.absolutePath)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext null
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()

            val (muxerFormat, extension) = when {
                mime.contains("opus", ignoreCase = true) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG to "ogg"
                mime.contains("mp4a", ignoreCase = true) ->
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4 to "m4a"
                else -> return@withContext null
            }

            val out = File(outputDir, "$baseName.$extension")
            outputFile = out
            if (out.exists()) out.delete()
            extractor.selectTrack(trackIndex)

            val createdMuxer = MediaMuxer(out.absolutePath, muxerFormat)
            muxer = createdMuxer
            val muxerTrackIndex = createdMuxer.addTrack(format)
            createdMuxer.start()
            muxerStarted = true

            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = endMs * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val buffer = ByteBuffer.allocate(1 shl 20)
            val bufferInfo = MediaCodec.BufferInfo()
            var firstSampleUs = -1L
            var lastPtsUs = -1L
            var samplesWritten = 0

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                val sampleTimeUs = extractor.sampleTime
                if (sampleSize < 0 || sampleTimeUs < 0 || sampleTimeUs >= endUs) break

                if (firstSampleUs < 0L) {
                    firstSampleUs = sampleTimeUs
                }
                val rawPtsUs = (sampleTimeUs - firstSampleUs).coerceAtLeast(0L)
                val monotonicPtsUs = if (lastPtsUs >= 0L && rawPtsUs <= lastPtsUs) {
                    lastPtsUs + 1L
                } else {
                    rawPtsUs
                }
                lastPtsUs = monotonicPtsUs

                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = monotonicPtsUs
                bufferInfo.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                createdMuxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                samplesWritten++
                if (!extractor.advance()) break
            }

            if (samplesWritten == 0) {
                out.delete()
                return@withContext null
            }
            out
        } catch (e: CancellationException) {
            outputFile?.delete()
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            outputFile?.delete()
            null
        } finally {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    fun openRingtoneSettings(context: Context, ringtoneUri: Uri? = null) {
        try {
            // ACTION_RINGTONE_PICKER requires startActivityForResult and does not apply
            // changes on its own when launched via startActivity; open Sound Settings so
            // the user can directly select and apply the saved ringtone.
            val intent = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            runCatching {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }

    fun hasSettingsPermission(context: Context): Boolean {
        return true
    }

    fun requestSettingsPermission(context: Context) {
        // Do nothing, permission is no longer requested
    }
}
