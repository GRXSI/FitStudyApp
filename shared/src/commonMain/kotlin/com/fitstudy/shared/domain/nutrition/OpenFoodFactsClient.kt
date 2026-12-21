package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.roundToInt

class OpenFoodFactsClient(
    private val db: FitStudyDatabase,
    private val httpFetcher: suspend (String) -> String? = defaultHttpFetcher()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchByBarcode(barcode: String): FoodItemEntity? {
        val normalizedBarcode = barcode.trim()
        if (normalizedBarcode.isEmpty()) return null

        db.foodDao().getByBarcode(normalizedBarcode)?.let { return it }

        val rawResponse = try {
            httpFetcher(normalizedBarcode)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return null
        } ?: return null

        if (rawResponse.isBlank()) return null

        val entity = parseProductJson(normalizedBarcode, rawResponse) ?: return null
        val rowId = db.foodDao().upsertByBarcode(entity)
        if (rowId == -1L) return null
        return db.foodDao().getById(rowId) ?: entity.copy(id = rowId)
    }

    private fun parseProductJson(barcode: String, rawJson: String): FoodItemEntity? {
        val root = try {
            json.parseToJsonElement(rawJson).jsonObject
        } catch (_: Throwable) {
            return null
        }

        val status = (root["status"] as? JsonPrimitive)?.intOrNull
        if (status != null && status != 1) {
            return null
        }

        val product = root["product"] as? JsonObject ?: return null
        val name = product.stringValue("product_name")?.takeIf { it.isNotBlank() }
            ?: product.stringValue("product_name_de")?.takeIf { it.isNotBlank() }
            ?: return null
        val nutriments = product["nutriments"] as? JsonObject ?: return null

        val kcal = nutriments.doubleValue("energy-kcal_100g")?.roundToInt()
            ?: nutriments.doubleValue("energy-kj_100g")?.let { (it / KJ_PER_KCAL).roundToInt() }
            ?: return null

        val protein = nutriments.doubleValue("proteins_100g") ?: 0.0
        val carbs = nutriments.doubleValue("carbohydrates_100g") ?: 0.0
        val fat = nutriments.doubleValue("fat_100g") ?: 0.0

        return FoodItemEntity(
            canonicalId = null,
            barcode = barcode,
            name = name,
            kcalPer100g = kcal,
            proteinPer100g = protein,
            carbsPer100g = carbs,
            fatPer100g = fat,
            gramsPerPiece = null,
            densityGPerMl = 1.0,
            sourceAttribution = SOURCE_ATTRIBUTION
        )
    }

    private fun JsonObject.stringValue(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()

    private fun JsonObject.doubleValue(key: String): Double? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        val parsed = primitive.doubleOrNull
            ?: primitive.contentOrNull?.replace(',', '.')?.toDoubleOrNull()
            ?: return null
        return parsed.takeIf { it.isFinite() && it >= 0.0 }
    }

    companion object {
        const val SOURCE_ATTRIBUTION = "Open Food Facts (ODbL)"
        const val USER_AGENT = "FitStudyApp/1.0 (Android)"
        private const val API_BASE_URL = "https://world.openfoodfacts.org/api/v2/product"
        private const val KJ_PER_KCAL = 4.184
        private const val REQUEST_TIMEOUT_MILLIS = 10_000L

        fun productUrl(barcode: String): String = "$API_BASE_URL/$barcode.json"

        fun defaultHttpFetcher(): suspend (String) -> String? = { barcode ->
            val sanitized = barcode.trim()
            if (sanitized.isEmpty() || !sanitized.all { it.isLetterOrDigit() || it == '-' }) {
                null
            } else {
                val client = HttpClient {
                    install(HttpTimeout) {
                        requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                        connectTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                    }
                }
                try {
                    val response = client.get(productUrl(sanitized)) {
                        header(HttpHeaders.UserAgent, USER_AGENT)
                    }
                    if (response.status.isSuccess()) response.bodyAsText() else null
                } finally {
                    client.close()
                }
            }
        }
    }
}
