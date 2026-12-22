package com.fitstudy.shared.domain.analytics

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.AiBodyAnalysisEntity
import com.fitstudy.shared.db.AiCoachMessageEntity
import com.fitstudy.shared.db.AiMealAnalysisEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.WeeklyCheckInEntity
import com.fitstudy.shared.domain.body.SleepDebtCalculator
import com.fitstudy.shared.domain.nutrition.NutritionRepository
import com.fitstudy.shared.domain.profile.CalorieMacroCalculator
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.ports.AiBodyAnalysisResult
import com.fitstudy.shared.ports.AiMealAnalysisResult
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

class AnalyticsRepository(
    private val db: FitStudyDatabase,
    private val userProfileRepository: UserProfileRepository = UserProfileRepository(db, SystemAppClock()),
    private val nutritionRepository: NutritionRepository = NutritionRepository(db, SystemAppClock()),
    private val clock: AppClock = SystemAppClock()
) {
    private val json = Json { encodeDefaults = true }

    suspend fun evaluateWeeklyCheckIn(today: LocalDate = clock.today()): WeeklyCheckInSummary? {
        val profile = userProfileRepository.loadProfile() ?: return null
        val targets = CalorieMacroCalculator.calculateTargets(profile, today)

        // 21-day window for Adaptive TDEE
        val windowStart = today.minus(DatePeriod(days = 20))
        val dailyCals21 = (20 downTo 0).mapNotNull { offset ->
            val d = today.minus(DatePeriod(days = offset))
            val kcal = db.mealLogDao().totalKcalBetween(d.toString(), d.toString())
            if (kcal > 0) DailyCaloriePoint(d, kcal) else null
        }
        val weighIns21 = db.bodyMeasurementDao().getAll()
            .filter { it.weightKg != null }
            .mapNotNull { m ->
                val date = runCatching { LocalDate.parse(m.dateIso) }.getOrNull() ?: return@mapNotNull null
                if (date in windowStart..today) DailyWeightPoint(date, m.weightKg!!) else null
            }

        val adaptive = AdaptiveTdeeEngine.evaluate(
            profile = profile,
            today = today,
            weighIns = weighIns21,
            dailyCalories = dailyCals21
        )

        // Last 7 days metrics
        val weekStart = today.minus(DatePeriod(days = 6))
        var kcalSum7 = 0
        var loggedCalDays7 = 0
        var proteinHitDays = 0
        for (offset in 6 downTo 0) {
            val d = today.minus(DatePeriod(days = offset))
            val macros = nutritionRepository.dailyTotals(d)
            if (macros.kcal > 0) {
                kcalSum7 += macros.kcal
                loggedCalDays7++
            }
            if (macros.proteinGrams >= targets.proteinGrams * 0.85) {
                proteinHitDays++
            }
        }
        val avgKcal7 = if (loggedCalDays7 == 0) 0 else (kcalSum7.toDouble() / loggedCalDays7).roundToInt()
        val workouts7 = db.workoutDao().countBetween(weekStart.toString(), today.toString())

        val sleepEntries = db.sleepDao().entriesBetween(weekStart.toString(), today.toString())
        val sleepAvg = SleepDebtCalculator.calculateDebt(sleepEntries, profile.sleepTargetHours).avgHoursLast7Days

        val muscleSets = muscleGroupVolumeLast7Days(today)

        return WeeklyCheckInEngine.build(
            weekEndDate = today,
            avgDailyKcal = avgKcal7,
            proteinHitDays = proteinHitDays,
            workoutsCompleted = workouts7,
            weeklyWorkoutTarget = profile.weeklyTrainingTarget,
            avgSleepHours = sleepAvg,
            sleepTargetHours = profile.sleepTargetHours,
            muscleGroupSets = muscleSets,
            adaptiveTdee = adaptive
        )
    }

    suspend fun saveWeeklyCheckIn(summary: WeeklyCheckInSummary, accepted: Boolean): Long {
        val ready = summary.adaptiveTdee as? AdaptiveTdeeEvaluation.Ready
        return db.weeklyCheckInDao().insert(
            WeeklyCheckInEntity(
                weekEndDateIso = summary.weekEndDate.toString(),
                avgWeightKg = ready?.endSmoothedWeightKg,
                weightDeltaKg = ready?.weeklyWeightDeltaKg,
                estimatedTdeeKcal = ready?.estimatedTdeeKcal,
                recommendedKcal = ready?.recommendedTargetKcal ?: 0,
                previousKcal = ready?.currentTargetKcal ?: 0,
                actionPlanText = summary.actionPlanDe.joinToString("\n"),
                accepted = accepted,
                createdAtEpochMillis = clock.nowEpochMillis()
            )
        )
    }

    suspend fun acceptAdaptiveTarget(recommendedKcal: Int, summary: WeeklyCheckInSummary? = null): Boolean {
        val profile = userProfileRepository.loadProfile() ?: return false
        val updated = profile.copy(adaptiveKcalOverride = recommendedKcal)
        userProfileRepository.saveProfile(updated)
        if (summary != null) {
            saveWeeklyCheckIn(summary, accepted = true)
        }
        return true
    }

    suspend fun resetAdaptiveTarget(): Boolean {
        val profile = userProfileRepository.loadProfile() ?: return false
        userProfileRepository.saveProfile(profile.copy(adaptiveKcalOverride = null))
        return true
    }

    suspend fun muscleGroupVolumeLast7Days(today: LocalDate = clock.today()): Map<String, Int> {
        val counts = linkedMapOf(
            "Brust" to 0,
            "Rücken" to 0,
            "Beine & Gesäß" to 0,
            "Schultern" to 0,
            "Arme" to 0,
            "Core" to 0
        )
        val exerciseCache = db.exerciseDao().getAll().associateBy { it.id }
        for (offset in 6 downTo 0) {
            val d = today.minus(DatePeriod(days = offset)).toString()
            val sessions = db.workoutDao().sessionsForDate(d)
            for (session in sessions) {
                val sets = db.workoutDao().setsForSession(session.id)
                for (set in sets) {
                    if (set.isWarmup || !set.completed) continue
                    val ex = exerciseCache[set.exerciseId] ?: continue
                    val bucket = WeeklyCheckInEngine.normalizeMuscleBucket(ex.primaryMuscle)
                    if (bucket in counts) {
                        counts[bucket] = (counts[bucket] ?: 0) + 1
                    }
                }
            }
        }
        return counts
    }

    suspend fun weightTrendLast30Days(today: LocalDate = clock.today()): List<DailyWeightPoint> {
        val start = today.minus(DatePeriod(days = 29))
        return db.bodyMeasurementDao().getAll()
            .filter { it.weightKg != null }
            .mapNotNull { m ->
                val d = runCatching { LocalDate.parse(m.dateIso) }.getOrNull() ?: return@mapNotNull null
                if (d in start..today) DailyWeightPoint(d, m.weightKg!!) else null
            }
            .sortedBy { it.date }
    }

    suspend fun saveMealAnalysis(
        result: AiMealAnalysisResult,
        sourceKind: String,
        mealLogId: Long? = null
    ): Long = db.aiMealAnalysisDao().insert(
        AiMealAnalysisEntity(
            dateIso = clock.today().toString(),
            dishName = result.dishName,
            cuisineTag = result.cuisineTag,
            sourceKind = sourceKind,
            componentsJson = json.encodeToString(result.components),
            kcal = result.totalKcal,
            proteinG = result.proteinG,
            carbsG = result.carbsG,
            fatG = result.fatG,
            fiberG = result.fiberG,
            qualityScore = result.qualityScore,
            verdictDe = result.verdictDe,
            tipsText = result.tipsDe.joinToString("\n"),
            mealLogId = mealLogId,
            createdAtEpochMillis = clock.nowEpochMillis()
        )
    )

    suspend fun listMealAnalyses(limit: Int = 15): List<AiMealAnalysisEntity> =
        db.aiMealAnalysisDao().recent(limit)

    suspend fun saveBodyAnalysis(result: AiBodyAnalysisResult): Long =
        db.aiBodyAnalysisDao().insert(
            AiBodyAnalysisEntity(
                dateIso = clock.today().toString(),
                postureNotes = result.postureNotesDe,
                muscleBalanceNotes = result.muscleBalanceNotesDe,
                focusRecommendations = result.focusRecommendationsDe.joinToString("\n"),
                disclaimerDe = result.disclaimerDe,
                createdAtEpochMillis = clock.nowEpochMillis()
            )
        )

    suspend fun listBodyAnalyses(limit: Int = 10): List<AiBodyAnalysisEntity> =
        db.aiBodyAnalysisDao().recent(limit)

    suspend fun deleteBodyAnalysis(id: Long): Boolean =
        db.aiBodyAnalysisDao().deleteById(id) > 0

    suspend fun saveCoachMessage(role: String, content: String): Long =
        db.aiCoachMessageDao().insert(
            AiCoachMessageEntity(
                role = role,
                content = content,
                createdAtEpochMillis = clock.nowEpochMillis()
            )
        )

    suspend fun listCoachMessages(): List<AiCoachMessageEntity> =
        db.aiCoachMessageDao().getAll()

    suspend fun clearCoachChat() {
        db.aiCoachMessageDao().clearAll()
    }
}
