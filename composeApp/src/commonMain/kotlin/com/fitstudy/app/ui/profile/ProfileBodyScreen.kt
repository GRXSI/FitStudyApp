package com.fitstudy.app.ui.profile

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.app.ui.components.parseLocalDateFlexible
import com.fitstudy.shared.db.ProgressPhotoEntity
import com.fitstudy.shared.domain.body.BodyFatResult
import com.fitstudy.shared.domain.body.PhotoPose
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.security.AppLockMode
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileBodyScreen(
    uiState: FitStudyUiState,
    onSaveMeasurement: (Double?, Double?, Double?, Double?, Double?, Double?, Double?, String) -> Unit,
    onLogSleep: (LocalDate, Int) -> Unit,
    onSelectPhotoPose: (PhotoPose) -> Unit,
    onOpenGhostCamera: (PhotoPose, ByteArray?) -> Unit,
    onDeletePhoto: (ProgressPhotoEntity) -> Unit,
    onSetLockMode: (AppLockMode) -> Unit,
    onExportEncryptedBackup: (String) -> Unit,
    onRestoreEncryptedBackup: (String) -> Unit,
    onExportNutritionCsv: () -> Unit,
    onExportWorkoutsCsv: () -> Unit,
    onExportAllJson: () -> Unit,
    modifier: Modifier = Modifier
) {
    var weightInput by remember { mutableStateOf(uiState.profile?.weightKg?.let(::formatOneDecimalDe).orEmpty()) }
    var neckInput by remember { mutableStateOf("") }
    var waistInput by remember { mutableStateOf("") }
    var hipInput by remember { mutableStateOf("") }
    var chestInput by remember { mutableStateOf("") }
    var armInput by remember { mutableStateOf("") }
    var thighInput by remember { mutableStateOf("") }

    var sleepDateInput by remember { mutableStateOf(uiState.today.toString()) }
    var sleepHoursInput by remember { mutableStateOf("7,5") }
    var sleepInputError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.profile?.weightKg) {
        uiState.profile?.weightKg?.let { weightInput = formatOneDecimalDe(it) }
    }
    LaunchedEffect(uiState.today) {
        sleepDateInput = uiState.today.toString()
    }

    var showExportDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var photoPendingDelete by remember { mutableStateOf<ProgressPhotoEntity?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Profil & Körper", style = MaterialTheme.typography.headlineMedium)

        // Körpermaße & US Navy KFA
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Körpermaße & US Navy KFA-Rechner", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = { weightInput = it },
                        label = { Text("Gewicht (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = neckInput,
                        onValueChange = { neckInput = it },
                        label = { Text("Hals (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = waistInput,
                        onValueChange = { waistInput = it },
                        label = { Text("Taille (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (uiState.profile?.sex == Sex.FEMALE) {
                        OutlinedTextField(
                            value = hipInput,
                            onValueChange = { hipInput = it },
                            label = { Text("Hüfte (cm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OutlinedTextField(
                            value = chestInput,
                            onValueChange = { chestInput = it },
                            label = { Text("Brust (cm)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = armInput,
                        onValueChange = { armInput = it },
                        label = { Text("Arm (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = thighInput,
                        onValueChange = { thighInput = it },
                        label = { Text("Obersch. (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = {
                        onSaveMeasurement(
                            parseDoubleDe(weightInput),
                            parseDoubleDe(neckInput),
                            parseDoubleDe(waistInput),
                            parseDoubleDe(hipInput),
                            parseDoubleDe(chestInput),
                            parseDoubleDe(armInput),
                            parseDoubleDe(thighInput),
                            ""
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Maße speichern & KFA berechnen")
                }

                when (val kfa = uiState.lastNavyBodyFat) {
                    is BodyFatResult.Valid -> Text(
                        text = "Berechneter KFA (US Navy): ${formatOneDecimalDe(kfa.percent)} %",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    is BodyFatResult.InvalidMeasurement -> Text(
                        text = kfa.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )

                    null -> Unit
                }

                uiState.measurements.take(3).forEach { m ->
                    Text(
                        text = "${m.dateIso}: ${m.weightKg?.let { "${formatOneDecimalDe(it)} kg" } ?: "—"} · ${m.bodyFatPercent?.let { "${formatOneDecimalDe(it)} % KFA" } ?: ""}",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Manueller Schlaf
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Schlaf manuell eintragen", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sleepDateInput,
                        onValueChange = {
                            sleepDateInput = it
                            sleepInputError = null
                        },
                        label = { Text("Datum (JJJJ-MM-TT)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sleepHoursInput,
                        onValueChange = {
                            sleepHoursInput = it
                            sleepInputError = null
                        },
                        label = { Text("Stunden") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                }
                sleepInputError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = {
                        val date = parseLocalDateFlexible(sleepDateInput)
                        val hours = parseDoubleDe(sleepHoursInput)
                        when {
                            date == null ->
                                sleepInputError = "Bitte ein gültiges Datum eingeben (JJJJ-MM-TT oder TT.MM.JJJJ)."
                            hours == null || hours !in 0.0..24.0 ->
                                sleepInputError = "Bitte eine gültige Schlafdauer zwischen 0 und 24 Std. eingeben."
                            else -> {
                                sleepInputError = null
                                val mins = (hours * 60.0).toInt().coerceIn(0, 24 * 60)
                                onLogSleep(date, mins)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Schlaf speichern")
                }
                uiState.sleepDebtSummary?.let {
                    Text(
                        text = "Ø 7 Tage: ${formatOneDecimalDe(it.avgHoursLast7Days)} Std. · Defizit: ${formatOneDecimalDe(it.deficitHours)} Std.",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Fortschrittsfotos (privater Tresor)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Fortschrittsfotos (Privater Tresor)", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(PhotoPose.FRONT, PhotoPose.SIDE, PhotoPose.BACK).forEach { pose ->
                        FilterChip(
                            selected = uiState.selectedPhotoPose == pose,
                            onClick = { onSelectPhotoPose(pose) },
                            label = { Text(FitStudyRootStateHolder.poseLabel(pose)) }
                        )
                    }
                }
                Button(
                    onClick = {
                        onOpenGhostCamera(uiState.selectedPhotoPose, uiState.latestGhostPhotoBytes)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Foto aufnehmen (mit Ghost-Overlay)")
                }

                PhotoCompareSlider(
                    beforeBytes = uiState.compareBeforePhotoBytes,
                    afterBytes = uiState.compareAfterPhotoBytes,
                    beforeLabel = uiState.compareBeforeLabel,
                    afterLabel = uiState.compareAfterLabel
                )

                uiState.photosForPose.forEach { photo ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val pose = PhotoPose.entries.firstOrNull { it.name == photo.pose }
                            ?: uiState.selectedPhotoPose
                        Text("${photo.dateIso} · ${FitStudyRootStateHolder.poseLabel(pose)}")
                        TextButton(onClick = { photoPendingDelete = photo }) { Text("Löschen") }
                    }
                }
                Text(
                    text = "Fotos liegen isoliert in private_vault/ (.nomedia), erscheinen nie in der Galerie und werden niemals über FileProvider geteilt.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // App-Sperre
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("App-Sperre (Biometrie / PIN)", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AppLockMode.entries.forEach { mode ->
                        FilterChip(
                            selected = uiState.lockMode == mode,
                            onClick = { onSetLockMode(mode) },
                            label = { Text(FitStudyRootStateHolder.lockModeLabel(mode)) }
                        )
                    }
                }
            }
        }

        // Backup & Export
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Verschlüsseltes Backup & Datenexport", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(onClick = { showExportDialog = true }) {
                        Text("Backup sichern")
                    }
                    OutlinedButton(onClick = { showRestoreDialog = true }) {
                        Text("Backup laden")
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = onExportNutritionCsv) {
                        Text("Ern. CSV")
                    }
                    OutlinedButton(onClick = onExportWorkoutsCsv) {
                        Text("Train. CSV")
                    }
                    OutlinedButton(onClick = onExportAllJson) {
                        Text("JSON")
                    }
                }
            }
        }

        // Datenschutz & ODbL
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Datenschutz & Lizenzen", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Offline-First: Kein Account, keine Werbung, keine Tracker. Fortschrittsfotos bleiben privat auf dem Gerät.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Barcodesuche nutzt optional die offene Datenbank Open Food Facts (ODbL).",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }

    if (showExportDialog) {
        PassphraseDialog(
            title = "Verschlüsseltes Backup erstellen",
            hint = "Mindestens 6 Zeichen (AES-256-GCM + PBKDF2).",
            confirmLabel = "Exportieren",
            onDismiss = { showExportDialog = false },
            onConfirm = { pass ->
                showExportDialog = false
                onExportEncryptedBackup(pass)
            }
        )
    }

    if (showRestoreDialog) {
        PassphraseDialog(
            title = "Backup wiederherstellen",
            hint = "Passwort des gespeicherten Backups eingeben.",
            confirmLabel = "Datei wählen",
            onDismiss = { showRestoreDialog = false },
            onConfirm = { pass ->
                showRestoreDialog = false
                onRestoreEncryptedBackup(pass)
            }
        )
    }

    photoPendingDelete?.let { photo ->
        val pose = PhotoPose.entries.firstOrNull { it.name == photo.pose }
            ?: uiState.selectedPhotoPose
        AlertDialog(
            onDismissRequest = { photoPendingDelete = null },
            title = { Text("Foto dauerhaft löschen?") },
            text = {
                Text(
                    "Das Foto vom ${photo.dateIso} (${FitStudyRootStateHolder.poseLabel(pose)}) wird unwiderruflich aus dem privaten Tresor gelöscht."
                )
            },
            confirmButton = {
                Button(onClick = {
                    photoPendingDelete = null
                    onDeletePhoto(photo)
                }) {
                    Text("Löschen")
                }
            },
            dismissButton = {
                TextButton(onClick = { photoPendingDelete = null }) {
                    Text("Abbrechen")
                }
            }
        )
    }
}

@Composable
private fun PassphraseDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = {
                        passphrase = it
                        error = null
                    },
                    label = { Text("Passwort") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (passphrase.length < 6) {
                    error = "Passwort muss mindestens 6 Zeichen lang sein."
                } else {
                    onConfirm(passphrase)
                }
            }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
