package com.fitstudy.shared.db

import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.convertToGrams
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class SeedStats(
    val foodsInserted: Int,
    val exercisesInserted: Int,
    val recipesInserted: Int = 0,
    val worldDishesUpserted: Int = 0,
    val programsUpserted: Int = 0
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
    val cuisineTag: String = "DACH",
    val dietTagsCsv: String = "HALAL",
    val prepMinutes: Int = 15,
    val ingredients: List<SeedRecipeIngredientDto>
)

@Serializable
private data class SeedProgramExerciseDto(
    val exerciseCanonicalId: String,
    val targetSets: Int,
    val repRange: String,
    val restSeconds: Int
)

@Serializable
private data class SeedProgramDayDto(
    val dayIndex: Int,
    val dayTitle: String,
    val exercises: List<SeedProgramExerciseDto>
)

@Serializable
private data class SeedWorkoutProgramDto(
    val id: String,
    val name: String,
    val location: String,
    val level: String,
    val daysPerWeek: Int,
    val goalTag: String,
    val description: String,
    val days: List<SeedProgramDayDto>
)

private const val DEFAULT_SOURCE_ATTRIBUTION = "FitStudy DACH Basis-Katalog"
private const val FOODS_SEED_PATH = "seed/staple_foods_de.json"
private const val WORLD_CUISINE_SEED_PATH = "seed/world_cuisine_dishes.json"
private const val EXERCISES_SEED_PATH = "seed/exercises_de.json"
private const val RECIPES_SEED_PATH = "seed/starter_recipes_de.json"
private const val PROGRAMS_SEED_PATH = "seed/verified_workout_programs.json"

object SeedDataLoader {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun seedIfEmpty(db: FitStudyDatabase): SeedStats {
        val foodsInserted = if (db.foodDao().count() == 0) {
            val rawFoods = loadSeedResource(FOODS_SEED_PATH)
            val parsedFoods = json.decodeFromString<List<SeedFoodDto>>(rawFoods)
            val entities = parsedFoods.map { it.toEntity() }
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

        val (worldDishesUpserted, programsUpserted) = ensureWorldCuisineAndProgramsSeeded(db)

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
                                createdAtEpochMillis = 0L,
                                cuisineTag = dto.cuisineTag,
                                dietTagsCsv = dto.dietTagsCsv,
                                prepMinutes = dto.prepMinutes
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
            recipesInserted = recipesInserted,
            worldDishesUpserted = worldDishesUpserted,
            programsUpserted = programsUpserted
        )
    }

    /**
     * Idempotently inserts any missing World Cuisine dishes (60+) and verified workout programs (6),
     * safe to invoke both on app upgrade from v1.1 and immediately after restoring a v1/v2 backup.
     */
    suspend fun ensureWorldCuisineAndProgramsSeeded(db: FitStudyDatabase): Pair<Int, Int> {
        var worldInserted = 0
        val rawWorld = runCatching { loadSeedResource(WORLD_CUISINE_SEED_PATH) }.getOrNull()
        if (!rawWorld.isNullOrBlank()) {
            val parsed = json.decodeFromString<List<SeedFoodDto>>(rawWorld)
            val missing = parsed.filter { db.foodDao().getByCanonicalId(it.canonicalId) == null }
            if (missing.isNotEmpty()) {
                worldInserted = db.foodDao().insertAll(missing.map { it.toEntity() }).count { it != -1L }
            }
        }

        var programsInserted = 0
        val rawPrograms = runCatching { loadSeedResource(PROGRAMS_SEED_PATH) }.getOrNull()
        if (!rawPrograms.isNullOrBlank()) {
            val parsedPrograms = json.decodeFromString<List<SeedWorkoutProgramDto>>(rawPrograms)
            for (dto in parsedPrograms) {
                if (db.workoutProgramDao().getProgramById(dto.id) != null) continue
                val programEntity = WorkoutProgramEntity(
                    id = dto.id,
                    name = dto.name,
                    location = dto.location,
                    level = dto.level,
                    daysPerWeek = dto.daysPerWeek,
                    goalTag = dto.goalTag,
                    description = dto.description
                )
                val exerciseEntities = dto.days.flatMap { day ->
                    day.exercises.mapIndexed { idx, ex ->
                        WorkoutProgramExerciseEntity(
                            programId = dto.id,
                            dayIndex = day.dayIndex,
                            dayTitle = day.dayTitle,
                            exerciseOrder = idx + 1,
                            exerciseCanonicalId = ex.exerciseCanonicalId,
                            targetSets = ex.targetSets,
                            repRange = ex.repRange,
                            restSeconds = ex.restSeconds
                        )
                    }
                }
                db.workoutProgramDao().upsertProgramWithExercises(programEntity, exerciseEntities)
                programsInserted++
            }
        }
        return worldInserted to programsInserted
    }

    private fun SeedFoodDto.toEntity(): FoodItemEntity = FoodItemEntity(
        canonicalId = canonicalId,
        barcode = barcode,
        name = name,
        kcalPer100g = kcalPer100g,
        proteinPer100g = proteinPer100g,
        carbsPer100g = carbsPer100g,
        fatPer100g = fatPer100g,
        gramsPerPiece = gramsPerPiece,
        densityGPerMl = densityGPerMl,
        sourceAttribution = sourceAttribution
    )
}
