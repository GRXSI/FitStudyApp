package com.fitstudy.app.ui.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.components.formatCountdownMmSs
import com.fitstudy.app.ui.components.formatDateDe
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.app.ui.components.parseLocalDateFlexible
import com.fitstudy.shared.db.StudyNoteEntity
import com.fitstudy.shared.domain.study.PomodoroConfig
import com.fitstudy.shared.ports.TimerKind
import kotlinx.datetime.LocalDate

@Composable
fun StudyScreen(
    uiState: FitStudyUiState,
    onSelectPomodoroPreset: (PomodoroConfig) -> Unit,
    onStartPomodoro: () -> Unit,
    onPauseTimer: () -> Unit,
    onResumeTimer: () -> Unit,
    onAdvancePomodoroPhase: () -> Unit,
    onCancelTimer: () -> Unit,
    onOpenFolder: (Long?) -> Unit,
    onNavigateFolderUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onSaveNote: (String, String, String, Long) -> Unit,
    onSearchStudyFts: (String) -> Unit,
    onCreateExam: (String, LocalDate, Double) -> Unit,
    onLogStudySession: (Int, Boolean, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchInput by remember { mutableStateOf(uiState.studySearchQuery) }
    var newFolderName by remember { mutableStateOf("") }
    var sessionMinutes by remember { mutableStateOf("25") }
    var sessionError by remember { mutableStateOf<String?>(null) }
    var isReadingSession by remember { mutableStateOf(false) }

    var showExamDialog by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<StudyNoteEntity?>(null) }
    var showNewNoteDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Lernen · ${uiState.studyMinutesToday} Min. heute", style = MaterialTheme.typography.headlineMedium)

        // Pomodoro Timer
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Pomodoro-Timer", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = uiState.pomodoroConfig.focusMinutes == 25,
                        onClick = { onSelectPomodoroPreset(PomodoroConfig(focusMinutes = 25, shortBreakMinutes = 5)) },
                        label = { Text("25 / 5") }
                    )
                    FilterChip(
                        selected = uiState.pomodoroConfig.focusMinutes == 50,
                        onClick = { onSelectPomodoroPreset(PomodoroConfig(focusMinutes = 50, shortBreakMinutes = 10)) },
                        label = { Text("50 / 10") }
                    )
                }
                val timer = uiState.activeTimer
                if (timer != null) {
                    val isPomodoroTimer = timer.kind == TimerKind.STUDY_POMODORO_FOCUS ||
                        timer.kind == TimerKind.STUDY_POMODORO_BREAK
                    val prefix = if (isPomodoroTimer) "" else "Aktiver Trainings-Timer: "
                    Text(
                        text = "$prefix${timer.label}: ${formatCountdownMmSs(uiState.activeTimerRemainingSeconds)}",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (timer.pausedRemainingSeconds == null) {
                            OutlinedButton(onClick = onPauseTimer) { Text("Pause") }
                        } else {
                            Button(onClick = onResumeTimer) { Text("Weiter") }
                        }
                        if (isPomodoroTimer) {
                            OutlinedButton(onClick = onAdvancePomodoroPhase) { Text("Nächste Phase") }
                        }
                        TextButton(onClick = onCancelTimer) { Text("Stopp") }
                    }
                } else {
                    Button(onClick = onStartPomodoro, modifier = Modifier.fillMaxWidth()) {
                        Text("Fokus starten (${uiState.pomodoroConfig.focusMinutes} Min.)")
                    }
                }
            }
        }

        // Schnelle Lern- / Lesezeit
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Lern- oder Lesezeit loggen", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isReadingSession,
                        onClick = { isReadingSession = false },
                        label = { Text("Lernen") }
                    )
                    FilterChip(
                        selected = isReadingSession,
                        onClick = { isReadingSession = true },
                        label = { Text("Lesen") }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = sessionMinutes,
                        onValueChange = {
                            sessionMinutes = it
                            sessionError = null
                        },
                        label = { Text("Dauer (Min.)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        val mins = parseIntSafe(sessionMinutes)
                        if (mins == null || mins <= 0) {
                            sessionError = "Bitte eine gültige Dauer (> 0 Min.) eingeben."
                        } else {
                            sessionError = null
                            onLogStudySession(mins, isReadingSession, "")
                        }
                    }) {
                        Text("Eintragen")
                    }
                }
                sessionError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Prüfungs-Countdowns
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Prüfungs-Countdowns", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showExamDialog = true }) { Text("+ Prüfung") }
                }
                if (uiState.upcomingExams.isEmpty()) {
                    Text("Keine anstehenden Prüfungen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    uiState.upcomingExams.forEach { exam ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${exam.title} · in ${exam.daysRemaining} Tagen (${formatDateDe(exam.examDate)})")
                            LinearProgressIndicator(
                                progress = { exam.progressFraction.toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "${formatOneDecimalDe(exam.loggedHours)} / ${formatOneDecimalDe(exam.targetHours)} Std.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Offline FTS5 Suche
        OutlinedTextField(
            value = searchInput,
            onValueChange = {
                searchInput = it
                onSearchStudyFts(it)
            },
            label = { Text("Notizen, Tags & Ordner durchsuchen (FTS5)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (uiState.studySearchResults.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Suchtreffer (${uiState.studySearchResults.size})", style = MaterialTheme.typography.labelLarge)
                    uiState.studySearchResults.take(8).forEach { hit ->
                        Text("• [${searchEntityTypeLabelDe(hit.entityType)}] ${hit.title}")
                    }
                }
            }
        }

        // Ordner & Notizen Browser
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val pathText = if (uiState.folderBreadcrumbs.isEmpty()) {
                        "Stammordner"
                    } else {
                        uiState.folderBreadcrumbs.joinToString(" / ") { it.name }
                    }
                    Text(pathText, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (uiState.currentFolderId != null) {
                        TextButton(onClick = onNavigateFolderUp) { Text("↑ Zurück") }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        label = { Text("Neuer Ordner") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = {
                        if (newFolderName.isNotBlank()) {
                            onCreateFolder(newFolderName)
                            newFolderName = ""
                        }
                    }) { Text("+") }
                }

                uiState.foldersInCurrent.forEach { folder ->
                    OutlinedButton(
                        onClick = { onOpenFolder(folder.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Ordner: ${folder.name}")
                    }
                }

                Button(onClick = { showNewNoteDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("+ Neue Markdown-Notiz")
                }

                uiState.notesInCurrent.forEach { note ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(note.title, style = MaterialTheme.typography.bodyLarge)
                                if (note.tagsCsv.isNotBlank()) {
                                    Text(
                                        text = "Tags: ${note.tagsCsv}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                            TextButton(onClick = { editingNote = note }) { Text("Bearbeiten") }
                        }
                    }
                }
            }
        }
    }

    if (showExamDialog) {
        AddExamDialog(
            onDismiss = { showExamDialog = false },
            onConfirm = { title, date, hours ->
                onCreateExam(title, date, hours)
                showExamDialog = false
            }
        )
    }

    if (showNewNoteDialog || editingNote != null) {
        NoteEditorDialog(
            existing = editingNote,
            onDismiss = {
                showNewNoteDialog = false
                editingNote = null
            },
            onSave = { title, markdown, tagsCsv ->
                onSaveNote(title, markdown, tagsCsv, editingNote?.id ?: 0L)
                showNewNoteDialog = false
                editingNote = null
            }
        )
    }
}

private fun searchEntityTypeLabelDe(rawType: String): String = when (rawType) {
    "STUDY_NOTE" -> "Notiz"
    "STUDY_FOLDER" -> "Ordner"
    "FOOD" -> "Lebensmittel"
    "EXERCISE" -> "Übung"
    "RECIPE" -> "Rezept"
    else -> rawType
}

@Composable
private fun AddExamDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, LocalDate, Double) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var dateInput by remember { mutableStateOf("2027-02-15") }
    var targetHours by remember { mutableStateOf("20") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Prüfung anlegen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Prüfungstitel") }, singleLine = true)
                OutlinedTextField(value = dateInput, onValueChange = { dateInput = it }, label = { Text("Datum (JJJJ-MM-TT)") }, singleLine = true)
                OutlinedTextField(value = targetHours, onValueChange = { targetHours = it }, label = { Text("Ziel-Stunden") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                val date = parseLocalDateFlexible(dateInput) ?: return@Button
                val hours = parseDoubleDe(targetHours) ?: return@Button
                if (title.isNotBlank() && hours > 0.0) onConfirm(title, date, hours)
            }) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

@Composable
private fun NoteEditorDialog(
    existing: StudyNoteEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var markdown by remember { mutableStateOf(existing?.contentMarkdown.orEmpty()) }
    var tagsCsv by remember { mutableStateOf(existing?.tagsCsv.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Neue Notiz" else "Notiz bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Titel") }, singleLine = true)
                OutlinedTextField(value = tagsCsv, onValueChange = { tagsCsv = it }, label = { Text("Tags (Komma-getrennt)") }, singleLine = true)
                OutlinedTextField(
                    value = markdown,
                    onValueChange = { markdown = it },
                    label = { Text("Markdown-Inhalt") },
                    minLines = 4
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank()) onSave(title, markdown, tagsCsv)
            }) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
