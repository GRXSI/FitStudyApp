package com.fitstudy.app.ui.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.components.CircularMetricRing
import com.fitstudy.app.ui.components.FitStudyIcons
import com.fitstudy.app.ui.components.ProCard
import com.fitstudy.app.ui.components.SectionHeader
import com.fitstudy.app.ui.components.formatCountdownMmSs
import com.fitstudy.app.ui.components.formatDateDe
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.app.ui.components.parseLocalDateFlexible
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.db.StudyNoteEntity
import com.fitstudy.shared.domain.study.PomodoroConfig
import com.fitstudy.shared.ports.TimerKind
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    val accents = MaterialTheme.fitStudyAccents
    var searchInput by remember { mutableStateOf(uiState.studySearchQuery) }
    var newFolderName by remember { mutableStateOf("") }
    var sessionMinutes by remember { mutableStateOf("25") }
    var sessionError by remember { mutableStateOf<String?>(null) }
    var isReadingSession by remember { mutableStateOf(false) }

    var showExamSheet by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<StudyNoteEntity?>(null) }
    var showNewNoteSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Column {
            Text("Lernen", style = MaterialTheme.typography.headlineLarge)
            Text(
                text = "${uiState.studyMinutesToday} Min. heute · ${uiState.upcomingExams.size} anstehende Prüfungen",
                style = MaterialTheme.typography.labelMedium,
                color = accents.mutedText
            )
        }

        // Pomodoro Ring Hero Card
        ProCard(accentBorder = accents.study) {
            SectionHeader(
                title = "Pomodoro Fokus-Timer",
                subtitle = "${uiState.completedPomodoroCycles} Fokus-Zyklen abgeschlossen",
                icon = FitStudyIcons.Study,
                accentColor = accents.study
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = uiState.pomodoroConfig.focusMinutes == 25,
                    onClick = { onSelectPomodoroPreset(PomodoroConfig(focusMinutes = 25, shortBreakMinutes = 5)) },
                    label = { Text("25 / 5 Min.") }
                )
                FilterChip(
                    selected = uiState.pomodoroConfig.focusMinutes == 50,
                    onClick = { onSelectPomodoroPreset(PomodoroConfig(focusMinutes = 50, shortBreakMinutes = 10)) },
                    label = { Text("50 / 10 Min.") }
                )
            }
            val timer = uiState.activeTimer
            val totalSeconds = when (timer?.kind) {
                TimerKind.STUDY_POMODORO_BREAK -> uiState.pomodoroConfig.shortBreakMinutes * 60
                else -> uiState.pomodoroConfig.focusMinutes * 60
            }.coerceAtLeast(1)
            val progress = if (timer != null) {
                uiState.activeTimerRemainingSeconds.toFloat() / totalSeconds.toFloat()
            } else {
                1f
            }

            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularMetricRing(
                    progress = progress,
                    valueText = if (timer != null) {
                        formatCountdownMmSs(uiState.activeTimerRemainingSeconds)
                    } else {
                        "${uiState.pomodoroConfig.focusMinutes}:00"
                    },
                    labelText = timer?.label ?: "Bereit für Fokus",
                    accentColor = accents.study,
                    size = 152.dp,
                    strokeWidth = 12.dp
                )
            }

            if (timer != null) {
                val isPomodoroTimer = timer.kind == TimerKind.STUDY_POMODORO_FOCUS ||
                    timer.kind == TimerKind.STUDY_POMODORO_BREAK
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (timer.pausedRemainingSeconds == null) {
                        OutlinedButton(onClick = onPauseTimer, shape = RoundedCornerShape(12.dp)) { Text("Pause") }
                    } else {
                        Button(onClick = onResumeTimer, shape = RoundedCornerShape(12.dp)) { Text("Weiter") }
                    }
                    if (isPomodoroTimer) {
                        OutlinedButton(onClick = onAdvancePomodoroPhase, shape = RoundedCornerShape(12.dp)) {
                            Text("Nächste Phase")
                        }
                    }
                    TextButton(onClick = onCancelTimer) { Text("Stopp") }
                }
            } else {
                Button(
                    onClick = onStartPomodoro,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Fokus starten (${uiState.pomodoroConfig.focusMinutes} Min.)", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Schnelle Lern- / Lesezeit
        ProCard {
            SectionHeader(
                title = "Lern- oder Lesezeit loggen",
                accentColor = accents.study
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !isReadingSession, onClick = { isReadingSession = false }, label = { Text("Lernen") })
                FilterChip(selected = isReadingSession, onClick = { isReadingSession = true }, label = { Text("Lesen") })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = sessionMinutes,
                    onValueChange = { sessionMinutes = it; sessionError = null },
                    label = { Text("Dauer (Min.)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val mins = parseIntSafe(sessionMinutes)
                        if (mins == null || mins <= 0) {
                            sessionError = "Bitte gültige Dauer (> 0 Min.) eingeben."
                        } else {
                            sessionError = null
                            onLogStudySession(mins, isReadingSession, "")
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Eintragen") }
            }
            sessionError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            }
        }

        // Prüfungs-Countdowns
        ProCard(accentBorder = accents.study) {
            SectionHeader(
                title = "Prüfungs-Countdowns",
                icon = FitStudyIcons.Today,
                accentColor = accents.study,
                trailing = { TextButton(onClick = { showExamSheet = true }) { Text("+ Prüfung") } }
            )
            if (uiState.upcomingExams.isEmpty()) {
                Text("Keine anstehenden Prüfungen.", color = accents.mutedText)
            } else {
                uiState.upcomingExams.forEach { exam ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(exam.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "in ${exam.daysRemaining} Tagen",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accents.study
                                )
                            }
                            LinearProgressIndicator(
                                progress = { exam.progressFraction.toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = accents.study
                            )
                            Text(
                                text = "${formatDateDe(exam.examDate)} · ${formatOneDecimalDe(exam.loggedHours)} / ${formatOneDecimalDe(exam.targetHours)} Std.",
                                style = MaterialTheme.typography.labelMedium,
                                color = accents.mutedText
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
            ProCard {
                Text("Suchtreffer (${uiState.studySearchResults.size})", style = MaterialTheme.typography.labelLarge)
                uiState.studySearchResults.take(8).forEach { hit ->
                    Text("• [${searchEntityTypeLabelDe(hit.entityType)}] ${hit.title}")
                }
            }
        }

        // Ordner & Markdown-Notizen
        ProCard {
            val pathText = if (uiState.folderBreadcrumbs.isEmpty()) {
                "Stammordner"
            } else {
                uiState.folderBreadcrumbs.joinToString(" / ") { it.name }
            }
            SectionHeader(
                title = pathText,
                subtitle = "${uiState.foldersInCurrent.size} Ordner · ${uiState.notesInCurrent.size} Notizen",
                icon = FitStudyIcons.Study,
                accentColor = accents.study,
                trailing = {
                    if (uiState.currentFolderId != null) {
                        TextButton(onClick = onNavigateFolderUp) { Text("↑ Zurück") }
                    }
                }
            )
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
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Ordner: ${folder.name}") }
            }

            Button(
                onClick = { showNewNoteSheet = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("+ Neue Markdown-Notiz") }

            uiState.notesInCurrent.forEach { note ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(note.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            if (note.tagsCsv.isNotBlank()) {
                                Text(
                                    text = "Tags: ${note.tagsCsv}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accents.study
                                )
                            }
                        }
                        TextButton(onClick = { editingNote = note }) { Text("Bearbeiten") }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showExamSheet) {
        ModalBottomSheet(onDismissRequest = { showExamSheet = false }) {
            AddExamSheetContent(
                onDismiss = { showExamSheet = false },
                onConfirm = { title, date, hours ->
                    onCreateExam(title, date, hours)
                    showExamSheet = false
                }
            )
        }
    }

    if (showNewNoteSheet || editingNote != null) {
        ModalBottomSheet(onDismissRequest = {
            showNewNoteSheet = false
            editingNote = null
        }) {
            NoteEditorSheetContent(
                existing = editingNote,
                onDismiss = {
                    showNewNoteSheet = false
                    editingNote = null
                },
                onSave = { title, markdown, tagsCsv ->
                    onSaveNote(title, markdown, tagsCsv, editingNote?.id ?: 0L)
                    showNewNoteSheet = false
                    editingNote = null
                }
            )
        }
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
private fun AddExamSheetContent(
    onDismiss: () -> Unit,
    onConfirm: (String, LocalDate, Double) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var dateInput by remember { mutableStateOf("2027-02-15") }
    var targetHours by remember { mutableStateOf("20") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Prüfung anlegen", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = title, onValueChange = { title = it; error = null }, label = { Text("Prüfungstitel") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = dateInput, onValueChange = { dateInput = it; error = null }, label = { Text("Datum (JJJJ-MM-TT)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = targetHours, onValueChange = { targetHours = it; error = null }, label = { Text("Ziel-Stunden") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Abbrechen") }
            Button(
                onClick = {
                    val date = parseLocalDateFlexible(dateInput)
                    val hours = parseDoubleDe(targetHours)
                    when {
                        title.isBlank() -> error = "Bitte gib einen Prüfungstitel ein."
                        date == null -> error = "Ungültiges Datum (JJJJ-MM-TT oder TT.MM.JJJJ)."
                        hours == null || hours <= 0.0 -> error = "Ziel-Stunden müssen > 0 sein."
                        else -> onConfirm(title.trim(), date, hours)
                    }
                },
                modifier = Modifier.weight(1.4f)
            ) { Text("Speichern") }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun NoteEditorSheetContent(
    existing: StudyNoteEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var markdown by remember { mutableStateOf(existing?.contentMarkdown.orEmpty()) }
    var tagsCsv by remember { mutableStateOf(existing?.tagsCsv.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(if (existing == null) "Neue Markdown-Notiz" else "Notiz bearbeiten", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = title, onValueChange = { title = it; error = null }, label = { Text("Titel") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = tagsCsv, onValueChange = { tagsCsv = it }, label = { Text("Tags (Komma-getrennt)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            value = markdown,
            onValueChange = { markdown = it },
            label = { Text("Markdown-Inhalt") },
            minLines = 5,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Abbrechen") }
            Button(
                onClick = {
                    if (title.isBlank()) {
                        error = "Bitte gib einen Titel ein."
                    } else {
                        onSave(title.trim(), markdown, tagsCsv)
                    }
                },
                modifier = Modifier.weight(1.4f)
            ) { Text("Speichern") }
        }
        Spacer(Modifier.height(16.dp))
    }
}
