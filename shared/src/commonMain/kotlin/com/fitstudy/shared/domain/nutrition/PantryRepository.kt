package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.PantryItemEntity
import com.fitstudy.shared.db.ShoppingListItemEntity

class PantryRepository(
    private val db: FitStudyDatabase,
    private val clock: AppClock = SystemAppClock()
) {
    suspend fun upsertPantryItem(
        food: FoodItemEntity,
        amount: Double,
        unit: CanonicalUnit
    ): Long {
        require(amount.isFinite() && amount > 0.0) { "Menge muss > 0 sein." }
        val canonical = food.canonicalId?.takeIf { it.isNotBlank() }
        val existing = canonical?.let { db.pantryDao().getByCanonicalId(it) }
            ?: food.id.takeIf { it > 0L }?.let { db.pantryDao().getByFoodItemId(it) }

        val entity = PantryItemEntity(
            id = existing?.id ?: 0L,
            foodItemId = food.id.takeIf { it > 0L },
            canonicalId = canonical,
            displayName = food.name,
            amount = amount,
            unit = unit.name,
            updatedAtEpochMillis = clock.nowEpochMillis()
        )
        return db.pantryDao().upsert(entity)
    }

    suspend fun removePantryItem(id: Long): Boolean =
        db.pantryDao().deleteById(id) > 0

    suspend fun listPantryWithFoods(): List<PantryItemWithFood> {
        val items = db.pantryDao().getAll()
        return items.map { item ->
            val food = item.foodItemId?.let { db.foodDao().getById(it) }
                ?: item.canonicalId?.let { db.foodDao().getByCanonicalId(it) }
            PantryItemWithFood(item = item, food = food)
        }
    }

    suspend fun matchRecipesAgainstPantry(): List<RecipePantryMatch> {
        val recipes = db.recipeDao().getAll()
        val resolvedRecipes = recipes.map { recipe ->
            val ingredients = db.recipeDao().ingredientsForRecipe(recipe.id).mapNotNull { ing ->
                val food = db.foodDao().getById(ing.foodItemId) ?: return@mapNotNull null
                ResolvedRecipeIngredient(ingredient = ing, food = food)
            }
            RecipeWithIngredients(recipe = recipe, ingredients = ingredients)
        }
        val pantry = listPantryWithFoods()
        return PantryRecipeMatcher.matchRecipes(resolvedRecipes, pantry)
    }

    suspend fun addMissingToShoppingList(deltas: List<MissingIngredientDelta>): Int {
        var addedOrUpdated = 0
        for (delta in deltas) {
            if (delta.displayAmount <= 0.0) continue
            val unitName = delta.displayUnit.name
            val existing = delta.canonicalId?.let {
                db.shoppingListDao().findUncheckedByCanonicalAndUnit(it, unitName)
            } ?: db.shoppingListDao().findUncheckedByNameAndUnit(delta.foodName, unitName)

            if (existing != null) {
                db.shoppingListDao().update(
                    existing.copy(amount = existing.amount + delta.displayAmount)
                )
            } else {
                db.shoppingListDao().insert(
                    ShoppingListItemEntity(
                        canonicalId = delta.canonicalId,
                        displayName = delta.foodName,
                        amount = delta.displayAmount,
                        unit = unitName,
                        checked = false,
                        createdAtEpochMillis = clock.nowEpochMillis()
                    )
                )
            }
            addedOrUpdated++
        }
        return addedOrUpdated
    }

    suspend fun addManualShoppingItem(name: String, amount: Double, unit: CanonicalUnit): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Artikelname darf nicht leer sein." }
        require(amount.isFinite() && amount > 0.0) { "Menge muss > 0 sein." }
        val existing = db.shoppingListDao().findUncheckedByNameAndUnit(trimmed, unit.name)
        return if (existing != null) {
            db.shoppingListDao().update(existing.copy(amount = existing.amount + amount))
            existing.id
        } else {
            db.shoppingListDao().insert(
                ShoppingListItemEntity(
                    canonicalId = null,
                    displayName = trimmed,
                    amount = amount,
                    unit = unit.name,
                    checked = false,
                    createdAtEpochMillis = clock.nowEpochMillis()
                )
            )
        }
    }

    suspend fun toggleShoppingItem(id: Long): Boolean {
        val existing = db.shoppingListDao().getById(id) ?: return false
        db.shoppingListDao().update(existing.copy(checked = !existing.checked))
        return true
    }

    suspend fun deleteShoppingItem(id: Long): Boolean =
        db.shoppingListDao().deleteById(id) > 0

    suspend fun clearCheckedShoppingItems(): Int =
        db.shoppingListDao().deleteChecked()

    suspend fun listShoppingItems(): List<ShoppingListItemEntity> =
        db.shoppingListDao().getAll()
}
