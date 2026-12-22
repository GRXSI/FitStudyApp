package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.ports.GeneratedMealDay
import com.fitstudy.shared.ports.GeneratedMealEntry
import com.fitstudy.shared.ports.GeneratedMealPlan
import com.fitstudy.shared.ports.MealPlanRequest
import kotlin.math.roundToInt

/**
 * Deterministic 100 % offline fallback meal-plan generator that composes calorie- and protein-balanced
 * 1-, 3-, or 7-day plans from the seeded DACH + World Cuisine database respecting Halal, Vegetarian,
 * Vegan, Low-Carb, cuisine preferences, and keyword exclusions.
 */
object OfflineMealPlanGenerator {

    fun generate(
        request: MealPlanRequest,
        catalog: List<FoodItemEntity>
    ): GeneratedMealPlan {
        val safeDays = request.daysCount.coerceIn(1, 7)
        val safeMeals = request.mealsPerDay.coerceIn(3, 5)
        val targetKcal = request.targetKcal.coerceAtLeast(1200)

        val dietsLower = request.diets.map { it.lowercase() }
        val requireHalal = dietsLower.any { it.contains("halal") }
        val requireVegan = dietsLower.any { it.contains("vegan") }
        val requireVegetarian = requireVegan || dietsLower.any { it.contains("vegetar") }
        val preferLowCarb = dietsLower.any { it.contains("low-carb") || it.contains("low carb") }
        val exclusions = request.exclusions
            .split(',', ';')
            .map { it.trim().lowercase() }
            .filter { it.length >= 2 }

        val cuisineTokens = request.cuisines.flatMap { c ->
            when {
                c.contains("Syrisch", ignoreCase = true) || c.contains("Levant", ignoreCase = true) ->
                    listOf("syrisch", "levant", "wc.syr.")
                c.contains("Arabisch", ignoreCase = true) ->
                    listOf("arabisch", "syrisch", "wc.ara.", "wc.syr.")
                c.contains("Türkisch", ignoreCase = true) ->
                    listOf("türkisch", "wc.tur.")
                c.contains("Deutsch", ignoreCase = true) || c.contains("DACH", ignoreCase = true) ->
                    listOf("deutsch", "dach", "wc.de.")
                c.contains("Europäisch", ignoreCase = true) || c.contains("Mediterran", ignoreCase = true) ->
                    listOf("europäisch", "italienisch", "griechisch", "spanisch", "wc.eu.")
                c.contains("Asiatisch", ignoreCase = true) ->
                    listOf("asiatisch", "japanisch", "indisch", "wc.asi.", "wc.ind.")
                else -> emptyList()
            }
        }

        // Filter safe world dishes + suitable staple foods
        val filtered = catalog.filter { food ->
            if (food.kcalPer100g < 45) return@filter false
            val text = "${food.name} ${food.sourceAttribution} ${food.canonicalId.orEmpty()}".lowercase()
            if (exclusions.any { ex -> text.contains(ex) }) return@filter false
            if (requireHalal && PORK_OR_ALCOHOL_KEYWORDS.any { kw -> text.contains(kw) }) return@filter false
            if (requireVegan && !text.contains("vegan") && NON_VEGAN_KEYWORDS.any { kw -> text.contains(kw) }) return@filter false
            if (requireVegetarian && !text.contains("vegan") && !text.contains("vegetar") && MEAT_OR_FISH_KEYWORDS.any { kw -> text.contains(kw) }) {
                return@filter false
            }
            true
        }

        val worldPool = filtered.filter { it.canonicalId.orEmpty().startsWith("wc.") }
        val basePool = if (worldPool.size >= 6) worldPool else filtered.ifEmpty { catalog.take(10) }

        val rankedPool = basePool.sortedByDescending { food ->
            val meta = "${food.name} ${food.sourceAttribution} ${food.canonicalId.orEmpty()}".lowercase()
            var score = 0.0
            if (cuisineTokens.any { meta.contains(it) }) score += 50.0
            if (food.proteinPer100g >= 10.0) score += 20.0
            if (preferLowCarb && food.carbsPer100g <= 12.0) score += 25.0
            if (food.gramsPerPiece != null) score += 10.0
            score
        }

        val slotWeights = when (safeMeals) {
            3 -> listOf("FRÜHSTÜCK" to 0.27, "MITTAG" to 0.38, "ABEND" to 0.35)
            4 -> listOf("FRÜHSTÜCK" to 0.24, "MITTAG" to 0.34, "SNACK" to 0.14, "ABEND" to 0.28)
            else -> listOf("FRÜHSTÜCK" to 0.22, "SNACK" to 0.12, "MITTAG" to 0.30, "SNACK" to 0.12, "ABEND" to 0.24)
        }

        val breakfastPool = rankedPool.filter { f ->
            val n = f.name.lowercase()
            n.contains("foul") || n.contains("shakshuka") || n.contains("menemen") ||
                n.contains("manakish") || n.contains("quark") || n.contains("hafer") ||
                n.contains("skyr") || n.contains("brezel") || n.contains("hummus") || n.contains("fatteh")
        }.ifEmpty { rankedPool }

        val mainPool = rankedPool.filter { f ->
            val n = f.name.lowercase()
            !n.contains("baklava") && !n.contains("kunafa") && !n.contains("brezel")
        }.ifEmpty { rankedPool }

        val days = (1..safeDays).map { dayNum ->
            val meals = slotWeights.mapIndexedNotNull { slotIdx, (slot, fraction) ->
                val pool = if (slot == "FRÜHSTÜCK") breakfastPool else mainPool
                if (pool.isEmpty()) return@mapIndexedNotNull null
                val food = pool[(dayNum * 3 + slotIdx * 2) % pool.size]
                val targetSlotKcal = (targetKcal * fraction).roundToInt()
                val grams = ((targetSlotKcal.toDouble() / maxOf(50, food.kcalPer100g)) * 100.0)
                    .roundToInt()
                    .coerceIn(120, 550)
                val factor = grams / 100.0
                val cuisine = food.sourceAttribution.substringBefore("·").trim().ifBlank { "Weltküche" }
                GeneratedMealEntry(
                    mealSlot = slot,
                    dishName = food.name,
                    cuisineTag = cuisine,
                    prepMinutes = if (slot == "SNACK" || slot == "FRÜHSTÜCK") 10 else 20,
                    ingredients = listOf("$grams g ${food.name} (Standardzutaten)"),
                    instructions = "Portion (${grams} g) frisch zubereiten oder anrichten. Bei Bedarf mit frischem Salat oder Joghurt ergänzen.",
                    kcal = (food.kcalPer100g * factor).roundToInt(),
                    proteinG = ((food.proteinPer100g * factor) * 10.0).roundToInt() / 10.0,
                    carbsG = ((food.carbsPer100g * factor) * 10.0).roundToInt() / 10.0,
                    fatG = ((food.fatPer100g * factor) * 10.0).roundToInt() / 10.0
                )
            }
            GeneratedMealDay(dayIndex = dayNum, meals = meals)
        }

        val cuisinesLabel = request.cuisines.take(2).joinToString(" & ").ifBlank { "Weltküche" }
        return GeneratedMealPlan(
            title = "${safeDays}-Tage $cuisinesLabel Plan (Offline)",
            days = days
        )
    }

    private val PORK_OR_ALCOHOL_KEYWORDS = listOf("schwein", "speck", "schinken", "currywurst", "bacon", "salami", "wein ", "bier")
    private val MEAT_OR_FISH_KEYWORDS = listOf(
        "hähnchen", "huhn", "chicken", "rind", "lamm", "fleisch", "döner", "shawarma",
        "shish", "kibbeh", "köfte", "schnitzel", "gulasch", "bolognese", "gyros",
        "wurst", "currywurst", "lahmacun", "kusa", "kebab", "kebap", "speck", "schinken", "salami",
        "lachs", "fisch", "thunfisch", "meeresfrüchte", "paella", "sushi", "mansaf", "kabsa", "mandi", "shakriyeh", "yabrak"
    )
    private val NON_VEGAN_KEYWORDS = MEAT_OR_FISH_KEYWORDS + listOf(
        "käse", "quark", "joghurt", "milch", "butter", "ei ", "eier", "feta", "skyr", "kunafa", "shakshuka", "menemen", "carbonara"
    )
}
