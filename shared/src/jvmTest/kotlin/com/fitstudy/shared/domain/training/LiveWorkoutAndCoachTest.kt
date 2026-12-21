package com.fitstudy.shared.domain.training

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.RecoveryCheckEntity
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.body.SleepDebtSummary
import com.fitstudy.shared.domain.dashboard.CoachPriority
import com.fitstudy.shared.domain.dashboard.CoachQuickAction
import com.fitstudy.shared.domain.dashboard.DashboardSummaryUseCase
import com.fitstudy.shared.domain.dashboard.StreakStatus
import com.fitstudy.shared.domain.dashboard.StudyFitnessCoachEngine
import com.fitstudy.shared.domain.nutrition.NutritionRepository
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.DailyNutritionTargets
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.study.ExamCountdownStatus
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveWorkoutAndCoachTest {

    private class MutableClock(
        var nowMillis: Long,
        var currentDate: LocalDate
    ) : AppClock {
        override fun nowEpochMillis(): Long = nowMillis
        override fun today(): LocalDate = currentDate
    }

    private fun createInMemoryDb(): FitStudyDatabase =
        buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())

    @Test
    fun activeWorkoutEngine_excludesPausedIntervalsAndEstimatesMetKcal() {
        val t0 = 1_700_000_000_000L
        val started = ActiveWorkoutEngine.start(WorkoutType.STRENGTH, "Push Day", t0)
        // 15 minutes active
        val t1 = t0 + 15 * 60_000L
        val paused = ActiveWorkoutEngine.pause(started, t1)
        assertEquals(900L, ActiveWorkoutEngine.elapsedActiveSeconds(paused, t1))

        // 10 minutes paused — elapsed must stay frozen at 900s!
        val t2 = t1 + 10 * 60_000L
        assertEquals(900L, ActiveWorkoutEngine.elapsedActiveSeconds(paused, t2))
        val resumed = ActiveWorkoutEngine.resume(paused, t2)

        // Another 15 minutes active -> 30 minutes total (1800s), NOT 40 min
        val t3 = t2 + 15 * 60_000L
        assertEquals(1800L, ActiveWorkoutEngine.elapsedActiveSeconds(resumed, t3))

        // 5.0 MET * 75 kg * 0.5 h = 187.5 -> 188 kcal
        val burned = ActiveWorkoutEngine.liveBurnedKcal(resumed, weightKg = 75.0, completedSetsCount = 0, nowEpochMillis = t3)
        assertEquals(188, burned)
    }

    @Test
    fun workoutRepository_persistsLiveSessionFinishBurnedKcalAndExposesNetOnDashboard() = runTest {
        val db = createInMemoryDb()
        try {
            val clock = MutableClock(1_700_000_000_000L, LocalDate(2026, 12, 21))
            val profileRepo = UserProfileRepository(db, clock)
            profileRepo.saveProfile(
                UserProfile(
                    birthDate = LocalDate(2004, 5, 10),
                    sex = Sex.MALE,
                    heightCm = 180.0,
                    weightKg = 75.0,
                    activityLevel = ActivityLevel.MODERATE,
                    goal = GoalType.MAINTAIN,
                    weeklyTrainingTarget = 4,
                    sleepTargetHours = 8.0
                )
            )
            val workoutRepo = WorkoutRepository(db, clock)
            val nutritionRepo = NutritionRepository(db, clock)
            val foodId = db.foodDao().insert(
                com.fitstudy.shared.db.FoodItemEntity(
                    name = "Haferflocken",
                    kcalPer100g = 370,
                    proteinPer100g = 13.5,
                    carbsPer100g = 58.7,
                    fatPer100g = 7.0,
                    sourceAttribution = "Test"
                )
            )
            nutritionRepo.logMeal(
                date = clock.today(),
                mealSlot = "FRÜHSTÜCK",
                foodItem = db.foodDao().getById(foodId)!!,
                amount = 200.0,
                unit = com.fitstudy.shared.core.CanonicalUnit.GRAM
            ) // 740 kcal eaten

            workoutRepo.startLiveWorkout(WorkoutType.STRENGTH, "Ganzkörper")
            assertNotNull(workoutRepo.loadActiveWorkout())

            // Simulate 30 minutes active
            clock.nowMillis += 30 * 60_000L
            val sessionId = workoutRepo.finishLiveWorkout(
                sets = emptyList(),
                distanceKm = null,
                notes = "Starkes Training",
                weightKg = 75.0
            )
            assertTrue(sessionId > 0L)
            assertNull(workoutRepo.loadActiveWorkout())

            val saved = workoutRepo.sessionsForDate(clock.today()).single()
            assertEquals(30, saved.durationMinutes)
            assertEquals(188, saved.burnedKcal)

            val dashboard = DashboardSummaryUseCase(db, clock).loadToday(clock.today())
            assertEquals(188, dashboard.burnedKcalToday)
            assertEquals(740 - 188, dashboard.netKcalToday)
            assertEquals(7, dashboard.dailyBarsLast7Days.size)
            assertNotNull(dashboard.coachAdvice)
        } finally {
            db.close()
        }
    }

    @Test
    fun studyFitnessCoachEngine_selectsCorrectPriorityForStudentContext() {
        val okSleep = SleepDebtSummary(8.0, 0.0, false, "Gut geschlafen")
        val lowSleep = SleepDebtSummary(6.0, 2.0, true, "Mehr schlafen")
        val streak = StreakStatus(currentWeeksStreak = 2, completedDaysThisWeek = 2, weeklyTargetDays = 4, restDaysRemainingThisWeek = 2)
        val targets = DailyNutritionTargets(kcal = 2400, proteinGrams = 140, carbsGrams = 280, fatGrams = 70, waterMl = 2600, wasClampedForSafety = false)

        val examAdvice = StudyFitnessCoachEngine.advise(
            nextExam = ExamCountdownStatus(1, "Algorithmen", LocalDate(2026, 12, 25), daysRemaining = 4, loggedHours = 5.0, targetHours = 20.0, progressFraction = 0.25),
            sleepSummary = okSleep,
            latestRecovery = null,
            consumedKcal = 1500,
            consumedProteinG = 100.0,
            targets = targets,
            burnedKcalToday = 0,
            workoutStreak = streak
        )
        assertEquals(CoachPriority.EXAM_FOCUS, examAdvice.priority)
        assertEquals(CoachQuickAction.START_POMODORO, examAdvice.quickAction)

        val recoveryAdvice = StudyFitnessCoachEngine.advise(
            nextExam = null,
            sleepSummary = lowSleep,
            latestRecovery = RecoveryCheckEntity(dateIso = "2026-12-21", soreness = 4, energy = 2, stress = 5, sleepQuality = 2, createdAtEpochMillis = 1L),
            consumedKcal = 1500,
            consumedProteinG = 100.0,
            targets = targets,
            burnedKcalToday = 0,
            workoutStreak = streak
        )
        assertEquals(CoachPriority.RECOVERY, recoveryAdvice.priority)

        val proteinAdvice = StudyFitnessCoachEngine.advise(
            nextExam = null,
            sleepSummary = okSleep,
            latestRecovery = null,
            consumedKcal = 1700,
            consumedProteinG = 45.0,
            targets = targets,
            burnedKcalToday = 250,
            workoutStreak = streak
        )
        assertEquals(CoachPriority.PROTEIN_BOOST, proteinAdvice.priority)
        assertEquals(CoachQuickAction.LOG_PROTEIN_MEAL, proteinAdvice.quickAction)

        val prReadyAdvice = StudyFitnessCoachEngine.advise(
            nextExam = null,
            sleepSummary = okSleep,
            latestRecovery = RecoveryCheckEntity(dateIso = "2026-12-21", soreness = 1, energy = 5, stress = 1, sleepQuality = 5, createdAtEpochMillis = 1L),
            consumedKcal = 1600,
            consumedProteinG = 110.0,
            targets = targets,
            burnedKcalToday = 0,
            workoutStreak = streak
        )
        assertEquals(CoachPriority.PR_READY, prReadyAdvice.priority)
        assertEquals(CoachQuickAction.START_WORKOUT, prReadyAdvice.quickAction)
    }

    @Test
    fun dashboardSummary_usesLatestRecoveryCheckOfTheDayForSmartCoach() = runTest {
        val db = createInMemoryDb()
        try {
            val clock = MutableClock(1_700_000_000_000L, LocalDate(2026, 12, 21))
            val workoutRepo = WorkoutRepository(db, clock)
            val sleepRepo = com.fitstudy.shared.domain.body.BodyAndSleepRepository(db, clock)
            sleepRepo.setNightSleep(clock.today(), 480) // 8h sleep -> no sleep debt

            // Morning recovery check: stressed & tired
            workoutRepo.saveRecoveryCheck(clock.today(), soreness = 5, stress = 5, energy = 1)
            // Afternoon updated check: refreshed & energized
            clock.nowMillis += 4 * 3_600_000L
            workoutRepo.saveRecoveryCheck(clock.today(), soreness = 1, stress = 1, energy = 5)

            val summary = DashboardSummaryUseCase(db, clock).loadToday(clock.today())
            val advice = assertNotNull(summary.coachAdvice)
            assertEquals(CoachPriority.PR_READY, advice.priority)
        } finally {
            db.close()
        }
    }
}
