package com.fitstudy.app.ui.nutrition

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyUiState
import com.fitstudy.app.ui.components.FitStudyIcons
import com.fitstudy.app.ui.components.ProCard
import com.fitstudy.app.ui.components.SectionHeader
import com.fitstudy.app.ui.components.StatTile
import com.fitstudy.app.ui.components.formatOneDecimalDe
import com.fitstudy.app.ui.components.parseDoubleDe
import com.fitstudy.app.ui.components.parseIntSafe
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.domain.nutrition.RecipeIngredientDraft
import com.fitstudy.shared.domain.nutrition.RecipePantryMatch
import kotlin.math.roundToInt

private val MEAL_SLOTS = listOf("FRÜHSTÜCK", "MITTAG", "ABEND", "SNACK")

private enum class NutritionSection(val labelDe: String) {
    DIARY("Tagebuch"),
    PANTRY_RECIPES("Vorrat & Rezepte"),
    SHOPPING("Einkaufsliste")
}

private enum class FoodSearchSource(val labelDe: String) {
    OFFLINE("Offline-Katalog"),
    ONLINE("Online (Open Food Facts)")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NutritionScreen(
    uiState: FitStudyUiState,
    onSearchFoods: (String) -> Unit,
    onSearchOnlineFoods: (String) -> Unit,
    onLogFood: (FoodItemEntity, Double, CanonicalUnit, String) -> Unit,
    onLogOnlineFood: (FoodItemEntity, Double, CanonicalUnit, String) -> Unit,
    onLogManualFood: (String, Int, Double, Double, Double, Double, String) -> Unit,
    onLookupBarcode: (String) -> Unit,
    onOpenLiveScanner: () -> Unit,
    onSaveRecipe: (String, Int, List<RecipeIngredientDraft>) -> Unit,
    onUpsertPantryItem: (FoodItemEntity, Double, CanonicalUnit) -> Unit,
    onRemovePantryItem: (Long) -> Unit,
    onAddMissingToShoppingList: (RecipePantryMatch) -> Unit,
    onLogRecipeServing: (RecipePantryMatch, String) -> Unit,
    onAddManualShoppingItem: (String, Double, CanonicalUnit) -> Unit,
    onToggleShoppingItem: (Long) -> Unit,
    onDeleteShoppingItem: (Long) -> Unit,
    onClearCheckedShoppingItems: () -> Unit,
    onAddWater: (Int) -> Unit,
    onToggleWaterReminder: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.fitStudyAccents
    var activeSection by remember { mutableStateOf(NutritionSection.DIARY) }
    var searchSource by remember { mutableStateOf(FoodSearchSource.OFFLINE) }
    var selectedSlot by remember { mutableStateOf("MITTAG") }
    var searchInput by remember { mutableStateOf(uiState.foodSearchQuery) }
    var onlineInput by remember { mutableStateOf(uiState.onlineFoodSearchQuery) }
    var barcodeInput by remember { mutableStateOf("") }

    LaunchedEffect(uiState.foodSearchQuery) {
        searchInput = uiState.foodSearchQuery
    }
    LaunchedEffect(uiState.barcodeStatus) {
        if (uiState.barcodeStatus != null) {
            activeSection = NutritionSection.DIARY
            searchSource = FoodSearchSource.OFFLINE
        }
    }

    var logSheetFood by remember { mutableStateOf<Pair<FoodItemEntity, Boolean>?>(null) }
    var pantrySheetFood by remember { mutableStateOf<FoodItemEntity?>(null) }
    var showManualSheet by remember { mutableStateOf(false) }
    var showRecipeSheet by remember { mutableStateOf(false) }

    var manualShopName by remember { mutableStateOf("") }
    var manualShopAmount by remember { mutableStateOf("1") }
    var manualShopUnit by remember { mutableStateOf(CanonicalUnit.PIECE) }

    val burnedTotal = uiState.burnedKcalToday + uiState.activeWorkoutBurnedKcal
    val netKcal = uiState.dailyMacros.kcal - burnedTotal
    val openShopCount = uiState.shoppingItems.count { !it.checked }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Live Scan Quick Action
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Ernährung", style = MaterialTheme.typography.headlineLarge)
                Text(
                    text = "Offline-Katalog · Live-Scanner · Vorrat",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.mutedText
                )
            }
            Button(
                onClick = onOpenLiveScanner,
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = FitStudyIcons.Scanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Scannen")
            }
        }

        // Live Energy & Hydration Strip
        ProCard(accentBorder = accents.nutrition) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatTile(
                    label = "Gegessen",
                    value = "${uiState.dailyMacros.kcal}",
                    sublabel = "E ${uiState.dailyMacros.proteinGrams.roundToInt()}g · KH ${uiState.dailyMacros.carbsGrams.roundToInt()}g",
                    accentColor = accents.nutrition,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "Verbrannt",
                    value = "~$burnedTotal",
                    sublabel = "Netto: $netKcal kcal",
                    accentColor = accents.training,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Wasser: ${uiState.dailyWaterMl} ml",
                    style = MaterialTheme.typography.labelLarge,
                    color = accents.water
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onAddWater(250) }, shape = RoundedCornerShape(10.dp)) {
                        Text("+250")
                    }
                    OutlinedButton(onClick = { onAddWater(500) }, shape = RoundedCornerShape(10.dp)) {
                        Text("+500")
                    }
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

        // Section Switcher (Tagebuch / Vorrat & Rezepte / Einkaufsliste)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NutritionSection.entries.forEach { section ->
                val label = when (section) {
                    NutritionSection.DIARY -> section.labelDe
                    NutritionSection.PANTRY_RECIPES -> "${section.labelDe} (${uiState.pantryItems.size})"
                    NutritionSection.SHOPPING -> "${section.labelDe} ($openShopCount)"
                }
                FilterChip(
                    selected = activeSection == section,
                    onClick = { activeSection = section },
                    label = { Text(label) }
                )
            }
        }

        when (activeSection) {
            NutritionSection.DIARY -> {
                // Meal Slot Chips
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

                // Live Scanner & EAN Lookup Card
                ProCard {
                    SectionHeader(
                        title = "Live-Scanner & Barcode",
                        subtitle = "Kamera-Barcode oder EU-Nährwertetikett",
                        icon = FitStudyIcons.Scanner,
                        accentColor = accents.nutrition
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onOpenLiveScanner,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Kamera Live-Scan")
                        }
                        OutlinedButton(
                            onClick = { showManualSheet = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("+ Manuell")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = barcodeInput,
                            onValueChange = { barcodeInput = it },
                            label = { Text("EAN-Barcode eingeben") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { onLookupBarcode(barcodeInput) }) {
                            Text("Prüfen")
                        }
                    }
                    uiState.barcodeStatus?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodyMedium,
                            color = accents.training
                        )
                    }
                    if (uiState.lastParsedLabel != null) {
                        OutlinedButton(
                            onClick = { showManualSheet = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Ausgelesene Etikett-Werte übernehmen")
                        }
                    }
                }

                // Search Source Toggle (Offline vs Online Open Food Facts)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FoodSearchSource.entries.forEach { src ->
                        FilterChip(
                            selected = searchSource == src,
                            onClick = { searchSource = src },
                            label = { Text(src.labelDe) }
                        )
                    }
                }

                if (searchSource == FoodSearchSource.OFFLINE) {
                    OutlinedTextField(
                        value = searchInput,
                        onValueChange = {
                            searchInput = it
                            onSearchFoods(it)
                        },
                        label = { Text("Lebensmittel im Offline-Katalog suchen") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    uiState.foodSearchResults.take(12).forEach { food ->
                        FoodCatalogRow(
                            food = food,
                            onLogClick = { logSheetFood = food to false },
                            onAddToPantryClick = { pantrySheetFood = food }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = onlineInput,
                            onValueChange = { onlineInput = it },
                            label = { Text("Markenprodukt online suchen (z. B. Skyr)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = !uiState.isSearchingOnline,
                            onClick = { onSearchOnlineFoods(onlineInput) }
                        ) {
                            if (uiState.isSearchingOnline) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Suchen")
                            }
                        }
                    }
                    uiState.onlineSearchStatus?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.labelMedium, color = accents.mutedText)
                    }
                    uiState.onlineFoodSearchResults.take(15).forEach { food ->
                        FoodCatalogRow(
                            food = food,
                            onLogClick = { logSheetFood = food to true },
                            onAddToPantryClick = { pantrySheetFood = food }
                        )
                    }
                }

                // Heute geloggt
                ProCard {
                    SectionHeader(
                        title = "Heute geloggt (${uiState.mealLogsToday.size})",
                        icon = FitStudyIcons.Nutrition,
                        accentColor = accents.nutrition
                    )
                    if (uiState.mealLogsToday.isEmpty()) {
                        Text("Noch keine Einträge für heute.", color = accents.mutedText)
                    } else {
                        uiState.mealLogsToday.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.displayName, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        text = "${entry.mealSlot} · E ${entry.proteinG.roundToInt()}g · KH ${entry.carbsG.roundToInt()}g · F ${entry.fatG.roundToInt()}g",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accents.mutedText
                                    )
                                }
                                Text(
                                    text = "${entry.kcal} kcal",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accents.nutrition
                                )
                            }
                        }
                    }
                }
            }

            NutritionSection.PANTRY_RECIPES -> {
                // Mein Vorrat
                ProCard(accentBorder = accents.training) {
                    SectionHeader(
                        title = "Mein Vorrat (${uiState.pantryItems.size})",
                        subtitle = "Tippe im Katalog auf '+ Vorrat', um Zutaten hinzuzufügen",
                        icon = FitStudyIcons.Nutrition,
                        accentColor = accents.training
                    )
                    if (uiState.pantryItems.isEmpty()) {
                        Text(
                            text = "Noch keine Zutaten im Vorrat. Füge z. B. Haferflocken, Magerquark oder Eier hinzu – die App zeigt dir sofort passende Studenten-Rezepte.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = accents.mutedText
                        )
                    } else {
                        uiState.pantryItems.forEach { itemWithFood ->
                            val item = itemWithFood.item
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.displayName, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        text = "${formatOneDecimalDe(item.amount)} ${unitShortLabel(item.unit)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accents.training
                                    )
                                }
                                TextButton(onClick = { onRemovePantryItem(item.id) }) {
                                    Text("Entfernen")
                                }
                            }
                        }
                    }
                }

                // Was kann ich kochen? (Rezept-Matcher)
                ProCard {
                    SectionHeader(
                        title = "Was kann ich kochen? (${uiState.recipePantryMatches.size})",
                        subtitle = "Mengengenauer Abgleich mit deinem Vorrat",
                        icon = FitStudyIcons.Sparkle,
                        accentColor = accents.nutrition,
                        trailing = {
                            TextButton(onClick = { showRecipeSheet = true }) {
                                Text("+ Rezept")
                            }
                        }
                    )
                    uiState.recipePantryMatches.forEach { match ->
                        val badgeColor = when {
                            match.coveragePercent >= 100 -> accents.training
                            match.coveragePercent >= 50 -> accents.nutrition
                            else -> accents.mutedText
                        }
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
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = match.recipe.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        color = badgeColor.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "${match.coveragePercent}% da",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = badgeColor,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Pro Portion: ${match.perServingMacros.kcal} kcal · E ${match.perServingMacros.proteinGrams.roundToInt()}g · KH ${match.perServingMacros.carbsGrams.roundToInt()}g · F ${match.perServingMacros.fatGrams.roundToInt()}g",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accents.mutedText
                                )
                                if (match.missingIngredients.isNotEmpty()) {
                                    Text(
                                        text = "Fehlt: " + match.missingIngredients.joinToString { delta ->
                                            "${delta.foodName} (${delta.displayAmount.roundToInt()} ${unitShortLabel(delta.displayUnit.name)})"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accents.nutrition
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Button(
                                        onClick = { onLogRecipeServing(match, selectedSlot) },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("1 Port. loggen")
                                    }
                                    if (match.missingIngredients.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = { onAddMissingToShoppingList(match) },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Fehlendes → Einkaufsliste")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            NutritionSection.SHOPPING -> {
                ProCard(accentBorder = accents.water) {
                    SectionHeader(
                        title = "Einkaufsliste ($openShopCount offen)",
                        icon = FitStudyIcons.ShoppingCart,
                        accentColor = accents.water,
                        trailing = {
                            if (uiState.shoppingItems.any { it.checked }) {
                                TextButton(onClick = onClearCheckedShoppingItems) {
                                    Text("Abgehakte leeren")
                                }
                            }
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = manualShopName,
                            onValueChange = { manualShopName = it },
                            label = { Text("Artikel") },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f)
                        )
                        OutlinedTextField(
                            value = manualShopAmount,
                            onValueChange = { manualShopAmount = it },
                            label = { Text("Menge") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                CanonicalUnit.GRAM to "g",
                                CanonicalUnit.MILLILITER to "ml",
                                CanonicalUnit.PIECE to "Stk."
                            ).forEach { (u, lbl) ->
                                FilterChip(
                                    selected = manualShopUnit == u,
                                    onClick = { manualShopUnit = u },
                                    label = { Text(lbl) }
                                )
                            }
                        }
                        Button(onClick = {
                            val amt = parseDoubleDe(manualShopAmount)
                            if (manualShopName.isNotBlank() && amt != null && amt > 0.0) {
                                onAddManualShoppingItem(manualShopName, amt, manualShopUnit)
                                manualShopName = ""
                                manualShopAmount = "1"
                            }
                        }) {
                            Text("+ Hinzu")
                        }
                    }

                    if (uiState.shoppingItems.isEmpty()) {
                        Text(
                            text = "Deine Einkaufsliste ist leer. Fehlende Rezeptzutaten kannst du per 1-Tap aus 'Vorrat & Rezepte' hinzufügen.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = accents.mutedText
                        )
                    } else {
                        uiState.shoppingItems.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Checkbox(
                                        checked = item.checked,
                                        onCheckedChange = { onToggleShoppingItem(item.id) }
                                    )
                                    Column {
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.bodyLarge,
                                            textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
                                        )
                                        Text(
                                            text = "${formatOneDecimalDe(item.amount)} ${unitShortLabel(item.unit)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = accents.mutedText
                                        )
                                    }
                                }
                                TextButton(onClick = { onDeleteShoppingItem(item.id) }) {
                                    Text("×")
                                }
                            }
                        }
                    }
                }
            }
        }

        Text(
            text = "Produktdaten bei Barcode-/Online-Suche: Open Food Facts (ODbL). Basis-Katalog & Rezepte sind 100 % offline nutzbar.",
            style = MaterialTheme.typography.labelMedium,
            color = accents.mutedText
        )
        Spacer(Modifier.height(12.dp))
    }

    // Bottom Sheet: Log food
    logSheetFood?.let { (food, isOnline) ->
        ModalBottomSheet(onDismissRequest = { logSheetFood = null }) {
            LogFoodSheetContent(
                food = food,
                mealSlot = selectedSlot,
                actionLabel = "Zu $selectedSlot hinzufügen",
                onConfirm = { amount, unit ->
                    if (isOnline) {
                        onLogOnlineFood(food, amount, unit, selectedSlot)
                    } else {
                        onLogFood(food, amount, unit, selectedSlot)
                    }
                    logSheetFood = null
                },
                onDismiss = { logSheetFood = null }
            )
        }
    }

    // Bottom Sheet: Add to Pantry
    pantrySheetFood?.let { food ->
        ModalBottomSheet(onDismissRequest = { pantrySheetFood = null }) {
            LogFoodSheetContent(
                food = food,
                mealSlot = "Vorrat",
                actionLabel = "In Vorrat speichern",
                onConfirm = { amount, unit ->
                    onUpsertPantryItem(food, amount, unit)
                    pantrySheetFood = null
                },
                onDismiss = { pantrySheetFood = null }
            )
        }
    }

    // Bottom Sheet: Manual Food Entry
    if (showManualSheet) {
        ModalBottomSheet(onDismissRequest = { showManualSheet = false }) {
            ManualFoodSheetContent(
                mealSlot = selectedSlot,
                initialKcal = uiState.lastParsedLabel?.kcal?.toString().orEmpty(),
                initialProtein = uiState.lastParsedLabel?.proteinGrams?.toString().orEmpty(),
                initialCarbs = uiState.lastParsedLabel?.carbsGrams?.toString().orEmpty(),
                initialFat = uiState.lastParsedLabel?.fatGrams?.toString().orEmpty(),
                onDismiss = { showManualSheet = false },
                onConfirm = { name, kcal, p, c, f, grams ->
                    onLogManualFood(name, kcal, p, c, f, grams, selectedSlot)
                    showManualSheet = false
                }
            )
        }
    }

    // Bottom Sheet: New Recipe
    if (showRecipeSheet) {
        ModalBottomSheet(onDismissRequest = { showRecipeSheet = false }) {
            SimpleRecipeSheetContent(
                availableFoods = uiState.foodSearchResults,
                onDismiss = { showRecipeSheet = false },
                onConfirm = { name, servings, ingredients ->
                    onSaveRecipe(name, servings, ingredients)
                    showRecipeSheet = false
                }
            )
        }
    }
}

@Composable
private fun FoodCatalogRow(
    food: FoodItemEntity,
    onLogClick: () -> Unit,
    onAddToPantryClick: () -> Unit
) {
    val accents = MaterialTheme.fitStudyAccents
    ProCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(food.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${food.kcalPer100g} kcal · E ${formatOneDecimalDe(food.proteinPer100g)} · KH ${formatOneDecimalDe(food.carbsPer100g)} · F ${formatOneDecimalDe(food.fatPer100g)} /100g",
                    style = MaterialTheme.typography.labelMedium,
                    color = accents.mutedText
                )
            }
            Row {
                TextButton(onClick = onAddToPantryClick) { Text("+ Vorrat") }
                TextButton(onClick = onLogClick) { Text("Loggen") }
            }
        }
    }
}

private fun unitShortLabel(rawUnit: String): String = when (rawUnit) {
    CanonicalUnit.GRAM.name -> "g"
    CanonicalUnit.MILLILITER.name -> "ml"
    CanonicalUnit.PIECE.name -> "Stk."
    else -> rawUnit
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogFoodSheetContent(
    food: FoodItemEntity,
    mealSlot: String,
    actionLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (Double, CanonicalUnit) -> Unit
) {
    var amountInput by remember { mutableStateOf("100") }
    var unit by remember { mutableStateOf(CanonicalUnit.GRAM) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(food.name, style = MaterialTheme.typography.titleLarge)
        Text("Ziel: $mealSlot · ${food.kcalPer100g} kcal / 100 g", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = amountInput,
            onValueChange = { amountInput = it; error = null },
            label = { Text("Menge") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = unit == CanonicalUnit.GRAM, onClick = { unit = CanonicalUnit.GRAM }, label = { Text("g") })
            FilterChip(selected = unit == CanonicalUnit.MILLILITER, onClick = { unit = CanonicalUnit.MILLILITER }, label = { Text("ml") })
            if (food.gramsPerPiece != null) {
                FilterChip(selected = unit == CanonicalUnit.PIECE, onClick = { unit = CanonicalUnit.PIECE }, label = { Text("Stück") })
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Abbrechen") }
            Button(
                onClick = {
                    val amount = parseDoubleDe(amountInput)
                    if (amount == null || amount <= 0.0) {
                        error = "Bitte eine gültige Menge (> 0) eingeben."
                    } else {
                        onConfirm(amount, unit)
                    }
                },
                modifier = Modifier.weight(1.4f)
            ) { Text(actionLabel) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ManualFoodSheetContent(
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Manueller Eintrag ($mealSlot)", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = name, onValueChange = { name = it; error = null }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = kcal, onValueChange = { kcal = it; error = null }, label = { Text("kcal pro 100 g") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = protein, onValueChange = { protein = it; error = null }, label = { Text("E (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(value = carbs, onValueChange = { carbs = it; error = null }, label = { Text("KH (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(value = fat, onValueChange = { fat = it; error = null }, label = { Text("F (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
        }
        OutlinedTextField(value = grams, onValueChange = { grams = it; error = null }, label = { Text("Portionsmenge (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Abbrechen") }
            Button(
                onClick = {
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
                        else -> onConfirm(name.trim(), parsedKcal, parsedP, parsedC, parsedF, parsedG)
                    }
                },
                modifier = Modifier.weight(1.4f)
            ) { Text("Speichern") }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SimpleRecipeSheetContent(
    availableFoods: List<FoodItemEntity>,
    onDismiss: () -> Unit,
    onConfirm: (String, Int, List<RecipeIngredientDraft>) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var servings by remember { mutableStateOf("2") }
    var selectedFood by remember(availableFoods) { mutableStateOf(availableFoods.firstOrNull()) }
    var amount by remember { mutableStateOf("100") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Neues Rezept erstellen", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(value = name, onValueChange = { name = it; error = null }, label = { Text("Rezeptname") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = servings, onValueChange = { servings = it; error = null }, label = { Text("Portionen") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = amount, onValueChange = { amount = it; error = null }, label = { Text("Zutat (g)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
        }
        Text("Hauptzutat wählen:", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            availableFoods.take(12).forEach { candidate ->
                FilterChip(
                    selected = selectedFood?.id == candidate.id,
                    onClick = { selectedFood = candidate; error = null },
                    label = { Text(candidate.name) }
                )
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Abbrechen") }
            Button(
                onClick = {
                    val food = selectedFood
                    val parsedServings = parseIntSafe(servings)
                    val grams = parseDoubleDe(amount)
                    when {
                        name.isBlank() -> error = "Bitte gib einen Rezeptnamen ein."
                        parsedServings == null || parsedServings <= 0 -> error = "Bitte gültige Portionen (> 0) eingeben."
                        food == null -> error = "Bitte wähle eine Zutat aus."
                        grams == null || grams <= 0.0 -> error = "Bitte gültige Zutat-Menge (> 0 g) eingeben."
                        else -> onConfirm(name.trim(), parsedServings, listOf(RecipeIngredientDraft(food, grams, CanonicalUnit.GRAM)))
                    }
                },
                modifier = Modifier.weight(1.4f)
            ) { Text("Rezept speichern") }
        }
        Spacer(Modifier.height(16.dp))
    }
}
