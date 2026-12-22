package com.fitstudy.shared.domain.analytics

import com.fitstudy.shared.domain.profile.CalorieMacroCalculator
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.OnboardingValidator
import com.fitstudy.shared.domain.profile.UserProfile
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

data class DailyWeightPoint(
    val date: LocalDate,
    val weightKg: Double
)

data class DailyCaloriePoint(
    val date: LocalDate,
    val kcal: Int
)

sealed interface AdaptiveTdeeEvaluation {
    data class InsufficientData(
        val loggedCalorieDays: Int,
        val requiredCalorieDays: Int,
        val weighInsCount: Int,
        val requiredWeighIns: Int,
        val messageDe: String
    ) : AdaptiveTdeeEvaluation

    data class Ready(
        val windowDays: Int,
        val avgDailyKcal: Int,
        val startSmoothedWeightKg: Double,
        val endSmoothedWeightKg: Double,
        val weeklyWeightDeltaKg: Double,
        val estimatedTdeeKcal: Int,
        val currentTargetKcal: Int,
        val recommendedTargetKcal: Int,
        val deltaKcal: Int,
        val wasClampedForSafety: Boolean,
        val explanationDe: String
    ) : AdaptiveTdeeEvaluation
}

/**
 * MacroFactor-inspired 100 % offline adaptive energy expenditure (TDEE) & weekly target engine.
 * Compares smoothed body-weight trend against average logged calorie intake over 14–21 days
 * and recommends safe weekly adjustments strictly respecting age-tiered safety floors (16–17 vs 18+).
 */
object AdaptiveTdeeEngine {

    const val MIN_CALORIE_DAYS = 7
    const val MIN_WEIGH_INS = 3
    private const val MIN_SPAN_DAYS = 5
    private const val KCAL_PER_KG_BODY_WEIGHT = 7700.0
    private const val MAX_WEEKLY_STEP_KCAL = 200

    fun evaluate(
        profile: UserProfile,
        today: LocalDate,
        weighIns: List<DailyWeightPoint>,
        dailyCalories: List<DailyCaloriePoint>
    ): AdaptiveTdeeEvaluation {
        val validCals = dailyCalories.filter { it.kcal > 0 }.sortedBy { it.date }
        val validWeights = weighIns.filter { it.weightKg.isFinite() && it.weightKg > 25.0 }.sortedBy { it.date }

        val spanDays = if (validWeights.size >= 2) {
            (validWeights.last().date.toEpochDays() - validWeights.first().date.toEpochDays())
        } else {
            0
        }

        if (validCals.size < MIN_CALORIE_DAYS || validWeights.size < MIN_WEIGH_INS || spanDays < MIN_SPAN_DAYS) {
            val missingCal = (MIN_CALORIE_DAYS - validCals.size).coerceAtLeast(0)
            val missingW = (MIN_WEIGH_INS - validWeights.size).coerceAtLeast(0)
            val msg = buildString {
                append("Für deinen adaptiven TDEE-Coach fehlen noch Daten: ")
                val parts = mutableListOf<String>()
                if (missingCal > 0) parts.add("$missingCal Ernährungstag(e)")
                if (missingW > 0) parts.add("$missingW Gewichtsmessung(en)")
                if (parts.isEmpty()) parts.add("mindestens $MIN_SPAN_DAYS Tage Zeitspanne zwischen Messungen")
                append(parts.joinToString(" und "))
                append(".")
            }
            return AdaptiveTdeeEvaluation.InsufficientData(
                loggedCalorieDays = validCals.size,
                requiredCalorieDays = MIN_CALORIE_DAYS,
                weighInsCount = validWeights.size,
                requiredWeighIns = MIN_WEIGH_INS,
                messageDe = msg
            )
        }

        val avgDailyKcal = validCals.map { it.kcal }.average().roundToInt()
        val half = (validWeights.size / 2).coerceAtLeast(1)
        val firstHalf = validWeights.take(half)
        val lastHalf = validWeights.takeLast(half)
        val startSmoothed = firstHalf.map { it.weightKg }.average()
        val endSmoothed = lastHalf.map { it.weightKg }.average()
        val startMidDay = firstHalf.map { it.date.toEpochDays().toDouble() }.average()
        val endMidDay = lastHalf.map { it.date.toEpochDays().toDouble() }.average()
        val centroidSpanDays = (endMidDay - startMidDay).coerceAtLeast(1.0)
        val rawDeltaKg = endSmoothed - startSmoothed
        val weeklyDeltaKg = rawDeltaKg / (centroidSpanDays / 7.0)

        // Energy balance: Intake - TDEE = (weeklyDeltaKg * 7700) / 7  =>  TDEE = Intake - dailySurplus
        val dailyEnergyBalance = (weeklyDeltaKg * KCAL_PER_KG_BODY_WEIGHT) / 7.0
        val estimatedTdee = (avgDailyKcal - dailyEnergyBalance).roundToInt().coerceIn(1200, 5200)

        val ageYears = OnboardingValidator.calculateAgeYears(profile.birthDate, today)
        val safetyFloor = CalorieMacroCalculator.safetyFloorFor(profile.sex, ageYears)
        val maxDeficit = CalorieMacroCalculator.maxDeficitFor(ageYears).roundToInt()
        val currentTarget = CalorieMacroCalculator.calculateTargets(profile, today).kcal

        val desiredOffset = when (profile.goal) {
            GoalType.LOSE -> -minOf(350, maxDeficit)
            GoalType.MAINTAIN -> 0
            GoalType.GAIN -> 250
        }
        val idealTarget = estimatedTdee + desiredOffset
        val rawStep = (idealTarget - currentTarget).coerceIn(-MAX_WEEKLY_STEP_KCAL, MAX_WEEKLY_STEP_KCAL)
        // Round step to clean 25 kcal increments
        val roundedStep = ((rawStep / 25.0).roundToInt()) * 25
        val steppedTarget = currentTarget + roundedStep

        val maxDeficitFloor = estimatedTdee - maxDeficit
        val effectiveFloor = if (profile.goal == GoalType.LOSE) {
            maxOf(safetyFloor, maxDeficitFloor)
        } else {
            safetyFloor
        }
        val clampedForSafety = steppedTarget < effectiveFloor
        val recommended = maxOf(effectiveFloor, steppedTarget)
        val finalDelta = recommended - currentTarget

        val explanation = when {
            abs(finalDelta) < 25 ->
                "Dein geschätzter Verbrauch liegt bei ~$estimatedTdee kcal/Tag – dein aktuelles Ziel ($currentTarget kcal) passt perfekt."
            finalDelta > 0 ->
                "Dein realer Verbrauch (~$estimatedTdee kcal/Tag) liegt über der Formel. Empfehlung: +$finalDelta kcal auf $recommended kcal/Tag."
            else ->
                "Bei einem Trend von ${formatDeltaDe(weeklyDeltaKg)} kg/Woche empfiehlt der Coach $finalDelta kcal auf $recommended kcal/Tag."
        }

        return AdaptiveTdeeEvaluation.Ready(
            windowDays = spanDays,
            avgDailyKcal = avgDailyKcal,
            startSmoothedWeightKg = startSmoothed,
            endSmoothedWeightKg = endSmoothed,
            weeklyWeightDeltaKg = weeklyDeltaKg,
            estimatedTdeeKcal = estimatedTdee,
            currentTargetKcal = currentTarget,
            recommendedTargetKcal = recommended,
            deltaKcal = finalDelta,
            wasClampedForSafety = clampedForSafety,
            explanationDe = explanation
        )
    }

    private fun formatDeltaDe(v: Double): String {
        val tenths = (v * 10.0).roundToInt()
        val sign = if (tenths >= 0) "+" else "-"
        val absT = abs(tenths)
        return "$sign${absT / 10},${absT % 10}"
    }
}
