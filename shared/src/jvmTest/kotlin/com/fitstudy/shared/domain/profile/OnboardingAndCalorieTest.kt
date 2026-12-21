package com.fitstudy.shared.domain.profile

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.buildFitStudyDatabase
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnboardingAndCalorieTest {

    private class FakeClock(private val fixedDate: LocalDate) : AppClock {
        override fun nowEpochMillis(): Long = 1_797_844_374_000L
        override fun today(): LocalDate = fixedDate
    }

    private val today = LocalDate(2026, 12, 21)

    @Test
    fun validateAge_rejectsOneDayBefore16thBirthdayAndAllowsExact16th() {
        val oneDayBefore16 = OnboardingValidator.validateAge(
            birthDate = LocalDate(2010, 12, 22),
            today = today
        )
        val rejected = assertIs<AgeCheckResult.RejectedUnderage>(oneDayBefore16)
        assertEquals(16, rejected.minAge)
        assertEquals("Diese App ist ab 16 Jahren freigegeben.", rejected.message)

        val exact16 = OnboardingValidator.validateAge(
            birthDate = LocalDate(2010, 12, 21),
            today = today
        )
        val allowed16 = assertIs<AgeCheckResult.Allowed>(exact16)
        assertEquals(16, allowed16.ageYears)

        val futureBirthDate = OnboardingValidator.validateAge(
            birthDate = LocalDate(2027, 1, 1),
            today = today
        )
        assertIs<AgeCheckResult.RejectedUnderage>(futureBirthDate)

        // Leap-day birthday safety checks
        assertIs<AgeCheckResult.RejectedUnderage>(
            OnboardingValidator.validateAge(
                birthDate = LocalDate(2008, 2, 29),
                today = LocalDate(2024, 2, 28)
            )
        )
        val leapExact16 = assertIs<AgeCheckResult.Allowed>(
            OnboardingValidator.validateAge(
                birthDate = LocalDate(2008, 2, 29),
                today = LocalDate(2024, 2, 29)
            )
        )
        assertEquals(16, leapExact16.ageYears)

        val leapNonLeapNextYear = assertIs<AgeCheckResult.Allowed>(
            OnboardingValidator.validateAge(
                birthDate = LocalDate(2008, 2, 29),
                today = LocalDate(2025, 2, 28)
            )
        )
        assertEquals(16, leapNonLeapNextYear.ageYears)
    }

    @Test
    fun saveProfile_rejectsUnderageUpdateInRepository() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val repo = UserProfileRepository(db = db, clock = FakeClock(today))

            val underageInitial = UserProfile(
                birthDate = LocalDate(2010, 12, 22),
                sex = Sex.FEMALE,
                heightCm = 165.0,
                weightKg = 58.0,
                activityLevel = ActivityLevel.MODERATE,
                goal = GoalType.MAINTAIN,
                weeklyTrainingTarget = 3,
                sleepTargetHours = 8.0
            )
            val initialReject = repo.saveProfile(underageInitial)
            val rejectedInitial = assertIs<AgeCheckResult.RejectedUnderage>(initialReject)
            assertEquals("Diese App ist ab 16 Jahren freigegeben.", rejectedInitial.message)
            assertNull(repo.loadProfile())

            val validProfile = UserProfile(
                birthDate = LocalDate(2004, 1, 1),
                sex = Sex.MALE,
                heightCm = 180.0,
                weightKg = 75.0,
                activityLevel = ActivityLevel.MODERATE,
                goal = GoalType.GAIN,
                weeklyTrainingTarget = 4,
                sleepTargetHours = 8.0,
                lockMode = "EXAM"
            )
            val validSave = assertIs<AgeCheckResult.Allowed>(repo.saveProfile(validProfile))
            assertEquals(22, validSave.ageYears)
            assertEquals(validProfile, repo.loadProfile())

            val underageUpdate = validProfile.copy(birthDate = LocalDate(2012, 5, 10))
            val updateReject = assertIs<AgeCheckResult.RejectedUnderage>(repo.saveProfile(underageUpdate))
            assertEquals("Diese App ist ab 16 Jahren freigegeben.", updateReject.message)
            assertEquals(validProfile, repo.loadProfile())
        } finally {
            db.close()
        }
    }

    @Test
    fun calculateTargets_clampsDeficitAtSafeMinimumFloor() {
        val lowTdeeFemale = UserProfile(
            birthDate = LocalDate(1990, 1, 1),
            sex = Sex.FEMALE,
            heightCm = 158.0,
            weightKg = 48.0,
            activityLevel = ActivityLevel.SEDENTARY,
            goal = GoalType.LOSE,
            weeklyTrainingTarget = 2,
            sleepTargetHours = 8.0
        )
        val femaleTargets = CalorieMacroCalculator.calculateTargets(lowTdeeFemale, today)
        assertTrue(femaleTargets.kcal >= 1200, "Female kcal must be >= 1200, was ${femaleTargets.kcal}")
        assertEquals(1200, femaleTargets.kcal)
        assertTrue(femaleTargets.wasClampedForSafety)
        assertTrue(femaleTargets.carbsGrams >= 0)

        val youngFemaleWithTrend = lowTdeeFemale.copy(birthDate = LocalDate(2005, 1, 1))
        val youngFemaleTargets = CalorieMacroCalculator.calculateTargets(
            profile = youngFemaleWithTrend,
            today = today,
            trendWeightDeltaKgPerWeek = 0.3
        )
        assertEquals(1200, youngFemaleTargets.kcal)
        assertTrue(youngFemaleTargets.wasClampedForSafety)

        val lowWeightMale = UserProfile(
            birthDate = LocalDate(2000, 1, 1),
            sex = Sex.MALE,
            heightCm = 160.0,
            weightKg = 45.0,
            activityLevel = ActivityLevel.SEDENTARY,
            goal = GoalType.LOSE,
            weeklyTrainingTarget = 2,
            sleepTargetHours = 8.0
        )
        val maleTargets = CalorieMacroCalculator.calculateTargets(lowWeightMale, today)
        assertTrue(maleTargets.kcal >= 1500, "Male kcal must be >= 1500, was ${maleTargets.kcal}")
        assertEquals(1500, maleTargets.kcal)
        assertTrue(maleTargets.wasClampedForSafety)
        assertTrue(maleTargets.carbsGrams >= 0)
    }

    @Test
    fun calculateTargets_appliesMifflinStJeorAndGoalAdjustment() {
        val maleGain = UserProfile(
            birthDate = LocalDate(2004, 1, 1),
            sex = Sex.MALE,
            heightCm = 180.0,
            weightKg = 75.0,
            activityLevel = ActivityLevel.MODERATE,
            goal = GoalType.GAIN,
            weeklyTrainingTarget = 4,
            sleepTargetHours = 8.0
        )
        val targets = CalorieMacroCalculator.calculateTargets(maleGain, today)
        assertTrue(targets.kcal in 3100..3400, "Expected kcal in 3100..3400, got ${targets.kcal}")
        assertEquals(3259, targets.kcal)
        assertTrue(targets.proteinGrams >= 120, "Expected protein >= 120g, got ${targets.proteinGrams}")
        assertEquals(135, targets.proteinGrams)
        assertEquals(60, targets.fatGrams)
        assertTrue(targets.carbsGrams > 0)
        assertTrue(targets.waterMl >= 2500, "Expected water >= 2500 ml, got ${targets.waterMl}")
        assertEquals(2625, targets.waterMl)
        assertFalse(targets.wasClampedForSafety)

        val maintainTargets = CalorieMacroCalculator.calculateTargets(
            maleGain.copy(goal = GoalType.MAINTAIN),
            today
        )
        assertEquals(3009, maintainTargets.kcal)
        assertFalse(maintainTargets.wasClampedForSafety)

        val loseTargets = CalorieMacroCalculator.calculateTargets(
            maleGain.copy(goal = GoalType.LOSE),
            today
        )
        assertEquals(2659, loseTargets.kcal)
        assertFalse(loseTargets.wasClampedForSafety)
    }

    @Test
    fun calculateTargets_adjustsForWeeklyWeightTrendWithinBounds() {
        val baseProfile = UserProfile(
            birthDate = LocalDate(2000, 1, 1),
            sex = Sex.MALE,
            heightCm = 180.0,
            weightKg = 85.0,
            activityLevel = ActivityLevel.MODERATE,
            goal = GoalType.LOSE,
            weeklyTrainingTarget = 4,
            sleepTargetHours = 8.0
        )

        val baseline = CalorieMacroCalculator.calculateTargets(baseProfile, today)
        val stalled = CalorieMacroCalculator.calculateTargets(
            profile = baseProfile,
            today = today,
            trendWeightDeltaKgPerWeek = 0.4
        )
        val losingTooFast = CalorieMacroCalculator.calculateTargets(
            profile = baseProfile,
            today = today,
            trendWeightDeltaKgPerWeek = -1.2
        )

        assertTrue(stalled.kcal < baseline.kcal, "Stalled weight loss should reduce kcal")
        assertTrue(baseline.kcal - stalled.kcal <= 150, "Deficit nudge must be <= 150 kcal")
        assertTrue(losingTooFast.kcal > baseline.kcal, "Too-fast loss should increase kcal")
        assertTrue(losingTooFast.kcal - baseline.kcal <= 150, "Surplus nudge must be <= 150 kcal")

        val gainProfile = baseProfile.copy(goal = GoalType.GAIN)
        val gainBaseline = CalorieMacroCalculator.calculateTargets(gainProfile, today)
        val gainTooSlow = CalorieMacroCalculator.calculateTargets(gainProfile, today, trendWeightDeltaKgPerWeek = -0.3)
        val gainTooFast = CalorieMacroCalculator.calculateTargets(gainProfile, today, trendWeightDeltaKgPerWeek = 1.0)

        assertTrue(gainTooSlow.kcal > gainBaseline.kcal)
        assertTrue(gainTooSlow.kcal - gainBaseline.kcal <= 150)
        assertTrue(gainTooFast.kcal < gainBaseline.kcal)
        assertTrue(gainBaseline.kcal - gainTooFast.kcal <= 150)

        val maintainProfile = baseProfile.copy(goal = GoalType.MAINTAIN)
        val maintainBaseline = CalorieMacroCalculator.calculateTargets(maintainProfile, today)
        val maintainGaining = CalorieMacroCalculator.calculateTargets(maintainProfile, today, trendWeightDeltaKgPerWeek = 0.5)
        val maintainLosing = CalorieMacroCalculator.calculateTargets(maintainProfile, today, trendWeightDeltaKgPerWeek = -0.5)

        assertTrue(maintainGaining.kcal < maintainBaseline.kcal)
        assertTrue(maintainBaseline.kcal - maintainGaining.kcal <= 150)
        assertTrue(maintainLosing.kcal > maintainBaseline.kcal)
        assertTrue(maintainLosing.kcal - maintainBaseline.kcal <= 150)
    }
}
