package com.fitstudy.shared.domain.training

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.SeedDataLoader
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.ports.TimerKind
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrainingAndTimerTest {

    private class FakeAppClock(
        var nowMillis: Long = 1_700_000_000_000L,
        var currentDate: LocalDate = LocalDate(2026, 12, 21)
    ) : AppClock {
        override fun nowEpochMillis(): Long = nowMillis
        override fun today(): LocalDate = currentDate
    }

    @Test
    fun progressionEngine_calculatesVolumeEpley1RmPrAnd3SessionPlateau() {
        val baseSession = ExerciseSessionRecord(
            sets = listOf(
                SetEntry(reps = 8, weightKg = 60.0),
                SetEntry(reps = 8, weightKg = 60.0)
            )
        )

        val firstFeedback = ProgressionEngine.evaluateSession(
            history = emptyList(),
            current = baseSession
        )
        assertEquals(960.0, firstFeedback.totalVolumeKg, 1e-6)
        assertEquals(76.0, firstFeedback.bestEstimated1RmKg, 0.1)
        assertTrue(firstFeedback.newPrTypes.isEmpty())
        assertFalse(firstFeedback.isPlateauDetected)
        assertNull(firstFeedback.plateauHint)

        val thirdFeedback = ProgressionEngine.evaluateSession(
            history = listOf(baseSession, baseSession),
            current = baseSession
        )
        assertEquals(960.0, thirdFeedback.totalVolumeKg, 1e-6)
        assertEquals(76.0, thirdFeedback.bestEstimated1RmKg, 0.1)
        assertTrue(thirdFeedback.newPrTypes.isEmpty())
        assertTrue(thirdFeedback.isPlateauDetected)
        assertNotNull(thirdFeedback.plateauHint)
        assertTrue(thirdFeedback.plateauHint!!.isNotBlank())

        val fourthSession = ExerciseSessionRecord(
            sets = listOf(
                SetEntry(reps = 8, weightKg = 65.0)
            )
        )
        val fourthFeedback = ProgressionEngine.evaluateSession(
            history = listOf(baseSession, baseSession, baseSession),
            current = fourthSession
        )
        assertEquals(520.0, fourthFeedback.totalVolumeKg, 1e-6)
        assertTrue(PrType.MAX_WEIGHT in fourthFeedback.newPrTypes)
        assertTrue(PrType.BEST_ESTIMATED_1RM in fourthFeedback.newPrTypes)
        assertFalse(PrType.MAX_VOLUME in fourthFeedback.newPrTypes)
        assertFalse(fourthFeedback.isPlateauDetected)
        assertNull(fourthFeedback.plateauHint)

        val oneRepSession = ExerciseSessionRecord(sets = listOf(SetEntry(reps = 1, weightKg = 100.0)))
        val oneRepFeedback = ProgressionEngine.evaluateSession(emptyList(), oneRepSession)
        assertEquals(100.0, oneRepFeedback.bestEstimated1RmKg, 1e-6)
    }

    @Test
    fun timerEngine_computesRemainingDeterministicallyFromEndEpochMillis() = runTest {
        val startMillis = 1_700_000_000_000L
        val started = TimerEngine.start(
            kind = TimerKind.WORKOUT_REST,
            durationSeconds = 90,
            nowEpochMillis = startMillis,
            label = "Satzpause Kniebeuge"
        )
        assertEquals(1_700_000_090_000L, started.endEpochMillis)
        assertNull(started.pausedRemainingSeconds)

        assertEquals(45, TimerEngine.remainingSeconds(started, startMillis + 45_000L))
        assertEquals(0, TimerEngine.remainingSeconds(started, startMillis + 120_000L))

        val pausedAt30 = TimerEngine.pause(started, startMillis + 30_000L)
        assertEquals(60, pausedAt30.pausedRemainingSeconds)
        // Even across midnight / hours later, paused remaining stays 60
        assertEquals(60, TimerEngine.remainingSeconds(pausedAt30, startMillis + 86_400_000L))

        val resumedAfterMidnight = TimerEngine.resume(pausedAt30, startMillis + 86_400_000L)
        assertNull(resumedAfterMidnight.pausedRemainingSeconds)
        assertEquals(45, TimerEngine.remainingSeconds(resumedAfterMidnight, startMillis + 86_415_000L))

        assertFailsWith<IllegalArgumentException> {
            TimerEngine.start(TimerKind.STUDY_POMODORO_FOCUS, durationSeconds = 0, nowEpochMillis = startMillis)
        }

        // Verify persistence survives DB close & reopen (process kill / reload simulation)
        val tempDbFile = Files.createTempFile("fitstudy_timer_reload", ".db").toFile()
        try {
            val clock1 = FakeAppClock(nowMillis = startMillis + 10_000L)
            val db1 = buildFitStudyDatabase(Room.databaseBuilder<FitStudyDatabase>(tempDbFile.absolutePath))
            try {
                val repo1 = WorkoutRepository(db1, clock1)
                repo1.saveActiveTimer(started)
            } finally {
                db1.close()
            }

            val clock2 = FakeAppClock(nowMillis = startMillis + 45_000L)
            val db2 = buildFitStudyDatabase(Room.databaseBuilder<FitStudyDatabase>(tempDbFile.absolutePath))
            try {
                val repo2 = WorkoutRepository(db2, clock2)
                val reloaded = repo2.loadActiveTimer()
                assertNotNull(reloaded)
                assertEquals(TimerKind.WORKOUT_REST, reloaded.kind)
                assertEquals(started.endEpochMillis, reloaded.endEpochMillis)
                assertEquals("Satzpause Kniebeuge", reloaded.label)
                assertEquals(45, TimerEngine.remainingSeconds(reloaded, clock2.nowEpochMillis()))

                repo2.clearActiveTimer()
                assertNull(repo2.loadActiveTimer())
            } finally {
                db2.close()
            }
        } finally {
            tempDbFile.delete()
        }
    }

    @Test
    fun recoveryAdvisor_recommendsDeloadOnHighStressAndSoreness() {
        val restHint = RecoveryAdvisor.evaluate(
            soreness = 5,
            stress = 5,
            energy = 1,
            sleepDebtHours = 2.0
        )
        assertEquals(RecoveryLevel.REST_OR_LIGHT, restHint.level)
        assertTrue(restHint.message.isNotBlank())

        val readyHint = RecoveryAdvisor.evaluate(
            soreness = 1,
            stress = 1,
            energy = 5,
            sleepDebtHours = 0.0
        )
        assertEquals(RecoveryLevel.READY, readyHint.level)
        assertTrue(readyHint.message.isNotBlank())

        val moderateHint = RecoveryAdvisor.evaluate(
            soreness = 3,
            stress = 3,
            energy = 3,
            sleepDebtHours = 0.5
        )
        assertEquals(RecoveryLevel.MODERATE, moderateHint.level)

        assertFailsWith<IllegalArgumentException> {
            RecoveryAdvisor.evaluate(soreness = 0, stress = 3, energy = 3)
        }
        assertFailsWith<IllegalArgumentException> {
            RecoveryAdvisor.evaluate(soreness = 3, stress = 6, energy = 3)
        }
        assertFailsWith<IllegalArgumentException> {
            RecoveryAdvisor.evaluate(soreness = 3, stress = 3, energy = 0)
        }
    }

    @Test
    fun workoutRepository_logsStrengthAndManualEnduranceAndTogglesFavorites() = runTest {
        val clock = FakeAppClock(
            nowMillis = 1_700_000_000_000L,
            currentDate = LocalDate(2026, 12, 21)
        )
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            SeedDataLoader.seedIfEmpty(db)
            val repository = WorkoutRepository(db, clock)

            val squat = assertNotNull(db.exerciseDao().getByCanonicalId("de.ex.str.kniebeuge_lh"))
            val run = assertNotNull(db.exerciseDao().getByCanonicalId("de.ex.end.laufen_dauerlauf"))

            val strengthSessionId = repository.logWorkout(
                date = clock.today(),
                title = "Unterkörper Kraft",
                type = WorkoutType.STRENGTH,
                sets = listOf(
                    WorkoutSetInput(exerciseId = squat.id, weightKg = 80.0, reps = 5, rpe = 8.0),
                    WorkoutSetInput(exerciseId = squat.id, weightKg = 80.0, reps = 5, rpe = 8.5)
                ),
                durationMinutes = 50,
                notes = "Gute Tiefe"
            )
            assertTrue(strengthSessionId > 0L)
            val strengthSets = db.workoutDao().setsForSession(strengthSessionId)
            assertEquals(2, strengthSets.size)
            assertEquals(80.0, strengthSets[0].weightKg)
            assertEquals(5, strengthSets[0].reps)

            val enduranceSessionId = repository.logWorkout(
                date = clock.today(),
                title = "Lockerer Dauerlauf",
                type = WorkoutType.ENDURANCE_MANUAL,
                durationMinutes = 35,
                distanceKm = 6.2,
                enduranceExerciseId = run.id
            )
            assertTrue(enduranceSessionId > 0L)
            val todaySessions = db.workoutDao().sessionsForDate(clock.today().toString())
            assertEquals(2, todaySessions.size)
            val enduranceSession = todaySessions.first { it.id == enduranceSessionId }
            assertEquals(35, enduranceSession.durationMinutes)
            val enduranceSets = db.workoutDao().setsForSession(enduranceSessionId)
            assertEquals(1, enduranceSets.size)
            assertEquals(6.2, enduranceSets.single().distanceKm!!, 1e-6)
            assertEquals(35 * 60, enduranceSets.single().durationSeconds)

            assertTrue(repository.listFavorites().isEmpty())
            assertTrue(repository.toggleFavoriteExercise(squat.id))
            val favoritesAfterAdd = repository.listFavorites()
            assertEquals(listOf(squat.id), favoritesAfterAdd.map { it.id })

            assertFalse(repository.toggleFavoriteExercise(squat.id))
            assertTrue(repository.listFavorites().isEmpty())

            repository.saveRecoveryCheck(
                date = clock.today(),
                soreness = 4,
                stress = 4,
                energy = 2,
                notes = "Klausurenphase & schwere Beine"
            )
            val savedChecks = db.recoveryDao().checksForDate(clock.today().toString())
            assertEquals(1, savedChecks.size)
            assertEquals(4, savedChecks.single().soreness)
            assertEquals(4, savedChecks.single().stress)
            assertEquals(2, savedChecks.single().energy)
            assertEquals("Klausurenphase & schwere Beine", savedChecks.single().notes)
        } finally {
            db.close()
        }
    }
}
