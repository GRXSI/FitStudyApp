package com.fitstudy.app.android

import androidx.biometric.BiometricManager
import com.fitstudy.shared.ports.PrivateFileCategory
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AndroidPrivateFileStorageTest {

    private lateinit var tempRoot: File

    @BeforeTest
    fun setUp() {
        tempRoot = Files.createTempDirectory("fitstudy-private-vault-test").toFile()
    }

    @AfterTest
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    @Test
    fun privateFileStorage_isolatesFilesAndCreatesNomediaMarker() = runTest {
        val vaultDir = File(tempRoot, "private_vault")
        val storage = AndroidPrivateFileStorage(vaultDir)

        val nomedia = File(vaultDir, ".nomedia")
        assertFalse(nomedia.exists(), ".nomedia should be created on first write")

        val payload = byteArrayOf(1, 2, 3, 4, 42, -1)
        val savedRelativePath = storage.saveBytes(
            category = PrivateFileCategory.PROGRESS_PHOTOS,
            fileName = "front_20261221.jpg",
            bytes = payload
        )

        assertTrue(nomedia.exists(), ".nomedia marker must exist inside private_vault")
        assertTrue(nomedia.isFile)
        assertEquals("front_20261221.jpg", savedRelativePath)

        val expectedFile = File(File(vaultDir, "progress_photos"), "front_20261221.jpg")
        assertTrue(expectedFile.exists())
        assertTrue(
            expectedFile.canonicalPath.startsWith(vaultDir.canonicalPath + File.separator),
            "Saved file must reside inside private_vault"
        )

        assertEquals(
            listOf("front_20261221.jpg"),
            storage.listFiles(PrivateFileCategory.PROGRESS_PHOTOS)
        )
        assertEquals(
            emptyList(),
            storage.listFiles(PrivateFileCategory.STUDY_ATTACHMENTS)
        )

        val readBack = storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, savedRelativePath)
        assertContentEquals(payload, readBack)

        assertNull(storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, "does_not_exist.jpg"))

        val traversalPaths = listOf(
            "../Pictures/leak.jpg",
            "/sdcard/photo.jpg",
            "sub\\file.jpg",
            "",
            ".hidden",
            ".nomedia"
        )
        for (badPath in traversalPaths) {
            assertFailsWith<IllegalArgumentException>("saveBytes must reject '$badPath'") {
                storage.saveBytes(PrivateFileCategory.PROGRESS_PHOTOS, badPath, payload)
            }
            assertFailsWith<IllegalArgumentException>("readBytes must reject '$badPath'") {
                storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, badPath)
            }
            assertFailsWith<IllegalArgumentException>("deleteFile must reject '$badPath'") {
                storage.deleteFile(PrivateFileCategory.PROGRESS_PHOTOS, badPath)
            }
        }

        assertTrue(storage.deleteFile(PrivateFileCategory.PROGRESS_PHOTOS, savedRelativePath))
        assertFalse(storage.deleteFile(PrivateFileCategory.PROGRESS_PHOTOS, savedRelativePath))
        assertNull(storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, savedRelativePath))
        assertEquals(emptyList(), storage.listFiles(PrivateFileCategory.PROGRESS_PHOTOS))
    }

    @Test
    fun biometricAdapter_handlesMissingActivityAndLegacyApiAuthenticators() = runTest {
        val adapter = AndroidBiometricAdapter(activityProvider = { null })
        assertFalse(adapter.isBiometricAvailable())
        assertFalse(adapter.authenticate(promptTitle = "Entsperren"))
        assertFalse(adapter.authenticate(promptTitle = "   "))

        assertEquals(
            AndroidBiometricAdapter.DEFAULT_PROMPT_TITLE,
            AndroidBiometricAdapter.normalizePromptTitle("")
        )
        assertEquals(
            AndroidBiometricAdapter.DEFAULT_PROMPT_TITLE,
            AndroidBiometricAdapter.normalizePromptTitle("   ")
        )
        assertEquals(
            "Körper-Bereich entsperren",
            AndroidBiometricAdapter.normalizePromptTitle("Körper-Bereich entsperren")
        )

        // API 26-29 must avoid BIOMETRIC_STRONG | DEVICE_CREDENTIAL crash quirk
        for (sdkInt in listOf(26, 28, 29)) {
            assertEquals(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                AndroidBiometricAdapter.allowedAuthenticatorsForSdk(sdkInt),
                "Expected BIOMETRIC_WEAK | DEVICE_CREDENTIAL for API $sdkInt"
            )
        }

        // API 30+ uses BIOMETRIC_STRONG | DEVICE_CREDENTIAL
        val api30Auth = AndroidBiometricAdapter.allowedAuthenticatorsForSdk(30)
        assertEquals(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            api30Auth
        )
    }

    @Test
    fun privateFileStorage_atomicOverwriteReplacesContentWithoutTempLeftovers() = runTest {
        val vaultDir = File(tempRoot, "private_vault")
        val storage = AndroidPrivateFileStorage(vaultDir)

        storage.saveBytes(
            category = PrivateFileCategory.PROGRESS_PHOTOS,
            fileName = "front_20261221.jpg",
            bytes = byteArrayOf(1, 2, 3)
        )
        storage.saveBytes(
            category = PrivateFileCategory.PROGRESS_PHOTOS,
            fileName = "front_20261221.jpg",
            bytes = byteArrayOf(10, 20, 30, 40)
        )

        assertContentEquals(
            byteArrayOf(10, 20, 30, 40),
            storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, "front_20261221.jpg")
        )
        val rawFiles = File(vaultDir, "progress_photos").listFiles()?.map { it.name }.orEmpty()
        assertEquals(listOf("front_20261221.jpg"), rawFiles)
    }
}
