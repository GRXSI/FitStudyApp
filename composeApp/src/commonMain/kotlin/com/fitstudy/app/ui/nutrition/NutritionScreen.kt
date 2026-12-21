package com.fitstudy.app.ui.nutrition

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.domain.nutrition.RecipeIngredientDraft
import kotlin.math.roundToInt

private val MEAL_SLOTS = listOf("FRÜHSTÜCK", "MITTAG", "ABEND", "SNACK")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NutritionScreen(
    uiState: FitStudyUiState,
    onSearchFoods: (String) -> Unit,
    onLogFood: (FoodItemEntity, Double, CanonicalUnit, String) -> Unit,
    onLogManualFood: (String, Int, Double, Double, Double, Double, String) -> Unit,
    onLookupBarcode: (String) -> Unit,
    onRequestScanLabel: () -> Unit,
    onSaveRecipe: (String, Int, List<RecipeIngredientDraft>) -> Unit,
    onAddWater: (Int) -> Unit,
    onToggleWaterReminder: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSlot by remember { mutableStateOf("MITTAG") }
    var searchInput by remember { mutableStateOf(uiState.foodSearchQuery) }
    var barcodeInput by remember { mutableStateOf("") }
    var logDialogFood by remember { mutableStateOf<FoodItemEntity?>(null) }
    var showManualDialog by remember { mutableStateOf(false) }
    var showRecipeDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Ernährung", style = MaterialTheme.typography.headlineMedium)

        // Tagesbilanz
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${uiState.dailyMacros.kcal} kcal · E ${uiState.dailyMacros.proteinGrams.roundToInt()} g · KH ${uiState.dailyMacros.carbsGrams.roundToInt()} g · F ${uiState.dailyMacros.fatGrams.roundToInt()} g",
                    style = MaterialTheme.typography.titleMedium
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Wasser: ${uiState.dailyWaterMl} ml",
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { onAddWater(250) }) { Text("+250") }
                        OutlinedButton(onClick = { onAddWater(500) }) { Text("+500") }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Trink-Erinnerung (alle 2 Std.)", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = uiState.waterReminderEnabled,
                        onCheckedChange = onToggleWaterReminder
                    )
                }
            }
        }

        // Mahlzeit-Slot
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MEAL_SLOTS.forEach { slot ->
                FilterChip(
                    selected = selectedSlot == slot,
                    onClick = { selectedSlot = slot },
                    label = { Text(slot.lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }
        }

        // Barcode / OCR Scan
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Barcode & Nährwertetikett", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = barcodeInput,
                        onValueChange = { barcodeInput = it },
                        label = { Text("EAN-Barcode") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { onLookupBarcode(barcodeInput) }) {
                        Text("Suchen")
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = onRequestScanLabel) {
                        Text("Etikett / Barcode scannen")
                    }
                    OutlinedButton(onClick = { showManualDialog = true }) {
                        Text("+ Manuell")
                    }
                }
                uiState.barcodeStatus?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }

        // FTS5 Suche & Katalog
        OutlinedTextField(
            value = searchInput,
            onValueChange = {
                searchInput = it
                onSearchFoods(it)
            },
            label = { Text("Lebensmittel suchen (Offline-Katalog)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        uiState.foodSearchResults.take(12).forEach { food ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(food.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${food.kcalPer100g} kcal · E ${formatOneDecimalDe(food.proteinPer100g)} · KH ${formatOneDecimalDe(food.carbsPer100g)} · F ${formatOneDecimalDe(food.fatPer100g)} (pro 100 g)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { logDialogFood = food }) {
                        Text("Loggen")
                    }
                }
            }
        }

        // Rezepte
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
                    Text("Eigene Rezepte (${uiState.recipes.size})", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showRecipeDialog = true }) {
                        Text("+ Rezept")
                    }
                }
                uiState.recipes.forEach { recipe ->
                    Text("• ${recipe.name} (${recipe.servings} Portionen)")
                }
            }
        }

        // Tagesprotokoll
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Heute geloggt (${uiState.mealLogsToday.size})", style = MaterialTheme.typography.titleMedium)
                if (uiState.mealLogsToday.isEmpty()) {
                    Text(
                        "Noch keine Einträge für heute.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.mealLogsToday.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${entry.displayName} (${formatOneDecimalDe(entry.gramsResolved)} g)")
                            Text("${entry.kcal} kcal")
                        }
                    }
                }
            }
        }

        Text(
            text = "Produktdaten bei Barcode-Abruf: Open Food Facts (ODbL). Basis-Katalog wird lokal gespeichert.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    logDialogFood?.let { food ->
        LogFoodDialog(
            food = food,
            mealSlot = selectedSlot,
            onDismiss = { logDialogFood = null },
            onConfirm = { amount, unit ->
                onLogFood(food, amount, unit, selectedSlot)
                logDialogFood = null
            }
        )
    }

    if (showManualDialog) {
        ManualFoodDialog(
            mealSlot = selectedSlot,
            initialKcal = uiState.lastParsedLabel?.kcal?.toString().orEmpty(),
            initialProtein = uiState.lastParsedLabel?.proteinGrams?.toString().orEmpty(),
            initialCarbs = uiState.lastParsedLabel?.carbsGrams?.toString().orEmpty(),
            initialFat = uiState.lastParsedLabel?.fatGrams?.toString().orEmpty(),
            onDismiss = { showManualDialog = false },
            onConfirm = { name, kcal, p, c, f, grams ->
                onLogManualFood(name, kcal, p, c, f, grams, selectedSlot)
                showManualDialog = false
            }
        )
    }

    if (showRecipeDialog) {
        SimpleRecipeDialog(
            availableFoods = uiState.foodSearchResults,
            onDismiss = { showRecipeDialog = false },
            onConfirm = { name, servings, ingredients ->
                onSaveRecipe(name, servings, ingredients)
                showRecipeDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogFoodDialog(
    food: FoodItemEntity,
    mealSlot: String,
    onDismiss: () -> Unit,
    onConfirm: (Double, CanonicalUnit) -> Unit
) {
    var amountInput by remember { mutableStateOf("100") }
    var unit by remember { mutableStateOf(CanonicalUnit.GRAM) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(food.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mahlzeit: $mealSlot", style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = {
                        amountInput = it
                        error = null
                    },
                    label = { Text("Menge") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = unit == CanonicalUnit.GRAM,
                        onClick = { unit = CanonicalUnit.GRAM },
                        label = { Text("g") }
                    )
                    FilterChip(
                        selected = unit == CanonicalUnit.MILLILITER,
                        onClick = { unit = CanonicalUnit.MILLILITER },
                        label = { Text("ml") }
                    )
                    if (food.gramsPerPiece != null) {
                        FilterChip(
                            selected = unit == CanonicalUnit.PIECE,
                            onClick = { unit = CanonicalUnit.PIECE },
                            label = { Text("Stück") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val amount = parseDoubleDe(amountInput)
                if (amount == null || amount <= 0.0) {
                    error = "Bitte eine gültige Menge (> 0) eingeben."
                } else {
                    onConfirm(amount, unit)
                }
            }) {
                Text("Hinzufügen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

@Composable
private fun ManualFoodDialog(
    mealSlot: String,
    initialKcal: String,
    initialProtein: String,
    initialCarbs: String,
    initialFat: String,
    onDismiss: () -> Unit,
    onConfirm: (String, Int, Double, Double, Double, Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf(initialKcal) }
    var protein by remember { mutableStateOf(initialProtein) }
    var carbs by remember { mutableStateOf(initialCarbs) }
    var fat by remember { mutableStateOf(initialFat) }
    var grams by remember { mutableStateOf("100") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manueller Eintrag ($mealSlot)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it; error = null }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = kcal, onValueChange = { kcal = it; error = null }, label = { Text("kcal pro 100 g") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = protein, onValueChange = { protein = it; error = null }, label = { Text("E (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = carbs, onValueChange = { carbs = it; error = null }, label = { Text("KH (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = fat, onValueChange = { fat = it; error = null }, label = { Text("F (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = grams, onValueChange = { grams = it; error = null }, label = { Text("Menge (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val parsedKcal = parseIntSafe(kcal)
                val parsedP = parseDoubleDe(protein)
                val parsedC = parseDoubleDe(carbs)
                val parsedF = parseDoubleDe(fat)
                val parsedG = parseDoubleDe(grams)
                when {
                    name.isBlank() -> error = "Bitte gib einen Namen ein."
                    parsedKcal == null || parsedKcal < 0 -> error = "Bitte gültige kcal (>= 0) eingeben."
                    parsedP == null || parsedP < 0.0 -> error = "Bitte gültiges Eiweiß (>= 0 g) eingeben."
                    parsedC == null || parsedC < 0.0 -> error = "Bitte gültige Kohlenhydrate (>= 0 g) eingeben."
                    parsedF == null || parsedF < 0.0 -> error = "Bitte gültiges Fett (>= 0 g) eingeben."
                    parsedG == null || parsedG <= 0.0 -> error = "Bitte eine gültige Menge (> 0 g) eingeben."
                    else -> {
                        error = null
                        onConfirm(name.trim(), parsedKcal, parsedP, parsedC, parsedF, parsedG)
                    }
                }
            }) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

@Composable
private fun SimpleRecipeDialog(
    availableFoods: List<FoodItemEntity>,
    onDismiss: () -> Unit,
    onConfirm: (String, Int, List<RecipeIngredientDraft>) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var servings by remember { mutableStateOf("2") }
    var selectedFood by remember(availableFoods) { mutableStateOf(availableFoods.firstOrNull()) }
    var amount by remember { mutableStateOf("100") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neues Rezept") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it; error = null }, label = { Text("Rezeptname") }, singleLine = true)
                OutlinedTextField(value = servings, onValueChange = { servings = it; error = null }, label = { Text("Portionen") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(value = amount, onValueChange = { amount = it; error = null }, label = { Text("Zutat-Menge (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                Text("Zutat wählen:", style = MaterialTheme.typography.labelLarge)
                if (availableFoods.isEmpty()) {
                    Text(
                        text = "Keine Lebensmittel im aktuellen Suchergebnis verfügbar.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableFoods.take(12).forEach { candidate ->
                            FilterChip(
                                selected = selectedFood?.id == candidate.id,
                                onClick = {
                                    selectedFood = candidate
                                    error = null
                                },
                                label = { Text(candidate.name) }
                            )
                        }
                    }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val food = selectedFood
                val parsedServings = parseIntSafe(servings)
                val grams = parseDoubleDe(amount)
                when {
                    name.isBlank() -> error = "Bitte gib einen Rezeptnamen ein."
                    parsedServings == null || parsedServings <= 0 -> error = "Bitte gültige Portionen (> 0) eingeben."
                    food == null -> error = "Bitte wähle eine Zutat aus."
                    grams == null || grams <= 0.0 -> error = "Bitte eine gültige Zutat-Menge (> 0 g) eingeben."
                    else -> {
                        error = null
                        onConfirm(
                            name.trim(),
                            parsedServings,
                            listOf(RecipeIngredientDraft(food, grams, CanonicalUnit.GRAM))
                        )
                    }
                }
            }) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
