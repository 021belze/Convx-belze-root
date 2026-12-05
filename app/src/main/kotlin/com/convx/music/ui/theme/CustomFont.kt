/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.ui.theme

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.convx.music.constants.CustomFontArtistOnlyKey
import com.convx.music.constants.CustomFontEnabledKey
import com.convx.music.constants.CustomFontPathKey
import com.convx.music.utils.rememberPreference
import java.io.File

/** Where installed custom fonts live, one file per install (old one is deleted on replace). */
internal fun customFontDir(context: Context) = File(context.filesDir, "custom_fonts").apply { mkdirs() }

private const val MAX_CUSTOM_FONT_BYTES = 25L * 1024 * 1024

internal fun isValidFontMagicBytes(header: ByteArray): Boolean {
    if (header.size < 4) return false
    val b0 = header[0].toInt() and 0xFF
    val b1 = header[1].toInt() and 0xFF
    val b2 = header[2].toInt() and 0xFF
    val b3 = header[3].toInt() and 0xFF
    val isTtf = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
    val tag = String(byteArrayOf(b0.toByte(), b1.toByte(), b2.toByte(), b3.toByte()), Charsets.US_ASCII)
    return isTtf || tag == "OTTO" || tag == "true" || tag == "ttcf"
}

/**
 * Copies a user-picked font file into app storage so it survives without a
 * persistable URI permission, validates its magic bytes and [android.graphics.Typeface],
 * and only deletes the previous font after the new file is verified and renamed.
 */
fun copyCustomFont(context: Context, source: Uri): String? {
    val displayName = runCatching {
        context.contentResolver.query(source, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
        }
    }.getOrNull() ?: source.lastPathSegment.orEmpty()

    val extension = displayName.substringAfterLast('.', "").lowercase()
    if (extension != "ttf" && extension != "otf") return null

    val dir = customFontDir(context)
    val stamp = System.currentTimeMillis()
    val tempFile = File(dir, "custom_font_$stamp.tmp")
    return try {
        val input = context.contentResolver.openInputStream(source) ?: return null
        input.use { stream ->
            tempFile.outputStream().use { out ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_CUSTOM_FONT_BYTES) {
                        tempFile.delete()
                        return null
                    }
                    out.write(buffer, 0, read)
                }
            }
        }
        val header = tempFile.inputStream().use { stream ->
            val buf = ByteArray(4)
            val read = stream.read(buf)
            if (read == 4) buf else ByteArray(0)
        }
        if (!isValidFontMagicBytes(header)) {
            tempFile.delete()
            return null
        }
        val typefaceOk = runCatching { android.graphics.Typeface.createFromFile(tempFile) }.isSuccess
        if (!typefaceOk) {
            tempFile.delete()
            return null
        }
        val dest = File(dir, "custom_font_$stamp.$extension")
        if (!tempFile.renameTo(dest)) {
            tempFile.delete()
            return null
        }
        dir.listFiles()?.forEach { file ->
            if (file.name != dest.name) file.delete()
        }
        dest.absolutePath
    } catch (_: Throwable) {
        tempFile.delete()
        null
    }
}

/** Loads the installed custom font file, or null if unset/missing/unreadable. */
@Composable
private fun rememberInstalledCustomFont(): FontFamily? {
    val (enabled) = rememberPreference(CustomFontEnabledKey, defaultValue = false)
    val (path) = rememberPreference(CustomFontPathKey, defaultValue = "")
    return remember(enabled, path) {
        if (!enabled || path.isEmpty()) return@remember null
        val file = File(path)
        if (!file.exists()) return@remember null
        runCatching { FontFamily(Font(file)) }.getOrNull()
    }
}

/**
 * The user's installed custom font, applied to [AppTypography] app-wide —
 * null (falls through to the default Material typeface) whenever the font is
 * off/missing, OR when the user scoped it to artist names only via
 * [CustomFontArtistOnlyKey], in which case [rememberCustomArtistFontFamily]
 * is what artist-name call sites use instead.
 */
@Composable
fun rememberCustomFontFamily(): FontFamily? {
    val font = rememberInstalledCustomFont()
    val (artistOnly) = rememberPreference(CustomFontArtistOnlyKey, defaultValue = false)
    return if (artistOnly) null else font
}

/**
 * The user's installed custom font for artist-name text specifically —
 * applies regardless of the artist-only scope setting (it's always a subset
 * of "everywhere"). Mirrors [rememberBrandFontFamily]'s call sites.
 */
@Composable
fun rememberCustomArtistFontFamily(): FontFamily? = rememberInstalledCustomFont()
