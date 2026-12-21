package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.convertToGrams
import kotlin.math.roundToInt

data class RecipeIngredientInput(
    val amount: Double,
    val unit: CanonicalUnit,
    val gramsPerPiece: Double?,
    val densityGPerMl: Double = 1.0,
    val kcalPer100g: Int,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double
)

data class MacroTotals(
    val kcal: Int,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double
)

object RecipeCalculator {
    fun calculatePerServing(
        ingredients: List<RecipeIngredientInput>,
        servings: Int
    ): MacroTotals {
        require(servings > 0) { "servings must be positive, got $servings" }

        var totalKcal = 0.0
        var totalProtein = 0.0
        var totalCarbs = 0.0
        var totalFat = 0.0

        for (ingredient in ingredients) {
            val grams = convertToGrams(
                amount = ingredient.amount,
                unit = ingredient.unit,
                gramsPerPiece = ingredient.gramsPerPiece,
                densityGPerMl = ingredient.densityGPerMl
            )
            val factor = grams / 100.0
            totalKcal += ingredient.kcalPer100g * factor
            totalProtein += ingredient.proteinPer100g * factor
            totalCarbs += ingredient.carbsPer100g * factor
            totalFat += ingredient.fatPer100g * factor
        }

        val divisor = servings.toDouble()
        return MacroTotals(
            kcal = (totalKcal / divisor).roundToInt(),
            proteinGrams = totalProtein / divisor,
            carbsGrams = totalCarbs / divisor,
            fatGrams = totalFat / divisor
        )
    }
}
