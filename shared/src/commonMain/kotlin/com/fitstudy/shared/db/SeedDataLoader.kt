package com.fitstudy.shared.db

import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.convertToGrams
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class SeedStats(
    val foodsInserted: Int,
    val exercisesInserted: Int,
    val recipesInserted: Int = 0
)

@Serializable
private data class SeedFoodDto(
    val canonicalId: String,
    val name: String,
    val kcalPer100g: Int,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val gramsPerPiece: Double? = null,
    val densityGPerMl: Double = 1.0,
    val barcode: String? = null,
    val sourceAttribution: String = DEFAULT_SOURCE_ATTRIBUTION
)

@Serializable
private data class SeedExerciseDto(
    val canonicalId: String,
    val name: String,
    val category: String,
    val primaryMuscle: String,
    val equipment: String,
    val instructions: String
)

@Serializable
private data class SeedRecipeIngredientDto(
    val canonicalId: String,
    val amount: Double,
    val unit: String
)

@Serializable
private data class SeedRecipeDto(
    val name: String,
    val servings: Int = 1,
    val notes: String = "",
    val ingredients: List<SeedRecipeIngredientDto>
)

private const val DEFAULT_SOURCE_ATTRIBUTION = "FitStudy DACH Basis-Katalog"
private const val FOODS_SEED_PATH = "seed/staple_foods_de.json"
private const val EXERCISES_SEED_PATH = "seed/exercises_de.json"
private const val RECIPES_SEED_PATH = "seed/starter_recipes_de.json"

object SeedDataLoader {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun seedIfEmpty(db: FitStudyDatabase): SeedStats {
        val foodsInserted = if (db.foodDao().count() == 0) {
            val rawFoods = loadSeedResource(FOODS_SEED_PATH)
            val parsedFoods = json.decodeFromString<List<SeedFoodDto>>(rawFoods)
            val entities = parsedFoods.map { dto ->
                FoodItemEntity(
                    canonicalId = dto.canonicalId,
                    barcode = dto.barcode,
                    name = dto.name,
                    kcalPer100g = dto.kcalPer100g,
                    proteinPer100g = dto.proteinPer100g,
                    carbsPer100g = dto.carbsPer100g,
                    fatPer100g = dto.fatPer100g,
                    gramsPerPiece = dto.gramsPerPiece,
                    densityGPerMl = dto.densityGPerMl,
                    sourceAttribution = dto.sourceAttribution
                )
            }
            db.foodDao().insertAll(entities).count { it != -1L }
        } else {
            0
        }

        val exercisesInserted = if (db.exerciseDao().count() == 0) {
            val rawExercises = loadSeedResource(EXERCISES_SEED_PATH)
            val parsedExercises = json.decodeFromString<List<SeedExerciseDto>>(rawExercises)
            val entities = parsedExercises.map { dto ->
                ExerciseEntity(
                    canonicalId = dto.canonicalId,
                    name = dto.name,
                    category = dto.category,
                    primaryMuscle = dto.primaryMuscle,
                    equipment = dto.equipment,
                    instructions = dto.instructions,
                    isCustom = false
                )
            }
            db.exerciseDao().insertAll(entities).count { it != -1L }
        } else {
            0
        }

        val recipesInserted = if (db.recipeDao().getAll().isEmpty()) {
            val rawRecipes = runCatching { loadSeedResource(RECIPES_SEED_PATH) }.getOrNull()
            if (rawRecipes.isNullOrBlank()) {
                0
            } else {
                val parsedRecipes = json.decodeFromString<List<SeedRecipeDto>>(rawRecipes)
                var count = 0
                for (dto in parsedRecipes) {
                    val resolvedIngredients = dto.ingredients.mapNotNull { ing ->
                        val food = db.foodDao().getByCanonicalId(ing.canonicalId) ?: return@mapNotNull null
                        val unit = CanonicalUnit.entries.firstOrNull { it.name == ing.unit } ?: CanonicalUnit.GRAM
                        val grams = convertToGrams(
                            amount = ing.amount,
                            unit = unit,
                            gramsPerPiece = food.gramsPerPiece,
                            densityGPerMl = food.densityGPerMl
                        )
                        RecipeIngredientEntity(
                            recipeId = 0L,
                            foodItemId = food.id,
                            amount = ing.amount,
                            unit = unit.name,
                            gramsResolved = grams
                        )
                    }
                    if (resolvedIngredients.isNotEmpty()) {
                        val recipeId = db.recipeDao().insertRecipe(
                            RecipeEntity(
                                name = dto.name,
                                servings = dto.servings.coerceAtLeast(1),
                                notes = dto.notes,
                                createdAtEpochMillis = 0L
                            )
                        )
                        db.recipeDao().insertIngredients(
                            resolvedIngredients.map { it.copy(recipeId = recipeId) }
                        )
                        count++
                    }
                }
                count
            }
        } else {
            0
        }

        return SeedStats(
            foodsInserted = foodsInserted,
            exercisesInserted = exercisesInserted,
            recipesInserted = recipesInserted
        )
    }
}
