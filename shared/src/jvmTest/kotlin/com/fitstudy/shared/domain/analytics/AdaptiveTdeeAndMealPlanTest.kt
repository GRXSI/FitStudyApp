package com.fitstudy.shared.domain.analytics

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.SeedDataLoader
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.ai.GeminiFitnessAiClient
import com.fitstudy.shared.domain.dashboard.CoachPriority
import com.fitstudy.shared.domain.dashboard.DashboardSummaryUseCase
import com.fitstudy.shared.domain.nutrition.MealPlanRepository
import com.fitstudy.shared.domain.nutrition.OfflineMealPlanGenerator
import com.fitstudy.shared.domain.nutrition.PantryRepository
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.training.WorkoutProgramRepository
import com.fitstudy.shared.ports.InMemoryAiConfigStore
import com.fitstudy.shared.ports.MealPlanRequest
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AdaptiveTdeeAndMealPlanTest {

    private class FixedClock(private val today: LocalDate = LocalDate(2026, 12, 22)) : AppClock {
        override fun nowEpochMillis(): Long = 1_797_930_000_000L
        override fun today(): LocalDate = today
    }

    @Test
    fun offlineMealPlanGenerator_andRepository_respectHalalFilterAndLogAndPopulateShoppingList() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            SeedDataLoader.seedIfEmpty(db)
            val aiClient = GeminiFitnessAiClient(configStore = InMemoryAiConfigStore()) // no key -> offline fallback
            val pantryRepo = PantryRepository(db, FixedClock())
            val repo = MealPlanRepository(db, aiClient, pantryRepo, FixedClock())

            val req = MealPlanRequest(
                targetKcal = 2200,
                targetProteinG = 150,
                targetCarbsG = 240,
                targetFatG = 65,
                daysCount = 3,
                mealsPerDay = 3,
                cuisines = listOf("Syrisch & Levantinisch", "Deutsch & DACH"),
                diets = listOf("Halal")
            )
            val outcome = repo.generateAndSavePlan(req)
            assertFalse(outcome.usedAi)
            assertTrue(outcome.planId > 0L)

            val stored = assertNotNull(repo.getLatestPlan())
            assertEquals(3, stored.plan.daysCount)
            assertEquals(9, stored.items.size)
            // Strictly Halal -> zero pork dishes
            assertTrue(stored.items.none { it.dishName.contains("Schwein", ignoreCase = true) || it.dishName.contains("Currywurst", ignoreCase = true) })

            // 1-tap log planned meal today
            val firstItem = stored.items.first()
            val mealLogId = assertNotNull(repo.logPlanItemToday(firstItem.id))
            assertTrue(mealLogId > 0L)
            val mealsToday = db.mealLogDao().entriesForDate("2026-12-22")
            assertEquals(1, mealsToday.size)
            assertEquals(firstItem.kcal, mealsToday.first().kcal)

            // 1-tap export day 1 ingredients to shopping list
            val addedShop = repo.addPlanItemsToShoppingList(stored.plan.id, dayIndex = 1)
            assertTrue(addedShop >= 3)
            assertTrue(pantryRepo.listShoppingItems().isNotEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun adaptiveTdeeEngine_handlesInsufficientDataComputesRealTdeeAndRespects16YearOldFloor() {
        val today = LocalDate(2026, 12, 22)
        val adultMale = UserProfile(
            birthDate = LocalDate(2002, 1, 1),
            sex = Sex.MALE,
            heightCm = 180.0,
            weightKg = 80.0,
            activityLevel = ActivityLevel.MODERATE,
            goal = GoalType.LOSE,
            weeklyTrainingTarget = 4,
            sleepTargetHours = 8.0
        )

        // Too few days -> InsufficientData
        val notEnough = AdaptiveTdeeEngine.evaluate(
            profile = adultMale,
            today = today,
            weighIns = listOf(DailyWeightPoint(today, 80.0)),
            dailyCalories = listOf(DailyCaloriePoint(today, 2200))
        )
        assertTrue(notEnough is AdaptiveTdeeEvaluation.InsufficientData)

        // 14 days at 2400 kcal, weight stayed completely flat at 80.0 kg -> real TDEE ~2400 -> LOSE recommends step down
        val cals = (13 downTo 0).map { DailyCaloriePoint(today.minus(DatePeriod(days = it)), 2400) }
        val weights = listOf(
            DailyWeightPoint(today.minus(DatePeriod(days = 13)), 80.0),
            DailyWeightPoint(today.minus(DatePeriod(days = 7)), 80.0),
            DailyWeightPoint(today.minus(DatePeriod(days = 2)), 80.0),
            DailyWeightPoint(today, 80.0)
        )
        val ready = AdaptiveTdeeEngine.evaluate(adultMale, today, weights, cals)
        assertTrue(ready is AdaptiveTdeeEvaluation.Ready)
        val data = ready as AdaptiveTdeeEvaluation.Ready
        assertEquals(2400, data.estimatedTdeeKcal)
        assertTrue(data.recommendedTargetKcal < data.currentTargetKcal)
        assertTrue(data.recommendedTargetKcal >= 1500)

        // 16-year-old female with low intake must NEVER be recommended below 1500 kcal
        val teenFemale = adultMale.copy(
            birthDate = LocalDate(2010, 6, 1),
            sex = Sex.FEMALE,
            heightCm = 162.0,
            weightKg = 54.0,
            activityLevel = ActivityLevel.SEDENTARY
        )
        val teenCals = (13 downTo 0).map { DailyCaloriePoint(today.minus(DatePeriod(days = it)), 1550) }
        val teenWeights = listOf(
            DailyWeightPoint(today.minus(DatePeriod(days = 13)), 54.0),
            DailyWeightPoint(today.minus(DatePeriod(days = 6)), 54.0),
            DailyWeightPoint(today, 54.0)
        )
        val teenEval = AdaptiveTdeeEngine.evaluate(teenFemale, today, teenWeights, teenCals) as AdaptiveTdeeEvaluation.Ready
        assertTrue(teenEval.recommendedTargetKcal >= 1500, "Teen female floor violated: ${teenEval.recommendedTargetKcal}")

        // Non-flat weight loss: losing 0.7 kg/week (0.1 kg/day) across 14 daily weigh-ins at 2000 kcal/day
        // True energy deficit is 770 kcal/day -> estimated TDEE must be ~2770 kcal/day (not underestimated by 50%)
        val lossCals = (13 downTo 0).map { DailyCaloriePoint(today.minus(DatePeriod(days = it)), 2000) }
        val lossWeights = (13 downTo 0).map { daysAgo ->
            val dayNum = 13 - daysAgo
            DailyWeightPoint(today.minus(DatePeriod(days = daysAgo)), 82.0 - dayNum * 0.1)
        }
        val lossEval = AdaptiveTdeeEngine.evaluate(adultMale, today, lossWeights, lossCals) as AdaptiveTdeeEvaluation.Ready
        assertTrue(
            lossEval.estimatedTdeeKcal in 2690..2850,
            "Expected estimated TDEE near 2770 kcal/day, got ${lossEval.estimatedTdeeKcal} (weeklyDelta=${lossEval.weeklyWeightDeltaKg})"
        )
    }

    @Test
    fun pureFitnessDashboard_usesActiveProgramAndWeeklyCheckInWithoutStudyLogic() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val clock = FixedClock(LocalDate(2026, 12, 22))
            SeedDataLoader.seedIfEmpty(db)
            val profileRepo = UserProfileRepository(db, clock)
            profileRepo.saveProfile(
                UserProfile(
                    birthDate = LocalDate(2003, 4, 15),
                    sex = Sex.MALE,
                    heightCm = 180.0,
                    weightKg = 78.0,
                    activityLevel = ActivityLevel.MODERATE,
                    goal = GoalType.GAIN,
                    weeklyTrainingTarget = 4,
                    sleepTargetHours = 8.0
                )
            )
            WorkoutProgramRepository(db).activateProgram("prog.gym.ppl_3d")

            val summary = DashboardSummaryUseCase(db, clock).loadToday(clock.today())
            assertEquals("Push / Pull / Legs (Hypertrophie)", summary.activeProgramName)
            assertNotNull(summary.nextProgramDayTitle)
            assertNotNull(summary.coachAdvice)
            assertEquals(CoachPriority.BALANCED, summary.coachAdvice?.priority)

            val analyticsRepo = AnalyticsRepository(db, profileRepo, clock = clock)
            val checkIn = assertNotNull(analyticsRepo.evaluateWeeklyCheckIn(clock.today()))
            assertEquals(3, checkIn.actionPlanDe.size)
            assertTrue(analyticsRepo.acceptAdaptiveTarget(2850, checkIn))
            assertEquals(2850, profileRepo.loadProfile()?.adaptiveKcalOverride)
            assertTrue(DashboardSummaryUseCase(db, clock).loadToday(clock.today()).isAdaptiveTargetActive)
        } finally {
            db.close()
        }
    }
}
