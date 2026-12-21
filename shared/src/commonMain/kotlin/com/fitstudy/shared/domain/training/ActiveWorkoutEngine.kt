package com.fitstudy.shared.domain.training

data class ActiveWorkoutState(
    val workoutType: WorkoutType,
    val title: String,
    val startedAtEpochMillis: Long,
    val accumulatedActiveSeconds: Long = 0L,
    val pausedAtEpochMillis: Long? = null
) {
    val isPaused: Boolean get() = pausedAtEpochMillis != null
}

/**
 * Deterministic timestamp-based live workout stopwatch & calorie-burn engine.
 * Paused time never accrues elapsed seconds or burned calories, and persisted timestamps
 * survive backgrounding, screen lock, and process restarts cleanly.
 */
object ActiveWorkoutEngine {

    fun start(
        workoutType: WorkoutType,
        title: String,
        nowEpochMillis: Long
    ): ActiveWorkoutState = ActiveWorkoutState(
        workoutType = workoutType,
        title = title.trim().ifEmpty { defaultTitleFor(workoutType) },
        startedAtEpochMillis = nowEpochMillis,
        accumulatedActiveSeconds = 0L,
        pausedAtEpochMillis = null
    )

    fun elapsedActiveSeconds(state: ActiveWorkoutState, nowEpochMillis: Long): Long {
        if (state.pausedAtEpochMillis != null) {
            return state.accumulatedActiveSeconds.coerceAtLeast(0L)
        }
        val runningDeltaSeconds = ((nowEpochMillis - state.startedAtEpochMillis) / 1_000L).coerceAtLeast(0L)
        return (state.accumulatedActiveSeconds + runningDeltaSeconds).coerceAtLeast(0L)
    }

    fun pause(state: ActiveWorkoutState, nowEpochMillis: Long): ActiveWorkoutState {
        if (state.pausedAtEpochMillis != null) return state
        return state.copy(
            accumulatedActiveSeconds = elapsedActiveSeconds(state, nowEpochMillis),
            pausedAtEpochMillis = nowEpochMillis
        )
    }

    fun resume(state: ActiveWorkoutState, nowEpochMillis: Long): ActiveWorkoutState {
        if (state.pausedAtEpochMillis == null) return state
        return state.copy(
            startedAtEpochMillis = nowEpochMillis,
            pausedAtEpochMillis = null
        )
    }

    fun liveBurnedKcal(
        state: ActiveWorkoutState,
        weightKg: Double,
        completedSetsCount: Int = 0,
        nowEpochMillis: Long
    ): Int = CalorieBurnEstimator.estimateBurnedKcal(
        workoutType = state.workoutType,
        activeSeconds = elapsedActiveSeconds(state, nowEpochMillis),
        weightKg = weightKg,
        completedSetsCount = completedSetsCount
    )

    private fun defaultTitleFor(workoutType: WorkoutType): String = when (workoutType) {
        WorkoutType.STRENGTH -> "Krafttraining"
        WorkoutType.BODYWEIGHT -> "Bodyweight-Workout"
        WorkoutType.ENDURANCE_MANUAL -> "Ausdauer-Einheit"
        WorkoutType.MOBILITY -> "Mobilität & Dehnen"
        WorkoutType.CUSTOM -> "Training"
    }
}
