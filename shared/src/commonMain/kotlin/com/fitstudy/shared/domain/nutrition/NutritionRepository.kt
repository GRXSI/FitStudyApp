package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.core.convertToGrams
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.MealLogEntity
import com.fitstudy.shared.db.RecipeEntity
import com.fitstudy.shared.db.RecipeIngredientEntity
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

data class RecipeIngredientDraft(
    val foodItem: FoodItemEntity,
    val amount: Double,
    val unit: CanonicalUnit
)

class NutritionRepository(
    private val db: FitStudyDatabase,
    private val clock: AppClock = SystemAppClock()
) {
    suspend fun logMeal(
        date: LocalDate,
        mealSlot: String,
        foodItem: FoodItemEntity,
        amount: Double,
        unit: CanonicalUnit,
        loggedAtEpochMillis: Long = clock.nowEpochMillis()
    ): Long {
        val gramsResolved = convertToGrams(
            amount = amount,
            unit = unit,
            gramsPerPiece = foodItem.gramsPerPiece,
            densityGPerMl = foodItem.densityGPerMl
        )
        val factor = gramsResolved / 100.0
        val entry = MealLogEntity(
            dateIso = date.toString(),
            mealSlot = mealSlot,
            foodItemId = foodItem.id.takeIf { it > 0L },
            recipeId = null,
            displayName = foodItem.name,
            amount = amount,
            unit = unit.name,
            gramsResolved = gramsResolved,
            kcal = (foodItem.kcalPer100g * factor).roundToInt(),
            proteinG = foodItem.proteinPer100g * factor,
            carbsG = foodItem.carbsPer100g * factor,
            fatG = foodItem.fatPer100g * factor,
            loggedAtEpochMillis = loggedAtEpochMillis
        )
        return db.mealLogDao().insert(entry)
    }

    suspend fun dailyTotals(date: LocalDate): MacroTotals {
        val entries = db.mealLogDao().entriesForDate(date.toString())
        var kcal = 0
        var protein = 0.0
        var carbs = 0.0
        var fat = 0.0
        for (entry in entries) {
            kcal += entry.kcal
            protein += entry.proteinG
            carbs += entry.carbsG
            fat += entry.fatG
        }
        return MacroTotals(
            kcal = kcal,
            proteinGrams = protein,
            carbsGrams = carbs,
            fatGrams = fat
        )
    }

    suspend fun saveRecipe(
        name: String,
        servings: Int,
        ingredients: List<RecipeIngredientDraft>,
        notes: String = "",
        createdAtEpochMillis: Long = clock.nowEpochMillis()
    ): Long {
        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "Recipe name must not be blank" }
        require(servings > 0) { "servings must be positive, got $servings" }
        require(ingredients.isNotEmpty()) { "Recipe must contain at least one ingredient" }

        val resolvedIngredients = ingredients.map { draft ->
            require(draft.foodItem.id > 0L) {
                "Ingredient food item '${draft.foodItem.name}' must be persisted before saving a recipe"
            }
            val grams = convertToGrams(
                amount = draft.amount,
                unit = draft.unit,
                gramsPerPiece = draft.foodItem.gramsPerPiece,
                densityGPerMl = draft.foodItem.densityGPerMl
            )
            draft to grams
        }

        val recipeId = db.recipeDao().insertRecipe(
            RecipeEntity(
                name = trimmedName,
                servings = servings,
                notes = notes,
                createdAtEpochMillis = createdAtEpochMillis
            )
        )
        val entities = resolvedIngredients.map { (draft, grams) ->
            RecipeIngredientEntity(
                recipeId = recipeId,
                foodItemId = draft.foodItem.id,
                amount = draft.amount,
                unit = draft.unit.name,
                gramsResolved = grams
            )
        }
        db.recipeDao().insertIngredients(entities)
        return recipeId
    }

    suspend fun searchFoods(query: String): List<FoodItemEntity> {
        val hits = db.searchDao().search(query)
        return hits
            .filter { it.entityType == FOOD_ENTITY_TYPE }
            .mapNotNull { db.foodDao().getById(it.entityId) }
    }

    private companion object {
        const val FOOD_ENTITY_TYPE = "FOOD"
    }
}
