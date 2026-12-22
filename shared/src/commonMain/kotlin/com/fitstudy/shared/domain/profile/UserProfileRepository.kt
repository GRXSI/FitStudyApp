package com.fitstudy.shared.domain.profile

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.UserProfileEntity
import kotlinx.datetime.LocalDate
import kotlin.math.abs

class UserProfileRepository(
    private val db: FitStudyDatabase,
    private val clock: AppClock
) {
    suspend fun saveProfile(profile: UserProfile): AgeCheckResult {
        val ageCheck = OnboardingValidator.validateAge(profile.birthDate, clock.today())
        if (ageCheck is AgeCheckResult.RejectedUnderage) {
            return ageCheck
        }
        db.userProfileDao().upsert(profile.toEntity())
        return ageCheck
    }

    /**
     * Updates an edited user profile while enforcing the 16+ gate and automatically resetting
     * any accepted [UserProfile.adaptiveKcalOverride] if goal, activity level, or body weight
     * changed materially (> 2 kg).
     */
    suspend fun updateProfileFromEditor(edited: UserProfile): Pair<AgeCheckResult, Boolean> {
        val ageCheck = OnboardingValidator.validateAge(edited.birthDate, clock.today())
        if (ageCheck is AgeCheckResult.RejectedUnderage) {
            return ageCheck to false
        }
        val previous = loadProfile()
        val shouldResetOverride = previous != null && previous.adaptiveKcalOverride != null && (
            previous.goal != edited.goal ||
                previous.activityLevel != edited.activityLevel ||
                abs(previous.weightKg - edited.weightKg) > OVERRIDE_RESET_WEIGHT_DELTA_KG
            )
        val effective = if (shouldResetOverride) {
            edited.copy(adaptiveKcalOverride = null)
        } else {
            edited
        }
        db.userProfileDao().upsert(effective.toEntity())
        return ageCheck to shouldResetOverride
    }

    suspend fun loadProfile(): UserProfile? =
        db.userProfileDao().getProfile()?.toDomain()

    private fun UserProfile.toEntity(): UserProfileEntity = UserProfileEntity(
        id = SINGLETON_PROFILE_ID,
        birthDateIso = birthDate.toString(),
        sex = sex.name,
        heightCm = heightCm,
        weightKg = weightKg,
        activityLevel = activityLevel.name,
        goal = goal.name,
        weeklyTrainingTarget = weeklyTrainingTarget,
        sleepTargetHours = sleepTargetHours,
        lockMode = lockMode,
        adaptiveKcalOverride = adaptiveKcalOverride,
        activeProgramId = activeProgramId,
        activeProgramNextDayIndex = activeProgramNextDayIndex
    )

    private fun UserProfileEntity.toDomain(): UserProfile = UserProfile(
        birthDate = LocalDate.parse(birthDateIso),
        sex = Sex.valueOf(sex),
        heightCm = heightCm,
        weightKg = weightKg,
        activityLevel = ActivityLevel.valueOf(activityLevel),
        goal = GoalType.valueOf(goal),
        weeklyTrainingTarget = weeklyTrainingTarget,
        sleepTargetHours = sleepTargetHours,
        lockMode = lockMode,
        adaptiveKcalOverride = adaptiveKcalOverride,
        activeProgramId = activeProgramId,
        activeProgramNextDayIndex = activeProgramNextDayIndex
    )

    private companion object {
        const val SINGLETON_PROFILE_ID = 1
        const val OVERRIDE_RESET_WEIGHT_DELTA_KG = 2.0
    }
}
