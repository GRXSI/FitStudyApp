package com.fitstudy.app.android

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.view.Surface
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors
import kotlin.math.roundToInt

@Composable
fun CameraXGhostCapture(
    previousPhotoBytes: ByteArray?,
    onCaptured: (ByteArray) -> Unit,
    modifier: Modifier = Modifier,
    initialGhostOpacity: Float = 0.35f,
    onError: (Throwable) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val captureExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(captureExecutor) {
        onDispose {
            captureExecutor.shutdown()
        }
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    if (!hasCameraPermission) {
        Surface(modifier = modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Kamerazugriff erforderlich, um ein privates Fortschrittsfoto aufzunehmen.",
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Kamera freigeben")
                }
            }
        }
        return
    }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var ghostOpacity by remember { mutableFloatStateOf(initialGhostOpacity.coerceIn(0f, 1f)) }
    var isCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    val previewView = remember(context) {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val ghostImageBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = previousPhotoBytes) {
        value = if (previousPhotoBytes == null || previousPhotoBytes.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching {
                    decodeGhostOverlayBitmap(previousPhotoBytes)
                }.getOrNull()
            }
        }
    }

    DisposableEffect(lifecycleOwner, lensFacing, previewView) {
        var disposed = false
        var boundProvider: ProcessCameraProvider? = null
        val providerFuture = ProcessCameraProvider.getInstance(context)

        providerFuture.addListener(
            {
                if (disposed) return@addListener
                try {
                    val cameraProvider = providerFuture.get()
                    if (disposed) return@addListener
                    boundProvider = cameraProvider

                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }
                    val targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setTargetRotation(targetRotation)
                        .build()

                    val cameraSelector = CameraSelector.Builder()
                        .requireLensFacing(lensFacing)
                        .build()

                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        cameraSelector,
                        preview,
                        capture
                    )
                    imageCapture = capture
                    cameraError = null
                } catch (t: Throwable) {
                    imageCapture = null
                    cameraError = t.message ?: "Kamera konnte nicht gestartet werden."
                    onError(t)
                }
            },
            mainExecutor
        )

        onDispose {
            disposed = true
            imageCapture = null
            boundProvider?.unbindAll()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )

            ghostImageBitmap?.let { overlay ->
                Image(
                    bitmap = overlay,
                    contentDescription = "Ghost-Overlay des vorherigen Fotos",
                    contentScale = ContentScale.Crop,
                    alpha = ghostOpacity,
                    modifier = Modifier.fillMaxSize()
                )
            }

            cameraError?.let { message ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                ) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (ghostImageBitmap != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Ghost-Deckkraft",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "${(ghostOpacity * 100f).roundToInt()} %",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Slider(
                    value = ghostOpacity,
                    onValueChange = { ghostOpacity = it.coerceIn(0f, 1f) },
                    valueRange = 0f..1f
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    },
                    enabled = !isCapturing,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Kamera wechseln")
                }

                Button(
                    onClick = {
                        val activeCapture = imageCapture ?: return@Button
                        if (isCapturing) return@Button
                        isCapturing = true
                        activeCapture.takePicture(
                            captureExecutor,
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val jpegBytes = try {
                                        extractJpegBytes(image)
                                    } finally {
                                        image.close()
                                    }
                                    mainExecutor.execute {
                                        isCapturing = false
                                        if (jpegBytes.isNotEmpty()) {
                                            onCaptured(jpegBytes)
                                        } else {
                                            val emptyError = IllegalStateException(
                                                "Aufgenommenes Foto enthält keine Bilddaten."
                                            )
                                            cameraError = emptyError.message
                                            onError(emptyError)
                                        }
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    mainExecutor.execute {
                                        isCapturing = false
                                        cameraError = exception.message ?: "Fotoaufnahme fehlgeschlagen."
                                        onError(exception)
                                    }
                                }
                            }
                        )
                    },
                    enabled = imageCapture != null && !isCapturing,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isCapturing) "Speichert..." else "Foto aufnehmen")
                }
            }
        }
    }
}

private const val GHOST_OVERLAY_MAX_DIMENSION_PX = 1440

internal data class ExifTransform(
    val rotationDegrees: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f
) {
    val isIdentity: Boolean
        get() = rotationDegrees == 0f && scaleX == 1f && scaleY == 1f
}

internal fun computeInSampleSize(
    width: Int,
    height: Int,
    maxDim: Int = GHOST_OVERLAY_MAX_DIMENSION_PX
): Int {
    if (width <= 0 || height <= 0 || maxDim <= 0) return 1
    var sampleSize = 1
    while ((width / sampleSize) > maxDim || (height / sampleSize) > maxDim) {
        sampleSize *= 2
    }
    return sampleSize
}

internal fun exifTransformFor(orientation: Int): ExifTransform =
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> ExifTransform(scaleX = -1f, scaleY = 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> ExifTransform(rotationDegrees = 180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> ExifTransform(scaleX = 1f, scaleY = -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> ExifTransform(rotationDegrees = 90f, scaleX = -1f, scaleY = 1f)
        ExifInterface.ORIENTATION_ROTATE_90 -> ExifTransform(rotationDegrees = 90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> ExifTransform(rotationDegrees = 270f, scaleX = -1f, scaleY = 1f)
        ExifInterface.ORIENTATION_ROTATE_270 -> ExifTransform(rotationDegrees = 270f)
        else -> ExifTransform()
    }

private fun decodeGhostOverlayBitmap(bytes: ByteArray): ImageBitmap? {
    val boundsOptions = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)
    if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

    val decodeOptions = BitmapFactory.Options().apply {
        inSampleSize = computeInSampleSize(boundsOptions.outWidth, boundsOptions.outHeight)
    }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions) ?: return null

    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val transform = exifTransformFor(orientation)
    if (transform.isIdentity) {
        return decoded.asImageBitmap()
    }

    val matrix = Matrix().apply {
        if (transform.rotationDegrees != 0f) {
            postRotate(transform.rotationDegrees)
        }
        if (transform.scaleX != 1f || transform.scaleY != 1f) {
            postScale(transform.scaleX, transform.scaleY)
        }
    }
    val transformed = Bitmap.createBitmap(
        decoded,
        0,
        0,
        decoded.width,
        decoded.height,
        matrix,
        true
    )
    if (transformed !== decoded) {
        decoded.recycle()
    }
    return transformed.asImageBitmap()
}

private fun extractJpegBytes(image: ImageProxy): ByteArray {
    val buffer = image.planes.firstOrNull()?.buffer ?: return ByteArray(0)
    buffer.rewind()
    return ByteArray(buffer.remaining()).also { bytes ->
        buffer.get(bytes)
    }
}
