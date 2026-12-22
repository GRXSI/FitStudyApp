package com.fitstudy.shared.db

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.domain.backup.BackupManager
import com.fitstudy.shared.domain.backup.CsvJsonExporter
import com.fitstudy.shared.domain.backup.RestoreResult
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.AgeCheckResult
import com.fitstudy.shared.domain.profile.CalorieMacroCalculator
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.security.AppLockController
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.PrivateFileCategory
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MigrationV3AndSafetyTest {

    private class FixedClock(private val date: LocalDate = LocalDate(2026, 12, 22)) : AppClock {
        override fun nowEpochMillis(): Long = 1_797_930_000_000L
        override fun today(): LocalDate = date
    }

    private class InMemoryStorage : FileStoragePort {
        private val files = mutableMapOf<Pair<PrivateFileCategory, String>, ByteArray>()
        override suspend fun saveBytes(category: PrivateFileCategory, fileName: String, bytes: ByteArray): String {
            files[category to fileName] = bytes.copyOf(); return fileName
        }
        override suspend fun readBytes(category: PrivateFileCategory, relativePath: String): ByteArray? =
            files[category to relativePath]?.copyOf()
        override suspend fun deleteFile(category: PrivateFileCategory, relativePath: String): Boolean =
            files.remove(category to relativePath) != null
        override suspend fun listFiles(category: PrivateFileCategory): List<String> =
            files.keys.filter { it.first == category }.map { it.second }
    }

    private object PassThroughCrypto : BackupCryptoPort {
        override suspend fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray = plainBytes
        override suspend fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray = encryptedBytes
    }

    @Test
    fun migration2To3_preservesExistingV2RowsAndCreatesAllV3Tables() = runTest {
        val tempFile = File.createTempFile("fitstudy_v2_to_v3_", ".db")
        try {
            // Build an actual on-disk v2 schema database from scratch using BundledSQLiteDriver
            val driver = BundledSQLiteDriver()
            driver.open(tempFile.absolutePath).use { conn ->
                conn.execSQL("PRAGMA user_version = 2")
                conn.execSQL("CREATE TABLE user_profile (id INTEGER NOT NULL PRIMARY KEY, birthDateIso TEXT NOT NULL, sex TEXT NOT NULL, heightCm REAL NOT NULL, weightKg REAL NOT NULL, activityLevel TEXT NOT NULL, goal TEXT NOT NULL, weeklyTrainingTarget INTEGER NOT NULL, sleepTargetHours REAL NOT NULL, lockMode TEXT NOT NULL)")
                conn.execSQL("CREATE TABLE food_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, canonicalId TEXT, barcode TEXT, name TEXT NOT NULL, kcalPer100g INTEGER NOT NULL, proteinPer100g REAL NOT NULL, carbsPer100g REAL NOT NULL, fatPer100g REAL NOT NULL, gramsPerPiece REAL, densityGPerMl REAL NOT NULL, sourceAttribution TEXT NOT NULL)")
                conn.execSQL("CREATE UNIQUE INDEX index_food_items_canonicalId ON food_items (canonicalId)")
                conn.execSQL("CREATE INDEX index_food_items_barcode ON food_items (barcode)")
                conn.execSQL("CREATE TABLE meal_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateIso TEXT NOT NULL, mealSlot TEXT NOT NULL, foodItemId INTEGER, recipeId INTEGER, displayName TEXT NOT NULL, amount REAL NOT NULL, unit TEXT NOT NULL, gramsResolved REAL NOT NULL, kcal INTEGER NOT NULL, proteinG REAL NOT NULL, carbsG REAL NOT NULL, fatG REAL NOT NULL, loggedAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE INDEX index_meal_logs_dateIso ON meal_logs (dateIso)")
                conn.execSQL("CREATE INDEX index_meal_logs_foodItemId ON meal_logs (foodItemId)")
                conn.execSQL("CREATE INDEX index_meal_logs_recipeId ON meal_logs (recipeId)")
                conn.execSQL("CREATE TABLE recipes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, servings INTEGER NOT NULL, notes TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE TABLE recipe_ingredients (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, recipeId INTEGER NOT NULL, foodItemId INTEGER NOT NULL, amount REAL NOT NULL, unit TEXT NOT NULL, gramsResolved REAL NOT NULL, FOREIGN KEY(recipeId) REFERENCES recipes(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(foodItemId) REFERENCES food_items(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
                conn.execSQL("CREATE INDEX index_recipe_ingredients_recipeId ON recipe_ingredients (recipeId)")
                conn.execSQL("CREATE INDEX index_recipe_ingredients_foodItemId ON recipe_ingredients (foodItemId)")
                conn.execSQL("CREATE TABLE water_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateIso TEXT NOT NULL, amountMl INTEGER NOT NULL, loggedAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE INDEX index_water_logs_dateIso ON water_logs (dateIso)")
                conn.execSQL("CREATE TABLE exercises (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, canonicalId TEXT, name TEXT NOT NULL, category TEXT NOT NULL, primaryMuscle TEXT NOT NULL, equipment TEXT NOT NULL, instructions TEXT NOT NULL, isCustom INTEGER NOT NULL, isFavorite INTEGER NOT NULL)")
                conn.execSQL("CREATE UNIQUE INDEX index_exercises_canonicalId ON exercises (canonicalId)")
                conn.execSQL("CREATE INDEX index_exercises_category ON exercises (category)")
                conn.execSQL("CREATE TABLE workout_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateIso TEXT NOT NULL, title TEXT NOT NULL, startedAtEpochMillis INTEGER NOT NULL, endedAtEpochMillis INTEGER, durationMinutes INTEGER, notes TEXT NOT NULL, externalSource TEXT, externalSyncId TEXT, workoutType TEXT NOT NULL, distanceKm REAL, burnedKcal INTEGER NOT NULL DEFAULT 0)")
                conn.execSQL("CREATE INDEX index_workout_sessions_dateIso ON workout_sessions (dateIso)")
                conn.execSQL("CREATE INDEX index_workout_sessions_externalSource_externalSyncId ON workout_sessions (externalSource, externalSyncId)")
                conn.execSQL("CREATE TABLE workout_sets (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sessionId INTEGER NOT NULL, exerciseId INTEGER NOT NULL, setOrder INTEGER NOT NULL, weightKg REAL, reps INTEGER, distanceKm REAL, durationSeconds INTEGER, rpe REAL, isWarmup INTEGER NOT NULL, completed INTEGER NOT NULL, FOREIGN KEY(sessionId) REFERENCES workout_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(exerciseId) REFERENCES exercises(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
                conn.execSQL("CREATE INDEX index_workout_sets_sessionId ON workout_sets (sessionId)")
                conn.execSQL("CREATE INDEX index_workout_sets_exerciseId ON workout_sets (exerciseId)")
                conn.execSQL("CREATE TABLE recovery_checks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateIso TEXT NOT NULL, soreness INTEGER NOT NULL, energy INTEGER NOT NULL, stress INTEGER NOT NULL, sleepQuality INTEGER NOT NULL, notes TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE INDEX index_recovery_checks_dateIso ON recovery_checks (dateIso)")
                conn.execSQL("CREATE TABLE body_measurements (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateIso TEXT NOT NULL, weightKg REAL, bodyFatPercent REAL, waistCm REAL, chestCm REAL, armCm REAL, thighCm REAL, notes TEXT NOT NULL, externalSource TEXT, externalSyncId TEXT)")
                conn.execSQL("CREATE INDEX index_body_measurements_dateIso ON body_measurements (dateIso)")
                conn.execSQL("CREATE INDEX index_body_measurements_externalSource_externalSyncId ON body_measurements (externalSource, externalSyncId)")
                conn.execSQL("CREATE TABLE progress_photos (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateIso TEXT NOT NULL, relativePath TEXT NOT NULL, pose TEXT NOT NULL, notes TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE INDEX index_progress_photos_dateIso ON progress_photos (dateIso)")
                conn.execSQL("CREATE TABLE sleep_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateIso TEXT NOT NULL, durationMinutes INTEGER NOT NULL, source TEXT NOT NULL, externalSource TEXT, externalSyncId TEXT, entryType TEXT NOT NULL DEFAULT 'NIGHT')")
                conn.execSQL("CREATE INDEX index_sleep_entries_dateIso ON sleep_entries (dateIso)")
                conn.execSQL("CREATE INDEX index_sleep_entries_externalSource_externalSyncId ON sleep_entries (externalSource, externalSyncId)")
                conn.execSQL("CREATE TABLE study_folders (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, parentFolderId INTEGER, name TEXT NOT NULL, sortOrder INTEGER NOT NULL, createdAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE INDEX index_study_folders_parentFolderId ON study_folders (parentFolderId)")
                conn.execSQL("CREATE TABLE study_notes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, folderId INTEGER, title TEXT NOT NULL, contentMarkdown TEXT NOT NULL, tagsCsv TEXT NOT NULL, attachmentPath TEXT, updatedAtEpochMillis INTEGER NOT NULL, createdAtEpochMillis INTEGER NOT NULL, FOREIGN KEY(folderId) REFERENCES study_folders(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                conn.execSQL("CREATE INDEX index_study_notes_folderId ON study_notes (folderId)")
                conn.execSQL("CREATE TABLE study_tags (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)")
                conn.execSQL("CREATE UNIQUE INDEX index_study_tags_name ON study_tags (name)")
                conn.execSQL("CREATE TABLE study_note_tags (noteId INTEGER NOT NULL, tagId INTEGER NOT NULL, PRIMARY KEY(noteId, tagId), FOREIGN KEY(noteId) REFERENCES study_notes(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(tagId) REFERENCES study_tags(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                conn.execSQL("CREATE INDEX index_study_note_tags_noteId ON study_note_tags (noteId)")
                conn.execSQL("CREATE INDEX index_study_note_tags_tagId ON study_note_tags (tagId)")
                conn.execSQL("CREATE TABLE study_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, dateIso TEXT NOT NULL, folderId INTEGER, noteId INTEGER, subject TEXT NOT NULL, focusMinutes INTEGER NOT NULL, startedAtEpochMillis INTEGER NOT NULL, endedAtEpochMillis INTEGER, completed INTEGER NOT NULL, isReading INTEGER NOT NULL, notes TEXT NOT NULL)")
                conn.execSQL("CREATE INDEX index_study_sessions_dateIso ON study_sessions (dateIso)")
                conn.execSQL("CREATE INDEX index_study_sessions_folderId ON study_sessions (folderId)")
                conn.execSQL("CREATE TABLE exam_countdowns (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, subject TEXT NOT NULL, examDateIso TEXT NOT NULL, targetStudyHours REAL, notes TEXT NOT NULL, folderId INTEGER)")
                conn.execSQL("CREATE INDEX index_exam_countdowns_examDateIso ON exam_countdowns (examDateIso)")
                conn.execSQL("CREATE INDEX index_exam_countdowns_folderId ON exam_countdowns (folderId)")
                conn.execSQL("CREATE TABLE active_timers (id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, label TEXT NOT NULL, durationSeconds INTEGER NOT NULL, targetEndEpochMillis INTEGER NOT NULL, pausedRemainingSeconds INTEGER, isRunning INTEGER NOT NULL, startedAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE TABLE active_workout_session (id INTEGER NOT NULL PRIMARY KEY, workoutType TEXT NOT NULL, title TEXT NOT NULL, startedAtEpochMillis INTEGER NOT NULL, accumulatedActiveSeconds INTEGER NOT NULL, pausedAtEpochMillis INTEGER, isActive INTEGER NOT NULL)")
                conn.execSQL("CREATE TABLE pantry_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, foodItemId INTEGER, canonicalId TEXT, displayName TEXT NOT NULL, amount REAL NOT NULL, unit TEXT NOT NULL, updatedAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE INDEX index_pantry_items_canonicalId ON pantry_items (canonicalId)")
                conn.execSQL("CREATE INDEX index_pantry_items_foodItemId ON pantry_items (foodItemId)")
                conn.execSQL("CREATE TABLE shopping_list_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, canonicalId TEXT, displayName TEXT NOT NULL, amount REAL NOT NULL, unit TEXT NOT NULL, checked INTEGER NOT NULL, createdAtEpochMillis INTEGER NOT NULL)")
                conn.execSQL("CREATE INDEX index_shopping_list_items_canonicalId ON shopping_list_items (canonicalId)")
                conn.execSQL("CREATE INDEX index_shopping_list_items_checked ON shopping_list_items (checked)")

                conn.execSQL("INSERT INTO user_profile VALUES (1, '2004-05-10', 'MALE', 180.0, 76.0, 'MODERATE', 'MAINTAIN', 4, 8.0, 'OFF')")
                conn.execSQL("INSERT INTO recipes VALUES (1, 'Porridge', 1, 'Lecker', 1000)")
            }

            // Open with Room v3 + MIGRATION_2_3
            val db = buildFitStudyDatabase(Room.databaseBuilder<FitStudyDatabase>(name = tempFile.absolutePath))
            try {
                val profile = assertNotNull(db.userProfileDao().getProfile())
                assertEquals("2004-05-10", profile.birthDateIso)
                assertNull(profile.adaptiveKcalOverride)
                assertNull(profile.activeProgramId)
                assertEquals(0, profile.activeProgramNextDayIndex)

                val recipe = db.recipeDao().getAll().single()
                assertEquals("DACH", recipe.cuisineTag)
                assertEquals(15, recipe.prepMinutes)

                // Verify all new v3 DAOs work
                val planId = db.mealPlanDao().insertPlanWithItems(
                    MealPlanEntity(title = "Syrisch High-Protein", daysCount = 3, mealsPerDay = 3, targetKcal = 2400, cuisinesCsv = "SYRIAN", dietsCsv = "HALAL", generatedByAi = true, createdAtEpochMillis = 100L),
                    listOf(MealPlanItemEntity(planId = 0L, dayIndex = 1, mealSlot = "MITTAG", dishName = "Makloubeh Hähnchen", kcal = 720, proteinG = 48.0, carbsG = 78.0, fatG = 20.0))
                )
                assertEquals(1, db.mealPlanDao().itemsForPlan(planId).size)
                db.aiBodyAnalysisDao().insert(AiBodyAnalysisEntity(dateIso = "2026-12-22", postureNotes = "Gut", muscleBalanceNotes = "Ausgewogen", focusRecommendations = "Rücken", disclaimerDe = "Keine Diagnose", createdAtEpochMillis = 200L))
                assertEquals(1, db.aiBodyAnalysisDao().recent().size)
            } finally {
                db.close()
            }
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun calorieSafetyFloor_clamps16YearOldStricterThanAdultAndResetsAdaptiveOverrideOnProfileEdit() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val today = LocalDate(2026, 12, 22)
            val clock = FixedClock(today)
            val repo = UserProfileRepository(db, clock)

            // 16-year-old female trying to lose weight -> floor 1500 kcal & max 300 kcal deficit
            val teenFemale = UserProfile(
                birthDate = LocalDate(2010, 6, 1),
                sex = Sex.FEMALE,
                heightCm = 160.0,
                weightKg = 52.0,
                activityLevel = ActivityLevel.SEDENTARY,
                goal = GoalType.LOSE,
                weeklyTrainingTarget = 3,
                sleepTargetHours = 8.5
            )
            val teenTargets = CalorieMacroCalculator.calculateTargets(teenFemale, today)
            assertTrue(teenTargets.kcal >= 1500, "16yo female floor must be >=1500, got ${teenTargets.kcal}")
            assertTrue(teenTargets.wasClampedForSafety)

            // 17-year-old male with low adaptive override -> clamped to 1800 kcal
            val teenMale = teenFemale.copy(sex = Sex.MALE, weightKg = 62.0, adaptiveKcalOverride = 1550)
            val teenMaleTargets = CalorieMacroCalculator.calculateTargets(teenMale, today)
            assertEquals(1800, teenMaleTargets.kcal)
            assertTrue(teenMaleTargets.wasClampedForSafety)

            // Adult female (22) still uses 1200 kcal floor
            val adultFemale = teenFemale.copy(birthDate = LocalDate(2004, 1, 1), adaptiveKcalOverride = 1350)
            val adultTargets = CalorieMacroCalculator.calculateTargets(adultFemale, today)
            assertEquals(1350, adultTargets.kcal)
            assertFalse(adultTargets.wasClampedForSafety)

            // Profile editor resets adaptiveKcalOverride when goal changes
            assertTrue(repo.saveProfile(adultFemale) is AgeCheckResult.Allowed)
            val (editRes, wasReset) = repo.updateProfileFromEditor(adultFemale.copy(goal = GoalType.GAIN))
            assertTrue(editRes is AgeCheckResult.Allowed)
            assertTrue(wasReset)
            assertNull(repo.loadProfile()?.adaptiveKcalOverride)
        } finally {
            db.close()
        }
    }

    @Test
    fun backupV3AndJsonExport_excludesSensitiveAiBodyAndCoachFromPlainJsonAndChecksBodyLock() = runTest {
        assertTrue(AppLockController.requiresBodyAnalysisAuth(AppLockMode.BODY_ONLY, isSessionUnlocked = false))
        assertFalse(AppLockController.requiresBodyAnalysisAuth(AppLockMode.BODY_ONLY, isSessionUnlocked = true))
        assertFalse(AppLockController.requiresBodyAnalysisAuth(AppLockMode.OFF, isSessionUnlocked = false))

        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            db.aiBodyAnalysisDao().insert(
                AiBodyAnalysisEntity(
                    dateIso = "2026-12-22",
                    postureNotes = "SENSITIVE_BODY_POSTURE_SECRET",
                    muscleBalanceNotes = "Balanced",
                    focusRecommendations = "Mobility",
                    disclaimerDe = "Fitness only",
                    createdAtEpochMillis = 100L
                )
            )
            db.aiCoachMessageDao().insert(
                AiCoachMessageEntity(role = "USER", content = "PRIVATE_COACH_CHAT_SECRET", createdAtEpochMillis = 101L)
            )
            db.aiMealAnalysisDao().insert(
                AiMealAnalysisEntity(
                    dateIso = "2026-12-22",
                    dishName = "Makloubeh",
                    cuisineTag = "Syrisch",
                    sourceKind = "PHOTO",
                    componentsJson = "[]",
                    kcal = 680,
                    proteinG = 42.0,
                    carbsG = 72.0,
                    fatG = 22.0,
                    createdAtEpochMillis = 102L
                )
            )

            // Plain-text JSON export MUST include aiMealAnalyses but strictly EXCLUDE sensitive body analysis & coach chat
            val json = CsvJsonExporter.exportAllJson(db)
            assertTrue(json.contains("Makloubeh"))
            assertFalse(json.contains("SENSITIVE_BODY_POSTURE_SECRET"))
            assertFalse(json.contains("PRIVATE_COACH_CHAT_SECRET"))

            // Encrypted backup (.fsbk) round-trips everything including ai_body_analyses & ai_coach_messages
            val manager = BackupManager(db, InMemoryStorage(), PassThroughCrypto, FixedClock())
            val archive = manager.exportEncryptedBackup("geheim123")
            val restored = manager.restoreEncryptedBackup("geheim123", archive)
            assertTrue(restored is RestoreResult.Success)
            assertEquals(3, (restored as RestoreResult.Success).manifest.schemaVersion)
            assertEquals(1, db.aiBodyAnalysisDao().recent().size)
            assertEquals(1, db.aiCoachMessageDao().getAll().size)
        } finally {
            db.close()
        }
    }
}
