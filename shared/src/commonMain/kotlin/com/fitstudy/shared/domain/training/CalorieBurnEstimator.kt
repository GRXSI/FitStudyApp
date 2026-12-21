package com.fitstudy.shared.domain.training

import kotlin.math.roundToInt

/**
 * Offline MET-based calorie burn estimator grounded in the Compendium of Physical Activities.
 */
object CalorieBurnEstimator {
    const val DEFAULT_WEIGHT_KG = 70.0

    fun metFor(workoutType: WorkoutType, completedSetsCount: Int = 0): Double = when (workoutType) {
        WorkoutType.STRENGTH -> if (completedSetsCount >= 12) 5.5 else 5.0
        WorkoutType.BODYWEIGHT -> 6.5
        WorkoutType.ENDURANCE_MANUAL -> 8.0
        WorkoutType.MOBILITY -> 2.8
        WorkoutType.CUSTOM -> 5.0
    }

    fun estimateBurnedKcal(
        workoutType: WorkoutType,
        activeSeconds: Long,
        weightKg: Double = DEFAULT_WEIGHT_KG,
        completedSetsCount: Int = 0
    ): Int {
        if (activeSeconds <= 0L) return 0
        val safeWeight = if (weightKg.isFinite() && weightKg > 20.0) weightKg else DEFAULT_WEIGHT_KG
        val met = metFor(workoutType, completedSetsCount)
        val hours = activeSeconds.toDouble() / 3600.0
        return (met * safeWeight * hours).roundToInt().coerceAtLeast(0)
    }
}
