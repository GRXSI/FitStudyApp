package com.fitstudy.shared.domain.ai

import com.fitstudy.shared.ports.AiBodyAnalysisResult
import com.fitstudy.shared.ports.AiCoachContext
import com.fitstudy.shared.ports.AiCoachTurn
import com.fitstudy.shared.ports.AiConfigStore
import com.fitstudy.shared.ports.AiErrorKind
import com.fitstudy.shared.ports.AiMealAnalysisResult
import com.fitstudy.shared.ports.AiProviderKind
import com.fitstudy.shared.ports.AiResult
import com.fitstudy.shared.ports.FitnessAiPort
import com.fitstudy.shared.ports.GeneratedMealPlan
import com.fitstudy.shared.ports.MealPlanRequest
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class AiHttpResponse(
    val statusCode: Int,
    val body: String
)

fun interface AiHttpExecutor {
    suspend fun postJson(url: String, headers: Map<String, String>, jsonBody: String): AiHttpResponse
}

/**
 * Dual-provider KMP AI client implementing [FitnessAiPort] for both:
 * 1. Google Gemini Interactions REST API (`POST .../v1beta/interactions`, `Api-Revision: 2026-05-20`)
 * 2. OpenAI / ChatGPT Chat Completions REST API (`POST .../v1/chat/completions`)
 *
 * Swappable 1:1 to a future Play Store backend proxy by configuring `baseUrl` in [AiConfigStore].
 */
@OptIn(ExperimentalEncodingApi::class)
class GeminiFitnessAiClient(
    private val configStore: AiConfigStore,
    private val httpExecutor: AiHttpExecutor = defaultHttpExecutor()
) : FitnessAiPort {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    override suspend fun testConnection(): AiResult<String> {
        val provider = configStore.getProvider()
        val model = configStore.getModel(provider)
        val raw = executePrompt(
            systemInstruction = "Antworte kurz auf Deutsch in maximal einem Satz.",
            userText = "Bestätige kurz mit 'Verbindung erfolgreich', dass du erreichbar bist.",
            imageBytes = null,
            expectJson = false
        )
        return when (raw) {
            is AiResult.Error -> raw
            is AiResult.Success -> AiResult.Success("Verbunden mit ${provider.name} ($model): ${raw.data.take(80)}")
        }
    }

    override suspend fun analyzeFoodPhoto(
        jpegBytes: ByteArray,
        hintText: String?,
        userGoalDe: String
    ): AiResult<AiMealAnalysisResult> {
        if (jpegBytes.isEmpty()) {
            return AiResult.Error(AiErrorKind.PARSE, "Kein Bild zum Analysieren vorhanden.")
        }
        val extraHint = hintText?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "Zusätzlicher Hinweis des Nutzers: $it" }
            ?: ""
        val prompt = """
            Analysiere das abgebildete Essen als erfahrener internationaler Ernährungsberater.
            Du kennst syrische, arabische/levantinische, türkische, deutsche/DACH, europäische, asiatische, indische und internationale Hausmannskost (z. B. Makloubeh, Kibbeh, Fattoush, Tabbouleh, Yabrak, Mujadara, Mansaf, Kabsa, Shawarma, Käsespätzle, Ramen, Biryani) inklusive typischer Öle, Saucen und Beilagen.
            Ziel des Nutzers: $userGoalDe.
            $extraHint
            Antworte AUSSCHLIESSLICH als JSON-Objekt mit exakt diesen Feldern:
            {
              "dishName": "Name des Gerichts auf Deutsch",
              "cuisineTag": "z. B. Syrisch / Levantinisch",
              "components": [{"name": "Komponente", "estimatedGrams": 150.0, "kcal": 250, "proteinG": 18.0, "carbsG": 22.0, "fatG": 8.0}],
              "totalKcal": 620,
              "proteinG": 38.0,
              "carbsG": 64.0,
              "fatG": 20.0,
              "fiberG": 7.5,
              "qualityScore": 82,
              "verdictDe": "Kurze sachliche Bewertung (max. 6 Wörter)",
              "tipsDe": ["Konkreter Tipp 1", "Konkreter Tipp 2"]
            }
        """.trimIndent()

        return when (val raw = executePrompt(FOOD_SYSTEM_PROMPT, prompt, jpegBytes, expectJson = true)) {
            is AiResult.Error -> raw
            is AiResult.Success -> parseStructured(raw.data) { text ->
                val parsed = json.decodeFromString<AiMealAnalysisResult>(text)
                parsed.copy(
                    qualityScore = parsed.qualityScore.coerceIn(1, 100),
                    totalKcal = parsed.totalKcal.coerceAtLeast(0)
                )
            }
        }
    }

    override suspend fun analyzeFoodText(
        description: String,
        userGoalDe: String
    ): AiResult<AiMealAnalysisResult> {
        val clean = description.trim()
        if (clean.length < 2) {
            return AiResult.Error(AiErrorKind.PARSE, "Bitte beschreibe deine Mahlzeit genauer.")
        }
        val prompt = """
            Analysiere diese Mahlzeiten-Beschreibung (kann Deutsch, Englisch, Arabisch oder Transliteration enthalten):
            "$clean"
            Ziel des Nutzers: $userGoalDe.
            Schätze realistische Portionsgrößen (inkl. typischem Kochöl/Beilagen) und antworte AUSSCHLIESSLICH als JSON-Objekt:
            {
              "dishName": "Name des Gerichts auf Deutsch",
              "cuisineTag": "z. B. Syrisch / Deutsch / Türkisch",
              "components": [{"name": "Komponente", "estimatedGrams": 150.0, "kcal": 250, "proteinG": 18.0, "carbsG": 22.0, "fatG": 8.0}],
              "totalKcal": 620,
              "proteinG": 38.0,
              "carbsG": 64.0,
              "fatG": 20.0,
              "fiberG": 7.5,
              "qualityScore": 82,
              "verdictDe": "Kurze Bewertung",
              "tipsDe": ["Tipp 1", "Tipp 2"]
            }
        """.trimIndent()

        return when (val raw = executePrompt(FOOD_SYSTEM_PROMPT, prompt, imageBytes = null, expectJson = true)) {
            is AiResult.Error -> raw
            is AiResult.Success -> parseStructured(raw.data) { text ->
                val parsed = json.decodeFromString<AiMealAnalysisResult>(text)
                parsed.copy(
                    qualityScore = parsed.qualityScore.coerceIn(1, 100),
                    totalKcal = parsed.totalKcal.coerceAtLeast(0)
                )
            }
        }
    }

    override suspend fun generateMealPlan(request: MealPlanRequest): AiResult<GeneratedMealPlan> {
        val cuisinesText = request.cuisines.ifEmpty { listOf("Gemischt") }.joinToString(", ")
        val dietsText = request.diets.ifEmpty { listOf("Ausgewogen") }.joinToString(", ")
        val prompt = """
            Erstelle einen praxisnahen Essensplan auf Deutsch für ${request.daysCount} Tag(e) mit genau ${request.mealsPerDay} Mahlzeiten pro Tag.
            - Tagesziel: ~${request.targetKcal} kcal (Toleranz ±5 %), Eiweiß ~${request.targetProteinG} g, Kohlenhydrate ~${request.targetCarbsG} g, Fett ~${request.targetFatG} g
            - Gewählte Küchen: $cuisinesText
            - Ernährungsform / Regeln (STRIKT einhalten!): $dietsText
            - Budget / Zeitaufwand: ${request.budgetStyle}
            - Ausschlüsse / Allergien: ${request.exclusions.ifBlank { "keine" }}
            Nutze authentische, alltagstaugliche Gerichte aus den gewählten Küchen (z. B. bei Syrisch/Arabisch: Makloubeh, Shish Taouk, Foul Mudammas, Shakshuka, Fattoush, Mujadara, Hummus-Bowls; bei Deutsch: Quark-Bowls, Linseneintopf, Vollkorn-Gerichte).
            Antworte AUSSCHLIESSLICH als JSON-Objekt:
            {
              "title": "Plan-Titel",
              "days": [
                {
                  "dayIndex": 1,
                  "meals": [
                    {
                      "mealSlot": "FRÜHSTÜCK",
                      "dishName": "Gerichtname",
                      "cuisineTag": "Syrisch",
                      "prepMinutes": 15,
                      "ingredients": ["80 g Haferflocken", "200 g Magerquark"],
                      "instructions": "Kurze Zubereitung in 1–2 Sätzen.",
                      "kcal": 550,
                      "proteinG": 38.0,
                      "carbsG": 60.0,
                      "fatG": 14.0
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        return when (val raw = executePrompt(FOOD_SYSTEM_PROMPT, prompt, imageBytes = null, expectJson = true)) {
            is AiResult.Error -> raw
            is AiResult.Success -> parseStructured(raw.data) { text ->
                json.decodeFromString<GeneratedMealPlan>(text)
            }
        }
    }

    override suspend fun analyzeBodyPhoto(
        jpegBytes: ByteArray,
        userGoalDe: String,
        sexDe: String
    ): AiResult<AiBodyAnalysisResult> {
        if (jpegBytes.isEmpty()) {
            return AiResult.Error(AiErrorKind.PARSE, "Kein Bild für die Bodyanalyse vorhanden.")
        }
        val prompt = """
            Analysiere dieses Fitness-Foto sachlich, respektvoll und motivierend als Sportwissenschaftler & Personal Trainer (KEIN Body-Shaming, KEINE medizinische Diagnose).
            Kontext: Ziel = $userGoalDe, Geschlecht = $sexDe.
            Gib konkrete, konstruktive Hinweise zu:
            1. Haltung & Ausrichtung (z. B. Schulterposition, Rumpfstabilität, aufrechte Haltung)
            2. Sichtbare Muskelbalance (Stärken und Muskelgruppen mit Entwicklungspotenzial)
            3. 3 konkrete Trainings- und Mobilitätsempfehlungen
            Antworte AUSSCHLIESSLICH als JSON-Objekt:
            {
              "postureNotesDe": "Konstruktive Haltungsbeobachtung",
              "muscleBalanceNotesDe": "Sachliche Einschätzung der Muskelbalance",
              "focusRecommendationsDe": ["Empfehlung 1", "Empfehlung 2", "Empfehlung 3"],
              "disclaimerDe": "${AiBodyAnalysisResult.DEFAULT_BODY_DISCLAIMER}"
            }
        """.trimIndent()

        return when (val raw = executePrompt(BODY_COACH_SYSTEM_PROMPT, prompt, jpegBytes, expectJson = true)) {
            is AiResult.Error -> raw
            is AiResult.Success -> parseStructured(raw.data) { text ->
                val parsed = json.decodeFromString<AiBodyAnalysisResult>(text)
                parsed.copy(
                    disclaimerDe = parsed.disclaimerDe.ifBlank { AiBodyAnalysisResult.DEFAULT_BODY_DISCLAIMER }
                )
            }
        }
    }

    override suspend fun sendCoachMessage(
        userMessage: String,
        context: AiCoachContext,
        history: List<AiCoachTurn>
    ): AiResult<String> {
        val clean = userMessage.trim()
        if (clean.isEmpty()) {
            return AiResult.Error(AiErrorKind.PARSE, "Bitte gib eine Frage ein.")
        }
        val contextBlock = buildString {
            appendLine("Aktueller Nutzer-Kontext (nur Fitness-Kennzahlen, keine Fotos):")
            appendLine("- Ziel: ${context.goalDe}")
            appendLine("- Kalorien heute: ${context.eatenKcalToday} / ${context.targetKcal} kcal (verbrannt: ~${context.burnedKcalToday} kcal)")
            appendLine("- Eiweiß heute: ${context.proteinTodayG} / ${context.proteinTargetG} g")
            appendLine("- Trainings diese Woche: ${context.workoutsThisWeek} / ${context.weeklyTarget}")
            appendLine("- Ø Schlaf (7 Tage): ${((context.avgSleepHours * 10).toInt() / 10.0)} Std.")
            context.activeProgramName?.let { appendLine("- Aktiver Trainingsplan: $it") }
            if (history.isNotEmpty()) {
                appendLine("\nLetzte Nachrichten:")
                history.takeLast(6).forEach { turn ->
                    appendLine("${turn.role}: ${turn.content}")
                }
            }
            appendLine("\nAktuelle Frage: $clean")
        }
        return executePrompt(COACH_CHAT_SYSTEM_PROMPT, contextBlock, imageBytes = null, expectJson = false)
    }

    private suspend fun executePrompt(
        systemInstruction: String,
        userText: String,
        imageBytes: ByteArray?,
        expectJson: Boolean
    ): AiResult<String> {
        val provider = configStore.getProvider()
        val apiKey = configStore.getApiKey(provider)
        if (apiKey.isNullOrBlank()) {
            return AiResult.Error(
                AiErrorKind.MISSING_KEY,
                "Kein ${provider.labelDe} API-Key hinterlegt. Bitte unter Profil → KI-Einstellungen eintragen (oder Offline-Modus nutzen)."
            )
        }
        val model = configStore.getModel(provider)
        val endpoint = configStore.getBaseUrl(provider)

        val (headers, body) = when (provider) {
            AiProviderKind.GEMINI -> buildGeminiInteractionsRequest(
                apiKey = apiKey,
                model = model,
                systemInstruction = systemInstruction,
                userText = userText,
                imageBytes = imageBytes,
                expectJson = expectJson
            )
            AiProviderKind.OPENAI -> buildOpenAiChatRequest(
                apiKey = apiKey,
                model = model,
                systemInstruction = systemInstruction,
                userText = userText,
                imageBytes = imageBytes,
                expectJson = expectJson
            )
        }

        val response = try {
            httpExecutor.postJson(endpoint, headers, body)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            return AiResult.Error(
                AiErrorKind.NETWORK,
                "KI-Dienst momentan nicht erreichbar (offline oder Timeout). Nutze den Offline-Modus oder prüfe deine Verbindung."
            )
        }

        return when (response.statusCode) {
            in 200..299 -> {
                val extracted = when (provider) {
                    AiProviderKind.GEMINI -> extractGeminiText(response.body)
                    AiProviderKind.OPENAI -> extractOpenAiText(response.body)
                }
                if (extracted.isNullOrBlank()) {
                    AiResult.Error(AiErrorKind.PARSE, "Die KI hat keine verwertbare Antwort zurückgegeben.")
                } else {
                    AiResult.Success(extracted.trim())
                }
            }
            401, 403 -> AiResult.Error(
                AiErrorKind.INVALID_KEY,
                "Der hinterlegte ${provider.name}-API-Key wurde abgelehnt (401/403). Bitte prüfe den Key unter Profil → KI-Einstellungen."
            )
            429 -> AiResult.Error(
                AiErrorKind.RATE_LIMITED_429,
                "Kostenloses Tages-/Minutenlimit erreicht (HTTP 429). Es entstehen keine Kosten – bitte kurz warten oder Offline-Modus nutzen."
            )
            else -> AiResult.Error(
                AiErrorKind.NETWORK,
                "KI-Anfrage fehlgeschlagen (HTTP ${response.statusCode}). Bitte später erneut versuchen."
            )
        }
    }

    private fun buildGeminiInteractionsRequest(
        apiKey: String,
        model: String,
        systemInstruction: String,
        userText: String,
        imageBytes: ByteArray?,
        expectJson: Boolean
    ): Pair<Map<String, String>, String> {
        val headers = mapOf(
            "x-goog-api-key" to apiKey,
            "Api-Revision" to GEMINI_API_REVISION
        )
        val payload = buildJsonObject {
            put("model", model)
            put("system_instruction", systemInstruction)
            put("input", buildJsonArray {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", userText)
                })
                if (imageBytes != null) {
                    add(buildJsonObject {
                        put("type", "image")
                        put("data", Base64.encode(imageBytes))
                        put("mime_type", "image/jpeg")
                    })
                }
            })
            if (expectJson) {
                put("response_format", buildJsonObject {
                    put("type", "text")
                    put("mime_type", "application/json")
                })
            }
        }
        return headers to payload.toString()
    }

    private fun buildOpenAiChatRequest(
        apiKey: String,
        model: String,
        systemInstruction: String,
        userText: String,
        imageBytes: ByteArray?,
        expectJson: Boolean
    ): Pair<Map<String, String>, String> {
        val headers = mapOf(
            HttpHeaders.Authorization to "Bearer $apiKey"
        )
        val payload = buildJsonObject {
            put("model", model)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemInstruction)
                })
                add(buildJsonObject {
                    put("role", "user")
                    if (imageBytes != null) {
                        put("content", buildJsonArray {
                            add(buildJsonObject {
                                put("type", "text")
                                put("text", userText)
                            })
                            add(buildJsonObject {
                                put("type", "image_url")
                                put("image_url", buildJsonObject {
                                    put("url", "data:image/jpeg;base64,${Base64.encode(imageBytes)}")
                                })
                            })
                        })
                    } else {
                        put("content", userText)
                    }
                })
            })
            if (expectJson) {
                put("response_format", buildJsonObject {
                    put("type", "json_object")
                })
            }
        }
        return headers to payload.toString()
    }

    private fun extractGeminiText(rawBody: String): String? = runCatching {
        val root = json.parseToJsonElement(rawBody).jsonObject
        (root["output_text"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: (root["outputs"] as? JsonArray)
                ?.mapNotNull { elem ->
                    val obj = elem as? JsonObject ?: return@mapNotNull null
                    val blockType = (obj["type"] as? JsonPrimitive)?.contentOrNull
                    if (blockType != null && blockType != "text") return@mapNotNull null
                    (obj["text"] as? JsonPrimitive)?.contentOrNull
                }
                ?.joinToString("\n")
                ?.takeIf { it.isNotBlank() }
            ?: (root["steps"] as? JsonArray)
                ?.flatMap { step ->
                    val stepObj = step as? JsonObject ?: return@flatMap emptyList()
                    val stepType = (stepObj["type"] as? JsonPrimitive)?.contentOrNull
                    if (stepType != null && stepType != "model_output") return@flatMap emptyList()
                    val content = stepObj["content"] as? JsonArray ?: return@flatMap emptyList()
                    content.mapNotNull { c ->
                        val cObj = c as? JsonObject ?: return@mapNotNull null
                        val cType = (cObj["type"] as? JsonPrimitive)?.contentOrNull
                        if (cType != null && cType != "text") return@mapNotNull null
                        (cObj["text"] as? JsonPrimitive)?.contentOrNull
                    }
                }
                ?.joinToString("\n")
                ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun extractOpenAiText(rawBody: String): String? = runCatching {
        val root = json.parseToJsonElement(rawBody).jsonObject
        val choices = root["choices"] as? JsonArray ?: return null
        val first = choices.firstOrNull() as? JsonObject ?: return null
        val message = first["message"] as? JsonObject ?: return null
        (message["content"] as? JsonPrimitive)?.contentOrNull
    }.getOrNull()

    private inline fun <T> parseStructured(rawText: String, decoder: (String) -> T): AiResult<T> {
        val cleaned = stripMarkdownJsonFences(rawText)
        return try {
            AiResult.Success(decoder(cleaned))
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            AiResult.Error(
                AiErrorKind.PARSE,
                "Die KI-Antwort konnte nicht sauber gelesen werden. Bitte erneut versuchen."
            )
        }
    }

    private fun stripMarkdownJsonFences(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("```")) {
            val firstNewline = trimmed.indexOf('\n')
            val withoutOpen = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
            return withoutOpen.removeSuffix("```").trim()
        }
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            trimmed.substring(firstBrace, lastBrace + 1)
        } else {
            trimmed
        }
    }

    companion object {
        const val GEMINI_API_REVISION = "2026-05-20"
        private const val REQUEST_TIMEOUT_MILLIS = 45_000L

        private const val FOOD_SYSTEM_PROMPT =
            "Du bist ein präziser, kulturell kompetenter Ernährungsberater für syrische, arabische, türkische, deutsche, europäische und globale Küche. Antworte stets klar auf Deutsch und halte vorgegebene JSON-Strukturen strikt ein."

        private const val BODY_COACH_SYSTEM_PROMPT =
            "Du bist ein respektvoller, evidenzbasierter Personal Trainer. Keine medizinischen Diagnosen, kein Body-Shaming, sachliche und motivierende Fitness-Tipps auf Deutsch."

        private const val COACH_CHAT_SYSTEM_PROMPT =
            "Du bist ein kompakter, motivierender Fitness- und Ernährungscoach auf Deutsch. Nutze den mitgelieferten Tageskontext, antworte praxisnah in maximal 6–8 Zeilen und kenne syrische, arabische, türkische, deutsche sowie internationale Küche."

        fun defaultHttpExecutor(): AiHttpExecutor = AiHttpExecutor { url, headers, jsonBody ->
            val client = HttpClient {
                install(HttpTimeout) {
                    requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                    connectTimeoutMillis = 15_000L
                    socketTimeoutMillis = REQUEST_TIMEOUT_MILLIS
                }
            }
            try {
                val resp = client.post(url) {
                    contentType(ContentType.Application.Json)
                    headers.forEach { (k, v) -> header(k, v) }
                    setBody(jsonBody)
                }
                AiHttpResponse(statusCode = resp.status.value, body = resp.bodyAsText())
            } finally {
                client.close()
            }
        }
    }
}
