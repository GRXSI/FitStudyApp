package com.fitstudy.app.ui.analytics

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.components.FitStudyIcons
import com.fitstudy.app.ui.components.MuscleVolumeBars
import com.fitstudy.app.ui.components.ProCard
import com.fitstudy.app.ui.components.SectionHeader
import com.fitstudy.app.ui.components.StatTile
import com.fitstudy.app.ui.components.WeightTrendLineChart
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.domain.analytics.AdaptiveTdeeEvaluation
import com.fitstudy.shared.domain.security.AppLockController
import com.fitstudy.shared.ports.AiProviderKind

private enum class AnalyticsSection(val labelDe: String) {
    CHECKIN_TDEE("Check-in & TDEE"),
    BODY_AI("KI-Bodyanalyse"),
    COACH_CHAT("KI-Coach")
}

private enum class BodyCaptureSource {
    CAMERA,
    GALLERY
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsScreen(
    uiState: FitStudyUiState,
    onAcceptAdaptiveTarget: () -> Unit,
    onResetAdaptiveTarget: () -> Unit,
    onUnlockBodyAnalysis: () -> Unit,
    onCaptureBodyPhoto: () -> Unit,
    onPickBodyPhoto: () -> Unit,
    onDeleteBodyAnalysis: (Long) -> Unit,
    onSendCoachMessage: (String) -> Unit,
    onClearCoachChat: () -> Unit,
    onShareToChatGpt: () -> Unit,
    onStartGoogleSignIn: () -> Unit = {},
    onNavigateToAiSettings: () -> Unit,
    onBodyAnalysisVisibilityChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.fitStudyAccents
    var activeSection by remember { mutableStateOf(AnalyticsSection.CHECKIN_TDEE) }
    var pendingBodyConsentSource by remember { mutableStateOf<BodyCaptureSource?>(null) }
    var coachInput by remember { mutableStateOf("") }

    val isBodyLocked = AppLockController.requiresBodyAnalysisAuth(
        mode = uiState.lockMode,
        isSessionUnlocked = uiState.isSessionUnlocked
    )

    DisposableEffect(activeSection) {
        onBodyAnalysisVisibilityChanged(activeSection == AnalyticsSection.BODY_AI)
        onDispose {
            onBodyAnalysisVisibilityChanged(false)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Column {
            Text("Analyse & KI-Coach", style = MaterialTheme.typography.headlineLarge)
            Text(
                text = "Adaptiver TDEE · Wochen-Check-in · Opt-in Bodyanalyse · Chat",
                style = MaterialTheme.typography.labelMedium,
                color = accents.mutedText
            )
        }

        // Segment Switcher
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AnalyticsSection.entries.forEach { section ->
                FilterChip(
                    selected = activeSection == section,
                    onClick = { activeSection = section },
                    label = { Text(section.labelDe) }
                )
            }
        }

        when (activeSection) {
            AnalyticsSection.CHECKIN_TDEE -> {
                val checkIn = uiState.weeklyCheckIn
                // Adaptive TDEE Coach Card
                ProCard(accentBorder = accents.training) {
                    SectionHeader(
                        title = "Adaptiver TDEE & Kalorien-Coach",
                        subtitle = "100 % offline aus Gewichtstrend & Kalorien (14–21 Tage)",
                        icon = FitStudyIcons.Analytics,
                        accentColor = accents.training
                    )
                    when (val tdee = checkIn?.adaptiveTdee) {
                        is AdaptiveTdeeEvaluation.Ready -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatTile(
                                    label = "Gesch. TDEE",
                                    value = "${tdee.estimatedTdeeKcal}",
                                    sublabel = "kcal / Tag",
                                    accentColor = accents.training,
                                    modifier = Modifier.weight(1f)
                                )
                                StatTile(
                                    label = "Empfehlung",
                                    value = "${tdee.recommendedTargetKcal}",
                                    sublabel = if (tdee.deltaKcal >= 0) "+${tdee.deltaKcal} kcal" else "${tdee.deltaKcal} kcal",
                                    accentColor = accents.nutrition,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                text = tdee.explanationDe,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (tdee.wasClampedForSafety) {
                                Text(
                                    text = "Sicherheitshinweis: Empfehlung wurde auf das altersgerechte Mindestniveau begrenzt.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accents.nutrition
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onAcceptAdaptiveTarget,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Ziel übernehmen", fontWeight = FontWeight.Bold)
                                }
                                if (uiState.profile?.adaptiveKcalOverride != null) {
                                    OutlinedButton(
                                        onClick = onResetAdaptiveTarget,
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Zurücksetzen")
                                    }
                                }
                            }
                        }

                        is AdaptiveTdeeEvaluation.InsufficientData -> {
                            Text(
                                text = tdee.messageDe,
                                style = MaterialTheme.typography.bodyMedium,
                                color = accents.mutedText
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatTile(
                                    label = "Ernährungstage",
                                    value = "${tdee.loggedCalorieDays}/${tdee.requiredCalorieDays}",
                                    accentColor = accents.nutrition,
                                    modifier = Modifier.weight(1f)
                                )
                                StatTile(
                                    label = "Gewichtsmessungen",
                                    value = "${tdee.weighInsCount}/${tdee.requiredWeighIns}",
                                    accentColor = accents.water,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (uiState.profile?.adaptiveKcalOverride != null) {
                                OutlinedButton(
                                    onClick = onResetAdaptiveTarget,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Aktives adaptives Ziel zurücksetzen")
                                }
                            }
                        }

                        null -> {
                            Text(
                                text = "Noch keine Profildaten für den TDEE-Coach vorhanden.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = accents.mutedText
                            )
                        }
                    }
                }

                // Weight Trend Line Chart (30 Tage)
                ProCard(accentBorder = accents.water) {
                    SectionHeader(
                        title = "Gewichtstrend (30 Tage)",
                        subtitle = "Geglättete Entwicklung deiner Messungen",
                        icon = FitStudyIcons.Analytics,
                        accentColor = accents.water
                    )
                    WeightTrendLineChart(
                        points = uiState.weightTrendPoints,
                        accentColor = accents.water
                    )
                }

                // Muscle-Group Working-Set Volume (7 Tage)
                ProCard {
                    SectionHeader(
                        title = "Muskelgruppen-Volumen (7 Tage)",
                        subtitle = "Gezählte Arbeitssätze ohne Warm-up",
                        icon = FitStudyIcons.Training,
                        accentColor = accents.training
                    )
                    MuscleVolumeBars(
                        volumes = checkIn?.muscleGroupSets.orEmpty(),
                        accentColor = accents.training
                    )
                }

                // 3-Point Weekly Action Plan
                if (checkIn != null) {
                    ProCard(accentBorder = accents.nutrition) {
                        SectionHeader(
                            title = "Dein Wochen-Check-in",
                            subtitle = "Adherence: ${checkIn.proteinHitDays}/7 Eiweiß · ${checkIn.workoutsCompleted}/${checkIn.weeklyWorkoutTarget} Trainings",
                            icon = FitStudyIcons.Sparkle,
                            accentColor = accents.nutrition
                        )
                        Text(
                            text = "Ø ${checkIn.avgDailyKcal} kcal/Tag · Ø ${formatOneDecimalDe(checkIn.avgSleepHours)} Std. Schlaf",
                            style = MaterialTheme.typography.labelMedium,
                            color = accents.mutedText
                        )
                        checkIn.actionPlanDe.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            AnalyticsSection.BODY_AI -> {
                if (isBodyLocked) {
                    ProCard(accentBorder = accents.sleep) {
                        SectionHeader(
                            title = "KI-Bodyanalyse gesperrt",
                            subtitle = "Geschützt durch deine App-Sperre (Nur Körper & Fotos)",
                            icon = FitStudyIcons.Lock,
                            accentColor = accents.sleep
                        )
                        Text(
                            text = "Entsperre diesen Bereich mit Biometrie oder Geräte-PIN, um Analysen anzuzeigen oder eine neue Auswertung zu starten.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = accents.mutedText
                        )
                        Button(
                            onClick = onUnlockBodyAnalysis,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Mit Biometrie / PIN entsperren", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    ProCard(accentBorder = accents.sleep) {
                        SectionHeader(
                            title = "Opt-in KI-Bodyanalyse per Foto",
                            subtitle = "Haltung, Muskelbalance & Trainingsfokus – wertfrei & sachlich",
                            icon = FitStudyIcons.CameraAi,
                            accentColor = accents.sleep
                        )
                        Text(
                            text = "Wähle ein Foto über Kamera oder Galerie. Deine privaten Tresor-Fotos in private_vault/ werden niemals hochgeladen. Gespeichert wird nur der Text-Bericht.",
                            style = MaterialTheme.typography.bodySmall,
                            color = accents.mutedText
                        )
                        if (uiState.aiProvider == AiProviderKind.FITSTUDY_CLOUD) {
                            val quota = uiState.cloudQuota
                            val label = quota?.let { "FitStudy Cloud · Noch ${it.remaining}/${it.limit} Scans heute" }
                                ?: if (uiState.cloudSignedInEmail != null) {
                                    "FitStudy Cloud · ${uiState.cloudSignedInEmail} (10 Scans/Tag)"
                                } else {
                                    "FitStudy Cloud (Gast) · 5 Gratis-Scans/Tag"
                                }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, style = MaterialTheme.typography.labelMedium, color = accents.training, modifier = Modifier.weight(1f))
                                if (uiState.cloudSignedInEmail == null) {
                                    TextButton(onClick = onStartGoogleSignIn) { Text("Google-Login") }
                                }
                            }
                        } else if (!uiState.hasApiKeyForActiveProvider) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = accents.nutrition.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accents.nutrition.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Kein KI-API-Schlüssel hinterlegt (${uiState.aiProvider.name}).",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = accents.nutrition
                                    )
                                    Text(
                                        text = "Hinterlege im Profil deinen kostenlosen Gemini-Key oder OpenAI-Key, um Foto-Bodyanalysen zu nutzen.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    OutlinedButton(onClick = onNavigateToAiSettings) {
                                        Text("KI-Einstellungen öffnen")
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                enabled = !uiState.isRunningBodyAnalysis,
                                onClick = { pendingBodyConsentSource = BodyCaptureSource.CAMERA },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (uiState.isRunningBodyAnalysis) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Kamera-Foto", fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedButton(
                                enabled = !uiState.isRunningBodyAnalysis,
                                onClick = { pendingBodyConsentSource = BodyCaptureSource.GALLERY },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Aus Galerie")
                            }
                        }
                    }

                    if (uiState.bodyAnalyses.isEmpty()) {
                        ProCard {
                            Text(
                                text = "Noch keine KI-Bodyanalyse gespeichert. Alle Ergebnisse sind rein unverbindliche Fitness-Hinweise (keine medizinische Diagnose).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = accents.mutedText
                            )
                        }
                    } else {
                        uiState.bodyAnalyses.forEach { entry ->
                            ProCard(accentBorder = accents.sleep) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Auswertung · ${entry.dateIso}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(onClick = { onDeleteBodyAnalysis(entry.id) }) {
                                        Text("Löschen", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                Text("Haltung & Symmetrie", style = MaterialTheme.typography.labelLarge, color = accents.sleep)
                                Text(entry.postureNotes, style = MaterialTheme.typography.bodyMedium)
                                Text("Muskelbalance", style = MaterialTheme.typography.labelLarge, color = accents.training)
                                Text(entry.muscleBalanceNotes, style = MaterialTheme.typography.bodyMedium)
                                val focusLines = entry.focusRecommendations.lines().filter { it.isNotBlank() }
                                if (focusLines.isNotEmpty()) {
                                    Text("Trainingsfokus", style = MaterialTheme.typography.labelLarge, color = accents.nutrition)
                                    focusLines.forEach { line ->
                                        Text("• $line", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                                Text(
                                    text = entry.disclaimerDe,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accents.mutedText
                                )
                            }
                        }
                    }
                }
            }

            AnalyticsSection.COACH_CHAT -> {
                // 1-Tap Free ChatGPT Share Card (works with normal ChatGPT app without API costs!)
                ProCard(accentBorder = accents.water) {
                    SectionHeader(
                        title = "Mit ChatGPT-App verbinden (kostenlos)",
                        subtitle = "Teilt deine aktuellen Fitness-Zahlen direkt als fertigen Prompt",
                        icon = FitStudyIcons.Share,
                        accentColor = accents.water
                    )
                    Text(
                        text = "Du kannst deinen Tagesstand (Kalorien, Eiweiß, Training, Schlaf – ohne Fotos!) mit 1 Tap direkt an deine ChatGPT-App senden oder kopieren.",
                        style = MaterialTheme.typography.bodySmall,
                        color = accents.mutedText
                    )
                    OutlinedButton(
                        onClick = onShareToChatGpt,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(FitStudyIcons.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("An ChatGPT senden / kopieren", fontWeight = FontWeight.SemiBold)
                    }
                }

                // In-App Context-Aware AI Coach Chat (Gemini or OpenAI API)
                ProCard(accentBorder = accents.training) {
                    SectionHeader(
                        title = "In-App KI-Coach (${uiState.aiProvider.name})",
                        subtitle = "Kennt deine Kalorien, Makros, Schlaf & Trainingsplan",
                        icon = FitStudyIcons.Chat,
                        accentColor = accents.training,
                        trailing = if (uiState.coachMessages.isNotEmpty()) {
                            {
                                TextButton(onClick = onClearCoachChat) { Text("Leeren") }
                            }
                        } else null
                    )

                    if (uiState.aiProvider == AiProviderKind.FITSTUDY_CLOUD) {
                        val quota = uiState.cloudQuota
                        Text(
                            text = quota?.let { "FitStudy Cloud · Noch ${it.remaining}/${it.limit} Anfragen heute" }
                                ?: "FitStudy Cloud aktiv – kein eigener API-Key nötig.",
                            style = MaterialTheme.typography.labelMedium,
                            color = accents.training
                        )
                    } else if (!uiState.hasApiKeyForActiveProvider) {
                        Text(
                            text = "Für Antworten direkt in der App hinterlege einen Gemini- oder OpenAI-Key im Profil – oder nutze oben kostenlos 'An ChatGPT senden'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = accents.nutrition
                        )
                        OutlinedButton(onClick = onNavigateToAiSettings) {
                            Text("KI-Key einrichten")
                        }
                    }

                    // Quick Prompt Chips
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Syrisches High-Protein-Abendessen?",
                            "Muskelkater – heute trainieren?",
                            "Günstig 150g Eiweiß am Tag?"
                        ).forEach { quick ->
                            FilterChip(
                                enabled = !uiState.isSendingCoachMessage,
                                selected = false,
                                onClick = { onSendCoachMessage(quick) },
                                label = { Text(quick) }
                            )
                        }
                    }

                    // Chat History
                    if (uiState.coachMessages.isEmpty()) {
                        Text(
                            text = "Stell deinem KI-Coach eine Frage zu Training, Ernährung, Weltküche-Rezepten oder Regeneration.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = accents.mutedText
                        )
                    } else {
                        uiState.coachMessages.takeLast(14).forEach { msg ->
                            val isUser = msg.role.equals("USER", ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isUser) {
                                    accents.training.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (isUser) "Du" else "FitStudy KI-Coach",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isUser) accents.training else accents.water,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = msg.content,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = coachInput,
                            onValueChange = { coachInput = it },
                            label = { Text("Frage an deinen Coach...") },
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = !uiState.isSendingCoachMessage && coachInput.isNotBlank(),
                            onClick = {
                                val text = coachInput
                                coachInput = ""
                                onSendCoachMessage(text)
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (uiState.isSendingCoachMessage) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Senden")
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    // Explicit Privacy Consent Dialog before Body Photo Upload
    pendingBodyConsentSource?.let { src ->
        AlertDialog(
            onDismissRequest = { pendingBodyConsentSource = null },
            title = { Text("Einwilligung zur KI-Bodyanalyse") },
            text = {
                Text(
                    "Dieses eine Foto wird verschlüsselt (HTTPS) an deinen gewählten KI-Anbieter (${uiState.aiProvider.name}) gesendet, um Haltung, Muskelbalance und Trainingsfokus sachlich auszuwerten.\n\n" +
                        "• Deine privaten Fotos in private_vault/ werden niemals hochgeladen.\n" +
                        "• Das Foto wird nicht dauerhaft gespeichert – nur der Text-Bericht.\n" +
                        "• Keine medizinische Diagnose."
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingBodyConsentSource = null
                    when (src) {
                        BodyCaptureSource.CAMERA -> onCaptureBodyPhoto()
                        BodyCaptureSource.GALLERY -> onPickBodyPhoto()
                    }
                }) { Text("Verstanden & fortfahren") }
            },
            dismissButton = {
                TextButton(onClick = { pendingBodyConsentSource = null }) { Text("Abbrechen") }
            }
        )
    }
}
