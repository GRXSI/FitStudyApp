package com.fitstudy.shared.domain.training

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class PoseExercise(val labelDe: String) {
    SQUAT("Kniebeugen"),
    PUSHUP("Liegestütze")
}

enum class PoseStage {
    READY,
    UP,
    DOWN
}

data class PosePoint(
    val x: Float,
    val y: Float,
    val inFrameLikelihood: Float
)

data class PoseFrame(
    val shoulder: PosePoint?,
    val elbow: PosePoint?,
    val wrist: PosePoint?,
    val hip: PosePoint?,
    val knee: PosePoint?,
    val ankle: PosePoint?
)

data class PoseCounterState(
    val exercise: PoseExercise,
    val reps: Int,
    val stage: PoseStage,
    val currentAngleDeg: Double?,
    val feedbackDe: String
)

/**
 * Pure-Kotlin joint-angle state machine for offline camera rep counting (Squats & Push-ups).
 * Applies confidence filtering, 3-frame moving average smoothing, and hysteresis thresholds
 * so shallow partial reps and jitter frames never produce false repetitions.
 */
class PoseRepCounter(
    val exercise: PoseExercise,
    private val minConfidence: Float = DEFAULT_MIN_CONFIDENCE
) {
    private var reps: Int = 0
    private var stage: PoseStage = PoseStage.READY
    private var lastSmoothedAngle: Double? = null
    private var feedbackDe: String = "Positioniere dich gut sichtbar im Bild"
    private val angleWindow = ArrayDeque<Double>(WINDOW_SIZE)

    fun currentState(): PoseCounterState = PoseCounterState(
        exercise = exercise,
        reps = reps,
        stage = stage,
        currentAngleDeg = lastSmoothedAngle,
        feedbackDe = feedbackDe
    )

    fun reset(): PoseCounterState {
        reps = 0
        stage = PoseStage.READY
        lastSmoothedAngle = null
        angleWindow.clear()
        feedbackDe = "Zähler zurückgesetzt – bereit!"
        return currentState()
    }

    fun processFrame(frame: PoseFrame): PoseCounterState {
        val triplet = when (exercise) {
            PoseExercise.SQUAT -> Triple(frame.hip, frame.knee, frame.ankle)
            PoseExercise.PUSHUP -> Triple(frame.shoulder, frame.elbow, frame.wrist)
        }
        val a = triplet.first
        val b = triplet.second
        val c = triplet.third
        if (a == null || b == null || c == null ||
            a.inFrameLikelihood < minConfidence ||
            b.inFrameLikelihood < minConfidence ||
            c.inFrameLikelihood < minConfidence
        ) {
            feedbackDe = "Körper nicht vollständig sichtbar – kurz Abstand prüfen"
            return currentState()
        }

        val rawAngle = computeJointAngleDegrees(a, b, c) ?: return currentState()
        if (angleWindow.size >= WINDOW_SIZE) {
            angleWindow.removeFirst()
        }
        angleWindow.addLast(rawAngle)
        val smoothed = angleWindow.average()
        lastSmoothedAngle = smoothed

        val downThreshold = when (exercise) {
            PoseExercise.SQUAT -> SQUAT_DOWN_DEG
            PoseExercise.PUSHUP -> PUSHUP_DOWN_DEG
        }
        val upThreshold = UP_EXTENSION_DEG

        when {
            smoothed <= downThreshold -> {
                stage = PoseStage.DOWN
                feedbackDe = "Tiefe erreicht (${smoothed.roundToInt()}°) – jetzt hochdrücken!"
            }
            smoothed >= upThreshold -> {
                if (stage == PoseStage.DOWN) {
                    reps++
                    feedbackDe = "Wiederholung $reps gezählt! Stark!"
                } else {
                    feedbackDe = "Bereit – kontrolliert nach unten"
                }
                stage = PoseStage.UP
            }
            else -> {
                feedbackDe = if (stage == PoseStage.DOWN) {
                    "Weiter strecken (${smoothed.roundToInt()}°)"
                } else {
                    "Noch etwas tiefer (${smoothed.roundToInt()}°)"
                }
            }
        }
        return currentState()
    }

    companion object {
        const val DEFAULT_MIN_CONFIDENCE = 0.6f
        private const val WINDOW_SIZE = 3
        private const val SQUAT_DOWN_DEG = 100.0
        private const val PUSHUP_DOWN_DEG = 95.0
        private const val UP_EXTENSION_DEG = 155.0

        fun computeJointAngleDegrees(a: PosePoint, b: PosePoint, c: PosePoint): Double? {
            val v1x = (a.x - b.x).toDouble()
            val v1y = (a.y - b.y).toDouble()
            val v2x = (c.x - b.x).toDouble()
            val v2y = (c.y - b.y).toDouble()
            val len1 = sqrt(v1x * v1x + v1y * v1y)
            val len2 = sqrt(v2x * v2x + v2y * v2y)
            if (!len1.isFinite() || !len2.isFinite() || len1 < 1e-6 || len2 < 1e-6) return null
            val cosTheta = ((v1x * v2x + v1y * v2y) / (len1 * len2)).coerceIn(-1.0, 1.0)
            return acos(cosTheta) * (180.0 / PI)
        }
    }
}
