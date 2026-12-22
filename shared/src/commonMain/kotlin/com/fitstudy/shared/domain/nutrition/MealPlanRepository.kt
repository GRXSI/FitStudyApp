package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.MealLogEntity
import com.fitstudy.shared.db.MealPlanEntity
import com.fitstudy.shared.db.MealPlanItemEntity
import com.fitstudy.shared.ports.AiResult
import com.fitstudy.shared.ports.FitnessAiPort
import com.fitstudy.shared.ports.MealPlanRequest

data class StoredMealPlan(
    val plan: MealPlanEntity,
    val items: List<MealPlanItemEntity>
)

data class MealPlanGenerationOutcome(
    val planId: Long,
    val usedAi: Boolean,
    val noticeDe: String
)

class MealPlanRepository(
    private val db: FitStudyDatabase,
    private val aiPort: FitnessAiPort,
    private val pantryRepository: PantryRepository = PantryRepository(db),
    private val clock: AppClock = SystemAppClock()
) {
    suspend fun generateAndSavePlan(request: MealPlanRequest): MealPlanGenerationOutcome {
        val aiResult = aiPort.generateMealPlan(request)
        val (generated, usedAi, notice) = when (aiResult) {
            is AiResult.Success -> {
                if (aiResult.data.days.isNotEmpty()) {
                    Triple(aiResult.data, true, "KI-Essensplan '${aiResult.data.title}' erstellt!")
                } else {
                    val offline = OfflineMealPlanGenerator.generate(request, db.foodDao().getAll())
                    Triple(offline, false, "Offline-Essensplan erstellt (KI-Antwort war leer).")
                }
            }
            is AiResult.Error -> {
                val offline = OfflineMealPlanGenerator.generate(request, db.foodDao().getAll())
                Triple(offline, false, "Offline-Essensplan erstellt (${aiResult.messageDe})")
            }
        }

        val planEntity = MealPlanEntity(
            title = generated.title.ifBlank { "${request.daysCount}-Tage Essensplan" },
            daysCount = generated.days.size.coerceAtLeast(1),
            mealsPerDay = request.mealsPerDay,
            targetKcal = request.targetKcal,
            cuisinesCsv = request.cuisines.joinToString(", "),
            dietsCsv = request.diets.joinToString(", "),
            generatedByAi = usedAi,
            createdAtEpochMillis = clock.nowEpochMillis()
        )
        val itemEntities = generated.days.flatMap { day ->
            day.meals.map { meal ->
                MealPlanItemEntity(
                    planId = 0L,
                    dayIndex = day.dayIndex.coerceAtLeast(1),
                    mealSlot = meal.mealSlot.uppercase(),
                    dishName = meal.dishName,
                    cuisineTag = meal.cuisineTag,
                    prepMinutes = meal.prepMinutes.coerceAtLeast(1),
                    ingredientsText = meal.ingredients.joinToString("\n"),
                    instructions = meal.instructions,
                    kcal = meal.kcal.coerceAtLeast(0),
                    proteinG = meal.proteinG.coerceAtLeast(0.0),
                    carbsG = meal.carbsG.coerceAtLeast(0.0),
                    fatG = meal.fatG.coerceAtLeast(0.0)
                )
            }
        }
        val planId = db.mealPlanDao().insertPlanWithItems(planEntity, itemEntities)
        return MealPlanGenerationOutcome(planId = planId, usedAi = usedAi, noticeDe = notice)
    }

    suspend fun getLatestPlan(): StoredMealPlan? {
        val latest = db.mealPlanDao().getLatestPlan() ?: return null
        val items = db.mealPlanDao().itemsForPlan(latest.id)
        return StoredMealPlan(plan = latest, items = items)
    }

    suspend fun logPlanItemToday(itemId: Long): Long? {
        val item = db.mealPlanDao().getItemById(itemId) ?: return null
        val mealId = db.mealLogDao().insert(
            MealLogEntity(
                dateIso = clock.today().toString(),
                mealSlot = item.mealSlot,
                foodItemId = null,
                recipeId = null,
                displayName = item.dishName,
                amount = 1.0,
                unit = CanonicalUnit.PIECE.name,
                gramsResolved = 0.0,
                kcal = item.kcal,
                proteinG = item.proteinG,
                carbsG = item.carbsG,
                fatG = item.fatG,
                loggedAtEpochMillis = clock.nowEpochMillis()
            )
        )
        db.mealPlanDao().markItemLogged(itemId, mealId)
        return mealId
    }

    suspend fun addPlanItemsToShoppingList(planId: Long, dayIndex: Int? = null): Int {
        val items = db.mealPlanDao().itemsForPlan(planId)
            .let { list -> if (dayIndex != null) list.filter { it.dayIndex == dayIndex } else list }
        var added = 0
        for (item in items) {
            val lines = item.ingredientsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            for (line in lines) {
                val (amount, unit, name) = parseIngredientLine(line)
                if (name.isNotBlank()) {
                    pantryRepository.addManualShoppingItem(name = name, amount = amount, unit = unit)
                    added++
                }
            }
        }
        return added
    }

    private fun parseIngredientLine(line: String): Triple<Double, CanonicalUnit, String> {
        val match = INGREDIENT_REGEX.find(line)
        if (match != null) {
            val amount = match.groupValues[1].replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val rawUnit = match.groupValues[2].lowercase()
            val name = match.groupValues[3].trim()
            val unit = when (rawUnit) {
                "g", "gr", "gramm" -> CanonicalUnit.GRAM
                "ml", "l" -> CanonicalUnit.MILLILITER
                else -> CanonicalUnit.PIECE
            }
            val scaledAmount = if (rawUnit == "l") amount * 1000.0 else amount
            return Triple(scaledAmount, unit, name.ifBlank { line })
        }
        return Triple(1.0, CanonicalUnit.PIECE, line)
    }

    private companion object {
        val INGREDIENT_REGEX = Regex("^(\\d+(?:[.,]\\d+)?)\\s*(g|gr|gramm|ml|l|stk\\.?|stück|el|tl)?\\s+(.+)$", RegexOption.IGNORE_CASE)
    }
}
