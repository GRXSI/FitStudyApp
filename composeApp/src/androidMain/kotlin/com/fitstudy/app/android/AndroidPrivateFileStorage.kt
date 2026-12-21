package com.fitstudy.app.android

import android.content.Context
import com.fitstudy.shared.domain.security.AppLockController
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.PrivateFileCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class AndroidPrivateFileStorage(
    private val rootDir: File
) : FileStoragePort {

    constructor(context: Context) : this(File(context.filesDir, PRIVATE_VAULT_DIR_NAME))

    override suspend fun saveBytes(
        category: PrivateFileCategory,
        fileName: String,
        bytes: ByteArray
    ): String = withContext(Dispatchers.IO) {
        val targetFile = resolveSafeFile(category, fileName)
        if (!rootDir.exists()) {
            rootDir.mkdirs()
        }
        val nomediaFile = File(rootDir, NOMEDIA_FILE_NAME)
        if (!nomediaFile.exists()) {
            nomediaFile.createNewFile()
        }
        val parentDir = targetFile.parentFile
            ?: error("Target file has no parent directory.")
        if (!parentDir.exists()) {
            parentDir.mkdirs()
        }
        val tempFile = File(parentDir, ".tmp_${targetFile.name}_${System.nanoTime()}")
        try {
            tempFile.writeBytes(bytes)
            try {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } catch (err: Throwable) {
            tempFile.delete()
            throw err
        }
        targetFile.name
    }

    override suspend fun readBytes(
        category: PrivateFileCategory,
        relativePath: String
    ): ByteArray? = withContext(Dispatchers.IO) {
        val targetFile = resolveSafeFile(category, relativePath)
        if (!targetFile.exists() || !targetFile.isFile) {
            return@withContext null
        }
        targetFile.readBytes()
    }

    override suspend fun deleteFile(
        category: PrivateFileCategory,
        relativePath: String
    ): Boolean = withContext(Dispatchers.IO) {
        val targetFile = resolveSafeFile(category, relativePath)
        if (!targetFile.exists() || !targetFile.isFile) {
            return@withContext false
        }
        targetFile.delete()
    }

    override suspend fun listFiles(category: PrivateFileCategory): List<String> =
        withContext(Dispatchers.IO) {
            val categoryDir = resolveSafeCategoryDir(category)
            if (!categoryDir.exists() || !categoryDir.isDirectory) {
                return@withContext emptyList()
            }
            categoryDir.listFiles()
                ?.asSequence()
                ?.filter { it.isFile && !it.name.startsWith('.') }
                ?.map { it.name }
                ?.sorted()
                ?.toList()
                ?: emptyList()
        }

    private fun resolveSafeCategoryDir(category: PrivateFileCategory): File {
        val rootCanonicalPath = rootDir.canonicalPath
        val categoryDir = File(rootDir, categoryFolderName(category))
        val categoryCanonicalPath = categoryDir.canonicalPath
        require(categoryCanonicalPath.startsWith(rootCanonicalPath + File.separator)) {
            "Category directory escapes private vault root."
        }
        return categoryDir
    }

    private fun resolveSafeFile(category: PrivateFileCategory, rawName: String): File {
        val safeName = AppLockController.sanitizeFileName(rawName)
        val rootCanonicalPath = rootDir.canonicalPath
        val categoryDir = resolveSafeCategoryDir(category)
        val targetFile = File(categoryDir, safeName)
        val targetCanonicalPath = targetFile.canonicalPath
        require(targetCanonicalPath.startsWith(rootCanonicalPath + File.separator)) {
            "Target path escapes private vault root."
        }
        require(targetCanonicalPath.startsWith(categoryDir.canonicalPath + File.separator)) {
            "Target path escapes category directory."
        }
        return targetFile
    }

    private fun categoryFolderName(category: PrivateFileCategory): String =
        when (category) {
            PrivateFileCategory.PROGRESS_PHOTOS -> "progress_photos"
            PrivateFileCategory.STUDY_ATTACHMENTS -> "study_attachments"
            PrivateFileCategory.BACKUP_STAGING -> "backup_staging"
        }

    companion object {
        private const val PRIVATE_VAULT_DIR_NAME = "private_vault"
        private const val NOMEDIA_FILE_NAME = ".nomedia"
    }
}
