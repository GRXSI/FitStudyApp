package com.fitstudy.shared.domain.nutrition

import androidx.room.Room
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.SeedDataLoader
import com.fitstudy.shared.db.buildFitStudyDatabase
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PantryAndOnlineSearchTest {

    private fun createInMemoryDb(): FitStudyDatabase =
        buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())

    @Test
    fun pantryMatcher_computesExactMissingQuantityDeltaAndAggregatesShoppingList() = runTest {
        val db = createInMemoryDb()
        try {
            SeedDataLoader.seedIfEmpty(db)
            val nutritionRepo = NutritionRepository(db)
            val pantryRepo = PantryRepository(db)

            val quark = db.foodDao().getByCanonicalId("de.dairy.magerquark")!!
            val oats = db.foodDao().getByCanonicalId("de.grain.haferflocken")!!

            val recipeId = nutritionRepo.saveRecipe(
                name = "Mein Quark-Oats Mix",
                servings = 1,
                ingredients = listOf(
                    RecipeIngredientDraft(quark, 500.0, CanonicalUnit.GRAM),
                    RecipeIngredientDraft(oats, 100.0, CanonicalUnit.GRAM)
                )
            )

            // Pantry has 200 g quark (300 g short!) and 500 g oats (plenty)
            pantryRepo.upsertPantryItem(quark, 200.0, CanonicalUnit.GRAM)
            pantryRepo.upsertPantryItem(oats, 500.0, CanonicalUnit.GRAM)

            val matches = pantryRepo.matchRecipesAgainstPantry()
            val mine = matches.first { it.recipe.id == recipeId }
            assertEquals(1, mine.missingIngredients.size)
            val missingQuark = mine.missingIngredients.single()
            assertEquals("de.dairy.magerquark", missingQuark.canonicalId)
            assertEquals(300.0, missingQuark.missingGrams, 0.5)
            assertTrue(mine.coveragePercent in 60..80)

            // Adding missing ingredients twice must aggregate to 600 g instead of duplicate rows.
            pantryRepo.addMissingToShoppingList(mine.missingIngredients)
            pantryRepo.addMissingToShoppingList(mine.missingIngredients)
            val shopping = pantryRepo.listShoppingItems()
            assertEquals(1, shopping.size)
            assertEquals(600.0, shopping.single().amount, 0.5)

            pantryRepo.toggleShoppingItem(shopping.single().id)
            assertTrue(pantryRepo.listShoppingItems().single().checked)
            pantryRepo.clearCheckedShoppingItems()
            assertTrue(pantryRepo.listShoppingItems().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun seedDataLoader_seedsAtLeastTenGermanStudentStarterRecipesIdempotently() = runTest {
        val db = createInMemoryDb()
        try {
            val first = SeedDataLoader.seedIfEmpty(db)
            val second = SeedDataLoader.seedIfEmpty(db)
            assertTrue(first.recipesInserted >= 10, "Expected >= 10 starter recipes, got ${first.recipesInserted}")
            assertEquals(0, second.recipesInserted)
            assertTrue(db.recipeDao().getAll().size >= 10)
            // Starter recipes must also be indexed by FTS5 triggers!
            val ftsHits = db.searchDao().search("Porridge")
            assertTrue(ftsHits.any { it.entityType == "RECIPE" })
        } finally {
            db.close()
        }
    }

    @Test
    fun openFoodFactsClient_searchByNamePrefersGermanNameAndFailsSafelyOffline() = runTest {
        val db = createInMemoryDb()
        try {
            val fakeSearchJson = """
                {
                  "products": [
                    {
                      "code": "5411188119098",
                      "product_name": "Alpro Skyr Alternative",
                      "product_name_de": "Alpro Skyr Natur Ungesüßt",
                      "brands": "Alpro",
                      "nutriments": {
                        "energy-kcal_100g": 62,
                        "proteins_100g": 5.8,
                        "carbohydrates_100g": 2.1,
                        "fat_100g": 2.8
                      }
                    },
                    {
                      "code": "000000",
                      "product_name": "Incomplete Product Without Kcal",
                      "nutriments": {}
                    }
                  ]
                }
            """.trimIndent()
            val onlineClient = OpenFoodFactsClient(
                db = db,
                searchFetcher = { _, _ -> fakeSearchJson }
            )
            val results = onlineClient.searchByName("Alpro Skyr")
            assertEquals(1, results.size)
            assertEquals("Alpro Skyr Natur Ungesüßt", results.single().name)
            assertEquals(62, results.single().kcalPer100g)
            assertEquals(OpenFoodFactsClient.SOURCE_ATTRIBUTION, results.single().sourceAttribution)

            // Caching chosen online product saves to Room for offline reuse
            val cached = onlineClient.cacheOnlineProduct(results.single())
            assertTrue(cached.id > 0L)
            assertEquals("Alpro Skyr Natur Ungesüßt", db.foodDao().getByBarcode("5411188119098")?.name)

            // Offline / network exception returns emptyList cleanly without throwing
            val offlineClient = OpenFoodFactsClient(
                db = db,
                searchFetcher = { _, _ -> throw RuntimeException("No internet") }
            )
            assertTrue(offlineClient.searchByName("Alpro Skyr").isEmpty())
            assertTrue(offlineClient.searchByName("   ").isEmpty())
        } finally {
            db.close()
        }
    }
}
