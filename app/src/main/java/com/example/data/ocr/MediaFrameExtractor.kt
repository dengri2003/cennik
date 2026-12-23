package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

object MediaFrameExtractor {

    suspend fun loadScaledBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimension: Int = 1440
    ): Bitmap = withContext(Dispatchers.IO) {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        } ?: error("Не удалось открыть выбранное изображение.")

        val sampleSize = calculateInSampleSize(
            boundsOptions.outWidth,
            boundsOptions.outHeight,
            maxDimension
        )

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: error("Не удалось декодировать изображение.")

        val rotationDegrees = readExifRotation(context, uri)
        val rotated = rotateBitmapIfNeeded(decoded, rotationDegrees)
        scaleBitmapToMax(rotated, maxDimension)
    }

    suspend fun extractVideoFrames(
        context: Context,
        videoUri: Uri,
        maxFrames: Int = 8,
        maxDimension: Int = 1280
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, videoUri)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val frames = mutableListOf<Bitmap>()
            if (durationMs <= 0L) {
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    frames.add(scaleBitmapToMax(frame, maxDimension))
                }
            } else {
                val frameCount = when {
                    durationMs < 2_500L -> 3
                    durationMs < 6_000L -> 5
                    else -> maxFrames
                }.coerceIn(1, maxFrames)

                val stepUs = (durationMs * 1000L) / (frameCount + 1)
                for (i in 1..frameCount) {
                    val timeUs = stepUs * i
                    val rawFrame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (rawFrame != null) {
                        frames.add(scaleBitmapToMax(rawFrame, maxDimension))
                    }
                }
            }

            if (frames.isEmpty()) {
                error("Не удалось извлечь кадры из видео. Попробуйте другое видео или сделайте фото.")
            }
            frames
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun scaleAndRotateBitmap(bitmap: Bitmap, rotationDegrees: Int, maxDimension: Int = 1440): Bitmap {
        val rotated = rotateBitmapIfNeeded(bitmap, rotationDegrees)
        return scaleBitmapToMax(rotated, maxDimension)
    }

    /**
     * Converts to high-contrast grayscale so Tesseract reads printed store price tags more reliably.
     */
    fun enhanceForOcr(source: Bitmap): Bitmap {
        val width = source.width.coerceAtLeast(1)
        val height = source.height.coerceAtLeast(1)
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val contrast = 1.45f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayMatrix.postConcat(contrastMatrix)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayMatrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun rotateBitmapIfNeeded(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleBitmapToMax(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDimension) return bitmap
        val scale = maxDimension.toFloat() / longest.toFloat()
        val targetW = max(1, (bitmap.width * scale).toInt())
        val targetH = max(1, (bitmap.height * scale).toInt())
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        val maxActual = max(width, height)
        if (maxActual > maxDim) {
            val half = maxActual / 2
            while ((half / inSampleSize) >= maxDim) {
                inSampleSize *= 2
            }
        }
        return min(inSampleSize, 16)
    }
}
