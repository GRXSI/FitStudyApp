package com.fitstudy.shared.domain.ai

import com.fitstudy.shared.ports.AiCoachContext
import com.fitstudy.shared.ports.AiErrorKind
import com.fitstudy.shared.ports.AiProviderKind
import com.fitstudy.shared.ports.AiResult
import com.fitstudy.shared.ports.FitnessAiPort
import com.fitstudy.shared.ports.InMemoryAiConfigStore
import com.fitstudy.shared.ports.MealPlanRequest
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeminiFitnessAiClientTest {

    @Test
    fun missingApiKey_returnsMissingKeyWithoutNetworkCall() = runTest {
        var calls = 0
        val client = GeminiFitnessAiClient(
            configStore = InMemoryAiConfigStore(),
            httpExecutor = AiHttpExecutor { _, _, _ ->
                calls++
                AiHttpResponse(200, "{}")
            }
        )
        val result = client.analyzeFoodText("1 Teller Makloubeh", "Muskelaufbau")
        assertTrue(result is AiResult.Error)
        assertEquals(AiErrorKind.MISSING_KEY, (result as AiResult.Error).kind)
        assertEquals(0, calls)
    }

    @Test
    fun geminiProvider_sendsInteractionsHeadersImageBase64AndParsesSyrianMealAnalysis() = runTest {
        val store = InMemoryAiConfigStore(
            initialProvider = AiProviderKind.GEMINI,
            initialKeys = mapOf(AiProviderKind.GEMINI to "AIza-test-key")
        )
        var capturedUrl = ""
        var capturedHeaders = emptyMap<String, String>()
        var capturedBody = ""

        val geminiJsonResponse = """
            {
              "outputs": [
                {
                  "type": "text",
                  "text": "{\"dishName\":\"Makloubeh mit Hähnchen\",\"cuisineTag\":\"Syrisch / Levantinisch\",\"components\":[{\"name\":\"Gewürzreis & Aubergine\",\"estimatedGrams\":220,\"kcal\":330,\"proteinG\":7.0,\"carbsG\":58.0,\"fatG\":7.0},{\"name\":\"Hähnchenbrust\",\"estimatedGrams\":150,\"kcal\":240,\"proteinG\":44.0,\"carbsG\":0.0,\"fatG\":5.0}],\"totalKcal\":570,\"proteinG\":51.0,\"carbsG\":58.0,\"fatG\":12.0,\"fiberG\":6.0,\"qualityScore\":88,\"verdictDe\":\"Top für Muskelaufbau\",\"tipsDe\":[\"Joghurt dazu ergänzt Probiotika\",\"Wenig Öl beim Braten hält Kalorien niedrig\"]}"
                }
              ]
            }
        """.trimIndent()

        val client = GeminiFitnessAiClient(
            configStore = store,
            httpExecutor = AiHttpExecutor { url, headers, body ->
                capturedUrl = url
                capturedHeaders = headers
                capturedBody = body
                AiHttpResponse(200, geminiJsonResponse)
            }
        )

        val result = client.analyzeFoodPhoto(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01), "Makloubeh", "Muskelaufbau")
        assertTrue(result is AiResult.Success)
        val data = (result as AiResult.Success).data
        assertEquals("Makloubeh mit Hähnchen", data.dishName)
        assertEquals("Syrisch / Levantinisch", data.cuisineTag)
        assertEquals(570, data.totalKcal)
        assertEquals(88, data.qualityScore)
        assertEquals(2, data.components.size)

        assertTrue(capturedUrl.contains("/v1beta/interactions"))
        assertEquals("AIza-test-key", capturedHeaders["x-goog-api-key"])
        assertEquals(GeminiFitnessAiClient.GEMINI_API_REVISION, capturedHeaders["Api-Revision"])
        assertTrue(capturedBody.contains("\"type\":\"image\""))
        assertTrue(capturedBody.contains("application/json"))
    }

    @Test
    fun openAiProvider_supportsChatGptVisionMealPlanAndHandles429And401Cleanly() = runTest {
        val store = InMemoryAiConfigStore(
            initialProvider = AiProviderKind.OPENAI,
            initialKeys = mapOf(AiProviderKind.OPENAI to "sk-test-openai")
        )
        var capturedAuth = ""
        val openAiMealPlanResp = """
            {
              "choices": [
                {
                  "message": {
                    "content": "{\"title\":\"3-Tage Syrisch & Deutsch Halal\",\"days\":[{\"dayIndex\":1,\"meals\":[{\"mealSlot\":\"MITTAG\",\"dishName\":\"Shish Taouk mit Fattoush\",\"cuisineTag\":\"Syrisch\",\"prepMinutes\":20,\"ingredients\":[\"200 g Hähnchenbrust\",\"150 g Salat\"],\"instructions\":\"Kurz grillen.\",\"kcal\":520,\"proteinG\":48.0,\"carbsG\":32.0,\"fatG\":18.0}]}]}"
                  }
                }
              ]
            }
        """.trimIndent()

        val okClient = GeminiFitnessAiClient(
            configStore = store,
            httpExecutor = AiHttpExecutor { _, headers, _ ->
                capturedAuth = headers["Authorization"].orEmpty()
                AiHttpResponse(200, openAiMealPlanResp)
            }
        )
        val planRes = okClient.generateMealPlan(MealPlanRequest(2200, 150, 240, 65, daysCount = 1, mealsPerDay = 3))
        assertTrue(planRes is AiResult.Success)
        assertEquals("Bearer sk-test-openai", capturedAuth)
        assertEquals("3-Tage Syrisch & Deutsch Halal", (planRes as AiResult.Success).data.title)

        // HTTP 429 rate-limit check
        val rateLimited = GeminiFitnessAiClient(
            configStore = store,
            httpExecutor = AiHttpExecutor { _, _, _ -> AiHttpResponse(429, "rate limit") }
        ).testConnection()
        assertTrue(rateLimited is AiResult.Error)
        assertEquals(AiErrorKind.RATE_LIMITED_429, (rateLimited as AiResult.Error).kind)

        // HTTP 401 invalid key check
        val invalid = GeminiFitnessAiClient(
            configStore = store,
            httpExecutor = AiHttpExecutor { _, _, _ -> AiHttpResponse(401, "unauthorized") }
        ).testConnection()
        assertTrue(invalid is AiResult.Error)
        assertEquals(AiErrorKind.INVALID_KEY, (invalid as AiResult.Error).kind)

        // ChatGPT external share prompt includes context cleanly without private photo paths
        val sharePrompt = FitnessAiPort.buildExternalChatGptPrompt(
            AiCoachContext("Muskelaufbau", 2600, 1800, 320, 120, 160, 3, 4, 7.5, "Push / Pull / Legs")
        )
        assertTrue(sharePrompt.contains("Muskelaufbau"))
        assertTrue(sharePrompt.contains("Push / Pull / Legs"))
        assertTrue(!sharePrompt.contains("private_vault"))
    }

    @Test
    fun geminiInteractionsSteps_filtersOnlyModelOutputTextIgnoringUserInputAndThought() = runTest {
        val store = InMemoryAiConfigStore(
            initialProvider = AiProviderKind.GEMINI,
            initialKeys = mapOf(AiProviderKind.GEMINI to "AIza-test-key")
        )
        val stepsResponse = """
            {
              "steps": [
                {
                  "type": "user_input",
                  "content": [
                    { "type": "text", "text": "Antworte als JSON: {\"dishName\":\"EXAMPLE_SHOULD_NOT_PARSE\"}" }
                  ]
                },
                {
                  "type": "thought",
                  "content": [
                    { "type": "thought", "text": "Thinking about calories {not valid json}" }
                  ]
                },
                {
                  "type": "model_output",
                  "content": [
                    { "type": "thought", "text": "Internal reasoning" },
                    {
                      "type": "text",
                      "text": "{\"dishName\":\"Fattoush mit gegrilltem Hähnchen\",\"cuisineTag\":\"Syrisch\",\"components\":[],\"totalKcal\":430,\"proteinG\":41.0,\"carbsG\":28.0,\"fatG\":15.0,\"fiberG\":7.0,\"qualityScore\":92,\"verdictDe\":\"Super frisch\",\"tipsDe\":[]}"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val client = GeminiFitnessAiClient(
            configStore = store,
            httpExecutor = AiHttpExecutor { _, _, _ -> AiHttpResponse(200, stepsResponse) }
        )
        val result = client.analyzeFoodText("Fattoush mit Hähnchen", "Abnehmen")
        assertTrue(result is AiResult.Success, "Expected success from steps model_output, got $result")
        val data = (result as AiResult.Success).data
        assertEquals("Fattoush mit gegrilltem Hähnchen", data.dishName)
        assertEquals(430, data.totalKcal)
        assertEquals(92, data.qualityScore)
    }

    @Test
    fun fitStudyCloudProvider_sendsGuestUuidAndBearerSessionParsesQuotaHeadersAndHandles429() = runTest {
        val store = InMemoryAiConfigStore(
            initialProvider = AiProviderKind.FITSTUDY_CLOUD,
            deviceId = "550e8400-e29b-41d4-a716-446655440000"
        )
        store.setBaseUrl(AiProviderKind.FITSTUDY_CLOUD, "https://proxy.fitstudy.test")

        var capturedUrl = ""
        var capturedHeaders = emptyMap<String, String>()
        val client = GeminiFitnessAiClient(
            configStore = store,
            httpExecutor = AiHttpExecutor { url, headers, _ ->
                capturedUrl = url
                capturedHeaders = headers
                AiHttpResponse(
                    statusCode = 200,
                    body = """{"dishName":"Kibbeh mit Joghurt","cuisineTag":"Syrisch","components":[],"totalKcal":510,"proteinG":34.0,"carbsG":45.0,"fatG":19.0,"fiberG":5.0,"qualityScore":84,"verdictDe":"Gut","tipsDe":[]}""",
                    headers = mapOf(
                        "X-Quota-Used" to "1",
                        "X-Quota-Limit" to "5",
                        "X-Quota-Remaining" to "4",
                        "X-Account-Tier" to "GUEST"
                    )
                )
            },
            httpGetExecutor = AiHttpGetExecutor { url, _ ->
                if (url.endsWith("/v1/health")) {
                    AiHttpResponse(200, """{"ok":true,"aiConfigured":true}""")
                } else {
                    AiHttpResponse(200, """{"quota":{"tier":"GUEST","used":1,"limit":5,"remaining":4}}""")
                }
            }
        )

        val foodRes = client.analyzeFoodText("1 Teller Kibbeh", "Halten")
        assertTrue(foodRes is AiResult.Success)
        assertEquals("https://proxy.fitstudy.test/v1/ai/food-text", capturedUrl)
        assertEquals("550e8400-e29b-41d4-a716-446655440000", capturedHeaders["X-FitStudy-Device-Id"])
        assertEquals(4, client.lastKnownQuota()?.remaining)
        assertEquals("GUEST", client.lastKnownQuota()?.tier)

        // Signed-in Google user switches to Authorization: Bearer token and gets 10/day quota
        store.setCloudSession("signed.jwt.token", "ammar@example.com", "Ammar", "GOOGLE")
        val quotaClient = GeminiFitnessAiClient(
            configStore = store,
            httpExecutor = AiHttpExecutor { _, headers, _ ->
                capturedHeaders = headers
                AiHttpResponse(
                    statusCode = 429,
                    body = """{"error":"QUOTA_EXCEEDED","messageDe":"Dein Tageslimit (10/10) ist erreicht."}""",
                    headers = mapOf("X-Quota-Used" to "10", "X-Quota-Limit" to "10", "X-Quota-Remaining" to "0", "X-Account-Tier" to "GOOGLE")
                )
            }
        )
        val blocked = quotaClient.analyzeFoodText("Noch eins", "Halten")
        assertTrue(blocked is AiResult.Error)
        assertEquals(AiErrorKind.QUOTA_EXCEEDED, (blocked as AiResult.Error).kind)
        assertEquals("Bearer signed.jwt.token", capturedHeaders["Authorization"])
        assertEquals(0, quotaClient.lastKnownQuota()?.remaining)
        assertEquals("GOOGLE", quotaClient.lastKnownQuota()?.tier)
    }
}
