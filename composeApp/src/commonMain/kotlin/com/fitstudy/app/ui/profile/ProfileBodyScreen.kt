package com.fitstudy.app.ui.profile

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.components.FitStudyIcons
import com.fitstudy.app.ui.components.ProCard
import com.fitstudy.app.ui.components.SectionHeader
import com.fitstudy.app.ui.components.StatTile
import com.fitstudy.app.ui.components.formatDateDe
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.app.ui.components.parseLocalDateFlexible
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.db.ProgressPhotoEntity
import com.fitstudy.shared.domain.body.BodyAndSleepRepository
import com.fitstudy.shared.domain.body.BodyFatResult
import com.fitstudy.shared.domain.body.PhotoPose
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.ports.AiProviderKind
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ProfileBodyScreen(
    uiState: FitStudyUiState,
    onUpdateProfile: (UserProfile) -> Unit,
    onSaveMeasurement: (Double?, Double?, Double?, Double?, Double?, Double?, Double?, String) -> Unit,
    onSetNightSleep: (LocalDate, Int) -> Unit,
    onAddPowernap: (LocalDate, Int) -> Unit,
    onDeleteSleepEntry: (Long) -> Unit,
    onSelectPhotoPose: (PhotoPose) -> Unit,
    onOpenGhostCamera: (PhotoPose, ByteArray?) -> Unit,
    onDeletePhoto: (ProgressPhotoEntity) -> Unit,
    onSetLockMode: (AppLockMode) -> Unit,
    onSelectAiProvider: (AiProviderKind) -> Unit,
    onSaveAiConfig: (AiProviderKind, String?, String) -> Unit,
    onClearAiKey: (AiProviderKind) -> Unit,
    onSaveCloudBackendUrl: (String) -> Unit,
    onStartGoogleSignIn: () -> Unit,
    onSignOutCloudAccount: () -> Unit,
    onTestAiConnection: () -> Unit,
    onExportEncryptedBackup: (String) -> Unit,
    onRestoreEncryptedBackup: (String) -> Unit,
    onExportNutritionCsv: () -> Unit,
    onExportWorkoutsCsv: () -> Unit,
    onExportAllJson: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.fitStudyAccents
    var weightInput by remember { mutableStateOf(uiState.profile?.weightKg?.let(::formatOneDecimalDe).orEmpty()) }
    var neckInput by remember { mutableStateOf("") }
    var waistInput by remember { mutableStateOf("") }
    var hipInput by remember { mutableStateOf("") }
    var chestInput by remember { mutableStateOf("") }
    var armInput by remember { mutableStateOf("") }
    var thighInput by remember { mutableStateOf("") }

    var sleepDateInput by remember { mutableStateOf(uiState.today.toString()) }
    var sleepHoursInput by remember { mutableStateOf("7,5") }
    var napMinutesInput by remember { mutableStateOf("20") }
    var sleepInputError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.profile?.weightKg) {
        uiState.profile?.weightKg?.let { weightInput = formatOneDecimalDe(it) }
    }
    LaunchedEffect(uiState.today) {
        sleepDateInput = uiState.today.toString()
    }

    var showEditProfileSheet by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var photoPendingDelete by remember { mutableStateOf<ProgressPhotoEntity?>(null) }
    var aiKeyInput by remember { mutableStateOf("") }
    var cloudUrlInput by remember(uiState.cloudBaseUrl) { mutableStateOf(uiState.cloudBaseUrl) }
    var selectedAiModel by remember(uiState.aiProvider, uiState.aiModel) { mutableStateOf(uiState.aiModel) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Edit Profile CTA
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Profil & Körper", style = MaterialTheme.typography.headlineLarge)
                Text(
                    text = "Schlaf · Körpermaße · Privater Tresor",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.mutedText
                )
            }
            if (uiState.profile != null) {
                OutlinedButton(
                    onClick = { showEditProfileSheet = true },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Bearbeiten")
                }
            }
        }

        // Profil-Übersicht
        uiState.profile?.let { profile ->
            val targets = uiState.dashboardSummary?.targets
            ProCard(accentBorder = accents.sleep) {
                SectionHeader(
                    title = "Mein Profil",
                    subtitle = "${goalLabelDe(profile.goal)} · ${activityLabelDe(profile.activityLevel)}",
                    icon = FitStudyIcons.Profile,
                    accentColor = accents.sleep
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = "Körper",
                        value = "${formatOneDecimalDe(profile.weightKg)} kg",
                        sublabel = "${profile.heightCm.toInt()} cm",
                        accentColor = accents.sleep,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Tagesziel",
                        value = "${targets?.kcal ?: 2200}",
                        sublabel = "kcal · ${profile.weeklyTrainingTarget}×/Wo.",
                        accentColor = accents.nutrition,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // SCHLAF-KARTE (Korrektur überschreibt statt addiert + Powernap + Historie)
        ProCard(accentBorder = accents.water) {
            SectionHeader(
                title = "Schlaf & Powernap",
                subtitle = "Korrigieren überschreibt den Nachtschlaf für das Datum",
                icon = FitStudyIcons.Moon,
                accentColor = accents.water
            )
            uiState.sleepDebtSummary?.let { debt ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = "Ø 7 Tage",
                        value = "${formatOneDecimalDe(debt.avgHoursLast7Days)} h",
                        sublabel = "Ziel: ${formatOneDecimalDe(uiState.profile?.sleepTargetHours ?: 8.0)} h",
                        accentColor = accents.water,
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = "Schlafdefizit",
                        value = "${formatOneDecimalDe(debt.deficitHours)} h",
                        sublabel = if (debt.needsMoreSleep) "Mehr Schlaf empfohlen" else "Im grünen Bereich",
                        accentColor = if (debt.needsMoreSleep) accents.nutrition else accents.training,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sleepDateInput,
                    onValueChange = { sleepDateInput = it; sleepInputError = null },
                    label = { Text("Datum") },
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
                OutlinedTextField(
                    value = sleepHoursInput,
                    onValueChange = { sleepHoursInput = it; sleepInputError = null },
                    label = { Text("Nacht (Std.)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
            }
            sleepInputError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            }
            Button(
                onClick = {
                    val date = parseLocalDateFlexible(sleepDateInput)
                    val hours = parseDoubleDe(sleepHoursInput)
                    when {
                        date == null ->
                            sleepInputError = "Ungültiges Datum (JJJJ-MM-TT oder TT.MM.JJJJ)."
                        hours == null || hours !in 0.0..24.0 ->
                            sleepInputError = "Schlafdauer muss zwischen 0 und 24 Std. liegen."
                        else -> {
                            sleepInputError = null
                            val mins = (hours * 60.0).roundToInt().coerceIn(0, 24 * 60)
                            onSetNightSleep(date, mins)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Nachtschlaf setzen / korrigieren")
            }

            // Separater Powernap
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = napMinutesInput,
                    onValueChange = { napMinutesInput = it; sleepInputError = null },
                    label = { Text("Powernap (Min., 1–180)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        val date = parseLocalDateFlexible(sleepDateInput)
                        val mins = parseIntSafe(napMinutesInput)
                        when {
                            date == null -> sleepInputError = "Ungültiges Datum für Powernap."
                            mins == null || mins !in 1..BodyAndSleepRepository.MAX_NAP_MINUTES ->
                                sleepInputError = "Powernap muss zwischen 1 und 180 Min. liegen."
                            else -> {
                                sleepInputError = null
                                onAddPowernap(date, mins)
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("+ Powernap")
                }
            }

            // Bearbeitbare / löschbare Schlaf-Historie
            if (uiState.recentSleep.isNotEmpty()) {
                Text("Letzte Einträge", style = MaterialTheme.typography.labelLarge)
                uiState.recentSleep.take(8).forEach { entry ->
                    val isNap = entry.entryType == BodyAndSleepRepository.ENTRY_TYPE_NAP
                    val durationText = if (isNap) {
                        "${entry.durationMinutes} Min."
                    } else {
                        "${formatOneDecimalDe(entry.durationMinutes / 60.0)} Std."
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${entry.dateIso} · ${if (isNap) "Powernap" else "Nachtschlaf"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = durationText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isNap) accents.nutrition else accents.water
                                )
                            }
                            Row {
                                if (!isNap) {
                                    TextButton(onClick = {
                                        sleepDateInput = entry.dateIso
                                        sleepHoursInput = formatOneDecimalDe(entry.durationMinutes / 60.0)
                                    }) { Text("Ändern") }
                                }
                                TextButton(onClick = { onDeleteSleepEntry(entry.id) }) {
                                    Text("×", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Körpermaße & US Navy KFA
        ProCard {
            SectionHeader(
                title = "Körpermaße & US Navy KFA",
                icon = FitStudyIcons.Profile,
                accentColor = accents.sleep
            )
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
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Maße speichern & KFA berechnen") }

            when (val kfa = uiState.lastNavyBodyFat) {
                is BodyFatResult.Valid -> Text(
                    text = "Berechneter KFA (US Navy): ${formatOneDecimalDe(kfa.percent)} %",
                    style = MaterialTheme.typography.titleMedium,
                    color = accents.training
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
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.mutedText
                )
            }
        }

        // Fortschrittsfotos (Privater Tresor — ohne KI)
        ProCard(accentBorder = accents.sleep) {
            SectionHeader(
                title = "Fortschrittsfotos (Privater Tresor)",
                subtitle = "100 % lokal, ohne KI, Ghost-Overlay & Vorher/Nachher",
                icon = FitStudyIcons.Lock,
                accentColor = accents.sleep
            )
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
                onClick = { onOpenGhostCamera(uiState.selectedPhotoPose, uiState.latestGhostPhotoBytes) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Foto aufnehmen (mit Ghost-Overlay)") }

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
                    val pose = PhotoPose.entries.firstOrNull { it.name == photo.pose } ?: uiState.selectedPhotoPose
                    Text("${photo.dateIso} · ${FitStudyRootStateHolder.poseLabel(pose)}")
                    TextButton(onClick = { photoPendingDelete = photo }) { Text("Löschen") }
                }
            }
            Text(
                text = "Fotos liegen isoliert in private_vault/ (.nomedia), erscheinen nie in der Galerie und werden niemals über FileProvider geteilt.",
                style = MaterialTheme.typography.labelMedium,
                color = accents.mutedText
            )
        }

        // App-Sperre
        ProCard {
            SectionHeader(
                title = "App-Sperre (Biometrie / PIN)",
                icon = FitStudyIcons.Lock,
                accentColor = accents.sleep
            )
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

        // KI-Einstellungen (FitStudy Cloud + optional eigener Gemini & OpenAI Key)
        ProCard(accentBorder = accents.training) {
            val isCloudMode = uiState.aiProvider == AiProviderKind.FITSTUDY_CLOUD
            SectionHeader(
                title = "KI-Einstellungen (Cloud & Konto)",
                subtitle = when {
                    isCloudMode && uiState.cloudSignedInEmail != null ->
                        "Angemeldet als ${uiState.cloudSignedInEmail} (10 Gratis-Scans/Tag)"
                    isCloudMode ->
                        "FitStudy Cloud · Gast-Modus (5 Gratis-Scans/Tag, kein API-Key nötig)"
                    uiState.hasApiKeyForActiveProvider ->
                        "${uiState.aiProvider.name} · eigener Key im Keystore verschlüsselt"
                    else ->
                        "Experten-Modus: eigenen Gemini- oder OpenAI-Key hinterlegen"
                },
                icon = FitStudyIcons.Sparkle,
                accentColor = accents.training
            )
            Text("KI-Modus", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AiProviderKind.entries.forEach { provider ->
                    FilterChip(
                        selected = uiState.aiProvider == provider,
                        onClick = {
                            aiKeyInput = ""
                            onSelectAiProvider(provider)
                        },
                        label = {
                            Text(
                                when (provider) {
                                    AiProviderKind.FITSTUDY_CLOUD -> "FitStudy Cloud (Empfohlen)"
                                    AiProviderKind.GEMINI -> "Eigener Gemini Key"
                                    AiProviderKind.OPENAI -> "Eigener OpenAI Key"
                                }
                            )
                        }
                    )
                }
            }

            if (isCloudMode) {
                val quota = uiState.cloudQuota
                val quotaText = if (quota != null) {
                    "Heutiges Kontingent: ${quota.remaining} / ${quota.limit} KI-Scans frei (${quota.tier})"
                } else if (uiState.cloudSignedInEmail != null) {
                    "Konto: ${uiState.cloudSignedInEmail} · bis zu 10 Gratis-Scans/Tag"
                } else {
                    "Gast-Start aktiv: bis zu 5 Gratis-Scans/Tag ohne Registrierung"
                }
                Text(quotaText, style = MaterialTheme.typography.bodyMedium, color = accents.training)

                if (uiState.cloudSignedInEmail == null) {
                    Button(
                        onClick = onStartGoogleSignIn,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Mit Google anmelden (10 Scans/Tag)", fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedButton(
                        onClick = onSignOutCloudAccount,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Von Google abmelden (${uiState.cloudSignedInEmail})")
                    }
                }

                OutlinedTextField(
                    value = cloudUrlInput,
                    onValueChange = { cloudUrlInput = it },
                    label = { Text("Cloudflare Worker URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSaveCloudBackendUrl(cloudUrlInput) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("URL speichern") }
                    Button(
                        enabled = !uiState.isTestingAiConnection,
                        onClick = onTestAiConnection,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (uiState.isTestingAiConnection) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Verbindung testen")
                        }
                    }
                }
                Text(
                    text = "Im FitStudy-Cloud-Modus brauchst du keinen eigenen API-Key. Deine Geräte-ID und optionale Google-Session liegen AES-256-verschlüsselt im Android Keystore.",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.mutedText
                )
            } else {
                Text("Modell", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    uiState.aiProvider.supportedModels.forEach { m ->
                        FilterChip(
                            selected = selectedAiModel == m,
                            onClick = { selectedAiModel = m },
                            label = { Text(m) }
                        )
                    }
                }
                OutlinedTextField(
                    value = aiKeyInput,
                    onValueChange = { aiKeyInput = it },
                    label = {
                        Text(
                            if (uiState.hasApiKeyForActiveProvider) {
                                "Neuer ${uiState.aiProvider.name}-API-Key (leer lassen zum Behalten)"
                            } else {
                                "${uiState.aiProvider.name}-API-Key eingeben"
                            }
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSaveAiConfig(uiState.aiProvider, aiKeyInput.ifBlank { null }, selectedAiModel)
                            aiKeyInput = ""
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Speichern") }
                    OutlinedButton(
                        enabled = !uiState.isTestingAiConnection,
                        onClick = onTestAiConnection,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (uiState.isTestingAiConnection) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Testen")
                        }
                    }
                }
                if (uiState.hasApiKeyForActiveProvider) {
                    TextButton(onClick = { onClearAiKey(uiState.aiProvider) }) {
                        Text("Gespeicherten API-Key löschen", color = MaterialTheme.colorScheme.error)
                    }
                }
                Text(
                    text = "Experten-Option: Eigene Gemini- (aistudio.google.com) oder OpenAI-Keys bleiben AES-256-verschlüsselt im lokalen Keystore und werden niemals exportiert.",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.mutedText
                )
            }
            uiState.aiConnectionStatus?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = accents.training
                )
            }
        }

        // Backup & Export
        ProCard {
            SectionHeader(title = "Verschlüsseltes Backup & Datenexport")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showExportDialog = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Text("Backup sichern")
                }
                OutlinedButton(onClick = { showRestoreDialog = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                    Text("Backup laden")
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(onClick = onExportNutritionCsv) { Text("Ern. CSV") }
                OutlinedButton(onClick = onExportWorkoutsCsv) { Text("Train. CSV") }
                OutlinedButton(onClick = onExportAllJson) { Text("JSON") }
            }
        }

        // Datenschutz & ODbL
        ProCard {
            SectionHeader(title = "Datenschutz & Lizenzen")
            Text(
                text = "Offline-First: Kein Account, keine Werbung, keine Tracker. Fortschrittsfotos und Kamera-Pose-AI bleiben 100 % auf dem Gerät.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Optionale Barcode-/Online-Suche nutzt Open Food Facts (ODbL). KI läuft über FitStudy Cloud (Gast/Google) oder deinen eigenen Key. FitStudy v2.1.",
                style = MaterialTheme.typography.labelMedium,
                color = accents.mutedText
            )
        }

        Spacer(Modifier.height(12.dp))
    }

    // Bottom Sheet: Profil bearbeiten
    if (showEditProfileSheet && uiState.profile != null) {
        ModalBottomSheet(onDismissRequest = { showEditProfileSheet = false }) {
            EditProfileSheetContent(
                initial = uiState.profile,
                onDismiss = { showEditProfileSheet = false },
                onSave = { updated ->
                    onUpdateProfile(updated)
                    showEditProfileSheet = false
                }
            )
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
        val pose = PhotoPose.entries.firstOrNull { it.name == photo.pose } ?: uiState.selectedPhotoPose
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
                }) { Text("Löschen") }
            },
            dismissButton = {
                TextButton(onClick = { photoPendingDelete = null }) { Text("Abbrechen") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditProfileSheetContent(
    initial: UserProfile,
    onDismiss: () -> Unit,
    onSave: (UserProfile) -> Unit
) {
    var birthDateInput by remember { mutableStateOf(initial.birthDate.toString()) }
    var sex by remember { mutableStateOf(initial.sex) }
    var heightInput by remember { mutableStateOf(formatOneDecimalDe(initial.heightCm)) }
    var weightInput by remember { mutableStateOf(formatOneDecimalDe(initial.weightKg)) }
    var activity by remember { mutableStateOf(initial.activityLevel) }
    var goal by remember { mutableStateOf(initial.goal) }
    var weeklyTargetInput by remember { mutableStateOf(initial.weeklyTrainingTarget.toString()) }
    var sleepTargetInput by remember { mutableStateOf(formatOneDecimalDe(initial.sleepTargetHours)) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Profil bearbeiten", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = birthDateInput,
            onValueChange = { birthDateInput = it; error = null },
            label = { Text("Geburtsdatum (JJJJ-MM-TT)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = sex == Sex.MALE, onClick = { sex = Sex.MALE }, label = { Text("Männlich") })
            FilterChip(selected = sex == Sex.FEMALE, onClick = { sex = Sex.FEMALE }, label = { Text("Weiblich") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = heightInput, onValueChange = { heightInput = it; error = null }, label = { Text("Größe (cm)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = weightInput, onValueChange = { weightInput = it; error = null }, label = { Text("Gewicht (kg)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
        }
        Text("Aktivitätslevel", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ActivityLevel.entries.forEach { lvl ->
                FilterChip(selected = activity == lvl, onClick = { activity = lvl }, label = { Text(activityLabelDe(lvl)) })
            }
        }
        Text("Ziel", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GoalType.entries.forEach { g ->
                FilterChip(selected = goal == g, onClick = { goal = g }, label = { Text(goalLabelDe(g)) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = weeklyTargetInput, onValueChange = { weeklyTargetInput = it; error = null }, label = { Text("Trainings/Wo.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = sleepTargetInput, onValueChange = { sleepTargetInput = it; error = null }, label = { Text("Schlafziel (Std.)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Abbrechen") }
            Button(
                onClick = {
                    val bd = parseLocalDateFlexible(birthDateInput)
                    val h = parseDoubleDe(heightInput)
                    val w = parseDoubleDe(weightInput)
                    val wt = parseIntSafe(weeklyTargetInput)
                    val st = parseDoubleDe(sleepTargetInput)
                    when {
                        bd == null -> error = "Ungültiges Geburtsdatum."
                        h == null || h !in 100.0..250.0 -> error = "Größe muss zwischen 100 und 250 cm liegen."
                        w == null || w !in 25.0..350.0 -> error = "Gewicht muss zwischen 25 und 350 kg liegen."
                        wt == null || wt !in 1..7 -> error = "Wochenziel muss zwischen 1 und 7 liegen."
                        st == null || st !in 4.0..12.0 -> error = "Schlafziel muss zwischen 4 und 12 Std. liegen."
                        else -> onSave(
                            initial.copy(
                                birthDate = bd,
                                sex = sex,
                                heightCm = h,
                                weightKg = w,
                                activityLevel = activity,
                                goal = goal,
                                weeklyTrainingTarget = wt,
                                sleepTargetHours = st
                            )
                        )
                    }
                },
                modifier = Modifier.weight(1.4f)
            ) { Text("Änderungen speichern") }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun goalLabelDe(goal: GoalType): String = when (goal) {
    GoalType.LOSE -> "Abnehmen"
    GoalType.MAINTAIN -> "Halten"
    GoalType.GAIN -> "Aufbau"
}

private fun activityLabelDe(level: ActivityLevel): String = when (level) {
    ActivityLevel.SEDENTARY -> "Wenig"
    ActivityLevel.LIGHT -> "Leicht"
    ActivityLevel.MODERATE -> "Mittel"
    ActivityLevel.ACTIVE -> "Aktiv"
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
                    onValueChange = { passphrase = it; error = null },
                    label = { Text("Passwort") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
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
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}
