package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.CaptureSource
import com.example.data.ocr.LiveOcrReading
import com.example.ui.theme.PriceMonoStyle
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

private enum class CameraCaptureMode(val label: String) {
    PHOTO_LIVE("Фото / Живой"),
    VIDEO("Видео")
}

@SuppressLint("MissingPermission")
@Composable
fun CameraScanSection(
    hasCameraPermission: Boolean,
    liveReading: LiveOcrReading?,
    onRequestPermission: () -> Unit,
    onLiveFrame: (Bitmap, Int) -> Unit,
    onCaptureBitmap: (Bitmap, Int, CaptureSource) -> Unit,
    onVideoRecorded: (Uri) -> Unit,
    onPickFromGallery: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraMode by remember { mutableStateOf(CameraCaptureMode.PHOTO_LIVE) }
    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            activeRecording?.stop()
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(isRecording) {
        if (!isRecording) {
            recordingSeconds = 0L
            return@LaunchedEffect
        }
        while (isRecording) {
            delay(1_000L)
            recordingSeconds += 1L
        }
    }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val videoCapture = remember {
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.HD))
            .build()
        VideoCapture.withOutput(recorder)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (hasCameraPermission && cameraError == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black)
            ) {
                val previewView = remember(context) {
                    PreviewView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                }

                DisposableEffect(lifecycleOwner, cameraMode) {
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                    val mainExecutor = ContextCompat.getMainExecutor(context)
                    var cameraProvider: ProcessCameraProvider? = null

                    cameraProviderFuture.addListener({
                        try {
                            cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            cameraProvider?.unbindAll()
                            boundCamera = if (cameraMode == CameraCaptureMode.PHOTO_LIVE) {
                                val imageAnalysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                    try {
                                        val rot = imageProxy.imageInfo.rotationDegrees
                                        val bmp = imageProxy.toBitmap()
                                        onLiveFrame(bmp, rot)
                                    } catch (e: Exception) {
                                        Log.d("LiveAnalysis", "Frame skipped: ${e.message}")
                                    } finally {
                                        imageProxy.close()
                                    }
                                }
                                cameraProvider?.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageCapture,
                                    imageAnalysis
                                )
                            } else {
                                cameraProvider?.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    videoCapture
                                )
                            }
                            if (torchEnabled) {
                                boundCamera?.cameraControl?.enableTorch(true)
                            }
                        } catch (e: Exception) {
                            Log.e("CameraPreview", "CameraX bind failed", e)
                            cameraError = "Камера недоступна на этом устройстве. Выберите фото или видео из галереи."
                        }
                    }, mainExecutor)

                    onDispose {
                        activeRecording?.stop()
                        activeRecording = null
                        isRecording = false
                        cameraProvider?.unbindAll()
                    }
                }

                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )

                // Viewfinder brackets
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp)
                ) {
                    val stroke = 3.5.dp.toPx()
                    val len = 30.dp.toPx()
                    val color = if (isRecording) Color(0xFFFF6B5B) else Color.White.copy(alpha = 0.85f)
                    drawLine(color, Offset(0f, 0f), Offset(len, 0f), stroke, StrokeCap.Round)
                    drawLine(color, Offset(0f, 0f), Offset(0f, len), stroke, StrokeCap.Round)
                    drawLine(color, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke, StrokeCap.Round)
                    drawLine(color, Offset(size.width, 0f), Offset(size.width, len), stroke, StrokeCap.Round)
                    drawLine(color, Offset(0f, size.height), Offset(len, size.height), stroke, StrokeCap.Round)
                    drawLine(color, Offset(0f, size.height), Offset(0f, size.height - len), stroke, StrokeCap.Round)
                    drawLine(color, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke, StrokeCap.Round)
                    drawLine(color, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke, StrokeCap.Round)
                }

                // Top HUD: mode switcher & torch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CameraCaptureMode.entries.forEach { mode ->
                                val selected = cameraMode == mode
                                Surface(
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable(enabled = !isRecording) {
                                            cameraMode = mode
                                        }
                                        .testTag("camera_mode_${mode.name.lowercase()}")
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = CircleShape
                    ) {
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                torchEnabled = next
                                boundCamera?.cameraControl?.enableTorch(next)
                            }
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = if (torchEnabled) "Выключить фонарик" else "Включить фонарик",
                                tint = Color.White
                            )
                        }
                    }
                }

                // Bottom overlay: Live OCR detection chip or video recording indicator
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                        .align(Alignment.BottomCenter)
                ) {
                    if (cameraMode == CameraCaptureMode.VIDEO) {
                        Surface(
                            color = if (isRecording) Color(0xFFB71C1C).copy(alpha = 0.88f)
                            else Color.Black.copy(alpha = 0.62f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isRecording) {
                                    Icon(
                                        Icons.Rounded.FiberManualRecord,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    val mins = recordingSeconds / 60
                                    val secs = recordingSeconds % 60
                                    Text(
                                        text = String.format(Locale.US, "Запись %02d:%02d — ведите вдоль полки", mins, secs),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                } else {
                                    Text(
                                        text = "Нажмите «Начать видео», чтобы снять витрину",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    } else if (liveReading != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            shape = RoundedCornerShape(18.dp),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    captureSinglePhoto(
                                        context = context,
                                        imageCapture = imageCapture,
                                        onCaptured = { bmp, rot ->
                                            onCaptureBitmap(bmp, rot, CaptureSource.LIVE)
                                        },
                                        onError = { msg -> cameraError = msg }
                                    )
                                }
                                .testTag("live_ocr_chip")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DocumentScanner,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = liveReading.productHint,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Нажмите, чтобы зафиксировать",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "${liveReading.priceText} ${liveReading.currency}",
                                    style = PriceMonoStyle,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        Surface(
                            color = Color.Black.copy(alpha = 0.56f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            Text(
                                text = "Наведите на ценник — распознавание идёт автоматически",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPickFromGallery,
                    enabled = !isRecording,
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("pick_media_quick_button"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Файл")
                }

                if (cameraMode == CameraCaptureMode.PHOTO_LIVE) {
                    Button(
                        onClick = {
                            captureSinglePhoto(
                                context = context,
                                imageCapture = imageCapture,
                                onCaptured = { bmp, rot ->
                                    onCaptureBitmap(bmp, rot, CaptureSource.CAMERA)
                                },
                                onError = { msg -> cameraError = msg }
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("capture_photo_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Снять ценник", style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    Button(
                        onClick = {
                            val currentRec = activeRecording
                            if (currentRec != null) {
                                currentRec.stop()
                                activeRecording = null
                                isRecording = false
                            } else {
                                val outFile = createTempVideoFile(context)
                                val outputOptions = FileOutputOptions.Builder(outFile).build()
                                isRecording = true
                                activeRecording = videoCapture.output
                                    .prepareRecording(context, outputOptions)
                                    .start(ContextCompat.getMainExecutor(context)) { event ->
                                        when (event) {
                                            is VideoRecordEvent.Finalize -> {
                                                isRecording = false
                                                activeRecording = null
                                                if (!event.hasError()) {
                                                    onVideoRecorded(Uri.fromFile(outFile))
                                                } else {
                                                    Log.e("VideoCapture", "Record error: ${event.error}")
                                                    cameraError = "Ошибка записи видео (${event.error}). Попробуйте выбрать видео из галереи."
                                                }
                                            }
                                            else -> Unit
                                        }
                                    }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("record_video_toggle_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Videocam,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isRecording) "Стоп и распознать" else "Начать видео",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        } else {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Text(
                        text = cameraError ?: "Доступ к камере для сканирования",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Разрешите доступ к камере для живого считывания ценников, фото и съёмки видео, либо выберите файл из галереи.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (cameraError == null) {
                            Button(
                                onClick = onRequestPermission,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Включить камеру")
                            }
                        }
                        OutlinedButton(
                            onClick = onPickFromGallery,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("pick_photo_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Из галереи")
                        }
                    }
                }
            }
        }
    }
}

private fun captureSinglePhoto(
    context: Context,
    imageCapture: ImageCapture,
    onCaptured: (Bitmap, Int) -> Unit,
    onError: (String) -> Unit
) {
    val executor = ContextCompat.getMainExecutor(context)
    imageCapture.takePicture(
        executor,
        object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val rotation = image.imageInfo.rotationDegrees
                    val bitmap = image.toBitmap()
                    onCaptured(bitmap, rotation)
                } finally {
                    image.close()
                }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e("CameraCapture", "Photo capture failed", exception)
                onError("Не удалось сделать снимок. Попробуйте фото из галереи.")
            }
        }
    )
}

private fun createTempVideoFile(context: Context): File {
    val dir = File(context.cacheDir, "camera_media").apply { mkdirs() }
    return File(dir, "shelf_${System.currentTimeMillis()}.mp4")
}
