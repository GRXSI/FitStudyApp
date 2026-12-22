package com.fitstudy.app.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import com.fitstudy.shared.ports.AiConfigStore
import com.fitstudy.shared.ports.AiProviderKind
import java.security.KeyStore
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
        return AiProviderKind.entries.firstOrNull { it.name == raw } ?: AiProviderKind.GEMINI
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
        val trimmed = url.trim()
        if (trimmed.isNotEmpty()) {
            prefs.edit().putString(baseUrlPrefKey(provider), trimmed).apply()
        }
    }

    private fun apiKeyPrefKey(provider: AiProviderKind) = "enc_api_key_${provider.name.lowercase()}"
    private fun modelPrefKey(provider: AiProviderKind) = "model_${provider.name.lowercase()}"
    private fun baseUrlPrefKey(provider: AiProviderKind) = "base_url_${provider.name.lowercase()}"

    companion object {
        const val PREFS_NAME = "fitstudy_ai_secure_prefs"
        private const val KEY_PROVIDER = "ai_provider"
    }
}
