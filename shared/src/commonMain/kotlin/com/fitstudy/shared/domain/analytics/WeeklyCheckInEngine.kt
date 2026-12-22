package com.fitstudy.shared.domain.analytics

import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

data class WeeklyCheckInSummary(
    val weekEndDate: LocalDate,
    val avgDailyKcal: Int,
    val proteinHitDays: Int,
    val workoutsCompleted: Int,
    val weeklyWorkoutTarget: Int,
    val avgSleepHours: Double,
    val muscleGroupSets: Map<String, Int>,
    val adaptiveTdee: AdaptiveTdeeEvaluation,
    val actionPlanDe: List<String>
)

/**
 * UltraFit360-inspired Weekly Check-in & 3-Point Action Plan engine (100 % offline deterministic).
 */
object WeeklyCheckInEngine {

    fun build(
        weekEndDate: LocalDate,
        avgDailyKcal: Int,
        proteinHitDays: Int,
        workoutsCompleted: Int,
        weeklyWorkoutTarget: Int,
        avgSleepHours: Double,
        sleepTargetHours: Double,
        muscleGroupSets: Map<String, Int>,
        adaptiveTdee: AdaptiveTdeeEvaluation
    ): WeeklyCheckInSummary {
        val actions = mutableListOf<String>()

        when (adaptiveTdee) {
            is AdaptiveTdeeEvaluation.Ready -> {
                if (adaptiveTdee.deltaKcal != 0) {
                    val sign = if (adaptiveTdee.deltaKcal > 0) "+" else ""
                    actions.add("Kalorienziel anpassen: $sign${adaptiveTdee.deltaKcal} kcal → ${adaptiveTdee.recommendedTargetKcal} kcal/Tag (gesch. TDEE ~${adaptiveTdee.estimatedTdeeKcal} kcal).")
                } else {
                    actions.add("Kalorienziel stabil bei ${adaptiveTdee.currentTargetKcal} kcal/Tag halten – Gewichtstrend liegt im Zielkorridor.")
                }
            }
            is AdaptiveTdeeEvaluation.InsufficientData -> {
                actions.add("Nächste Woche regelmäßig wiegen & Mahlzeiten loggen, damit dein adaptiver TDEE berechnet werden kann.")
            }
        }

        if (proteinHitDays < 5) {
            actions.add("Eiweiß-Fokus: Du hast an $proteinHitDays/7 Tagen dein Proteinziel erreicht – plane pro Hauptmahlzeit mind. 30–40 g Eiweiß (z. B. Shish Taouk, Magerquark, Linsen/Eier).")
        } else {
            actions.add("Starke Protein-Konstanz ($proteinHitDays/7 Tage) – genau so weitermachen!")
        }

        if (avgSleepHours in 0.1..(sleepTargetHours - 0.8)) {
            val avgRounded = ((avgSleepHours * 10.0).roundToInt() / 10.0)
            actions.add("Regeneration priorisieren: Ø $avgRounded Std. Schlaf liegt unter deinem Ziel – versuche 30–45 Min. früher ins Bett zu gehen.")
        } else if (workoutsCompleted < weeklyWorkoutTarget) {
            actions.add("Trainings-Konstanz: $workoutsCompleted/$weeklyWorkoutTarget Einheiten geschafft – plane deine nächsten ${weeklyWorkoutTarget - workoutsCompleted} Sessions fest im Wochenplan ein.")
        } else {
            val weakest = muscleGroupSets.entries.minByOrNull { it.value }
            if (weakest != null && weakest.value < 4) {
                actions.add("Muskel-Balance: ${weakest.key} hatte diese Woche erst ${weakest.value} Arbeitssätze – nächste Woche 2–3 Extrasätze einbauen.")
            } else {
                actions.add("Top Trainingswoche ($workoutsCompleted/$weeklyWorkoutTarget Einheiten) – steigere bei deinen Hauptübungen das Gewicht um +2,5 kg oder +1 Wdh.")
            }
        }

        return WeeklyCheckInSummary(
            weekEndDate = weekEndDate,
            avgDailyKcal = avgDailyKcal,
            proteinHitDays = proteinHitDays,
            workoutsCompleted = workoutsCompleted,
            weeklyWorkoutTarget = weeklyWorkoutTarget,
            avgSleepHours = avgSleepHours,
            muscleGroupSets = muscleGroupSets,
            adaptiveTdee = adaptiveTdee,
            actionPlanDe = actions.take(3)
        )
    }

    fun normalizeMuscleBucket(rawMuscle: String): String {
        val m = rawMuscle.lowercase()
        return when {
            m.contains("brust") -> "Brust"
            m.contains("rücken") || m.contains("lat") || m.contains("wirbel") -> "Rücken"
            m.contains("bein") || m.contains("quad") || m.contains("gesäß") || m.contains("wade") || m.contains("hüfte") -> "Beine & Gesäß"
            m.contains("schulter") -> "Schultern"
            m.contains("bizeps") || m.contains("trizeps") || m.contains("arm") -> "Arme"
            m.contains("rumpf") || m.contains("core") || m.contains("bauch") -> "Core"
            m.contains("herz") || m.contains("ausdauer") || m.contains("ganzkörper") -> "Ausdauer"
            else -> "Sonstige"
        }
    }
}
