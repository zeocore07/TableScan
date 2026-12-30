package com.tablescan.ocr.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.tablescan.ocr.data.ImageFilter
import com.tablescan.ocr.data.PendingImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ImageProcessor {

    suspend fun loadOrientedBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int = 2200
    ): Bitmap? = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        var sampleSize = 1
        val largest = max(bounds.outWidth, bounds.outHeight)
        while (largest / sampleSize > maxDimension * 1.4f) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return@withContext null

        val exifRotation = readExifRotation(context, uri)
        val oriented = if (exifRotation != 0) rotateBitmap(raw, exifRotation) else raw
        if (oriented !== raw) raw.recycle()

        scaleDownIfNeeded(oriented, maxDimension)
    }

    suspend fun processForOcr(
        context: Context,
        pending: PendingImage,
        maxDimension: Int = 2200
    ): Bitmap? = withContext(Dispatchers.IO) {
        val base = loadOrientedBitmap(context, pending.uri, maxDimension) ?: return@withContext null
        val transformed = applyTransformAndFilter(
            source = base,
            rotationDegrees = pending.rotationDegrees,
            cropLeft = pending.cropRect.left,
            cropTop = pending.cropRect.top,
            cropRight = pending.cropRect.right,
            cropBottom = pending.cropRect.bottom,
            filter = pending.filter,
            contrast = pending.contrast,
            brightness = pending.brightness,
            threshold = pending.threshold
        )
        if (transformed !== base) base.recycle()
        transformed
    }

    fun applyTransformAndFilter(
        source: Bitmap,
        rotationDegrees: Int,
        cropLeft: Float,
        cropTop: Float,
        cropRight: Float,
        cropBottom: Float,
        filter: ImageFilter,
        contrast: Float,
        brightness: Float,
        threshold: Int,
        skipCrop: Boolean = false
    ): Bitmap {
        val rotated = if (rotationDegrees % 360 != 0) {
            rotateBitmap(source, rotationDegrees)
        } else {
            source
        }

        val cropped = if (!skipCrop && (cropLeft > 0.005f || cropTop > 0.005f || cropRight < 0.995f || cropBottom < 0.995f)) {
            val l = (cropLeft.coerceIn(0f, 0.95f) * rotated.width).roundToInt()
            val t = (cropTop.coerceIn(0f, 0.95f) * rotated.height).roundToInt()
            val r = (cropRight.coerceIn(cropLeft + 0.05f, 1f) * rotated.width).roundToInt()
            val b = (cropBottom.coerceIn(cropTop + 0.05f, 1f) * rotated.height).roundToInt()
            val w = max(1, min(r - l, rotated.width - l))
            val h = max(1, min(b - t, rotated.height - t))
            Bitmap.createBitmap(rotated, l, t, w, h)
        } else {
            rotated
        }

        if (cropped !== rotated && rotated !== source) rotated.recycle()

        val filtered = applyFilter(cropped, filter, contrast, brightness, threshold)
        if (filtered !== cropped && cropped !== source) cropped.recycle()
        return filtered
    }

    fun applyFilter(
        source: Bitmap,
        filter: ImageFilter,
        contrast: Float = 1.25f,
        brightness: Float = 8f,
        threshold: Int = 148
    ): Bitmap {
        if (filter == ImageFilter.ORIGINAL) {
            return source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        when (filter) {
            ImageFilter.ORIGINAL -> Unit
            ImageFilter.ENHANCED -> {
                val cm = ColorMatrix()
                cm.setSaturation(1.05f)
                val shift = brightness + (-0.5f * contrast + 0.5f) * 255f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, shift,
                        0f, contrast, 0f, 0f, shift,
                        0f, 0f, contrast, 0f, shift,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                cm.postConcat(contrastMatrix)
                paint.colorFilter = ColorMatrixColorFilter(cm)
                canvas.drawBitmap(source, 0f, 0f, paint)
            }
            ImageFilter.GRAYSCALE -> {
                val cm = ColorMatrix()
                cm.setSaturation(0f)
                val shift = brightness + (-0.5f * contrast + 0.5f) * 255f
                val contrastMatrix = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, shift,
                        0f, contrast, 0f, 0f, shift,
                        0f, 0f, contrast, 0f, shift,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                cm.postConcat(contrastMatrix)
                paint.colorFilter = ColorMatrixColorFilter(cm)
                canvas.drawBitmap(source, 0f, 0f, paint)
            }
            ImageFilter.BLACK_WHITE -> {
                val w = source.width
                val h = source.height
                val pixels = IntArray(w * h)
                source.getPixels(pixels, 0, w, 0, 0, w, h)
                val lum = IntArray(w * h)
                val hist = IntArray(256)
                for (i in pixels.indices) {
                    val c = pixels[i]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val y = ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)
                    lum[i] = y
                    hist[y]++
                }
                // Blend Otsu automatic threshold with user slider offset for robust uneven-lighting scans
                val otsu = computeOtsuThreshold(hist, pixels.size)
                val finalThresh = (otsu + (threshold - 148)).coerceIn(40, 230)
                for (i in pixels.indices) {
                    pixels[i] = if (lum[i] >= finalThresh) Color.WHITE else Color.BLACK
                }
                out.setPixels(pixels, 0, w, 0, 0, w, h)
            }
        }
        return out
    }

    private fun computeOtsuThreshold(histogram: IntArray, total: Int): Int {
        var sum = 0.0
        for (i in 0..255) sum += i * histogram[i]
        var sumB = 0.0
        var wB = 0
        var maxVar = 0.0
        var thresh = 148
        for (i in 0..255) {
            wB += histogram[i]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += i * histogram[i]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF.toDouble() * (mB - mF) * (mB - mF)
            if (between > maxVar) {
                maxVar = between
                thresh = i
            }
        }
        return thresh
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val matrix = Matrix().apply { postRotate((degrees % 360).toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun scaleDownIfNeeded(source: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = max(source.width, source.height)
        if (maxSide <= maxDimension) return source
        val ratio = maxDimension.toFloat() / maxSide.toFloat()
        val w = max(1, (source.width * ratio).roundToInt())
        val h = max(1, (source.height * ratio).roundToInt())
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        if (scaled !== source) source.recycle()
        return scaled
    }

    fun toJpegBytes(bitmap: Bitmap, quality: Int = 88): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    suspend fun saveThumbnail(context: Context, bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val file = File(dir, "thumb_${UUID.randomUUID()}.jpg")
            val ratio = 320f / max(bitmap.width, bitmap.height).coerceAtLeast(1)
            val thumb = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    max(1, (bitmap.width * ratio).roundToInt()),
                    max(1, (bitmap.height * ratio).roundToInt()),
                    true
                )
            } else bitmap
            FileOutputStream(file).use { out ->
                thumb.compress(Bitmap.CompressFormat.JPEG, 78, out)
            }
            if (thumb !== bitmap) thumb.recycle()
            file.absolutePath
        }.getOrNull()
    }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)
    }
}
