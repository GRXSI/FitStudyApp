package com.fitstudy.shared.domain.training

enum class RecoveryLevel {
    READY,
    MODERATE,
    REST_OR_LIGHT
}

data class RecoveryHint(
    val level: RecoveryLevel,
    val message: String
)

/**
 * Evaluates subjective soreness, stress, energy (1..5), and optional sleep debt
 * to recommend training readiness in German.
 */
object RecoveryAdvisor {

    private const val MIN_RATING = 1
    private const val MAX_RATING = 5
    private const val HIGH_SLEEP_DEBT_HOURS = 1.5

    fun evaluate(
        soreness: Int,
        stress: Int,
        energy: Int,
        sleepDebtHours: Double? = null
    ): RecoveryHint {
        require(soreness in MIN_RATING..MAX_RATING) {
            "soreness must be in $MIN_RATING..$MAX_RATING, got $soreness"
        }
        require(stress in MIN_RATING..MAX_RATING) {
            "stress must be in $MIN_RATING..$MAX_RATING, got $stress"
        }
        require(energy in MIN_RATING..MAX_RATING) {
            "energy must be in $MIN_RATING..$MAX_RATING, got $energy"
        }
        if (sleepDebtHours != null) {
            require(sleepDebtHours >= 0.0 && sleepDebtHours.isFinite()) {
                "sleepDebtHours must be finite and >= 0.0, got $sleepDebtHours"
            }
        }

        // Higher score means higher fatigue/strain (range 3..15).
        val strainScore = soreness + stress + (MAX_RATING + 1 - energy)
        val hasSignificantSleepDebt = sleepDebtHours != null && sleepDebtHours >= HIGH_SLEEP_DEBT_HOURS

        val level = when {
            strainScore >= 11 -> RecoveryLevel.REST_OR_LIGHT
            soreness >= 4 && stress >= 4 -> RecoveryLevel.REST_OR_LIGHT
            hasSignificantSleepDebt && strainScore >= 8 -> RecoveryLevel.REST_OR_LIGHT
            energy == 1 && (soreness >= 4 || stress >= 4 || hasSignificantSleepDebt) ->
                RecoveryLevel.REST_OR_LIGHT

            strainScore >= 7 || soreness >= 4 || stress >= 4 || energy <= 2 || hasSignificantSleepDebt ->
                RecoveryLevel.MODERATE

            else -> RecoveryLevel.READY
        }

        val message = when (level) {
            RecoveryLevel.READY ->
                "Du bist gut erholt – volle Belastung und planmäßige Progression sind heute möglich."
            RecoveryLevel.MODERATE ->
                "Mittlere Erholung – reduziere bei Bedarf Volumen oder Intensität (RPE 7–8) und achte auf saubere Technik."
            RecoveryLevel.REST_OR_LIGHT ->
                "Hohe Belastung bzw. Schlafdefizit erkannt – wähle heute lockere Bewegung (Mobility/Spaziergang) oder einen Ruhetag/Deload."
        }

        return RecoveryHint(level = level, message = message)
    }
}
