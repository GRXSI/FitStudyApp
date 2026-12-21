package com.fitstudy.shared.domain.backup

import com.fitstudy.shared.db.FitStudyDatabase
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object CsvJsonExporter {

    private const val NUTRITION_CSV_HEADER = "date,meal_name,kcal,protein_g,carbs_g,fat_g"
    private const val WORKOUTS_CSV_HEADER =
        "date,workout_type,duration_min,distance_km,exercise_name,reps,weight_kg"

    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    @Serializable
    private data class FullExportPayload(
        val schemaVersion: Int = BackupManager.CURRENT_SCHEMA_VERSION,
        val profile: UserProfileDto?,
        val nutrition: NutritionExportSection,
        val workouts: WorkoutsExportSection,
        val body: BodyExportSection,
        val sleep: SleepExportSection,
        val study: StudyExportSection,
        val activeTimers: List<ActiveTimerDto>
    )

    @Serializable
    private data class NutritionExportSection(
        val foodItems: List<FoodItemDto>,
        val mealLogs: List<MealLogDto>,
        val recipes: List<RecipeDto>,
        val recipeIngredients: List<RecipeIngredientDto>,
        val waterLogs: List<WaterLogDto>
    )

    @Serializable
    private data class WorkoutsExportSection(
        val exercises: List<ExerciseDto>,
        val sessions: List<WorkoutSessionDto>,
        val sets: List<WorkoutSetDto>,
        val recoveryChecks: List<RecoveryCheckDto>
    )

    @Serializable
    private data class BodyExportSection(
        val measurements: List<BodyMeasurementDto>,
        val progressPhotos: List<ProgressPhotoDto>
    )

    @Serializable
    private data class SleepExportSection(
        val entries: List<SleepEntryDto>
    )

    @Serializable
    private data class StudyExportSection(
        val folders: List<StudyFolderDto>,
        val notes: List<StudyNoteDto>,
        val tags: List<StudyTagDto>,
        val noteTagCrossRefs: List<StudyNoteTagCrossRefDto>,
        val sessions: List<StudySessionDto>,
        val examCountdowns: List<ExamCountdownDto>
    )

    suspend fun exportNutritionCsv(db: FitStudyDatabase): String {
        val meals = db.backupDao().getAllMealLogs()
        return buildString {
            append(NUTRITION_CSV_HEADER)
            append('\n')
            for (meal in meals) {
                append(csvRow(
                    meal.dateIso,
                    meal.displayName,
                    meal.kcal.toString(),
                    meal.proteinG.toString(),
                    meal.carbsG.toString(),
                    meal.fatG.toString()
                ))
                append('\n')
            }
        }
    }

    suspend fun exportWorkoutsCsv(db: FitStudyDatabase): String {
        val backupDao = db.backupDao()
        val sessions = backupDao.getAllWorkoutSessions()
        val setsBySessionId = backupDao.getAllWorkoutSets().groupBy { it.sessionId }
        val exerciseNamesById = backupDao.getAllExercises().associate { it.id to it.name }

        return buildString {
            append(WORKOUTS_CSV_HEADER)
            append('\n')
            for (session in sessions) {
                val sets = setsBySessionId[session.id].orEmpty()
                if (sets.isEmpty()) {
                    append(csvRow(
                        session.dateIso,
                        session.workoutType,
                        session.durationMinutes?.toString().orEmpty(),
                        session.distanceKm?.toString().orEmpty(),
                        "",
                        "",
                        ""
                    ))
                    append('\n')
                } else {
                    for (set in sets) {
                        val distance = set.distanceKm ?: session.distanceKm
                        append(csvRow(
                            session.dateIso,
                            session.workoutType,
                            session.durationMinutes?.toString().orEmpty(),
                            distance?.toString().orEmpty(),
                            exerciseNamesById[set.exerciseId].orEmpty(),
                            set.reps?.toString().orEmpty(),
                            set.weightKg?.toString().orEmpty()
                        ))
                        append('\n')
                    }
                }
            }
        }
    }

    suspend fun exportAllJson(db: FitStudyDatabase): String {
        val snapshot = db.backupDao().captureSnapshot().toBackupDbSnapshot()
        val payload = FullExportPayload(
            profile = snapshot.userProfiles.firstOrNull(),
            nutrition = NutritionExportSection(
                foodItems = snapshot.foodItems,
                mealLogs = snapshot.mealLogs,
                recipes = snapshot.recipes,
                recipeIngredients = snapshot.recipeIngredients,
                waterLogs = snapshot.waterLogs
            ),
            workouts = WorkoutsExportSection(
                exercises = snapshot.exercises,
                sessions = snapshot.workoutSessions,
                sets = snapshot.workoutSets,
                recoveryChecks = snapshot.recoveryChecks
            ),
            body = BodyExportSection(
                measurements = snapshot.bodyMeasurements,
                progressPhotos = snapshot.progressPhotos
            ),
            sleep = SleepExportSection(
                entries = snapshot.sleepEntries
            ),
            study = StudyExportSection(
                folders = snapshot.studyFolders,
                notes = snapshot.studyNotes,
                tags = snapshot.studyTags,
                noteTagCrossRefs = snapshot.studyNoteTagCrossRefs,
                sessions = snapshot.studySessions,
                examCountdowns = snapshot.examCountdowns
            ),
            activeTimers = snapshot.activeTimers
        )
        return prettyJson.encodeToString(FullExportPayload.serializer(), payload)
    }

    private fun csvRow(vararg fields: String): String =
        fields.joinToString(separator = ",") { escapeCsvField(it) }

    internal fun escapeCsvField(value: String): String {
        val needsQuoting = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuoting) return value
        return buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                if (ch == '"') append("\"\"") else append(ch)
            }
            append('"')
        }
    }
}
