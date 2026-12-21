package com.fitstudy.app.android

import com.fitstudy.shared.ports.BackupCryptoPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Standard JCA (Android API 26+) backup encryption:
 * GZIP compression -> PBKDF2WithHmacSHA256 (120,000 iterations, 16-byte salt) -> AES/GCM/NoPadding (256-bit key, 12-byte IV, 128-bit tag).
 *
 * Binary layout:
 * [0..3]   magic "FSBK"
 * [4]      format version (0x01)
 * [5..20]  16-byte random salt
 * [21..32] 12-byte random IV
 * [33..]   AES-GCM ciphertext + 16-byte authentication tag (header [0..32] authenticated as AAD)
 */
class AndroidAesZipBackupCrypto(
    private val secureRandom: SecureRandom = SecureRandom()
) : BackupCryptoPort {

    override suspend fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray =
        withContext(Dispatchers.Default) {
            require(passphrase.isNotEmpty()) { "Passphrase must not be empty." }

            val compressedBytes = gzipCompress(plainBytes)
            val salt = ByteArray(SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            val iv = ByteArray(IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }

            val header = ByteArray(HEADER_LENGTH_BYTES)
            MAGIC_BYTES.copyInto(header, destinationOffset = 0)
            header[VERSION_OFFSET] = FORMAT_VERSION
            salt.copyInto(header, destinationOffset = SALT_OFFSET)
            iv.copyInto(header, destinationOffset = IV_OFFSET)

            val keyBytes = deriveKeyBytes(passphrase, salt)
            try {
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                cipher.init(
                    Cipher.ENCRYPT_MODE,
                    SecretKeySpec(keyBytes, AES_ALGORITHM),
                    GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
                )
                cipher.updateAAD(header)
                val ciphertextWithTag = cipher.doFinal(compressedBytes)

                val output = ByteArray(header.size + ciphertextWithTag.size)
                header.copyInto(output, destinationOffset = 0)
                ciphertextWithTag.copyInto(output, destinationOffset = header.size)
                output
            } finally {
                keyBytes.fill(0)
            }
        }

    override suspend fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray =
        withContext(Dispatchers.Default) {
            require(passphrase.isNotEmpty()) { "Passphrase must not be empty." }
            require(encryptedBytes.size >= MIN_ARCHIVE_LENGTH_BYTES) {
                "Invalid backup archive: payload too short (${encryptedBytes.size} bytes)."
            }

            for (i in MAGIC_BYTES.indices) {
                require(encryptedBytes[i] == MAGIC_BYTES[i]) {
                    "Invalid backup archive: unrecognized magic header."
                }
            }

            val version = encryptedBytes[VERSION_OFFSET]
            require(version == FORMAT_VERSION) {
                "Unsupported backup crypto format version: $version"
            }

            val header = encryptedBytes.copyOfRange(0, HEADER_LENGTH_BYTES)
            val salt = encryptedBytes.copyOfRange(SALT_OFFSET, SALT_OFFSET + SALT_LENGTH_BYTES)
            val iv = encryptedBytes.copyOfRange(IV_OFFSET, IV_OFFSET + IV_LENGTH_BYTES)
            val ciphertextWithTag = encryptedBytes.copyOfRange(HEADER_LENGTH_BYTES, encryptedBytes.size)

            val keyBytes = deriveKeyBytes(passphrase, salt)
            val compressedBytes = try {
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(keyBytes, AES_ALGORITHM),
                    GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
                )
                cipher.updateAAD(header)
                cipher.doFinal(ciphertextWithTag)
            } finally {
                keyBytes.fill(0)
            }

            gzipDecompress(compressedBytes)
        }

    private fun deriveKeyBytes(passphrase: String, salt: ByteArray): ByteArray {
        val passwordChars = passphrase.toCharArray()
        val keySpec = PBEKeySpec(passwordChars, salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            factory.generateSecret(keySpec).encoded
        } finally {
            keySpec.clearPassword()
            passwordChars.fill('\u0000')
        }
    }

    private fun gzipCompress(rawBytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { gzip ->
            gzip.write(rawBytes)
        }
        return output.toByteArray()
    }

    private fun gzipDecompress(compressedBytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(IO_BUFFER_SIZE)
        var totalRead = 0L
        GZIPInputStream(ByteArrayInputStream(compressedBytes)).use { gzip ->
            while (true) {
                val read = gzip.read(buffer)
                if (read == -1) break
                totalRead += read
                require(totalRead <= MAX_DECOMPRESSED_BYTES) {
                    "Backup archive exceeds maximum decompressed size limit."
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toByteArray()
    }

    companion object {
        private val MAGIC_BYTES = byteArrayOf(
            'F'.code.toByte(),
            'S'.code.toByte(),
            'B'.code.toByte(),
            'K'.code.toByte()
        )
        private const val FORMAT_VERSION: Byte = 1
        private const val VERSION_OFFSET = 4
        private const val SALT_OFFSET = 5
        private const val SALT_LENGTH_BYTES = 16
        private const val IV_OFFSET = SALT_OFFSET + SALT_LENGTH_BYTES
        private const val IV_LENGTH_BYTES = 12
        private const val HEADER_LENGTH_BYTES = IV_OFFSET + IV_LENGTH_BYTES
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val GCM_TAG_LENGTH_BYTES = 16
        private const val MIN_ARCHIVE_LENGTH_BYTES = HEADER_LENGTH_BYTES + GCM_TAG_LENGTH_BYTES

        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val PBKDF2_ITERATIONS = 120_000
        private const val KEY_LENGTH_BITS = 256
        private const val AES_ALGORITHM = "AES"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"

        private const val IO_BUFFER_SIZE = 8192
        private const val MAX_DECOMPRESSED_BYTES = 128L * 1024L * 1024L
    }
}
