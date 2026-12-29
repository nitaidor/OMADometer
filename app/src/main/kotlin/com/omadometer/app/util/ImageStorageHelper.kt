package com.omadometer.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProcessedMealImage(
    val jpegBase64ForAi: String,
    val thumbnailPath: String
)

class ImageStorageHelper(private val context: Context) {

    private val thumbsDir: File
        get() = File(context.filesDir, THUMBS_DIR_NAME).apply { mkdirs() }

    suspend fun processImageUri(uri: Uri): ProcessedMealImage = withContext(Dispatchers.IO) {
        val aiBitmap = decodeScaledBitmap(uri, maxDimension = 1280)
        val jpegBytes = ByteArrayOutputStream().use { out ->
            aiBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }
        val base64 = Base64.getEncoder().encodeToString(jpegBytes)

        val thumbBitmap = scaleDown(aiBitmap, maxDimension = 512)
        val thumbFile = File(thumbsDir, "${UUID.randomUUID()}.jpg")
        FileOutputStream(thumbFile).use { fos ->
            thumbBitmap.compress(Bitmap.CompressFormat.JPEG, 80, fos)
        }
        if (thumbBitmap !== aiBitmap) {
            thumbBitmap.recycle()
        }
        aiBitmap.recycle()

        ProcessedMealImage(
            jpegBase64ForAi = base64,
            thumbnailPath = thumbFile.absolutePath
        )
    }

    suspend fun encodePhotoForAi(uri: Uri): String = withContext(Dispatchers.IO) {
        val bitmap = decodeScaledBitmap(uri, maxDimension = 1280)
        try {
            val jpegBytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                out.toByteArray()
            }
            Base64.getEncoder().encodeToString(jpegBytes)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun encodeScreenshotForFeedback(uri: Uri): String = withContext(Dispatchers.IO) {
        val bitmap = decodeScaledBitmap(uri, maxDimension = 1280)
        try {
            val jpegBytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)
                out.toByteArray()
            }
            Base64.getEncoder().encodeToString(jpegBytes)
        } finally {
            bitmap.recycle()
        }
    }

    fun deleteFileQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    private fun decodeScaledBitmap(uri: Uri, maxDimension: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > maxDimension && longest > 0) {
                    val ratio = maxDimension.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * ratio).roundToInt().coerceAtLeast(1),
                        (info.size.height * ratio).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxDimension * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: throw IllegalStateException("Could not decode image from URI")
        val scaled = scaleDown(decoded, maxDimension)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private fun scaleDown(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDimension || longest <= 0) return bitmap
        val ratio = maxDimension.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
            (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
            true
        )
    }

    companion object {
        const val THUMBS_DIR_NAME = "meal_thumbs"
    }
}
