package com.fitstudy.shared.domain.study

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.training.TimerEngine
import com.fitstudy.shared.ports.TimerKind
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudyDomainTest {

    private class FakeAppClock(
        var nowMillis: Long = 1_700_000_000_000L,
        var currentDate: LocalDate = LocalDate(2026, 12, 21)
    ) : AppClock {
        override fun nowEpochMillis(): Long = nowMillis
        override fun today(): LocalDate = currentDate
    }

    @Test
    fun pomodoroEngine_alternatesFocusShortBreakAndLongBreakAfterFourthCycle() {
        val config = PomodoroConfig(
            focusMinutes = 25,
            shortBreakMinutes = 5,
            longBreakMinutes = 15,
            cyclesBeforeLongBreak = 4
        )

        assertEquals(
            TimerKind.STUDY_POMODORO_BREAK to 5,
            PomodoroEngine.nextPhase(TimerKind.STUDY_POMODORO_FOCUS, completedFocusCycles = 1, config = config)
        )
        assertEquals(
            TimerKind.STUDY_POMODORO_BREAK to 5,
            PomodoroEngine.nextPhase(TimerKind.STUDY_POMODORO_FOCUS, completedFocusCycles = 3, config = config)
        )
        assertEquals(
            TimerKind.STUDY_POMODORO_BREAK to 15,
            PomodoroEngine.nextPhase(TimerKind.STUDY_POMODORO_FOCUS, completedFocusCycles = 4, config = config)
        )
        assertEquals(
            TimerKind.STUDY_POMODORO_BREAK to 15,
            PomodoroEngine.nextPhase(TimerKind.STUDY_POMODORO_FOCUS, completedFocusCycles = 8, config = config)
        )
        assertEquals(
            TimerKind.STUDY_POMODORO_FOCUS to 25,
            PomodoroEngine.nextPhase(TimerKind.STUDY_POMODORO_BREAK, completedFocusCycles = 4, config = config)
        )

        val now = 1_700_000_000_000L
        val focusTimer = PomodoroEngine.startFocusTimer(
            config = config,
            nowEpochMillis = now,
            label = "Algorithmen lernen"
        )
        assertEquals(TimerKind.STUDY_POMODORO_FOCUS, focusTimer.kind)
        assertEquals("Algorithmen lernen", focusTimer.label)
        assertEquals(25 * 60, TimerEngine.remainingSeconds(focusTimer, now))
        assertEquals(20 * 60, TimerEngine.remainingSeconds(focusTimer, now + 5 * 60 * 1_000L))

        assertFailsWith<IllegalArgumentException> { PomodoroConfig(focusMinutes = 0) }
        assertFailsWith<IllegalArgumentException> { PomodoroConfig(shortBreakMinutes = 0) }
        assertFailsWith<IllegalArgumentException> { PomodoroConfig(longBreakMinutes = -5) }
        assertFailsWith<IllegalArgumentException> { PomodoroConfig(cyclesBeforeLongBreak = 0) }
    }

    @Test
    fun studyRepository_indexesNotesAndTagsInFtsAndTracksExamCountdown() = runTest {
        val clock = FakeAppClock(
            nowMillis = 1_700_000_000_000L,
            currentDate = LocalDate(2026, 12, 21)
        )
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val repository = StudyRepository(db, clock)

            val folderId = repository.createFolder(name = "WS 26/27 – Algorithmen")
            assertTrue(folderId > 0L)

            val noteId = repository.saveNote(
                folderId = folderId,
                title = "Dijkstra Zusammenfassung",
                markdown = "Kürzeste Pfade ohne negative Kanten",
                tags = listOf("Klausur", "Graphen")
            )
            assertTrue(noteId > 0L)

            val titleHits = repository.searchFts("Dijkstra")
            assertTrue(
                titleHits.any { it.entityType == "STUDY_NOTE" && it.entityId == noteId },
                "Expected FTS hit by note title for 'Dijkstra', got $titleHits"
            )

            val bodyHits = repository.searchFts("Kürzeste")
            assertTrue(
                bodyHits.any { it.entityType == "STUDY_NOTE" && it.entityId == noteId },
                "Expected FTS hit by markdown body for 'Kürzeste', got $bodyHits"
            )

            val tagHits = repository.searchFts("Graphen")
            assertTrue(
                tagHits.any { it.entityType == "STUDY_NOTE" && it.entityId == noteId },
                "Expected FTS hit by tag for 'Graphen', got $tagHits"
            )

            val folderHits = repository.searchFts("Algorithmen")
            assertTrue(
                folderHits.isNotEmpty(),
                "Expected FTS hit by folder name for 'Algorithmen', got $folderHits"
            )

            assertTrue(repository.searchFts("   ").isEmpty())

            // Update existing note tags and verify FTS reflects the updated tags
            val updatedId = repository.saveNote(
                folderId = folderId,
                title = "Dijkstra Zusammenfassung",
                markdown = "Kürzeste Pfade ohne negative Kanten",
                tags = listOf("Klausur", "Prioritätswarteschlange"),
                existingNoteId = noteId
            )
            assertEquals(noteId, updatedId)
            assertTrue(
                repository.searchFts("Prioritätswarteschlange")
                    .any { it.entityType == "STUDY_NOTE" && it.entityId == noteId }
            )
            assertTrue(
                repository.searchFts("Graphen")
                    .none { it.entityType == "STUDY_NOTE" && it.entityId == noteId }
            )

            val examId = repository.saveExamCountdown(
                title = "Algorithmen Klausur",
                examDate = LocalDate(2027, 1, 20),
                targetHours = 20.0,
                folderId = folderId
            )
            assertTrue(examId > 0L)

            repository.logStudySession(
                folderId = folderId,
                durationMinutes = 150,
                isReading = false,
                date = LocalDate(2026, 12, 21),
                note = "Altklausur gerechnet"
            )

            val status = assertNotNull(repository.examProgress(examId, today = LocalDate(2026, 12, 21)))
            assertEquals(30, status.daysRemaining)
            assertEquals(2.5, status.loggedHours, 0.01)
            assertEquals(20.0, status.targetHours, 0.01)
            assertEquals(0.125, status.progressFraction, 0.001)

            val upcoming = repository.listUpcomingExams(today = LocalDate(2026, 12, 21))
            assertEquals(listOf(examId), upcoming.map { it.examId })

            assertNull(repository.examProgress(999_999L))
        } finally {
            db.close()
        }
    }

    @Test
    fun studyRepository_supportsNestedFoldersAndReadingVsStudySessions() = runTest {
        val clock = FakeAppClock(
            nowMillis = 1_700_000_000_000L,
            currentDate = LocalDate(2026, 12, 21)
        )
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val repository = StudyRepository(db, clock)

            val parentId = repository.createFolder(name = "Semester 3")
            val childId = repository.createFolder(name = "Datenbanken", parentId = parentId)

            val rootFolders = repository.listFolders(parentId = null)
            assertEquals(listOf("Semester 3"), rootFolders.map { it.name })

            val childFolders = repository.listFolders(parentId = parentId)
            assertEquals(listOf("Datenbanken"), childFolders.map { it.name })
            assertEquals(parentId, childFolders.single().parentFolderId)

            val noteId = repository.saveNote(
                folderId = childId,
                title = "Normalformen",
                markdown = "# 3NF und BCNF",
                tags = listOf("SQL", "sql")
            )
            val notes = repository.listNotesInFolder(childId)
            assertEquals(listOf(noteId), notes.map { it.id })
            assertEquals(1, db.studyTagDao().getAll().size)

            val sessionDate = LocalDate(2026, 12, 21)
            repository.logStudySession(
                folderId = childId,
                durationMinutes = 45,
                isReading = true,
                date = sessionDate,
                note = "Kapitel 4 gelesen"
            )
            repository.logStudySession(
                folderId = childId,
                durationMinutes = 50,
                isReading = false,
                date = sessionDate,
                note = "Übungsblatt 5"
            )

            assertEquals(95, repository.totalStudyMinutesOnDate(sessionDate))
            val savedSessions = db.studySessionDao().sessionsForDate(sessionDate.toString())
            assertEquals(2, savedSessions.size)
            assertTrue(savedSessions.any { it.isReading && it.focusMinutes == 45 })
            assertTrue(savedSessions.any { !it.isReading && it.focusMinutes == 50 })

            assertFailsWith<IllegalArgumentException> {
                repository.logStudySession(folderId = childId, durationMinutes = 0, isReading = false)
            }
        } finally {
            db.close()
        }
    }
}
