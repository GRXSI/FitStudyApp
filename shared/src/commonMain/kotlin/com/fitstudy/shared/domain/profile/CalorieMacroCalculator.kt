package com.fitstudy.shared.domain.profile

import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

object CalorieMacroCalculator {
    private const val LOSE_ADJUSTMENT_KCAL = -350.0
    private const val MAINTAIN_ADJUSTMENT_KCAL = 0.0
    private const val GAIN_ADJUSTMENT_KCAL = 250.0

    private const val EXPECTED_LOSE_KG_PER_WEEK = -0.35
    private const val EXPECTED_MAINTAIN_KG_PER_WEEK = 0.0
    private const val EXPECTED_GAIN_KG_PER_WEEK = 0.25

    private const val TREND_KCAL_PER_KG_ERROR = 500.0
    private const val MAX_TREND_ADJUSTMENT_KCAL = 150.0

    const val ADULT_MAX_DEFICIT_KCAL = 500.0
    const val ADOLESCENT_MAX_DEFICIT_KCAL = 300.0

    const val ADULT_MALE_SAFETY_FLOOR_KCAL = 1500
    const val ADULT_FEMALE_SAFETY_FLOOR_KCAL = 1200
    const val ADOLESCENT_MALE_SAFETY_FLOOR_KCAL = 1800
    const val ADOLESCENT_FEMALE_SAFETY_FLOOR_KCAL = 1500
    const val ADULT_AGE_THRESHOLD = 18

    private const val PROTEIN_G_PER_KG = 1.8
    private const val FAT_G_PER_KG = 0.8
    private const val WATER_ML_PER_KG = 35.0
    private const val MIN_WATER_ML = 2000

    fun safetyFloorFor(sex: Sex, ageYears: Int): Int = when {
        ageYears < ADULT_AGE_THRESHOLD && sex == Sex.MALE -> ADOLESCENT_MALE_SAFETY_FLOOR_KCAL
        ageYears < ADULT_AGE_THRESHOLD && sex == Sex.FEMALE -> ADOLESCENT_FEMALE_SAFETY_FLOOR_KCAL
        sex == Sex.MALE -> ADULT_MALE_SAFETY_FLOOR_KCAL
        else -> ADULT_FEMALE_SAFETY_FLOOR_KCAL
    }

    fun maxDeficitFor(ageYears: Int): Double =
        if (ageYears < ADULT_AGE_THRESHOLD) ADOLESCENT_MAX_DEFICIT_KCAL else ADULT_MAX_DEFICIT_KCAL

    fun calculateTargets(
        profile: UserProfile,
        today: LocalDate,
        trendWeightDeltaKgPerWeek: Double? = null
    ): DailyNutritionTargets {
        require(profile.birthDate <= today) { "birthDate must not be in the future" }
        require(profile.heightCm > 0.0) { "heightCm must be positive" }
        require(profile.weightKg > 0.0) { "weightKg must be positive" }

        val ageYears = OnboardingValidator.calculateAgeYears(profile.birthDate, today)
        val safetyFloor = safetyFloorFor(profile.sex, ageYears)
        val maxDeficit = maxDeficitFor(ageYears)

        val sexOffset = if (profile.sex == Sex.MALE) 5.0 else -161.0
        val bmr = 10.0 * profile.weightKg + 6.25 * profile.heightCm - 5.0 * ageYears + sexOffset
        val tdee = bmr * profile.activityLevel.pal

        val (finalKcal, wasClamped) = if (profile.adaptiveKcalOverride != null) {
            val overrideVal = profile.adaptiveKcalOverride
            val clamped = overrideVal < safetyFloor
            maxOf(safetyFloor, overrideVal) to clamped
        } else {
            val baseAdjustment = when (profile.goal) {
                GoalType.LOSE -> LOSE_ADJUSTMENT_KCAL
                GoalType.MAINTAIN -> MAINTAIN_ADJUSTMENT_KCAL
                GoalType.GAIN -> GAIN_ADJUSTMENT_KCAL
            }

            val trendAdjustment = if (trendWeightDeltaKgPerWeek == null) {
                0.0
            } else {
                val expectedWeeklyDelta = when (profile.goal) {
                    GoalType.LOSE -> EXPECTED_LOSE_KG_PER_WEEK
                    GoalType.MAINTAIN -> EXPECTED_MAINTAIN_KG_PER_WEEK
                    GoalType.GAIN -> EXPECTED_GAIN_KG_PER_WEEK
                }
                ((expectedWeeklyDelta - trendWeightDeltaKgPerWeek) * TREND_KCAL_PER_KG_ERROR)
                    .coerceIn(-MAX_TREND_ADJUSTMENT_KCAL, MAX_TREND_ADJUSTMENT_KCAL)
            }

            val rawAdjustment = baseAdjustment + trendAdjustment
            val clampedDeficit = rawAdjustment < -maxDeficit
            val appliedAdjustment = rawAdjustment.coerceAtLeast(-maxDeficit)

            val rawTargetKcal = (tdee + appliedAdjustment).roundToInt()
            val clampedFloor = rawTargetKcal < safetyFloor
            maxOf(safetyFloor, rawTargetKcal) to (clampedDeficit || clampedFloor)
        }

        val proteinGrams = (profile.weightKg * PROTEIN_G_PER_KG).roundToInt()
        val fatGrams = (profile.weightKg * FAT_G_PER_KG).roundToInt()
        val proteinAndFatKcal = proteinGrams * 4 + fatGrams * 9
        val remainingKcal = maxOf(0, finalKcal - proteinAndFatKcal)
        val carbsGrams = (remainingKcal / 4.0).roundToInt()
        val waterMl = maxOf(MIN_WATER_ML, (profile.weightKg * WATER_ML_PER_KG).roundToInt())

        return DailyNutritionTargets(
            kcal = finalKcal,
            proteinGrams = proteinGrams,
            carbsGrams = carbsGrams,
            fatGrams = fatGrams,
            waterMl = waterMl,
            wasClampedForSafety = wasClamped
        )
    }
}
