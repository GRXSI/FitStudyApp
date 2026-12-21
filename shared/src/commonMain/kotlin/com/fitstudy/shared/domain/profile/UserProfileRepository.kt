package com.fitstudy.shared.domain.profile

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.UserProfileEntity
import kotlinx.datetime.LocalDate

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
        lockMode = lockMode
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
        lockMode = lockMode
    )

    private companion object {
        const val SINGLETON_PROFILE_ID = 1
    }
}
