package com.fitstudy.shared.domain.body

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.ProgressPhotoEntity
import com.fitstudy.shared.domain.security.AppLockController
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.PrivateFileCategory
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlin.random.Random

enum class PhotoPose {
    FRONT,
    SIDE,
    BACK,
    CUSTOM
}

class ProgressPhotoRepository(
    private val db: FitStudyDatabase,
    private val storage: FileStoragePort,
    private val clock: AppClock = SystemAppClock()
) {
    private val sequenceMutex = Mutex()
    private var nextSequence = 0L

    suspend fun savePhoto(
        pose: PhotoPose,
        takenAt: LocalDate,
        bytes: ByteArray,
        weightKg: Double? = null,
        notes: String? = null
    ): ProgressPhotoEntity {
        require(bytes.isNotEmpty()) { "Foto-Daten dürfen nicht leer sein." }
        weightKg?.let {
            require(it.isFinite() && it > 0.0) { "Gewicht muss positiv und endlich sein, erhalten: $it" }
        }

        val createdAt = clock.nowEpochMillis()
        val fileName = nextUniqueFileName(pose = pose, takenAt = takenAt, createdAt = createdAt)
        val combinedNotes = buildNotes(weightKg = weightKg, notes = notes)

        val savedRelativePath = storage.saveBytes(
            category = PrivateFileCategory.PROGRESS_PHOTOS,
            fileName = fileName,
            bytes = bytes
        )

        return try {
            val entity = ProgressPhotoEntity(
                dateIso = takenAt.toString(),
                relativePath = savedRelativePath,
                pose = pose.name,
                notes = combinedNotes,
                createdAtEpochMillis = createdAt
            )
            val id = db.progressPhotoDao().insert(entity)
            entity.copy(id = id)
        } catch (t: Throwable) {
            withContext(NonCancellable) {
                runCatching {
                    storage.deleteFile(PrivateFileCategory.PROGRESS_PHOTOS, savedRelativePath)
                }
            }
            throw t
        }
    }

    suspend fun listByPose(pose: PhotoPose): List<ProgressPhotoEntity> =
        db.progressPhotoDao().listByPose(pose.name)

    suspend fun latestPhotoForPose(pose: PhotoPose): ProgressPhotoEntity? =
        db.progressPhotoDao().latestByPose(pose.name)

    suspend fun readPhotoBytes(entry: ProgressPhotoEntity): ByteArray =
        storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, entry.relativePath)
            ?: throw IllegalStateException("Fortschrittsfoto nicht im privaten Speicher gefunden: ${entry.relativePath}")

    suspend fun deletePhoto(entry: ProgressPhotoEntity): Boolean {
        val deletedRows = if (entry.id > 0L) {
            db.progressPhotoDao().deleteById(entry.id)
        } else {
            0
        }
        val fileDeleted = storage.deleteFile(PrivateFileCategory.PROGRESS_PHOTOS, entry.relativePath)
        return deletedRows > 0 && fileDeleted
    }

    private suspend fun nextUniqueFileName(
        pose: PhotoPose,
        takenAt: LocalDate,
        createdAt: Long
    ): String {
        val seq = sequenceMutex.withLock {
            nextSequence += 1L
            nextSequence
        }
        val dateCompact = takenAt.toString().replace("-", "")
        val randomSuffix = Random.nextInt(100_000, 1_000_000)
        val raw = "photo_${pose.name.lowercase()}_${dateCompact}_${createdAt}_${seq}_${randomSuffix}.jpg"
        return AppLockController.sanitizeFileName(raw)
    }

    private fun buildNotes(weightKg: Double?, notes: String?): String {
        val trimmedNotes = notes?.trim()?.takeIf { it.isNotEmpty() }
        val weightLabel = weightKg?.let { "$it kg" }
        return listOfNotNull(weightLabel, trimmedNotes).joinToString(" · ")
    }
}
