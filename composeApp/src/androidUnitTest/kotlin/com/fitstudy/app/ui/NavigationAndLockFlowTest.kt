package com.fitstudy.app.ui

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.body.BodyAndSleepRepository
import com.fitstudy.shared.domain.body.PhotoPose
import com.fitstudy.shared.domain.dashboard.CoachPriority
import com.fitstudy.shared.domain.dashboard.CoachQuickAction
import com.fitstudy.shared.domain.nutrition.OpenFoodFactsClient
import com.fitstudy.shared.domain.nutrition.ParsedNutritionPer100
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.domain.security.AppTab
import com.fitstudy.shared.domain.training.PoseExercise
import com.fitstudy.shared.domain.training.WorkoutType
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
        private var epochMillis: Long = 1_797_844_374_000L
    ) : AppClock {
        override fun nowEpochMillis(): Long = epochMillis
        override fun today(): LocalDate = currentDate
        fun advanceSeconds(seconds: Long) {
            epochMillis += seconds * 1_000L
        }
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

    @Test
    fun appState_v11_liveWorkoutLifecycleTracksElapsedBurnedEatenAndNetCalories() = runTest {
        val db = createInMemoryDb()
        try {
            val clock = FakeClock(currentDate = LocalDate(2026, 12, 21), epochMillis = 1_797_844_000_000L)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = clock,
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )
            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10)).copy(weightKg = 80.0)).accepted)

            // Log 600 kcal eaten today
            stateHolder.logManualFoodAndMeal("Mensa Pasta", 200, 10.0, 30.0, 4.0, 300.0, "MITTAG")
            assertEquals(600, stateHolder.state.value.dailyMacros.kcal)

            // Start live workout, advance 15m, pause 10m (must NOT accrue), resume, advance 15m -> 30m active
            stateHolder.startLiveWorkout(WorkoutType.STRENGTH, "Push-Day Live")
            assertNotNull(stateHolder.state.value.activeWorkout)
            clock.advanceSeconds(900L)
            stateHolder.pauseLiveWorkout()
            assertEquals(900L, stateHolder.state.value.activeWorkoutElapsedSeconds)

            clock.advanceSeconds(600L)
            stateHolder.refreshActiveWorkoutTick()
            assertEquals(900L, stateHolder.state.value.activeWorkoutElapsedSeconds)

            stateHolder.resumeLiveWorkout()
            stateHolder.applyPoseRepsToDraftSet(PoseExercise.SQUAT, 15)
            assertEquals(1, stateHolder.state.value.draftSets.size)
            assertEquals(15, stateHolder.state.value.draftSets.first().reps)

            clock.advanceSeconds(900L)
            stateHolder.refreshActiveWorkoutTick()
            assertEquals(1800L, stateHolder.state.value.activeWorkoutElapsedSeconds)
            val liveBurn = stateHolder.state.value.activeWorkoutBurnedKcal
            assertTrue(liveBurn > 150, "Expected >150 kcal live burn for 30m strength at 80kg, got $liveBurn")

            stateHolder.finishLiveWorkout(titleOverride = null, distanceKm = null, notes = "Starkes Training")
            assertNull(stateHolder.state.value.activeWorkout)
            assertTrue(stateHolder.state.value.draftSets.isEmpty())
            assertEquals(1, stateHolder.state.value.sessionsToday.size)
            val saved = stateHolder.state.value.sessionsToday.first()
            assertEquals(30, saved.durationMinutes)
            assertEquals(liveBurn, saved.burnedKcal)

            val summary = assertNotNull(stateHolder.state.value.dashboardSummary)
            assertEquals(liveBurn, summary.burnedKcalToday)
            assertEquals(600 - liveBurn, summary.netKcalToday)
            assertEquals(liveBurn, summary.dailyBarsLast7Days.last().burnedKcal)
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_v11_sleepCorrectionOverwritesNightSleepPreservesPowernapAndSupportsDelete() = runTest {
        val db = createInMemoryDb()
        try {
            val today = LocalDate(2026, 12, 21)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(currentDate = today),
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )
            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)

            stateHolder.setNightSleep(today, 420) // 7.0h
            stateHolder.setNightSleep(today, 480) // corrects to 8.0h (must NOT sum to 15h)
            assertEquals(1, stateHolder.state.value.recentSleep.size)
            assertEquals(480, stateHolder.state.value.recentSleep.first().durationMinutes)
            assertEquals(8.0, stateHolder.state.value.sleepDebtSummary?.avgHoursLast7Days ?: 0.0, 0.01)

            // Add explicit powernap -> night + nap = 8.5h
            stateHolder.addPowernap(today, 30)
            assertEquals(2, stateHolder.state.value.recentSleep.size)
            assertEquals(8.5, stateHolder.state.value.sleepDebtSummary?.avgHoursLast7Days ?: 0.0, 0.01)

            // Correct night sleep again -> nap stays intact (450 + 30 = 480 = 8.0h)
            stateHolder.setNightSleep(today, 450)
            assertEquals(2, stateHolder.state.value.recentSleep.size)
            assertEquals(8.0, stateHolder.state.value.sleepDebtSummary?.avgHoursLast7Days ?: 0.0, 0.01)

            // Delete nap -> only 7.5h night sleep remains
            val napEntry = stateHolder.state.value.recentSleep.first { it.entryType == BodyAndSleepRepository.ENTRY_TYPE_NAP }
            stateHolder.deleteSleepEntry(napEntry.id)
            assertEquals(1, stateHolder.state.value.recentSleep.size)
            assertEquals(7.5, stateHolder.state.value.sleepDebtSummary?.avgHoursLast7Days ?: 0.0, 0.01)
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_v11_onlineSearchCachesProductPantryMatchesRecipesAndBuildsShoppingList() = runTest {
        val db = createInMemoryDb()
        try {
            val fakeSearchJson = """
                {
                  "products": [
                    {
                      "code": "5760466900010",
                      "product_name_de": "Skyr Natur",
                      "brands": "Arla",
                      "nutriments": {
                        "energy-kcal_100g": 62,
                        "proteins_100g": 11.0,
                        "carbohydrates_100g": 3.8,
                        "fat_100g": 0.2
                      }
                    }
                  ]
                }
            """.trimIndent()
            val offClient = OpenFoodFactsClient(
                db = db,
                httpFetcher = { null },
                searchFetcher = { _, _ -> fakeSearchJson }
            )
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort,
                openFoodFactsClient = offClient
            )
            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)

            // Online search + cache on log
            stateHolder.searchOnlineFoods("Skyr")
            assertEquals(1, stateHolder.state.value.onlineFoodSearchResults.size)
            val onlineItem = stateHolder.state.value.onlineFoodSearchResults.first()
            assertEquals("Skyr Natur (Arla)", onlineItem.name)

            stateHolder.logOnlineFoodMeal(onlineItem, 250.0, CanonicalUnit.GRAM, "FRÜHSTÜCK")
            assertEquals(155, stateHolder.state.value.dailyMacros.kcal)
            stateHolder.searchFoods("Arla")
            assertTrue(stateHolder.state.value.foodSearchResults.any { it.barcode == "5760466900010" })

            // Pantry matching + 1-tap shopping list + recipe serving log
            stateHolder.refreshNutrition()
            val hafer = assertNotNull(db.foodDao().getByCanonicalId("de.grain.haferflocken"))
            stateHolder.upsertPantryItem(hafer, 500.0, CanonicalUnit.GRAM)
            assertTrue(stateHolder.state.value.pantryItems.isNotEmpty())
            assertTrue(stateHolder.state.value.recipePantryMatches.size >= 12)

            val partialMatch = stateHolder.state.value.recipePantryMatches.first { it.missingIngredients.isNotEmpty() }
            stateHolder.addMissingIngredientsToShoppingList(partialMatch)
            assertTrue(stateHolder.state.value.shoppingItems.isNotEmpty())

            val firstShopItem = stateHolder.state.value.shoppingItems.first()
            stateHolder.toggleShoppingItem(firstShopItem.id)
            assertTrue(stateHolder.state.value.shoppingItems.first { it.id == firstShopItem.id }.checked)
            stateHolder.clearCheckedShoppingItems()
            assertTrue(stateHolder.state.value.shoppingItems.none { it.id == firstShopItem.id })

            val kcalBeforeRecipe = stateHolder.state.value.dailyMacros.kcal
            stateHolder.logRecipeServing(partialMatch, 1.0, "MITTAG")
            assertTrue(stateHolder.state.value.dailyMacros.kcal > kcalBeforeRecipe)
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_v11_smartCoachExecutesQuickActionsAndProfileEditEnforces16Plus() = runTest {
        val db = createInMemoryDb()
        try {
            val today = LocalDate(2026, 12, 21)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(currentDate = today),
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort
            )
            stateHolder.initialize()
            val initialProfile = sampleUserProfile(LocalDate(2004, 5, 10)).copy(weightKg = 70.0, goal = GoalType.MAINTAIN)
            assertTrue(stateHolder.submitOnboarding(initialProfile).accepted)
            val initialKcalTarget = assertNotNull(stateHolder.state.value.dashboardSummary?.targets?.kcal)

            // Upcoming exam in 3 days triggers EXAM_FOCUS coach advice
            stateHolder.createExam("Algorithmen", LocalDate(2026, 12, 24), 20.0)
            val advice = assertNotNull(stateHolder.state.value.dashboardSummary?.coachAdvice)
            assertEquals(CoachPriority.EXAM_FOCUS, advice.priority)
            assertEquals(CoachQuickAction.START_POMODORO, advice.quickAction)

            // 1-tap Coach action switches to STUDY and starts Pomodoro timer
            stateHolder.executeCoachAction(advice.quickAction)
            assertEquals(AppTab.STUDY, stateHolder.state.value.selectedTab)
            assertEquals(TimerKind.STUDY_POMODORO_FOCUS, stateHolder.state.value.activeTimer?.kind)

            // Profile edit rejects underage (<16) and preserves existing profile
            val underageEdit = stateHolder.updateProfile(initialProfile.copy(birthDate = LocalDate(2014, 1, 1)))
            assertFalse(underageEdit.accepted)
            assertEquals(LocalDate(2004, 5, 10), stateHolder.state.value.profile?.birthDate)

            // Valid profile edit immediately recalculates daily targets
            val gainEdit = stateHolder.updateProfile(initialProfile.copy(weightKg = 88.0, goal = GoalType.GAIN))
            assertTrue(gainEdit.accepted)
            val updatedKcalTarget = assertNotNull(stateHolder.state.value.dashboardSummary?.targets?.kcal)
            assertTrue(
                updatedKcalTarget > initialKcalTarget,
                "Expected updated kcal target ($updatedKcalTarget) > initial ($initialKcalTarget)"
            )
        } finally {
            db.close()
        }
    }
}
