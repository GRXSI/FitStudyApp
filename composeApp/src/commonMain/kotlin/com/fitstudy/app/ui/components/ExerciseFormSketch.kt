package com.fitstudy.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.domain.training.ExerciseBlueprintResolver
import com.fitstudy.shared.domain.training.ExerciseBlueprintType
import kotlinx.coroutines.delay

/**
 * 2-phase animated biomechanical exercise sketch (Startposition <-> Ausführung), 100 % offline.
 * Covers all 19 ExerciseBlueprintType patterns with smooth joint interpolation, equipment cues,
 * target-muscle highlights, and motion-direction arrows.
 */
@Composable
fun ExerciseFormSketchCanvas(
    blueprintType: ExerciseBlueprintType,
    isExecutionPhase: Boolean,
    accentColor: Color = MaterialTheme.fitStudyAccents.training,
    modifier: Modifier = Modifier
) {
    val phase by animateFloatAsState(
        targetValue = if (isExecutionPhase) 1f else 0f,
        animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
        label = "exercisePhase"
    )
    val bgColor = MaterialTheme.fitStudyAccents.heroStart
    val gridColor = Color.White.copy(alpha = 0.06f)
    val floorColor = Color.White.copy(alpha = 0.22f)
    val bodyColor = Color(0xFFE6F0F4)
    val equipColor = Color(0xFF94A3B8)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawBlueprintGrid(gridColor, floorColor)
            val rig = resolveRig(blueprintType, phase)
            drawEquipment(blueprintType, rig, equipColor, accentColor)
            drawAthleteRig(rig, bodyColor, accentColor)
            drawMotionCue(rig, accentColor)
        }
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            shape = RoundedCornerShape(999.dp),
            color = accentColor.copy(alpha = 0.20f),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
        ) {
            Text(
                text = if (isExecutionPhase) "Phase 2 · Ausführung" else "Phase 1 · Startposition",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

private data class RigPose(
    val head: Offset,
    val shoulder: Offset,
    val elbow: Offset,
    val hand: Offset,
    val hip: Offset,
    val knee: Offset,
    val foot: Offset,
    val secondaryKnee: Offset? = null,
    val secondaryFoot: Offset? = null,
    val secondaryHand: Offset? = null,
    val activeZoneStart: Offset,
    val activeZoneEnd: Offset,
    val motionFrom: Offset,
    val motionTo: Offset
)

private fun lerpPt(a: Offset, b: Offset, t: Float): Offset =
    Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

private fun lerpPose(a: RigPose, b: RigPose, t: Float): RigPose = RigPose(
    head = lerpPt(a.head, b.head, t),
    shoulder = lerpPt(a.shoulder, b.shoulder, t),
    elbow = lerpPt(a.elbow, b.elbow, t),
    hand = lerpPt(a.hand, b.hand, t),
    hip = lerpPt(a.hip, b.hip, t),
    knee = lerpPt(a.knee, b.knee, t),
    foot = lerpPt(a.foot, b.foot, t),
    secondaryKnee = if (a.secondaryKnee != null && b.secondaryKnee != null) {
        lerpPt(a.secondaryKnee, b.secondaryKnee, t)
    } else null,
    secondaryFoot = if (a.secondaryFoot != null && b.secondaryFoot != null) {
        lerpPt(a.secondaryFoot, b.secondaryFoot, t)
    } else null,
    secondaryHand = if (a.secondaryHand != null && b.secondaryHand != null) {
        lerpPt(a.secondaryHand, b.secondaryHand, t)
    } else null,
    activeZoneStart = lerpPt(a.activeZoneStart, b.activeZoneStart, t),
    activeZoneEnd = lerpPt(a.activeZoneEnd, b.activeZoneEnd, t),
    motionFrom = b.motionFrom,
    motionTo = b.motionTo
)

/**
 * Normalized coordinates (0..1 x, 0..1 y; floor is y = 0.86f).
 */
private fun resolveRig(type: ExerciseBlueprintType, phase: Float): RigPose {
    val (start, exec) = when (type) {
        ExerciseBlueprintType.SQUAT -> RigPose(
            head = Offset(0.50f, 0.22f), shoulder = Offset(0.50f, 0.31f),
            elbow = Offset(0.45f, 0.38f), hand = Offset(0.49f, 0.30f),
            hip = Offset(0.50f, 0.54f), knee = Offset(0.51f, 0.70f), foot = Offset(0.50f, 0.86f),
            activeZoneStart = Offset(0.50f, 0.54f), activeZoneEnd = Offset(0.51f, 0.70f),
            motionFrom = Offset(0.32f, 0.44f), motionTo = Offset(0.32f, 0.66f)
        ) to RigPose(
            head = Offset(0.55f, 0.38f), shoulder = Offset(0.52f, 0.47f),
            elbow = Offset(0.47f, 0.54f), hand = Offset(0.51f, 0.46f),
            hip = Offset(0.41f, 0.68f), knee = Offset(0.57f, 0.69f), foot = Offset(0.50f, 0.86f),
            activeZoneStart = Offset(0.41f, 0.68f), activeZoneEnd = Offset(0.57f, 0.69f),
            motionFrom = Offset(0.32f, 0.44f), motionTo = Offset(0.32f, 0.66f)
        )

        ExerciseBlueprintType.DEADLIFT -> RigPose(
            head = Offset(0.61f, 0.45f), shoulder = Offset(0.54f, 0.50f),
            elbow = Offset(0.54f, 0.64f), hand = Offset(0.54f, 0.78f),
            hip = Offset(0.39f, 0.62f), knee = Offset(0.52f, 0.72f), foot = Offset(0.49f, 0.86f),
            activeZoneStart = Offset(0.39f, 0.62f), activeZoneEnd = Offset(0.54f, 0.50f),
            motionFrom = Offset(0.68f, 0.76f), motionTo = Offset(0.68f, 0.52f)
        ) to RigPose(
            head = Offset(0.50f, 0.21f), shoulder = Offset(0.50f, 0.31f),
            elbow = Offset(0.51f, 0.44f), hand = Offset(0.52f, 0.56f),
            hip = Offset(0.50f, 0.54f), knee = Offset(0.50f, 0.70f), foot = Offset(0.49f, 0.86f),
            activeZoneStart = Offset(0.50f, 0.54f), activeZoneEnd = Offset(0.50f, 0.31f),
            motionFrom = Offset(0.68f, 0.76f), motionTo = Offset(0.68f, 0.52f)
        )

        ExerciseBlueprintType.BENCH_PRESS -> RigPose(
            head = Offset(0.30f, 0.60f), shoulder = Offset(0.40f, 0.62f),
            elbow = Offset(0.42f, 0.48f), hand = Offset(0.42f, 0.34f),
            hip = Offset(0.60f, 0.64f), knee = Offset(0.71f, 0.67f), foot = Offset(0.73f, 0.86f),
            activeZoneStart = Offset(0.40f, 0.62f), activeZoneEnd = Offset(0.42f, 0.48f),
            motionFrom = Offset(0.42f, 0.54f), motionTo = Offset(0.42f, 0.30f)
        ) to RigPose(
            head = Offset(0.30f, 0.60f), shoulder = Offset(0.40f, 0.62f),
            elbow = Offset(0.44f, 0.67f), hand = Offset(0.42f, 0.55f),
            hip = Offset(0.60f, 0.64f), knee = Offset(0.71f, 0.67f), foot = Offset(0.73f, 0.86f),
            activeZoneStart = Offset(0.40f, 0.62f), activeZoneEnd = Offset(0.44f, 0.67f),
            motionFrom = Offset(0.42f, 0.54f), motionTo = Offset(0.42f, 0.30f)
        )

        ExerciseBlueprintType.INCLINE_PRESS -> RigPose(
            head = Offset(0.34f, 0.44f), shoulder = Offset(0.42f, 0.50f),
            elbow = Offset(0.45f, 0.38f), hand = Offset(0.47f, 0.25f),
            hip = Offset(0.58f, 0.65f), knee = Offset(0.70f, 0.68f), foot = Offset(0.72f, 0.86f),
            activeZoneStart = Offset(0.42f, 0.50f), activeZoneEnd = Offset(0.45f, 0.38f),
            motionFrom = Offset(0.47f, 0.46f), motionTo = Offset(0.47f, 0.23f)
        ) to RigPose(
            head = Offset(0.34f, 0.44f), shoulder = Offset(0.42f, 0.50f),
            elbow = Offset(0.45f, 0.58f), hand = Offset(0.47f, 0.46f),
            hip = Offset(0.58f, 0.65f), knee = Offset(0.70f, 0.68f), foot = Offset(0.72f, 0.86f),
            activeZoneStart = Offset(0.42f, 0.50f), activeZoneEnd = Offset(0.47f, 0.46f),
            motionFrom = Offset(0.47f, 0.46f), motionTo = Offset(0.47f, 0.23f)
        )

        ExerciseBlueprintType.OVERHEAD_PRESS -> RigPose(
            head = Offset(0.50f, 0.27f), shoulder = Offset(0.50f, 0.36f),
            elbow = Offset(0.56f, 0.43f), hand = Offset(0.54f, 0.34f),
            hip = Offset(0.50f, 0.57f), knee = Offset(0.50f, 0.72f), foot = Offset(0.50f, 0.86f),
            activeZoneStart = Offset(0.50f, 0.36f), activeZoneEnd = Offset(0.56f, 0.43f),
            motionFrom = Offset(0.64f, 0.36f), motionTo = Offset(0.64f, 0.14f)
        ) to RigPose(
            head = Offset(0.50f, 0.27f), shoulder = Offset(0.50f, 0.36f),
            elbow = Offset(0.51f, 0.25f), hand = Offset(0.51f, 0.14f),
            hip = Offset(0.50f, 0.57f), knee = Offset(0.50f, 0.72f), foot = Offset(0.50f, 0.86f),
            activeZoneStart = Offset(0.50f, 0.36f), activeZoneEnd = Offset(0.51f, 0.14f),
            motionFrom = Offset(0.64f, 0.36f), motionTo = Offset(0.64f, 0.14f)
        )

        ExerciseBlueprintType.BARBELL_ROW -> RigPose(
            head = Offset(0.64f, 0.36f), shoulder = Offset(0.56f, 0.42f),
            elbow = Offset(0.56f, 0.57f), hand = Offset(0.56f, 0.71f),
            hip = Offset(0.40f, 0.55f), knee = Offset(0.46f, 0.71f), foot = Offset(0.45f, 0.86f),
            activeZoneStart = Offset(0.40f, 0.55f), activeZoneEnd = Offset(0.56f, 0.42f),
            motionFrom = Offset(0.66f, 0.70f), motionTo = Offset(0.66f, 0.50f)
        ) to RigPose(
            head = Offset(0.64f, 0.36f), shoulder = Offset(0.56f, 0.42f),
            elbow = Offset(0.47f, 0.45f), hand = Offset(0.50f, 0.55f),
            hip = Offset(0.40f, 0.55f), knee = Offset(0.46f, 0.71f), foot = Offset(0.45f, 0.86f),
            activeZoneStart = Offset(0.40f, 0.55f), activeZoneEnd = Offset(0.47f, 0.45f),
            motionFrom = Offset(0.66f, 0.70f), motionTo = Offset(0.66f, 0.50f)
        )

        ExerciseBlueprintType.CABLE_ROW -> RigPose(
            head = Offset(0.56f, 0.32f), shoulder = Offset(0.55f, 0.42f),
            elbow = Offset(0.44f, 0.50f), hand = Offset(0.32f, 0.54f),
            hip = Offset(0.54f, 0.65f), knee = Offset(0.42f, 0.68f), foot = Offset(0.30f, 0.76f),
            activeZoneStart = Offset(0.55f, 0.42f), activeZoneEnd = Offset(0.54f, 0.65f),
            motionFrom = Offset(0.33f, 0.42f), motionTo = Offset(0.51f, 0.42f)
        ) to RigPose(
            head = Offset(0.59f, 0.32f), shoulder = Offset(0.58f, 0.42f),
            elbow = Offset(0.64f, 0.54f), hand = Offset(0.51f, 0.55f),
            hip = Offset(0.54f, 0.65f), knee = Offset(0.42f, 0.68f), foot = Offset(0.30f, 0.76f),
            activeZoneStart = Offset(0.58f, 0.42f), activeZoneEnd = Offset(0.64f, 0.54f),
            motionFrom = Offset(0.33f, 0.42f), motionTo = Offset(0.51f, 0.42f)
        )

        ExerciseBlueprintType.PULL_UP -> RigPose(
            head = Offset(0.50f, 0.35f), shoulder = Offset(0.50f, 0.43f),
            elbow = Offset(0.44f, 0.29f), hand = Offset(0.44f, 0.16f),
            secondaryHand = Offset(0.56f, 0.16f),
            hip = Offset(0.50f, 0.63f), knee = Offset(0.50f, 0.75f), foot = Offset(0.50f, 0.84f),
            activeZoneStart = Offset(0.50f, 0.43f), activeZoneEnd = Offset(0.50f, 0.58f),
            motionFrom = Offset(0.66f, 0.54f), motionTo = Offset(0.66f, 0.32f)
        ) to RigPose(
            head = Offset(0.50f, 0.15f), shoulder = Offset(0.50f, 0.24f),
            elbow = Offset(0.39f, 0.33f), hand = Offset(0.44f, 0.16f),
            secondaryHand = Offset(0.56f, 0.16f),
            hip = Offset(0.50f, 0.46f), knee = Offset(0.50f, 0.60f), foot = Offset(0.50f, 0.72f),
            activeZoneStart = Offset(0.50f, 0.24f), activeZoneEnd = Offset(0.50f, 0.42f),
            motionFrom = Offset(0.66f, 0.54f), motionTo = Offset(0.66f, 0.32f)
        )

        ExerciseBlueprintType.LAT_PULLDOWN -> RigPose(
            head = Offset(0.50f, 0.34f), shoulder = Offset(0.50f, 0.43f),
            elbow = Offset(0.44f, 0.30f), hand = Offset(0.42f, 0.18f),
            secondaryHand = Offset(0.58f, 0.18f),
            hip = Offset(0.50f, 0.65f), knee = Offset(0.59f, 0.66f), foot = Offset(0.60f, 0.85f),
            activeZoneStart = Offset(0.50f, 0.43f), activeZoneEnd = Offset(0.50f, 0.60f),
            motionFrom = Offset(0.66f, 0.22f), motionTo = Offset(0.66f, 0.44f)
        ) to RigPose(
            head = Offset(0.49f, 0.35f), shoulder = Offset(0.48f, 0.44f),
            elbow = Offset(0.40f, 0.53f), hand = Offset(0.44f, 0.40f),
            secondaryHand = Offset(0.56f, 0.40f),
            hip = Offset(0.50f, 0.65f), knee = Offset(0.59f, 0.66f), foot = Offset(0.60f, 0.85f),
            activeZoneStart = Offset(0.48f, 0.44f), activeZoneEnd = Offset(0.40f, 0.53f),
            motionFrom = Offset(0.66f, 0.22f), motionTo = Offset(0.66f, 0.44f)
        )

        ExerciseBlueprintType.PUSH_UP -> RigPose(
            head = Offset(0.71f, 0.52f), shoulder = Offset(0.64f, 0.57f),
            elbow = Offset(0.64f, 0.71f), hand = Offset(0.64f, 0.85f),
            hip = Offset(0.46f, 0.68f), knee = Offset(0.35f, 0.77f), foot = Offset(0.24f, 0.85f),
            activeZoneStart = Offset(0.64f, 0.57f), activeZoneEnd = Offset(0.64f, 0.71f),
            motionFrom = Offset(0.76f, 0.54f), motionTo = Offset(0.76f, 0.74f)
        ) to RigPose(
            head = Offset(0.72f, 0.68f), shoulder = Offset(0.64f, 0.73f),
            elbow = Offset(0.56f, 0.76f), hand = Offset(0.64f, 0.85f),
            hip = Offset(0.46f, 0.77f), knee = Offset(0.35f, 0.81f), foot = Offset(0.24f, 0.85f),
            activeZoneStart = Offset(0.64f, 0.73f), activeZoneEnd = Offset(0.56f, 0.76f),
            motionFrom = Offset(0.76f, 0.54f), motionTo = Offset(0.76f, 0.74f)
        )

        ExerciseBlueprintType.DIP -> RigPose(
            head = Offset(0.50f, 0.22f), shoulder = Offset(0.50f, 0.31f),
            elbow = Offset(0.50f, 0.43f), hand = Offset(0.50f, 0.54f),
            hip = Offset(0.48f, 0.54f), knee = Offset(0.49f, 0.67f), foot = Offset(0.45f, 0.77f),
            activeZoneStart = Offset(0.50f, 0.31f), activeZoneEnd = Offset(0.50f, 0.43f),
            motionFrom = Offset(0.65f, 0.32f), motionTo = Offset(0.65f, 0.52f)
        ) to RigPose(
            head = Offset(0.52f, 0.36f), shoulder = Offset(0.52f, 0.45f),
            elbow = Offset(0.44f, 0.45f), hand = Offset(0.50f, 0.54f),
            hip = Offset(0.47f, 0.66f), knee = Offset(0.49f, 0.76f), foot = Offset(0.45f, 0.83f),
            activeZoneStart = Offset(0.52f, 0.45f), activeZoneEnd = Offset(0.44f, 0.45f),
            motionFrom = Offset(0.65f, 0.32f), motionTo = Offset(0.65f, 0.52f)
        )

        ExerciseBlueprintType.LUNGE -> RigPose(
            head = Offset(0.48f, 0.22f), shoulder = Offset(0.48f, 0.31f),
            elbow = Offset(0.47f, 0.44f), hand = Offset(0.48f, 0.54f),
            hip = Offset(0.48f, 0.54f), knee = Offset(0.56f, 0.70f), foot = Offset(0.60f, 0.86f),
            secondaryKnee = Offset(0.40f, 0.70f), secondaryFoot = Offset(0.36f, 0.86f),
            activeZoneStart = Offset(0.48f, 0.54f), activeZoneEnd = Offset(0.56f, 0.70f),
            motionFrom = Offset(0.30f, 0.48f), motionTo = Offset(0.30f, 0.68f)
        ) to RigPose(
            head = Offset(0.49f, 0.35f), shoulder = Offset(0.49f, 0.44f),
            elbow = Offset(0.48f, 0.56f), hand = Offset(0.49f, 0.66f),
            hip = Offset(0.48f, 0.67f), knee = Offset(0.61f, 0.69f), foot = Offset(0.62f, 0.86f),
            secondaryKnee = Offset(0.42f, 0.82f), secondaryFoot = Offset(0.32f, 0.86f),
            activeZoneStart = Offset(0.48f, 0.67f), activeZoneEnd = Offset(0.61f, 0.69f),
            motionFrom = Offset(0.30f, 0.48f), motionTo = Offset(0.30f, 0.68f)
        )

        ExerciseBlueprintType.HIP_THRUST -> RigPose(
            head = Offset(0.35f, 0.54f), shoulder = Offset(0.41f, 0.60f),
            elbow = Offset(0.47f, 0.68f), hand = Offset(0.53f, 0.74f),
            hip = Offset(0.53f, 0.79f), knee = Offset(0.65f, 0.66f), foot = Offset(0.68f, 0.86f),
            activeZoneStart = Offset(0.53f, 0.79f), activeZoneEnd = Offset(0.65f, 0.66f),
            motionFrom = Offset(0.53f, 0.76f), motionTo = Offset(0.53f, 0.56f)
        ) to RigPose(
            head = Offset(0.34f, 0.55f), shoulder = Offset(0.41f, 0.61f),
            elbow = Offset(0.48f, 0.61f), hand = Offset(0.54f, 0.60f),
            hip = Offset(0.54f, 0.61f), knee = Offset(0.67f, 0.62f), foot = Offset(0.68f, 0.86f),
            activeZoneStart = Offset(0.54f, 0.61f), activeZoneEnd = Offset(0.67f, 0.62f),
            motionFrom = Offset(0.53f, 0.76f), motionTo = Offset(0.53f, 0.56f)
        )

        ExerciseBlueprintType.LATERAL_RAISE -> RigPose(
            head = Offset(0.50f, 0.22f), shoulder = Offset(0.50f, 0.32f),
            elbow = Offset(0.44f, 0.44f), hand = Offset(0.43f, 0.55f),
            secondaryHand = Offset(0.57f, 0.55f),
            hip = Offset(0.50f, 0.55f), knee = Offset(0.50f, 0.71f), foot = Offset(0.50f, 0.86f),
            activeZoneStart = Offset(0.50f, 0.32f), activeZoneEnd = Offset(0.44f, 0.44f),
            motionFrom = Offset(0.65f, 0.54f), motionTo = Offset(0.69f, 0.33f)
        ) to RigPose(
            head = Offset(0.50f, 0.22f), shoulder = Offset(0.50f, 0.32f),
            elbow = Offset(0.38f, 0.33f), hand = Offset(0.28f, 0.33f),
            secondaryHand = Offset(0.72f, 0.33f),
            hip = Offset(0.50f, 0.55f), knee = Offset(0.50f, 0.71f), foot = Offset(0.50f, 0.86f),
            activeZoneStart = Offset(0.50f, 0.32f), activeZoneEnd = Offset(0.28f, 0.33f),
            motionFrom = Offset(0.65f, 0.54f), motionTo = Offset(0.69f, 0.33f)
        )

        ExerciseBlueprintType.BICEP_CURL -> RigPose(
            head = Offset(0.50f, 0.22f), shoulder = Offset(0.50f, 0.32f),
            elbow = Offset(0.51f, 0.46f), hand = Offset(0.53f, 0.59f),
            hip = Offset(0.50f, 0.55f), knee = Offset(0.50f, 0.71f), foot = Offset(0.50f, 0.86f),
            activeZoneStart = Offset(0.50f, 0.32f), activeZoneEnd = Offset(0.51f, 0.46f),
            motionFrom = Offset(0.63f, 0.57f), motionTo = Offset(0.63f, 0.36f)
        ) to RigPose(
            head = Offset(0.50f, 0.22f), shoulder = Offset(0.50f, 0.32f),
            elbow = Offset(0.51f, 0.46f), hand = Offset(0.57f, 0.35f),
            hip = Offset(0.50f, 0.55f), knee = Offset(0.50f, 0.71f), foot = Offset(0.50f, 0.86f),
            activeZoneStart = Offset(0.51f, 0.46f), activeZoneEnd = Offset(0.57f, 0.35f),
            motionFrom = Offset(0.63f, 0.57f), motionTo = Offset(0.63f, 0.36f)
        )

        ExerciseBlueprintType.TRICEP_EXTENSION -> RigPose(
            head = Offset(0.46f, 0.24f), shoulder = Offset(0.47f, 0.33f),
            elbow = Offset(0.50f, 0.46f), hand = Offset(0.60f, 0.43f),
            hip = Offset(0.46f, 0.55f), knee = Offset(0.48f, 0.71f), foot = Offset(0.48f, 0.86f),
            activeZoneStart = Offset(0.47f, 0.33f), activeZoneEnd = Offset(0.50f, 0.46f),
            motionFrom = Offset(0.67f, 0.42f), motionTo = Offset(0.67f, 0.62f)
        ) to RigPose(
            head = Offset(0.46f, 0.24f), shoulder = Offset(0.47f, 0.33f),
            elbow = Offset(0.50f, 0.46f), hand = Offset(0.54f, 0.61f),
            hip = Offset(0.46f, 0.55f), knee = Offset(0.48f, 0.71f), foot = Offset(0.48f, 0.86f),
            activeZoneStart = Offset(0.50f, 0.46f), activeZoneEnd = Offset(0.54f, 0.61f),
            motionFrom = Offset(0.67f, 0.42f), motionTo = Offset(0.67f, 0.62f)
        )

        ExerciseBlueprintType.PLANK_CORE -> RigPose(
            head = Offset(0.73f, 0.66f), shoulder = Offset(0.65f, 0.70f),
            elbow = Offset(0.65f, 0.84f), hand = Offset(0.72f, 0.84f),
            hip = Offset(0.47f, 0.73f), knee = Offset(0.35f, 0.79f), foot = Offset(0.24f, 0.85f),
            activeZoneStart = Offset(0.65f, 0.70f), activeZoneEnd = Offset(0.47f, 0.73f),
            motionFrom = Offset(0.47f, 0.61f), motionTo = Offset(0.62f, 0.61f)
        ) to RigPose(
            head = Offset(0.73f, 0.64f), shoulder = Offset(0.65f, 0.68f),
            elbow = Offset(0.65f, 0.84f), hand = Offset(0.72f, 0.84f),
            hip = Offset(0.47f, 0.71f), knee = Offset(0.35f, 0.78f), foot = Offset(0.24f, 0.85f),
            activeZoneStart = Offset(0.65f, 0.68f), activeZoneEnd = Offset(0.47f, 0.71f),
            motionFrom = Offset(0.47f, 0.61f), motionTo = Offset(0.62f, 0.61f)
        )

        ExerciseBlueprintType.CARDIO_ENDURANCE -> RigPose(
            head = Offset(0.53f, 0.23f), shoulder = Offset(0.51f, 0.33f),
            elbow = Offset(0.44f, 0.43f), hand = Offset(0.50f, 0.46f),
            hip = Offset(0.48f, 0.54f), knee = Offset(0.58f, 0.66f), foot = Offset(0.55f, 0.82f),
            secondaryKnee = Offset(0.41f, 0.69f), secondaryFoot = Offset(0.35f, 0.85f),
            activeZoneStart = Offset(0.48f, 0.54f), activeZoneEnd = Offset(0.58f, 0.66f),
            motionFrom = Offset(0.35f, 0.34f), motionTo = Offset(0.68f, 0.34f)
        ) to RigPose(
            head = Offset(0.55f, 0.22f), shoulder = Offset(0.52f, 0.32f),
            elbow = Offset(0.59f, 0.42f), hand = Offset(0.64f, 0.38f),
            hip = Offset(0.49f, 0.53f), knee = Offset(0.42f, 0.67f), foot = Offset(0.36f, 0.84f),
            secondaryKnee = Offset(0.59f, 0.65f), secondaryFoot = Offset(0.62f, 0.81f),
            activeZoneStart = Offset(0.49f, 0.53f), activeZoneEnd = Offset(0.59f, 0.65f),
            motionFrom = Offset(0.35f, 0.34f), motionTo = Offset(0.68f, 0.34f)
        )

        ExerciseBlueprintType.MOBILITY_STRETCH -> RigPose(
            head = Offset(0.48f, 0.30f), shoulder = Offset(0.47f, 0.40f),
            elbow = Offset(0.53f, 0.51f), hand = Offset(0.58f, 0.60f),
            hip = Offset(0.45f, 0.65f), knee = Offset(0.58f, 0.72f), foot = Offset(0.66f, 0.85f),
            secondaryKnee = Offset(0.36f, 0.78f), secondaryFoot = Offset(0.28f, 0.85f),
            activeZoneStart = Offset(0.47f, 0.40f), activeZoneEnd = Offset(0.45f, 0.65f),
            motionFrom = Offset(0.56f, 0.46f), motionTo = Offset(0.66f, 0.62f)
        ) to RigPose(
            head = Offset(0.58f, 0.40f), shoulder = Offset(0.54f, 0.48f),
            elbow = Offset(0.61f, 0.59f), hand = Offset(0.66f, 0.74f),
            hip = Offset(0.45f, 0.65f), knee = Offset(0.59f, 0.72f), foot = Offset(0.66f, 0.85f),
            secondaryKnee = Offset(0.36f, 0.78f), secondaryFoot = Offset(0.28f, 0.85f),
            activeZoneStart = Offset(0.54f, 0.48f), activeZoneEnd = Offset(0.45f, 0.65f),
            motionFrom = Offset(0.56f, 0.46f), motionTo = Offset(0.66f, 0.62f)
        )
    }
    return lerpPose(start, exec, phase)
}

private fun DrawScope.pt(norm: Offset): Offset = Offset(norm.x * size.width, norm.y * size.height)

private fun DrawScope.drawBlueprintGrid(gridColor: Color, floorColor: Color) {
    val cols = 10
    val rows = 6
    for (i in 1 until cols) {
        val x = size.width * i / cols
        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
    }
    for (j in 1 until rows) {
        val y = size.height * j / rows
        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    }
    val floorY = size.height * 0.86f
    drawLine(floorColor, Offset(size.width * 0.12f, floorY), Offset(size.width * 0.88f, floorY), strokeWidth = 2.5f)
}

private fun DrawScope.drawEquipment(
    type: ExerciseBlueprintType,
    rig: RigPose,
    equipColor: Color,
    accentColor: Color
) {
    when (type) {
        ExerciseBlueprintType.BENCH_PRESS -> {
            // Flat bench + barbell plate
            drawLine(equipColor, pt(Offset(0.28f, 0.67f)), pt(Offset(0.68f, 0.67f)), strokeWidth = 7f, cap = StrokeCap.Round)
            drawLine(equipColor, pt(Offset(0.34f, 0.67f)), pt(Offset(0.34f, 0.86f)), strokeWidth = 5f)
            drawLine(equipColor, pt(Offset(0.62f, 0.67f)), pt(Offset(0.62f, 0.86f)), strokeWidth = 5f)
            drawCircle(accentColor, radius = 11f, center = pt(rig.hand), style = Stroke(width = 4f))
        }
        ExerciseBlueprintType.INCLINE_PRESS -> {
            drawLine(equipColor, pt(Offset(0.32f, 0.48f)), pt(Offset(0.58f, 0.69f)), strokeWidth = 7f, cap = StrokeCap.Round)
            drawLine(equipColor, pt(Offset(0.58f, 0.69f)), pt(Offset(0.68f, 0.69f)), strokeWidth = 7f, cap = StrokeCap.Round)
            drawLine(equipColor, pt(Offset(0.38f, 0.55f)), pt(Offset(0.38f, 0.86f)), strokeWidth = 5f)
            drawLine(equipColor, pt(Offset(0.64f, 0.69f)), pt(Offset(0.64f, 0.86f)), strokeWidth = 5f)
            drawCircle(accentColor, radius = 9f, center = pt(rig.hand), style = Stroke(width = 3.5f))
        }
        ExerciseBlueprintType.PULL_UP -> {
            drawLine(equipColor, pt(Offset(0.30f, 0.16f)), pt(Offset(0.70f, 0.16f)), strokeWidth = 6f, cap = StrokeCap.Round)
        }
        ExerciseBlueprintType.LAT_PULLDOWN -> {
            drawLine(equipColor, pt(Offset(0.50f, 0.06f)), pt(Offset(0.50f, rig.hand.y)), strokeWidth = 2.5f)
            val barLeft = pt(rig.hand)
            val barRight = pt(rig.secondaryHand ?: Offset(0.58f, rig.hand.y))
            drawLine(accentColor, barLeft, barRight, strokeWidth = 5f, cap = StrokeCap.Round)
            drawLine(equipColor, pt(Offset(0.42f, 0.69f)), pt(Offset(0.58f, 0.69f)), strokeWidth = 7f, cap = StrokeCap.Round)
        }
        ExerciseBlueprintType.CABLE_ROW -> {
            drawLine(equipColor, pt(Offset(0.18f, 0.55f)), pt(rig.hand), strokeWidth = 2.5f)
            drawLine(equipColor, pt(Offset(0.18f, 0.30f)), pt(Offset(0.18f, 0.86f)), strokeWidth = 6f, cap = StrokeCap.Round)
            drawLine(equipColor, pt(Offset(0.46f, 0.69f)), pt(Offset(0.62f, 0.69f)), strokeWidth = 7f, cap = StrokeCap.Round)
        }
        ExerciseBlueprintType.DIP -> {
            drawLine(equipColor, pt(Offset(0.41f, 0.54f)), pt(Offset(0.59f, 0.54f)), strokeWidth = 6f, cap = StrokeCap.Round)
            drawLine(equipColor, pt(Offset(0.42f, 0.54f)), pt(Offset(0.42f, 0.86f)), strokeWidth = 5f)
            drawLine(equipColor, pt(Offset(0.58f, 0.54f)), pt(Offset(0.58f, 0.86f)), strokeWidth = 5f)
        }
        ExerciseBlueprintType.HIP_THRUST -> {
            drawLine(equipColor, pt(Offset(0.24f, 0.62f)), pt(Offset(0.42f, 0.62f)), strokeWidth = 8f, cap = StrokeCap.Round)
            drawLine(equipColor, pt(Offset(0.27f, 0.62f)), pt(Offset(0.27f, 0.86f)), strokeWidth = 5f)
            drawLine(equipColor, pt(Offset(0.39f, 0.62f)), pt(Offset(0.39f, 0.86f)), strokeWidth = 5f)
            drawCircle(accentColor, radius = 10f, center = pt(rig.hip), style = Stroke(width = 3.5f))
        }
        ExerciseBlueprintType.SQUAT,
        ExerciseBlueprintType.DEADLIFT,
        ExerciseBlueprintType.OVERHEAD_PRESS,
        ExerciseBlueprintType.BARBELL_ROW -> {
            drawCircle(accentColor, radius = 11f, center = pt(rig.hand), style = Stroke(width = 4f))
        }
        ExerciseBlueprintType.LATERAL_RAISE,
        ExerciseBlueprintType.BICEP_CURL,
        ExerciseBlueprintType.TRICEP_EXTENSION -> {
            drawCircle(accentColor, radius = 7f, center = pt(rig.hand))
            rig.secondaryHand?.let { drawCircle(accentColor, radius = 7f, center = pt(it)) }
        }
        else -> Unit
    }
}

private fun DrawScope.drawAthleteRig(
    rig: RigPose,
    bodyColor: Color,
    accentColor: Color
) {
    val limbStroke = 7.5f
    val headCenter = pt(rig.head)
    val shoulder = pt(rig.shoulder)
    val elbow = pt(rig.elbow)
    val hand = pt(rig.hand)
    val hip = pt(rig.hip)
    val knee = pt(rig.knee)
    val foot = pt(rig.foot)

    // Subtle secondary limb if present (e.g., lunge back leg or wide pull-up arm)
    if (rig.secondaryKnee != null && rig.secondaryFoot != null) {
        val sk = pt(rig.secondaryKnee)
        val sf = pt(rig.secondaryFoot)
        drawLine(bodyColor.copy(alpha = 0.45f), hip, sk, strokeWidth = limbStroke, cap = StrokeCap.Round)
        drawLine(bodyColor.copy(alpha = 0.45f), sk, sf, strokeWidth = limbStroke, cap = StrokeCap.Round)
    }
    if (rig.secondaryHand != null) {
        drawLine(bodyColor.copy(alpha = 0.55f), shoulder, pt(rig.secondaryHand), strokeWidth = 6f, cap = StrokeCap.Round)
    }

    // Active muscle glow along the primary working segment
    drawLine(
        color = accentColor.copy(alpha = 0.32f),
        start = pt(rig.activeZoneStart),
        end = pt(rig.activeZoneEnd),
        strokeWidth = 22f,
        cap = StrokeCap.Round
    )

    // Core skeleton
    drawLine(bodyColor, shoulder, hip, strokeWidth = 9f, cap = StrokeCap.Round)
    drawLine(bodyColor, hip, knee, strokeWidth = limbStroke, cap = StrokeCap.Round)
    drawLine(bodyColor, knee, foot, strokeWidth = limbStroke, cap = StrokeCap.Round)
    drawLine(bodyColor, shoulder, elbow, strokeWidth = 6.5f, cap = StrokeCap.Round)
    drawLine(bodyColor, elbow, hand, strokeWidth = 6.5f, cap = StrokeCap.Round)

    // Head
    drawCircle(bodyColor, radius = 14f, center = headCenter)

    // Key joints highlighted in accent
    listOf(shoulder, elbow, hip, knee).forEach { joint ->
        drawCircle(accentColor, radius = 5.5f, center = joint)
    }
}

private fun DrawScope.drawMotionCue(rig: RigPose, accentColor: Color) {
    val from = pt(rig.motionFrom)
    val to = pt(rig.motionTo)
    drawLine(accentColor.copy(alpha = 0.85f), from, to, strokeWidth = 3.2f, cap = StrokeCap.Round)
    val dx = to.x - from.x
    val dy = to.y - from.y
    val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
    val ux = dx / len
    val uy = dy / len
    val headLen = 11f
    val leftWing = Offset(to.x - ux * headLen - uy * 6f, to.y - uy * headLen + ux * 6f)
    val rightWing = Offset(to.x - ux * headLen + uy * 6f, to.y - uy * headLen - ux * 6f)
    drawLine(accentColor, to, leftWing, strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawLine(accentColor, to, rightWing, strokeWidth = 3.2f, cap = StrokeCap.Round)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExercisePreviewSheetContent(
    exercise: ExerciseEntity,
    onAddToWorkout: (() -> Unit)? = null,
    onOpenPoseCounter: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val accents = MaterialTheme.fitStudyAccents
    val spec = remember(exercise.id, exercise.canonicalId, exercise.name) {
        ExerciseBlueprintResolver.resolve(exercise)
    }
    var isExecutionPhase by remember { mutableStateOf(false) }
    var autoLoop by remember { mutableStateOf(true) }

    LaunchedEffect(autoLoop) {
        while (autoLoop) {
            delay(1350L)
            isExecutionPhase = !isExecutionPhase
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = exercise.name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "${spec.type.labelDe} · ${exercise.equipment} · ${exercise.primaryMuscle}",
            style = MaterialTheme.typography.labelMedium,
            color = accents.mutedText
        )

        ExerciseFormSketchCanvas(
            blueprintType = spec.type,
            isExecutionPhase = isExecutionPhase,
            accentColor = accents.training
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !isExecutionPhase && !autoLoop,
                onClick = {
                    autoLoop = false
                    isExecutionPhase = false
                },
                label = { Text("Startposition") }
            )
            FilterChip(
                selected = isExecutionPhase && !autoLoop,
                onClick = {
                    autoLoop = false
                    isExecutionPhase = true
                },
                label = { Text("Ausführung") }
            )
            FilterChip(
                selected = autoLoop,
                onClick = { autoLoop = !autoLoop },
                label = { Text(if (autoLoop) "Auto: An" else "Auto: Aus") }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Zielmuskulatur",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                spec.primaryMusclesDe.forEach { muscle ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accents.training.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accents.training.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "Primär: $muscle",
                            style = MaterialTheme.typography.labelMedium,
                            color = accents.training,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                spec.secondaryMusclesDe.forEach { muscle ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = muscle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Saubere Technik (3 Punkte)",
                style = MaterialTheme.typography.labelLarge
            )
            spec.cuesDe.forEachIndexed { idx, cue ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(accents.training.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${idx + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = accents.training,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = cue,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = accents.nutrition.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, accents.nutrition.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Häufiger Fehler",
                    style = MaterialTheme.typography.labelLarge,
                    color = accents.nutrition
                )
                Text(
                    text = spec.mistakeWarningDe,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (onAddToWorkout != null) {
                Button(
                    onClick = {
                        onAddToWorkout()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = accents.training, contentColor = Color(0xFF061214))
                ) {
                    Text("Zur Session", fontWeight = FontWeight.Bold)
                }
            }
            if (onOpenPoseCounter != null) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenPoseCounter()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("KI-Zähler")
                }
            }
        }
        OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text("Schließen")
        }
        Spacer(Modifier.height(10.dp))
    }
}
