package com.fitstudy.app.ui.training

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.components.ExercisePreviewSheetContent
import com.fitstudy.app.ui.components.FitStudyIcons
import com.fitstudy.app.ui.components.ProCard
import com.fitstudy.app.ui.components.SectionHeader
import com.fitstudy.app.ui.components.StatTile
import com.fitstudy.app.ui.components.formatCountdownMmSs
import com.fitstudy.app.ui.components.formatElapsedHhMmSs
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.domain.training.PrType
import com.fitstudy.shared.domain.training.ProgramDayPlan
import com.fitstudy.shared.domain.training.WorkoutType
import com.fitstudy.shared.ports.TimerKind
import kotlin.math.roundToInt

private enum class ProgramEnvFilter(val labelDe: String, val envKey: String?) {
    ALL("Alle", null),
    GYM("Gym", "GYM"),
    HOME("Home", "HOME")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TrainingScreen(
    uiState: FitStudyUiState,
    onSelectWorkoutType: (WorkoutType) -> Unit,
    onStartLiveWorkout: (WorkoutType, String) -> Unit,
    onPauseLiveWorkout: () -> Unit,
    onResumeLiveWorkout: () -> Unit,
    onFinishLiveWorkout: (String?, Double?, String) -> Unit,
    onDiscardLiveWorkout: () -> Unit,
    onOpenPoseCounter: () -> Unit,
    onSelectProgram: (String) -> Unit,
    onActivateProgram: (String) -> Unit,
    onStartProgramDay: (ProgramDayPlan) -> Unit,
    onFindSwapCandidates: suspend (Long) -> List<ExerciseEntity>,
    onSwapLiveQueueExercise: (Int, ExerciseEntity) -> Unit,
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
    val accents = MaterialTheme.fitStudyAccents
    var searchInput by remember { mutableStateOf(uiState.exerciseSearchQuery) }
    var selectedExercise by remember { mutableStateOf<ExerciseEntity?>(null) }
    var previewExercise by remember { mutableStateOf<ExerciseEntity?>(null) }
    var swapQueueRequest by remember { mutableStateOf<Pair<Int, ExerciseEntity>?>(null) }
    var swapCandidates by remember { mutableStateOf<List<ExerciseEntity>>(emptyList()) }
    var envFilter by remember { mutableStateOf(ProgramEnvFilter.ALL) }

    var weightInput by remember { mutableStateOf("60") }
    var repsInput by remember { mutableStateOf("8") }
    var sessionTitle by remember { mutableStateOf("") }
    var distanceInput by remember { mutableStateOf("") }
    var distanceInputError by remember { mutableStateOf<String?>(null) }
    var setInputError by remember { mutableStateOf<String?>(null) }
    var showManualLogSheet by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    var soreness by remember { mutableFloatStateOf(2f) }
    var stress by remember { mutableFloatStateOf(2f) }
    var energy by remember { mutableFloatStateOf(4f) }

    LaunchedEffect(swapQueueRequest) {
        val req = swapQueueRequest
        swapCandidates = if (req != null) {
            onFindSwapCandidates(req.second.id)
        } else {
            emptyList()
        }
    }

    val activeExercise = selectedExercise
        ?: uiState.liveSessionQueue.firstOrNull()?.exercise
        ?: uiState.favoriteExercises.firstOrNull()
        ?: uiState.exerciseCatalog.firstOrNull()
    val activeWorkout = uiState.activeWorkout
    val eatenTodayKcal = uiState.dailyMacros.kcal
    val totalBurnedWithLive = uiState.burnedKcalToday + uiState.activeWorkoutBurnedKcal
    val netTodayKcal = eatenTodayKcal - totalBurnedWithLive
    val targetKcal = uiState.dashboardSummary?.targets?.kcal ?: 2200

    val filteredPrograms = remember(uiState.workoutPrograms, envFilter) {
        if (envFilter.envKey == null) uiState.workoutPrograms
        else uiState.workoutPrograms.filter { it.location.equals(envFilter.envKey, ignoreCase = true) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Pose AI Counter Quick Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Training", style = MaterialTheme.typography.headlineLarge)
                Text(
                    text = "Pläne · Technik-Skizzen · Live-Session · KI-Zähler",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.mutedText
                )
            }
            OutlinedButton(
                onClick = onOpenPoseCounter,
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = FitStudyIcons.PoseAi,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = accents.training
                )
                Spacer(Modifier.width(6.dp))
                Text("KI-Zähler")
            }
        }

        // LIVE WORKOUT HERO CARD
        ProCard(accentBorder = accents.training) {
            if (activeWorkout == null) {
                SectionHeader(
                    title = "Live-Trainingssession starten",
                    subtitle = "Echtzeit-Dauer, verbrannte Kalorien & Tagesbilanz",
                    icon = FitStudyIcons.Play,
                    accentColor = accents.training
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        WorkoutType.STRENGTH,
                        WorkoutType.BODYWEIGHT,
                        WorkoutType.ENDURANCE_MANUAL,
                        WorkoutType.MOBILITY
                    ).forEach { type ->
                        FilterChip(
                            selected = uiState.selectedWorkoutType == type,
                            onClick = { onSelectWorkoutType(type) },
                            label = { Text(FitStudyRootStateHolder.workoutTypeLabel(type)) }
                        )
                    }
                }
                OutlinedTextField(
                    value = sessionTitle,
                    onValueChange = { sessionTitle = it },
                    label = { Text("Session-Name (optional, z. B. Push-Day)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onStartLiveWorkout(uiState.selectedWorkoutType, sessionTitle) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(FitStudyIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Freies Training starten", fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenPoseCounter,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("KI-Rep-Zähler")
                    }
                    OutlinedButton(
                        onClick = { showManualLogSheet = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Nachträglich loggen")
                    }
                }
            } else {
                // ACTIVE LIVE SESSION VIEW
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeWorkout.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = FitStudyRootStateHolder.workoutTypeLabel(activeWorkout.workoutType),
                            style = MaterialTheme.typography.labelMedium,
                            color = accents.mutedText
                        )
                    }
                    Surface(
                        color = (if (activeWorkout.isPaused) accents.nutrition else accents.training).copy(alpha = 0.2f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (activeWorkout.isPaused) "PAUSIERT" else "LIVE",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (activeWorkout.isPaused) accents.nutrition else accents.training,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = formatElapsedHhMmSs(uiState.activeWorkoutElapsedSeconds),
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accents.training
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = "Verbrannt",
                        value = "~${uiState.activeWorkoutBurnedKcal}",
                        sublabel = "kcal (Session)",
                        accentColor = accents.training,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Gegessen",
                        value = "$eatenTodayKcal",
                        sublabel = "Ziel $targetKcal",
                        accentColor = accents.nutrition,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Netto",
                        value = "$netTodayKcal",
                        sublabel = "kcal heute",
                        accentColor = accents.water,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Live Program Queue with Ephemeral 1-Tap Swap + Sketch Preview
                if (uiState.liveSessionQueue.isNotEmpty()) {
                    Text(
                        text = "Geplante Übungen (Tausch gilt nur für heute)",
                        style = MaterialTheme.typography.labelLarge,
                        color = accents.training
                    )
                    uiState.liveSessionQueue.forEachIndexed { idx, item ->
                        val ex = item.exercise
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = if (activeExercise?.id == ex?.id) BorderStroke(1.dp, accents.training) else null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${idx + 1}. ${ex?.name ?: item.spec.exerciseCanonicalId}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${item.spec.targetSets} × ${item.spec.repRange} · Pause ${item.spec.restSeconds}s",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accents.mutedText
                                    )
                                }
                                if (ex != null) {
                                    Row {
                                        TextButton(onClick = { previewExercise = ex }) { Text("Skizze") }
                                        TextButton(onClick = { swapQueueRequest = idx to ex }) { Text("Tauschen") }
                                        TextButton(onClick = { selectedExercise = ex }) {
                                            Text(if (activeExercise?.id == ex.id) "Aktiv" else "Wählen")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (activeWorkout.workoutType == WorkoutType.ENDURANCE_MANUAL) {
                    OutlinedTextField(
                        value = distanceInput,
                        onValueChange = {
                            distanceInput = it
                            distanceInputError = null
                        },
                        label = { Text("Distanz (km, optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    distanceInputError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeWorkout.isPaused) {
                        Button(
                            onClick = onResumeLiveWorkout,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Weiter") }
                    } else {
                        OutlinedButton(
                            onClick = onPauseLiveWorkout,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Pause") }
                    }
                    Button(
                        onClick = {
                            val isEndurance = activeWorkout.workoutType == WorkoutType.ENDURANCE_MANUAL
                            val parsedDist = if (isEndurance && distanceInput.isNotBlank()) {
                                parseDoubleDe(distanceInput)?.takeIf { it >= 0.0 }
                            } else {
                                null
                            }
                            if (isEndurance && distanceInput.isNotBlank() && parsedDist == null) {
                                distanceInputError = "Bitte eine gültige Distanz (>= 0 km) eingeben."
                                return@Button
                            }
                            distanceInputError = null
                            onFinishLiveWorkout(sessionTitle.ifBlank { null }, parsedDist, "")
                            sessionTitle = ""
                            distanceInput = ""
                        },
                        modifier = Modifier.weight(1.4f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Beenden & Speichern", fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onOpenPoseCounter, shape = RoundedCornerShape(12.dp)) {
                        Text("KI-Rep-Zähler starten")
                    }
                    TextButton(onClick = { showDiscardDialog = true }) {
                        Text("Verwerfen", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // VERIFIZIERTE TRAININGSPLÄNE (GYM & HOME)
        if (uiState.workoutPrograms.isNotEmpty()) {
            ProCard(accentBorder = accents.water) {
                SectionHeader(
                    title = "Verifizierte Trainingspläne (${filteredPrograms.size})",
                    subtitle = "Mit animierter 2-Phasen-Technik-Skizze pro Übung",
                    icon = FitStudyIcons.Program,
                    accentColor = accents.water
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProgramEnvFilter.entries.forEach { f ->
                        FilterChip(
                            selected = envFilter == f,
                            onClick = { envFilter = f },
                            label = { Text(f.labelDe) }
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredPrograms.forEach { prog ->
                        val isSelected = uiState.selectedProgramDetail?.program?.id == prog.id
                        val isActive = uiState.profile?.activeProgramId == prog.id
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectProgram(prog.id) },
                            label = {
                                Text(
                                    (if (isActive) "★ " else "") + "${prog.name} (${prog.daysPerWeek}×/Wo.)"
                                )
                            }
                        )
                    }
                }

                uiState.selectedProgramDetail?.let { detail ->
                    val prog = detail.program
                    val isActive = uiState.profile?.activeProgramId == prog.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = prog.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${prog.location} · ${prog.level} · ${prog.daysPerWeek} Tage/Woche",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accents.water
                                    )
                                }
                                if (isActive) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = accents.training.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = "Aktiv",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = accents.training,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                } else {
                                    Button(
                                        onClick = { onActivateProgram(prog.id) },
                                        shape = RoundedCornerShape(10.dp)
                                    ) { Text("Aktivieren") }
                                }
                            }
                            Text(prog.description, style = MaterialTheme.typography.bodySmall)
                            detail.days.forEach { day ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = day.dayTitle,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Button(
                                                onClick = { onStartProgramDay(day) },
                                                shape = RoundedCornerShape(10.dp)
                                            ) { Text("Starten") }
                                        }
                                        day.exercises.forEach { item ->
                                            val ex = item.exercise
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "• ${ex?.name ?: item.spec.exerciseCanonicalId} (${item.spec.targetSets}×${item.spec.repRange})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (ex != null) {
                                                    TextButton(onClick = { previewExercise = ex }) {
                                                        Text("Skizze")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Satz-Logger & Progression Feedback
        ProCard {
            SectionHeader(
                title = "Sätze erfassen (${uiState.draftSets.size})",
                subtitle = activeExercise?.name ?: "Wähle unten eine Übung",
                icon = FitStudyIcons.Training,
                accentColor = accents.training,
                trailing = if (activeExercise != null) {
                    {
                        TextButton(onClick = { previewExercise = activeExercise }) {
                            Text("Skizze")
                        }
                    }
                } else null
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = weightInput,
                    onValueChange = { weightInput = it; setInputError = null },
                    label = { Text("Gewicht (kg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = repsInput,
                    onValueChange = { repsInput = it; setInputError = null },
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
                            weight == null || weight < 0.0 -> setInputError = "Ungültiges Gewicht (>= 0 kg)."
                            reps == null || reps <= 0 -> setInputError = "Ungültige Wiederholungen (> 0)."
                            else -> {
                                setInputError = null
                                onAddDraftSet(ex, weight, reps, false)
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("+ Arbeitssatz") }
                OutlinedButton(
                    onClick = {
                        val ex = activeExercise
                        val weight = parseDoubleDe(weightInput)
                        val reps = parseIntSafe(repsInput)
                        when {
                            ex == null -> setInputError = "Bitte wähle zuerst eine Übung aus."
                            weight == null || weight < 0.0 -> setInputError = "Ungültiges Gewicht (>= 0 kg)."
                            reps == null || reps <= 0 -> setInputError = "Ungültige Wiederholungen (> 0)."
                            else -> {
                                setInputError = null
                                onAddDraftSet(ex, weight, reps, true)
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("+ Warm-up") }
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
                    TextButton(onClick = { onRemoveDraftSet(index) }) { Text("×") }
                }
            }

            uiState.lastProgressionFeedback?.let { fb ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = (if (fb.isPlateauDetected) accents.nutrition else accents.training).copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Volumen: ${formatOneDecimalDe(fb.totalVolumeKg)} kg · Gesch. 1RM: ${formatOneDecimalDe(fb.bestEstimated1RmKg)} kg",
                            style = MaterialTheme.typography.labelLarge
                        )
                        if (fb.newPrTypes.isNotEmpty()) {
                            Text(
                                text = "Neuer Rekord (PR): ${fb.newPrTypes.joinToString { prTypeLabelDe(it) }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = accents.training
                            )
                        }
                        fb.plateauHint?.let {
                            Text(text = it, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        // Satzpausen- & Warm-up-Timer
        ProCard {
            SectionHeader(
                title = "Satzpausen- & Warm-up-Timer",
                accentColor = accents.water
            )
            val timer = uiState.activeTimer
            if (timer != null) {
                Text(
                    text = "${timer.label} · ${formatCountdownMmSs(uiState.activeTimerRemainingSeconds)}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = accents.training
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (timer.pausedRemainingSeconds == null) {
                        OutlinedButton(onClick = onPauseTimer) { Text("Pause") }
                    } else {
                        Button(onClick = onResumeTimer) { Text("Weiter") }
                    }
                    OutlinedButton(onClick = onCancelTimer) { Text("Stopp") }
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = { onStartTimer(TimerKind.WORKOUT_WARMUP, "Warm-up", 300) }) { Text("Warm-up 5m") }
                    OutlinedButton(onClick = { onStartTimer(TimerKind.WORKOUT_REST, "Satzpause", 90) }) { Text("Pause 90s") }
                    OutlinedButton(onClick = { onStartTimer(TimerKind.WORKOUT_REST, "Satzpause", 180) }) { Text("Pause 3m") }
                }
            }
        }

        // Heute absolvierte Sessions
        if (uiState.sessionsToday.isNotEmpty()) {
            ProCard {
                SectionHeader(
                    title = "Heute absolviert (${uiState.sessionsToday.size})",
                    subtitle = "Gesamt verbrannt: ~${uiState.burnedKcalToday} kcal",
                    icon = FitStudyIcons.Flame,
                    accentColor = accents.training
                )
                uiState.sessionsToday.forEach { s ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "${s.durationMinutes ?: 0} Min." + (s.distanceKm?.let { " · ${formatOneDecimalDe(it)} km" } ?: ""),
                                style = MaterialTheme.typography.labelMedium,
                                color = accents.mutedText
                            )
                        }
                        Text(
                            text = "~${s.burnedKcal} kcal",
                            style = MaterialTheme.typography.labelLarge,
                            color = accents.training
                        )
                    }
                }
            }
        }

        // Übungskatalog & Favoriten (alle mit 2-Phasen-Skizze!)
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
                ExerciseProRow(
                    exercise = fav,
                    isSelected = activeExercise?.id == fav.id,
                    onSelect = { selectedExercise = fav },
                    onPreview = { previewExercise = fav },
                    onToggleFavorite = { onToggleFavorite(fav.id) }
                )
            }
        }
        Text("Katalog (${uiState.exerciseCatalog.size})", style = MaterialTheme.typography.titleMedium)
        uiState.exerciseCatalog.take(12).forEach { exercise ->
            ExerciseProRow(
                exercise = exercise,
                isSelected = activeExercise?.id == exercise.id,
                onSelect = { selectedExercise = exercise },
                onPreview = { previewExercise = exercise },
                onToggleFavorite = { onToggleFavorite(exercise.id) }
            )
        }

        // Erholungs-Check
        ProCard {
            SectionHeader(
                title = "Erholungs-Check (1–5)",
                subtitle = "Fließt direkt in den Smart Coach ein",
                icon = FitStudyIcons.Sparkle,
                accentColor = accents.sleep
            )
            Text("Muskelkater: ${soreness.roundToInt()} / 5")
            Slider(value = soreness, onValueChange = { soreness = it }, valueRange = 1f..5f, steps = 3)
            Text("Stress: ${stress.roundToInt()} / 5")
            Slider(value = stress, onValueChange = { stress = it }, valueRange = 1f..5f, steps = 3)
            Text("Energie: ${energy.roundToInt()} / 5")
            Slider(value = energy, onValueChange = { energy = it }, valueRange = 1f..5f, steps = 3)
            OutlinedButton(
                onClick = { onSaveRecoveryCheck(soreness.roundToInt(), stress.roundToInt(), energy.roundToInt(), "") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Check speichern & Empfehlung anzeigen") }
            uiState.lastRecoveryHint?.let { hint ->
                Text(hint.message, style = MaterialTheme.typography.bodyMedium, color = accents.training)
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    // Exercise 2-Phase Form Sketch Preview Sheet
    previewExercise?.let { ex ->
        ModalBottomSheet(onDismissRequest = { previewExercise = null }) {
            ExercisePreviewSheetContent(
                exercise = ex,
                onAddToWorkout = { selectedExercise = ex },
                onOpenPoseCounter = onOpenPoseCounter,
                onDismiss = { previewExercise = null }
            )
        }
    }

    // Ephemeral Live Exercise Swap Sheet
    swapQueueRequest?.let { (queueIdx, currentEx) ->
        ModalBottomSheet(onDismissRequest = { swapQueueRequest = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Übung für heute tauschen", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "Ersatz für '${currentEx.name}' (${currentEx.primaryMuscle}) – dein Trainingsplan bleibt unverändert.",
                    style = MaterialTheme.typography.bodySmall,
                    color = accents.mutedText
                )
                if (swapCandidates.isEmpty()) {
                    Text("Keine Alternativen gefunden.", color = accents.mutedText)
                } else {
                    swapCandidates.forEach { alt ->
                        ProCard(onClick = {
                            onSwapLiveQueueExercise(queueIdx, alt)
                            selectedExercise = alt
                            swapQueueRequest = null
                        }) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(alt.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${alt.primaryMuscle} · ${alt.equipment}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accents.mutedText
                                    )
                                }
                                Text("Wählen →", color = accents.training, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { swapQueueRequest = null },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Abbrechen") }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Manual Workout Bottom Sheet (secondary option)
    if (showManualLogSheet) {
        ModalBottomSheet(onDismissRequest = { showManualLogSheet = false }) {
            ManualWorkoutSheetContent(
                selectedType = uiState.selectedWorkoutType,
                onDismiss = { showManualLogSheet = false },
                onConfirm = { title, duration, distance ->
                    onSaveWorkout(title, duration, distance, "")
                    showManualLogSheet = false
                }
            )
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Live-Training verwerfen?") },
            text = { Text("Die laufende Zeit und alle noch nicht gespeicherten Sätze werden gelöscht.") },
            confirmButton = {
                Button(onClick = {
                    showDiscardDialog = false
                    onDiscardLiveWorkout()
                }) { Text("Verwerfen") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text("Abbrechen") }
            }
        )
    }
}

@Composable
private fun ManualWorkoutSheetContent(
    selectedType: WorkoutType,
    onDismiss: () -> Unit,
    onConfirm: (String, Int?, Double?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("45") }
    var distance by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Training nachträglich protokollieren", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Titel (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = duration, onValueChange = { duration = it; error = null }, label = { Text("Dauer (Min.)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
        if (selectedType == WorkoutType.ENDURANCE_MANUAL) {
            OutlinedTextField(value = distance, onValueChange = { distance = it; error = null }, label = { Text("Distanz (km)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Abbrechen") }
            Button(
                onClick = {
                    val dur = if (duration.isBlank()) null else parseIntSafe(duration)?.takeIf { it >= 0 }
                    if (duration.isNotBlank() && dur == null) {
                        error = "Bitte gültige Dauer (>= 0 Min.) eingeben."
                        return@Button
                    }
                    val dist = if (selectedType == WorkoutType.ENDURANCE_MANUAL && distance.isNotBlank()) {
                        parseDoubleDe(distance)?.takeIf { it >= 0.0 }
                    } else {
                        null
                    }
                    if (selectedType == WorkoutType.ENDURANCE_MANUAL && distance.isNotBlank() && dist == null) {
                        error = "Bitte gültige Distanz (>= 0 km) eingeben."
                        return@Button
                    }
                    onConfirm(title, dur, dist)
                },
                modifier = Modifier.weight(1.4f)
            ) { Text("Speichern") }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun prTypeLabelDe(type: PrType): String = when (type) {
    PrType.MAX_WEIGHT -> "Höchstgewicht"
    PrType.MAX_REPS -> "Meiste Wdh."
    PrType.MAX_VOLUME -> "Höchstes Volumen"
    PrType.BEST_ESTIMATED_1RM -> "Bestes gesch. 1RM"
}

@Composable
private fun ExerciseProRow(
    exercise: ExerciseEntity,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val accents = MaterialTheme.fitStudyAccents
    ProCard(
        accentBorder = if (isSelected) accents.training else null,
        onClick = onSelect
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(exercise.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(
                    text = "${exercise.primaryMuscle} · ${exercise.equipment}",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.mutedText
                )
            }
            Row {
                TextButton(onClick = onPreview) { Text("Skizze") }
                TextButton(onClick = onToggleFavorite) {
                    Text(if (exercise.isFavorite) "★" else "☆", color = accents.nutrition)
                }
                TextButton(onClick = onSelect) {
                    Text(if (isSelected) "Aktiv" else "Wählen")
                }
            }
        }
    }
}
