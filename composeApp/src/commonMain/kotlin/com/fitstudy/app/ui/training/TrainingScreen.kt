package com.fitstudy.app.ui.training

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.components.formatCountdownMmSs
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.domain.training.PrType
import com.fitstudy.shared.domain.training.WorkoutType
import com.fitstudy.shared.ports.TimerKind
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrainingScreen(
    uiState: FitStudyUiState,
    onSelectWorkoutType: (WorkoutType) -> Unit,
    onSearchExercises: (String) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onAddDraftSet: (ExerciseEntity, Double, Int, Boolean) -> Unit,
    onRemoveDraftSet: (Int) -> Unit,
    onSaveWorkout: (String, Int?, Double?, String) -> Unit,
    onStartTimer: (TimerKind, String, Int) -> Unit,
    onPauseTimer: () -> Unit,
    onResumeTimer: () -> Unit,
    onCancelTimer: () -> Unit,
    onSaveRecoveryCheck: (Int, Int, Int, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchInput by remember { mutableStateOf(uiState.exerciseSearchQuery) }
    var selectedExercise by remember { mutableStateOf<ExerciseEntity?>(null) }
    var weightInput by remember { mutableStateOf("60") }
    var repsInput by remember { mutableStateOf("8") }
    var sessionTitle by remember { mutableStateOf("") }
    var durationInput by remember { mutableStateOf("45") }
    var distanceInput by remember { mutableStateOf("") }
    var setInputError by remember { mutableStateOf<String?>(null) }
    var workoutInputError by remember { mutableStateOf<String?>(null) }

    var soreness by remember { mutableFloatStateOf(2f) }
    var stress by remember { mutableFloatStateOf(2f) }
    var energy by remember { mutableFloatStateOf(4f) }

    val activeExercise = selectedExercise ?: uiState.favoriteExercises.firstOrNull() ?: uiState.exerciseCatalog.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Training", style = MaterialTheme.typography.headlineMedium)

        // Trainingsart
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                WorkoutType.STRENGTH,
                WorkoutType.BODYWEIGHT,
                WorkoutType.ENDURANCE_MANUAL
            ).forEach { type ->
                FilterChip(
                    selected = uiState.selectedWorkoutType == type,
                    onClick = { onSelectWorkoutType(type) },
                    label = { Text(FitStudyRootStateHolder.workoutTypeLabel(type)) }
                )
            }
        }

        // Timer (Warm-up / Satzpause)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Warm-up- & Satzpausen-Timer", style = MaterialTheme.typography.titleMedium)
                val timer = uiState.activeTimer
                if (timer != null) {
                    val isPomodoroTimer = timer.kind == TimerKind.STUDY_POMODORO_FOCUS ||
                        timer.kind == TimerKind.STUDY_POMODORO_BREAK
                    val prefix = if (isPomodoroTimer) "Aktiver Lern-Timer: " else ""
                    Text(
                        text = "$prefix${timer.label}: ${formatCountdownMmSs(uiState.activeTimerRemainingSeconds)}",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (timer.pausedRemainingSeconds == null) {
                            OutlinedButton(onClick = onPauseTimer) { Text("Pause") }
                        } else {
                            Button(onClick = onResumeTimer) { Text("Weiter") }
                        }
                        OutlinedButton(onClick = onCancelTimer) { Text("Stopp") }
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(onClick = { onStartTimer(TimerKind.WORKOUT_WARMUP, "Warm-up", 300) }) {
                            Text("Warm-up 5m")
                        }
                        OutlinedButton(onClick = { onStartTimer(TimerKind.WORKOUT_REST, "Satzpause", 90) }) {
                            Text("Pause 90s")
                        }
                        OutlinedButton(onClick = { onStartTimer(TimerKind.WORKOUT_REST, "Satzpause", 180) }) {
                            Text("Pause 3m")
                        }
                    }
                }
            }
        }

        // Satz erfassen + Progression Feedback
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Aktuelle Übung: ${activeExercise?.name ?: "Keine ausgewählt"}",
                    style = MaterialTheme.typography.titleMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = {
                            weightInput = it
                            setInputError = null
                        },
                        label = { Text("Gewicht (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = repsInput,
                        onValueChange = {
                            repsInput = it
                            setInputError = null
                        },
                        label = { Text("Wdh.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                setInputError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            val ex = activeExercise
                            val weight = parseDoubleDe(weightInput)
                            val reps = parseIntSafe(repsInput)
                            when {
                                ex == null -> setInputError = "Bitte wähle zuerst eine Übung aus."
                                weight == null || weight < 0.0 -> setInputError = "Bitte ein gültiges Gewicht (>= 0 kg) eingeben."
                                reps == null || reps <= 0 -> setInputError = "Bitte gültige Wiederholungen (> 0) eingeben."
                                else -> {
                                    setInputError = null
                                    onAddDraftSet(ex, weight, reps, false)
                                }
                            }
                        }
                    ) {
                        Text("+ Arbeitssatz")
                    }
                    OutlinedButton(
                        onClick = {
                            val ex = activeExercise
                            val weight = parseDoubleDe(weightInput)
                            val reps = parseIntSafe(repsInput)
                            when {
                                ex == null -> setInputError = "Bitte wähle zuerst eine Übung aus."
                                weight == null || weight < 0.0 -> setInputError = "Bitte ein gültiges Gewicht (>= 0 kg) eingeben."
                                reps == null || reps <= 0 -> setInputError = "Bitte gültige Wiederholungen (> 0) eingeben."
                                else -> {
                                    setInputError = null
                                    onAddDraftSet(ex, weight, reps, true)
                                }
                            }
                        }
                    ) {
                        Text("+ Warm-up")
                    }
                }

                uiState.draftSets.forEachIndexed { index, draft ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${index + 1}. ${draft.exerciseName}: ${formatOneDecimalDe(draft.weightKg)} kg × ${draft.reps}" +
                                if (draft.isWarmup) " (Warm-up)" else ""
                        )
                        TextButton(onClick = { onRemoveDraftSet(index) }) { Text("Entfernen") }
                    }
                }

                uiState.lastProgressionFeedback?.let { fb ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (fb.isPlateauDetected) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Volumen: ${formatOneDecimalDe(fb.totalVolumeKg)} kg · Gesch. 1RM: ${formatOneDecimalDe(fb.bestEstimated1RmKg)} kg",
                                style = MaterialTheme.typography.labelLarge
                            )
                            if (fb.newPrTypes.isNotEmpty()) {
                                Text(
                                    text = "Neuer Rekord (PR): ${fb.newPrTypes.joinToString { prTypeLabelDe(it) }}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            fb.plateauHint?.let {
                                Text(text = it, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sessionTitle,
                        onValueChange = { sessionTitle = it },
                        label = { Text("Titel (optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = durationInput,
                        onValueChange = { durationInput = it },
                        label = { Text("Min.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(0.5f)
                    )
                }
                if (uiState.selectedWorkoutType == WorkoutType.ENDURANCE_MANUAL) {
                    OutlinedTextField(
                        value = distanceInput,
                        onValueChange = { distanceInput = it },
                        label = { Text("Distanz (km)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                workoutInputError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                Button(
                    onClick = {
                        val duration = if (durationInput.isBlank()) {
                            null
                        } else {
                            parseIntSafe(durationInput)?.takeIf { it >= 0 }
                        }
                        if (durationInput.isNotBlank() && duration == null) {
                            workoutInputError = "Bitte eine gültige Dauer in Minuten (>= 0) eingeben."
                            return@Button
                        }
                        val isEndurance = uiState.selectedWorkoutType == WorkoutType.ENDURANCE_MANUAL
                        val distance = if (isEndurance && distanceInput.isNotBlank()) {
                            parseDoubleDe(distanceInput)?.takeIf { it >= 0.0 }
                        } else {
                            null
                        }
                        if (isEndurance && distanceInput.isNotBlank() && distance == null) {
                            workoutInputError = "Bitte eine gültige Distanz in km (>= 0) eingeben."
                            return@Button
                        }
                        workoutInputError = null
                        onSaveWorkout(sessionTitle, duration, distance, "")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Training speichern")
                }
            }
        }

        // Übungssuche & Favoriten
        OutlinedTextField(
            value = searchInput,
            onValueChange = {
                searchInput = it
                onSearchExercises(it)
            },
            label = { Text("Übungen suchen (Offline-Katalog)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (uiState.favoriteExercises.isNotEmpty()) {
            Text("Favoriten", style = MaterialTheme.typography.titleMedium)
            uiState.favoriteExercises.take(5).forEach { fav ->
                ExerciseRow(
                    exercise = fav,
                    isSelected = activeExercise?.id == fav.id,
                    onSelect = { selectedExercise = fav },
                    onToggleFavorite = { onToggleFavorite(fav.id) }
                )
            }
        }
        Text("Katalog (${uiState.exerciseCatalog.size})", style = MaterialTheme.typography.titleMedium)
        uiState.exerciseCatalog.take(10).forEach { exercise ->
            ExerciseRow(
                exercise = exercise,
                isSelected = activeExercise?.id == exercise.id,
                onSelect = { selectedExercise = exercise },
                onToggleFavorite = { onToggleFavorite(exercise.id) }
            )
        }

        // Erholungs-Check (1–5)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Erholungs-Check (1–5)", style = MaterialTheme.typography.titleMedium)
                Text("Muskelkater: ${soreness.roundToInt()} / 5")
                Slider(value = soreness, onValueChange = { soreness = it }, valueRange = 1f..5f, steps = 3)
                Text("Stress: ${stress.roundToInt()} / 5")
                Slider(value = stress, onValueChange = { stress = it }, valueRange = 1f..5f, steps = 3)
                Text("Energie: ${energy.roundToInt()} / 5")
                Slider(value = energy, onValueChange = { energy = it }, valueRange = 1f..5f, steps = 3)
                OutlinedButton(
                    onClick = {
                        onSaveRecoveryCheck(
                            soreness.roundToInt(),
                            stress.roundToInt(),
                            energy.roundToInt(),
                            ""
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Check speichern & Empfehlung anzeigen")
                }
                uiState.lastRecoveryHint?.let { hint ->
                    Text(hint.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}

private fun prTypeLabelDe(type: PrType): String = when (type) {
    PrType.MAX_WEIGHT -> "Höchstgewicht"
    PrType.MAX_REPS -> "Meiste Wdh."
    PrType.MAX_VOLUME -> "Höchstes Volumen"
    PrType.BEST_ESTIMATED_1RM -> "Bestes gesch. 1RM"
}

@Composable
private fun ExerciseRow(
    exercise: ExerciseEntity,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(exercise.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = "${exercise.primaryMuscle} · ${exercise.equipment}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row {
                TextButton(onClick = onToggleFavorite) {
                    Text(if (exercise.isFavorite) "★" else "☆")
                }
                TextButton(onClick = onSelect) {
                    Text("Wählen")
                }
            }
        }
    }
}
