package com.fitstudy.shared.domain.training

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

class PoseRepCounterTest {

    private fun frameWithKneeAngle(degrees: Double, confidence: Float = 0.95f): PoseFrame {
        // Knee at origin (0,0), hip straight up (0, -1), ankle rotated by `degrees`
        val rad = degrees * PI / 180.0
        val hip = PosePoint(0f, -1f, confidence)
        val knee = PosePoint(0f, 0f, confidence)
        val ankle = PosePoint(sin(rad).toFloat(), (-cos(rad)).toFloat(), confidence)
        return PoseFrame(shoulder = null, elbow = null, wrist = null, hip = hip, knee = knee, ankle = ankle)
    }

    private fun frameWithElbowAngle(degrees: Double, confidence: Float = 0.95f): PoseFrame {
        val rad = degrees * PI / 180.0
        val shoulder = PosePoint(0f, -1f, confidence)
        val elbow = PosePoint(0f, 0f, confidence)
        val wrist = PosePoint(sin(rad).toFloat(), (-cos(rad)).toFloat(), confidence)
        return PoseFrame(shoulder = shoulder, elbow = elbow, wrist = wrist, hip = null, knee = null, ankle = null)
    }

    @Test
    fun squatCounter_countsTwoFullRepsAndIgnoresPartialAndLowConfidenceFrames() {
        val counter = PoseRepCounter(PoseExercise.SQUAT)

        // Feed standing frames -> deep squat -> standing (Rep 1) -> deep squat -> standing (Rep 2)
        val sequence = listOf(170.0, 170.0, 170.0, 90.0, 88.0, 86.0, 165.0, 168.0, 170.0, 85.0, 84.0, 82.0, 166.0, 170.0, 172.0)
        var state = counter.currentState()
        for (deg in sequence) {
            state = counter.processFrame(frameWithKneeAngle(deg))
        }
        assertEquals(2, state.reps)

        // Partial shallow squats (125°) must NOT count
        for (deg in listOf(130.0, 125.0, 125.0, 170.0, 170.0, 170.0)) {
            state = counter.processFrame(frameWithKneeAngle(deg))
        }
        assertEquals(2, state.reps)

        // Low-confidence noisy frames (< 0.6) must be ignored
        for (deg in listOf(70.0, 70.0, 70.0, 175.0, 175.0, 175.0)) {
            state = counter.processFrame(frameWithKneeAngle(deg, confidence = 0.3f))
        }
        assertEquals(2, state.reps)
    }

    @Test
    fun pushupCounter_countsFullPushupAndResetsCleanly() {
        val counter = PoseRepCounter(PoseExercise.PUSHUP)
        val sequence = listOf(170.0, 170.0, 170.0, 85.0, 84.0, 82.0, 165.0, 168.0, 170.0)
        var state = counter.currentState()
        for (deg in sequence) {
            state = counter.processFrame(frameWithElbowAngle(deg))
        }
        assertEquals(1, state.reps)

        val reset = counter.reset()
        assertEquals(0, reset.reps)
    }
}
