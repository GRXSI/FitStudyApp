package com.fitstudy.shared.domain.security

enum class AppLockMode {
    OFF,
    BODY_ONLY,
    FULL_APP
}

enum class AppTab {
    TODAY,
    NUTRITION,
    TRAINING,
    ANALYTICS,
    STUDY,
    PROFILE_BODY
}

object AppLockController {

    private const val MAX_FILE_NAME_LENGTH = 255
    private val SAFE_FILENAME_REGEX = Regex("^[A-Za-z0-9._-]+$")

    fun requiresAuth(
        mode: AppLockMode,
        targetTab: AppTab,
        isSessionUnlocked: Boolean
    ): Boolean {
        if (isSessionUnlocked) return false
        return when (mode) {
            AppLockMode.OFF -> false
            AppLockMode.BODY_ONLY -> targetTab == AppTab.PROFILE_BODY
            AppLockMode.FULL_APP -> true
        }
    }

    fun requiresBodyAnalysisAuth(
        mode: AppLockMode,
        isSessionUnlocked: Boolean
    ): Boolean {
        if (isSessionUnlocked) return false
        return mode == AppLockMode.BODY_ONLY || mode == AppLockMode.FULL_APP
    }

    fun sanitizeFileName(rawName: String): String {
        require(rawName.isNotBlank()) { "File name must not be blank." }
        require(rawName.length <= MAX_FILE_NAME_LENGTH) {
            "File name exceeds maximum length of $MAX_FILE_NAME_LENGTH."
        }
        require('\u0000' !in rawName) { "File name must not contain null bytes." }
        require('/' !in rawName && '\\' !in rawName) {
            "File name must not contain path separators."
        }
        require(!rawName.startsWith('.')) { "File name must not start with a dot." }
        require(!rawName.contains("..")) { "File name must not contain '..'." }
        require(SAFE_FILENAME_REGEX.matches(rawName)) {
            "File name contains unsupported characters; allowed: [A-Za-z0-9._-]."
        }
        return rawName
    }
}
