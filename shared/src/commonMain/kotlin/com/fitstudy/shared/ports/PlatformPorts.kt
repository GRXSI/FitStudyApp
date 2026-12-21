package com.fitstudy.shared.ports

enum class PrivateFileCategory {
    PROGRESS_PHOTOS,
    STUDY_ATTACHMENTS,
    BACKUP_STAGING
}

enum class TimerKind {
    WORKOUT_WARMUP,
    WORKOUT_REST,
    STUDY_POMODORO_FOCUS,
    STUDY_POMODORO_BREAK
}

data class RecognizedFoodCandidate(
    val name: String,
    val estimatedGrams: Double?,
    val confidence: Double
)

data class HealthMetricRecord(
    val dateIso: String,
    val externalSource: String,
    val externalSyncId: String,
    val sleepMinutes: Int? = null,
    val weightKg: Double? = null,
    val workoutTitle: String? = null,
    val workoutDurationMinutes: Int? = null
)

data class LocationPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestampEpochMillis: Long
)

interface BiometricPort {
    fun isBiometricAvailable(): Boolean
    suspend fun authenticate(promptTitle: String, promptSubtitle: String? = null): Boolean
}

interface FileStoragePort {
    suspend fun saveBytes(
        category: PrivateFileCategory,
        fileName: String,
        bytes: ByteArray
    ): String

    suspend fun readBytes(category: PrivateFileCategory, relativePath: String): ByteArray?
    suspend fun deleteFile(category: PrivateFileCategory, relativePath: String): Boolean
    suspend fun listFiles(category: PrivateFileCategory): List<String>
}

interface AiVisionPort {
    fun isAvailable(): Boolean
    suspend fun recognizeFoods(imageBytes: ByteArray): List<RecognizedFoodCandidate>
    suspend fun extractRawText(imageBytes: ByteArray): String?
}

interface TimerServicePort {
    suspend fun startTimer(
        kind: TimerKind,
        label: String,
        durationSeconds: Int,
        targetEndEpochMillis: Long
    )

    suspend fun pauseTimer(kind: TimerKind)
    suspend fun cancelTimer(kind: TimerKind)
}

interface BackupCryptoPort {
    suspend fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray
    suspend fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray
}

interface HealthPort {
    fun isAvailable(): Boolean
    suspend fun hasPermissions(): Boolean
    suspend fun readRecordsSince(sinceEpochMillis: Long): List<HealthMetricRecord>
}

interface LocationPort {
    fun isLocationPermissionGranted(): Boolean
    suspend fun lastKnownLocation(): LocationPoint?
}
