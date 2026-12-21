package com.fitstudy.app.ui

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.buildFitStudyDatabase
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
}
