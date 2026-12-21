package com.fitstudy.shared.domain.body

import com.fitstudy.shared.domain.profile.Sex
import kotlin.math.log10

sealed interface BodyFatResult {
    data class Valid(val percent: Double) : BodyFatResult
    data class InvalidMeasurement(val reason: String) : BodyFatResult
}

object NavyBodyFatCalculator {

    private const val MIN_VALID_BODY_FAT = 2.0
    private const val MAX_VALID_BODY_FAT = 65.0

    fun calculate(
        sex: Sex,
        heightCm: Double,
        neckCm: Double,
        waistCm: Double,
        hipCm: Double? = null
    ): BodyFatResult {
        if (!heightCm.isFinite() || heightCm <= 0.0) {
            return BodyFatResult.InvalidMeasurement("Körpergröße muss größer als 0 cm sein.")
        }
        if (!neckCm.isFinite() || neckCm <= 0.0) {
            return BodyFatResult.InvalidMeasurement("Halsumfang muss größer als 0 cm sein.")
        }
        if (!waistCm.isFinite() || waistCm <= 0.0) {
            return BodyFatResult.InvalidMeasurement("Taillenumfang muss größer als 0 cm sein.")
        }
        if (hipCm != null && (!hipCm.isFinite() || hipCm <= 0.0)) {
            return BodyFatResult.InvalidMeasurement("Hüftumfang muss größer als 0 cm sein.")
        }

        val percent = when (sex) {
            Sex.MALE -> calculateMale(heightCm = heightCm, neckCm = neckCm, waistCm = waistCm)
            Sex.FEMALE -> {
                if (hipCm == null) {
                    return BodyFatResult.InvalidMeasurement("Für die Berechnung bei Frauen ist ein Hüftumfang erforderlich.")
                }
                calculateFemale(heightCm = heightCm, neckCm = neckCm, waistCm = waistCm, hipCm = hipCm)
            }
        } ?: return BodyFatResult.InvalidMeasurement("Die Messwerte ergeben keinen gültigen Körperfettanteil.")

        if (!percent.isFinite() || percent < MIN_VALID_BODY_FAT || percent > MAX_VALID_BODY_FAT) {
            return BodyFatResult.InvalidMeasurement(
                "Berechneter Körperfettanteil liegt außerhalb des gültigen Bereichs (2–65 %)."
            )
        }

        return BodyFatResult.Valid(percent)
    }

    private fun calculateMale(heightCm: Double, neckCm: Double, waistCm: Double): Double? {
        val diff = waistCm - neckCm
        if (diff <= 0.0) return null
        val denominator = 1.0324 - 0.19077 * log10(diff) + 0.15456 * log10(heightCm)
        if (!denominator.isFinite() || denominator <= 0.0) return null
        return 495.0 / denominator - 450.0
    }

    private fun calculateFemale(heightCm: Double, neckCm: Double, waistCm: Double, hipCm: Double): Double? {
        val girthDiff = waistCm + hipCm - neckCm
        if (girthDiff <= 0.0) return null
        val denominator = 1.29579 - 0.35004 * log10(girthDiff) + 0.22100 * log10(heightCm)
        if (!denominator.isFinite() || denominator <= 0.0) return null
        return 495.0 / denominator - 450.0
    }
}
