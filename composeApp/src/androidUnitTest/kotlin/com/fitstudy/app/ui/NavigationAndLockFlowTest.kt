package com.fitstudy.app.ui

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.body.PhotoPose
import com.fitstudy.shared.domain.nutrition.ParsedNutritionPer100
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.domain.security.AppTab
import com.fitstudy.shared.ports.AiVisionPort
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.BiometricPort
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.PrivateFileCategory
import com.fitstudy.shared.ports.RecognizedFoodCandidate
import com.fitstudy.shared.ports.TimerKind
import com.fitstudy.shared.ports.TimerServicePort
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NavigationAndLockFlowTest {

    private class FakeClock(
        private val currentDate: LocalDate = LocalDate(2026, 12, 21),
        private val epochMillis: Long = 1_797_844_374_000L
    ) : AppClock {
        override fun nowEpochMillis(): Long = epochMillis
        override fun today(): LocalDate = currentDate
    }

    private class FakeBiometricPort(
        var available: Boolean = true,
        var nextResult: Boolean = true
    ) : BiometricPort {
        var promptCalls: Int = 0
        override fun isBiometricAvailable(): Boolean = available
        override suspend fun authenticate(promptTitle: String, promptSubtitle: String?): Boolean {
            promptCalls++
            return nextResult
        }
    }

    private class InMemoryFileStorage : FileStoragePort {
        private val files = mutableMapOf<Pair<PrivateFileCategory, String>, ByteArray>()
        override suspend fun saveBytes(
            category: PrivateFileCategory,
            fileName: String,
            bytes: ByteArray
        ): String {
            files[category to fileName] = bytes.copyOf()
            return fileName
        }

        override suspend fun readBytes(category: PrivateFileCategory, relativePath: String): ByteArray? =
            files[category to relativePath]?.copyOf()

        override suspend fun deleteFile(category: PrivateFileCategory, relativePath: String): Boolean =
            files.remove(category to relativePath) != null

        override suspend fun listFiles(category: PrivateFileCategory): List<String> =
            files.keys.filter { it.first == category }.map { it.second }.sorted()
    }

    private object NoOpVisionPort : AiVisionPort {
        override fun isAvailable(): Boolean = false
        override suspend fun recognizeFoods(imageBytes: ByteArray): List<RecognizedFoodCandidate> = emptyList()
        override suspend fun extractRawText(imageBytes: ByteArray): String? = null
    }

    private object NoOpTimerServicePort : TimerServicePort {
        override suspend fun startTimer(
            kind: TimerKind,
            label: String,
            durationSeconds: Int,
            targetEndEpochMillis: Long
        ) = Unit

        override suspend fun pauseTimer(kind: TimerKind) = Unit
        override suspend fun cancelTimer(kind: TimerKind) = Unit
    }

    private object PassThroughCryptoPort : BackupCryptoPort {
        override suspend fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray = plainBytes
        override suspend fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray = encryptedBytes
    }

    private fun createInMemoryDb(): FitStudyDatabase {
        val context = RuntimeEnvironment.getApplication()
        return buildFitStudyDatabase(
            Room.inMemoryDatabaseBuilder(context, FitStudyDatabase::class.java)
                .allowMainThreadQueries()
        )
    }

    private fun sampleUserProfile(birthDate: LocalDate): UserProfile = UserProfile(
        birthDate = birthDate,
        sex = Sex.MALE,
        heightCm = 180.0,
        weightKg = 76.0,
        activityLevel = ActivityLevel.MODERATE,
        goal = GoalType.MAINTAIN,
        weeklyTrainingTarget = 4,
        sleepTargetHours = 8.0
    )

    @Test
    fun appState_blocksUnder16OnboardingAndLocksBodyTabWhenBodyOnlyModeEnabled() = runTest {
        val db = createInMemoryDb()
        try {
            val biometric = FakeBiometricPort(nextResult = true)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = biometric,
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )

            stateHolder.initialize()
            assertTrue(stateHolder.state.value.requiresOnboarding)

            val underage = stateHolder.submitOnboarding(sampleUserProfile(birthDate = LocalDate(2012, 1, 1)))
            assertFalse(underage.accepted)
            assertEquals("Diese App ist ab 16 Jahren freigegeben.", underage.error)
            assertTrue(stateHolder.state.value.requiresOnboarding)
            assertEquals("Diese App ist ab 16 Jahren freigegeben.", stateHolder.state.value.onboardingError)

            val adult = stateHolder.submitOnboarding(sampleUserProfile(birthDate = LocalDate(2005, 1, 1)))
            assertTrue(adult.accepted)
            assertNull(adult.error)
            assertFalse(stateHolder.state.value.requiresOnboarding)
            assertNull(stateHolder.state.value.onboardingError)

            stateHolder.setLockMode(AppLockMode.BODY_ONLY)
            stateHolder.selectTab(AppTab.STUDY)
            assertFalse(stateHolder.state.value.showLockGate)
            assertEquals(AppTab.STUDY, stateHolder.state.value.selectedTab)

            stateHolder.selectTab(AppTab.PROFILE_BODY)
            assertTrue(stateHolder.state.value.showLockGate)
            assertEquals(AppTab.STUDY, stateHolder.state.value.selectedTab)

            val unlocked = stateHolder.attemptBiometricUnlock()
            assertTrue(unlocked)
            assertEquals(1, biometric.promptCalls)
            assertFalse(stateHolder.state.value.showLockGate)
            assertEquals(AppTab.PROFILE_BODY, stateHolder.state.value.selectedTab)
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_loadsSeedDataAndRefreshesDashboardOnStartup() = runTest {
        val db = createInMemoryDb()
        try {
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = FakeBiometricPort(),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )

            stateHolder.initialize()
            val firstStats = assertNotNull(stateHolder.state.value.seedStats)
            assertTrue(firstStats.foodsInserted >= 300, "Expected >=300 foods, got ${firstStats.foodsInserted}")
            assertTrue(firstStats.exercisesInserted >= 40, "Expected >=40 exercises, got ${firstStats.exercisesInserted}")

            // Re-running initialization must stay idempotent
            stateHolder.initialize()
            val secondStats = assertNotNull(stateHolder.state.value.seedStats)
            assertEquals(0, secondStats.foodsInserted)
            assertEquals(0, secondStats.exercisesInserted)

            val initialSummary = assertNotNull(stateHolder.state.value.dashboardSummary)
            assertEquals(LocalDate(2026, 12, 21), initialSummary.date)
            assertEquals(0, initialSummary.waterMl)

            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2002, 5, 10))).accepted)
            stateHolder.addQuickWater(500)
            val refreshedSummary = assertNotNull(stateHolder.state.value.dashboardSummary)
            assertEquals(500, refreshedSummary.waterMl)
            assertNotNull(refreshedSummary.targets)

            // Verify FTS5 index works against real Android resources & BundledSQLiteDriver
            stateHolder.searchFoods("Haferflocken")
            assertTrue(stateHolder.state.value.foodSearchResults.isNotEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_rejectsFullAppLockWithoutDeviceCredentials() = runTest {
        val db = createInMemoryDb()
        try {
            val biometric = FakeBiometricPort(available = false, nextResult = false)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = biometric,
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )

            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)

            stateHolder.setLockMode(AppLockMode.FULL_APP)
            assertEquals(AppLockMode.OFF, stateHolder.state.value.lockMode)
            assertFalse(stateHolder.state.value.showLockGate)
            assertEquals(
                "Bitte richte zuerst eine Geräte-Sperre (PIN, Muster oder Biometrie) in den Android-Einstellungen ein.",
                stateHolder.state.value.errorMessage
            )
            assertEquals("OFF", db.userProfileDao().getProfile()?.lockMode)
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_advancePomodoroPhaseHandlesActiveWorkoutTimerGracefully() = runTest {
        val db = createInMemoryDb()
        try {
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )

            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)

            stateHolder.startTimer(TimerKind.WORKOUT_REST, "Satzpause", 90)
            // Must not throw IllegalArgumentException from PomodoroEngine.nextPhase
            stateHolder.advancePomodoroPhase()
            assertEquals(TimerKind.WORKOUT_REST, stateHolder.state.value.activeTimer?.kind)
            assertEquals(
                "Ein Trainings-Timer ist aktiv. Bitte beende ihn zuerst, um eine Pomodoro-Phase zu starten.",
                stateHolder.state.value.statusMessage
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_onAppBackgroundedClearsInMemoryPhotoBytesWhenLocked() = runTest {
        val db = createInMemoryDb()
        try {
            val clock = FakeClock(currentDate = LocalDate(2026, 12, 21), epochMillis = 1_797_844_374_000L)
            val biometric = FakeBiometricPort(available = true, nextResult = true)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = clock,
                biometricPort = biometric,
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )

            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)

            stateHolder.saveProgressPhoto(PhotoPose.FRONT, byteArrayOf(1, 2, 3, 4))
            stateHolder.saveProgressPhoto(PhotoPose.FRONT, byteArrayOf(5, 6, 7, 8))
            assertNotNull(stateHolder.state.value.latestGhostPhotoBytes)
            assertNotNull(stateHolder.state.value.compareBeforePhotoBytes)
            assertNotNull(stateHolder.state.value.compareAfterPhotoBytes)

            stateHolder.setLockMode(AppLockMode.FULL_APP)
            assertTrue(stateHolder.attemptBiometricUnlock())
            stateHolder.selectTab(AppTab.PROFILE_BODY)
            stateHolder.refreshProfileBody()
            assertNotNull(stateHolder.state.value.latestGhostPhotoBytes)
            assertNotNull(stateHolder.state.value.compareBeforePhotoBytes)
            assertNotNull(stateHolder.state.value.compareAfterPhotoBytes)

            stateHolder.onAppBackgrounded()
            assertTrue(stateHolder.state.value.showLockGate)
            assertFalse(stateHolder.state.value.isSessionUnlocked)
            assertNull(stateHolder.state.value.latestGhostPhotoBytes)
            assertNull(stateHolder.state.value.compareBeforePhotoBytes)
            assertNull(stateHolder.state.value.compareAfterPhotoBytes)
            assertEquals("", stateHolder.state.value.compareBeforeLabel)
            assertEquals("", stateHolder.state.value.compareAfterLabel)

            // Unlock reloads photos automatically
            assertTrue(stateHolder.attemptBiometricUnlock())
            assertNotNull(stateHolder.state.value.latestGhostPhotoBytes)
            assertNotNull(stateHolder.state.value.compareBeforePhotoBytes)
            assertNotNull(stateHolder.state.value.compareAfterPhotoBytes)
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_autoRecoversFromStoredFullAppLockWhenDeviceLockUnavailable() = runTest {
        val db = createInMemoryDb()
        try {
            val biometric = FakeBiometricPort(available = true, nextResult = true)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = biometric,
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )

            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)
            stateHolder.setLockMode(AppLockMode.FULL_APP)
            assertEquals("FULL_APP", db.userProfileDao().getProfile()?.lockMode)

            // Export encrypted backup containing FULL_APP lock mode
            val backupBytes = assertNotNull(stateHolder.exportEncryptedBackup("geheim123"))

            // 1. Cold initialize() after device lock disappears
            biometric.available = false
            val freshHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = biometric,
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )
            freshHolder.initialize()
            assertEquals(AppLockMode.OFF, freshHolder.state.value.lockMode)
            assertFalse(freshHolder.state.value.showLockGate)
            assertEquals("OFF", db.userProfileDao().getProfile()?.lockMode)
            assertEquals(
                FitStudyRootStateHolder.LOCK_DISABLED_WARNING,
                freshHolder.state.value.statusMessage
            )
            assertEquals(0, biometric.promptCalls)

            // 2. onAppBackgrounded() after device lock disappears
            biometric.available = true
            freshHolder.setLockMode(AppLockMode.FULL_APP)
            assertTrue(freshHolder.attemptBiometricUnlock())
            biometric.available = false
            freshHolder.onAppBackgrounded()
            assertEquals(AppLockMode.OFF, freshHolder.state.value.lockMode)
            assertFalse(freshHolder.state.value.showLockGate)
            assertEquals("OFF", db.userProfileDao().getProfile()?.lockMode)
            assertEquals(
                FitStudyRootStateHolder.LOCK_DISABLED_WARNING,
                freshHolder.state.value.statusMessage
            )

            // 3. attemptBiometricUnlock() after device lock disappears
            biometric.available = true
            freshHolder.setLockMode(AppLockMode.FULL_APP)
            assertTrue(freshHolder.state.value.showLockGate)
            val promptCallsBefore = biometric.promptCalls
            biometric.available = false
            assertTrue(freshHolder.attemptBiometricUnlock())
            assertEquals(promptCallsBefore, biometric.promptCalls)
            assertEquals(AppLockMode.OFF, freshHolder.state.value.lockMode)
            assertFalse(freshHolder.state.value.showLockGate)
            assertEquals("OFF", db.userProfileDao().getProfile()?.lockMode)
            assertEquals(
                FitStudyRootStateHolder.LOCK_DISABLED_WARNING,
                freshHolder.state.value.statusMessage
            )

            // 4. Restore backup with FULL_APP when device lock is unavailable
            val restoreResult = freshHolder.restoreEncryptedBackup("geheim123", backupBytes)
            assertTrue(restoreResult is com.fitstudy.shared.domain.backup.RestoreResult.Success)
            assertEquals(AppLockMode.OFF, freshHolder.state.value.lockMode)
            assertFalse(freshHolder.state.value.showLockGate)
            assertEquals("OFF", db.userProfileDao().getProfile()?.lockMode)
            assertTrue(
                freshHolder.state.value.statusMessage.orEmpty()
                    .contains(FitStudyRootStateHolder.LOCK_DISABLED_WARNING)
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_scanImageForNutritionParsesGermanEuLabelMacrosFromRawOcrText() = runTest {
        val db = createInMemoryDb()
        try {
            val euLabelText = """
                Durchschnittliche Nährwerte je 100 g
                Brennwert: 1.548 kJ / 370 kcal
                Fett: 7,0 g
                davon gesättigte Fettsäuren: 1,3 g
                Kohlenhydrate: 58,7 g
                davon Zucker: 0,7 g
                Eiweiß: 13,5 g
                Salz: 0,02 g
            """.trimIndent()
            val fakeVision = object : AiVisionPort {
                override fun isAvailable(): Boolean = true
                override suspend fun recognizeFoods(imageBytes: ByteArray): List<RecognizedFoodCandidate> = emptyList()
                override suspend fun extractRawText(imageBytes: ByteArray): String? = euLabelText
            }
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = fakeVision,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )

            stateHolder.initialize()
            stateHolder.scanImageForNutrition(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))

            assertEquals(
                ParsedNutritionPer100(
                    kcal = 370,
                    proteinGrams = 13.5,
                    carbsGrams = 58.7,
                    fatGrams = 7.0
                ),
                stateHolder.state.value.lastParsedLabel
            )
            assertTrue(stateHolder.state.value.barcodeStatus.orEmpty().contains("370 kcal"))
            assertTrue(stateHolder.state.value.barcodeStatus.orEmpty().contains("13.5"))
            assertTrue(stateHolder.state.value.barcodeStatus.orEmpty().contains("58.7"))
            assertTrue(stateHolder.state.value.barcodeStatus.orEmpty().contains("7.0"))
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_persistsWaterReminderReportsTimerReplaceAndMatchesSleepWindow() = runTest {
        val db = createInMemoryDb()
        try {
            val prefsStore = InMemoryWaterReminderStateStore(enabled = true)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(currentDate = LocalDate(2026, 12, 21)),
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort,
                waterReminderStateStore = prefsStore
            )

            stateHolder.initialize()
            assertTrue(stateHolder.state.value.waterReminderEnabled)
            stateHolder.setWaterReminderEnabled(false)
            assertFalse(prefsStore.isEnabled())
            assertFalse(stateHolder.state.value.waterReminderEnabled)

            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)

            // Replace active timer reports clear German status message
            stateHolder.startTimer(TimerKind.WORKOUT_REST, "Pause 1", 90)
            stateHolder.startTimer(TimerKind.WORKOUT_WARMUP, "Warm-up", 300)
            assertEquals(
                FitStudyRootStateHolder.TIMER_REPLACED_MESSAGE,
                stateHolder.state.value.statusMessage
            )

            // Sleep entries outside [today - 6 days, today] must be ignored in both Heute and Profil & Körper
            stateHolder.logSleep(LocalDate(2026, 12, 10), 240)
            stateHolder.logSleep(LocalDate(2026, 12, 20), 360)
            stateHolder.logSleep(LocalDate(2026, 12, 20), 420) // corrects night sleep to 7.0h (does NOT add to 13h)
            com.fitstudy.shared.domain.body.BodyAndSleepRepository(db).addNap(LocalDate(2026, 12, 20), 60) // explicit powernap -> 480 min (8.0h)
            stateHolder.refreshDashboard()
            stateHolder.refreshProfileBody()
            assertEquals(
                stateHolder.state.value.dashboardSummary?.sleepSummary?.avgHoursLast7Days,
                stateHolder.state.value.sleepDebtSummary?.avgHoursLast7Days
            )
            assertEquals(8.0, stateHolder.state.value.sleepDebtSummary?.avgHoursLast7Days ?: 0.0, 0.01)
        } finally {
            db.close()
        }
    }
}
