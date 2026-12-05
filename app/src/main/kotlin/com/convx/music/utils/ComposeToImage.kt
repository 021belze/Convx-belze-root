/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.convx.music.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.convx.music.R
import com.convx.music.ui.component.LyricsBackgroundStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

private data class ImageDims(
    val coverArtDp: Float,
    val coverCornerRadiusDp: Float,
    val paddingDp: Float,
    val initialFontDp: Float,
    val minFontDp: Float,
    val lineSpacingMult: Float
)

object ComposeToImage {

    suspend fun createLyricsImage(
        context: Context,
        coverArtUrl: String?,
        songTitle: String,
        artistName: String,
        lyrics: String,
        width: Int,
        height: Int,
        backgroundColor: Int? = null,
        backgroundStyle: LyricsBackgroundStyle = LyricsBackgroundStyle.SOLID,
        textColor: Int? = null,
        secondaryTextColor: Int? = null,
        lyricsAlignment: Layout.Alignment = Layout.Alignment.ALIGN_CENTER
    ): Bitmap = withContext(Dispatchers.Default) {
        // Use fixed high resolution as requested (2160x2160)
        // This ensures consistent high-quality output regardless of the device screen
        val imageWidth = 2160
        val imageHeight = 2160
        
        val bitmap = createBitmap(imageWidth, imageHeight)
        val canvas = Canvas(bitmap)

        val defaultBackgroundColor = 0xFF121212.toInt()
        val defaultTextColor = 0xFFFFFFFF.toInt()
        val defaultSecondaryTextColor = 0xB3FFFFFF.toInt()

        val bgColor = backgroundColor ?: defaultBackgroundColor
        val mainTextColor = textColor ?: defaultTextColor
        val secondaryTxtColor = secondaryTextColor ?: defaultSecondaryTextColor

        // Pre-load cover art if needed for Blur/Gradient or just for the header
        var coverArtBitmap: Bitmap? = null
        if (coverArtUrl != null) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(coverArtUrl)
                    .size(1024) 
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                coverArtBitmap = result.image?.toBitmap()
            } catch (_: Exception) {}
        }

        // Base scale on width relative to the reference design (340dp)
        val scale = imageWidth / 340f
        val cornerRadius = 24f * scale

        // Draw Background clipped to rounded corners
        val backgroundRect = RectF(0f, 0f, imageWidth.toFloat(), imageHeight.toFloat())
        val cardClipPath = Path().apply {
            addRoundRect(backgroundRect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(cardClipPath)

        val backgroundPaint = Paint().apply {
            isAntiAlias = true
        }

                val squareCover = coverArtBitmap?.let { src ->
                    val side = minOf(src.width, src.height)
                    if (side <= 0 || src.width == src.height) {
                        src
                    } else {
                        Bitmap.createBitmap(
                            src,
                            (src.width - side) / 2,
                            (src.height - side) / 2,
                            side,
                            side
                        )
                    }
                }

                when (backgroundStyle) {
            LyricsBackgroundStyle.SOLID -> {
                backgroundPaint.color = bgColor
                canvas.drawRect(backgroundRect, backgroundPaint)
            }
            LyricsBackgroundStyle.BLUR -> {
                // Draw black base
                backgroundPaint.color = 0xFF000000.toInt()
                canvas.drawRect(backgroundRect, backgroundPaint)

                if (squareCover != null) {
                    try {
                        // Create a scaled down version for blurring (performance)
                        val scaledBitmap = Bitmap.createScaledBitmap(squareCover, imageWidth / 10, imageHeight / 10, true)
                        val blurredBitmap = fastBlur(scaledBitmap, 1f, 20) // Radius 20 on small image is large blur
                        if (blurredBitmap !== scaledBitmap && scaledBitmap !== squareCover) {
                            scaledBitmap.recycle()
                        }

                        if (blurredBitmap != null) {
                            val blurRect = RectF(0f, 0f, imageWidth.toFloat(), imageHeight.toFloat())
                            canvas.drawBitmap(blurredBitmap, null, blurRect, null)
                            blurredBitmap.recycle()

                            // Radial overlay matching LyricsImageCard preview contrast
                            val overlayPaint = Paint().apply {
                                shader = RadialGradient(
                                    imageWidth / 2f,
                                    imageHeight / 2f,
                                    imageWidth * 0.72f,
                                    intArrayOf(0x00000000, 0x8C000000.toInt()),
                                    null,
                                    Shader.TileMode.CLAMP
                                )
                                isAntiAlias = true
                            }
                            canvas.drawRect(blurRect, overlayPaint)
                        }
                    } catch (e: Exception) {
                        // Fallback to solid
                        backgroundPaint.color = bgColor
                        canvas.drawRect(backgroundRect, backgroundPaint)
                    }
                } else {
                    backgroundPaint.color = bgColor
                    canvas.drawRect(backgroundRect, backgroundPaint)
                }
            }
            LyricsBackgroundStyle.GRADIENT -> {
                if (coverArtBitmap != null) {
                    val palette = Palette.from(coverArtBitmap).generate()
                    val vibrant = palette.getVibrantColor(bgColor)
                    val darkVibrant = palette.getDarkVibrantColor(bgColor)
                    
                    val gradient = LinearGradient(
                        0f, 0f, imageWidth.toFloat(), imageHeight.toFloat(),
                        intArrayOf(vibrant, darkVibrant),
                        null,
                        Shader.TileMode.CLAMP
                    )
                    backgroundPaint.shader = gradient
                    canvas.drawRect(backgroundRect, backgroundPaint)
                } else {
                    backgroundPaint.color = bgColor
                    canvas.drawRect(backgroundRect, backgroundPaint)
                }
            }
        }

        // Draw bottom gradient scrim on canvas for contrast (matching 80.dp in preview)
        val scrimTop = imageHeight - (80f * scale)
        val scrimPaint = Paint().apply {
            shader = LinearGradient(
                0f, scrimTop, 0f, imageHeight.toFloat(),
                intArrayOf(0x00000000, 0x66000000),
                null,
                Shader.TileMode.CLAMP
            )
            isAntiAlias = true
        }
        canvas.drawRect(RectF(0f, scrimTop, imageWidth.toFloat(), imageHeight.toFloat()), scrimPaint)

        // Calculate line count and adaptive dimensions
        val lineCount = lyrics.lines().filter { it.isNotBlank() }.size.coerceAtLeast(1)
        val dims = when {
            lineCount == 1 -> ImageDims(64f, 14f, 22f, 28f, 16f, 1.28f)
            lineCount <= 3 -> ImageDims(62f, 14f, 24f, 23f, 18f, 1.28f)
            lineCount <= 6 -> ImageDims(48f, 12f, 20f, 18f, 13f, 1.22f)
            else -> ImageDims(38f, 10f, 16f, 15f, 10f, 1.18f)
        }

        val padding = dims.paddingDp * scale
        
        // --- Header Section ---
        val coverArtSize = dims.coverArtDp * scale
        val headerBottomPadding = 10f * scale
        val coverCornerRadius = dims.coverCornerRadiusDp * scale
        
        squareCover?.let {
            val rect = RectF(padding, padding, padding + coverArtSize, padding + coverArtSize)
            val path = Path().apply {
                addRoundRect(rect, coverCornerRadius, coverCornerRadius, Path.Direction.CW)
            }
            
            // Draw border for cover art
            val coverBorderPaint = Paint().apply {
                color = mainTextColor
                alpha = (255 * 0.20).toInt()
                style = Paint.Style.STROKE
                strokeWidth = 1.2f * scale
                isAntiAlias = true
            }

            canvas.save()
            canvas.clipPath(path)
            canvas.drawBitmap(it, null, rect, null)
            canvas.restore()
            canvas.drawRoundRect(rect, coverCornerRadius, coverCornerRadius, coverBorderPaint)
            if (it !== coverArtBitmap) {
                it.recycle()
            }
        }

        val textStartX = padding + coverArtSize + (14f * scale)
        val textMaxWidth = imageWidth - textStartX - padding
        
        val titleTextSize = (if (lineCount <= 3) 19f else 16f) * scale
        val artistTextSize = (if (lineCount <= 3) 15f else 13f) * scale

        val titlePaint = TextPaint().apply {
            color = mainTextColor
            textSize = titleTextSize
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
        }
        
        val artistPaint = TextPaint().apply {
            color = secondaryTxtColor
            textSize = artistTextSize
            typeface = Typeface.DEFAULT
            isAntiAlias = true
        }

        val titleLayout = StaticLayout.Builder.obtain(songTitle, 0, songTitle.length, titlePaint, textMaxWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
            
        val artistLayout = StaticLayout.Builder.obtain(artistName, 0, artistName.length, artistPaint, textMaxWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()

        val headerTextHeight = titleLayout.height + artistLayout.height + (2f * scale)
        val headerCenterY = padding + coverArtSize / 2f
        val titleY = headerCenterY - headerTextHeight / 2f
        
        canvas.save()
        canvas.translate(textStartX, titleY)
        titleLayout.draw(canvas)
        canvas.translate(0f, titleLayout.height.toFloat() + (2f * scale))
        artistLayout.draw(canvas)
        canvas.restore()

        // --- Footer Section (Frosted Glass Pill) ---
        val logoIconSize = 15f * scale
        val pillPaddingH = 10f * scale
        val pillPaddingV = 5f * scale
        val appName = context.getString(R.string.app_name)

        val appNamePaint = TextPaint().apply {
            color = mainTextColor
            alpha = (255 * 0.88).toInt()
            textSize = 12f * scale
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
        }

        val appNameWidth = appNamePaint.measureText(appName)
        val pillWidth = pillPaddingH + logoIconSize + (6f * scale) + appNameWidth + pillPaddingH
        val pillHeight = logoIconSize + (pillPaddingV * 2)
        val footerY = imageHeight - padding - pillHeight

        // Draw pill background
        val pillRect = RectF(padding, footerY, padding + pillWidth, footerY + pillHeight)
        val pillRadius = pillHeight / 2f
        val pillBgPaint = Paint().apply {
            color = mainTextColor
            alpha = (255 * 0.09).toInt()
            isAntiAlias = true
        }
        canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillBgPaint)

        // Draw pill border
        val pillBorderPaint = Paint().apply {
            color = mainTextColor
            alpha = (255 * 0.18).toInt()
            style = Paint.Style.STROKE
            strokeWidth = 0.8f * scale
            isAntiAlias = true
        }
        canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillBorderPaint)

        // Draw Logo Icon inside pill
        val rawLogo = context.getDrawable(R.drawable.convx_logo)?.toBitmap()
        rawLogo?.let {
            val logoPaint = Paint().apply {
                isAntiAlias = true
                colorFilter = PorterDuffColorFilter(mainTextColor, PorterDuff.Mode.SRC_IN)
            }
            val logoRect = RectF(
                padding + pillPaddingH,
                footerY + pillPaddingV,
                padding + pillPaddingH + logoIconSize,
                footerY + pillPaddingV + logoIconSize
            )
            val clipPath = Path().apply {
                addOval(logoRect, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(it, null, logoRect, logoPaint)
            canvas.restore()
        }

        // Draw App Name inside pill
        val appNameX = padding + pillPaddingH + logoIconSize + (6f * scale)
        val appNameY = footerY + pillHeight / 2f - (appNamePaint.descent() + appNamePaint.ascent()) / 2f
        canvas.drawText(appName, appNameX, appNameY, appNamePaint)

        // --- Lyrics Section ---
        val lyricsTop = padding + coverArtSize + headerBottomPadding
        val lyricsBottom = footerY - (12f * scale)
        val lyricsHeight = lyricsBottom - lyricsTop
        val lyricsWidth = imageWidth - (padding * 2)



        val lyricsPaint = TextPaint().apply {
            color = mainTextColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
            letterSpacing = 0.005f
        }

        var lyricsTextSize = dims.initialFontDp * scale
        val minLyricsSize = dims.minFontDp * scale
        var lyricsLayout: StaticLayout

        while (lyricsTextSize > minLyricsSize) {
            lyricsPaint.textSize = lyricsTextSize
            lyricsLayout = StaticLayout.Builder.obtain(lyrics, 0, lyrics.length, lyricsPaint, lyricsWidth.toInt())
                .setAlignment(lyricsAlignment)
                .setLineSpacing(0f, dims.lineSpacingMult)
                .setIncludePad(false)
                .build()
            
            if (lyricsLayout.height <= lyricsHeight) {
                break
            }
            
            lyricsTextSize -= 1f * scale
        }
        
        lyricsPaint.textSize = lyricsTextSize
        lyricsLayout = StaticLayout.Builder.obtain(lyrics, 0, lyrics.length, lyricsPaint, lyricsWidth.toInt())
            .setAlignment(lyricsAlignment)
            .setLineSpacing(0f, dims.lineSpacingMult)
            .setIncludePad(false)
            .build()

        val lyricsContentHeight = lyricsLayout.height
        val lyricsY = if (lyricsContentHeight < lyricsHeight) {
             lyricsTop + (lyricsHeight - lyricsContentHeight) / 2f
        } else {
            lyricsTop
        }

        canvas.save()
        canvas.clipRect(padding, lyricsTop, imageWidth - padding, lyricsBottom)
        canvas.translate(padding, lyricsY)
        lyricsLayout.draw(canvas)
        canvas.restore()

        canvas.restore()

        return@withContext bitmap
    }

    // Stack Blur v1.0 from http://www.quasimondo.com/StackBlurForCanvas/StackBlurDemo.html
    // Java Author: Mario Klingemann <mario at quasimondo.com>
    // http://incubator.quasimondo.com
    //
    // created Feburary 29, 2004
    // Android port : Yahel Bouaziz <yahel at kayenko.com>
    // http://www.kayenko.com
    // ported to Kotlin and adapted
    private fun fastBlur(sentBitmap: Bitmap, scale: Float, radius: Int): Bitmap? {
        val width = (sentBitmap.width * scale).roundToInt()
        val height = (sentBitmap.height * scale).roundToInt()
        
        if (width <= 0 || height <= 0) return null
        
        val bitmap = if (width == sentBitmap.width && height == sentBitmap.height) {
            sentBitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        } else {
            Bitmap.createScaledBitmap(sentBitmap, width, height, false)
        }
        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)
        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = radius + radius + 1
        val r = IntArray(wh)
        val g = IntArray(wh)
        val b = IntArray(wh)
        var rsum: Int
        var gsum: Int
        var bsum: Int
        var x: Int
        var y: Int
        var i: Int
        var p: Int
        var yp: Int
        var yi: Int
        var yw: Int
        val vmin = IntArray(Math.max(w, h))
        var divsum = div + 1 shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        i = 0
        while (i < 256 * divsum) {
            dv[i] = i / divsum
            i++
        }
        yw = 0
        yi = 0
        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int
        var stackstart: Int
        var sir: IntArray
        var rbs: Int
        var r1 = radius + 1
        var routsum: Int
        var goutsum: Int
        var boutsum: Int
        var rinsum: Int
        var ginsum: Int
        var binsum: Int
        y = 0
        while (y < h) {
            bsum = 0
            gsum = 0
            rsum = 0
            boutsum = 0
            goutsum = 0
            routsum = 0
            binsum = 0
            ginsum = 0
            rinsum = 0
            i = -radius
            while (i <= radius) {
                p = pix[yi + Math.min(wm, Math.max(i, 0))]
                sir = stack[i + radius]
                sir[0] = p and 0xff0000 shr 16
                sir[1] = p and 0x00ff00 shr 8
                sir[2] = p and 0x0000ff
                rbs = r1 - Math.abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                } else {
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                }
                i++
            }
            stackpointer = radius
            x = 0
            while (x < w) {
                r[yi] = dv[rsum]
                g[yi] = dv[gsum]
                b[yi] = dv[bsum]
                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]
                goutsum -= sir[1]
                boutsum -= sir[2]
                if (y == 0) {
                    vmin[x] = Math.min(x + radius + 1, wm)
                }
                p = pix[yw + vmin[x]]
                sir[0] = p and 0xff0000 shr 16
                sir[1] = p and 0x00ff00 shr 8
                sir[2] = p and 0x0000ff
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
                rsum += rinsum
                gsum += ginsum
                bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
                rinsum -= sir[0]
                ginsum -= sir[1]
                binsum -= sir[2]
                yi++
                x++
            }
            yw += w
            y++
        }
        x = 0
        while (x < w) {
            bsum = 0
            gsum = 0
            rsum = 0
            boutsum = 0
            goutsum = 0
            routsum = 0
            binsum = 0
            ginsum = 0
            rinsum = 0
            yp = -radius * w
            i = -radius
            while (i <= radius) {
                yi = Math.max(0, yp) + x
                sir = stack[i + radius]
                sir[0] = r[yi]
                sir[1] = g[yi]
                sir[2] = b[yi]
                rbs = r1 - Math.abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                } else {
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                }
                if (i < hm) {
                    yp += w
                }
                i++
            }
            yi = x
            stackpointer = radius
            y = 0
            while (y < h) {
                pix[yi] = -0x1000000 or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]
                goutsum -= sir[1]
                boutsum -= sir[2]
                if (x == 0) {
                    vmin[y] = Math.min(y + r1, hm) * w
                }
                p = x + vmin[y]
                sir[0] = r[p]
                sir[1] = g[p]
                sir[2] = b[p]
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
                rsum += rinsum
                gsum += ginsum
                bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
                rinsum -= sir[0]
                ginsum -= sir[1]
                binsum -= sir[2]
                yi += w
                y++
            }
            x++
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
        return bitmap
    }

    suspend fun saveBitmapAsFile(context: Context, bitmap: Bitmap, fileName: String): Uri =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val cachePath = File(context.cacheDir, "images")
            cachePath.mkdirs()
            val imageFile = File(cachePath, "$fileName.png")
            FileOutputStream(imageFile).use { outputStream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            }
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.FileProvider",
                imageFile
            )
        }
}