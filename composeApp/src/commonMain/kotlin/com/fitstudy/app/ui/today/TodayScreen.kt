package com.fitstudy.app.ui.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.OverviewPeriod
import com.fitstudy.app.ui.components.CircularMetricRing
import com.fitstudy.app.ui.components.CoachHeroCard
import com.fitstudy.app.ui.components.FitStudyIcons
import com.fitstudy.app.ui.components.MacroPillBar
import com.fitstudy.app.ui.components.ProCard
import com.fitstudy.app.ui.components.SectionHeader
import com.fitstudy.app.ui.components.StatTile
import com.fitstudy.app.ui.components.WeeklyActivityBarChart
import com.fitstudy.app.ui.components.formatDateDe
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.domain.dashboard.CoachQuickAction
import com.fitstudy.shared.domain.dashboard.StreakStatus
import com.fitstudy.shared.domain.training.ProgramDayPlan

private enum class ChartMetric(val labelDe: String, val unitDe: String) {
    KCAL("Kalorien", "kcal"),
    BURNED("Verbrannt", "kcal"),
    WORKOUTS("Trainings", "Einheiten")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    uiState: FitStudyUiState,
    onAddWater: (Int) -> Unit,
    onSelectPeriod: (OverviewPeriod) -> Unit,
    onNavigateToAnalytics: () -> Unit,
    onNavigateToTraining: () -> Unit,
    onStartProgramDay: (ProgramDayPlan) -> Unit,
    onCoachAction: (CoachQuickAction) -> Unit = {},
    onStartLiveWorkoutQuick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.fitStudyAccents
    val summary = uiState.dashboardSummary
    val targets = summary?.targets
    val consumed = summary?.consumedMacros
    val waterMl = summary?.waterMl ?: uiState.dailyWaterMl
    val waterTargetMl = targets?.waterMl ?: 2500
    val burnedTotal = (summary?.burnedKcalToday ?: uiState.burnedKcalToday) + uiState.activeWorkoutBurnedKcal
    val consumedKcal = consumed?.kcal ?: uiState.dailyMacros.kcal
    val targetKcal = targets?.kcal ?: 2200
    val netKcal = consumedKcal - burnedTotal

    val activeProgramDetail = uiState.activeProgramDetail
    val nextDayIdx = uiState.profile?.activeProgramNextDayIndex ?: 0
    val nextProgramDay = activeProgramDetail?.days?.getOrNull(nextDayIdx) ?: activeProgramDetail?.days?.firstOrNull()

    var chartMetric by remember { mutableStateOf(ChartMetric.KCAL) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Heute",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = formatDateDe(summary?.date ?: uiState.today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = accents.mutedText
                )
            }
            Button(
                onClick = onStartLiveWorkoutQuick,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(if (uiState.activeWorkout != null) "Live-Session" else "+ Live-Training")
            }
        }

        // Pure-Fitness Smart Coach Hero
        summary?.coachAdvice?.let { advice ->
            CoachHeroCard(
                advice = advice,
                onActionClick = { onCoachAction(advice.quickAction) }
            )
        }

        // Active Verified Workout Program Card
        ProCard(accentBorder = accents.training) {
            if (activeProgramDetail != null && nextProgramDay != null) {
                SectionHeader(
                    title = "Nächstes Training",
                    subtitle = "${activeProgramDetail.program.name} · ${activeProgramDetail.program.location}",
                    icon = FitStudyIcons.Program,
                    accentColor = accents.training
                )
                Text(
                    text = nextProgramDay.dayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${nextProgramDay.exercises.size} Übungen: " +
                        nextProgramDay.exercises.take(3).mapNotNull { it.exercise?.name }.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = accents.mutedText
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onStartProgramDay(nextProgramDay) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Tag starten", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onNavigateToTraining,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Alle Pläne")
                    }
                }
            } else {
                SectionHeader(
                    title = "Verifizierte Trainingspläne",
                    subtitle = "6 wissenschaftlich strukturierte Gym- & Home-Pläne",
                    icon = FitStudyIcons.Program,
                    accentColor = accents.training
                )
                Text(
                    text = "Aktiviere einen Plan (z. B. Push/Pull/Legs, Ganzkörper oder Home-Calisthenics) mit Technik-Skizzen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = accents.mutedText
                )
                OutlinedButton(onClick = onNavigateToTraining, shape = RoundedCornerShape(12.dp)) {
                    Text("Trainingsplan wählen")
                }
            }
        }

        // Energie & Makros Hero Card
        ProCard(accentBorder = accents.nutrition) {
            SectionHeader(
                title = "Energie & Makros",
                subtitle = "Tagesziel: $targetKcal kcal",
                icon = FitStudyIcons.Flame,
                accentColor = accents.nutrition,
                trailing = if (summary?.isAdaptiveTargetActive == true) {
                    {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accents.training.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, accents.training.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "Adaptiv",
                                style = MaterialTheme.typography.labelMedium,
                                color = accents.training,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                } else null
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularMetricRing(
                    progress = consumedKcal.toFloat() / maxOf(1, targetKcal).toFloat(),
                    valueText = "$consumedKcal",
                    labelText = "von $targetKcal kcal",
                    accentColor = accents.nutrition,
                    size = 122.dp,
                    strokeWidth = 11.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = "Verbrannt",
                        value = "~$burnedTotal kcal",
                        sublabel = if (uiState.activeWorkout != null) "inkl. Live-Session" else "Heutige Trainings",
                        accentColor = accents.training,
                        modifier = Modifier.fillMaxWidth()
                    )
                    StatTile(
                        label = "Netto-Bilanz",
                        value = "$netKcal kcal",
                        sublabel = "Gegessen − Verbrannt",
                        accentColor = accents.nutrition,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MacroPillBar(
                    label = "Eiweiß",
                    currentG = consumed?.proteinGrams ?: 0.0,
                    targetG = targets?.proteinGrams ?: 130,
                    accentColor = accents.training,
                    modifier = Modifier.weight(1f)
                )
                MacroPillBar(
                    label = "Kohlenhydrate",
                    currentG = consumed?.carbsGrams ?: 0.0,
                    targetG = targets?.carbsGrams ?: 240,
                    accentColor = accents.nutrition,
                    modifier = Modifier.weight(1f)
                )
                MacroPillBar(
                    label = "Fett",
                    currentG = consumed?.fatGrams ?: 0.0,
                    targetG = targets?.fatGrams ?: 70,
                    accentColor = accents.sleep,
                    modifier = Modifier.weight(1f)
                )
            }

            if (targets?.wasClampedForSafety == true) {
                Text(
                    text = "Sicherheitshinweis: Kalorienziel wurde auf das gesunde Mindestniveau begrenzt.",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.nutrition
                )
            }
        }

        // Hydration Card
        ProCard(accentBorder = accents.water) {
            SectionHeader(
                title = "Hydration",
                subtitle = "$waterMl / $waterTargetMl ml",
                icon = FitStudyIcons.WaterDrop,
                accentColor = accents.water
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularMetricRing(
                    progress = waterMl.toFloat() / maxOf(1, waterTargetMl).toFloat(),
                    valueText = "${((waterMl.toFloat() / maxOf(1, waterTargetMl)) * 100f).toInt().coerceIn(0, 999)}%",
                    labelText = "$waterMl ml",
                    accentColor = accents.water,
                    size = 86.dp,
                    strokeWidth = 9.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onAddWater(250) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("+250 ml")
                        }
                        OutlinedButton(
                            onClick = { onAddWater(500) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("+500 ml")
                        }
                    }
                    Text(
                        text = if (waterMl >= waterTargetMl) "Tagesziel erreicht!" else "Noch ${waterTargetMl - waterMl} ml bis Tagesziel",
                        style = MaterialTheme.typography.labelMedium,
                        color = accents.mutedText
                    )
                }
            }
        }

        // Trainings-Streak & Analyse Check-in Tile
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StreakProCard(
                title = "Training",
                streak = summary?.workoutStreak,
                detail = "${summary?.workoutsTodayCount ?: 0} heute",
                accentColor = accents.training,
                modifier = Modifier.weight(1f)
            )
            ProCard(
                accentBorder = accents.water,
                onClick = onNavigateToAnalytics,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "Analyse & TDEE",
                    style = MaterialTheme.typography.labelLarge,
                    color = accents.mutedText
                )
                Text(
                    text = "Check-in",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = accents.water
                )
                Text(
                    text = "Adaptiver TDEE, Muskelvolumen & KI-Coach",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Öffnen →",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.water,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 7-Tage-Trend Chart (Pure Fitness)
        val bars = summary?.dailyBarsLast7Days.orEmpty()
        if (bars.isNotEmpty()) {
            ProCard {
                SectionHeader(
                    title = "7-Tage-Verlauf",
                    subtitle = "Fitness-Aktivität im Wochenvergleich",
                    icon = FitStudyIcons.Analytics,
                    accentColor = when (chartMetric) {
                        ChartMetric.KCAL -> accents.nutrition
                        ChartMetric.BURNED -> accents.training
                        ChartMetric.WORKOUTS -> accents.water
                    }
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ChartMetric.entries.forEach { metric ->
                        FilterChip(
                            selected = chartMetric == metric,
                            onClick = { chartMetric = metric },
                            label = { Text(metric.labelDe) }
                        )
                    }
                }
                WeeklyActivityBarChart(
                    bars = bars,
                    valueSelector = { bar ->
                        when (chartMetric) {
                            ChartMetric.KCAL -> bar.consumedKcal
                            ChartMetric.BURNED -> bar.burnedKcal
                            ChartMetric.WORKOUTS -> bar.workoutsCount
                        }
                    },
                    accentColor = when (chartMetric) {
                        ChartMetric.KCAL -> accents.nutrition
                        ChartMetric.BURNED -> accents.training
                        ChartMetric.WORKOUTS -> accents.water
                    },
                    unitLabel = chartMetric.unitDe
                )
            }
        }

        // Schlafdefizit
        summary?.sleepSummary?.let { sleep ->
            ProCard(accentBorder = if (sleep.needsMoreSleep) accents.nutrition else accents.sleep) {
                SectionHeader(
                    title = "Schlaf (letzte 7 Tage)",
                    subtitle = "Ø ${formatOneDecimalDe(sleep.avgHoursLast7Days)} Std. · Defizit ${formatOneDecimalDe(sleep.deficitHours)} Std.",
                    icon = FitStudyIcons.Moon,
                    accentColor = if (sleep.needsMoreSleep) accents.nutrition else accents.sleep
                )
                Text(
                    text = sleep.recommendation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Perioden-Übersicht (7 / 30 Tage — rein Fitness)
        ProCard {
            SectionHeader(
                title = "Zeitraum-Übersicht",
                subtitle = uiState.periodOverview?.let { "${formatDateDe(it.startDate)} – ${formatDateDe(it.endDate)}" }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverviewPeriod.entries.forEach { period ->
                    FilterChip(
                        selected = uiState.overviewPeriod == period,
                        onClick = { onSelectPeriod(period) },
                        label = { Text(period.labelDe) }
                    )
                }
            }
            uiState.periodOverview?.let { overview ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = "Trainings",
                        value = "${overview.totalWorkouts}",
                        sublabel = "Einheiten",
                        accentColor = accents.training,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Ø Kalorien",
                        value = "${overview.avgDailyKcal}",
                        sublabel = "kcal / Tag",
                        accentColor = accents.nutrition,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = "Ø Schlaf",
                        value = "${formatOneDecimalDe(overview.avgSleepHours)} h",
                        sublabel = "pro Nacht",
                        accentColor = accents.sleep,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Ø Wasser",
                        value = "${overview.avgDailyWaterMl}",
                        sublabel = "ml / Tag",
                        accentColor = accents.water,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StreakProCard(
    title: String,
    streak: StreakStatus?,
    detail: String,
    accentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.fitStudyAccents
    ProCard(accentBorder = accentColor, modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = accents.mutedText
        )
        Text(
            text = "${streak?.currentWeeksStreak ?: 0} Wo.",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = accentColor
        )
        Text(
            text = "${streak?.completedDaysThisWeek ?: 0}/${streak?.weeklyTargetDays ?: 0} Tage · ${streak?.restDaysRemainingThisWeek ?: 0} frei",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.labelMedium,
            color = accents.mutedText
        )
    }
}
