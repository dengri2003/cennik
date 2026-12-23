package com.example.data.ocr

import android.content.Context
import android.graphics.Bitmap
import com.example.data.model.CaptureSource
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class TesseractOcrEngine {

    private val mutex = Mutex()
    private var tessApi: TessBaseAPI? = null
    private var isInitialized = false

    suspend fun analyzeFrames(
        context: Context,
        frames: List<Bitmap>,
        source: CaptureSource,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): OcrAnalysisResult = withContext(Dispatchers.Default) {
        val texts = mutableListOf<String>()
        frames.forEachIndexed { index, frame ->
            val recognized = recognizeBitmap(context, frame, enhanceContrast = true)
            if (recognized.isNotBlank()) {
                texts.add(recognized)
            }
            onProgress(index + 1, frames.size)
        }
        PriceTagParser.parseFrames(texts, source)
    }

    suspend fun recognizeLiveFrame(
        context: Context,
        bitmap: Bitmap
    ): LiveOcrReading? = withContext(Dispatchers.Default) {
        val text = recognizeBitmap(context, bitmap, enhanceContrast = true)
        PriceTagParser.parseQuickLiveFrame(text)
    }

    suspend fun recognizeBitmap(
        context: Context,
        bitmap: Bitmap,
        enhanceContrast: Boolean = true
    ): String = withContext(Dispatchers.Default) {
        mutex.withLock {
            val api = ensureInitialized(context.applicationContext)
            val target = if (enhanceContrast) MediaFrameExtractor.enhanceForOcr(bitmap) else bitmap
            try {
                api.setImage(target)
                api.utF8Text.orEmpty().trim()
            } finally {
                api.clear()
                if (enhanceContrast && target !== bitmap && !target.isRecycled) {
                    target.recycle()
                }
            }
        }
    }

    fun release() {
        try {
            tessApi?.recycle()
        } catch (_: Exception) {
        } finally {
            tessApi = null
            isInitialized = false
        }
    }

    private fun ensureInitialized(appContext: Context): TessBaseAPI {
        val current = tessApi
        if (isInitialized && current != null) return current

        val dataDir = File(appContext.filesDir, "tesseract")
        val tessDataDir = File(dataDir, "tessdata").apply { mkdirs() }

        for (lang in REQUIRED_LANGS) {
            val assetPath = "tessdata/$lang.traineddata"
            val destFile = File(tessDataDir, "$lang.traineddata")
            if (!destFile.exists() || destFile.length() == 0L) {
                copyAssetToFile(appContext, assetPath, destFile)
            }
        }

        val api = TessBaseAPI()
        val ok = api.init(dataDir.absolutePath, "rus+eng", TessBaseAPI.OEM_LSTM_ONLY)
        if (!ok) {
            api.recycle()
            error("Не удалось инициализировать офлайн-движок распознавания (Tesseract).")
        }
        api.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
        tessApi = api
        isInitialized = true
        return api
    }

    private fun copyAssetToFile(context: Context, assetPath: String, destFile: File) {
        val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
        context.assets.open(assetPath).use { input ->
            FileOutputStream(tmpFile).use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
        if (destFile.exists()) destFile.delete()
        if (!tmpFile.renameTo(destFile)) {
            tmpFile.copyTo(destFile, overwrite = true)
            tmpFile.delete()
        }
    }

    private companion object {
        val REQUIRED_LANGS = listOf("rus", "eng")
    }
}
