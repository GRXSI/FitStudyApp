package com.fitstudy.app.android

import android.content.Context
import com.fitstudy.shared.ports.AiProviderKind
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidAiConfigStoreTest {

    private object TestReversibleCipher : KeystoreSecretCipher {
        override fun encrypt(plainText: String): String = "ENC::" + plainText.reversed()
        override fun decrypt(cipherText: String): String? =
            if (cipherText.startsWith("ENC::")) cipherText.removePrefix("ENC::").reversed() else null
    }

    @Test
    fun configStore_encryptsKeysInPrefsSupportsDualProvidersAndClearsCleanly() {
        val context = RuntimeEnvironment.getApplication()
        val store = AndroidAiConfigStore(context, cipher = TestReversibleCipher)

        assertEquals(AiProviderKind.FITSTUDY_CLOUD, store.getProvider())
        assertTrue(store.hasActiveAiAccess())
        assertNull(store.getApiKey(AiProviderKind.GEMINI))

        val deviceId = store.getOrCreateDeviceId()
        assertEquals(deviceId, store.getOrCreateDeviceId())
        assertTrue(deviceId.length >= 32)

        store.setCloudSession("super.secret.session.jwt", "ammar@example.com", "Ammar", "GOOGLE")
        assertEquals("super.secret.session.jwt", store.getCloudSessionToken())
        assertEquals("ammar@example.com", store.getSignedInEmail())
        assertTrue(store.isCloudSignedIn())

        store.setApiKey(AiProviderKind.GEMINI, "AIzaSySecretKey123")
        store.setApiKey(AiProviderKind.OPENAI, "sk-OpenAiSecret456")
        store.setProvider(AiProviderKind.OPENAI)
        store.setModel(AiProviderKind.OPENAI, "gpt-4o")

        assertEquals(AiProviderKind.OPENAI, store.getProvider())
        assertEquals("AIzaSySecretKey123", store.getApiKey(AiProviderKind.GEMINI))
        assertEquals("sk-OpenAiSecret456", store.getApiKey(AiProviderKind.OPENAI))
        assertEquals("gpt-4o", store.getModel(AiProviderKind.OPENAI))

        // Verify plaintext API keys and session token are NEVER written raw to SharedPreferences
        val rawPrefs = context.getSharedPreferences(AndroidAiConfigStore.PREFS_NAME, Context.MODE_PRIVATE).all.toString()
        assertFalse(rawPrefs.contains("AIzaSySecretKey123"))
        assertFalse(rawPrefs.contains("sk-OpenAiSecret456"))
        assertFalse(rawPrefs.contains("super.secret.session.jwt"))
        assertTrue(rawPrefs.contains("ENC::"))

        store.clearApiKey(AiProviderKind.OPENAI)
        assertNull(store.getApiKey(AiProviderKind.OPENAI))
        store.clearCloudSession()
        assertNull(store.getCloudSessionToken())
        assertFalse(store.isCloudSignedIn())
    }
}
