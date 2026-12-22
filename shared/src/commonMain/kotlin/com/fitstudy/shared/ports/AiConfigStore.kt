package com.fitstudy.shared.ports

enum class AiProviderKind(
    val labelDe: String,
    val defaultModel: String,
    val defaultEndpoint: String,
    val supportedModels: List<String>
) {
    GEMINI(
        labelDe = "Google Gemini (Kostenloser Free Tier / AI Pro)",
        defaultModel = "gemini-4-hydrogen",
        defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta/interactions",
        supportedModels = listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-2.5-flash")
    ),
    OPENAI(
        labelDe = "OpenAI / ChatGPT API",
        defaultModel = "gpt-4o-mini",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        supportedModels = listOf("gpt-4o-mini", "gpt-4o")
    )
}

/**
 * Local-only secure configuration store for optional user-provided AI API keys and provider settings.
 * Keys must NEVER be persisted in SQLite or included in encrypted backups / JSON exports.
 */
interface AiConfigStore {
    fun getProvider(): AiProviderKind
    fun setProvider(provider: AiProviderKind)
    fun getApiKey(provider: AiProviderKind = getProvider()): String?
    fun setApiKey(provider: AiProviderKind, apiKey: String)
    fun clearApiKey(provider: AiProviderKind)
    fun getModel(provider: AiProviderKind = getProvider()): String
    fun setModel(provider: AiProviderKind, model: String)
    fun getBaseUrl(provider: AiProviderKind = getProvider()): String
    fun setBaseUrl(provider: AiProviderKind, url: String)
}

class InMemoryAiConfigStore(
    initialProvider: AiProviderKind = AiProviderKind.GEMINI,
    initialKeys: Map<AiProviderKind, String> = emptyMap()
) : AiConfigStore {
    private var provider: AiProviderKind = initialProvider
    private val keys = initialKeys.toMutableMap()
    private val models = mutableMapOf<AiProviderKind, String>()
    private val baseUrls = mutableMapOf<AiProviderKind, String>()

    override fun getProvider(): AiProviderKind = provider
    override fun setProvider(provider: AiProviderKind) {
        this.provider = provider
    }

    override fun getApiKey(provider: AiProviderKind): String? =
        keys[provider]?.trim()?.takeIf { it.isNotEmpty() }

    override fun setApiKey(provider: AiProviderKind, apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            keys.remove(provider)
        } else {
            keys[provider] = trimmed
        }
    }

    override fun clearApiKey(provider: AiProviderKind) {
        keys.remove(provider)
    }

    override fun getModel(provider: AiProviderKind): String =
        models[provider]?.takeIf { it.isNotBlank() } ?: provider.defaultModel

    override fun setModel(provider: AiProviderKind, model: String) {
        if (model.isNotBlank()) models[provider] = model.trim()
    }

    override fun getBaseUrl(provider: AiProviderKind): String =
        baseUrls[provider]?.takeIf { it.isNotBlank() } ?: provider.defaultEndpoint

    override fun setBaseUrl(provider: AiProviderKind, url: String) {
        if (url.isNotBlank()) baseUrls[provider] = url.trim()
    }
}
