package com.fitstudy.shared.domain.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppLockAndStorageTest {

    @Test
    fun requiresAuth_respectsOffBodyOnlyAndFullAppModes() {
        assertFalse(
            AppLockController.requiresAuth(
                mode = AppLockMode.OFF,
                targetTab = AppTab.PROFILE_BODY,
                isSessionUnlocked = false
            )
        )
        assertFalse(
            AppLockController.requiresAuth(
                mode = AppLockMode.BODY_ONLY,
                targetTab = AppTab.TRAINING,
                isSessionUnlocked = false
            )
        )
        assertFalse(
            AppLockController.requiresAuth(
                mode = AppLockMode.BODY_ONLY,
                targetTab = AppTab.ANALYTICS,
                isSessionUnlocked = false
            )
        )
        assertTrue(
            AppLockController.requiresBodyAnalysisAuth(
                mode = AppLockMode.BODY_ONLY,
                isSessionUnlocked = false
            )
        )
        assertFalse(
            AppLockController.requiresBodyAnalysisAuth(
                mode = AppLockMode.BODY_ONLY,
                isSessionUnlocked = true
            )
        )
        assertTrue(
            AppLockController.requiresAuth(
                mode = AppLockMode.BODY_ONLY,
                targetTab = AppTab.PROFILE_BODY,
                isSessionUnlocked = false
            )
        )
        assertFalse(
            AppLockController.requiresAuth(
                mode = AppLockMode.BODY_ONLY,
                targetTab = AppTab.PROFILE_BODY,
                isSessionUnlocked = true
            )
        )
        assertTrue(
            AppLockController.requiresAuth(
                mode = AppLockMode.FULL_APP,
                targetTab = AppTab.TODAY,
                isSessionUnlocked = false
            )
        )
        assertFalse(
            AppLockController.requiresAuth(
                mode = AppLockMode.FULL_APP,
                targetTab = AppTab.TODAY,
                isSessionUnlocked = true
            )
        )
    }

    @Test
    fun sanitizeFileName_rejectsTraversalAndAbsolutePaths() {
        val rejectedInputs = listOf(
            "../Pictures/leak.jpg",
            "/sdcard/photo.jpg",
            "sub\\file.jpg",
            "",
            "   ",
            ".hidden",
            ".nomedia",
            "..",
            ".",
            "photo..jpg",
            "bad\u0000name.jpg",
            "bad name.jpg"
        )
        for (input in rejectedInputs) {
            assertFailsWith<IllegalArgumentException>("Expected rejection for '$input'") {
                AppLockController.sanitizeFileName(input)
            }
        }

        assertEquals(
            "front_20261221.jpg",
            AppLockController.sanitizeFileName("front_20261221.jpg")
        )
        assertEquals(
            "check-in_01.png",
            AppLockController.sanitizeFileName("check-in_01.png")
        )
    }
}
