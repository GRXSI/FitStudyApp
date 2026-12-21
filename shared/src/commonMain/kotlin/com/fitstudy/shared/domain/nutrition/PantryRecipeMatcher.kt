package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.convertToGrams
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.PantryItemEntity
import com.fitstudy.shared.db.RecipeEntity
import com.fitstudy.shared.db.RecipeIngredientEntity
import kotlin.math.ceil
import kotlin.math.roundToInt

data class ResolvedRecipeIngredient(
    val ingredient: RecipeIngredientEntity,
    val food: FoodItemEntity
)

data class RecipeWithIngredients(
    val recipe: RecipeEntity,
    val ingredients: List<ResolvedRecipeIngredient>
)

data class PantryItemWithFood(
    val item: PantryItemEntity,
    val food: FoodItemEntity?
)

data class MissingIngredientDelta(
    val foodName: String,
    val canonicalId: String?,
    val missingGrams: Double,
    val displayUnit: CanonicalUnit,
    val displayAmount: Double
)

data class RecipePantryMatch(
    val recipe: RecipeEntity,
    val perServingMacros: MacroTotals,
    val coveragePercent: Int,
    val missingIngredients: List<MissingIngredientDelta>
)

/**
 * Quantity-aware pantry-to-recipe matcher.
 * Matches ingredients primarily by [FoodItemEntity.canonicalId] and falls back to [FoodItemEntity.id],
 * normalizing quantities into gram equivalents via [convertToGrams].
 */
object PantryRecipeMatcher {

    fun matchRecipes(
        recipes: List<RecipeWithIngredients>,
        pantryItems: List<PantryItemWithFood>
    ): List<RecipePantryMatch> {
        val availableByCanonical = mutableMapOf<String, Double>()
        val availableByFoodId = mutableMapOf<Long, Double>()

        for (p in pantryItems) {
            val unit = CanonicalUnit.entries.firstOrNull { it.name == p.item.unit } ?: CanonicalUnit.GRAM
            val grams = safeGrams(
                amount = p.item.amount,
                unit = unit,
                food = p.food
            )
            if (grams <= 0.0) continue
            val canonical = p.item.canonicalId?.takeIf { it.isNotBlank() } ?: p.food?.canonicalId?.takeIf { it.isNotBlank() }
            if (canonical != null) {
                availableByCanonical[canonical] = (availableByCanonical[canonical] ?: 0.0) + grams
            }
            val foodId = p.item.foodItemId ?: p.food?.id
            if (foodId != null && foodId > 0L) {
                availableByFoodId[foodId] = (availableByFoodId[foodId] ?: 0.0) + grams
            }
        }

        return recipes.map { entry ->
            val macroInputs = entry.ingredients.map { resolved ->
                val unit = CanonicalUnit.entries.firstOrNull { it.name == resolved.ingredient.unit } ?: CanonicalUnit.GRAM
                RecipeIngredientInput(
                    amount = resolved.ingredient.amount,
                    unit = unit,
                    gramsPerPiece = resolved.food.gramsPerPiece,
                    densityGPerMl = resolved.food.densityGPerMl,
                    kcalPer100g = resolved.food.kcalPer100g,
                    proteinPer100g = resolved.food.proteinPer100g,
                    carbsPer100g = resolved.food.carbsPer100g,
                    fatPer100g = resolved.food.fatPer100g
                )
            }
            val perServing = if (macroInputs.isEmpty()) {
                MacroTotals(0, 0.0, 0.0, 0.0)
            } else {
                RecipeCalculator.calculatePerServing(macroInputs, entry.recipe.servings.coerceAtLeast(1))
            }

            if (entry.ingredients.isEmpty()) {
                return@map RecipePantryMatch(
                    recipe = entry.recipe,
                    perServingMacros = perServing,
                    coveragePercent = 0,
                    missingIngredients = emptyList()
                )
            }

            var fractionSum = 0.0
            val missing = mutableListOf<MissingIngredientDelta>()

            for (resolved in entry.ingredients) {
                val neededGrams = resolved.ingredient.gramsResolved.coerceAtLeast(0.0)
                if (neededGrams <= 0.0) {
                    fractionSum += 1.0
                    continue
                }
                val canonical = resolved.food.canonicalId?.takeIf { it.isNotBlank() }
                val availableGrams = when {
                    canonical != null -> availableByCanonical[canonical] ?: availableByFoodId[resolved.food.id] ?: 0.0
                    else -> availableByFoodId[resolved.food.id] ?: 0.0
                }
                val coveredRatio = (availableGrams / neededGrams).coerceIn(0.0, 1.0)
                fractionSum += coveredRatio

                val shortfallGrams = neededGrams - availableGrams
                if (shortfallGrams > EPSILON_GRAMS) {
                    val originalUnit = CanonicalUnit.entries.firstOrNull { it.name == resolved.ingredient.unit }
                        ?: CanonicalUnit.GRAM
                    val (displayUnit, displayAmount) = formatDisplayShortfall(
                        shortfallGrams = shortfallGrams,
                        preferredUnit = originalUnit,
                        food = resolved.food
                    )
                    missing.add(
                        MissingIngredientDelta(
                            foodName = resolved.food.name,
                            canonicalId = canonical,
                            missingGrams = shortfallGrams,
                            displayUnit = displayUnit,
                            displayAmount = displayAmount
                        )
                    )
                }
            }

            val coveragePercent = ((fractionSum / entry.ingredients.size) * 100.0)
                .roundToInt()
                .coerceIn(0, 100)

            RecipePantryMatch(
                recipe = entry.recipe,
                perServingMacros = perServing,
                coveragePercent = coveragePercent,
                missingIngredients = missing
            )
        }.sortedWith(
            compareByDescending<RecipePantryMatch> { it.coveragePercent }
                .thenBy { it.missingIngredients.size }
                .thenBy { it.recipe.name }
        )
    }

    private fun safeGrams(amount: Double, unit: CanonicalUnit, food: FoodItemEntity?): Double {
        if (!amount.isFinite() || amount <= 0.0) return 0.0
        return try {
            convertToGrams(
                amount = amount,
                unit = unit,
                gramsPerPiece = food?.gramsPerPiece,
                densityGPerMl = food?.densityGPerMl ?: 1.0
            )
        } catch (_: IllegalArgumentException) {
            amount
        }
    }

    private fun formatDisplayShortfall(
        shortfallGrams: Double,
        preferredUnit: CanonicalUnit,
        food: FoodItemEntity
    ): Pair<CanonicalUnit, Double> = when (preferredUnit) {
        CanonicalUnit.PIECE -> {
            val gpp = food.gramsPerPiece
            if (gpp != null && gpp > 0.0) {
                CanonicalUnit.PIECE to ceil(shortfallGrams / gpp)
            } else {
                CanonicalUnit.GRAM to shortfallGrams.roundToInt().toDouble()
            }
        }
        CanonicalUnit.MILLILITER -> {
            val density = if (food.densityGPerMl > 0.0) food.densityGPerMl else 1.0
            CanonicalUnit.MILLILITER to (shortfallGrams / density).roundToInt().toDouble().coerceAtLeast(1.0)
        }
        CanonicalUnit.GRAM -> CanonicalUnit.GRAM to shortfallGrams.roundToInt().toDouble().coerceAtLeast(1.0)
    }

    private const val EPSILON_GRAMS = 0.5
}
