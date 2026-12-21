package com.fitstudy.shared.domain.body

import com.fitstudy.shared.db.SleepEntryEntity
import kotlin.math.roundToInt

data class SleepDebtSummary(
    val avgHoursLast7Days: Double,
    val deficitHours: Double,
    val needsMoreSleep: Boolean,
    val recommendation: String
)

object SleepDebtCalculator {

    private const val MAX_WINDOW_NIGHTS = 7
    private const val MINUTES_PER_HOUR = 60.0
    private const val DEFICIT_THRESHOLD_HOURS = 0.5

    fun calculateDebt(
        entries: List<SleepEntryEntity>,
        targetHoursPerNight: Double
    ): SleepDebtSummary {
        require(targetHoursPerNight.isFinite() && targetHoursPerNight > 0.0) {
            "targetHoursPerNight must be finite and > 0.0, got $targetHoursPerNight"
        }

        val validEntries = entries.filter { it.durationMinutes >= 0 }
        if (validEntries.isEmpty()) {
            return SleepDebtSummary(
                avgHoursLast7Days = 0.0,
                deficitHours = 0.0,
                needsMoreSleep = false,
                recommendation = "Noch keine Schlafdaten erfasst. Trage deinen Schlaf manuell ein, um dein Schlafdefizit zu verfolgen."
            )
        }

        val recentNightsMinutes = validEntries
            .groupBy { it.dateIso }
            .entries
            .sortedByDescending { it.key }
            .take(MAX_WINDOW_NIGHTS)
            .map { (_, dayEntries) -> dayEntries.sumOf { it.durationMinutes } }

        val avgHours = recentNightsMinutes
            .sumOf { it / MINUTES_PER_HOUR } / recentNightsMinutes.size

        val deficitHours = maxOf(0.0, targetHoursPerNight - avgHours)
        val needsMoreSleep = deficitHours >= DEFICIT_THRESHOLD_HOURS

        val recommendation = when {
            needsMoreSleep ->
                "Du hast im Schnitt ein Schlafdefizit von ${formatOneDecimal(deficitHours)} Std. pro Nacht. Plane heute Abend früheres Zubettgehen ein."
            deficitHours > 0.0 ->
                "Fast am Ziel: Dein Durchschnitt liegt bei ${formatOneDecimal(avgHours)} Std. (Ziel: ${formatOneDecimal(targetHoursPerNight)} Std.)."
            else ->
                "Sehr gut! Mit durchschnittlich ${formatOneDecimal(avgHours)} Std. Schlaf erreichst du dein Ziel."
        }

        return SleepDebtSummary(
            avgHoursLast7Days = avgHours,
            deficitHours = deficitHours,
            needsMoreSleep = needsMoreSleep,
            recommendation = recommendation
        )
    }

    private fun formatOneDecimal(value: Double): String {
        val tenths = (value * 10.0).roundToInt()
        return "${tenths / 10},${tenths % 10}"
    }
}
