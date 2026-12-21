package com.fitstudy.shared.domain.backup

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.ActiveTimerEntity
import com.fitstudy.shared.db.BodyMeasurementEntity
import com.fitstudy.shared.db.ExamCountdownEntity
import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.MealLogEntity
import com.fitstudy.shared.db.ProgressPhotoEntity
import com.fitstudy.shared.db.RecipeEntity
import com.fitstudy.shared.db.RecipeIngredientEntity
import com.fitstudy.shared.db.RecoveryCheckEntity
import com.fitstudy.shared.db.SleepEntryEntity
import com.fitstudy.shared.db.StudyFolderEntity
import com.fitstudy.shared.db.StudyNoteEntity
import com.fitstudy.shared.db.StudySessionEntity
import com.fitstudy.shared.db.UserProfileEntity
import com.fitstudy.shared.db.WaterLogEntity
import com.fitstudy.shared.db.WorkoutSessionEntity
import com.fitstudy.shared.db.WorkoutSetEntity
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.security.AppLockController
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.PrivateFileCategory
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupAndExportTest {

    private class FakeAppClock(
        var nowMillis: Long = 1_700_000_000_000L,
        var currentDate: LocalDate = LocalDate(2026, 12, 21)
    ) : AppClock {
        override fun nowEpochMillis(): Long = nowMillis
        override fun today(): LocalDate = currentDate
    }

    private class InMemoryFileStorage : FileStoragePort {
        private val files = mutableMapOf<PrivateFileCategory, MutableMap<String, ByteArray>>()

        override suspend fun saveBytes(
            category: PrivateFileCategory,
            fileName: String,
            bytes: ByteArray
        ): String {
            val safe = AppLockController.sanitizeFileName(fileName)
            files.getOrPut(category) { mutableMapOf() }[safe] = bytes.copyOf()
            return safe
        }

        override suspend fun readBytes(category: PrivateFileCategory, relativePath: String): ByteArray? {
            val safe = AppLockController.sanitizeFileName(relativePath)
            return files[category]?.get(safe)?.copyOf()
        }

        override suspend fun deleteFile(category: PrivateFileCategory, relativePath: String): Boolean {
            val safe = AppLockController.sanitizeFileName(relativePath)
            return files[category]?.remove(safe) != null
        }

        override suspend fun listFiles(category: PrivateFileCategory): List<String> =
            files[category]?.keys?.sorted().orEmpty()
    }

    private class JvmAesGcmTestCrypto : BackupCryptoPort {
        private val random = SecureRandom()

        override suspend fun encrypt(plainBytes: ByteArray, passphrase: String): ByteArray {
            val key = deriveKey(passphrase)
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            return iv + cipher.doFinal(plainBytes)
        }

        override suspend fun decrypt(encryptedBytes: ByteArray, passphrase: String): ByteArray {
            require(encryptedBytes.size >= 12 + 16) { "Archive too short" }
            val iv = encryptedBytes.copyOfRange(0, 12)
            val body = encryptedBytes.copyOfRange(12, encryptedBytes.size)
            val key = deriveKey(passphrase)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return cipher.doFinal(body)
        }

        private fun deriveKey(passphrase: String): SecretKeySpec {
            val digest = MessageDigest.getInstance("SHA-256").digest(passphrase.toByteArray(Charsets.UTF_8))
            return SecretKeySpec(digest, "AES")
        }
    }

    @Test
    fun backupManager_roundTripsDataAndPreservesLiveDbOnWrongPassword() = runTest {
        val clock = FakeAppClock(nowMillis = 1_766_312_000_000L, currentDate = LocalDate(2026, 12, 21))
        val storage = InMemoryFileStorage()
        val crypto = JvmAesGcmTestCrypto()
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())

        try {
            val manager = BackupManager(db = db, storage = storage, crypto = crypto, clock = clock)

            // Populate profile and all major tables including FK-linked rows & tags cross-refs
            db.userProfileDao().upsert(
                UserProfileEntity(
                    id = 1,
                    birthDateIso = "2000-05-14",
                    sex = "MALE",
                    heightCm = 182.0,
                    weightKg = 78.5,
                    activityLevel = "MODERATE",
                    goal = "MAINTAIN",
                    weeklyTrainingTarget = 4,
                    sleepTargetHours = 8.0,
                    lockMode = "BODY_ONLY"
                )
            )
            val foodId = db.foodDao().insert(
                FoodItemEntity(
                    canonicalId = "food_oats",
                    barcode = "4001234567890",
                    name = "Haferflocken",
                    kcalPer100g = 370,
                    proteinPer100g = 13.5,
                    carbsPer100g = 58.7,
                    fatPer100g = 7.0,
                    sourceAttribution = "LOCAL_SEED"
                )
            )
            val recipeId = db.recipeDao().insertRecipe(
                RecipeEntity(
                    name = "Overnight Oats",
                    servings = 2,
                    notes = "Mit Beeren",
                    createdAtEpochMillis = clock.nowMillis
                )
            )
            db.recipeDao().insertIngredients(
                listOf(
                    RecipeIngredientEntity(
                        recipeId = recipeId,
                        foodItemId = foodId,
                        amount = 80.0,
                        unit = "g",
                        gramsResolved = 80.0
                    )
                )
            )
            db.mealLogDao().insert(
                MealLogEntity(
                    dateIso = "2026-12-21",
                    mealSlot = "BREAKFAST",
                    foodItemId = foodId,
                    recipeId = recipeId,
                    displayName = "Haferbrei",
                    amount = 80.0,
                    unit = "g",
                    gramsResolved = 80.0,
                    kcal = 296,
                    proteinG = 10.8,
                    carbsG = 47.0,
                    fatG = 5.6,
                    loggedAtEpochMillis = clock.nowMillis
                )
            )
            db.waterDao().insert(
                WaterLogEntity(
                    dateIso = "2026-12-21",
                    amountMl = 750,
                    loggedAtEpochMillis = clock.nowMillis
                )
            )
            val exerciseId = db.exerciseDao().insert(
                ExerciseEntity(
                    canonicalId = "ex_squat",
                    name = "Kniebeuge",
                    category = "STRENGTH",
                    primaryMuscle = "QUADS",
                    equipment = "BARBELL",
                    instructions = "Tief und kontrolliert",
                    isCustom = false,
                    isFavorite = true
                )
            )
            val sessionId = db.workoutDao().insertSessionWithSets(
                WorkoutSessionEntity(
                    dateIso = "2026-12-21",
                    title = "Beintag",
                    startedAtEpochMillis = clock.nowMillis,
                    durationMinutes = 60,
                    workoutType = "STRENGTH"
                ),
                listOf(
                    WorkoutSetEntity(
                        sessionId = 0L,
                        exerciseId = exerciseId,
                        setOrder = 1,
                        weightKg = 100.0,
                        reps = 5,
                        rpe = 8.0,
                        isWarmup = false,
                        completed = true
                    )
                )
            )
            db.recoveryDao().insert(
                RecoveryCheckEntity(
                    dateIso = "2026-12-21",
                    soreness = 2,
                    energy = 4,
                    stress = 2,
                    sleepQuality = 4,
                    notes = "Gut erholt",
                    createdAtEpochMillis = clock.nowMillis
                )
            )
            db.bodyMeasurementDao().insert(
                BodyMeasurementEntity(
                    dateIso = "2026-12-21",
                    weightKg = 78.5,
                    bodyFatPercent = 14.2,
                    waistCm = 81.0
                )
            )
            val photoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x10, 0x20, 0x30)
            val photoPath = storage.saveBytes(
                PrivateFileCategory.PROGRESS_PHOTOS,
                "photo_front_20261221.jpg",
                photoBytes
            )
            db.progressPhotoDao().insert(
                ProgressPhotoEntity(
                    dateIso = "2026-12-21",
                    relativePath = photoPath,
                    pose = "FRONT",
                    notes = "Check-in",
                    createdAtEpochMillis = clock.nowMillis
                )
            )
            db.sleepDao().insert(
                SleepEntryEntity(
                    dateIso = "2026-12-21",
                    durationMinutes = 470,
                    source = "MANUAL"
                )
            )
            val attachmentBytes = "PDF-DUMMY-BYTES".encodeToByteArray()
            val attachmentPath = storage.saveBytes(
                PrivateFileCategory.STUDY_ATTACHMENTS,
                "skript_algorithmen.pdf",
                attachmentBytes
            )
            val folderId = db.studyFolderDao().insert(
                StudyFolderEntity(
                    name = "Algorithmen",
                    sortOrder = 1,
                    createdAtEpochMillis = clock.nowMillis
                )
            )
            val noteId = db.studyNoteDao().upsertNoteWithTags(
                StudyNoteEntity(
                    folderId = folderId,
                    title = "Dijkstra Notiz",
                    contentMarkdown = "Prioritätswarteschlange O((V+E) log V)",
                    tagsCsv = "Graphen, Klausur",
                    attachmentPath = attachmentPath,
                    updatedAtEpochMillis = clock.nowMillis,
                    createdAtEpochMillis = clock.nowMillis
                ),
                normalizedTags = listOf("Graphen", "Klausur")
            )
            db.studySessionDao().insert(
                StudySessionEntity(
                    dateIso = "2026-12-21",
                    folderId = folderId,
                    noteId = noteId,
                    subject = "Algorithmen",
                    focusMinutes = 50,
                    startedAtEpochMillis = clock.nowMillis,
                    endedAtEpochMillis = clock.nowMillis + 3_000_000L,
                    completed = true,
                    isReading = false,
                    notes = "Blatt 4"
                )
            )
            db.examCountdownDao().insert(
                ExamCountdownEntity(
                    title = "Algorithmen Klausur",
                    subject = "Algorithmen",
                    examDateIso = "2027-01-20",
                    targetStudyHours = 25.0,
                    folderId = folderId
                )
            )
            db.activeTimerDao().upsert(
                ActiveTimerEntity(
                    id = "active_timer",
                    kind = "STUDY_POMODORO_FOCUS",
                    label = "Fokus",
                    durationSeconds = 1500,
                    targetEndEpochMillis = clock.nowMillis + 1_500_000L,
                    pausedRemainingSeconds = 1200,
                    isRunning = false,
                    startedAtEpochMillis = clock.nowMillis
                )
            )

            // Export encrypted backup
            val archiveBytes = manager.exportEncryptedBackup("geheim123")
            assertTrue(archiveBytes.isNotEmpty())

            // Wrong password MUST fail and leave live DB + files untouched
            val wrongPwResult = manager.restoreEncryptedBackup("falsch", archiveBytes)
            assertIs<RestoreResult.Failed>(wrongPwResult)
            assertEquals(750, db.waterDao().totalForDate("2026-12-21"))
            assertContentEquals(photoBytes, storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, photoPath))

            // Corrupted bytes MUST fail and leave live DB + files untouched
            val corrupted = archiveBytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
            val corruptResult = manager.restoreEncryptedBackup("geheim123", corrupted)
            assertIs<RestoreResult.Failed>(corruptResult)
            assertEquals(750, db.waterDao().totalForDate("2026-12-21"))
            assertContentEquals(photoBytes, storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, photoPath))

            // Modify/clear live DB and private storage, including an obsolete photo
            db.backupDao().clearAllTablesInFkOrder()
            storage.deleteFile(PrivateFileCategory.PROGRESS_PHOTOS, photoPath)
            storage.deleteFile(PrivateFileCategory.STUDY_ATTACHMENTS, attachmentPath)
            val obsoletePhoto = storage.saveBytes(
                PrivateFileCategory.PROGRESS_PHOTOS,
                "obsolete_temp.jpg",
                byteArrayOf(9, 9, 9)
            )
            db.waterDao().insert(
                WaterLogEntity(
                    dateIso = "2026-12-21",
                    amountMl = 100,
                    loggedAtEpochMillis = clock.nowMillis
                )
            )
            assertEquals(100, db.waterDao().totalForDate("2026-12-21"))
            assertNull(db.userProfileDao().getProfile())

            // Restore with valid password
            val restoreResult = manager.restoreEncryptedBackup("geheim123", archiveBytes)
            val success = assertIs<RestoreResult.Success>(restoreResult)
            assertEquals(BackupManager.CURRENT_SCHEMA_VERSION, success.manifest.schemaVersion)
            assertEquals(2, success.manifest.fileCount)
            assertEquals(clock.nowMillis, success.manifest.createdAtEpochMillis)

            // Verify all restored data
            assertEquals(750, db.waterDao().totalForDate("2026-12-21"))
            val restoredProfile = assertNotNull(db.userProfileDao().getProfile())
            assertEquals(182.0, restoredProfile.heightCm)
            assertEquals("BODY_ONLY", restoredProfile.lockMode)

            assertEquals(1, db.foodDao().count())
            assertEquals(1, db.recipeDao().getAll().size)
            assertEquals(1, db.recipeDao().ingredientsForRecipe(recipeId).size)
            assertEquals(1, db.mealLogDao().entriesForDate("2026-12-21").size)
            assertEquals(1, db.exerciseDao().count())
            assertEquals(1, db.workoutDao().setsForSession(sessionId).size)
            assertEquals(1, db.recoveryDao().checksForDate("2026-12-21").size)
            assertEquals(1, db.bodyMeasurementDao().getAll().size)
            assertEquals(1, db.progressPhotoDao().getAll().size)
            assertEquals(470, db.sleepDao().entriesForDate("2026-12-21").single().durationMinutes)
            assertEquals(1, db.studyFolderDao().getAll().size)
            val restoredNote = assertNotNull(db.studyNoteDao().getById(noteId))
            assertEquals("Dijkstra Notiz", restoredNote.title)
            assertEquals(listOf("Graphen", "Klausur"), db.studyTagDao().tagsForNote(noteId).map { it.name })
            assertTrue(db.searchDao().search("Dijkstra").any { it.entityType == "STUDY_NOTE" && it.entityId == noteId })
            assertEquals(50, db.studySessionDao().totalMinutesForDate("2026-12-21"))
            assertEquals(1, db.examCountdownDao().getAll().size)
            assertEquals(1200, db.activeTimerDao().getById("active_timer")?.pausedRemainingSeconds)

            // Verify private files restored and obsolete file cleaned up
            assertContentEquals(photoBytes, storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, photoPath))
            assertContentEquals(attachmentBytes, storage.readBytes(PrivateFileCategory.STUDY_ATTACHMENTS, attachmentPath))
            assertNull(storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, obsoletePhoto))
        } finally {
            db.close()
        }
    }

    @Test
    fun backupManager_rejectsShortPasswordAndUnsafePayloadsWithoutTouchingLiveState() = runTest {
        val clock = FakeAppClock(nowMillis = 1_766_312_000_000L, currentDate = LocalDate(2026, 12, 21))
        val storage = InMemoryFileStorage()
        val crypto = JvmAesGcmTestCrypto()
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())

        try {
            val manager = BackupManager(db = db, storage = storage, crypto = crypto, clock = clock)

            assertFailsWith<IllegalArgumentException> {
                manager.exportEncryptedBackup("12345")
            }

            db.waterDao().insert(
                WaterLogEntity(
                    dateIso = "2026-12-21",
                    amountMl = 500,
                    loggedAtEpochMillis = clock.nowMillis
                )
            )
            storage.saveBytes(PrivateFileCategory.PROGRESS_PHOTOS, "existing.jpg", byteArrayOf(1, 2, 3))

            // Unsupported schema version
            val futureSchemaPayload = """
                {
                  "manifest": { "schemaVersion": 99, "createdAtEpochMillis": 1000, "appVersion": "9.0.0", "fileCount": 0 },
                  "dbSnapshot": {},
                  "privateFiles": []
                }
            """.trimIndent().encodeToByteArray()
            val futureArchive = crypto.encrypt(futureSchemaPayload, "geheim123")
            assertIs<RestoreResult.Failed>(manager.restoreEncryptedBackup("geheim123", futureArchive))
            assertEquals(500, db.waterDao().totalForDate("2026-12-21"))

            // Path traversal filename inside encrypted payload
            @OptIn(ExperimentalEncodingApi::class)
            val encoded = Base64.encode(byteArrayOf(7, 8, 9))
            val traversalPayload = """
                {
                  "manifest": { "schemaVersion": 1, "createdAtEpochMillis": 1000, "appVersion": "1.0.0", "fileCount": 1 },
                  "dbSnapshot": {},
                  "privateFiles": [
                    { "category": "PROGRESS_PHOTOS", "fileName": "../evil.jpg", "contentBase64": "$encoded" }
                  ]
                }
            """.trimIndent().encodeToByteArray()
            val traversalArchive = crypto.encrypt(traversalPayload, "geheim123")
            assertIs<RestoreResult.Failed>(manager.restoreEncryptedBackup("geheim123", traversalArchive))
            assertEquals(500, db.waterDao().totalForDate("2026-12-21"))
            assertEquals(listOf("existing.jpg"), storage.listFiles(PrivateFileCategory.PROGRESS_PHOTOS))
        } finally {
            db.close()
        }
    }

    @Test
    fun csvExporter_producesValidHeaderAndRows() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            db.userProfileDao().upsert(
                UserProfileEntity(
                    id = 1,
                    birthDateIso = "1999-03-10",
                    sex = "FEMALE",
                    heightCm = 168.0,
                    weightKg = 62.0,
                    activityLevel = "ACTIVE",
                    goal = "CUT",
                    weeklyTrainingTarget = 4,
                    sleepTargetHours = 7.5
                )
            )
            db.mealLogDao().insert(
                MealLogEntity(
                    dateIso = "2026-12-20",
                    mealSlot = "BREAKFAST",
                    displayName = "Haferbrei \"Power\", mit Beeren",
                    amount = 100.0,
                    unit = "g",
                    gramsResolved = 100.0,
                    kcal = 410,
                    proteinG = 16.5,
                    carbsG = 60.0,
                    fatG = 9.5,
                    loggedAtEpochMillis = 1_700_000_000_000L
                )
            )
            db.mealLogDao().insert(
                MealLogEntity(
                    dateIso = "2026-12-21",
                    mealSlot = "LUNCH",
                    displayName = "Reis mit Hähnchen",
                    amount = 250.0,
                    unit = "g",
                    gramsResolved = 250.0,
                    kcal = 520,
                    proteinG = 42.0,
                    carbsG = 65.0,
                    fatG = 8.0,
                    loggedAtEpochMillis = 1_700_000_100_000L
                )
            )

            val squatId = db.exerciseDao().insert(
                ExerciseEntity(
                    canonicalId = "ex_squat",
                    name = "Kniebeuge, Langhantel",
                    category = "STRENGTH",
                    primaryMuscle = "QUADS",
                    equipment = "BARBELL",
                    instructions = "Rücken gerade"
                )
            )
            db.workoutDao().insertSessionWithSets(
                WorkoutSessionEntity(
                    dateIso = "2026-12-20",
                    title = "Beintag",
                    startedAtEpochMillis = 1_700_000_000_000L,
                    durationMinutes = 55,
                    workoutType = "STRENGTH"
                ),
                listOf(
                    WorkoutSetEntity(
                        sessionId = 0L,
                        exerciseId = squatId,
                        setOrder = 1,
                        weightKg = 80.0,
                        reps = 8
                    )
                )
            )
            db.workoutDao().insertSessionWithSets(
                WorkoutSessionEntity(
                    dateIso = "2026-12-21",
                    title = "Morgenlauf",
                    startedAtEpochMillis = 1_700_000_200_000L,
                    durationMinutes = 35,
                    workoutType = "RUNNING",
                    distanceKm = 6.2
                ),
                emptyList()
            )
            db.bodyMeasurementDao().insert(
                BodyMeasurementEntity(dateIso = "2026-12-21", weightKg = 62.0)
            )
            db.sleepDao().insert(
                SleepEntryEntity(dateIso = "2026-12-21", durationMinutes = 450)
            )
            db.studyFolderDao().insert(
                StudyFolderEntity(name = "Statistik", createdAtEpochMillis = 1_700_000_000_000L)
            )

            val nutritionCsv = CsvJsonExporter.exportNutritionCsv(db)
            assertTrue(
                nutritionCsv.startsWith("date,meal_name,kcal,protein_g,carbs_g,fat_g\n"),
                "Unexpected nutrition CSV header:\n$nutritionCsv"
            )
            val nutritionLines = nutritionCsv.trimEnd().lines()
            assertEquals(3, nutritionLines.size)
            assertEquals(
                """2026-12-20,"Haferbrei ""Power"", mit Beeren",410,16.5,60.0,9.5""",
                nutritionLines[1]
            )
            assertEquals(
                "2026-12-21,Reis mit Hähnchen,520,42.0,65.0,8.0",
                nutritionLines[2]
            )

            val workoutsCsv = CsvJsonExporter.exportWorkoutsCsv(db)
            assertTrue(
                workoutsCsv.startsWith("date,workout_type,duration_min,distance_km,exercise_name,reps,weight_kg\n"),
                "Unexpected workouts CSV header:\n$workoutsCsv"
            )
            val workoutLines = workoutsCsv.trimEnd().lines()
            assertEquals(3, workoutLines.size)
            assertEquals(
                """2026-12-20,STRENGTH,55,,"Kniebeuge, Langhantel",8,80.0""",
                workoutLines[1]
            )
            assertEquals(
                "2026-12-21,RUNNING,35,6.2,,,",
                workoutLines[2]
            )

            val jsonString = CsvJsonExporter.exportAllJson(db)
            val root = Json.parseToJsonElement(jsonString).jsonObject
            assertTrue(root.containsKey("profile"))
            assertTrue(root.containsKey("nutrition"))
            assertTrue(root.containsKey("workouts"))
            assertTrue(root.containsKey("body"))
            assertTrue(root.containsKey("sleep"))
            assertTrue(root.containsKey("study"))
        } finally {
            db.close()
        }
    }

    @Test
    fun backupManager_sortsNestedStudyFoldersTopologicallyAndRejectsCyclesAndOrphans() = runTest {
        val clock = FakeAppClock(nowMillis = 1_766_312_000_000L, currentDate = LocalDate(2026, 12, 21))
        val storage = InMemoryFileStorage()
        val crypto = JvmAesGcmTestCrypto()
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())

        try {
            val manager = BackupManager(db = db, storage = storage, crypto = crypto, clock = clock)

            // Seed existing live DB entry so failed restores prove DB stays untouched
            db.waterDao().insert(
                WaterLogEntity(dateIso = "2026-12-21", amountMl = 600, loggedAtEpochMillis = clock.nowMillis)
            )

            // Cyclic folder snapshot (1 -> 2, 2 -> 1) MUST fail before mutating live DB
            val cyclicPayload = """
                {
                  "manifest": { "schemaVersion": 1, "createdAtEpochMillis": 1000, "appVersion": "1.0.0", "fileCount": 0 },
                  "dbSnapshot": {
                    "studyFolders": [
                      { "id": 1, "parentFolderId": 2, "name": "A", "sortOrder": 0, "createdAtEpochMillis": 1000 },
                      { "id": 2, "parentFolderId": 1, "name": "B", "sortOrder": 1, "createdAtEpochMillis": 1000 }
                    ]
                  },
                  "privateFiles": []
                }
            """.trimIndent().encodeToByteArray()
            val cyclicArchive = crypto.encrypt(cyclicPayload, "geheim123")
            assertIs<RestoreResult.Failed>(manager.restoreEncryptedBackup("geheim123", cyclicArchive))
            assertEquals(600, db.waterDao().totalForDate("2026-12-21"))

            // Self-referencing folder (1 -> 1) MUST fail before mutating live DB
            val selfCyclePayload = """
                {
                  "manifest": { "schemaVersion": 1, "createdAtEpochMillis": 1000, "appVersion": "1.0.0", "fileCount": 0 },
                  "dbSnapshot": {
                    "studyFolders": [
                      { "id": 1, "parentFolderId": 1, "name": "Self", "sortOrder": 0, "createdAtEpochMillis": 1000 }
                    ]
                  },
                  "privateFiles": []
                }
            """.trimIndent().encodeToByteArray()
            val selfCycleArchive = crypto.encrypt(selfCyclePayload, "geheim123")
            assertIs<RestoreResult.Failed>(manager.restoreEncryptedBackup("geheim123", selfCycleArchive))
            assertEquals(600, db.waterDao().totalForDate("2026-12-21"))

            // Orphan parentFolderId (1 -> 999) MUST fail before mutating live DB
            val orphanPayload = """
                {
                  "manifest": { "schemaVersion": 1, "createdAtEpochMillis": 1000, "appVersion": "1.0.0", "fileCount": 0 },
                  "dbSnapshot": {
                    "studyFolders": [
                      { "id": 1, "parentFolderId": 999, "name": "Orphan", "sortOrder": 0, "createdAtEpochMillis": 1000 }
                    ]
                  },
                  "privateFiles": []
                }
            """.trimIndent().encodeToByteArray()
            val orphanArchive = crypto.encrypt(orphanPayload, "geheim123")
            assertIs<RestoreResult.Failed>(manager.restoreEncryptedBackup("geheim123", orphanArchive))
            assertEquals(600, db.waterDao().totalForDate("2026-12-21"))

            // Valid nested snapshot where child id (1) < parent id (2) and grandchild id (3) -> 1
            val nestedPayload = """
                {
                  "manifest": { "schemaVersion": 1, "createdAtEpochMillis": 1000, "appVersion": "1.0.0", "fileCount": 0 },
                  "dbSnapshot": {
                    "studyFolders": [
                      { "id": 1, "parentFolderId": 2, "name": "Algorithmen", "sortOrder": 1, "createdAtEpochMillis": 1000 },
                      { "id": 3, "parentFolderId": 1, "name": "Graphen", "sortOrder": 2, "createdAtEpochMillis": 1000 },
                      { "id": 2, "parentFolderId": null, "name": "Informatik", "sortOrder": 0, "createdAtEpochMillis": 1000 }
                    ],
                    "studyNotes": [
                      { "id": 10, "folderId": 1, "title": "BFS", "contentMarkdown": "Queue", "tagsCsv": "", "updatedAtEpochMillis": 1000, "createdAtEpochMillis": 1000 }
                    ]
                  },
                  "privateFiles": []
                }
            """.trimIndent().encodeToByteArray()
            val nestedArchive = crypto.encrypt(nestedPayload, "geheim123")
            assertIs<RestoreResult.Success>(manager.restoreEncryptedBackup("geheim123", nestedArchive))
            assertEquals(0, db.waterDao().totalForDate("2026-12-21"))
            assertEquals(2L, db.studyFolderDao().getById(1)?.parentFolderId)
            assertNull(db.studyFolderDao().getById(2)?.parentFolderId)
            assertEquals(1L, db.studyFolderDao().getById(3)?.parentFolderId)
            assertEquals("BFS", db.studyNoteDao().getById(10)?.title)
        } finally {
            db.close()
        }
    }

    @Test
    @OptIn(ExperimentalEncodingApi::class)
    fun backupManager_rollsBackOverwrittenAndNewFilesWhenDbTransactionFailsAndReportsRollbackFailure() = runTest {
        val clock = FakeAppClock(nowMillis = 1_766_312_000_000L, currentDate = LocalDate(2026, 12, 21))
        val storage = InMemoryFileStorage()
        val crypto = JvmAesGcmTestCrypto()
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())

        try {
            val manager = BackupManager(db = db, storage = storage, crypto = crypto, clock = clock)

            // Seed live DB and existing private photo
            db.waterDao().insert(
                WaterLogEntity(dateIso = "2026-12-21", amountMl = 750, loggedAtEpochMillis = clock.nowMillis)
            )
            val originalBytes = byteArrayOf(1, 2, 3, 4)
            val overwrittenBytes = byteArrayOf(9, 8, 7, 6)
            val newFileBytes = byteArrayOf(5, 5, 5)
            storage.saveBytes(PrivateFileCategory.PROGRESS_PHOTOS, "existing.jpg", originalBytes)

            val overwrittenBase64 = Base64.encode(overwrittenBytes)
            val newBase64 = Base64.encode(newFileBytes)

            // Valid schemaVersion=1 backup with an invalid FK reference in workoutSets (sessionId=999, exerciseId=999)
            val brokenFkPayload = """
                {
                  "manifest": { "schemaVersion": 1, "createdAtEpochMillis": 1000, "appVersion": "1.0.0", "fileCount": 2 },
                  "dbSnapshot": {
                    "waterLogs": [
                      { "id": 1, "dateIso": "2026-12-21", "amountMl": 100, "loggedAtEpochMillis": 1000 }
                    ],
                    "workoutSets": [
                      { "id": 1, "sessionId": 999, "exerciseId": 999, "setOrder": 1, "weightKg": 50.0, "reps": 10 }
                    ]
                  },
                  "privateFiles": [
                    { "category": "PROGRESS_PHOTOS", "fileName": "existing.jpg", "contentBase64": "$overwrittenBase64" },
                    { "category": "PROGRESS_PHOTOS", "fileName": "new_staged.jpg", "contentBase64": "$newBase64" }
                  ]
                }
            """.trimIndent().encodeToByteArray()
            val brokenFkArchive = crypto.encrypt(brokenFkPayload, "geheim123")

            val result = manager.restoreEncryptedBackup("geheim123", brokenFkArchive)
            val failed = assertIs<RestoreResult.Failed>(result)
            assertTrue(
                failed.reason.contains("Datenbestand unverändert"),
                "Expected clean rollback message, got: ${failed.reason}"
            )
            // DB rolled back cleanly
            assertEquals(750, db.waterDao().totalForDate("2026-12-21"))
            // Existing overwritten file restored to original bytes and newly staged file removed
            assertContentEquals(originalBytes, storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, "existing.jpg"))
            assertNull(storage.readBytes(PrivateFileCategory.PROGRESS_PHOTOS, "new_staged.jpg"))

            // Now simulate a rollback failure when deleting the newly created file during rollback
            val failingRollbackStorage = object : FileStoragePort by storage {
                override suspend fun deleteFile(
                    category: PrivateFileCategory,
                    relativePath: String
                ): Boolean {
                    throw IllegalStateException("Disk read-only during rollback")
                }
            }
            val managerWithFailingRollback = BackupManager(
                db = db,
                storage = failingRollbackStorage,
                crypto = crypto,
                clock = clock
            )
            val partialRollbackResult = assertIs<RestoreResult.Failed>(
                managerWithFailingRollback.restoreEncryptedBackup("geheim123", brokenFkArchive)
            )
            assertTrue(
                partialRollbackResult.reason.contains("unvollständigem Datei-Rollback"),
                "Expected partial rollback warning, got: ${partialRollbackResult.reason}"
            )
            assertFalse(
                partialRollbackResult.reason.contains("Datenbestand unverändert"),
                "Must not claim state is unchanged when file rollback failed: ${partialRollbackResult.reason}"
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun csvExporter_neutralizesFormulaInjectionWithoutManglingNegativeNumbers() = runTest {
        assertEquals("'=SUM(A1:A2)", CsvJsonExporter.escapeCsvField("=SUM(A1:A2)"))
        assertEquals("'+1+1", CsvJsonExporter.escapeCsvField("+1+1"))
        assertEquals("'-cmd", CsvJsonExporter.escapeCsvField("-cmd"))
        assertEquals("\"'@SUM(1,2)\"", CsvJsonExporter.escapeCsvField("@SUM(1,2)"))
        assertEquals("'\t=1+1", CsvJsonExporter.escapeCsvField("\t=1+1"))
        assertEquals("\"'\r=1+1\"", CsvJsonExporter.escapeCsvField("\r=1+1"))
        assertEquals("\"'=1+1,\"\"x\"\"\"", CsvJsonExporter.escapeCsvField("=1+1,\"x\""))
        assertEquals("-12.5", CsvJsonExporter.numericCsvField(-12.5))
        assertEquals("", CsvJsonExporter.numericCsvField(null))

        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            db.mealLogDao().insert(
                MealLogEntity(
                    dateIso = "2026-12-21",
                    mealSlot = "SNACK",
                    displayName = "=HYPERLINK(\"https://evil.example\",\"Click\")",
                    amount = 100.0,
                    unit = "g",
                    gramsResolved = 100.0,
                    kcal = 150,
                    proteinG = 5.0,
                    carbsG = 20.0,
                    fatG = 5.0,
                    loggedAtEpochMillis = 1_700_000_000_000L
                )
            )
            val lines = CsvJsonExporter.exportNutritionCsv(db).trimEnd().lines()
            assertEquals(
                """2026-12-21,"'=HYPERLINK(""https://evil.example"",""Click"")",150,5.0,20.0,5.0""",
                lines[1]
            )
        } finally {
            db.close()
        }
    }
}
