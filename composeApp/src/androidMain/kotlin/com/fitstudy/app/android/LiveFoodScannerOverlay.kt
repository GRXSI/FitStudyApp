package com.fitstudy.app.android

import android.annotation.SuppressLint
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class LiveScannerMode(val labelDe: String) {
    BARCODE("Barcode"),
    NUTRITION_OCR("Nährwerte-Etikett")
}

/**
 * In-app live CameraX + ML Kit food scanner overlay (no external system camera app hop).
 * - BARCODE mode continuously scans EAN-8/EAN-13/UPC codes in real time with debounce.
 * - NUTRITION_OCR mode captures a full-resolution in-memory JPEG frame for EU nutrition OCR.
 */
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun LiveFoodScannerOverlay(
    onBarcodeDetected: (String) -> Unit,
    onNutritionImageCaptured: (ByteArray) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var mode by remember { mutableStateOf(LiveScannerMode.BARCODE) }
    var statusText by remember { mutableStateOf("Halte den Barcode in den Rahmen") }
    var isCapturing by remember { mutableStateOf(false) }

    val previewView = remember { PreviewView(context) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val lastDetectedAt = remember { AtomicLong(0L) }
    val hasDeliveredBarcode = remember { AtomicBoolean(false) }
    val barcodeScanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E,
                    Barcode.FORMAT_CODE_128
                )
                .build()
        )
    }

    DisposableEffect(lifecycleOwner, mode) {
        hasDeliveredBarcode.set(false)
        val isDisposed = AtomicBoolean(false)
        statusText = if (mode == LiveScannerMode.BARCODE) {
            "Halte den Barcode ruhig in den Rahmen"
        } else {
            "Nährwerttabelle (pro 100 g) ausrichten & auslesen tippen"
        }
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null

        cameraProviderFuture.addListener(
            {
                if (isDisposed.get()) return@addListener
                runCatching {
                    val provider = cameraProviderFuture.get()
                    if (isDisposed.get()) {
                        provider.unbindAll()
                        return@addListener
                    }
                    boundProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    provider.unbindAll()
                    if (mode == LiveScannerMode.BARCODE) {
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            val mediaImage = imageProxy.image
                            if (mediaImage == null || isDisposed.get() || hasDeliveredBarcode.get()) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            try {
                                val inputImage = InputImage.fromMediaImage(
                                    mediaImage,
                                    imageProxy.imageInfo.rotationDegrees
                                )
                                barcodeScanner.process(inputImage)
                                    .addOnSuccessListener { barcodes ->
                                        if (isDisposed.get()) return@addOnSuccessListener
                                        val code = barcodes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                                        val now = System.currentTimeMillis()
                                        if (code != null && now - lastDetectedAt.get() > 1_200L && hasDeliveredBarcode.compareAndSet(false, true)) {
                                            lastDetectedAt.set(now)
                                            mainExecutor.execute {
                                                if (!isDisposed.get()) onBarcodeDetected(code)
                                            }
                                        }
                                    }
                                    .addOnCompleteListener { imageProxy.close() }
                            } catch (_: Throwable) {
                                imageProxy.close()
                            }
                        }
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    } else {
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageCapture
                        )
                    }
                }.onFailure { err ->
                    if (!isDisposed.get()) {
                        statusText = "Kamera konnte nicht gestartet werden: ${err.localizedMessage ?: "Unbekannt"}"
                    }
                }
            },
            mainExecutor
        )

        onDispose {
            isDisposed.set(true)
            runCatching { boundProvider?.unbindAll() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { barcodeScanner.close() }
            analysisExecutor.shutdown()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Viewfinder target frame
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frameWidth = size.width * 0.80f
            val frameHeight = if (mode == LiveScannerMode.BARCODE) size.height * 0.24f else size.height * 0.42f
            val left = (size.width - frameWidth) / 2f
            val top = (size.height - frameHeight) / 2f
            val accent = if (mode == LiveScannerMode.BARCODE) Color(0xFF10B981) else Color(0xFFF59E0B)
            drawRoundRect(
                color = accent,
                topLeft = Offset(left, top),
                size = Size(frameWidth, frameHeight),
                cornerRadius = CornerRadius(24f, 24f),
                style = Stroke(width = 6f)
            )
        }

        // Top controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiveScannerMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { mode = m },
                        label = { Text(m.labelDe) }
                    )
                }
            }
            OutlinedButton(onClick = onClose) {
                Text("Schließen", color = Color.White)
            }
        }

        // Bottom banner & OCR shutter
        Surface(
            color = Color.Black.copy(alpha = 0.72f),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White
                )
                if (mode == LiveScannerMode.NUTRITION_OCR) {
                    Button(
                        enabled = !isCapturing,
                        onClick = {
                            isCapturing = true
                            statusText = "Nährwerte werden ausgelesen…"
                            val mainExecutor = ContextCompat.getMainExecutor(context)
                            imageCapture.takePicture(
                                analysisExecutor,
                                object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        val bytes = try {
                                            val buffer = image.planes.first().buffer
                                            ByteArray(buffer.remaining()).also { buffer.get(it) }
                                        } finally {
                                            image.close()
                                        }
                                        mainExecutor.execute {
                                            isCapturing = false
                                            onNutritionImageCaptured(bytes)
                                        }
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        mainExecutor.execute {
                                            isCapturing = false
                                            statusText = "Aufnahme fehlgeschlagen: ${exception.localizedMessage ?: "Unbekannt"}"
                                        }
                                    }
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isCapturing) "Lese Etikett…" else "Nährwerttabelle jetzt auslesen")
                    }
                }
            }
        }
    }
}
