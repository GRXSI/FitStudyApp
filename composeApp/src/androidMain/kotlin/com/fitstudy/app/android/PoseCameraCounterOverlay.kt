package com.fitstudy.app.android

import android.annotation.SuppressLint
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fitstudy.shared.domain.training.PoseCounterState
import com.fitstudy.shared.domain.training.PoseExercise
import com.fitstudy.shared.domain.training.PoseFrame
import com.fitstudy.shared.domain.training.PosePoint
import com.fitstudy.shared.domain.training.PoseRepCounter
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private data class SkeletonOverlayData(
    val points: List<Pair<Float, Float>>,
    val lines: List<Pair<Pair<Float, Float>, Pair<Float, Float>>>
)

/**
 * Offline on-device ML Kit Pose Detection rep counter overlay (Squats & Push-ups).
 * All frames are processed strictly in RAM — zero photos or videos are ever written to storage.
 */
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun PoseCameraCounterOverlay(
    onApplyReps: (PoseExercise, Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var exercise by remember { mutableStateOf(PoseExercise.SQUAT) }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    var counter by remember(exercise) { mutableStateOf(PoseRepCounter(exercise)) }
    var counterState by remember(exercise) { mutableStateOf(counter.currentState()) }
    var skeleton by remember { mutableStateOf<SkeletonOverlayData?>(null) }

    val previewView = remember { PreviewView(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val poseDetector = remember {
        PoseDetection.getClient(
            PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
                .build()
        )
    }

    DisposableEffect(lifecycleOwner, exercise, lensFacing) {
        val isDisposed = AtomicBoolean(false)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null
        val activeCounter = counter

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
                    val preferredSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                    val hasPreferred = provider.hasCamera(preferredSelector)
                    val selector = if (hasPreferred) {
                        preferredSelector
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    val actualMirrored = hasPreferred && lensFacing == CameraSelector.LENS_FACING_FRONT
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                        val mediaImage = imageProxy.image
                        if (mediaImage == null || isDisposed.get()) {
                            imageProxy.close()
                            return@setAnalyzer
                        }
                        try {
                            val rotation = imageProxy.imageInfo.rotationDegrees
                            val uprightWidth = if (rotation == 90 || rotation == 270) imageProxy.height else imageProxy.width
                            val uprightHeight = if (rotation == 90 || rotation == 270) imageProxy.width else imageProxy.height
                            val inputImage = InputImage.fromMediaImage(mediaImage, rotation)

                            poseDetector.process(inputImage)
                                .addOnSuccessListener { pose ->
                                    if (isDisposed.get()) return@addOnSuccessListener
                                    val frame = extractBestSideFrame(pose)
                                    val nextState = activeCounter.processFrame(frame)
                                    val overlay = buildSkeletonOverlay(
                                        pose = pose,
                                        width = uprightWidth.coerceAtLeast(1),
                                        height = uprightHeight.coerceAtLeast(1),
                                        mirrored = actualMirrored
                                    )
                                    mainExecutor.execute {
                                        if (!isDisposed.get()) {
                                            counterState = nextState
                                            skeleton = overlay
                                        }
                                    }
                                }
                                .addOnCompleteListener { imageProxy.close() }
                        } catch (_: Throwable) {
                            imageProxy.close()
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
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
            runCatching { poseDetector.close() }
            analysisExecutor.shutdown()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Live skeleton overlay
        skeleton?.let { skel ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                for ((a, b) in skel.lines) {
                    drawLine(
                        color = Color(0xFF34D399),
                        start = Offset(a.first * size.width, a.second * size.height),
                        end = Offset(b.first * size.width, b.second * size.height),
                        strokeWidth = 8f,
                        cap = StrokeCap.Round
                    )
                }
                for ((x, y) in skel.points) {
                    drawCircle(
                        color = Color(0xFF10B981),
                        radius = 12f,
                        center = Offset(x * size.width, y * size.height)
                    )
                }
            }
        }

        // Top bar: exercise selector + camera flip + close
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PoseExercise.entries.forEach { ex ->
                        FilterChip(
                            selected = exercise == ex,
                            onClick = { exercise = ex },
                            label = { Text(ex.labelDe) }
                        )
                    }
                }
                OutlinedButton(onClick = onClose) {
                    Text("Schließen", color = Color.White)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                            CameraSelector.LENS_FACING_BACK
                        } else {
                            CameraSelector.LENS_FACING_FRONT
                        }
                    }
                ) {
                    Text("Kamera wechseln", color = Color.White)
                }
                OutlinedButton(onClick = { counterState = counter.reset() }) {
                    Text("Reset", color = Color.White)
                }
            }
        }

        // Bottom HUD: live rep counter + Apply to Workout button
        Surface(
            color = Color(0xCC0B1014),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "KI-Wiederholungszähler · 100 % Offline (kein Video gespeichert)",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF94A3B8)
                )
                Text(
                    text = "${counterState.reps} Wdh.",
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF34D399)
                )
                Text(
                    text = counterState.feedbackDe,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White
                )
                Button(
                    enabled = counterState.reps > 0,
                    onClick = { onApplyReps(exercise, counterState.reps) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Satz übernehmen (${counterState.reps} × ${exercise.labelDe})")
                }
            }
        }
    }
}

private fun PoseLandmark?.toPosePoint(): PosePoint? {
    if (this == null) return null
    return PosePoint(position.x, position.y, inFrameLikelihood)
}

private fun extractBestSideFrame(pose: Pose): PoseFrame {
    val leftShoulder = pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER).toPosePoint()
    val leftElbow = pose.getPoseLandmark(PoseLandmark.LEFT_ELBOW).toPosePoint()
    val leftWrist = pose.getPoseLandmark(PoseLandmark.LEFT_WRIST).toPosePoint()
    val leftHip = pose.getPoseLandmark(PoseLandmark.LEFT_HIP).toPosePoint()
    val leftKnee = pose.getPoseLandmark(PoseLandmark.LEFT_KNEE).toPosePoint()
    val leftAnkle = pose.getPoseLandmark(PoseLandmark.LEFT_ANKLE).toPosePoint()

    val rightShoulder = pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER).toPosePoint()
    val rightElbow = pose.getPoseLandmark(PoseLandmark.RIGHT_ELBOW).toPosePoint()
    val rightWrist = pose.getPoseLandmark(PoseLandmark.RIGHT_WRIST).toPosePoint()
    val rightHip = pose.getPoseLandmark(PoseLandmark.RIGHT_HIP).toPosePoint()
    val rightKnee = pose.getPoseLandmark(PoseLandmark.RIGHT_KNEE).toPosePoint()
    val rightAnkle = pose.getPoseLandmark(PoseLandmark.RIGHT_ANKLE).toPosePoint()

    val leftScore = listOfNotNull(leftShoulder, leftElbow, leftWrist, leftHip, leftKnee, leftAnkle)
        .sumOf { it.inFrameLikelihood.toDouble() }
    val rightScore = listOfNotNull(rightShoulder, rightElbow, rightWrist, rightHip, rightKnee, rightAnkle)
        .sumOf { it.inFrameLikelihood.toDouble() }

    return if (leftScore >= rightScore) {
        PoseFrame(leftShoulder, leftElbow, leftWrist, leftHip, leftKnee, leftAnkle)
    } else {
        PoseFrame(rightShoulder, rightElbow, rightWrist, rightHip, rightKnee, rightAnkle)
    }
}

private fun buildSkeletonOverlay(
    pose: Pose,
    width: Int,
    height: Int,
    mirrored: Boolean
): SkeletonOverlayData {
    fun norm(type: Int): Pair<Float, Float>? {
        val lm = pose.getPoseLandmark(type) ?: return null
        if (lm.inFrameLikelihood < 0.5f) return null
        val nx = (lm.position.x / width.toFloat()).coerceIn(0f, 1f)
        val ny = (lm.position.y / height.toFloat()).coerceIn(0f, 1f)
        return (if (mirrored) 1f - nx else nx) to ny
    }
    val ids = listOf(
        PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER,
        PoseLandmark.LEFT_ELBOW, PoseLandmark.RIGHT_ELBOW,
        PoseLandmark.LEFT_WRIST, PoseLandmark.RIGHT_WRIST,
        PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP,
        PoseLandmark.LEFT_KNEE, PoseLandmark.RIGHT_KNEE,
        PoseLandmark.LEFT_ANKLE, PoseLandmark.RIGHT_ANKLE
    )
    val pts = ids.mapNotNull { norm(it) }
    val pairs = listOf(
        PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER,
        PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP,
        PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_HIP,
        PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_HIP,
        PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_ELBOW,
        PoseLandmark.LEFT_ELBOW to PoseLandmark.LEFT_WRIST,
        PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_ELBOW,
        PoseLandmark.RIGHT_ELBOW to PoseLandmark.RIGHT_WRIST,
        PoseLandmark.LEFT_HIP to PoseLandmark.LEFT_KNEE,
        PoseLandmark.LEFT_KNEE to PoseLandmark.LEFT_ANKLE,
        PoseLandmark.RIGHT_HIP to PoseLandmark.RIGHT_KNEE,
        PoseLandmark.RIGHT_KNEE to PoseLandmark.RIGHT_ANKLE
    )
    val lines = pairs.mapNotNull { (a, b) ->
        val pa = norm(a)
        val pb = norm(b)
        if (pa != null && pb != null) pa to pb else null
    }
    return SkeletonOverlayData(points = pts, lines = lines)
}
