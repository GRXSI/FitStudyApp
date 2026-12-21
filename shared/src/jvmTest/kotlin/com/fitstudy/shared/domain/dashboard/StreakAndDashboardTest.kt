package com.fitstudy.shared.domain.dashboard

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.body.BodyAndSleepRepository
import com.fitstudy.shared.domain.nutrition.NutritionRepository
import com.fitstudy.shared.domain.nutrition.WaterTracker
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.CalorieMacroCalculator
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.study.StudyRepository
import com.fitstudy.shared.domain.training.WorkoutRepository
import com.fitstudy.shared.domain.training.WorkoutType
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StreakAndDashboardTest {

    private class FakeAppClock(
        var nowMillis: Long = 1_797_844_374_000L,
        var currentDate: LocalDate = LocalDate(2026, 12, 21)
    ) : AppClock {
        override fun nowEpochMillis(): Long = nowMillis
        override fun today(): LocalDate = currentDate
    }

    @Test
    fun streakEngine_allowsPlannedRestDaysWithoutBreakingWeeklyStreak() {
        val pastWeekCompleted = setOf(
            LocalDate(2026, 12, 7),  // Mon
            LocalDate(2026, 12, 8),  // Tue
            LocalDate(2026, 12, 10), // Thu
            LocalDate(2026, 12, 12)  // Sat (4/4 met with 3 planned rest days)
        )
        val currentWeekInProgress = setOf(
            LocalDate(2026, 12, 14), // Mon
            LocalDate(2026, 12, 16)  // Wed (Tue Dec 15 was a planned rest day)
        )
        val futureDate = setOf(
            LocalDate(2026, 12, 18)  // Fri (strictly in future relative to Dec 16 -> must be ignored)
        )

        val midWeekStatus = StreakEngine.evaluateWeeklyStreak(
            activityDates = pastWeekCompleted + currentWeekInProgress + futureDate,
            weeklyTargetDays = 4,
            today = LocalDate(2026, 12, 16) // Wednesday
        )

        assertEquals(1, midWeekStatus.currentWeeksStreak)
        assertEquals(2, midWeekStatus.completedDaysThisWeek)
        assertEquals(4, midWeekStatus.weeklyTargetDays)
        assertEquals(2, midWeekStatus.restDaysRemainingThisWeek)
        assertEquals(3, midWeekStatus.weeklyRestBudget)

        // Completing 4/4 in current week increments currentWeeksStreak to 2
        val currentWeekCompleted = currentWeekInProgress + setOf(
            LocalDate(2026, 12, 17), // Thu
            LocalDate(2026, 12, 19)  // Sat
        )
        val completedWeekStatus = StreakEngine.evaluateWeeklyStreak(
            activityDates = pastWeekCompleted + currentWeekCompleted,
            weeklyTargetDays = 4,
            today = LocalDate(2026, 12, 19) // Saturday: 1 day left (Sun), 0 more needed -> 1 rest day left
        )

        assertEquals(2, completedWeekStatus.currentWeeksStreak)
        assertEquals(4, completedWeekStatus.completedDaysThisWeek)
        assertEquals(4, completedWeekStatus.weeklyTargetDays)
        assertEquals(1, completedWeekStatus.restDaysRemainingThisWeek)
        assertEquals(3, completedWeekStatus.weeklyRestBudget)

        assertFailsWith<IllegalArgumentException> {
            StreakEngine.evaluateWeeklyStreak(emptySet(), weeklyTargetDays = 0, today = LocalDate(2026, 12, 16))
        }
        assertFailsWith<IllegalArgumentException> {
            StreakEngine.evaluateWeeklyStreak(emptySet(), weeklyTargetDays = 8, today = LocalDate(2026, 12, 16))
        }
    }

    @Test
    fun streakEngine_resetsWhenPreviousWeekMissedTargetOrCurrentWeekBecomesImpossible() {
        val missedPastWeek = setOf(
            LocalDate(2026, 12, 7),
            LocalDate(2026, 12, 9) // Only 2/4 in previous week
        )
        val activeThisWeek = setOf(
            LocalDate(2026, 12, 14),
            LocalDate(2026, 12, 16)
        )

        val missedPrevStatus = StreakEngine.evaluateWeeklyStreak(
            activityDates = missedPastWeek + activeThisWeek,
            weeklyTargetDays = 4,
            today = LocalDate(2026, 12, 16)
        )
        assertEquals(0, missedPrevStatus.currentWeeksStreak)
        assertEquals(2, missedPrevStatus.completedDaysThisWeek)
        assertEquals(2, missedPrevStatus.restDaysRemainingThisWeek)

        val completedPastWeeks = setOf(
            // Week of Nov 30 - Dec 6: 4/4
            LocalDate(2026, 11, 30),
            LocalDate(2026, 12, 2),
            LocalDate(2026, 12, 4),
            LocalDate(2026, 12, 5),
            // Week of Dec 7 - Dec 13: 4/4
            LocalDate(2026, 12, 7),
            LocalDate(2026, 12, 9),
            LocalDate(2026, 12, 11),
            LocalDate(2026, 12, 13)
        )
        // Sunday Dec 20 with only 2/4 done -> impossible to finish -> streak resets to 0
        val impossibleSundayStatus = StreakEngine.evaluateWeeklyStreak(
            activityDates = completedPastWeeks + activeThisWeek,
            weeklyTargetDays = 4,
            today = LocalDate(2026, 12, 20)
        )
        assertEquals(0, impossibleSundayStatus.currentWeeksStreak)
        assertEquals(2, impossibleSundayStatus.completedDaysThisWeek)
        assertEquals(0, impossibleSundayStatus.restDaysRemainingThisWeek)
    }

    @Test
    fun dashboardSummaryUseCase_aggregatesNutritionWaterWorkoutSleepExamAndPeriodOverview() = runTest {
        val today = LocalDate(2026, 12, 16) // Wednesday
        val clock = FakeAppClock(currentDate = today)
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())

        try {
            val profileRepo = UserProfileRepository(db, clock)
            val nutritionRepo = NutritionRepository(db, clock)
            val waterTracker = WaterTracker(db, clock)
            val workoutRepo = WorkoutRepository(db, clock)
            val bodySleepRepo = BodyAndSleepRepository(db, clock)
            val studyRepo = StudyRepository(db, clock)

            val useCase = DashboardSummaryUseCase(
                db = db,
                clock = clock,
                userProfileRepository = profileRepo,
                nutritionRepository = nutritionRepo,
                waterTracker = waterTracker,
                workoutRepository = workoutRepo,
                bodyAndSleepRepository = bodySleepRepo,
                studyRepository = studyRepo
            )

            // Empty DB state first
            val emptySummary = useCase.loadToday(today)
            assertNull(emptySummary.targets)
            assertEquals(0, emptySummary.consumedMacros.kcal)
            assertEquals(0, emptySummary.waterMl)
            assertEquals(0, emptySummary.workoutsTodayCount)
            assertEquals(0, emptySummary.studyMinutesToday)
            assertNull(emptySummary.nextExam)
            assertEquals(0, emptySummary.workoutStreak.currentWeeksStreak)
            assertEquals(0, emptySummary.studyStreak.currentWeeksStreak)

            val emptyOverview = useCase.loadPeriodOverview(
                startDate = LocalDate(2026, 12, 10),
                endDate = today
            )
            assertEquals(0, emptyOverview.totalWorkouts)
            assertEquals(0, emptyOverview.totalStudyMinutes)
            assertEquals(0, emptyOverview.avgDailyKcal)
            assertEquals(0, emptyOverview.avgDailyWaterMl)
            assertEquals(0.0, emptyOverview.avgSleepHours, 1e-6)

            // 1. Profile
            val profile = UserProfile(
                birthDate = LocalDate(2002, 5, 10),
                sex = Sex.MALE,
                heightCm = 180.0,
                weightKg = 75.0,
                activityLevel = ActivityLevel.MODERATE,
                goal = GoalType.MAINTAIN,
                weeklyTrainingTarget = 4,
                sleepTargetHours = 8.0
            )
            profileRepo.saveProfile(profile)
            val expectedTargets = CalorieMacroCalculator.calculateTargets(profile, today)

            // 2. Foods & Meals (7-day window: Dec 10..Dec 16)
            val oatsId = db.foodDao().insert(
                FoodItemEntity(
                    name = "Haferflocken",
                    kcalPer100g = 370,
                    proteinPer100g = 13.5,
                    carbsPer100g = 58.7,
                    fatPer100g = 7.0,
                    sourceAttribution = "Bundeseinheitlich"
                )
            )
            val oats = assertNotNull(db.foodDao().getById(oatsId))
            // Today: 200g -> 740 kcal
            nutritionRepo.logMeal(today, "FRÜHSTÜCK", oats, 200.0, CanonicalUnit.GRAM)
            // Dec 12: 100g -> 370 kcal; Dec 14: 300g -> 1110 kcal (total 7d = 2220 -> avg? wait 2220/7 = 317.14 -> 317)
            nutritionRepo.logMeal(LocalDate(2026, 12, 12), "FRÜHSTÜCK", oats, 100.0, CanonicalUnit.GRAM)
            nutritionRepo.logMeal(LocalDate(2026, 12, 14), "MITTAG", oats, 300.0, CanonicalUnit.GRAM)

            // 3. Water (7-day window: Dec 10..Dec 16)
            waterTracker.addWater(today, 1500)
            waterTracker.addWater(today, 600) // today = 2100 ml
            waterTracker.addWater(LocalDate(2026, 12, 14), 1400) // 7d total = 3500 ml -> 3500/7 = 500 ml/day

            // 4. Workouts (past week Dec 7..13: 4/4, current week Dec 14 & Dec 16: 2/4)
            for (day in listOf(7, 8, 10, 12)) {
                workoutRepo.logWorkout(
                    date = LocalDate(2026, 12, day),
                    title = "Training $day",
                    type = WorkoutType.STRENGTH,
                    durationMinutes = 60
                )
            }
            workoutRepo.logWorkout(
                date = LocalDate(2026, 12, 14),
                title = "Push",
                type = WorkoutType.STRENGTH,
                durationMinutes = 55
            )
            workoutRepo.logWorkout(
                date = today,
                title = "Pull",
                type = WorkoutType.STRENGTH,
                durationMinutes = 65
            )

            // 5. Sleep (last nights in window: Dec 14 = 390m (6.5h), Dec 15 = 450m (7.5h), Dec 16 = 360m (6.0h))
            // Plus entries outside [today - 6 days, today] (past Dec 8 and future Dec 25) that loadToday(today) must ignore
            bodySleepRepo.logSleep(LocalDate(2026, 12, 8), 600)
            bodySleepRepo.logSleep(LocalDate(2026, 12, 14), 390)
            bodySleepRepo.logSleep(LocalDate(2026, 12, 15), 450)
            bodySleepRepo.logSleep(today, 360)
            bodySleepRepo.logSleep(LocalDate(2026, 12, 25), 600)

            // 6. Study folder, sessions & exams
            val folderId = studyRepo.createFolder("Algorithmen")
            studyRepo.logStudySession(folderId, durationMinutes = 90, isReading = false, date = LocalDate(2026, 12, 14))
            studyRepo.logStudySession(folderId, durationMinutes = 45, isReading = true, date = today)
            studyRepo.logStudySession(folderId, durationMinutes = 75, isReading = false, date = today) // today = 120m

            // Earlier exam (should appear as nextExam) and later exam
            studyRepo.saveExamCountdown(
                title = "Datenbanken Klausur",
                examDate = LocalDate(2027, 2, 10),
                targetHours = 30.0
            )
            val nearestExamId = studyRepo.saveExamCountdown(
                title = "Algorithmen Klausur",
                examDate = LocalDate(2026, 12, 26),
                targetHours = 10.0,
                folderId = folderId
            )
            // Past exam must be ignored
            studyRepo.saveExamCountdown(
                title = "Alte Abgabe",
                examDate = LocalDate(2026, 12, 1),
                targetHours = 5.0
            )

            val summary = useCase.loadToday(today)
            assertEquals(today, summary.date)
            assertEquals(expectedTargets, summary.targets)
            assertEquals(740, summary.consumedMacros.kcal)
            assertEquals(27.0, summary.consumedMacros.proteinGrams, 0.01)
            assertEquals(117.4, summary.consumedMacros.carbsGrams, 0.01)
            assertEquals(14.0, summary.consumedMacros.fatGrams, 0.01)
            assertEquals(2100, summary.waterMl)
            assertEquals(1, summary.workoutsTodayCount)
            assertEquals(120, summary.studyMinutesToday)

            // Sleep avg across 3 nights: (6.5 + 7.5 + 6.0) / 3 = 6.6667h -> deficit 1.3333h -> needsMoreSleep = true
            assertTrue(summary.sleepSummary.needsMoreSleep)
            assertEquals(20.0 / 3.0, summary.sleepSummary.avgHoursLast7Days, 0.01)
            assertEquals(8.0 - 20.0 / 3.0, summary.sleepSummary.deficitHours, 0.01)

            val nextExam = assertNotNull(summary.nextExam)
            assertEquals(nearestExamId, nextExam.examId)
            assertEquals("Algorithmen Klausur", nextExam.title)
            assertEquals(10, nextExam.daysRemaining)
            assertEquals(3.5, nextExam.loggedHours, 0.01)

            assertEquals(1, summary.workoutStreak.currentWeeksStreak)
            assertEquals(2, summary.workoutStreak.completedDaysThisWeek)
            assertEquals(4, summary.workoutStreak.weeklyTargetDays)
            assertEquals(2, summary.workoutStreak.restDaysRemainingThisWeek)

            assertEquals(0, summary.studyStreak.currentWeeksStreak)
            assertEquals(2, summary.studyStreak.completedDaysThisWeek)

            // 7-day PeriodOverview (Dec 10..Dec 16 = 7 days):
            // Workouts in Dec 10..16: Dec 10, Dec 12, Dec 14, Dec 16 -> 4
            // Study minutes in Dec 10..16: 90 + 45 + 75 -> 210
            // Kcal in Dec 10..16: 370 + 1110 + 740 = 2220 across 3 logged days -> avg = 740
            // Water in Dec 10..16: 1400 + 2100 = 3500 across 2 logged days -> avg = 1750
            // Sleep in Dec 10..16: (390 + 450 + 360) / 60.0 / 3 = 20.0 / 3.0 = 6.6667h
            val weeklyOverview = useCase.loadPeriodOverview(
                startDate = LocalDate(2026, 12, 10),
                endDate = today
            )
            assertEquals(LocalDate(2026, 12, 10), weeklyOverview.startDate)
            assertEquals(today, weeklyOverview.endDate)
            assertEquals(4, weeklyOverview.totalWorkouts)
            assertEquals(210, weeklyOverview.totalStudyMinutes)
            assertEquals(740, weeklyOverview.avgDailyKcal)
            assertEquals(1750, weeklyOverview.avgDailyWaterMl)
            assertEquals(20.0 / 3.0, weeklyOverview.avgSleepHours, 0.01)

            // 30-day Monthly Overview (Nov 17..Dec 16 = 30 days)
            val monthlyOverview = useCase.loadPeriodOverview(
                startDate = LocalDate(2026, 11, 17),
                endDate = today
            )
            assertEquals(6, monthlyOverview.totalWorkouts)
            assertEquals(210, monthlyOverview.totalStudyMinutes)
            assertEquals(740, monthlyOverview.avgDailyKcal) // 2220 / 3 logged days = 740
            assertEquals(1750, monthlyOverview.avgDailyWaterMl) // 3500 / 2 logged days = 1750
            assertEquals(7.5, monthlyOverview.avgSleepHours, 0.01)

            assertFailsWith<IllegalArgumentException> {
                useCase.loadPeriodOverview(
                    startDate = LocalDate(2026, 12, 17),
                    endDate = today
                )
            }
            assertFalse(summary.workoutStreak.currentWeeksStreak < 0)
        } finally {
            db.close()
        }
    }
}
