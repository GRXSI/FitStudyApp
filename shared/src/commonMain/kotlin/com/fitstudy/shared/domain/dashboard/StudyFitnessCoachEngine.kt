package com.fitstudy.shared.domain.dashboard

import com.fitstudy.shared.db.RecoveryCheckEntity
import com.fitstudy.shared.domain.body.SleepDebtSummary
import com.fitstudy.shared.domain.profile.DailyNutritionTargets
import com.fitstudy.shared.domain.study.ExamCountdownStatus
import kotlin.math.roundToInt

enum class CoachPriority {
    EXAM_FOCUS,
    RECOVERY,
    PROTEIN_BOOST,
    PR_READY,
    BALANCED
}

enum class CoachQuickAction {
    START_POMODORO,
    START_LIGHT_WORKOUT,
    START_WORKOUT,
    LOG_PROTEIN_MEAL,
    LOG_SLEEP
}

data class CoachAdvice(
    val priority: CoachPriority,
    val badgeDe: String,
    val headlineDe: String,
    val reasonDe: String,
    val actionLabelDe: String,
    val quickAction: CoachQuickAction
)

/**
 * Unique on-device "Study x Fitness" daily intelligence engine combining exam proximity,
 * sleep debt, stress/soreness recovery, nutrition coverage, and weekly streak status.
 */
object StudyFitnessCoachEngine {

    fun advise(
        nextExam: ExamCountdownStatus?,
        sleepSummary: SleepDebtSummary,
        latestRecovery: RecoveryCheckEntity?,
        consumedKcal: Int,
        consumedProteinG: Double,
        targets: DailyNutritionTargets?,
        burnedKcalToday: Int,
        workoutStreak: StreakStatus
    ): CoachAdvice {
        val highStressOrSoreness = latestRecovery != null &&
            (latestRecovery.stress >= 4 || latestRecovery.soreness >= 4 || latestRecovery.energy <= 2)

        // 1. Urgent exam window with remaining study hours takes top priority (paired with recovery note if tired).
        if (nextExam != null && nextExam.daysRemaining in 0..7 && nextExam.progressFraction < 0.85) {
            val remainingHours = (nextExam.targetHours - nextExam.loggedHours).coerceAtLeast(0.0)
            val sleepNote = if (sleepSummary.needsMoreSleep) {
                " Achte heute auf einen 20-Min-Powernap und lockeres Ausgleichstraining."
            } else {
                " Danach reicht ein kurzes 30-Min-Workout für freien Kopf."
            }
            return CoachAdvice(
                priority = CoachPriority.EXAM_FOCUS,
                badgeDe = "Prüfungs-Fokus",
                headlineDe = "${nextExam.title} in ${nextExam.daysRemaining} Tagen",
                reasonDe = "Noch ca. ${((remainingHours * 10.0).roundToInt() / 10.0)} Std. Lernziel offen.$sleepNote",
                actionLabelDe = "25 Min Pomodoro starten",
                quickAction = CoachQuickAction.START_POMODORO
            )
        }

        // 2. Significant sleep debt or high physical/exam stress -> prioritize recovery & light movement.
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
                actionLabelDe = if (sleepSummary.deficitHours >= 1.5) "Schlaf eintragen" else "Locker trainieren",
                quickAction = if (sleepSummary.deficitHours >= 1.5) {
                    CoachQuickAction.LOG_SLEEP
                } else {
                    CoachQuickAction.START_LIGHT_WORKOUT
                }
            )
        }

        // 3. Protein coverage lagging behind calorie intake (or after a workout burn).
        val proteinTarget = targets?.proteinGrams ?: 0
        if (proteinTarget > 0) {
            val proteinRatio = consumedProteinG / proteinTarget.toDouble()
            val kcalRatio = if (targets != null && targets.kcal > 0) consumedKcal.toDouble() / targets.kcal else 0.0
            if ((kcalRatio >= 0.5 && proteinRatio < 0.45) || (burnedKcalToday >= 150 && proteinRatio < 0.6)) {
                val missingProtein = (proteinTarget - consumedProteinG.roundToInt()).coerceAtLeast(10)
                return CoachAdvice(
                    priority = CoachPriority.PROTEIN_BOOST,
                    badgeDe = "Protein-Boost",
                    headlineDe = "Noch ~$missingProtein g Eiweiß offen",
                    reasonDe = if (burnedKcalToday > 0) {
                        "Du hast heute ~$burnedKcalToday kcal im Training verbrannt – eine proteinreiche Mahlzeit (z. B. Magerquark-Bowl) unterstützt deine Regeneration."
                    } else {
                        "Deine Kalorien laufen gut, aber beim Eiweiß liegst du noch hinter deinem Ziel ($proteinTarget g)."
                    },
                    actionLabelDe = "Protein-Mahlzeit loggen",
                    quickAction = CoachQuickAction.LOG_PROTEIN_MEAL
                )
            }
        }

        // 4. Rested and energized -> PR-ready workout push!
        if (!sleepSummary.needsMoreSleep && latestRecovery != null && latestRecovery.energy >= 4 && latestRecovery.soreness <= 2) {
            return CoachAdvice(
                priority = CoachPriority.PR_READY,
                badgeDe = "PR-Bereit",
                headlineDe = "Top-Energie für Bestleistungen",
                reasonDe = "Schlaf, Stress und Energie sind im grünen Bereich (${workoutStreak.completedDaysThisWeek}/${workoutStreak.weeklyTargetDays} Trainings diese Woche).",
                actionLabelDe = "Live-Training starten",
                quickAction = CoachQuickAction.START_WORKOUT
            )
        }

        // 5. Balanced default student day
        val workoutsRemaining = (workoutStreak.weeklyTargetDays - workoutStreak.completedDaysThisWeek).coerceAtLeast(0)
        return CoachAdvice(
            priority = CoachPriority.BALANCED,
            badgeDe = "Tages-Balance",
            headlineDe = if (workoutsRemaining > 0) "Noch $workoutsRemaining Training(s) bis Wochenziel" else "Wochenziel erreicht!",
            reasonDe = "Starte eine Live-Session mit Echtzeit-Kalorienbilanz oder einen fokussierten Lernblock.",
            actionLabelDe = if (workoutsRemaining > 0) "Live-Training starten" else "Pomodoro starten",
            quickAction = if (workoutsRemaining > 0) CoachQuickAction.START_WORKOUT else CoachQuickAction.START_POMODORO
        )
    }
}
