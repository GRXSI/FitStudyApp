package com.fitstudy.shared.ports

enum class AiProviderKind(
    val labelDe: String,
    val defaultModel: String,
    val defaultEndpoint: String,
    val supportedModels: List<String>
) {
    FITSTUDY_CLOUD(
        labelDe = "FitStudy Cloud (Standard – kein API-Key nötig)",
        defaultModel = "gemini-4-hydrogen",
        defaultEndpoint = "https://fitstudy-ai-proxy.workers.dev",
        supportedModels = listOf("gemini-4-hydrogen")
    ),
    GEMINI(
        labelDe = "Eigener Google Gemini Key (Free Tier / AI Pro)",
        defaultModel = "gemini-4-hydrogen",
        defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta/interactions",
        supportedModels = listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-2.5-flash")
    ),
    OPENAI(
        labelDe = "Eigener OpenAI / ChatGPT API Key",
        defaultModel = "gpt-4o-mini",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        supportedModels = listOf("gpt-4o-mini", "gpt-4o")
    )
}

/**
 * Local-only secure configuration store for optional user-provided AI API keys,
 * FitStudy Cloud guest device ID, and signed Google OAuth session tokens.
 * Secrets must NEVER be persisted in SQLite or included in encrypted backups / JSON exports.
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

    // FitStudy Cloud (Guest UUID + optional Google OAuth session)
    fun getOrCreateDeviceId(): String
    fun getCloudSessionToken(): String?
    fun setCloudSession(token: String, email: String, name: String, tier: String)
    fun clearCloudSession()
    fun getSignedInEmail(): String?
    fun getSignedInName(): String?
    fun getSignedInTier(): String?

    fun isCloudSignedIn(): Boolean = !getCloudSessionToken().isNullOrBlank()
    fun hasActiveAiAccess(provider: AiProviderKind = getProvider()): Boolean =
        provider == AiProviderKind.FITSTUDY_CLOUD || !getApiKey(provider).isNullOrBlank()
}

class InMemoryAiConfigStore(
    initialProvider: AiProviderKind = AiProviderKind.GEMINI,
    initialKeys: Map<AiProviderKind, String> = emptyMap(),
    private var deviceId: String = "550e8400-e29b-41d4-a716-446655440000"
) : AiConfigStore {
    private var provider: AiProviderKind = initialProvider
    private val keys = initialKeys.toMutableMap()
    private val models = mutableMapOf<AiProviderKind, String>()
    private val baseUrls = mutableMapOf<AiProviderKind, String>()
    private var cloudToken: String? = null
    private var signedInEmail: String? = null
    private var signedInName: String? = null
    private var signedInTier: String? = null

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
        if (url.isNotBlank()) baseUrls[provider] = url.trim().trimEnd('/')
    }

    override fun getOrCreateDeviceId(): String = deviceId

    override fun getCloudSessionToken(): String? = cloudToken?.takeIf { it.isNotBlank() }

    override fun setCloudSession(token: String, email: String, name: String, tier: String) {
        cloudToken = token.trim().takeIf { it.isNotEmpty() }
        signedInEmail = email.trim().takeIf { it.isNotEmpty() }
        signedInName = name.trim().takeIf { it.isNotEmpty() }
        signedInTier = tier.trim().takeIf { it.isNotEmpty() }
    }

    override fun clearCloudSession() {
        cloudToken = null
        signedInEmail = null
        signedInName = null
        signedInTier = null
    }

    override fun getSignedInEmail(): String? = signedInEmail
    override fun getSignedInName(): String? = signedInName
    override fun getSignedInTier(): String? = signedInTier
}
