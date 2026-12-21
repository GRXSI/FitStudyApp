package com.fitstudy.shared.domain.dashboard

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

private const val DAYS_PER_WEEK = 7

/**
 * Snapshot of a user's weekly consistency streak using ISO weeks (Monday–Sunday)
 * and planned rest days so scheduled rest never breaks an active streak.
 */
data class StreakStatus(
    val currentWeeksStreak: Int,
    val completedDaysThisWeek: Int,
    val weeklyTargetDays: Int,
    val restDaysRemainingThisWeek: Int,
    val weeklyRestBudget: Int = DAYS_PER_WEEK - weeklyTargetDays
)

/**
 * Evaluates fair weekly streaks where only missed targets break consistency.
 */
object StreakEngine {

    fun evaluateWeeklyStreak(
        activityDates: Set<LocalDate>,
        weeklyTargetDays: Int,
        today: LocalDate
    ): StreakStatus {
        require(weeklyTargetDays in 1..DAYS_PER_WEEK) {
            "weeklyTargetDays must be in 1..$DAYS_PER_WEEK, got $weeklyTargetDays"
        }

        val dayIndexInWeek = today.dayOfWeek.isoDayNumber
        val weekStart = today.minus(dayIndexInWeek - 1, DateTimeUnit.DAY)
        val daysRemainingInWeek = DAYS_PER_WEEK - dayIndexInWeek

        val eligibleDates = activityDates.filterTo(HashSet()) { it <= today }
        val completedDaysThisWeek = eligibleDates.count { it in weekStart..today }
        val neededMore = maxOf(0, weeklyTargetDays - completedDaysThisWeek)
        val restDaysRemainingThisWeek = maxOf(0, daysRemainingInWeek - neededMore)
        val weeklyRestBudget = DAYS_PER_WEEK - weeklyTargetDays

        val currentWeekAchieved = completedDaysThisWeek >= weeklyTargetDays
        val currentWeekStillPossible = daysRemainingInWeek >= neededMore

        if (!currentWeekAchieved && !currentWeekStillPossible) {
            return StreakStatus(
                currentWeeksStreak = 0,
                completedDaysThisWeek = completedDaysThisWeek,
                weeklyTargetDays = weeklyTargetDays,
                restDaysRemainingThisWeek = restDaysRemainingThisWeek,
                weeklyRestBudget = weeklyRestBudget
            )
        }

        var pastStreak = 0
        var checkWeekStart = weekStart.minus(DAYS_PER_WEEK, DateTimeUnit.DAY)
        while (eligibleDates.isNotEmpty()) {
            val checkWeekEnd = checkWeekStart.plus(DAYS_PER_WEEK - 1, DateTimeUnit.DAY)
            val completedInPastWeek = eligibleDates.count { it in checkWeekStart..checkWeekEnd }
            if (completedInPastWeek < weeklyTargetDays) {
                break
            }
            pastStreak++
            checkWeekStart = checkWeekStart.minus(DAYS_PER_WEEK, DateTimeUnit.DAY)
        }

        val totalStreak = pastStreak + if (currentWeekAchieved) 1 else 0
        return StreakStatus(
            currentWeeksStreak = totalStreak,
            completedDaysThisWeek = completedDaysThisWeek,
            weeklyTargetDays = weeklyTargetDays,
            restDaysRemainingThisWeek = restDaysRemainingThisWeek,
            weeklyRestBudget = weeklyRestBudget
        )
    }
}
