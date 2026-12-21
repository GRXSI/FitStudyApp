package com.fitstudy.shared.db

import androidx.room.Room
import androidx.room.useWriterConnection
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

    @Test
    fun upsertFoodAndExercise_preservesIdAndRespectsRestrictForeignKeys() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            SeedDataLoader.seedIfEmpty(db)

            val hafer = requireNotNull(db.foodDao().getByCanonicalId("de.grain.haferflocken"))
            val recipeId = db.recipeDao().insertRecipe(
                RecipeEntity(name = "Porridge", servings = 1, createdAtEpochMillis = 1000L)
            )
            db.recipeDao().insertIngredients(
                listOf(
                    RecipeIngredientEntity(
                        recipeId = recipeId,
                        foodItemId = hafer.id,
                        amount = 80.0,
                        unit = "GRAM",
                        gramsResolved = 80.0
                    )
                )
            )

            // PK-based upsert on a referenced row must update in place without FK error or ID change
            db.foodDao().upsert(hafer.copy(kcalPer100g = 375, barcode = "4001234567890"))
            val afterPkUpsert = requireNotNull(db.foodDao().getByCanonicalId("de.grain.haferflocken"))
            assertEquals(hafer.id, afterPkUpsert.id)
            assertEquals(375, afterPkUpsert.kcalPer100g)
            assertEquals("4001234567890", afterPkUpsert.barcode)
            assertEquals(hafer.id, db.recipeDao().ingredientsForRecipe(recipeId).single().foodItemId)

            // canonicalId-based upsert with id = 0 must preserve existing row ID and update in place
            val canonicalIdResult = db.foodDao().upsertByCanonicalId(
                afterPkUpsert.copy(id = 0, name = "Haferflocken (Bio)", kcalPer100g = 378)
            )
            assertEquals(hafer.id, canonicalIdResult)
            assertEquals(378, db.foodDao().getById(hafer.id)?.kcalPer100g)
            assertTrue(db.searchDao().search("Bio").any { it.entityType == "FOOD" && it.entityId == hafer.id })

            // barcode-based upsert with id = 0 must preserve existing row ID and update in place
            val barcodeIdResult = db.foodDao().upsertByBarcode(
                afterPkUpsert.copy(id = 0, name = "Haferflocken (Bio)", barcode = "4001234567890", kcalPer100g = 380)
            )
            assertEquals(hafer.id, barcodeIdResult)
            assertEquals(380, db.foodDao().getById(hafer.id)?.kcalPer100g)

            // Exercise referenced by WorkoutSetEntity (ON DELETE RESTRICT)
            val exercise = db.exerciseDao().getAll().first()
            val sessionId = db.workoutDao().insertSession(
                WorkoutSessionEntity(
                    dateIso = "2026-12-21",
                    title = "Push/Pull",
                    startedAtEpochMillis = 1000L
                )
            )
            db.workoutDao().insertSet(
                WorkoutSetEntity(
                    sessionId = sessionId,
                    exerciseId = exercise.id,
                    setOrder = 1,
                    weightKg = 60.0,
                    reps = 8
                )
            )

            db.exerciseDao().upsert(exercise.copy(instructions = "Aktualisierte Ausführung"))
            assertEquals("Aktualisierte Ausführung", db.exerciseDao().getById(exercise.id)?.instructions)

            val exUpsertId = db.exerciseDao().upsertByCanonicalId(
                exercise.copy(id = 0, instructions = "Nochmals aktualisiert")
            )
            assertEquals(exercise.id, exUpsertId)
            assertEquals("Nochmals aktualisiert", db.exerciseDao().getById(exercise.id)?.instructions)
            assertEquals(exercise.id, db.workoutDao().setsForSession(sessionId).single().exerciseId)
        } finally {
            db.close()
        }
    }

    @Test
    fun recipeFtsTriggers_indexInsertUpdateAndDelete() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val recipeId = db.recipeDao().insertRecipe(
                RecipeEntity(
                    name = "Protein Porridge",
                    servings = 2,
                    notes = "Mit Zimt und Blaubeeren",
                    createdAtEpochMillis = 1_000L
                )
            )
            assertTrue(
                db.searchDao().search("Porridge")
                    .any { it.entityType == "RECIPE" && it.entityId == recipeId }
            )
            assertTrue(
                db.searchDao().search("Blaubeeren")
                    .any { it.entityType == "RECIPE" && it.entityId == recipeId }
            )

            // Verify UPDATE trigger refreshes title and notes
            db.useWriterConnection { transactor ->
                transactor.usePrepared(
                    "UPDATE recipes SET name = ?, notes = ? WHERE id = ?"
                ) { stmt ->
                    stmt.bindText(1, "Quark Bowl")
                    stmt.bindText(2, "Mit Mango")
                    stmt.bindLong(3, recipeId)
                    stmt.step()
                }
            }
            assertTrue(
                db.searchDao().search("Porridge")
                    .none { it.entityType == "RECIPE" && it.entityId == recipeId }
            )
            assertTrue(
                db.searchDao().search("Mango")
                    .any { it.entityType == "RECIPE" && it.entityId == recipeId }
            )

            // Verify DELETE trigger removes entry from FTS5 index
            db.useWriterConnection { transactor ->
                transactor.usePrepared("DELETE FROM recipes WHERE id = ?") { stmt ->
                    stmt.bindLong(1, recipeId)
                    stmt.step()
                }
            }
            assertTrue(
                db.searchDao().search("Quark")
                    .none { it.entityType == "RECIPE" && it.entityId == recipeId }
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun workoutRepository_loadActiveTimerReturnsNullForUnknownKind() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            db.activeTimerDao().upsert(
                ActiveTimerEntity(
                    id = "active_timer",
                    kind = "UNKNOWN_LEGACY_KIND",
                    label = "Alt",
                    durationSeconds = 60,
                    targetEndEpochMillis = 99_999L,
                    pausedRemainingSeconds = null,
                    isRunning = true,
                    startedAtEpochMillis = 1_000L
                )
            )
            val repo = com.fitstudy.shared.domain.training.WorkoutRepository(db)
            assertEquals(null, repo.loadActiveTimer())
        } finally {
            db.close()
        }
    }
}
