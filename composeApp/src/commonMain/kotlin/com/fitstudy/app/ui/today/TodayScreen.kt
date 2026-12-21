package com.fitstudy.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.OverviewPeriod
import com.fitstudy.app.ui.components.formatDateDe
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.shared.domain.dashboard.StreakStatus
import kotlin.math.roundToInt

@Composable
fun TodayScreen(
    uiState: FitStudyUiState,
    onAddWater: (Int) -> Unit,
    onSelectPeriod: (OverviewPeriod) -> Unit,
    onNavigateToStudy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = uiState.dashboardSummary
    val targets = summary?.targets
    val consumed = summary?.consumedMacros
    val waterMl = summary?.waterMl ?: 0
    val waterTargetMl = targets?.waterMl ?: 2500

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Heute · ${formatDateDe(summary?.date ?: uiState.today)}",
            style = MaterialTheme.typography.headlineMedium
        )

        // Kalorien & Makros
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Kalorien & Makros", style = MaterialTheme.typography.titleMedium)
                val kcalVal = consumed?.kcal ?: 0
                val kcalGoal = targets?.kcal ?: 2200
                val kcalProgress = (kcalVal.toFloat() / maxOf(1, kcalGoal)).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("$kcalVal kcal", style = MaterialTheme.typography.titleLarge)
                    Text("Ziel: $kcalGoal kcal", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LinearProgressIndicator(progress = { kcalProgress }, modifier = Modifier.fillMaxWidth())

                MacroProgressRow(
                    label = "Eiweiß",
                    currentG = consumed?.proteinGrams ?: 0.0,
                    targetG = targets?.proteinGrams ?: 130
                )
                MacroProgressRow(
                    label = "Kohlenhydrate",
                    currentG = consumed?.carbsGrams ?: 0.0,
                    targetG = targets?.carbsGrams ?: 240
                )
                MacroProgressRow(
                    label = "Fett",
                    currentG = consumed?.fatGrams ?: 0.0,
                    targetG = targets?.fatGrams ?: 70
                )
                if (targets?.wasClampedForSafety == true) {
                    Text(
                        text = "Sicherheitshinweis: Kalorienziel wurde auf das gesunde Mindestniveau begrenzt.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }

        // Wasser
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Wasser", style = MaterialTheme.typography.titleMedium)
                    Text("$waterMl / $waterTargetMl ml", style = MaterialTheme.typography.titleMedium)
                }
                LinearProgressIndicator(
                    progress = { (waterMl.toFloat() / maxOf(1, waterTargetMl)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onAddWater(250) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("+250 ml")
                    }
                    OutlinedButton(
                        onClick = { onAddWater(500) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("+500 ml")
                    }
                }
            }
        }

        // Faire Wochen-Streaks
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StreakCard(
                title = "Training",
                streak = summary?.workoutStreak,
                detail = "${summary?.workoutsTodayCount ?: 0} heute",
                modifier = Modifier.weight(1f)
            )
            StreakCard(
                title = "Lernen",
                streak = summary?.studyStreak,
                detail = "${summary?.studyMinutesToday ?: 0} Min. heute",
                modifier = Modifier.weight(1f)
            )
        }

        // Schlafdefizit
        summary?.sleepSummary?.let { sleep ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (sleep.needsMoreSleep) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Schlafdefizit (letzte 7 Tage)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Ø ${formatOneDecimalDe(sleep.avgHoursLast7Days)} Std. · Defizit: ${formatOneDecimalDe(sleep.deficitHours)} Std.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = sleep.recommendation,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // Nächste Prüfung
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Nächste Prüfung", style = MaterialTheme.typography.titleMedium)
                val exam = summary?.nextExam
                if (exam == null) {
                    Text(
                        text = "Noch keine Prüfung eingetragen.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onNavigateToStudy) {
                        Text("Prüfung anlegen")
                    }
                } else {
                    Text(
                        text = "${exam.title} · in ${exam.daysRemaining} Tagen (${formatDateDe(exam.examDate)})",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    LinearProgressIndicator(
                        progress = { exam.progressFraction.toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${formatOneDecimalDe(exam.loggedHours)} / ${formatOneDecimalDe(exam.targetHours)} Std. gelernt",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Wochen-/Monatsübersicht
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Übersicht", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OverviewPeriod.entries.forEach { period ->
                        FilterChip(
                            selected = uiState.overviewPeriod == period,
                            onClick = { onSelectPeriod(period) },
                            label = { Text(period.labelDe) }
                        )
                    }
                }
                val overview = uiState.periodOverview
                if (overview != null) {
                    Text(
                        text = "${formatDateDe(overview.startDate)} – ${formatDateDe(overview.endDate)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Trainings: ${overview.totalWorkouts}")
                        Text("Lernzeit: ${overview.totalStudyMinutes} Min.")
                    }
                    Text(
                        text = "Ø pro erfasstem Tag",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Ø ${overview.avgDailyKcal} kcal/Tag")
                        Text("Ø ${overview.avgDailyWaterMl} ml/Tag")
                    }
                    Text("Ø Schlaf: ${formatOneDecimalDe(overview.avgSleepHours)} Std.")
                }
            }
        }
    }
}

@Composable
private fun MacroProgressRow(
    label: String,
    currentG: Double,
    targetG: Int
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "${currentG.roundToInt()} / $targetG g",
                style = MaterialTheme.typography.labelLarge
            )
        }
        LinearProgressIndicator(
            progress = { (currentG.toFloat() / maxOf(1, targetG)).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun StreakCard(
    title: String,
    streak: StreakStatus?,
    detail: String,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "${streak?.currentWeeksStreak ?: 0} Wo. Serie",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "${streak?.completedDaysThisWeek ?: 0}/${streak?.weeklyTargetDays ?: 0} Tage diese Woche",
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                text = "Ruhetage frei: ${streak?.restDaysRemainingThisWeek ?: 0}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}
