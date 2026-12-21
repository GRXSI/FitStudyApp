package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.roundToInt

class OpenFoodFactsClient(
    private val db: FitStudyDatabase,
    private val httpFetcher: suspend (String) -> String? = defaultHttpFetcher(),
    private val searchFetcher: suspend (String, Int) -> String? = defaultSearchFetcher()
) {
    constructor(
        db: FitStudyDatabase,
        httpFetcher: suspend (String) -> String?
    ) : this(db = db, httpFetcher = httpFetcher, searchFetcher = defaultSearchFetcher())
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

    /**
     * Searches Open Food Facts (DE/DACH) by product name. Returns an empty list cleanly
     * when offline, timed out, or malformed. Chosen items can be persisted offline via
     * [cacheOnlineProduct].
     */
    suspend fun searchByName(query: String, limit: Int = DEFAULT_SEARCH_LIMIT): List<FoodItemEntity> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)

        val rawResponse = try {
            searchFetcher(trimmed, safeLimit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return emptyList()
        } ?: return emptyList()

        if (rawResponse.isBlank()) return emptyList()
        return parseSearchJson(rawResponse)
    }

    /**
     * Persists a selected online Open Food Facts item into local SQLite so it becomes
     * available offline and searchable via FTS5.
     */
    suspend fun cacheOnlineProduct(food: FoodItemEntity): FoodItemEntity {
        val barcode = food.barcode?.trim()?.takeIf { it.isNotEmpty() }
        val normalized = food.copy(
            canonicalId = null,
            barcode = barcode,
            sourceAttribution = SOURCE_ATTRIBUTION
        )
        val rowId = if (barcode != null) {
            db.foodDao().upsertByBarcode(normalized)
        } else {
            db.foodDao().insert(normalized)
        }
        return if (rowId > 0L) {
            db.foodDao().getById(rowId) ?: normalized.copy(id = rowId)
        } else {
            normalized
        }
    }

    private fun parseSearchJson(rawJson: String): List<FoodItemEntity> {
        val root = try {
            json.parseToJsonElement(rawJson).jsonObject
        } catch (_: Throwable) {
            return emptyList()
        }
        val products = root["products"] as? JsonArray ?: return emptyList()
        val seenBarcodes = HashSet<String>()
        return products.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val code = obj.stringValue("code")?.takeIf { it.isNotBlank() }
            if (code != null && !seenBarcodes.add(code)) return@mapNotNull null
            parseProductObject(barcode = code, product = obj)
        }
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
        return parseProductObject(barcode = barcode, product = product)
    }

    private fun parseProductObject(barcode: String?, product: JsonObject): FoodItemEntity? {
        val baseName = product.stringValue("product_name_de")?.takeIf { it.isNotBlank() }
            ?: product.stringValue("product_name")?.takeIf { it.isNotBlank() }
            ?: return null
        val brand = product.stringValue("brands")
            ?.split(',')
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() && !baseName.contains(it, ignoreCase = true) }
        val displayName = if (brand != null) "$baseName ($brand)" else baseName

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
            name = displayName,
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
        const val USER_AGENT = "FitStudyApp/1.1 (Android; https://github.com/GRXSI/FitStudyApp)"
        private const val API_BASE_URL = "https://world.openfoodfacts.org/api/v2/product"
        private const val SEARCH_API_URL = "https://de.openfoodfacts.org/cgi/search.pl"
        private const val KJ_PER_KCAL = 4.184
        private const val REQUEST_TIMEOUT_MILLIS = 10_000L
        private const val DEFAULT_SEARCH_LIMIT = 15
        private const val MAX_SEARCH_LIMIT = 30

        fun productUrl(barcode: String): String = "$API_BASE_URL/$barcode.json"

        fun searchUrl(query: String, limit: Int): String =
            "$SEARCH_API_URL?search_terms=${query.encodeURLQueryComponent()}&search_simple=1&action=process&json=1&page_size=$limit&fields=code,product_name,product_name_de,brands,nutriments"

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

        fun defaultSearchFetcher(): suspend (String, Int) -> String? = { query, limit ->
            val client = HttpClient {
                install(HttpTimeout) {
                    requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                    connectTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                }
            }
            try {
                val response = client.get(searchUrl(query, limit)) {
                    header(HttpHeaders.UserAgent, USER_AGENT)
                }
                if (response.status.isSuccess()) response.bodyAsText() else null
            } finally {
                client.close()
            }
        }
    }
}
