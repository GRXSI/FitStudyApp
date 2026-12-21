package com.fitstudy.app.android

import kotlinx.coroutines.test.runTest
import java.security.GeneralSecurityException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AndroidAesZipBackupCryptoTest {

    @Test
    fun encryptAndDecrypt_roundTripsPayloadWithFsbkHeaderAndCompression() = runTest {
        val crypto = AndroidAesZipBackupCrypto()
        val repeatedJson = buildString {
            append("""{"notes":[""")
            repeat(80) { index ->
                if (index > 0) append(',')
                append("""{"id":$index,"title":"Algorithmen Zusammenfassung","body":"Dijkstra Graphen Klausur"}""")
            }
            append("]}")
        }.encodeToByteArray()

        val encrypted = crypto.encrypt(repeatedJson, "geheim123")
        assertTrue(encrypted.size > 49)
        assertEquals("FSBK", encrypted.copyOfRange(0, 4).decodeToString())
        assertEquals(1.toByte(), encrypted[4])
        assertTrue(
            encrypted.size < repeatedJson.size,
            "Expected compressed encrypted archive (${encrypted.size}) to be smaller than raw payload (${repeatedJson.size})"
        )

        val decrypted = crypto.decrypt(encrypted, "geheim123")
        assertContentEquals(repeatedJson, decrypted)

        // Two encryptions of the same plaintext must produce distinct ciphertext (random salt + IV)
        val encryptedAgain = crypto.encrypt(repeatedJson, "geheim123")
        assertTrue(!encrypted.contentEquals(encryptedAgain))
    }

    @Test
    fun decrypt_wrongPasswordThrowsAuthenticationFailure() = runTest {
        val crypto = AndroidAesZipBackupCrypto()
        val plaintext = """{"waterMl":750,"profile":"Max"}""".encodeToByteArray()
        val encrypted = crypto.encrypt(plaintext, "geheim123")

        assertFailsWith<GeneralSecurityException> {
            crypto.decrypt(encrypted, "falsch")
        }
    }

    @Test
    fun decrypt_singleBitFlipInCiphertextOrHeaderThrowsAuthenticationFailure() = runTest {
        val crypto = AndroidAesZipBackupCrypto()
        val plaintext = """{"waterMl":750,"study":"Graphen"}""".encodeToByteArray()
        val encrypted = crypto.encrypt(plaintext, "geheim123")

        // Flip 1 bit in the ciphertext body (last byte inside ciphertext+tag)
        val tamperedCiphertext = encrypted.copyOf()
        tamperedCiphertext[tamperedCiphertext.lastIndex] =
            (tamperedCiphertext[tamperedCiphertext.lastIndex].toInt() xor 0x01).toByte()
        assertFailsWith<GeneralSecurityException> {
            crypto.decrypt(tamperedCiphertext, "geheim123")
        }

        // Flip 1 bit in the salt/IV header (covered by GCM AAD)
        val tamperedSalt = encrypted.copyOf()
        tamperedSalt[6] = (tamperedSalt[6].toInt() xor 0x01).toByte()
        assertFailsWith<GeneralSecurityException> {
            crypto.decrypt(tamperedSalt, "geheim123")
        }
    }

    @Test
    fun decrypt_invalidHeaderOrTruncatedArchiveThrowsIllegalArgument() = runTest {
        val crypto = AndroidAesZipBackupCrypto()
        assertFailsWith<IllegalArgumentException> {
            crypto.decrypt(byteArrayOf(1, 2, 3), "geheim123")
        }

        val badMagic = ByteArray(64)
        "NOPE".encodeToByteArray().copyInto(badMagic, 0)
        badMagic[4] = 1
        assertFailsWith<IllegalArgumentException> {
            crypto.decrypt(badMagic, "geheim123")
        }
    }
}
