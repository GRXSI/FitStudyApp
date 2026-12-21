package com.fitstudy.app.android

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.fitstudy.shared.ports.BiometricPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class AndroidBiometricAdapter(
    private val activityProvider: () -> FragmentActivity?
) : BiometricPort {

    override fun isBiometricAvailable(): Boolean {
        val activity = activityProvider() ?: return false
        val authenticators = allowedAuthenticatorsForSdk(Build.VERSION.SDK_INT)
        val result = BiometricManager.from(activity).canAuthenticate(authenticators)
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    override suspend fun authenticate(
        promptTitle: String,
        promptSubtitle: String?
    ): Boolean {
        val activity = activityProvider() ?: return false
        if (activity.isFinishing || activity.isDestroyed) return false

        return withContext(Dispatchers.Main.immediate) {
            if (activity.isFinishing || activity.isDestroyed) return@withContext false

            suspendCancellableCoroutine { continuation ->
                val executor = ContextCompat.getMainExecutor(activity)
                val callback = object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult
                    ) {
                        if (continuation.isActive) {
                            continuation.resume(true)
                        }
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence
                    ) {
                        if (continuation.isActive) {
                            continuation.resume(false)
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // Single failed attempt; prompt remains open for retry or device credential fallback.
                    }
                }

                try {
                    val authenticators = allowedAuthenticatorsForSdk(Build.VERSION.SDK_INT)
                    val promptInfo = BiometricPrompt.PromptInfo.Builder()
                        .setTitle(normalizePromptTitle(promptTitle))
                        .apply {
                            if (!promptSubtitle.isNullOrBlank()) {
                                setSubtitle(promptSubtitle)
                            }
                        }
                        .setAllowedAuthenticators(authenticators)
                        .build()

                    val prompt = BiometricPrompt(activity, executor, callback)
                    continuation.invokeOnCancellation {
                        executor.execute {
                            try {
                                if (!activity.isFinishing && !activity.isDestroyed) {
                                    prompt.cancelAuthentication()
                                }
                            } catch (_: IllegalStateException) {
                                // Lifecycle/FragmentManager may already be torn down on cancellation.
                            }
                        }
                    }
                    prompt.authenticate(promptInfo)
                } catch (_: IllegalArgumentException) {
                    if (continuation.isActive) {
                        continuation.resume(false)
                    }
                } catch (_: IllegalStateException) {
                    if (continuation.isActive) {
                        continuation.resume(false)
                    }
                }
            }
        }
    }

    companion object {
        internal const val DEFAULT_PROMPT_TITLE = "FitStudy entsperren"

        internal fun normalizePromptTitle(rawTitle: String): String =
            rawTitle.ifBlank { DEFAULT_PROMPT_TITLE }

        // On Android API 28-29, BIOMETRIC_STRONG | DEVICE_CREDENTIAL throws IllegalArgumentException
        // in AndroidX BiometricPrompt.PromptInfo.Builder; BIOMETRIC_WEAK | DEVICE_CREDENTIAL works
        // safely across API 26-29 while BIOMETRIC_STRONG | DEVICE_CREDENTIAL is used on API 30+.
        internal fun allowedAuthenticatorsForSdk(sdkInt: Int): Int =
            if (sdkInt >= Build.VERSION_CODES.R) {
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            } else {
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }
    }
}
