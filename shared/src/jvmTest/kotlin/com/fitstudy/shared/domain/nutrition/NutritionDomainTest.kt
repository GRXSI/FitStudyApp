package com.fitstudy.shared.domain.nutrition

import androidx.room.Room
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.SeedDataLoader
import com.fitstudy.shared.db.buildFitStudyDatabase
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NutritionDomainTest {

    @Test
    fun euOcrParser_extractsKcalNotKjAndHandlesGermanCommasAndMissingFields() {
        val fullLabel = """
            Nährwerte pro 100 g
            Brennwert 1450 kJ / 345 kcal
            Fett 6,2g
            davon gesättigte Fettsäuren 1,5 g
            Kohlenhydrate
            58,4 g
            davon Zucker 12,0 g
            Eiweiß 13,5 g
            Salz 0,02 g
            Referenzmenge für einen durchschnittlichen Erwachsenen (8400 kJ / 2000 kcal)
        """.trimIndent()

        val parsed = EuNutritionLabelParser.parse(fullLabel)
        assertEquals(345, parsed.kcal)
        assertEquals(6.2, parsed.fatGrams!!, 1e-6)
        assertEquals(58.4, parsed.carbsGrams!!, 1e-6)
        assertEquals(13.5, parsed.proteinGrams!!, 1e-6)

        val reversedOrder = EuNutritionLabelParser.parse("Brennwert 345 kcal / 1450 kJ\nProtein 12,4 g")
        assertEquals(345, reversedOrder.kcal)
        assertEquals(12.4, reversedOrder.proteinGrams!!, 1e-6)
        assertNull(reversedOrder.carbsGrams)
        assertNull(reversedOrder.fatGrams)

        val subItemsOnly = EuNutritionLabelParser.parse("davon Zucker 12,0 g\ndavon gesättigte Fettsäuren 1,5 g\ndavon gesättigtes Fett 1,5 g")
        assertNull(subItemsOnly.kcal)
        assertNull(subItemsOnly.proteinGrams)
        assertNull(subItemsOnly.carbsGrams)
        assertNull(subItemsOnly.fatGrams)

        val kjOnly = EuNutritionLabelParser.parse("Energie 840 kJ\nEiweiss 9,0g")
        assertEquals(201, kjOnly.kcal)
        assertEquals(9.0, kjOnly.proteinGrams!!, 1e-6)
        assertNull(kjOnly.carbsGrams)
        assertNull(kjOnly.fatGrams)

        val multilineEnergy = EuNutritionLabelParser.parse("Brennwert\n1.450 kJ /\n345 kcal\nFett:\n4,8 g")
        assertEquals(345, multilineEnergy.kcal)
        assertEquals(4.8, multilineEnergy.fatGrams!!, 1e-6)

        val wrongUnits = EuNutritionLabelParser.parse("Fett 15 %\nEiweiß 10 mg\nKohlenhydrate 25 %")
        assertNull(wrongUnits.fatGrams)
        assertNull(wrongUnits.proteinGrams)
        assertNull(wrongUnits.carbsGrams)

        val validIntegerAndDecimal = EuNutritionLabelParser.parse("Fett 15 g\nEiweiß 10,5g")
        assertEquals(15.0, validIntegerAndDecimal.fatGrams!!, 1e-6)
        assertEquals(10.5, validIntegerAndDecimal.proteinGrams!!, 1e-6)

        val garbage = EuNutritionLabelParser.parse("### ??? !!! nicht lesbar 12345 xyz")
        assertEquals(ParsedNutritionPer100(null, null, null, null), garbage)
        assertEquals(ParsedNutritionPer100(null, null, null, null), EuNutritionLabelParser.parse("   \n  "))
    }

    @Test
    fun recipeCalculator_computesPerServingAcrossCanonicalUnits() {
        val ingredients = listOf(
            RecipeIngredientInput(
                amount = 100.0,
                unit = CanonicalUnit.GRAM,
                gramsPerPiece = null,
                densityGPerMl = 1.0,
                kcalPer100g = 370,
                proteinPer100g = 13.2,
                carbsPer100g = 59.0,
                fatPer100g = 6.8
            ),
            RecipeIngredientInput(
                amount = 2.0,
                unit = CanonicalUnit.PIECE,
                gramsPerPiece = 120.0,
                densityGPerMl = 1.0,
                kcalPer100g = 89,
                proteinPer100g = 1.1,
                carbsPer100g = 22.8,
                fatPer100g = 0.3
            )
        )

        val perServing = RecipeCalculator.calculatePerServing(ingredients, servings = 2)
        assertEquals(292, perServing.kcal)
        assertEquals((13.2 + 2.4 * 1.1) / 2.0, perServing.proteinGrams, 1e-6)
        assertEquals((59.0 + 2.4 * 22.8) / 2.0, perServing.carbsGrams, 1e-6)
        assertEquals((6.8 + 2.4 * 0.3) / 2.0, perServing.fatGrams, 1e-6)

        val mlResult = RecipeCalculator.calculatePerServing(
            listOf(
                RecipeIngredientInput(
                    amount = 100.0,
                    unit = CanonicalUnit.MILLILITER,
                    gramsPerPiece = null,
                    densityGPerMl = 0.91,
                    kcalPer100g = 884,
                    proteinPer100g = 0.0,
                    carbsPer100g = 0.0,
                    fatPer100g = 100.0
                )
            ),
            servings = 1
        )
        assertEquals(804, mlResult.kcal)
        assertEquals(91.0, mlResult.fatGrams, 1e-6)

        assertFailsWith<IllegalArgumentException> {
            RecipeCalculator.calculatePerServing(ingredients, servings = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            RecipeCalculator.calculatePerServing(ingredients, servings = -1)
        }
    }

    @Test
    fun openFoodFactsClient_returnsCachedProductOfflineWithoutNetworkCall() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val cached = FoodItemEntity(
                canonicalId = null,
                barcode = "4001234567890",
                name = "Bio Skyr Natur",
                kcalPer100g = 62,
                proteinPer100g = 11.0,
                carbsPer100g = 4.0,
                fatPer100g = 0.2,
                sourceAttribution = "Open Food Facts (ODbL)"
            )
            db.foodDao().upsertByBarcode(cached)

            val client = OpenFoodFactsClient(db) {
                error("httpFetcher must not be called when product is cached")
            }

            val result = client.fetchByBarcode("4001234567890")
            assertNotNull(result)
            assertEquals("Bio Skyr Natur", result.name)
            assertEquals("Open Food Facts (ODbL)", result.sourceAttribution)
            assertEquals(62, result.kcalPer100g)
            assertNull(result.canonicalId)
        } finally {
            db.close()
        }
    }

    @Test
    fun openFoodFactsClient_fetchesOnlineCachesLocallyAndHandlesOfflineMiss() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val barcode = "4009998887776"
            val requestedBarcodes = mutableListOf<String>()
            val validJson = """
                {
                  "status": 1,
                  "product": {
                    "product_name": "Magerquark 0,2%",
                    "nutriments": {
                      "energy-kcal_100g": 67,
                      "proteins_100g": 12.0,
                      "carbohydrates_100g": 4.1,
                      "fat_100g": 0.2
                    }
                  }
                }
            """.trimIndent()

            val onlineClient = OpenFoodFactsClient(db) { requested ->
                requestedBarcodes.add(requested)
                validJson
            }

            val fetched = onlineClient.fetchByBarcode(barcode)
            assertNotNull(fetched)
            assertEquals(listOf(barcode), requestedBarcodes)
            assertNull(fetched.canonicalId)
            assertEquals("Magerquark 0,2%", fetched.name)
            assertEquals(67, fetched.kcalPer100g)
            assertEquals(12.0, fetched.proteinPer100g, 1e-6)
            assertEquals(4.1, fetched.carbsPer100g, 1e-6)
            assertEquals(0.2, fetched.fatPer100g, 1e-6)
            assertEquals("Open Food Facts (ODbL)", fetched.sourceAttribution)

            val fromDb = db.foodDao().getByBarcode(barcode)
            assertNotNull(fromDb)
            assertEquals(fetched.id, fromDb.id)
            assertNull(fromDb.canonicalId)

            val offlineNullClient = OpenFoodFactsClient(db) { null }
            assertNull(offlineNullClient.fetchByBarcode("0000000000001"))

            val throwingClient = OpenFoodFactsClient(db) { throw IOException("offline") }
            assertNull(throwingClient.fetchByBarcode("0000000000002"))

            val malformedClient = OpenFoodFactsClient(db) { "{not valid json" }
            assertNull(malformedClient.fetchByBarcode("0000000000003"))

            val notFoundClient = OpenFoodFactsClient(db) { """{"status": 0}""" }
            assertNull(notFoundClient.fetchByBarcode("0000000000004"))
        } finally {
            db.close()
        }
    }

    @Test
    fun nutritionRepository_andWaterTracker_aggregateDailyTotalsCorrectly() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            SeedDataLoader.seedIfEmpty(db)
            val repository = NutritionRepository(db)
            val waterTracker = WaterTracker(db)
            val today = LocalDate(2026, 12, 21)
            val otherDay = LocalDate(2026, 12, 22)

            val haferHits = repository.searchFoods("Haferflocken")
            assertTrue(haferHits.isNotEmpty(), "Expected seeded search results for Haferflocken")

            val oats = assertNotNull(db.foodDao().getByCanonicalId("de.grain.haferflocken_zart"))
            val banana = assertNotNull(db.foodDao().getByCanonicalId("de.fruit.banane"))

            repository.logMeal(
                date = today,
                mealSlot = "BREAKFAST",
                foodItem = oats,
                amount = 100.0,
                unit = CanonicalUnit.GRAM
            )
            repository.logMeal(
                date = today,
                mealSlot = "SNACK",
                foodItem = banana,
                amount = 1.0,
                unit = CanonicalUnit.PIECE
            )

            val totals = repository.dailyTotals(today)
            assertEquals(370 + 107, totals.kcal)
            assertEquals(13.2 + 1.32, totals.proteinGrams, 1e-6)
            assertEquals(59.0 + 27.36, totals.carbsGrams, 1e-6)
            assertEquals(6.8 + 0.36, totals.fatGrams, 1e-6)
            assertEquals(MacroTotals(0, 0.0, 0.0, 0.0), repository.dailyTotals(otherDay))

            val recipeId = repository.saveRecipe(
                name = "Bananen-Porridge",
                servings = 2,
                ingredients = listOf(
                    RecipeIngredientDraft(oats, 100.0, CanonicalUnit.GRAM),
                    RecipeIngredientDraft(banana, 2.0, CanonicalUnit.PIECE)
                ),
                notes = "Mit Zimt"
            )
            assertTrue(recipeId > 0L)
            assertTrue(db.recipeDao().getAll().any { it.id == recipeId && it.name == "Bananen-Porridge" })
            val savedIngredients = db.recipeDao().ingredientsForRecipe(recipeId)
            assertEquals(2, savedIngredients.size)
            assertEquals(100.0, savedIngredients.first { it.foodItemId == oats.id }.gramsResolved, 1e-6)
            assertEquals(240.0, savedIngredients.first { it.foodItemId == banana.id }.gramsResolved, 1e-6)

            waterTracker.addWater(today, 300)
            waterTracker.addWater(today, 500)
            assertEquals(800, waterTracker.dailyWaterMl(today))
            assertEquals(0, waterTracker.dailyWaterMl(otherDay))
            assertFailsWith<IllegalArgumentException> { waterTracker.addWater(today, 0) }
            assertFailsWith<IllegalArgumentException> { waterTracker.addWater(today, -250) }
        } finally {
            db.close()
        }
    }
}
