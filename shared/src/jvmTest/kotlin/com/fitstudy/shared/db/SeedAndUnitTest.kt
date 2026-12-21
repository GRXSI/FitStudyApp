package com.fitstudy.shared.db

import androidx.room.Room
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.convertToGrams
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SeedAndUnitTest {

    @Test
    fun convertToGrams_handlesGramMlAndPiece() {
        assertEquals(250.0, convertToGrams(250.0, CanonicalUnit.GRAM, gramsPerPiece = null), 1e-6)
        assertEquals(200.0, convertToGrams(200.0, CanonicalUnit.MILLILITER, gramsPerPiece = null, densityGPerMl = 1.0), 1e-6)
        assertEquals(182.0, convertToGrams(200.0, CanonicalUnit.MILLILITER, gramsPerPiece = null, densityGPerMl = 0.91), 1e-6)
        assertEquals(120.0, convertToGrams(2.0, CanonicalUnit.PIECE, gramsPerPiece = 60.0), 1e-6)
        assertFailsWith<IllegalArgumentException> {
            convertToGrams(1.0, CanonicalUnit.PIECE, gramsPerPiece = null)
        }
        assertFailsWith<IllegalArgumentException> {
            convertToGrams(-5.0, CanonicalUnit.GRAM, gramsPerPiece = null)
        }
        assertFailsWith<IllegalArgumentException> {
            convertToGrams(100.0, CanonicalUnit.MILLILITER, gramsPerPiece = null, densityGPerMl = 0.0)
        }
    }

    @Test
    fun seedIfEmpty_loadsGermanCatalogIdempotentlyAndPopulatesFts() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val first = SeedDataLoader.seedIfEmpty(db)
            assertTrue(first.foodsInserted >= 300, "Expected >= 300 seeded foods, got ${first.foodsInserted}")
            assertTrue(first.exercisesInserted >= 40, "Expected >= 40 seeded exercises, got ${first.exercisesInserted}")

            val second = SeedDataLoader.seedIfEmpty(db)
            assertEquals(0, second.foodsInserted)
            assertEquals(0, second.exercisesInserted)

            val haferHits = db.searchDao().search("Haferflocken")
            assertTrue(haferHits.isNotEmpty(), "Expected FTS5 search hit for 'Haferflocken'")

            val umlautHits = db.searchDao().search("Hähnchenbrust")
            assertTrue(umlautHits.isNotEmpty(), "Expected FTS5 search hit for 'Hähnchenbrust'")

            val prefixHits = db.searchDao().search("Knieb")
            assertTrue(prefixHits.isNotEmpty(), "Expected FTS5 prefix hit for 'Knieb' (Kniebeuge)")

            assertTrue(db.searchDao().search("   ").isEmpty())
            assertTrue(db.searchDao().search("\"broken*query\"").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun waterDaoAndEntityDefaults_workWithFtsAndExternalSyncFields() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            assertEquals(0, db.waterDao().totalForDate("2026-12-21"))
            db.waterDao().insert(WaterLogEntity(dateIso = "2026-12-21", amountMl = 350, loggedAtEpochMillis = 1000L))
            db.waterDao().insert(WaterLogEntity(dateIso = "2026-12-21", amountMl = 500, loggedAtEpochMillis = 2000L))
            assertEquals(850, db.waterDao().totalForDate("2026-12-21"))

            db.userProfileDao().upsert(
                UserProfileEntity(
                    birthDateIso = "2004-05-15",
                    sex = "MALE",
                    heightCm = 180.0,
                    weightKg = 76.0,
                    activityLevel = "MODERATE",
                    goal = "MAINTAIN",
                    weeklyTrainingTarget = 4,
                    sleepTargetHours = 8.0
                )
            )
            assertEquals("OFF", db.userProfileDao().getProfile()?.lockMode)

            db.sleepDao().insert(SleepEntryEntity(dateIso = "2026-12-21", durationMinutes = 450))
            assertEquals("MANUAL", db.sleepDao().entriesForDate("2026-12-21").single().source)

            val noteId = db.studyNoteDao().insert(
                StudyNoteEntity(
                    title = "Lineare Algebra Klausur",
                    contentMarkdown = "Eigenwerte und Eigenvektoren wiederholen",
                    updatedAtEpochMillis = 1000L,
                    createdAtEpochMillis = 1000L
                )
            )
            assertTrue(db.searchDao().search("Eigenwerte").any { it.entityId == noteId && it.entityType == "STUDY_NOTE" })
        } finally {
            db.close()
        }
    }
}
