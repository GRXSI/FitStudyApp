package com.fitstudy.app.ios

import com.fitstudy.shared.ports.AiConfigStore
import com.fitstudy.shared.ports.AiVisionPort
import com.fitstudy.shared.ports.InMemoryAiConfigStore
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.BiometricPort
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.HealthMetricRecord
import com.fitstudy.shared.ports.HealthPort
import com.fitstudy.shared.ports.LocationPoint
import com.fitstudy.shared.ports.LocationPort
import com.fitstudy.shared.ports.PrivateFileCategory
import com.fitstudy.shared.ports.RecognizedFoodCandidate
import com.fitstudy.shared.ports.TimerKind
import com.fitstudy.shared.ports.TimerServicePort

/**
 * Phase-3 iOS platform port stubs allowing common Compose UI and DI modules to compile cleanly
 * for iosX64, iosArm64, and iosSimulatorArm64 targets ahead of native Swift/iOS integration.
 */
class IosBiometricPortStub : BiometricPort {
    override fun isBiometricAvailable(): Boolean = false

    override suspend fun authenticate(promptTitle: String, promptSubtitle: String?): Boolean = false
}

class IosFileStoragePortStub : FileStoragePort {
    private val memoryStore = mutableMapOf<Pair<PrivateFileCategory, String>, ByteArray>()

    override suspend fun saveBytes(
        category: PrivateFileCategory,
        fileName: String,
        bytes: ByteArray
    ): String {
        memoryStore[category to fileName] = bytes.copyOf()
        return fileName
    }

    override suspend fun readBytes(category: PrivateFileCategory, relativePath: String): ByteArray? =
        memoryStore[category to relativePath]?.copyOf()

    override suspend fun deleteFile(category: PrivateFileCategory, relativePath: String): Boolean =
        memoryStore.remove(category to relativePath) != null

    override suspend fun listFiles(category: PrivateFileCategory): List<String> =
        memoryStore.keys.filter { it.first == category }.map { it.second }.sorted()
}

class IosAiVisionPortStub : AiVisionPort {
    override fun isAvailable(): Boolean = false

    override suspend fun recognizeFoods(imageBytes: ByteArray): List<RecognizedFoodCandidate> = emptyList()

    override suspend fun extractRawText(imageBytes: ByteArray): String? = null
}

class IosTimerServicePortStub : TimerServicePort {
    override suspend fun startTimer(
        kind: TimerKind,
        label: String,
        durationSeconds: Int,
        targetEndEpochMillis: Long
    ) = Unit

    override suspend fun pauseTimer(kind: TimerKind) = Unit

    override suspend fun cancelTimer(kind: TimerKind) = Unit
}

class IosBackupCryptoPortStub : BackupCryptoPort {
    override suspend fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray {
        error("iOS Backup-Verschlüsselung ist für Phase 3 geplant.")
    }

    override suspend fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray {
        error("iOS Backup-Entschlüsselung ist für Phase 3 geplant.")
    }
}

class IosHealthPortStub : HealthPort {
    override fun isAvailable(): Boolean = false

    override suspend fun hasPermissions(): Boolean = false

    override suspend fun readRecordsSince(sinceEpochMillis: Long): List<HealthMetricRecord> = emptyList()
}

class IosLocationPortStub : LocationPort {
    override fun isLocationPermissionGranted(): Boolean = false

    override suspend fun lastKnownLocation(): LocationPoint? = null
}

class IosAiConfigStoreStub(
    private val delegate: InMemoryAiConfigStore = InMemoryAiConfigStore()
) : AiConfigStore by delegate
