package com.fitstudy.shared.domain.dashboard

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.domain.body.BodyAndSleepRepository
import com.fitstudy.shared.domain.body.SleepDebtCalculator
import com.fitstudy.shared.domain.body.SleepDebtSummary
import com.fitstudy.shared.domain.nutrition.MacroTotals
import com.fitstudy.shared.domain.nutrition.NutritionRepository
import com.fitstudy.shared.domain.nutrition.WaterTracker
import com.fitstudy.shared.domain.profile.CalorieMacroCalculator
import com.fitstudy.shared.domain.profile.DailyNutritionTargets
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.study.ExamCountdownStatus
import com.fitstudy.shared.domain.study.StudyRepository
import com.fitstudy.shared.domain.training.WorkoutRepository
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.math.roundToInt

data class DailyActivityBar(
    val date: LocalDate,
    val labelDe: String,
    val consumedKcal: Int,
    val burnedKcal: Int,
    val studyMinutes: Int,
    val workoutsCount: Int
)

/**
 * Aggregated "Heute" dashboard snapshot across nutrition, hydration, training, sleep, and study.
 */
data class DashboardSummary(
    val date: LocalDate,
    val targets: DailyNutritionTargets?,
    val consumedMacros: MacroTotals,
    val waterMl: Int,
    val workoutsTodayCount: Int,
    val studyMinutesToday: Int,
    val sleepSummary: SleepDebtSummary,
    val nextExam: ExamCountdownStatus?,
    val workoutStreak: StreakStatus,
    val studyStreak: StreakStatus,
    val burnedKcalToday: Int = 0,
    val netKcalToday: Int = consumedMacros.kcal - burnedKcalToday,
    val dailyBarsLast7Days: List<DailyActivityBar> = emptyList(),
    val coachAdvice: CoachAdvice? = null,
    val activeProgramName: String? = null,
    val nextProgramDayTitle: String? = null,
    val isAdaptiveTargetActive: Boolean = false
)

/**
 * Aggregated multi-day overview supporting weekly (7-day) and monthly (30-day) summaries.
 */
data class PeriodOverview(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val totalWorkouts: Int,
    val totalStudyMinutes: Int,
    val avgDailyKcal: Int,
    val avgDailyWaterMl: Int,
    val avgSleepHours: Double
)

/**
 * Composes domain repositories and indexed DAO range queries into dashboard and period views.
 */
class DashboardSummaryUseCase(
    private val db: FitStudyDatabase,
    private val clock: AppClock = SystemAppClock(),
    private val userProfileRepository: UserProfileRepository = UserProfileRepository(db, clock),
    private val nutritionRepository: NutritionRepository = NutritionRepository(db, clock),
    private val waterTracker: WaterTracker = WaterTracker(db, clock),
    private val workoutRepository: WorkoutRepository = WorkoutRepository(db, clock),
    private val bodyAndSleepRepository: BodyAndSleepRepository = BodyAndSleepRepository(db, clock),
    private val studyRepository: StudyRepository = StudyRepository(db, clock),
    private val defaultTrainingWeeklyTarget: Int = DEFAULT_TRAINING_WEEKLY_TARGET,
    private val studyWeeklyTargetDays: Int = DEFAULT_STUDY_WEEKLY_TARGET
) {

    init {
        require(defaultTrainingWeeklyTarget in 1..DAYS_PER_WEEK) {
            "defaultTrainingWeeklyTarget must be in 1..$DAYS_PER_WEEK, got $defaultTrainingWeeklyTarget"
        }
        require(studyWeeklyTargetDays in 1..DAYS_PER_WEEK) {
            "studyWeeklyTargetDays must be in 1..$DAYS_PER_WEEK, got $studyWeeklyTargetDays"
        }
    }

    suspend fun loadToday(today: LocalDate = clock.today()): DashboardSummary {
        val profile = userProfileRepository.loadProfile()
        val targets = profile?.let { CalorieMacroCalculator.calculateTargets(it, today) }
        val consumedMacros = nutritionRepository.dailyTotals(today)
        val waterMl = waterTracker.dailyWaterMl(today)
        val sessionsToday = workoutRepository.sessionsForDate(today)
        val workoutsTodayCount = sessionsToday.size
        val burnedKcalToday = sessionsToday.sumOf { it.burnedKcal.coerceAtLeast(0) }
        val netKcalToday = consumedMacros.kcal - burnedKcalToday
        val studyMinutesToday = studyRepository.totalStudyMinutesOnDate(today)

        val sleepTargetHours = profile?.sleepTargetHours ?: DEFAULT_SLEEP_TARGET_HOURS
        val todayIso = today.toString()
        val sleepWindowStartIso = today.minus(DatePeriod(days = SLEEP_WINDOW_DAYS - 1)).toString()
        val boundedSleepEntries = db.sleepDao().entriesBetween(sleepWindowStartIso, todayIso)
        val sleepSummary = SleepDebtCalculator.calculateDebt(
            entries = boundedSleepEntries,
            targetHoursPerNight = sleepTargetHours
        )
        val nextExam = studyRepository.listUpcomingExams(today).firstOrNull()
        val latestRecovery = workoutRepository.recoveryChecksForDate(today).firstOrNull()

        val workoutDates = db.workoutDao()
            .distinctDatesUpTo(todayIso)
            .mapTo(HashSet()) { LocalDate.parse(it) }
        val workoutTarget = (profile?.weeklyTrainingTarget ?: defaultTrainingWeeklyTarget)
            .coerceIn(1, DAYS_PER_WEEK)
        val workoutStreak = StreakEngine.evaluateWeeklyStreak(
            activityDates = workoutDates,
            weeklyTargetDays = workoutTarget,
            today = today
        )

        val studyDates = db.studySessionDao()
            .distinctActivityDatesUpTo(todayIso)
            .mapTo(HashSet()) { LocalDate.parse(it) }
        val studyStreak = StreakEngine.evaluateWeeklyStreak(
            activityDates = studyDates,
            weeklyTargetDays = studyWeeklyTargetDays,
            today = today
        )

        val dailyBars = (6 downTo 0).map { offset ->
            val d = today.minus(DatePeriod(days = offset))
            val dIso = d.toString()
            val daySessions = db.workoutDao().sessionsForDate(dIso)
            DailyActivityBar(
                date = d,
                labelDe = shortDayLabelDe(d),
                consumedKcal = db.mealLogDao().totalKcalBetween(dIso, dIso),
                burnedKcal = daySessions.sumOf { it.burnedKcal.coerceAtLeast(0) },
                studyMinutes = db.studySessionDao().totalMinutesForDate(dIso),
                workoutsCount = daySessions.size
            )
        }

        val activeProgramId = profile?.activeProgramId
        val activeProgram = activeProgramId?.let { db.workoutProgramDao().getProgramById(it) }
        val activeProgramDays = activeProgramId?.let { id ->
            db.workoutProgramDao().exercisesForProgram(id).groupBy { it.dayIndex }.toList().sortedBy { it.first }
        }.orEmpty()
        val nextDayTitle = if (activeProgramDays.isNotEmpty()) {
            val safeIdx = (profile?.activeProgramNextDayIndex ?: 0).coerceIn(0, activeProgramDays.lastIndex)
            activeProgramDays[safeIdx].second.firstOrNull()?.dayTitle
        } else {
            null
        }

        val coachAdvice = FitnessCoachEngine.advise(
            sleepSummary = sleepSummary,
            latestRecovery = latestRecovery,
            consumedKcal = consumedMacros.kcal,
            consumedProteinG = consumedMacros.proteinGrams,
            targets = targets,
            burnedKcalToday = burnedKcalToday,
            workoutStreak = workoutStreak,
            activeProgramName = activeProgram?.name,
            nextProgramDayTitle = nextDayTitle
        )

        return DashboardSummary(
            date = today,
            targets = targets,
            consumedMacros = consumedMacros,
            waterMl = waterMl,
            workoutsTodayCount = workoutsTodayCount,
            studyMinutesToday = studyMinutesToday,
            sleepSummary = sleepSummary,
            nextExam = nextExam,
            workoutStreak = workoutStreak,
            studyStreak = studyStreak,
            burnedKcalToday = burnedKcalToday,
            netKcalToday = netKcalToday,
            dailyBarsLast7Days = dailyBars,
            coachAdvice = coachAdvice,
            activeProgramName = activeProgram?.name,
            nextProgramDayTitle = nextDayTitle,
            isAdaptiveTargetActive = profile?.adaptiveKcalOverride != null
        )
    }

    private fun shortDayLabelDe(date: LocalDate): String = when (date.dayOfWeek.name) {
        "MONDAY" -> "Mo"
        "TUESDAY" -> "Di"
        "WEDNESDAY" -> "Mi"
        "THURSDAY" -> "Do"
        "FRIDAY" -> "Fr"
        "SATURDAY" -> "Sa"
        "SUNDAY" -> "So"
        else -> ""
    }

    suspend fun loadPeriodOverview(startDate: LocalDate, endDate: LocalDate): PeriodOverview {
        require(endDate >= startDate) {
            "endDate ($endDate) must not be before startDate ($startDate)"
        }

        val startIso = startDate.toString()
        val endIso = endDate.toString()

        val totalWorkouts = db.workoutDao().countBetween(startIso, endIso)
        val totalStudyMinutes = db.studySessionDao().totalMinutesBetween(startIso, endIso)
        val totalKcal = db.mealLogDao().totalKcalBetween(startIso, endIso)
        val mealLoggedDays = db.mealLogDao().loggedDaysCountBetween(startIso, endIso)
        val totalWaterMl = db.waterDao().totalBetween(startIso, endIso)
        val waterLoggedDays = db.waterDao().loggedDaysCountBetween(startIso, endIso)

        val sleepEntries = db.sleepDao()
            .entriesBetween(startIso, endIso)
            .filter { it.durationMinutes >= 0 }
        val dailySleepMinutes = sleepEntries
            .groupBy { it.dateIso }
            .values
            .map { entriesOnDay -> entriesOnDay.sumOf { it.durationMinutes } }

        val avgSleepHours = if (dailySleepMinutes.isEmpty()) {
            0.0
        } else {
            dailySleepMinutes.sumOf { it / MINUTES_PER_HOUR } / dailySleepMinutes.size
        }

        val avgDailyKcal = if (mealLoggedDays == 0) {
            0
        } else {
            (totalKcal.toDouble() / mealLoggedDays).roundToInt()
        }
        val avgDailyWaterMl = if (waterLoggedDays == 0) {
            0
        } else {
            (totalWaterMl.toDouble() / waterLoggedDays).roundToInt()
        }

        return PeriodOverview(
            startDate = startDate,
            endDate = endDate,
            totalWorkouts = totalWorkouts,
            totalStudyMinutes = totalStudyMinutes,
            avgDailyKcal = avgDailyKcal,
            avgDailyWaterMl = avgDailyWaterMl,
            avgSleepHours = avgSleepHours
        )
    }

    private companion object {
        const val DAYS_PER_WEEK = 7
        const val SLEEP_WINDOW_DAYS = 7
        const val DEFAULT_TRAINING_WEEKLY_TARGET = 3
        const val DEFAULT_STUDY_WEEKLY_TARGET = 5
        const val DEFAULT_SLEEP_TARGET_HOURS = 8.0
        const val MINUTES_PER_HOUR = 60.0
    }
}
