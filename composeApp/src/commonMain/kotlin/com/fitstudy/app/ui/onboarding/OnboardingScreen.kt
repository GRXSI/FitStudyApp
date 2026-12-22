package com.fitstudy.app.ui.onboarding

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.components.ProCard
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.app.ui.components.parseLocalDateFlexible
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    errorMessage: String?,
    onSubmit: (UserProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.fitStudyAccents
    var birthDateInput by remember { mutableStateOf("") }
    var selectedSex by remember { mutableStateOf(Sex.MALE) }
    var heightInput by remember { mutableStateOf("180") }
    var weightInput by remember { mutableStateOf("75") }
    var activityLevel by remember { mutableStateOf(ActivityLevel.MODERATE) }
    var goal by remember { mutableStateOf(GoalType.MAINTAIN) }
    var weeklyTrainingInput by remember { mutableStateOf("4") }
    var sleepTargetInput by remember { mutableStateOf("8,0") }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    val displayedError = localValidationError ?: errorMessage

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Athletic Welcome Hero Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(accents.heroStart, accents.heroEnd)))
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "FITSTUDY · v2.0",
                        style = MaterialTheme.typography.labelMedium,
                        color = accents.training,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Training, Weltküche & KI-Coach in einer App",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Offline-First, privat und werbefrei – mit optionaler Gemini- & ChatGPT-KI. Richte dein Profil ein (ab 16 Jahren).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD8E4EA)
                    )
                }
            }

            ProCard {
                OutlinedTextField(
                    value = birthDateInput,
                    onValueChange = {
                        birthDateInput = it
                        localValidationError = null
                    },
                    label = { Text("Geburtsdatum (JJJJ-MM-TT oder TT.MM.JJJJ)") },
                    placeholder = { Text("JJJJ-MM-TT") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Geschlecht", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(selected = selectedSex == Sex.MALE, onClick = { selectedSex = Sex.MALE }, label = { Text("Männlich") })
                    FilterChip(selected = selectedSex == Sex.FEMALE, onClick = { selectedSex = Sex.FEMALE }, label = { Text("Weiblich") })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = heightInput,
                        onValueChange = { heightInput = it },
                        label = { Text("Größe (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = weightInput,
                        onValueChange = { weightInput = it },
                        label = { Text("Gewicht (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Aktivitätslevel", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = activityLevel == ActivityLevel.SEDENTARY, onClick = { activityLevel = ActivityLevel.SEDENTARY }, label = { Text("Wenig") })
                    FilterChip(selected = activityLevel == ActivityLevel.LIGHT, onClick = { activityLevel = ActivityLevel.LIGHT }, label = { Text("Leicht") })
                    FilterChip(selected = activityLevel == ActivityLevel.MODERATE, onClick = { activityLevel = ActivityLevel.MODERATE }, label = { Text("Mittel") })
                    FilterChip(selected = activityLevel == ActivityLevel.ACTIVE, onClick = { activityLevel = ActivityLevel.ACTIVE }, label = { Text("Aktiv") })
                }

                Text("Ziel", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(selected = goal == GoalType.LOSE, onClick = { goal = GoalType.LOSE }, label = { Text("Abnehmen") })
                    FilterChip(selected = goal == GoalType.MAINTAIN, onClick = { goal = GoalType.MAINTAIN }, label = { Text("Halten") })
                    FilterChip(selected = goal == GoalType.GAIN, onClick = { goal = GoalType.GAIN }, label = { Text("Aufbau") })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = weeklyTrainingInput,
                        onValueChange = { weeklyTrainingInput = it },
                        label = { Text("Training/Wo. (1–7)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sleepTargetInput,
                        onValueChange = { sleepTargetInput = it },
                        label = { Text("Schlafziel (Std.)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (displayedError != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = displayedError,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = {
                    val birthDate = parseLocalDateFlexible(birthDateInput)
                    val heightCm = parseDoubleDe(heightInput)
                    val weightKg = parseDoubleDe(weightInput)
                    val weeklyTarget = parseIntSafe(weeklyTrainingInput)
                    val sleepHours = parseDoubleDe(sleepTargetInput)

                    when {
                        birthDate == null ->
                            localValidationError = "Bitte gib ein gültiges Geburtsdatum ein (z. B. 2004-05-15)."
                        heightCm == null || heightCm !in 100.0..250.0 ->
                            localValidationError = "Bitte gib eine gültige Körpergröße zwischen 100 und 250 cm ein."
                        weightKg == null || weightKg !in 25.0..350.0 ->
                            localValidationError = "Bitte gib ein gültiges Gewicht zwischen 25 und 350 kg ein."
                        weeklyTarget == null || weeklyTarget !in 1..7 ->
                            localValidationError = "Das Wochenziel für Training muss zwischen 1 und 7 Tagen liegen."
                        sleepHours == null || sleepHours !in 4.0..12.0 ->
                            localValidationError = "Das Schlafziel muss zwischen 4 und 12 Stunden liegen."
                        else -> {
                            localValidationError = null
                            onSubmit(
                                UserProfile(
                                    birthDate = birthDate,
                                    sex = selectedSex,
                                    heightCm = heightCm,
                                    weightKg = weightKg,
                                    activityLevel = activityLevel,
                                    goal = goal,
                                    weeklyTrainingTarget = weeklyTarget,
                                    sleepTargetHours = sleepHours
                                )
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Profil speichern & starten", fontWeight = FontWeight.Bold)
            }

            Text(
                text = "Hinweis: Alle Daten und Fotos bleiben ausschließlich lokal auf deinem Gerät.",
                style = MaterialTheme.typography.labelMedium,
                color = accents.mutedText
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}
