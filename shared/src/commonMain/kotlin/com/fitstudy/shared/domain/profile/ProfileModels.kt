package com.fitstudy.shared.domain.profile

import kotlinx.datetime.LocalDate

enum class Sex {
    MALE,
    FEMALE
}

enum class GoalType {
    LOSE,
    MAINTAIN,
    GAIN
}

enum class ActivityLevel(val pal: Double) {
    SEDENTARY(1.35),
    LIGHT(1.5),
    MODERATE(1.7),
    ACTIVE(1.9)
}

data class UserProfile(
    val birthDate: LocalDate,
    val sex: Sex,
    val heightCm: Double,
    val weightKg: Double,
    val activityLevel: ActivityLevel,
    val goal: GoalType,
    val weeklyTrainingTarget: Int,
    val sleepTargetHours: Double,
    val lockMode: String = "OFF",
    val adaptiveKcalOverride: Int? = null,
    val activeProgramId: String? = null,
    val activeProgramNextDayIndex: Int = 0
)

sealed interface AgeCheckResult {
    data class Allowed(val ageYears: Int) : AgeCheckResult
    data class RejectedUnderage(
        val minAge: Int = 16,
        val message: String = "Diese App ist ab 16 Jahren freigegeben."
    ) : AgeCheckResult
}

data class DailyNutritionTargets(
    val kcal: Int,
    val proteinGrams: Int,
    val carbsGrams: Int,
    val fatGrams: Int,
    val waterMl: Int,
    val wasClampedForSafety: Boolean
)
