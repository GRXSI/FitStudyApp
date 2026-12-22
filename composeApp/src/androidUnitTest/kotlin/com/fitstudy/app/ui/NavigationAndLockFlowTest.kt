package com.fitstudy.app.ui

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.analytics.AdaptiveTdeeEvaluation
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
import com.fitstudy.shared.ports.AiBodyAnalysisResult
import com.fitstudy.shared.ports.AiCoachContext
import com.fitstudy.shared.ports.AiCoachTurn
import com.fitstudy.shared.ports.AiErrorKind
import com.fitstudy.shared.ports.AiMealAnalysisResult
import com.fitstudy.shared.ports.AiMealComponent
import com.fitstudy.shared.ports.AiProviderKind
import com.fitstudy.shared.ports.AiResult
import com.fitstudy.shared.ports.AiVisionPort
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.BiometricPort
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.FitnessAiPort
import com.fitstudy.shared.ports.GeneratedMealPlan
import com.fitstudy.shared.ports.InMemoryAiConfigStore
import com.fitstudy.shared.ports.MealPlanRequest
import com.fitstudy.shared.ports.PrivateFileCategory
import com.fitstudy.shared.ports.RecognizedFoodCandidate
import com.fitstudy.shared.ports.TimerKind
import com.fitstudy.shared.ports.TimerServicePort
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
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
            stateHolder.selectTab(AppTab.ANALYTICS)
            assertFalse(stateHolder.state.value.showLockGate)
            assertEquals(AppTab.ANALYTICS, stateHolder.state.value.selectedTab)

            stateHolder.selectTab(AppTab.PROFILE_BODY)
            assertTrue(stateHolder.state.value.showLockGate)
            assertEquals(AppTab.ANALYTICS, stateHolder.state.value.selectedTab)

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
    fun appState_v2_bodyOnlyLockGatesBodyAnalysisUntilBiometricUnlock() = runTest {
        val db = createInMemoryDb()
        try {
            val fakeAi = object : FitnessAiPort {
                override suspend fun testConnection(): AiResult<String> = AiResult.Success("OK")
                override suspend fun analyzeFoodPhoto(jpegBytes: ByteArray, hintText: String?, userGoalDe: String) =
                    AiResult.Error(AiErrorKind.MISSING_KEY, "no key")
                override suspend fun analyzeFoodText(description: String, userGoalDe: String) =
                    AiResult.Error(AiErrorKind.MISSING_KEY, "no key")
                override suspend fun generateMealPlan(request: MealPlanRequest) =
                    AiResult.Error(AiErrorKind.MISSING_KEY, "no key")
                override suspend fun analyzeBodyPhoto(jpegBytes: ByteArray, userGoalDe: String, sexDe: String) =
                    AiResult.Success(
                        AiBodyAnalysisResult(
                            postureNotesDe = "Aufrechte Schulterhaltung.",
                            muscleBalanceNotesDe = "Ausgewogene Oberkörper-Symmetrie.",
                            focusRecommendationsDe = listOf("Oberen Rücken weiter stärken")
                        )
                    )
                override suspend fun sendCoachMessage(userMessage: String, context: AiCoachContext, history: List<AiCoachTurn>) =
                    AiResult.Success("Bleib dran!")
            }
            val biometric = FakeBiometricPort(available = true, nextResult = true)
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = biometric,
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort,
                fitnessAiPort = fakeAi
            )
            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)

            stateHolder.setLockMode(AppLockMode.BODY_ONLY)
            stateHolder.selectTab(AppTab.ANALYTICS)
            assertFalse(stateHolder.state.value.showLockGate)

            // Attempt body photo analysis while locked without prompt -> blocked without invoking AI
            stateHolder.analyzeBodyPhoto(byteArrayOf(1, 2, 3), allowPromptUnlock = false)
            assertTrue(stateHolder.state.value.bodyAnalyses.isEmpty())
            assertNotNull(stateHolder.state.value.errorMessage)

            // Returning from external camera/gallery (which backgrounded the activity) prompts unlock & succeeds
            stateHolder.analyzeBodyPhoto(byteArrayOf(1, 2, 3), allowPromptUnlock = true)
            assertEquals(1, biometric.promptCalls)
            assertEquals(1, stateHolder.state.value.bodyAnalyses.size)
            assertTrue(stateHolder.state.value.bodyAnalyses.first().postureNotes.contains("Schulterhaltung"))

            // Backgrounding clears in-memory bodyAnalyses when BODY_ONLY lock is active
            stateHolder.onAppBackgrounded()
            assertTrue(stateHolder.state.value.bodyAnalyses.isEmpty())
            assertFalse(stateHolder.state.value.isSessionUnlocked)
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
    fun appState_v2_smartCoachExecutesFitnessActionsAndProfileEditEnforces16Plus() = runTest {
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

            // High soreness/stress triggers RECOVERY coach advice
            stateHolder.saveRecoveryCheck(soreness = 5, stress = 4, energy = 2, notes = "Beine schwer")
            stateHolder.refreshDashboard()
            val advice = assertNotNull(stateHolder.state.value.dashboardSummary?.coachAdvice)
            assertEquals(CoachPriority.RECOVERY, advice.priority)
            assertEquals(CoachQuickAction.START_LIGHT_WORKOUT, advice.quickAction)

            // 1-tap Coach action switches to TRAINING and starts Mobility live session
            stateHolder.executeCoachAction(advice.quickAction)
            assertEquals(AppTab.TRAINING, stateHolder.state.value.selectedTab)
            assertEquals(WorkoutType.MOBILITY, stateHolder.state.value.activeWorkout?.workoutType)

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

    @Test
    fun appState_v2_worldCuisineSearchAndAiFoodAnalysisWithPortionScalingAnd429() = runTest {
        val db = createInMemoryDb()
        try {
            var shouldReturn429 = false
            val fakeAi = object : FitnessAiPort {
                override suspend fun testConnection(): AiResult<String> = AiResult.Success("Verbunden")
                override suspend fun analyzeFoodPhoto(jpegBytes: ByteArray, hintText: String?, userGoalDe: String) =
                    if (shouldReturn429) {
                        AiResult.Error(AiErrorKind.RATE_LIMITED_429, "Rate-Limit (429) erreicht – bitte kurz warten.")
                    } else {
                        AiResult.Success(
                            AiMealAnalysisResult(
                                dishName = "Syrische Makloubeh mit Hähnchen",
                                cuisineTag = "Syrisch & Levantinisch",
                                components = listOf(
                                    AiMealComponent("Reis & Aubergine", 220.0, 320, 8.0, 52.0, 8.0),
                                    AiMealComponent("Hähnchenbrust", 150.0, 240, 42.0, 0.0, 6.0)
                                ),
                                totalKcal = 560,
                                proteinG = 50.0,
                                carbsG = 52.0,
                                fatG = 14.0,
                                fiberG = 6.0,
                                qualityScore = 88,
                                verdictDe = "Sehr proteinreich und ausgewogen.",
                                tipsDe = listOf("Mit Joghurt-Salat ergänzen.")
                            )
                        )
                    }
                override suspend fun analyzeFoodText(description: String, userGoalDe: String) =
                    analyzeFoodPhoto(byteArrayOf(), description, userGoalDe)
                override suspend fun generateMealPlan(request: MealPlanRequest) =
                    AiResult.Error(AiErrorKind.MISSING_KEY, "Offline-Test")
                override suspend fun analyzeBodyPhoto(jpegBytes: ByteArray, userGoalDe: String, sexDe: String) =
                    AiResult.Error(AiErrorKind.MISSING_KEY, "unused")
                override suspend fun sendCoachMessage(userMessage: String, context: AiCoachContext, history: List<AiCoachTurn>) =
                    AiResult.Success("Probiere Shish Taouk mit Fattoush!")
            }

            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(),
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort,
                fitnessAiPort = fakeAi
            )
            stateHolder.initialize()
            assertTrue(stateHolder.submitOnboarding(sampleUserProfile(LocalDate(2004, 5, 10))).accepted)

            // 1. Offline World-Cuisine FTS5 matches German AND Arabic script
            stateHolder.searchFoods("Makloubeh")
            assertTrue(stateHolder.state.value.foodSearchResults.any { it.name.contains("Makloubeh", ignoreCase = true) })
            stateHolder.searchFoods("مقلوبة")
            assertTrue(stateHolder.state.value.foodSearchResults.any { it.name.contains("Makloubeh", ignoreCase = true) })
            stateHolder.searchFoods("Käsespätzle")
            assertTrue(stateHolder.state.value.foodSearchResults.any { it.name.contains("Käsespätzle", ignoreCase = true) })

            // 2. AI Food Photo Analysis + 1.5x portion scaling + 1-tap logging
            stateHolder.analyzeFoodPhoto(byteArrayOf(0xFF.toByte(), 0xD8.toByte()), "Makloubeh")
            val analyzed = assertNotNull(stateHolder.state.value.lastAiMealAnalysis)
            assertEquals(560, analyzed.totalKcal)
            assertEquals(88, analyzed.qualityScore)

            stateHolder.logAiMealAnalysis(analyzed, portionMultiplier = 1.5, mealSlot = "MITTAG")
            assertEquals(840, stateHolder.state.value.dailyMacros.kcal)
            assertEquals(75.0, stateHolder.state.value.dailyMacros.proteinGrams, 0.1)
            assertEquals(1, stateHolder.state.value.aiMealHistory.size)

            // 3. HTTP 429 error surfaces cleanly without crashing
            shouldReturn429 = true
            stateHolder.analyzeFoodText("1 Teller Kibbeh")
            assertTrue(stateHolder.state.value.errorMessage.orEmpty().contains("429"))
        } finally {
            db.close()
        }
    }

    @Test
    fun appState_v2_mealPlanOfflineFallbackVerifiedProgramSwapAdaptiveTdeeAndExportPrivacy() = runTest {
        val db = createInMemoryDb()
        try {
            val today = LocalDate(2026, 12, 21)
            val secretApiKey = "AIzaSy-SUPER-SECRET-TEST-KEY-999"
            val aiConfigStore = InMemoryAiConfigStore(
                initialProvider = AiProviderKind.GEMINI,
                initialKeys = mapOf(AiProviderKind.GEMINI to secretApiKey)
            )
            val fakeAi = object : FitnessAiPort {
                override suspend fun testConnection(): AiResult<String> = AiResult.Success("OK")
                override suspend fun analyzeFoodPhoto(jpegBytes: ByteArray, hintText: String?, userGoalDe: String) =
                    AiResult.Error(AiErrorKind.NETWORK, "Offline")
                override suspend fun analyzeFoodText(description: String, userGoalDe: String) =
                    AiResult.Error(AiErrorKind.NETWORK, "Offline")
                override suspend fun generateMealPlan(request: MealPlanRequest): AiResult<GeneratedMealPlan> =
                    AiResult.Error(AiErrorKind.NETWORK, "Offline – Fallback genutzt")
                override suspend fun analyzeBodyPhoto(jpegBytes: ByteArray, userGoalDe: String, sexDe: String) =
                    AiResult.Success(AiBodyAnalysisResult("Stabile Haltung", "Gute Balance", listOf("Mehr Rudern")))
                override suspend fun sendCoachMessage(userMessage: String, context: AiCoachContext, history: List<AiCoachTurn>) =
                    AiResult.Success("Sensible Coach-Antwort: Iss genug Eiweiß.")
            }
            val stateHolder = FitStudyRootStateHolder(
                db = db,
                clock = FakeClock(currentDate = today),
                biometricPort = FakeBiometricPort(available = true),
                fileStoragePort = InMemoryFileStorage(),
                aiVisionPort = NoOpVisionPort,
                timerServicePort = NoOpTimerServicePort,
                backupCryptoPort = PassThroughCryptoPort,
                aiConfigStore = aiConfigStore,
                fitnessAiPort = fakeAi
            )
            stateHolder.initialize()
            val profile = sampleUserProfile(LocalDate(2004, 5, 10)).copy(weightKg = 78.0, goal = GoalType.MAINTAIN)
            assertTrue(stateHolder.submitOnboarding(profile).accepted)

            // 1. Meal Plan offline fallback + 1-tap log + 1-tap shopping list
            stateHolder.generateMealPlan(
                MealPlanRequest(
                    targetKcal = 2400,
                    targetProteinG = 160,
                    targetCarbsG = 260,
                    targetFatG = 75,
                    daysCount = 3,
                    mealsPerDay = 3,
                    cuisines = listOf("Syrisch & Levantinisch", "Deutsch & DACH"),
                    diets = listOf("Halal")
                )
            )
            val plan = assertNotNull(stateHolder.state.value.latestMealPlan)
            assertEquals(9, plan.items.size)
            assertFalse(plan.plan.generatedByAi)

            val firstItem = plan.items.first()
            stateHolder.logMealPlanItemToday(firstItem.id)
            assertTrue(stateHolder.state.value.dailyMacros.kcal >= firstItem.kcal)
            stateHolder.addMealPlanToShoppingList(plan.plan.id, dayIndex = 1)
            assertTrue(stateHolder.state.value.shoppingItems.isNotEmpty())

            // 2. Verified Workout Program activate (preserves weeklyTrainingTarget) + start day + ephemeral swap + auto-advance
            stateHolder.refreshTraining()
            assertTrue(stateHolder.state.value.workoutPrograms.size >= 6)
            val firstProgram = stateHolder.state.value.workoutPrograms.first()
            val secondProgram = stateHolder.state.value.workoutPrograms[1]
            val originalWeeklyTarget = stateHolder.state.value.profile!!.weeklyTrainingTarget
            stateHolder.activateWorkoutProgram(firstProgram.id)
            assertEquals(
                originalWeeklyTarget,
                stateHolder.state.value.profile?.weeklyTrainingTarget,
                "Activating a program must keep weeklyTrainingTarget independent by default"
            )
            val activeDetail = assertNotNull(stateHolder.state.value.activeProgramDetail)

            // Starting a day from a NON-active browsed program must NOT advance the active program's day index
            stateHolder.selectWorkoutProgram(secondProgram.id)
            val browsedDay = assertNotNull(stateHolder.state.value.selectedProgramDetail?.days?.firstOrNull())
            stateHolder.startProgramDayAsLiveSession(browsedDay)
            assertTrue(stateHolder.state.value.activeWorkout!!.title.contains(secondProgram.name))
            stateHolder.finishLiveWorkout()
            assertEquals(0, stateHolder.state.value.profile?.activeProgramNextDayIndex)

            val day0 = activeDetail.days.first()
            val originalCanonical0 = day0.exercises.first().spec.exerciseCanonicalId

            stateHolder.startProgramDayAsLiveSession(day0)
            assertTrue(stateHolder.state.value.activeWorkout!!.title.contains(firstProgram.name))
            val firstQueueEx = assertNotNull(stateHolder.state.value.liveSessionQueue.first().exercise)
            val swapOptions = stateHolder.findSwapCandidates(firstQueueEx.id)
            assertTrue(swapOptions.isNotEmpty(), "Expected swap candidates for ${firstQueueEx.name}")
            stateHolder.swapLiveQueueExercise(0, swapOptions.first())
            assertEquals(swapOptions.first().id, stateHolder.state.value.liveSessionQueue.first().exercise?.id)

            // Template in DB must remain untouched
            val templateAfterSwap = db.workoutProgramDao().exercisesForProgram(firstProgram.id)
                .filter { it.dayIndex == day0.dayIndex }
                .minBy { it.exerciseOrder }
            assertEquals(originalCanonical0, templateAfterSwap.exerciseCanonicalId)

            stateHolder.finishLiveWorkout()
            assertEquals(1 % activeDetail.days.size, stateHolder.state.value.profile?.activeProgramNextDayIndex)

            // 3. Adaptive TDEE + accept + auto-reset on profile edit
            val repo = BodyAndSleepRepository(db)
            val weights = listOf(14 to 78.0, 10 to 78.2, 5 to 78.5, 0 to 78.8)
            for ((daysAgo, w) in weights) {
                repo.logMeasurement(today.minus(DatePeriod(days = daysAgo)), weightKg = w)
            }
            for (daysAgo in 10 downTo 1) {
                val d = today.minus(DatePeriod(days = daysAgo))
                db.mealLogDao().insert(
                    com.fitstudy.shared.db.MealLogEntity(
                        dateIso = d.toString(),
                        mealSlot = "MITTAG",
                        displayName = "Tages-Test",
                        amount = 1.0,
                        unit = CanonicalUnit.PIECE.name,
                        gramsResolved = 500.0,
                        kcal = 2800,
                        proteinG = 160.0,
                        carbsG = 300.0,
                        fatG = 90.0,
                        loggedAtEpochMillis = 1_797_844_000_000L
                    )
                )
            }
            stateHolder.refreshAnalytics()
            val checkIn = assertNotNull(stateHolder.state.value.weeklyCheckIn)
            assertTrue(checkIn.adaptiveTdee is AdaptiveTdeeEvaluation.Ready)
            stateHolder.acceptAdaptiveTdeeTarget()
            assertNotNull(stateHolder.state.value.profile?.adaptiveKcalOverride)
            assertTrue(stateHolder.state.value.dashboardSummary?.isAdaptiveTargetActive == true)

            // Changing goal in profile editor resets adaptiveKcalOverride
            val edited = stateHolder.updateProfile(stateHolder.state.value.profile!!.copy(goal = GoalType.GAIN))
            assertTrue(edited.accepted)
            assertNull(stateHolder.state.value.profile?.adaptiveKcalOverride)

            // 4. Coach Chat, ChatGPT share prompt, Body Analysis & Export Privacy (no API key, no body/coach tables)
            stateHolder.analyzeBodyPhoto(byteArrayOf(1, 2, 3))
            stateHolder.sendCoachChatMessage("Was soll ich heute essen?")
            assertEquals(2, stateHolder.state.value.coachMessages.size)
            val chatGptPrompt = stateHolder.buildChatGptShareText()
            assertTrue(chatGptPrompt.contains("Kalorien heute"))
            assertFalse(chatGptPrompt.contains(secretApiKey))

            val exportedJson = stateHolder.exportAllJson()
            assertFalse(exportedJson.contains(secretApiKey), "API key must NEVER appear in JSON export")
            assertFalse(exportedJson.contains("Stabile Haltung"), "Body analysis must NEVER appear in JSON export")
            assertFalse(exportedJson.contains("Sensible Coach-Antwort"), "Coach chat must NEVER appear in JSON export")

            // 5. FitStudy Cloud Google OAuth callback stores session securely and sign-out returns to guest mode
            stateHolder.saveCloudBackendUrl("https://fitstudy-ai-proxy.example.workers.dev")
            assertTrue(stateHolder.buildGoogleSignInLaunchUrl("csrf123").startsWith("https://fitstudy-ai-proxy.example.workers.dev/v1/auth/google/start?client_state=csrf123"))
            stateHolder.handleGoogleAuthCallback("signed.google.session", "ammar@example.com", "Ammar", "GOOGLE")
            assertEquals(AiProviderKind.FITSTUDY_CLOUD, stateHolder.state.value.aiProvider)
            assertEquals("ammar@example.com", stateHolder.state.value.cloudSignedInEmail)
            assertFalse(stateHolder.exportAllJson().contains("signed.google.session"), "Cloud session token must NEVER appear in export")
            stateHolder.signOutCloudAccount()
            assertNull(stateHolder.state.value.cloudSignedInEmail)
        } finally {
            db.close()
        }
    }
}
