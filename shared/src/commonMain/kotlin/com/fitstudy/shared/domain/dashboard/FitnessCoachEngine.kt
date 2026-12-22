package com.fitstudy.shared.domain.dashboard

import com.fitstudy.shared.db.RecoveryCheckEntity
import com.fitstudy.shared.domain.body.SleepDebtSummary
import com.fitstudy.shared.domain.profile.DailyNutritionTargets
import kotlin.math.roundToInt

/**
 * Pure-fitness daily intelligence engine replacing StudyFitnessCoachEngine in v2.0.
 * Combines sleep debt, soreness/stress recovery, protein & calorie coverage, active workout program
 * schedule, and weekly streak status into one actionable hero card on `Heute`.
 */
object FitnessCoachEngine {

    fun advise(
        sleepSummary: SleepDebtSummary,
        latestRecovery: RecoveryCheckEntity?,
        consumedKcal: Int,
        consumedProteinG: Double,
        targets: DailyNutritionTargets?,
        burnedKcalToday: Int,
        workoutStreak: StreakStatus,
        activeProgramName: String? = null,
        nextProgramDayTitle: String? = null
    ): CoachAdvice {
        val highStressOrSoreness = latestRecovery != null &&
            (latestRecovery.stress >= 4 || latestRecovery.soreness >= 4 || latestRecovery.energy <= 2)

        // 1. Sleep debt or high soreness/stress -> prioritize recovery & light mobility
        if (sleepSummary.deficitHours >= 1.5 || highStressOrSoreness) {
            val detail = buildString {
                if (sleepSummary.deficitHours >= 1.5) {
                    append("Schlafdefizit von ${((sleepSummary.deficitHours * 10.0).roundToInt() / 10.0)} Std.")
                }
                if (highStressOrSoreness) {
                    if (isNotEmpty()) append(" und ")
                    append("erhöhter Stress/Muskelkater")
                }
                append(" erkannt – heute lieber Mobilität oder leichtes Training statt Maximalgewicht.")
            }
            return CoachAdvice(
                priority = CoachPriority.RECOVERY,
                badgeDe = "Regeneration",
                headlineDe = "Heute smart dosieren",
                reasonDe = detail,
                actionLabelDe = if (sleepSummary.deficitHours >= 1.5) "Schlaf anpassen" else "Leicht trainieren",
                quickAction = if (sleepSummary.deficitHours >= 1.5) {
                    CoachQuickAction.LOG_SLEEP
                } else {
                    CoachQuickAction.START_LIGHT_WORKOUT
                }
            )
        }

        // 2. Protein lagging behind calorie intake or after a workout burn
        val proteinTarget = targets?.proteinGrams ?: 0
        if (proteinTarget > 0) {
            val proteinRatio = consumedProteinG / proteinTarget.toDouble()
            val kcalRatio = if (targets != null && targets.kcal > 0) consumedKcal.toDouble() / targets.kcal else 0.0
            if ((kcalRatio >= 0.45 && proteinRatio < 0.45) || (burnedKcalToday >= 150 && proteinRatio < 0.6)) {
                val missingProtein = (proteinTarget - consumedProteinG.roundToInt()).coerceAtLeast(10)
                return CoachAdvice(
                    priority = CoachPriority.PROTEIN_BOOST,
                    badgeDe = "Protein-Boost",
                    headlineDe = "Noch ~$missingProtein g Eiweiß offen",
                    reasonDe = if (burnedKcalToday > 0) {
                        "Du hast heute ~$burnedKcalToday kcal im Training verbrannt – z. B. Shish Taouk, Magerquark-Bowl oder Hähnchen-Makloubeh schließt deine Proteinlücke."
                    } else {
                        "Deine Kalorien laufen gut, aber beim Eiweiß liegst du noch unter deinem Ziel ($proteinTarget g)."
                    },
                    actionLabelDe = "Essen per KI scannen",
                    quickAction = CoachQuickAction.LOG_PROTEIN_MEAL
                )
            }
        }

        // 3. Rested & energized -> PR-ready push!
        if (!sleepSummary.needsMoreSleep && latestRecovery != null && latestRecovery.energy >= 4 && latestRecovery.soreness <= 2) {
            val targetName = nextProgramDayTitle ?: "Live-Training"
            return CoachAdvice(
                priority = CoachPriority.PR_READY,
                badgeDe = "PR-Bereit",
                headlineDe = "Top-Energie für $targetName",
                reasonDe = "Schlaf, Stress und Energie sind im grünen Bereich (${workoutStreak.completedDaysThisWeek}/${workoutStreak.weeklyTargetDays} Trainings diese Woche).",
                actionLabelDe = "Live-Training starten",
                quickAction = CoachQuickAction.START_WORKOUT
            )
        }

        // 4. Active verified workout program waiting for next session
        if (!activeProgramName.isNullOrBlank() && !nextProgramDayTitle.isNullOrBlank()) {
            return CoachAdvice(
                priority = CoachPriority.BALANCED,
                badgeDe = "Trainingsplan",
                headlineDe = "Nächster Tag: $nextProgramDayTitle",
                reasonDe = "Plan '$activeProgramName' · ${workoutStreak.completedDaysThisWeek}/${workoutStreak.weeklyTargetDays} Einheiten diese Woche erledigt.",
                actionLabelDe = "Session starten",
                quickAction = CoachQuickAction.START_WORKOUT
            )
        }

        // 5. Balanced default fitness day
        val workoutsRemaining = (workoutStreak.weeklyTargetDays - workoutStreak.completedDaysThisWeek).coerceAtLeast(0)
        return CoachAdvice(
            priority = CoachPriority.BALANCED,
            badgeDe = "Fitness-Coach",
            headlineDe = if (workoutsRemaining > 0) "Noch $workoutsRemaining Training(s) bis Wochenziel" else "Wochenziel erreicht!",
            reasonDe = "Starte eine Live-Session mit Echtzeit-Kalorienbilanz oder scanne deine nächste Mahlzeit per KI.",
            actionLabelDe = if (workoutsRemaining > 0) "Live-Training starten" else "Mahlzeit scannen",
            quickAction = if (workoutsRemaining > 0) CoachQuickAction.START_WORKOUT else CoachQuickAction.LOG_PROTEIN_MEAL
        )
    }
}
