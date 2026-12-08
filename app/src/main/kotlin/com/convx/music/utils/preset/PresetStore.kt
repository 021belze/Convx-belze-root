/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils.preset

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.convx.music.constants.CustomDensityScaleKey
import com.convx.music.constants.CustomFontPathKey
import com.convx.music.constants.DensityScaleKey
import com.convx.music.constants.DiyLayoutKey
import com.convx.music.constants.GridCardHeightOverrideKey
import com.convx.music.constants.GridColumnsOverrideKey
import com.convx.music.constants.GridSpacingKey
import com.convx.music.constants.HomeBackgroundBlurKey
import com.convx.music.constants.HomeBackgroundDimKey
import com.convx.music.constants.HomeBackgroundPathKey
import com.convx.music.constants.HomeBackgroundQualityKey
import com.convx.music.constants.HomeCardCornerRadiusOverrideKey
import com.convx.music.constants.HomeGridColumnsOverrideKey
import com.convx.music.constants.HomeHeroCardHeightOverrideKey
import com.convx.music.constants.LiquidGlassBlurRadiusKey
import com.convx.music.constants.LiquidGlassHighlightOpacityKey
import com.convx.music.constants.LiquidGlassLensAmountKey
import com.convx.music.constants.LiquidGlassLensHeightKey
import com.convx.music.constants.LiquidGlassPuckOpacityKey
import com.convx.music.constants.LiquidGlassSidePanelBlurRadiusKey
import com.convx.music.constants.LiquidGlassSidePanelLensAmountKey
import com.convx.music.constants.LiquidGlassSidePanelLensHeightKey
import com.convx.music.constants.LiquidGlassSidePanelSurfaceOpacityKey
import com.convx.music.constants.LiquidGlassSurfaceOpacityKey
import com.convx.music.constants.LiquidGlassVibrancyKey
import com.convx.music.constants.LiquidGlassSidePanelVibrancyKey
import com.convx.music.constants.PlayerGradientAngleKey
import com.convx.music.constants.PlayerIconsKey
import com.convx.music.constants.ThumbnailCornerRadiusKey
import com.convx.music.constants.V2PlayerIconsKey
import com.convx.music.constants.PrefType
import com.convx.music.constants.PresetCategory
import com.convx.music.constants.PresetKeys
import com.convx.music.constants.presetKeyTypes
import com.convx.music.ui.player.customize.DIY_MAX_STICKERS
import com.convx.music.ui.player.customize.DiyLayout
import com.convx.music.ui.player.customize.DiyStickerKind
import com.convx.music.ui.player.customize.DiyStore
import com.convx.music.ui.player.customize.PlayerIconSet
import com.convx.music.ui.player.customize.PlayerIconStore
import com.convx.music.ui.theme.customFontDir
import com.convx.music.utils.MediaImport
import com.convx.music.utils.dataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Named, shareable snapshots of everything visual: colours, layout, fonts, the player's look,
 * lyrics styling, glass, wallpapers, custom control glyphs, and the DIY sticker arrangement.
 *
 * A preset on disk is a directory; a preset in transit is a zip of that directory. Assets travel
 * as real files rather than base64 inside the manifest, so a wallpaper costs its own size instead
 * of a third more, and never has to be held in memory as a String to be read.
 */
object PresetStore {

    const val FILE_EXTENSION = "convxpreset"
    private const val MANIFEST = "manifest.json"
    private const val THUMB = "thumb.webp"
    private const val ASSETS = "assets"
    private const val FORMAT_VERSION = 1

    /**
     * The archive's asset directory is flat, and a V1 and a V2 slot can produce the same
     * file name, so V2 glyphs are stored under a prefix. Anything that walks the asset
     * directory has to know about it -- see [sanitiseAssets].
     */
    private const val V2_ASSET_PREFIX = "v2_"


    // --- Import limits. A preset can arrive from anywhere, so every one of these is a hard stop.
    private const val MAX_ARCHIVE_BYTES = 20L * 1024 * 1024
    private const val MAX_ENTRIES = 64
    private const val MAX_ENTRY_BYTES = 25L * 1024 * 1024
    private const val MAX_TOTAL_UNCOMPRESSED = 60L * 1024 * 1024

    data class Meta(
        val id: String,
        val name: String,
        val createdAt: Long,
        val categories: Set<PresetCategory>,
    )

    sealed interface ImportResult {
        data class Ok(val meta: Meta) : ImportResult
        data class Failed(val reason: Reason) : ImportResult
        enum class Reason { TOO_LARGE, MALFORMED, UNSUPPORTED_VERSION, IO }
    }

    fun rootDir(context: Context): File = File(context.filesDir, "presets").apply { mkdirs() }

    private fun dirFor(context: Context, id: String): File = File(rootDir(context), id)

    fun thumbnailFile(context: Context, id: String): File? =
        File(dirFor(context, id), THUMB).takeIf { it.isFile }

    fun list(context: Context): List<Meta> =
        rootDir(context).listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir -> readMeta(File(dir, MANIFEST)) }
            ?.sortedByDescending { it.createdAt }
            .orEmpty()

    private fun readMeta(manifest: File): Meta? = runCatching {
        val obj = JSONObject(manifest.readText())
        Meta(
            id = obj.getString("id"),
            name = obj.optString("name").ifEmpty { "Preset" },
            createdAt = obj.optLong("createdAt"),
            categories = obj.optJSONArray("categories").toCategorySet(),
        )
    }.getOrNull()

    // ---------------------------------------------------------------- capture

    /**
     * Snapshots the current look into a new preset.
     *
     * @param categories which parts to record. Anything not listed is simply absent from the
     *   preset, so applying it later leaves those settings untouched.
     * @param thumbnail a render of the DIY player mockup, recompressed here rather than stored raw.
     */
    suspend fun capture(
        context: Context,
        name: String,
        categories: Set<PresetCategory>,
        thumbnail: Bitmap?,
    ): Meta {
        val id = UUID.randomUUID().toString()
        val dir = dirFor(context, id).apply { mkdirs() }
        val assetDir = File(dir, ASSETS).apply { mkdirs() }

        val prefs = context.dataStore.data.first()
        val entries = JSONArray()

        categories.mapNotNull { PresetKeys.byCategory[it] }.flatten().forEach { key ->
            val value = prefs[key] ?: return@forEach
            val type = presetKeyTypes[key.name] ?: return@forEach

            val stored: Any = if (key.name in PresetKeys.fileBackedKeys) {
                val source = File(value as? String ?: return@forEach)
                if (!source.isFile) return@forEach
                val assetName = buildUniqueAssetName(key.name, source.name)
                source.copyTo(File(assetDir, assetName), overwrite = true)
                "asset:$assetName"
            } else {
                value
            }
            entries.put(encode(key.name, type, stored))
        }

        val manifest = JSONObject()
            .put("version", FORMAT_VERSION)
            .put("id", id)
            .put("name", name)
            .put("createdAt", System.currentTimeMillis())
            .put("categories", JSONArray().apply { categories.forEach { put(it.name) } })
            .put("prefs", entries)

        if (PresetCategory.PLAYER_ICONS in categories) {
            val set = PlayerIconStore.load(context)
            set.overrides.values.forEach { override ->
                val source = PlayerIconStore.fileFor(context, override)
                if (source.isFile) source.copyTo(File(assetDir, override.fileName), overwrite = true)
            }
            manifest.put("playerIcons", JSONObject(set.toJson()))

            // The V2 (Apple-style) player keeps its glyphs under a separate key and a
            // separate directory. Without this a preset silently dropped every icon the
            // user had chosen there. Asset names are prefixed because the archive is one
            // flat directory and a V1 and V2 slot can produce the same file name.
            val v2Set = PlayerIconStore.load(context, V2PlayerIconsKey)
            v2Set.overrides.values.forEach { override ->
                val source = PlayerIconStore.fileFor(context, override, isV2 = true)
                if (source.isFile) {
                    source.copyTo(File(assetDir, V2_ASSET_PREFIX + override.fileName), overwrite = true)
                }
            }
            manifest.put("v2PlayerIcons", JSONObject(v2Set.toJson()))
        }
        if (PresetCategory.DIY in categories) {
            val layout = DiyStore.load(context)
            layout.stickers.forEach { sticker ->
                DiyStore.stickerFile(context, sticker)
                    ?.takeIf { it.isFile }
                    ?.copyTo(File(assetDir, sticker.source), overwrite = true)
            }
            manifest.put("diy", JSONObject(layout.toJson()))
        }

        File(dir, MANIFEST).writeText(manifest.toString())
        thumbnail?.let { writeThumbnail(File(dir, THUMB), it) }

        return Meta(id, name, System.currentTimeMillis(), categories)
    }

    private fun writeThumbnail(dest: File, bitmap: Bitmap) {
        runCatching {
            // A layer capture can come back as a HARDWARE bitmap, which has no pixel data to read
            // on the CPU — compressing one throws. Copying to ARGB_8888 first is cheap at
            // thumbnail size and makes the write work regardless of where the bitmap came from.
            val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return
            } else {
                bitmap
            }
            dest.outputStream().use { out ->
                @Suppress("DEPRECATION")
                source.compress(Bitmap.CompressFormat.WEBP, 80, out)
            }
            if (source !== bitmap) source.recycle()
        }
    }

    // ------------------------------------------------------------------ apply

    /**
     * Writes the preset's values back into preferences.
     *
     * @param categories the subset the user ticked. Categories the preset does not contain are
     *   ignored rather than reset — applying a colours-only preset must not wipe someone's fonts.
     */
    suspend fun apply(context: Context, id: String, categories: Set<PresetCategory>) {
        val dir = dirFor(context, id)
        val manifest = runCatching { JSONObject(File(dir, MANIFEST).readText()) }.getOrNull()
            ?: return
        val assetDir = File(dir, ASSETS)

        val wanted = categories.mapNotNull { PresetKeys.byCategory[it] }.flatten()
            .mapTo(mutableSetOf()) { it.name }

        val prefsArray = manifest.optJSONArray("prefs") ?: JSONArray()
        // Copy file-backed assets to disk BEFORE opening the DataStore write transaction
        // so slow file I/O never holds the DataStore mutex.
        val installedFileAssets = mutableMapOf<String, String>()
        for (i in 0 until prefsArray.length()) {
            val entry = prefsArray.optJSONObject(i) ?: continue
            val name = entry.optString("n").takeIf { it in wanted } ?: continue
            val declared = presetKeyTypes[name] ?: continue
            val type = runCatching { PrefType.valueOf(entry.optString("t")) }.getOrNull()
            if (type != declared) continue
            if (name in PresetKeys.fileBackedKeys) {
                val installed = installAsset(context, assetDir, entry.optString("v"), name)
                if (installed != null) {
                    installedFileAssets[name] = installed
                }
            }
        }

        var appliedDensityScale: Float? = null
        context.dataStore.edit { store ->
            for (i in 0 until prefsArray.length()) {
                val entry = prefsArray.optJSONObject(i) ?: continue
                val name = entry.optString("n").takeIf { it in wanted } ?: continue
                val declared = presetKeyTypes[name] ?: continue
                val type = runCatching { PrefType.valueOf(entry.optString("t")) }.getOrNull()
                // A preset that disagrees with the app about a key's type is malformed or
                // hostile; writing it anyway would plant a ClassCastException in an unrelated
                // screen, so the entry is dropped instead.
                if (type != declared) continue

                if (name in PresetKeys.fileBackedKeys) {
                    val installed = installedFileAssets[name] ?: continue
                    store[stringPreferencesKey(name)] = installed
                } else {
                    writeTyped(store, name, declared, entry)
                    if (name == DensityScaleKey.name) {
                        appliedDensityScale = clampPresetFloat(name, entry.optDouble("v"))
                    }
                }
            }
        }
        appliedDensityScale?.let { com.dpi.DensityScaler.syncScaleFactor(context, it) }

        if (PresetCategory.PLAYER_ICONS in categories) {
            manifest.optJSONObject("playerIcons")?.let { icons ->
                val set = PlayerIconSet.fromJson(icons.toString())
                val dest = PlayerIconStore.dir(context)
                set.overrides.values.forEach { override ->
                    if (isSafeSingleFileName(override.fileName)) {
                        File(assetDir, override.fileName).takeIf { it.isFile }
                            ?.copyTo(File(dest, override.fileName), overwrite = true)
                    }
                }
                context.dataStore.edit { it[PlayerIconsKey] = set.toJson() }
                PlayerIconStore.pruneOrphans(context, set)
            }
            // Absent from presets written before V2 existed, so a missing block leaves
            // whatever the user already had rather than clearing it.
            manifest.optJSONObject("v2PlayerIcons")?.let { icons ->
                val v2Set = PlayerIconSet.fromJson(icons.toString())
                val dest = PlayerIconStore.v2Dir(context)
                v2Set.overrides.values.forEach { override ->
                    if (isSafeSingleFileName(override.fileName)) {
                        File(assetDir, V2_ASSET_PREFIX + override.fileName).takeIf { it.isFile }
                            ?.copyTo(File(dest, override.fileName), overwrite = true)
                    }
                }
                context.dataStore.edit { it[V2PlayerIconsKey] = v2Set.toJson() }
                PlayerIconStore.pruneOrphans(context, v2Set, isV2 = true)
            }
        }
        if (PresetCategory.DIY in categories) {
            manifest.optJSONObject("diy")?.let { diy ->
                val layout = DiyLayout.fromJson(diy.toString())
                val dest = DiyStore.stickerDir(context)
                layout.stickers.filter { it.kind == DiyStickerKind.IMAGE }.forEach { sticker ->
                    if (isSafeSingleFileName(sticker.source)) {
                        File(assetDir, sticker.source).takeIf { it.isFile }
                            ?.copyTo(File(dest, sticker.source), overwrite = true)
                    }
                }
                context.dataStore.edit { it[DiyLayoutKey] = layout.toJson() }
                DiyStore.pruneOrphans(context, layout)
            }
        }
    }

    /** Copies a packaged asset into the directory the live setting expects, returning its path. */
    private fun installAsset(
        context: Context,
        assetDir: File,
        value: String,
        keyName: String,
    ): String? {
        val assetName = value.removePrefix("asset:").takeIf { it != value } ?: return null
        if (!isSafeEntryName(assetName)) return null
        val source = File(assetDir, assetName).takeIf { it.isFile } ?: return null

        val destDir = when (keyName) {
            HomeBackgroundPathKey.name -> context.filesDir
            CustomFontPathKey.name -> customFontDir(context)
            else -> return null
        }
        val dest = File(destDir, assetName)
        return runCatching { source.copyTo(dest, overwrite = true).absolutePath }.getOrNull()
    }

    private fun writeTyped(
        store: androidx.datastore.preferences.core.MutablePreferences,
        name: String,
        type: PrefType,
        entry: JSONObject,
    ) {
        when (type) {
            PrefType.BOOL -> store[booleanPreferencesKey(name)] = entry.optBoolean("v")
            PrefType.INT -> store[intPreferencesKey(name)] = clampPresetInt(name, entry.optInt("v"))
            PrefType.FLOAT -> {
                val clamped = clampPresetFloat(name, entry.optDouble("v")) ?: return
                store[floatPreferencesKey(name)] = clamped
            }
            PrefType.LONG -> store[longPreferencesKey(name)] = entry.optLong("v")
            PrefType.STRING -> store[stringPreferencesKey(name)] = entry.optString("v")
            PrefType.STRING_SET -> {
                val arr = entry.optJSONArray("v") ?: return
                store[stringSetPreferencesKey(name)] =
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotEmpty) }
                        .toSet()
            }
        }
    }

    internal fun clampPresetFloat(name: String, raw: Double): Float? {
        if (!raw.isFinite()) return null
        val f = raw.toFloat()
        return when (name) {
            HomeBackgroundDimKey.name -> f.coerceIn(0f, 1f)
            HomeBackgroundBlurKey.name -> f.coerceIn(0f, 50f)
            HomeBackgroundQualityKey.name -> f.coerceIn(0.3f, 1f)
            LiquidGlassSurfaceOpacityKey.name,
            LiquidGlassSidePanelSurfaceOpacityKey.name,
            LiquidGlassPuckOpacityKey.name,
            LiquidGlassHighlightOpacityKey.name -> f.coerceIn(0f, 1f)
            LiquidGlassBlurRadiusKey.name,
            LiquidGlassSidePanelBlurRadiusKey.name -> f.coerceIn(0f, 100f)
            LiquidGlassVibrancyKey.name,
            LiquidGlassSidePanelVibrancyKey.name -> f.coerceIn(0f, 2f)
            LiquidGlassLensHeightKey.name,
            LiquidGlassSidePanelLensHeightKey.name -> f.coerceIn(0f, 0.8f)
            LiquidGlassLensAmountKey.name,
            LiquidGlassSidePanelLensAmountKey.name -> f.coerceIn(0f, 2f)
            ThumbnailCornerRadiusKey.name -> f.coerceIn(0f, 45f)
            PlayerGradientAngleKey.name -> f.coerceIn(0f, 360f)
            DensityScaleKey.name,
            CustomDensityScaleKey.name -> f.coerceIn(0.55f, 1.25f)
            else -> f
        }
    }

    private val GRID_SPACING_CHOICES = listOf(4, 8, 12, 16, 20, 24, 32)
    private val GRID_COLUMN_CHOICES = listOf(0, 2, 3, 4, 5, 6)
    private val HOME_GRID_COLUMN_CHOICES = listOf(0, 2, 3, 4)
    private val GRID_CARD_HEIGHT_CHOICES = listOf(0, 96, 112, 128, 144, 164, 184, 200, 220)
    private val HOME_HERO_HEIGHT_CHOICES = listOf(0, 200, 240, 280, 320, 360, 400, 440, 480)
    private val HOME_CARD_CORNER_RADIUS_CHOICES = listOf(0, 8, 12, 16, 20, 24, 28, 36)

    private fun snapToNearest(raw: Int, choices: List<Int>): Int =
        choices.minByOrNull { kotlin.math.abs(it - raw) } ?: raw

    internal fun clampPresetInt(name: String, raw: Int): Int = when (name) {
        GridSpacingKey.name -> snapToNearest(raw, GRID_SPACING_CHOICES)
        GridColumnsOverrideKey.name -> snapToNearest(raw, GRID_COLUMN_CHOICES)
        HomeGridColumnsOverrideKey.name -> snapToNearest(raw, HOME_GRID_COLUMN_CHOICES)
        GridCardHeightOverrideKey.name -> snapToNearest(raw, GRID_CARD_HEIGHT_CHOICES)
        HomeHeroCardHeightOverrideKey.name -> snapToNearest(raw, HOME_HERO_HEIGHT_CHOICES)
        HomeCardCornerRadiusOverrideKey.name -> snapToNearest(raw, HOME_CARD_CORNER_RADIUS_CHOICES)
        else -> raw
    }

    internal fun buildUniqueAssetName(keyName: String, sourceFileName: String): String {
        val prefix = "${keyName}_"
        var stripped = sourceFileName
        while (stripped.startsWith(prefix)) {
            stripped = stripped.removePrefix(prefix)
        }
        val safeBase = stripped.ifEmpty { "asset" }
        val maxTail = (100 - prefix.length).coerceAtLeast(16)
        val dot = safeBase.lastIndexOf('.')
        val clipped = if (safeBase.length <= maxTail) {
            safeBase
        } else if (dot > 0 && safeBase.length - dot <= 8) {
            val ext = safeBase.substring(dot)
            safeBase.take((maxTail - ext.length).coerceAtLeast(1)) + ext
        } else {
            safeBase.take(maxTail)
        }
        return "$prefix$clipped"
    }

    internal fun isValidMediaMagicBytes(ext: String, header: ByteArray): Boolean = when (ext.lowercase()) {
        "ttf", "otf" -> com.convx.music.ui.theme.isValidFontMagicBytes(header)
        "gif" -> header.size >= 6 &&
            header[0] == 'G'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == '8'.code.toByte() &&
            (header[4] == '7'.code.toByte() || header[4] == '9'.code.toByte()) &&
            header[5] == 'a'.code.toByte()
        "mp4" -> header.size >= 8 &&
            header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        "webm" -> header.size >= 4 &&
            header[0] == 0x1A.toByte() &&
            header[1] == 0x45.toByte() &&
            header[2] == 0xDF.toByte() &&
            header[3] == 0xA3.toByte()
        else -> false
    }

    private fun encode(name: String, type: PrefType, value: Any): JSONObject =
        JSONObject().put("n", name).put("t", type.name).apply {
            if (value is Set<*>) put("v", JSONArray().apply { value.forEach { put(it) } })
            else put("v", value)
        }

    // ----------------------------------------------------------------- delete

    fun delete(context: Context, id: String) {
        dirFor(context, id).deleteRecursively()
    }

    fun rename(context: Context, id: String, name: String) {
        val manifest = File(dirFor(context, id), MANIFEST)
        runCatching {
            val obj = JSONObject(manifest.readText()).put("name", name)
            manifest.writeText(obj.toString())
        }
    }

    // ----------------------------------------------------------------- export

    /** Zips a preset into the cache directory, ready to hand to a share sheet. */
    fun export(context: Context, meta: PresetStore.Meta): File? = runCatching {
        val dir = dirFor(context, meta.id)
        val safeName = meta.name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "preset" }
        val out = File(context.cacheDir, "shared_presets").apply { mkdirs() }
            .resolve("$safeName.$FILE_EXTENSION")

        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            dir.walkTopDown().filter { it.isFile }.forEach { file ->
                val relative = file.relativeTo(dir).invariantSeparatorsPath
                zip.putNextEntry(ZipEntry(relative))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        out
    }.getOrNull()

    // ----------------------------------------------------------------- import

    /**
     * Unpacks a shared preset.
     *
     * Everything here treats the archive as hostile: paths are checked for traversal, entry
     * counts and sizes are capped in both compressed and uncompressed terms, the manifest is
     * re-parsed through the same allowlist as any other preset, and every bundled image is
     * re-decoded and re-encoded by [MediaImport] rather than trusted as-is.
     */
    suspend fun import(context: Context, uri: Uri): ImportResult {
        val archiveSize = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()
        if (archiveSize != null && archiveSize > MAX_ARCHIVE_BYTES) {
            return ImportResult.Failed(ImportResult.Reason.TOO_LARGE)
        }

        val id = UUID.randomUUID().toString()
        val dir = dirFor(context, id).apply { mkdirs() }

        val unpackError = try {
            unpack(context, uri, dir)
        } catch (_: java.util.zip.ZipException) {
            ImportResult.Reason.MALFORMED
        } catch (_: java.io.IOException) {
            ImportResult.Reason.IO
        } catch (_: Exception) {
            ImportResult.Reason.MALFORMED
        }
        if (unpackError != null) {
            dir.deleteRecursively()
            return ImportResult.Failed(unpackError)
        }

        val manifestFile = File(dir, MANIFEST)
        val manifest = runCatching { JSONObject(manifestFile.readText()) }.getOrNull()
        if (manifest == null) {
            dir.deleteRecursively()
            return ImportResult.Failed(ImportResult.Reason.MALFORMED)
        }
        if (manifest.optInt("version", 0) > FORMAT_VERSION) {
            dir.deleteRecursively()
            return ImportResult.Failed(ImportResult.Reason.UNSUPPORTED_VERSION)
        }

        // Re-key onto this device so two copies of the same shared preset can coexist.
        manifest.put("id", id)
        if (!manifest.has("createdAt")) manifest.put("createdAt", System.currentTimeMillis())
        val meta = Meta(
            id = id,
            name = manifest.optString("name").ifEmpty { "Preset" }.take(60),
            createdAt = manifest.optLong("createdAt", System.currentTimeMillis()),
            categories = manifest.optJSONArray("categories").toCategorySet(),
        )
        manifest.put("name", meta.name)
        val assetDir = File(dir, ASSETS)
        sanitiseAssets(context, assetDir, manifest)
        sanitiseThumbnail(context, dir)
        manifest.optJSONArray("prefs")?.let { arr ->
            val cleaned = JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val v = obj.optString("v")
                if (v.startsWith("asset:")) {
                    val fileName = v.removePrefix("asset:")
                    if (!File(assetDir, fileName).isFile) continue
                }
                cleaned.put(obj)
            }
            manifest.put("prefs", cleaned)
        }
        manifestFile.writeText(manifest.toString())
        return ImportResult.Ok(meta)
    }

    /** @return null on success, or the specific failure [ImportResult.Reason]; the caller discards the directory. */
    private fun unpack(context: Context, uri: Uri, dir: File): ImportResult.Reason? {
        val canonicalRoot = dir.canonicalPath
        var entries = 0
        var total = 0L

        context.contentResolver.openInputStream(uri).use { raw ->
            raw ?: return ImportResult.Reason.IO
            ZipInputStream(raw.buffered()).use { zip ->
                while (true) {
                    val entry: ZipEntry = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) return ImportResult.Reason.TOO_LARGE
                    if (entry.isDirectory) { zip.closeEntry(); continue }
                    if (!isSafeEntryPath(entry.name)) return ImportResult.Reason.MALFORMED

                    val dest = File(dir, entry.name)
                    // Belt and braces: even with the name check, resolve and compare. A symlinked
                    // or unicode-normalised path that slips the string check dies here.
                    if (!dest.canonicalPath.startsWith(canonicalRoot + File.separator)) {
                        return ImportResult.Reason.MALFORMED
                    }
                    dest.parentFile?.mkdirs()

                    var written = 0L
                    dest.outputStream().buffered().use { out ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read <= 0) break
                            written += read
                            total += read
                            if (written > MAX_ENTRY_BYTES || total > MAX_TOTAL_UNCOMPRESSED) {
                                return ImportResult.Reason.TOO_LARGE
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                    zip.closeEntry()
                }
            }
        }
        return if (File(dir, MANIFEST).isFile) null else ImportResult.Reason.MALFORMED
    }

    /**
     * Re-runs every bundled image through the normal import pipeline and deletes anything that
     * is not referenced by the manifest. After this the asset directory contains only files this
     * app itself encoded.
     */
    private fun sanitiseAssets(context: Context, assetDir: File, manifest: JSONObject) {
        if (!assetDir.isDirectory) return

        val referencedKinds = buildMap<String, MediaImport.Kind> {
            manifest.optJSONArray("prefs")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val v = obj.optString("v")
                    if (v.startsWith("asset:")) {
                        val fileName = v.removePrefix("asset:")
                        val kind = when (obj.optString("n")) {
                            HomeBackgroundPathKey.name -> MediaImport.Kind.WALLPAPER
                            else -> MediaImport.Kind.STICKER
                        }
                        put(fileName, kind)
                    }
                }
            }
            manifest.optJSONObject("playerIcons")?.let { icons ->
                icons.keys().forEach { slot ->
                    icons.optJSONObject(slot)?.optString("file")
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { fileName ->
                            val kind = if (slot.equals("SEEK_THUMB", ignoreCase = true)) {
                                MediaImport.Kind.SEEK_THUMB
                            } else {
                                MediaImport.Kind.PLAYER_ICON
                            }
                            put(fileName, kind)
                        }
                }
            }
            manifest.optJSONObject("v2PlayerIcons")?.let { icons ->
                icons.keys().forEach { slot ->
                    icons.optJSONObject(slot)?.optString("file")
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { fileName ->
                            val kind = if (slot.equals("SEEK_THUMB", ignoreCase = true)) {
                                MediaImport.Kind.SEEK_THUMB
                            } else {
                                MediaImport.Kind.PLAYER_ICON
                            }
                            put(V2_ASSET_PREFIX + fileName, kind)
                        }
                }
            }
            manifest.optJSONObject("diy")?.optJSONArray("stickers")?.let { arr ->
                for (i in 0 until arr.length().coerceAtMost(DIY_MAX_STICKERS)) {
                    val sticker = arr.optJSONObject(i) ?: continue
                    if (sticker.optString("kind") == DiyStickerKind.IMAGE.name) {
                        sticker.optString("source").takeIf { it.isNotEmpty() }?.let {
                            put(it, MediaImport.Kind.STICKER)
                        }
                    }
                }
            }
        }

        assetDir.listFiles()?.forEach { file ->
            val kind = referencedKinds[file.name]
            if (kind == null) { file.delete(); return@forEach }
            when (file.extension.lowercase()) {
                "ttf", "otf", "mp4", "gif", "webm" -> {
                    val ext = file.extension.lowercase()
                    val header = runCatching {
                        file.inputStream().use { input ->
                            val buf = ByteArray(16)
                            val read = input.read(buf)
                            if (read > 0) buf.copyOf(read) else ByteArray(0)
                        }
                    }.getOrDefault(ByteArray(0))
                    val validMagic = isValidMediaMagicBytes(ext, header)
                    val validFont = if (ext == "ttf" || ext == "otf") {
                        validMagic && runCatching { android.graphics.Typeface.createFromFile(file) }.isSuccess
                    } else {
                        validMagic
                    }
                    if (!validFont) file.delete()
                }
                "svg" -> if (!MediaImport.isSafeSvg(runCatching { file.readText() }
                        .getOrDefault(""))) file.delete()
                else -> revalidateImage(context, file, kind)
            }
        }
    }

    internal fun isSafeSingleFileName(name: String): Boolean =
        name.isNotBlank() && !name.contains('/') && !name.contains('\\') && !name.contains("..")

    private fun revalidateImage(context: Context, file: File, kind: MediaImport.Kind) {
        val result = MediaImport.import(
            context = context,
            uri = Uri.fromFile(file),
            kind = kind,
            destDir = file.parentFile ?: return,
            baseName = "revalidate_${file.nameWithoutExtension}",
            allowVector = false,
        )
        when (result) {
            is MediaImport.Result.Ok -> {
                file.delete()
                result.file.renameTo(file)
            }
            is MediaImport.Result.Failed -> file.delete()
        }
    }

    private fun sanitiseThumbnail(context: Context, dir: File) {
        val thumb = File(dir, THUMB).takeIf { it.isFile } ?: return
        val result = MediaImport.import(
            context = context,
            uri = Uri.fromFile(thumb),
            kind = MediaImport.Kind.THUMBNAIL,
            destDir = dir,
            baseName = "thumb_checked",
            allowVector = false,
        )
        thumb.delete()
        if (result is MediaImport.Result.Ok) result.file.renameTo(thumb)
    }

    private fun isSafeEntryPath(name: String): Boolean {
        if (name.isEmpty() || name.length > 256) return false
        if (name.startsWith("/") || name.contains("..") || name.contains('\\')) return false
        if (name.contains(':')) return false
        val parts = name.split('/')
        if (parts.size > 2) return false
        return when (parts.size) {
            1 -> parts[0] == MANIFEST || parts[0] == THUMB
            else -> parts[0] == ASSETS && isSafeEntryName(parts[1])
        }
    }

    private fun isSafeEntryName(name: String): Boolean =
        name.isNotEmpty() && name.length <= 128 &&
            !name.contains('/') && !name.contains('\\') && !name.contains("..")

    private fun JSONArray?.toCategorySet(): Set<PresetCategory> {
        this ?: return emptySet()
        return (0 until length()).mapNotNullTo(mutableSetOf()) { i ->
            runCatching { PresetCategory.valueOf(optString(i)) }.getOrNull()
        }
    }
}
