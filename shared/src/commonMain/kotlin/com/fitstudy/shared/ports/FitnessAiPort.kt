package com.fitstudy.shared.ports

import kotlinx.serialization.Serializable

enum class AiErrorKind {
    MISSING_KEY,
    RATE_LIMITED_429,
    QUOTA_EXCEEDED,
    INVALID_KEY,
    NETWORK,
    PARSE
}

@Serializable
data class CloudQuotaStatus(
    val tier: String = "GUEST",
    val used: Int = 0,
    val limit: Int = 5,
    val remaining: Int = 5,
    val email: String? = null
)

sealed interface AiResult<out T> {
    data class Success<T>(val data: T) : AiResult<T>
    data class Error(val kind: AiErrorKind, val messageDe: String) : AiResult<Nothing>
}

@Serializable
data class AiMealComponent(
    val name: String,
    val estimatedGrams: Double = 100.0,
    val kcal: Int = 0,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0
)

@Serializable
data class AiMealAnalysisResult(
    val dishName: String,
    val cuisineTag: String = "International",
    val components: List<AiMealComponent> = emptyList(),
    val totalKcal: Int = 0,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0,
    val fiberG: Double = 0.0,
    val qualityScore: Int = 70,
    val verdictDe: String = "",
    val tipsDe: List<String> = emptyList()
)

data class MealPlanRequest(
    val targetKcal: Int,
    val targetProteinG: Int,
    val targetCarbsG: Int,
    val targetFatG: Int,
    val daysCount: Int = 3,
    val mealsPerDay: Int = 3,
    val cuisines: List<String> = listOf("Syrisch & Levantinisch", "Deutsch & DACH"),
    val diets: List<String> = listOf("Halal"),
    val budgetStyle: String = "Standard",
    val exclusions: String = ""
)

@Serializable
data class GeneratedMealEntry(
    val mealSlot: String,
    val dishName: String,
    val cuisineTag: String = "International",
    val prepMinutes: Int = 15,
    val ingredients: List<String> = emptyList(),
    val instructions: String = "",
    val kcal: Int = 0,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0
)

@Serializable
data class GeneratedMealDay(
    val dayIndex: Int,
    val meals: List<GeneratedMealEntry> = emptyList()
)

@Serializable
data class GeneratedMealPlan(
    val title: String,
    val days: List<GeneratedMealDay> = emptyList()
)

@Serializable
data class AiBodyAnalysisResult(
    val postureNotesDe: String,
    val muscleBalanceNotesDe: String,
    val focusRecommendationsDe: List<String> = emptyList(),
    val disclaimerDe: String = DEFAULT_BODY_DISCLAIMER
) {
    companion object {
        const val DEFAULT_BODY_DISCLAIMER =
            "Unverbindliche KI-Fitness-Einschätzung – keine medizinische Diagnose und kein Ersatz für ärztliche Beratung."
    }
}

data class AiCoachContext(
    val goalDe: String,
    val targetKcal: Int,
    val eatenKcalToday: Int,
    val burnedKcalToday: Int,
    val proteinTodayG: Int,
    val proteinTargetG: Int,
    val workoutsThisWeek: Int,
    val weeklyTarget: Int,
    val avgSleepHours: Double,
    val activeProgramName: String? = null
)

data class AiCoachTurn(
    val role: String,
    val content: String
)

interface FitnessAiPort {
    suspend fun testConnection(): AiResult<String>
    suspend fun fetchCloudQuota(): AiResult<CloudQuotaStatus> =
        AiResult.Error(AiErrorKind.MISSING_KEY, "Cloud-Kontingent nur im FitStudy-Cloud-Modus verfügbar.")
    fun lastKnownQuota(): CloudQuotaStatus? = null
    suspend fun analyzeFoodPhoto(
        jpegBytes: ByteArray,
        hintText: String? = null,
        userGoalDe: String = "Halten"
    ): AiResult<AiMealAnalysisResult>

    suspend fun analyzeFoodText(
        description: String,
        userGoalDe: String = "Halten"
    ): AiResult<AiMealAnalysisResult>

    suspend fun generateMealPlan(request: MealPlanRequest): AiResult<GeneratedMealPlan>

    suspend fun analyzeBodyPhoto(
        jpegBytes: ByteArray,
        userGoalDe: String,
        sexDe: String
    ): AiResult<AiBodyAnalysisResult>

    suspend fun sendCoachMessage(
        userMessage: String,
        context: AiCoachContext,
        history: List<AiCoachTurn> = emptyList()
    ): AiResult<String>

    companion object {
        /**
         * Builds a clean, privacy-safe German fitness status prompt ready to copy or share
         * directly into the user's normal ChatGPT app (zero private photos or vault paths included).
         */
        fun buildExternalChatGptPrompt(context: AiCoachContext): String = buildString {
            appendLine("Ich nutze meine Fitness-App und möchte deinen Rat als Fitness- & Ernährungscoach:")
            appendLine("- Ziel: ${context.goalDe}")
            appendLine("- Kalorien heute: ${context.eatenKcalToday} / ${context.targetKcal} kcal (verbrannt: ~${context.burnedKcalToday} kcal)")
            appendLine("- Eiweiß heute: ${context.proteinTodayG} / ${context.proteinTargetG} g")
            appendLine("- Training diese Woche: ${context.workoutsThisWeek} / ${context.weeklyTarget} Einheiten")
            appendLine("- Durchschnittlicher Schlaf (7 Tage): ${((context.avgSleepHours * 10).toInt() / 10.0)} Std.")
            context.activeProgramName?.let { appendLine("- Aktiver Trainingsplan: $it") }
            appendLine()
            append("Gib mir bitte 3 konkrete, umsetzbare Tipps für heute und meine nächste Mahlzeit (gerne auch syrische, arabische oder deutsche High-Protein-Ideen).")
        }
    }
}
