package com.fitstudy.shared.domain.body

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.ActiveWorkoutSessionEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.PantryItemEntity
import com.fitstudy.shared.db.ShoppingListItemEntity
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.backup.BackupManager
import com.fitstudy.shared.domain.backup.RestoreResult
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.PrivateFileCategory
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SleepCorrectionAndMigrationTest {

    private fun createInMemoryDb(): FitStudyDatabase =
        buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())

    @Test
    fun setNightSleep_overwritesSameDateInsteadOfAddingAndPreservesPowernaps() = runTest {
        val db = createInMemoryDb()
        try {
            val repo = BodyAndSleepRepository(db)
            val day = LocalDate(2026, 12, 21)

            repo.setNightSleep(day, 420) // 7h
            repo.setNightSleep(day, 480) // corrected to 8h — must overwrite, NOT add to 15h!
            val afterCorrection = repo.listSleepEntries(10)
            assertEquals(1, afterCorrection.size)
            assertEquals(480, afterCorrection.single().durationMinutes)
            assertEquals(BodyAndSleepRepository.ENTRY_TYPE_NIGHT, afterCorrection.single().entryType)

            val napId = repo.addNap(day, 20)
            repo.setNightSleep(day, 450) // correct night to 7.5h — must keep 20 min nap!

            val entries = repo.listSleepEntries(10)
            assertEquals(2, entries.size)
            assertEquals(470, entries.sumOf { it.durationMinutes })
            assertEquals(1, entries.count { it.entryType == BodyAndSleepRepository.ENTRY_TYPE_NIGHT && it.durationMinutes == 450 })
            assertEquals(1, entries.count { it.entryType == BodyAndSleepRepository.ENTRY_TYPE_NAP && it.durationMinutes == 20 })

            // Legacy logSleep must also overwrite night sleep rather than double-adding.
            repo.logSleep(day, 465)
            val afterLegacy = repo.listSleepEntries(10)
            assertEquals(2, afterLegacy.size)
            assertEquals(485, afterLegacy.sumOf { it.durationMinutes })

            assertTrue(repo.deleteSleepEntry(napId))
            val afterDelete = repo.listSleepEntries(10)
            assertEquals(1, afterDelete.size)
            assertEquals(465, afterDelete.single().durationMinutes)
        } finally {
            db.close()
        }
    }

    @Test
    fun migration1To2_preservesExistingDataAndInitializesNewV2Tables() = runTest {
        val tempDir = Files.createTempDirectory("fitstudy-mig-test").toFile()
        val dbFile = File(tempDir, "fitstudy_v1.db")
        try {
            // Seed a real SQLite v1 schema database file with existing sleep and workout rows.
            val driver = BundledSQLiteDriver()
            val conn = driver.open(dbFile.absolutePath)
            try {
                conn.execSQL("PRAGMA foreign_keys=ON")
                conn.execSQL(
                    """
                    CREATE TABLE user_profile (
                        id INTEGER NOT NULL PRIMARY KEY,
                        birthDateIso TEXT NOT NULL,
                        sex TEXT NOT NULL,
                        heightCm REAL NOT NULL,
                        weightKg REAL NOT NULL,
                        activityLevel TEXT NOT NULL,
                        goal TEXT NOT NULL,
                        weeklyTrainingTarget INTEGER NOT NULL,
                        sleepTargetHours REAL NOT NULL,
                        lockMode TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL(
                    """
                    CREATE TABLE food_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        canonicalId TEXT,
                        barcode TEXT,
                        name TEXT NOT NULL,
                        kcalPer100g INTEGER NOT NULL,
                        proteinPer100g REAL NOT NULL,
                        carbsPer100g REAL NOT NULL,
                        fatPer100g REAL NOT NULL,
                        gramsPerPiece REAL,
                        densityGPerMl REAL NOT NULL,
                        sourceAttribution TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE UNIQUE INDEX index_food_items_canonicalId ON food_items (canonicalId)")
                conn.execSQL("CREATE INDEX index_food_items_barcode ON food_items (barcode)")
                conn.execSQL(
                    """
                    CREATE TABLE meal_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        mealSlot TEXT NOT NULL,
                        foodItemId INTEGER,
                        recipeId INTEGER,
                        displayName TEXT NOT NULL,
                        amount REAL NOT NULL,
                        unit TEXT NOT NULL,
                        gramsResolved REAL NOT NULL,
                        kcal INTEGER NOT NULL,
                        proteinG REAL NOT NULL,
                        carbsG REAL NOT NULL,
                        fatG REAL NOT NULL,
                        loggedAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_meal_logs_dateIso ON meal_logs (dateIso)")
                conn.execSQL("CREATE INDEX index_meal_logs_foodItemId ON meal_logs (foodItemId)")
                conn.execSQL("CREATE INDEX index_meal_logs_recipeId ON meal_logs (recipeId)")
                conn.execSQL(
                    """
                    CREATE TABLE recipes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        servings INTEGER NOT NULL,
                        notes TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL(
                    """
                    CREATE TABLE recipe_ingredients (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        recipeId INTEGER NOT NULL,
                        foodItemId INTEGER NOT NULL,
                        amount REAL NOT NULL,
                        unit TEXT NOT NULL,
                        gramsResolved REAL NOT NULL,
                        FOREIGN KEY(recipeId) REFERENCES recipes(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(foodItemId) REFERENCES food_items(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_recipe_ingredients_recipeId ON recipe_ingredients (recipeId)")
                conn.execSQL("CREATE INDEX index_recipe_ingredients_foodItemId ON recipe_ingredients (foodItemId)")
                conn.execSQL(
                    """
                    CREATE TABLE water_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        amountMl INTEGER NOT NULL,
                        loggedAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_water_logs_dateIso ON water_logs (dateIso)")
                conn.execSQL(
                    """
                    CREATE TABLE exercises (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        canonicalId TEXT,
                        name TEXT NOT NULL,
                        category TEXT NOT NULL,
                        primaryMuscle TEXT NOT NULL,
                        equipment TEXT NOT NULL,
                        instructions TEXT NOT NULL,
                        isCustom INTEGER NOT NULL,
                        isFavorite INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE UNIQUE INDEX index_exercises_canonicalId ON exercises (canonicalId)")
                conn.execSQL("CREATE INDEX index_exercises_category ON exercises (category)")
                conn.execSQL(
                    """
                    CREATE TABLE workout_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        title TEXT NOT NULL,
                        startedAtEpochMillis INTEGER NOT NULL,
                        endedAtEpochMillis INTEGER,
                        durationMinutes INTEGER,
                        notes TEXT NOT NULL,
                        externalSource TEXT,
                        externalSyncId TEXT,
                        workoutType TEXT NOT NULL,
                        distanceKm REAL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_workout_sessions_dateIso ON workout_sessions (dateIso)")
                conn.execSQL("CREATE INDEX index_workout_sessions_externalSource_externalSyncId ON workout_sessions (externalSource, externalSyncId)")
                conn.execSQL(
                    """
                    CREATE TABLE workout_sets (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sessionId INTEGER NOT NULL,
                        exerciseId INTEGER NOT NULL,
                        setOrder INTEGER NOT NULL,
                        weightKg REAL,
                        reps INTEGER,
                        distanceKm REAL,
                        durationSeconds INTEGER,
                        rpe REAL,
                        isWarmup INTEGER NOT NULL,
                        completed INTEGER NOT NULL,
                        FOREIGN KEY(sessionId) REFERENCES workout_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(exerciseId) REFERENCES exercises(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_workout_sets_sessionId ON workout_sets (sessionId)")
                conn.execSQL("CREATE INDEX index_workout_sets_exerciseId ON workout_sets (exerciseId)")
                conn.execSQL(
                    """
                    CREATE TABLE recovery_checks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        soreness INTEGER NOT NULL,
                        energy INTEGER NOT NULL,
                        stress INTEGER NOT NULL,
                        sleepQuality INTEGER NOT NULL,
                        notes TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_recovery_checks_dateIso ON recovery_checks (dateIso)")
                conn.execSQL(
                    """
                    CREATE TABLE body_measurements (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        weightKg REAL,
                        bodyFatPercent REAL,
                        waistCm REAL,
                        chestCm REAL,
                        armCm REAL,
                        thighCm REAL,
                        notes TEXT NOT NULL,
                        externalSource TEXT,
                        externalSyncId TEXT
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_body_measurements_dateIso ON body_measurements (dateIso)")
                conn.execSQL("CREATE INDEX index_body_measurements_externalSource_externalSyncId ON body_measurements (externalSource, externalSyncId)")
                conn.execSQL(
                    """
                    CREATE TABLE progress_photos (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        relativePath TEXT NOT NULL,
                        pose TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_progress_photos_dateIso ON progress_photos (dateIso)")
                conn.execSQL(
                    """
                    CREATE TABLE sleep_entries (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        durationMinutes INTEGER NOT NULL,
                        source TEXT NOT NULL,
                        externalSource TEXT,
                        externalSyncId TEXT
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_sleep_entries_dateIso ON sleep_entries (dateIso)")
                conn.execSQL("CREATE INDEX index_sleep_entries_externalSource_externalSyncId ON sleep_entries (externalSource, externalSyncId)")
                conn.execSQL(
                    """
                    CREATE TABLE study_folders (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        parentFolderId INTEGER,
                        name TEXT NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_study_folders_parentFolderId ON study_folders (parentFolderId)")
                conn.execSQL(
                    """
                    CREATE TABLE study_notes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        folderId INTEGER,
                        title TEXT NOT NULL,
                        contentMarkdown TEXT NOT NULL,
                        tagsCsv TEXT NOT NULL,
                        attachmentPath TEXT,
                        updatedAtEpochMillis INTEGER NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL,
                        FOREIGN KEY(folderId) REFERENCES study_folders(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_study_notes_folderId ON study_notes (folderId)")
                conn.execSQL(
                    """
                    CREATE TABLE study_tags (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE UNIQUE INDEX index_study_tags_name ON study_tags (name)")
                conn.execSQL(
                    """
                    CREATE TABLE study_note_tags (
                        noteId INTEGER NOT NULL,
                        tagId INTEGER NOT NULL,
                        PRIMARY KEY(noteId, tagId),
                        FOREIGN KEY(noteId) REFERENCES study_notes(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(tagId) REFERENCES study_tags(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_study_note_tags_noteId ON study_note_tags (noteId)")
                conn.execSQL("CREATE INDEX index_study_note_tags_tagId ON study_note_tags (tagId)")
                conn.execSQL(
                    """
                    CREATE TABLE study_sessions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        folderId INTEGER,
                        noteId INTEGER,
                        subject TEXT NOT NULL,
                        focusMinutes INTEGER NOT NULL,
                        startedAtEpochMillis INTEGER NOT NULL,
                        endedAtEpochMillis INTEGER,
                        completed INTEGER NOT NULL,
                        isReading INTEGER NOT NULL,
                        notes TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_study_sessions_dateIso ON study_sessions (dateIso)")
                conn.execSQL("CREATE INDEX index_study_sessions_folderId ON study_sessions (folderId)")
                conn.execSQL(
                    """
                    CREATE TABLE exam_countdowns (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        subject TEXT NOT NULL,
                        examDateIso TEXT NOT NULL,
                        targetStudyHours REAL,
                        notes TEXT NOT NULL,
                        folderId INTEGER
                    )
                    """.trimIndent()
                )
                conn.execSQL("CREATE INDEX index_exam_countdowns_examDateIso ON exam_countdowns (examDateIso)")
                conn.execSQL("CREATE INDEX index_exam_countdowns_folderId ON exam_countdowns (folderId)")
                conn.execSQL(
                    """
                    CREATE TABLE active_timers (
                        id TEXT NOT NULL PRIMARY KEY,
                        kind TEXT NOT NULL,
                        label TEXT NOT NULL,
                        durationSeconds INTEGER NOT NULL,
                        targetEndEpochMillis INTEGER NOT NULL,
                        pausedRemainingSeconds INTEGER,
                        isRunning INTEGER NOT NULL,
                        startedAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                conn.execSQL("INSERT INTO sleep_entries(dateIso, durationMinutes, source) VALUES ('2026-12-20', 450, 'MANUAL')")
                conn.execSQL("INSERT INTO workout_sessions(dateIso, title, startedAtEpochMillis, durationMinutes, notes, workoutType) VALUES ('2026-12-20', 'Ganzkörper', 1700000000000, 45, '', 'STRENGTH')")
                conn.execSQL("PRAGMA user_version = 1")
            } finally {
                conn.close()
            }

            val migratedDb = buildFitStudyDatabase(Room.databaseBuilder<FitStudyDatabase>(name = dbFile.absolutePath))
            try {
                val sleep = migratedDb.sleepDao().entriesForDate("2026-12-20").single()
                assertEquals(450, sleep.durationMinutes)
                assertEquals("NIGHT", sleep.entryType)

                val workout = migratedDb.workoutDao().sessionsForDate("2026-12-20").single()
                assertEquals(0, workout.burnedKcal)

                migratedDb.pantryDao().upsert(
                    PantryItemEntity(canonicalId = "de.dairy.magerquark", displayName = "Magerquark", amount = 500.0, unit = "GRAM")
                )
                migratedDb.shoppingListDao().insert(
                    ShoppingListItemEntity(canonicalId = "de.grain.haferflocken", displayName = "Haferflocken", amount = 500.0, unit = "GRAM", checked = false)
                )
                migratedDb.activeWorkoutDao().upsert(
                    ActiveWorkoutSessionEntity(
                        id = 1,
                        workoutType = "STRENGTH",
                        title = "Push",
                        startedAtEpochMillis = 1_700_000_000_000L,
                        accumulatedActiveSeconds = 120L,
                        pausedAtEpochMillis = null,
                        isActive = true
                    )
                )
                assertEquals(1, migratedDb.pantryDao().getAll().size)
                assertEquals(1, migratedDb.shoppingListDao().getAll().size)
                assertNotNull(migratedDb.activeWorkoutDao().getActive())
            } finally {
                migratedDb.close()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun backupManager_restoresLegacyV1PayloadIntoV2DatabaseWithoutLoss() = runTest {
        val db = createInMemoryDb()
        try {
            val storage = InMemoryStorage()
            val crypto = PassThroughCrypto()
            val clock = object : AppClock {
                override fun nowEpochMillis(): Long = 1_700_000_000_000L
                override fun today(): LocalDate = LocalDate(2026, 12, 21)
            }
            val manager = BackupManager(db, storage, crypto, clock)

            val legacyV1Json = """
                {
                  "manifest": {"schemaVersion": 1, "createdAtEpochMillis": 1700000000000, "appVersion": "1.0.0", "fileCount": 0},
                  "dbSnapshot": {
                    "sleepEntries": [{"id": 1, "dateIso": "2026-12-20", "durationMinutes": 460, "source": "MANUAL"}],
                    "workoutSessions": [{"id": 1, "dateIso": "2026-12-20", "title": "Legacy", "startedAtEpochMillis": 1700000000000, "durationMinutes": 40, "notes": "", "workoutType": "STRENGTH"}]
                  },
                  "privateFiles": []
                }
            """.trimIndent()
            val archive = crypto.encrypt(legacyV1Json.encodeToByteArray(), "geheim123")
            val result = manager.restoreEncryptedBackup("geheim123", archive)
            assertTrue(result is RestoreResult.Success, "Expected v1 backup restore to succeed, got $result")

            val sleep = db.sleepDao().entriesForDate("2026-12-20").single()
            assertEquals("NIGHT", sleep.entryType)
            assertEquals(460, sleep.durationMinutes)
            val workout = db.workoutDao().sessionsForDate("2026-12-20").single()
            assertEquals(0, workout.burnedKcal)

            // Verify v2 round-trip persists pantry & shopping items too.
            db.pantryDao().upsert(PantryItemEntity(canonicalId = "de.dairy.magerquark", displayName = "Magerquark", amount = 250.0, unit = "GRAM"))
            db.shoppingListDao().insert(ShoppingListItemEntity(canonicalId = null, displayName = "Beeren", amount = 200.0, unit = "GRAM", checked = false))
            val v2Archive = manager.exportEncryptedBackup("geheim123")
            db.backupDao().clearAllTablesInFkOrder()
            val v2Result = manager.restoreEncryptedBackup("geheim123", v2Archive)
            assertTrue(v2Result is RestoreResult.Success)
            assertEquals(BackupManager.CURRENT_SCHEMA_VERSION, (v2Result as RestoreResult.Success).manifest.schemaVersion)
            assertEquals(1, db.pantryDao().getAll().size)
            assertEquals(1, db.shoppingListDao().getAll().size)
        } finally {
            db.close()
        }
    }

    private class InMemoryStorage : FileStoragePort {
        private val data = mutableMapOf<Pair<PrivateFileCategory, String>, ByteArray>()
        override suspend fun saveBytes(category: PrivateFileCategory, fileName: String, bytes: ByteArray): String {
            data[category to fileName] = bytes.copyOf()
            return "${category.name.lowercase()}/$fileName"
        }
        override suspend fun readBytes(category: PrivateFileCategory, relativePath: String): ByteArray? =
            data[category to relativePath]?.copyOf()
        override suspend fun deleteFile(category: PrivateFileCategory, relativePath: String): Boolean =
            data.remove(category to relativePath) != null
        override suspend fun listFiles(category: PrivateFileCategory): List<String> =
            data.keys.filter { it.first == category }.map { it.second }
    }

    private class PassThroughCrypto : BackupCryptoPort {
        override suspend fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray =
            ("$passphrase::").encodeToByteArray() + plainBytes
        override suspend fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray {
            val prefix = "$passphrase::".encodeToByteArray()
            require(encryptedBytes.size >= prefix.size && encryptedBytes.copyOfRange(0, prefix.size).contentEquals(prefix)) {
                "Wrong password"
            }
            return encryptedBytes.copyOfRange(prefix.size, encryptedBytes.size)
        }
    }
}
