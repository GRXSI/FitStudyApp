package com.fitstudy.app.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import com.fitstudy.shared.ports.AiConfigStore
import com.fitstudy.shared.ports.AiProviderKind
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface KeystoreSecretCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherText: String): String?
}

/**
 * Encrypts user-supplied AI API keys using an AndroidKeyStore AES-256-GCM key before storing them
 * in private SharedPreferences. API keys are NEVER written in plaintext and NEVER exported in backups.
 */
class AndroidKeystoreAesGcmCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : KeystoreSecretCipher {

    override fun encrypt(plainText: String): String {
        return try {
            encryptInternal(plainText)
        } catch (_: KeyPermanentlyInvalidatedException) {
            deleteKeyAlias()
            encryptInternal(plainText)
        }
    }

    private fun encryptInternal(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        iv.copyInto(combined, 0)
        encrypted.copyInto(combined, iv.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun deleteKeyAlias() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(keyAlias)) {
                ks.deleteEntry(keyAlias)
            }
        }
    }

    override fun decrypt(cipherText: String): String? = runCatching {
        val combined = Base64.decode(cipherText, Base64.NO_WRAP)
        if (combined.size <= GCM_IV_LENGTH_BYTES) return null
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val encrypted = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        cipher.doFinal(encrypted).toString(Charsets.UTF_8)
    }.getOrNull()

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS = "fitstudy_ai_api_key_aes256"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH_BYTES = 12
        const val GCM_TAG_LENGTH_BITS = 128
    }
}

class AndroidAiConfigStore(
    context: Context,
    private val cipher: KeystoreSecretCipher = AndroidKeystoreAesGcmCipher()
) : AiConfigStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getProvider(): AiProviderKind {
        val raw = prefs.getString(KEY_PROVIDER, null)
        return AiProviderKind.entries.firstOrNull { it.name == raw } ?: AiProviderKind.FITSTUDY_CLOUD
    }

    override fun setProvider(provider: AiProviderKind) {
        prefs.edit().putString(KEY_PROVIDER, provider.name).apply()
    }

    override fun getApiKey(provider: AiProviderKind): String? {
        val encoded = prefs.getString(apiKeyPrefKey(provider), null) ?: return null
        return cipher.decrypt(encoded)?.trim()?.takeIf { it.isNotEmpty() }
    }

    override fun setApiKey(provider: AiProviderKind, apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            clearApiKey(provider)
            return
        }
        val encrypted = cipher.encrypt(trimmed)
        prefs.edit().putString(apiKeyPrefKey(provider), encrypted).apply()
    }

    override fun clearApiKey(provider: AiProviderKind) {
        prefs.edit().remove(apiKeyPrefKey(provider)).apply()
    }

    override fun getModel(provider: AiProviderKind): String =
        prefs.getString(modelPrefKey(provider), null)?.takeIf { it.isNotBlank() } ?: provider.defaultModel

    override fun setModel(provider: AiProviderKind, model: String) {
        val trimmed = model.trim()
        if (trimmed.isNotEmpty()) {
            prefs.edit().putString(modelPrefKey(provider), trimmed).apply()
        }
    }

    override fun getBaseUrl(provider: AiProviderKind): String =
        prefs.getString(baseUrlPrefKey(provider), null)?.takeIf { it.isNotBlank() } ?: provider.defaultEndpoint

    override fun setBaseUrl(provider: AiProviderKind, url: String) {
        val trimmed = url.trim().trimEnd('/')
        if (trimmed.isNotEmpty()) {
            prefs.edit().putString(baseUrlPrefKey(provider), trimmed).apply()
        }
    }

    override fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_CLOUD_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrEmpty()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_CLOUD_DEVICE_ID, created).apply()
        return created
    }

    override fun getCloudSessionToken(): String? {
        val encoded = prefs.getString(KEY_CLOUD_SESSION_TOKEN, null) ?: return null
        return cipher.decrypt(encoded)?.trim()?.takeIf { it.isNotEmpty() }
    }

    override fun setCloudSession(token: String, email: String, name: String, tier: String) {
        val trimmedToken = token.trim()
        if (trimmedToken.isEmpty()) {
            clearCloudSession()
            return
        }
        val encrypted = cipher.encrypt(trimmedToken)
        prefs.edit()
            .putString(KEY_CLOUD_SESSION_TOKEN, encrypted)
            .putString(KEY_CLOUD_EMAIL, email.trim())
            .putString(KEY_CLOUD_NAME, name.trim())
            .putString(KEY_CLOUD_TIER, tier.trim())
            .apply()
    }

    override fun clearCloudSession() {
        prefs.edit()
            .remove(KEY_CLOUD_SESSION_TOKEN)
            .remove(KEY_CLOUD_EMAIL)
            .remove(KEY_CLOUD_NAME)
            .remove(KEY_CLOUD_TIER)
            .apply()
    }

    override fun getSignedInEmail(): String? =
        prefs.getString(KEY_CLOUD_EMAIL, null)?.trim()?.takeIf { it.isNotEmpty() }

    override fun getSignedInName(): String? =
        prefs.getString(KEY_CLOUD_NAME, null)?.trim()?.takeIf { it.isNotEmpty() }

    override fun getSignedInTier(): String? =
        prefs.getString(KEY_CLOUD_TIER, null)?.trim()?.takeIf { it.isNotEmpty() }

    private fun apiKeyPrefKey(provider: AiProviderKind) = "enc_api_key_${provider.name.lowercase()}"
    private fun modelPrefKey(provider: AiProviderKind) = "model_${provider.name.lowercase()}"
    private fun baseUrlPrefKey(provider: AiProviderKind) = "base_url_${provider.name.lowercase()}"

    companion object {
        const val PREFS_NAME = "fitstudy_ai_secure_prefs"
        private const val KEY_PROVIDER = "ai_provider"
        private const val KEY_CLOUD_DEVICE_ID = "cloud_guest_device_id"
        private const val KEY_CLOUD_SESSION_TOKEN = "enc_cloud_session_token"
        private const val KEY_CLOUD_EMAIL = "cloud_signed_in_email"
        private const val KEY_CLOUD_NAME = "cloud_signed_in_name"
        private const val KEY_CLOUD_TIER = "cloud_signed_in_tier"
    }
}
