package com.fitstudy.shared.domain.training

enum class WorkoutType {
    STRENGTH,
    BODYWEIGHT,
    ENDURANCE_MANUAL,
    MOBILITY,
    CUSTOM
}

enum class PrType {
    MAX_WEIGHT,
    MAX_REPS,
    MAX_VOLUME,
    BEST_ESTIMATED_1RM
}

data class SetEntry(
    val reps: Int,
    val weightKg: Double
) {
    init {
        require(reps >= 0) { "reps must be >= 0, got $reps" }
        require(weightKg >= 0.0 && weightKg.isFinite()) {
            "weightKg must be finite and >= 0.0, got $weightKg"
        }
    }
}

data class ExerciseSessionRecord(
    val sets: List<SetEntry>
)

data class ProgressionFeedback(
    val totalVolumeKg: Double,
    val bestEstimated1RmKg: Double,
    val newPrTypes: Set<PrType>,
    val isPlateauDetected: Boolean,
    val plateauHint: String?
)

/**
 * Evaluates strength progression, Epley 1RM estimates, personal records, and 3-session plateaus.
 */
object ProgressionEngine {

    private const val EPSILON = 1e-6
    private const val EPLEY_DIVISOR = 30.0
    private const val PLATEAU_HINT_DE =
        "Seit 3 Einheiten keine Steigerung bei Gewicht, geschätztem 1RM oder Volumen. " +
            "Prüfe Technik, Schlaf/Kalorien oder plane eine leichte Deload-Woche ein."

    fun evaluateSession(
        history: List<ExerciseSessionRecord>,
        current: ExerciseSessionRecord
    ): ProgressionFeedback {
        val currentVolume = totalVolume(current)
        val currentBest1Rm = bestEstimated1Rm(current)
        val currentMaxWeight = maxWeight(current)
        val currentMaxReps = maxReps(current)

        val newPrTypes = if (history.isEmpty() || current.sets.isEmpty()) {
            emptySet()
        } else {
            val priorMaxWeight = history.maxOf { maxWeight(it) }
            val priorMaxReps = history.maxOf { maxReps(it) }
            val priorMaxVolume = history.maxOf { totalVolume(it) }
            val priorBest1Rm = history.maxOf { bestEstimated1Rm(it) }

            buildSet {
                if (currentMaxWeight > priorMaxWeight + EPSILON) add(PrType.MAX_WEIGHT)
                if (currentMaxReps > priorMaxReps) add(PrType.MAX_REPS)
                if (currentVolume > priorMaxVolume + EPSILON) add(PrType.MAX_VOLUME)
                if (currentBest1Rm > priorBest1Rm + EPSILON) add(PrType.BEST_ESTIMATED_1RM)
            }
        }

        val isPlateauDetected = if (history.size >= 2) {
            val baseline = history[history.size - 2]
            val baselineMaxWeight = maxWeight(baseline)
            val baselineBest1Rm = bestEstimated1Rm(baseline)
            val baselineVolume = totalVolume(baseline)

            val recentSessions = listOf(history.last(), current)
            val hasImprovement = recentSessions.any { session ->
                maxWeight(session) > baselineMaxWeight + EPSILON ||
                    bestEstimated1Rm(session) > baselineBest1Rm + EPSILON ||
                    totalVolume(session) > baselineVolume + EPSILON
            }
            !hasImprovement
        } else {
            false
        }

        return ProgressionFeedback(
            totalVolumeKg = currentVolume,
            bestEstimated1RmKg = currentBest1Rm,
            newPrTypes = newPrTypes,
            isPlateauDetected = isPlateauDetected,
            plateauHint = if (isPlateauDetected) PLATEAU_HINT_DE else null
        )
    }

    fun estimated1Rm(set: SetEntry): Double = when {
        set.reps <= 0 -> 0.0
        set.reps == 1 -> set.weightKg
        else -> set.weightKg * (1.0 + set.reps / EPLEY_DIVISOR)
    }

    private fun totalVolume(session: ExerciseSessionRecord): Double =
        session.sets.sumOf { it.reps * it.weightKg }

    private fun bestEstimated1Rm(session: ExerciseSessionRecord): Double =
        session.sets.maxOfOrNull(::estimated1Rm) ?: 0.0

    private fun maxWeight(session: ExerciseSessionRecord): Double =
        session.sets.maxOfOrNull { it.weightKg } ?: 0.0

    private fun maxReps(session: ExerciseSessionRecord): Int =
        session.sets.maxOfOrNull { it.reps } ?: 0
}
