package com.evgarct.form.data.nutrition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.evgarct.form.data.models.LocalPendingPhoto
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Normalizes captured/picked meal photos into upright JPEG full (max 1600px, quality 88 so small
 * BJU nutrition tables stay crisp for Hermes) + thumbnail (max 420px, quality 80) stored under
 * app-private `filesDir/meal_capture_queue/` so WorkManager can upload reliably after screen lock.
 */
object MealPhotoImageProcessor {

    private const val MAX_FULL_EDGE = 1600
    private const val MAX_THUMB_EDGE = 420
    private const val FULL_QUALITY = 88
    private const val THUMB_QUALITY = 80

    fun queueDirectory(context: Context, localBatchId: String): File {
        val dir = File(File(context.filesDir, "meal_capture_queue"), localBatchId)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun prepareFromFile(
        context: Context,
        localBatchId: String,
        sourceFile: File,
        detectedBarcode: String? = null
    ): LocalPendingPhoto? {
        val orientation = runCatching {
            ExifInterface(sourceFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val decoded = decodeSampled(sourceFile.absolutePath) ?: return null
        return writeNormalizedPair(context, localBatchId, decoded, orientation, detectedBarcode)
    }

    fun prepareFromUri(
        context: Context,
        localBatchId: String,
        uri: Uri,
        detectedBarcode: String? = null
    ): LocalPendingPhoto? {
        val tempFile = File(context.cacheDir, "meal_import_${UUID.randomUUID()}.tmp")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            } ?: return null
            prepareFromFile(context, localBatchId, tempFile, detectedBarcode)
        } finally {
            tempFile.delete()
        }
    }

    private fun decodeSampled(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val longest = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (longest / (sampleSize * 2) >= MAX_FULL_EDGE) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun writeNormalizedPair(
        context: Context,
        localBatchId: String,
        decoded: Bitmap,
        exifOrientation: Int,
        detectedBarcode: String?
    ): LocalPendingPhoto {
        val upright = applyExifRotation(decoded, exifOrientation)
        if (upright !== decoded) decoded.recycle()

        val fullBitmap = scaleDown(upright, MAX_FULL_EDGE)
        if (fullBitmap !== upright) upright.recycle()

        val thumbBitmap = scaleDown(fullBitmap, MAX_THUMB_EDGE)

        val dir = queueDirectory(context, localBatchId)
        val photoId = UUID.randomUUID().toString()
        val fullFile = File(dir, "$photoId.jpg")
        val thumbFile = File(dir, "${photoId}_thumb.jpg")

        FileOutputStream(fullFile).use { out ->
            fullBitmap.compress(Bitmap.CompressFormat.JPEG, FULL_QUALITY, out)
        }
        FileOutputStream(thumbFile).use { out ->
            thumbBitmap.compress(Bitmap.CompressFormat.JPEG, THUMB_QUALITY, out)
        }

        val width = fullBitmap.width
        val height = fullBitmap.height
        if (thumbBitmap !== fullBitmap) thumbBitmap.recycle()
        fullBitmap.recycle()

        return LocalPendingPhoto(
            fullPath = fullFile.absolutePath,
            thumbPath = thumbFile.absolutePath,
            width = width,
            height = height,
            sizeBytes = fullFile.length().toInt(),
            thumbSizeBytes = thumbFile.length().toInt(),
            detectedBarcode = detectedBarcode
        )
    }

    private fun scaleDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun applyExifRotation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
