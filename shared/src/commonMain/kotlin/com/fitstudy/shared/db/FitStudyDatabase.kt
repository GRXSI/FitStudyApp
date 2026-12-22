package com.fitstudy.shared.db

import androidx.room.ColumnInfo
import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.room.useReaderConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

// --- Entities ---

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 1,
    val birthDateIso: String,
    val sex: String,
    val heightCm: Double,
    val weightKg: Double,
    val activityLevel: String,
    val goal: String,
    val weeklyTrainingTarget: Int,
    val sleepTargetHours: Double,
    val lockMode: String = "OFF",
    @ColumnInfo(defaultValue = "NULL") val adaptiveKcalOverride: Int? = null,
    @ColumnInfo(defaultValue = "NULL") val activeProgramId: String? = null,
    @ColumnInfo(defaultValue = "0") val activeProgramNextDayIndex: Int = 0
)

@Entity(
    tableName = "food_items",
    indices = [
        Index(value = ["canonicalId"], unique = true),
        Index(value = ["barcode"])
    ]
)
data class FoodItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val canonicalId: String? = null,
    val barcode: String? = null,
    val name: String,
    val kcalPer100g: Int,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val gramsPerPiece: Double? = null,
    val densityGPerMl: Double = 1.0,
    val sourceAttribution: String
)

@Entity(
    tableName = "meal_logs",
    indices = [
        Index(value = ["dateIso"]),
        Index(value = ["foodItemId"]),
        Index(value = ["recipeId"])
    ]
)
data class MealLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val mealSlot: String,
    val foodItemId: Long? = null,
    val recipeId: Long? = null,
    val displayName: String,
    val amount: Double,
    val unit: String,
    val gramsResolved: Double,
    val kcal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val loggedAtEpochMillis: Long
)

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val servings: Int = 1,
    val notes: String = "",
    val createdAtEpochMillis: Long,
    @ColumnInfo(defaultValue = "'DACH'") val cuisineTag: String = "DACH",
    @ColumnInfo(defaultValue = "''") val dietTagsCsv: String = "",
    @ColumnInfo(defaultValue = "15") val prepMinutes: Int = 15
)

@Entity(
    tableName = "recipe_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = FoodItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["foodItemId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["recipeId"]),
        Index(value = ["foodItemId"])
    ]
)
data class RecipeIngredientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: Long,
    val foodItemId: Long,
    val amount: Double,
    val unit: String,
    val gramsResolved: Double
)

@Entity(
    tableName = "water_logs",
    indices = [Index(value = ["dateIso"])]
)
data class WaterLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val amountMl: Int,
    val loggedAtEpochMillis: Long
)

@Entity(
    tableName = "exercises",
    indices = [
        Index(value = ["canonicalId"], unique = true),
        Index(value = ["category"])
    ]
)
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val canonicalId: String? = null,
    val name: String,
    val category: String,
    val primaryMuscle: String,
    val equipment: String,
    val instructions: String,
    val isCustom: Boolean = false,
    val isFavorite: Boolean = false
)

@Entity(
    tableName = "workout_sessions",
    indices = [
        Index(value = ["dateIso"]),
        Index(value = ["externalSource", "externalSyncId"])
    ]
)
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val title: String,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long? = null,
    val durationMinutes: Int? = null,
    val notes: String = "",
    val externalSource: String? = null,
    val externalSyncId: String? = null,
    val workoutType: String = "STRENGTH",
    val distanceKm: Double? = null,
    @ColumnInfo(defaultValue = "0") val burnedKcal: Int = 0
)

@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["exerciseId"])
    ]
)
data class WorkoutSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: Long,
    val setOrder: Int,
    val weightKg: Double? = null,
    val reps: Int? = null,
    val distanceKm: Double? = null,
    val durationSeconds: Int? = null,
    val rpe: Double? = null,
    val isWarmup: Boolean = false,
    val completed: Boolean = true
)

@Entity(
    tableName = "recovery_checks",
    indices = [Index(value = ["dateIso"])]
)
data class RecoveryCheckEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val soreness: Int,
    val energy: Int,
    val stress: Int,
    val sleepQuality: Int,
    val notes: String = "",
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "body_measurements",
    indices = [
        Index(value = ["dateIso"]),
        Index(value = ["externalSource", "externalSyncId"])
    ]
)
data class BodyMeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val weightKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val waistCm: Double? = null,
    val chestCm: Double? = null,
    val armCm: Double? = null,
    val thighCm: Double? = null,
    val notes: String = "",
    val externalSource: String? = null,
    val externalSyncId: String? = null
)

@Entity(
    tableName = "progress_photos",
    indices = [Index(value = ["dateIso"])]
)
data class ProgressPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val relativePath: String,
    val pose: String = "FRONT",
    val notes: String = "",
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "sleep_entries",
    indices = [
        Index(value = ["dateIso"]),
        Index(value = ["externalSource", "externalSyncId"])
    ]
)
data class SleepEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val durationMinutes: Int,
    val source: String = "MANUAL",
    val externalSource: String? = null,
    val externalSyncId: String? = null,
    @ColumnInfo(defaultValue = "'NIGHT'") val entryType: String = "NIGHT"
)

@Entity(tableName = "active_workout_session")
data class ActiveWorkoutSessionEntity(
    @PrimaryKey val id: Int = 1,
    val workoutType: String,
    val title: String,
    val startedAtEpochMillis: Long,
    val accumulatedActiveSeconds: Long,
    val pausedAtEpochMillis: Long? = null,
    val isActive: Boolean = true
)

@Entity(
    tableName = "pantry_items",
    indices = [
        Index(value = ["canonicalId"]),
        Index(value = ["foodItemId"])
    ]
)
data class PantryItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val foodItemId: Long? = null,
    val canonicalId: String? = null,
    val displayName: String,
    val amount: Double,
    val unit: String,
    val updatedAtEpochMillis: Long = 0L
)

@Entity(
    tableName = "shopping_list_items",
    indices = [
        Index(value = ["canonicalId"]),
        Index(value = ["checked"])
    ]
)
data class ShoppingListItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val canonicalId: String? = null,
    val displayName: String,
    val amount: Double,
    val unit: String,
    val checked: Boolean = false,
    val createdAtEpochMillis: Long = 0L
)

@Entity(
    tableName = "study_folders",
    indices = [Index(value = ["parentFolderId"])]
)
data class StudyFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentFolderId: Long? = null,
    val name: String,
    val sortOrder: Int = 0,
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "study_notes",
    foreignKeys = [
        ForeignKey(
            entity = StudyFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["folderId"])]
)
data class StudyNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val folderId: Long? = null,
    val title: String,
    val contentMarkdown: String,
    val tagsCsv: String = "",
    val attachmentPath: String? = null,
    val updatedAtEpochMillis: Long,
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "study_tags",
    indices = [Index(value = ["name"], unique = true)]
)
data class StudyTagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(
    tableName = "study_note_tags",
    primaryKeys = ["noteId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = StudyNoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = StudyTagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["noteId"]),
        Index(value = ["tagId"])
    ]
)
data class StudyNoteTagCrossRef(
    val noteId: Long,
    val tagId: Long
)

@Entity(
    tableName = "study_sessions",
    indices = [
        Index(value = ["dateIso"]),
        Index(value = ["folderId"])
    ]
)
data class StudySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val folderId: Long? = null,
    val noteId: Long? = null,
    val subject: String,
    val focusMinutes: Int,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long? = null,
    val completed: Boolean = true,
    val isReading: Boolean = false,
    val notes: String = ""
)

@Entity(
    tableName = "exam_countdowns",
    indices = [
        Index(value = ["examDateIso"]),
        Index(value = ["folderId"])
    ]
)
data class ExamCountdownEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subject: String,
    val examDateIso: String,
    val targetStudyHours: Double? = null,
    val notes: String = "",
    val folderId: Long? = null
)

@Entity(tableName = "active_timers")
data class ActiveTimerEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val label: String,
    val durationSeconds: Int,
    val targetEndEpochMillis: Long,
    val pausedRemainingSeconds: Int? = null,
    val isRunning: Boolean,
    val startedAtEpochMillis: Long
)

@Entity(tableName = "meal_plans")
data class MealPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val daysCount: Int,
    val mealsPerDay: Int,
    val targetKcal: Int,
    val cuisinesCsv: String = "",
    val dietsCsv: String = "",
    val generatedByAi: Boolean = false,
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "meal_plan_items",
    foreignKeys = [
        ForeignKey(
            entity = MealPlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["planId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["planId"]),
        Index(value = ["dayIndex"])
    ]
)
data class MealPlanItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val dayIndex: Int,
    val mealSlot: String,
    val dishName: String,
    val cuisineTag: String = "International",
    val prepMinutes: Int = 15,
    val ingredientsText: String = "",
    val instructions: String = "",
    val kcal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val loggedMealId: Long? = null
)

@Entity(tableName = "workout_programs")
data class WorkoutProgramEntity(
    @PrimaryKey val id: String,
    val name: String,
    val location: String,
    val level: String,
    val daysPerWeek: Int,
    val goalTag: String,
    val description: String
)

@Entity(
    tableName = "workout_program_exercises",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutProgramEntity::class,
            parentColumns = ["id"],
            childColumns = ["programId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["programId"]),
        Index(value = ["dayIndex"])
    ]
)
data class WorkoutProgramExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val programId: String,
    val dayIndex: Int,
    val dayTitle: String,
    val exerciseOrder: Int,
    val exerciseCanonicalId: String,
    val targetSets: Int,
    val repRange: String,
    val restSeconds: Int
)

@Entity(
    tableName = "ai_meal_analyses",
    indices = [Index(value = ["dateIso"])]
)
data class AiMealAnalysisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val dishName: String,
    val cuisineTag: String,
    val sourceKind: String,
    val componentsJson: String,
    val kcal: Int,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
    val qualityScore: Int = 70,
    val verdictDe: String = "",
    val tipsText: String = "",
    val mealLogId: Long? = null,
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "ai_body_analyses",
    indices = [Index(value = ["dateIso"])]
)
data class AiBodyAnalysisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateIso: String,
    val postureNotes: String,
    val muscleBalanceNotes: String,
    val focusRecommendations: String,
    val disclaimerDe: String,
    val createdAtEpochMillis: Long
)

@Entity(
    tableName = "weekly_checkins",
    indices = [Index(value = ["weekEndDateIso"])]
)
data class WeeklyCheckInEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val weekEndDateIso: String,
    val avgWeightKg: Double? = null,
    val weightDeltaKg: Double? = null,
    val estimatedTdeeKcal: Int? = null,
    val recommendedKcal: Int,
    val previousKcal: Int,
    val actionPlanText: String,
    val accepted: Boolean = false,
    val createdAtEpochMillis: Long
)

@Entity(tableName = "ai_coach_messages")
data class AiCoachMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String,
    val content: String,
    val createdAtEpochMillis: Long
)

// --- Search ---

data class SearchResult(
    val entityType: String,
    val entityId: Long,
    val title: String,
    val rank: Double
)

class SearchDao(private val database: FitStudyDatabase) {
    suspend fun search(query: String, limit: Int = 50): List<SearchResult> {
        val ftsQuery = buildFtsPrefixQuery(query) ?: return emptyList()
        return database.useReaderConnection { transactor ->
            transactor.usePrepared(
                """
                SELECT entity_type, entity_id, title, bm25(search_index_fts) AS rank
                FROM search_index_fts
                WHERE search_index_fts MATCH ?
                ORDER BY rank ASC
                LIMIT ?
                """.trimIndent()
            ) { statement ->
                statement.bindText(1, ftsQuery)
                statement.bindLong(2, limit.toLong())
                buildList {
                    while (statement.step()) {
                        add(
                            SearchResult(
                                entityType = statement.getText(0),
                                entityId = statement.getLong(1),
                                title = statement.getText(2),
                                rank = statement.getDouble(3)
                            )
                        )
                    }
                }
            }
        }
    }
}

internal fun buildFtsPrefixQuery(rawQuery: String): String? {
    val tokens = buildList {
        val current = StringBuilder()
        for (ch in rawQuery) {
            if (ch.isLetterOrDigit()) {
                current.append(ch)
            } else if (current.isNotEmpty()) {
                add(current.toString())
                current.clear()
            }
        }
        if (current.isNotEmpty()) {
            add(current.toString())
        }
    }
    if (tokens.isEmpty()) return null
    return tokens.joinToString(separator = " ") { "\"$it\"*" }
}

// --- DAOs ---

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    suspend fun getProfile(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: UserProfileEntity)
}

@Dao
interface FoodItemDao {
    @Query("SELECT COUNT(*) FROM food_items")
    suspend fun count(): Int

    @Query("SELECT * FROM food_items WHERE id = :id")
    suspend fun getById(id: Long): FoodItemEntity?

    @Query("SELECT * FROM food_items WHERE canonicalId = :canonicalId")
    suspend fun getByCanonicalId(canonicalId: String): FoodItemEntity?

    @Query("SELECT * FROM food_items WHERE barcode = :barcode LIMIT 1")
    suspend fun getByBarcode(barcode: String): FoodItemEntity?

    @Query("SELECT * FROM food_items ORDER BY name ASC")
    suspend fun getAll(): List<FoodItemEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: FoodItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<FoodItemEntity>): List<Long>

    @Update
    suspend fun update(item: FoodItemEntity): Int

    @Upsert
    suspend fun upsert(item: FoodItemEntity): Long

    @Transaction
    suspend fun upsertByCanonicalId(item: FoodItemEntity): Long {
        val canonicalId = item.canonicalId ?: return insert(item)
        val existing = getByCanonicalId(canonicalId)
        return if (existing != null) {
            update(item.copy(id = existing.id))
            existing.id
        } else {
            val insertedId = insert(item)
            if (insertedId != -1L) insertedId else getByCanonicalId(canonicalId)?.id ?: -1L
        }
    }

    @Transaction
    suspend fun upsertByBarcode(item: FoodItemEntity): Long {
        val barcode = item.barcode ?: return insert(item)
        val existing = getByBarcode(barcode)
        return if (existing != null) {
            update(item.copy(id = existing.id))
            existing.id
        } else {
            val insertedId = insert(item)
            if (insertedId != -1L) insertedId else getByBarcode(barcode)?.id ?: -1L
        }
    }
}

@Dao
interface MealLogDao {
    @Query("SELECT * FROM meal_logs WHERE dateIso = :dateIso ORDER BY loggedAtEpochMillis ASC")
    suspend fun entriesForDate(dateIso: String): List<MealLogEntity>

    @Query("SELECT COALESCE(SUM(kcal), 0) FROM meal_logs WHERE dateIso BETWEEN :startDateIso AND :endDateIso")
    suspend fun totalKcalBetween(startDateIso: String, endDateIso: String): Int

    @Query("SELECT COUNT(DISTINCT dateIso) FROM meal_logs WHERE dateIso BETWEEN :startDateIso AND :endDateIso")
    suspend fun loggedDaysCountBetween(startDateIso: String, endDateIso: String): Int

    @Insert
    suspend fun insert(entry: MealLogEntity): Long

    @Delete
    suspend fun delete(entry: MealLogEntity)
}

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY name ASC")
    suspend fun getAll(): List<RecipeEntity>

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun ingredientsForRecipe(recipeId: Long): List<RecipeIngredientEntity>

    @Insert
    suspend fun insertRecipe(recipe: RecipeEntity): Long

    @Insert
    suspend fun insertIngredients(ingredients: List<RecipeIngredientEntity>): List<Long>
}

@Dao
interface WaterDao {
    @Query("SELECT COALESCE(SUM(amountMl), 0) FROM water_logs WHERE dateIso = :dateIso")
    suspend fun totalForDate(dateIso: String): Int

    @Query("SELECT COALESCE(SUM(amountMl), 0) FROM water_logs WHERE dateIso BETWEEN :startDateIso AND :endDateIso")
    suspend fun totalBetween(startDateIso: String, endDateIso: String): Int

    @Query("SELECT COUNT(DISTINCT dateIso) FROM water_logs WHERE dateIso BETWEEN :startDateIso AND :endDateIso")
    suspend fun loggedDaysCountBetween(startDateIso: String, endDateIso: String): Int

    @Query("SELECT * FROM water_logs WHERE dateIso = :dateIso ORDER BY loggedAtEpochMillis ASC")
    suspend fun entriesForDate(dateIso: String): List<WaterLogEntity>

    @Insert
    suspend fun insert(entry: WaterLogEntity): Long

    @Delete
    suspend fun delete(entry: WaterLogEntity)
}

@Dao
interface ExerciseDao {
    @Query("SELECT COUNT(*) FROM exercises")
    suspend fun count(): Int

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun getById(id: Long): ExerciseEntity?

    @Query("SELECT * FROM exercises WHERE canonicalId = :canonicalId")
    suspend fun getByCanonicalId(canonicalId: String): ExerciseEntity?

    @Query("SELECT * FROM exercises WHERE category = :category ORDER BY name ASC")
    suspend fun getByCategory(category: String): List<ExerciseEntity>

    @Query("SELECT * FROM exercises ORDER BY name ASC")
    suspend fun getAll(): List<ExerciseEntity>

    @Query("SELECT * FROM exercises WHERE isFavorite = 1 ORDER BY name ASC")
    suspend fun getFavorites(): List<ExerciseEntity>

    @Query("UPDATE exercises SET isFavorite = :isFavorite WHERE id = :exerciseId")
    suspend fun updateFavorite(exerciseId: Long, isFavorite: Boolean): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(exercise: ExerciseEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(exercises: List<ExerciseEntity>): List<Long>

    @Update
    suspend fun update(exercise: ExerciseEntity): Int

    @Upsert
    suspend fun upsert(exercise: ExerciseEntity): Long

    @Transaction
    suspend fun upsertByCanonicalId(exercise: ExerciseEntity): Long {
        val canonicalId = exercise.canonicalId ?: return insert(exercise)
        val existing = getByCanonicalId(canonicalId)
        return if (existing != null) {
            update(exercise.copy(id = existing.id))
            existing.id
        } else {
            val insertedId = insert(exercise)
            if (insertedId != -1L) insertedId else getByCanonicalId(canonicalId)?.id ?: -1L
        }
    }
}

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM workout_sessions WHERE id = :sessionId")
    suspend fun getSessionById(sessionId: Long): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_sessions WHERE dateIso = :dateIso ORDER BY startedAtEpochMillis DESC")
    suspend fun sessionsForDate(dateIso: String): List<WorkoutSessionEntity>

    @Query("SELECT COUNT(*) FROM workout_sessions WHERE dateIso BETWEEN :startDateIso AND :endDateIso")
    suspend fun countBetween(startDateIso: String, endDateIso: String): Int

    @Query("SELECT DISTINCT dateIso FROM workout_sessions WHERE dateIso <= :maxDateIso")
    suspend fun distinctDatesUpTo(maxDateIso: String): List<String>

    @Query("SELECT * FROM workout_sets WHERE sessionId = :sessionId ORDER BY setOrder ASC")
    suspend fun setsForSession(sessionId: Long): List<WorkoutSetEntity>

    @Query(
        """
        SELECT ws.* FROM workout_sets ws
        INNER JOIN workout_sessions s ON s.id = ws.sessionId
        WHERE ws.exerciseId = :exerciseId AND ws.isWarmup = 0 AND ws.completed = 1
        ORDER BY s.startedAtEpochMillis ASC, ws.setOrder ASC
        """
    )
    suspend fun completedWorkingSetsForExercise(exerciseId: Long): List<WorkoutSetEntity>

    @Insert
    suspend fun insertSession(session: WorkoutSessionEntity): Long

    @Update
    suspend fun updateSession(session: WorkoutSessionEntity)

    @Insert
    suspend fun insertSet(set: WorkoutSetEntity): Long

    @Insert
    suspend fun insertSets(sets: List<WorkoutSetEntity>): List<Long>

    @Transaction
    suspend fun insertSessionWithSets(
        session: WorkoutSessionEntity,
        sets: List<WorkoutSetEntity>
    ): Long {
        val sessionId = insertSession(session)
        if (sets.isNotEmpty()) {
            insertSets(sets.map { it.copy(sessionId = sessionId) })
        }
        return sessionId
    }
}

@Dao
interface RecoveryDao {
    @Query("SELECT * FROM recovery_checks WHERE dateIso = :dateIso ORDER BY createdAtEpochMillis DESC")
    suspend fun checksForDate(dateIso: String): List<RecoveryCheckEntity>

    @Insert
    suspend fun insert(check: RecoveryCheckEntity): Long
}

@Dao
interface BodyMeasurementDao {
    @Query("SELECT * FROM body_measurements ORDER BY dateIso DESC, id DESC")
    suspend fun getAll(): List<BodyMeasurementEntity>

    @Insert
    suspend fun insert(measurement: BodyMeasurementEntity): Long
}

@Dao
interface ProgressPhotoDao {
    @Query("SELECT * FROM progress_photos ORDER BY createdAtEpochMillis DESC, id DESC")
    suspend fun getAll(): List<ProgressPhotoEntity>

    @Query("SELECT * FROM progress_photos WHERE pose = :pose ORDER BY createdAtEpochMillis DESC, id DESC")
    suspend fun listByPose(pose: String): List<ProgressPhotoEntity>

    @Query("SELECT * FROM progress_photos WHERE pose = :pose ORDER BY createdAtEpochMillis DESC, id DESC LIMIT 1")
    suspend fun latestByPose(pose: String): ProgressPhotoEntity?

    @Insert
    suspend fun insert(photo: ProgressPhotoEntity): Long

    @Delete
    suspend fun delete(photo: ProgressPhotoEntity)

    @Query("DELETE FROM progress_photos WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}

@Dao
interface SleepDao {
    @Query("SELECT * FROM sleep_entries WHERE dateIso = :dateIso ORDER BY entryType DESC, id ASC")
    suspend fun entriesForDate(dateIso: String): List<SleepEntryEntity>

    @Query("SELECT * FROM sleep_entries WHERE dateIso BETWEEN :startDateIso AND :endDateIso ORDER BY dateIso ASC, id ASC")
    suspend fun entriesBetween(startDateIso: String, endDateIso: String): List<SleepEntryEntity>

    @Query("SELECT * FROM sleep_entries ORDER BY dateIso DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<SleepEntryEntity>

    @Insert
    suspend fun insert(entry: SleepEntryEntity): Long

    @Query("DELETE FROM sleep_entries WHERE dateIso = :dateIso AND entryType = 'NIGHT'")
    suspend fun deleteNightEntriesForDate(dateIso: String): Int

    @Query("DELETE FROM sleep_entries WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Transaction
    suspend fun replaceNightSleep(
        dateIso: String,
        durationMinutes: Int,
        source: String = "MANUAL"
    ): Long {
        deleteNightEntriesForDate(dateIso)
        return insert(
            SleepEntryEntity(
                dateIso = dateIso,
                durationMinutes = durationMinutes,
                source = source,
                entryType = "NIGHT"
            )
        )
    }
}

@Dao
interface ActiveWorkoutDao {
    @Query("SELECT * FROM active_workout_session WHERE id = 1 AND isActive = 1 LIMIT 1")
    suspend fun getActive(): ActiveWorkoutSessionEntity?

    @Query("SELECT * FROM active_workout_session")
    suspend fun getAll(): List<ActiveWorkoutSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: ActiveWorkoutSessionEntity)

    @Query("DELETE FROM active_workout_session")
    suspend fun clear()
}

@Dao
interface PantryDao {
    @Query("SELECT * FROM pantry_items ORDER BY displayName ASC, id ASC")
    suspend fun getAll(): List<PantryItemEntity>

    @Query("SELECT * FROM pantry_items WHERE canonicalId = :canonicalId LIMIT 1")
    suspend fun getByCanonicalId(canonicalId: String): PantryItemEntity?

    @Query("SELECT * FROM pantry_items WHERE foodItemId = :foodItemId LIMIT 1")
    suspend fun getByFoodItemId(foodItemId: Long): PantryItemEntity?

    @Upsert
    suspend fun upsert(item: PantryItemEntity): Long

    @Query("DELETE FROM pantry_items WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}

@Dao
interface ShoppingListDao {
    @Query("SELECT * FROM shopping_list_items ORDER BY checked ASC, displayName ASC, id ASC")
    suspend fun getAll(): List<ShoppingListItemEntity>

    @Query("SELECT * FROM shopping_list_items WHERE id = :id")
    suspend fun getById(id: Long): ShoppingListItemEntity?

    @Query("SELECT * FROM shopping_list_items WHERE checked = 0 AND canonicalId = :canonicalId AND unit = :unit LIMIT 1")
    suspend fun findUncheckedByCanonicalAndUnit(canonicalId: String, unit: String): ShoppingListItemEntity?

    @Query("SELECT * FROM shopping_list_items WHERE checked = 0 AND LOWER(displayName) = LOWER(:name) AND unit = :unit LIMIT 1")
    suspend fun findUncheckedByNameAndUnit(name: String, unit: String): ShoppingListItemEntity?

    @Insert
    suspend fun insert(item: ShoppingListItemEntity): Long

    @Update
    suspend fun update(item: ShoppingListItemEntity)

    @Query("DELETE FROM shopping_list_items WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM shopping_list_items WHERE checked = 1")
    suspend fun deleteChecked(): Int
}

@Dao
interface StudyFolderDao {
    @Query("SELECT * FROM study_folders ORDER BY sortOrder ASC, name ASC")
    suspend fun getAll(): List<StudyFolderEntity>

    @Query("SELECT * FROM study_folders WHERE parentFolderId IS :parentId ORDER BY sortOrder ASC, name ASC")
    suspend fun getByParent(parentId: Long?): List<StudyFolderEntity>

    @Query("SELECT * FROM study_folders WHERE id = :id")
    suspend fun getById(id: Long): StudyFolderEntity?

    @Insert
    suspend fun insert(folder: StudyFolderEntity): Long
}

@Dao
interface StudyNoteDao {
    @Query("SELECT * FROM study_notes WHERE folderId IS :folderId ORDER BY updatedAtEpochMillis DESC")
    suspend fun notesInFolder(folderId: Long?): List<StudyNoteEntity>

    @Query("SELECT * FROM study_notes WHERE id = :id")
    suspend fun getById(id: Long): StudyNoteEntity?

    @Insert
    suspend fun insert(note: StudyNoteEntity): Long

    @Update
    suspend fun update(note: StudyNoteEntity)

    @Delete
    suspend fun delete(note: StudyNoteEntity)

    @Query("SELECT * FROM study_tags WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getTagByNameIgnoreCase(name: String): StudyTagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(tag: StudyTagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagCrossRef(crossRef: StudyNoteTagCrossRef)

    @Query("DELETE FROM study_note_tags WHERE noteId = :noteId")
    suspend fun clearTagsForNote(noteId: Long)

    @Transaction
    suspend fun upsertNoteWithTags(
        note: StudyNoteEntity,
        normalizedTags: List<String>
    ): Long {
        val tagIds = normalizedTags.map { tagName ->
            val existing = getTagByNameIgnoreCase(tagName)
            if (existing != null) {
                existing.id
            } else {
                val inserted = insertTag(StudyTagEntity(name = tagName))
                if (inserted != -1L) inserted else requireNotNull(getTagByNameIgnoreCase(tagName)).id
            }
        }
        val noteId = if (note.id > 0L) {
            update(note)
            clearTagsForNote(note.id)
            note.id
        } else {
            insert(note)
        }
        for (tagId in tagIds) {
            insertTagCrossRef(StudyNoteTagCrossRef(noteId = noteId, tagId = tagId))
        }
        return noteId
    }
}

@Dao
interface StudyTagDao {
    @Query("SELECT * FROM study_tags ORDER BY name ASC")
    suspend fun getAll(): List<StudyTagEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: StudyTagEntity): Long

    @Query(
        """
        SELECT t.* FROM study_tags t
        INNER JOIN study_note_tags nt ON nt.tagId = t.id
        WHERE nt.noteId = :noteId
        ORDER BY t.name ASC
        """
    )
    suspend fun tagsForNote(noteId: Long): List<StudyTagEntity>
}

@Dao
interface StudySessionDao {
    @Query("SELECT * FROM study_sessions WHERE dateIso = :dateIso ORDER BY startedAtEpochMillis ASC")
    suspend fun sessionsForDate(dateIso: String): List<StudySessionEntity>

    @Query("SELECT COALESCE(SUM(focusMinutes), 0) FROM study_sessions WHERE dateIso = :dateIso AND completed = 1")
    suspend fun totalMinutesForDate(dateIso: String): Int

    @Query("SELECT COALESCE(SUM(focusMinutes), 0) FROM study_sessions WHERE dateIso BETWEEN :startDateIso AND :endDateIso AND completed = 1")
    suspend fun totalMinutesBetween(startDateIso: String, endDateIso: String): Int

    @Query("SELECT DISTINCT dateIso FROM study_sessions WHERE dateIso <= :maxDateIso AND completed = 1 AND focusMinutes > 0")
    suspend fun distinctActivityDatesUpTo(maxDateIso: String): List<String>

    @Query("SELECT COALESCE(SUM(focusMinutes), 0) FROM study_sessions WHERE completed = 1")
    suspend fun totalMinutesAll(): Int

    @Query("SELECT COALESCE(SUM(focusMinutes), 0) FROM study_sessions WHERE folderId = :folderId AND completed = 1")
    suspend fun totalMinutesForFolder(folderId: Long): Int

    @Insert
    suspend fun insert(session: StudySessionEntity): Long
}

@Dao
interface ExamCountdownDao {
    @Query("SELECT * FROM exam_countdowns ORDER BY examDateIso ASC")
    suspend fun getAll(): List<ExamCountdownEntity>

    @Query("SELECT * FROM exam_countdowns WHERE id = :id")
    suspend fun getById(id: Long): ExamCountdownEntity?

    @Insert
    suspend fun insert(exam: ExamCountdownEntity): Long
}

@Dao
interface ActiveTimerDao {
    @Query("SELECT * FROM active_timers")
    suspend fun getAll(): List<ActiveTimerEntity>

    @Query("SELECT * FROM active_timers WHERE id = :id")
    suspend fun getById(id: String): ActiveTimerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(timer: ActiveTimerEntity)

    @Query("DELETE FROM active_timers WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MealPlanDao {
    @Query("SELECT * FROM meal_plans ORDER BY createdAtEpochMillis DESC, id DESC")
    suspend fun getAllPlans(): List<MealPlanEntity>

    @Query("SELECT * FROM meal_plans ORDER BY createdAtEpochMillis DESC, id DESC LIMIT 1")
    suspend fun getLatestPlan(): MealPlanEntity?

    @Query("SELECT * FROM meal_plan_items WHERE planId = :planId ORDER BY dayIndex ASC, id ASC")
    suspend fun itemsForPlan(planId: Long): List<MealPlanItemEntity>

    @Query("SELECT * FROM meal_plan_items WHERE id = :itemId")
    suspend fun getItemById(itemId: Long): MealPlanItemEntity?

    @Insert
    suspend fun insertPlan(plan: MealPlanEntity): Long

    @Insert
    suspend fun insertItems(items: List<MealPlanItemEntity>): List<Long>

    @Query("UPDATE meal_plan_items SET loggedMealId = :mealLogId WHERE id = :itemId")
    suspend fun markItemLogged(itemId: Long, mealLogId: Long)

    @Query("DELETE FROM meal_plans WHERE id = :planId")
    suspend fun deletePlan(planId: Long)

    @Transaction
    suspend fun insertPlanWithItems(plan: MealPlanEntity, items: List<MealPlanItemEntity>): Long {
        val planId = insertPlan(plan)
        if (items.isNotEmpty()) {
            insertItems(items.map { it.copy(planId = planId) })
        }
        return planId
    }
}

@Dao
interface WorkoutProgramDao {
    @Query("SELECT COUNT(*) FROM workout_programs")
    suspend fun countPrograms(): Int

    @Query("SELECT * FROM workout_programs ORDER BY daysPerWeek ASC, name ASC")
    suspend fun getAllPrograms(): List<WorkoutProgramEntity>

    @Query("SELECT * FROM workout_programs WHERE id = :programId")
    suspend fun getProgramById(programId: String): WorkoutProgramEntity?

    @Query("SELECT * FROM workout_program_exercises WHERE programId = :programId ORDER BY dayIndex ASC, exerciseOrder ASC")
    suspend fun exercisesForProgram(programId: String): List<WorkoutProgramExerciseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgram(program: WorkoutProgramEntity)

    @Query("DELETE FROM workout_program_exercises WHERE programId = :programId")
    suspend fun deleteExercisesForProgram(programId: String)

    @Insert
    suspend fun insertProgramExercises(items: List<WorkoutProgramExerciseEntity>)

    @Transaction
    suspend fun upsertProgramWithExercises(
        program: WorkoutProgramEntity,
        exercises: List<WorkoutProgramExerciseEntity>
    ) {
        upsertProgram(program)
        deleteExercisesForProgram(program.id)
        if (exercises.isNotEmpty()) {
            insertProgramExercises(exercises)
        }
    }
}

@Dao
interface AiMealAnalysisDao {
    @Query("SELECT * FROM ai_meal_analyses ORDER BY createdAtEpochMillis DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int = 20): List<AiMealAnalysisEntity>

    @Insert
    suspend fun insert(entry: AiMealAnalysisEntity): Long

    @Query("UPDATE ai_meal_analyses SET mealLogId = :mealLogId WHERE id = :id")
    suspend fun linkMealLog(id: Long, mealLogId: Long)
}

@Dao
interface AiBodyAnalysisDao {
    @Query("SELECT * FROM ai_body_analyses ORDER BY createdAtEpochMillis DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int = 15): List<AiBodyAnalysisEntity>

    @Insert
    suspend fun insert(entry: AiBodyAnalysisEntity): Long

    @Query("DELETE FROM ai_body_analyses WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}

@Dao
interface WeeklyCheckInDao {
    @Query("SELECT * FROM weekly_checkins ORDER BY createdAtEpochMillis DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int = 12): List<WeeklyCheckInEntity>

    @Query("SELECT * FROM weekly_checkins ORDER BY createdAtEpochMillis DESC, id DESC LIMIT 1")
    suspend fun latest(): WeeklyCheckInEntity?

    @Insert
    suspend fun insert(entry: WeeklyCheckInEntity): Long

    @Query("UPDATE weekly_checkins SET accepted = :accepted WHERE id = :id")
    suspend fun setAccepted(id: Long, accepted: Boolean)
}

@Dao
interface AiCoachMessageDao {
    @Query("SELECT * FROM ai_coach_messages ORDER BY createdAtEpochMillis ASC, id ASC")
    suspend fun getAll(): List<AiCoachMessageEntity>

    @Insert
    suspend fun insert(message: AiCoachMessageEntity): Long

    @Query("DELETE FROM ai_coach_messages")
    suspend fun clearAll()
}

data class DatabaseSnapshot(
    val userProfiles: List<UserProfileEntity>,
    val foodItems: List<FoodItemEntity>,
    val mealLogs: List<MealLogEntity>,
    val recipes: List<RecipeEntity>,
    val recipeIngredients: List<RecipeIngredientEntity>,
    val waterLogs: List<WaterLogEntity>,
    val exercises: List<ExerciseEntity>,
    val workoutSessions: List<WorkoutSessionEntity>,
    val workoutSets: List<WorkoutSetEntity>,
    val recoveryChecks: List<RecoveryCheckEntity>,
    val bodyMeasurements: List<BodyMeasurementEntity>,
    val progressPhotos: List<ProgressPhotoEntity>,
    val sleepEntries: List<SleepEntryEntity>,
    val studyFolders: List<StudyFolderEntity>,
    val studyNotes: List<StudyNoteEntity>,
    val studyTags: List<StudyTagEntity>,
    val studyNoteTagCrossRefs: List<StudyNoteTagCrossRef>,
    val studySessions: List<StudySessionEntity>,
    val examCountdowns: List<ExamCountdownEntity>,
    val activeTimers: List<ActiveTimerEntity>,
    val activeWorkoutSessions: List<ActiveWorkoutSessionEntity> = emptyList(),
    val pantryItems: List<PantryItemEntity> = emptyList(),
    val shoppingListItems: List<ShoppingListItemEntity> = emptyList(),
    val mealPlans: List<MealPlanEntity> = emptyList(),
    val mealPlanItems: List<MealPlanItemEntity> = emptyList(),
    val workoutPrograms: List<WorkoutProgramEntity> = emptyList(),
    val workoutProgramExercises: List<WorkoutProgramExerciseEntity> = emptyList(),
    val aiMealAnalyses: List<AiMealAnalysisEntity> = emptyList(),
    val aiBodyAnalyses: List<AiBodyAnalysisEntity> = emptyList(),
    val weeklyCheckIns: List<WeeklyCheckInEntity> = emptyList(),
    val aiCoachMessages: List<AiCoachMessageEntity> = emptyList()
)

@Dao
interface BackupDao {
    @Query("SELECT * FROM user_profile ORDER BY id ASC")
    suspend fun getAllUserProfiles(): List<UserProfileEntity>

    @Query("SELECT * FROM food_items ORDER BY id ASC")
    suspend fun getAllFoodItems(): List<FoodItemEntity>

    @Query("SELECT * FROM meal_logs ORDER BY dateIso ASC, loggedAtEpochMillis ASC, id ASC")
    suspend fun getAllMealLogs(): List<MealLogEntity>

    @Query("SELECT * FROM recipes ORDER BY id ASC")
    suspend fun getAllRecipes(): List<RecipeEntity>

    @Query("SELECT * FROM recipe_ingredients ORDER BY id ASC")
    suspend fun getAllRecipeIngredients(): List<RecipeIngredientEntity>

    @Query("SELECT * FROM water_logs ORDER BY id ASC")
    suspend fun getAllWaterLogs(): List<WaterLogEntity>

    @Query("SELECT * FROM exercises ORDER BY id ASC")
    suspend fun getAllExercises(): List<ExerciseEntity>

    @Query("SELECT * FROM workout_sessions ORDER BY dateIso ASC, startedAtEpochMillis ASC, id ASC")
    suspend fun getAllWorkoutSessions(): List<WorkoutSessionEntity>

    @Query("SELECT * FROM workout_sets ORDER BY sessionId ASC, setOrder ASC, id ASC")
    suspend fun getAllWorkoutSets(): List<WorkoutSetEntity>

    @Query("SELECT * FROM recovery_checks ORDER BY id ASC")
    suspend fun getAllRecoveryChecks(): List<RecoveryCheckEntity>

    @Query("SELECT * FROM body_measurements ORDER BY id ASC")
    suspend fun getAllBodyMeasurements(): List<BodyMeasurementEntity>

    @Query("SELECT * FROM progress_photos ORDER BY id ASC")
    suspend fun getAllProgressPhotos(): List<ProgressPhotoEntity>

    @Query("SELECT * FROM sleep_entries ORDER BY id ASC")
    suspend fun getAllSleepEntries(): List<SleepEntryEntity>

    @Query("SELECT * FROM study_folders ORDER BY id ASC")
    suspend fun getAllStudyFolders(): List<StudyFolderEntity>

    @Query("SELECT * FROM study_notes ORDER BY id ASC")
    suspend fun getAllStudyNotes(): List<StudyNoteEntity>

    @Query("SELECT * FROM study_tags ORDER BY id ASC")
    suspend fun getAllStudyTags(): List<StudyTagEntity>

    @Query("SELECT * FROM study_note_tags ORDER BY noteId ASC, tagId ASC")
    suspend fun getAllStudyNoteTagCrossRefs(): List<StudyNoteTagCrossRef>

    @Query("SELECT * FROM study_sessions ORDER BY id ASC")
    suspend fun getAllStudySessions(): List<StudySessionEntity>

    @Query("SELECT * FROM exam_countdowns ORDER BY id ASC")
    suspend fun getAllExamCountdowns(): List<ExamCountdownEntity>

    @Query("SELECT * FROM active_timers ORDER BY id ASC")
    suspend fun getAllActiveTimers(): List<ActiveTimerEntity>

    @Query("SELECT * FROM active_workout_session ORDER BY id ASC")
    suspend fun getAllActiveWorkoutSessions(): List<ActiveWorkoutSessionEntity>

    @Query("SELECT * FROM pantry_items ORDER BY id ASC")
    suspend fun getAllPantryItems(): List<PantryItemEntity>

    @Query("SELECT * FROM shopping_list_items ORDER BY id ASC")
    suspend fun getAllShoppingListItems(): List<ShoppingListItemEntity>

    @Query("SELECT * FROM meal_plans ORDER BY id ASC")
    suspend fun getAllMealPlans(): List<MealPlanEntity>

    @Query("SELECT * FROM meal_plan_items ORDER BY id ASC")
    suspend fun getAllMealPlanItems(): List<MealPlanItemEntity>

    @Query("SELECT * FROM workout_programs ORDER BY id ASC")
    suspend fun getAllWorkoutPrograms(): List<WorkoutProgramEntity>

    @Query("SELECT * FROM workout_program_exercises ORDER BY id ASC")
    suspend fun getAllWorkoutProgramExercises(): List<WorkoutProgramExerciseEntity>

    @Query("SELECT * FROM ai_meal_analyses ORDER BY id ASC")
    suspend fun getAllAiMealAnalyses(): List<AiMealAnalysisEntity>

    @Query("SELECT * FROM ai_body_analyses ORDER BY id ASC")
    suspend fun getAllAiBodyAnalyses(): List<AiBodyAnalysisEntity>

    @Query("SELECT * FROM weekly_checkins ORDER BY id ASC")
    suspend fun getAllWeeklyCheckIns(): List<WeeklyCheckInEntity>

    @Query("SELECT * FROM ai_coach_messages ORDER BY id ASC")
    suspend fun getAllAiCoachMessages(): List<AiCoachMessageEntity>

    @Query("DELETE FROM recipe_ingredients")
    suspend fun deleteAllRecipeIngredients()

    @Query("DELETE FROM recipes")
    suspend fun deleteAllRecipes()

    @Query("DELETE FROM meal_logs")
    suspend fun deleteAllMealLogs()

    @Query("DELETE FROM food_items")
    suspend fun deleteAllFoodItems()

    @Query("DELETE FROM water_logs")
    suspend fun deleteAllWaterLogs()

    @Query("DELETE FROM workout_sets")
    suspend fun deleteAllWorkoutSets()

    @Query("DELETE FROM workout_sessions")
    suspend fun deleteAllWorkoutSessions()

    @Query("DELETE FROM exercises")
    suspend fun deleteAllExercises()

    @Query("DELETE FROM recovery_checks")
    suspend fun deleteAllRecoveryChecks()

    @Query("DELETE FROM body_measurements")
    suspend fun deleteAllBodyMeasurements()

    @Query("DELETE FROM progress_photos")
    suspend fun deleteAllProgressPhotos()

    @Query("DELETE FROM sleep_entries")
    suspend fun deleteAllSleepEntries()

    @Query("DELETE FROM study_note_tags")
    suspend fun deleteAllStudyNoteTagCrossRefs()

    @Query("DELETE FROM study_sessions")
    suspend fun deleteAllStudySessions()

    @Query("DELETE FROM exam_countdowns")
    suspend fun deleteAllExamCountdowns()

    @Query("DELETE FROM study_notes")
    suspend fun deleteAllStudyNotes()

    @Query("DELETE FROM study_tags")
    suspend fun deleteAllStudyTags()

    @Query("DELETE FROM study_folders")
    suspend fun deleteAllStudyFolders()

    @Query("DELETE FROM active_timers")
    suspend fun deleteAllActiveTimers()

    @Query("DELETE FROM active_workout_session")
    suspend fun deleteAllActiveWorkoutSessions()

    @Query("DELETE FROM pantry_items")
    suspend fun deleteAllPantryItems()

    @Query("DELETE FROM shopping_list_items")
    suspend fun deleteAllShoppingListItems()

    @Query("DELETE FROM meal_plan_items")
    suspend fun deleteAllMealPlanItems()

    @Query("DELETE FROM meal_plans")
    suspend fun deleteAllMealPlans()

    @Query("DELETE FROM workout_program_exercises")
    suspend fun deleteAllWorkoutProgramExercises()

    @Query("DELETE FROM workout_programs")
    suspend fun deleteAllWorkoutPrograms()

    @Query("DELETE FROM ai_meal_analyses")
    suspend fun deleteAllAiMealAnalyses()

    @Query("DELETE FROM ai_body_analyses")
    suspend fun deleteAllAiBodyAnalyses()

    @Query("DELETE FROM weekly_checkins")
    suspend fun deleteAllWeeklyCheckIns()

    @Query("DELETE FROM ai_coach_messages")
    suspend fun deleteAllAiCoachMessages()

    @Query("DELETE FROM user_profile")
    suspend fun deleteAllUserProfiles()

    @Insert
    suspend fun insertUserProfiles(items: List<UserProfileEntity>)

    @Insert
    suspend fun insertFoodItems(items: List<FoodItemEntity>)

    @Insert
    suspend fun insertRecipes(items: List<RecipeEntity>)

    @Insert
    suspend fun insertRecipeIngredients(items: List<RecipeIngredientEntity>)

    @Insert
    suspend fun insertMealLogs(items: List<MealLogEntity>)

    @Insert
    suspend fun insertWaterLogs(items: List<WaterLogEntity>)

    @Insert
    suspend fun insertExercises(items: List<ExerciseEntity>)

    @Insert
    suspend fun insertWorkoutSessions(items: List<WorkoutSessionEntity>)

    @Insert
    suspend fun insertWorkoutSets(items: List<WorkoutSetEntity>)

    @Insert
    suspend fun insertRecoveryChecks(items: List<RecoveryCheckEntity>)

    @Insert
    suspend fun insertBodyMeasurements(items: List<BodyMeasurementEntity>)

    @Insert
    suspend fun insertProgressPhotos(items: List<ProgressPhotoEntity>)

    @Insert
    suspend fun insertSleepEntries(items: List<SleepEntryEntity>)

    @Insert
    suspend fun insertStudyFolders(items: List<StudyFolderEntity>)

    @Insert
    suspend fun insertStudyNotes(items: List<StudyNoteEntity>)

    @Insert
    suspend fun insertStudyTags(items: List<StudyTagEntity>)

    @Insert
    suspend fun insertStudyNoteTagCrossRefs(items: List<StudyNoteTagCrossRef>)

    @Insert
    suspend fun insertStudySessions(items: List<StudySessionEntity>)

    @Insert
    suspend fun insertExamCountdowns(items: List<ExamCountdownEntity>)

    @Insert
    suspend fun insertActiveTimers(items: List<ActiveTimerEntity>)

    @Insert
    suspend fun insertActiveWorkoutSessions(items: List<ActiveWorkoutSessionEntity>)

    @Insert
    suspend fun insertPantryItems(items: List<PantryItemEntity>)

    @Insert
    suspend fun insertShoppingListItems(items: List<ShoppingListItemEntity>)

    @Insert
    suspend fun insertMealPlans(items: List<MealPlanEntity>)

    @Insert
    suspend fun insertMealPlanItems(items: List<MealPlanItemEntity>)

    @Insert
    suspend fun insertWorkoutPrograms(items: List<WorkoutProgramEntity>)

    @Insert
    suspend fun insertWorkoutProgramExercises(items: List<WorkoutProgramExerciseEntity>)

    @Insert
    suspend fun insertAiMealAnalyses(items: List<AiMealAnalysisEntity>)

    @Insert
    suspend fun insertAiBodyAnalyses(items: List<AiBodyAnalysisEntity>)

    @Insert
    suspend fun insertWeeklyCheckIns(items: List<WeeklyCheckInEntity>)

    @Insert
    suspend fun insertAiCoachMessages(items: List<AiCoachMessageEntity>)

    @Transaction
    suspend fun captureSnapshot(): DatabaseSnapshot = DatabaseSnapshot(
        userProfiles = getAllUserProfiles(),
        foodItems = getAllFoodItems(),
        mealLogs = getAllMealLogs(),
        recipes = getAllRecipes(),
        recipeIngredients = getAllRecipeIngredients(),
        waterLogs = getAllWaterLogs(),
        exercises = getAllExercises(),
        workoutSessions = getAllWorkoutSessions(),
        workoutSets = getAllWorkoutSets(),
        recoveryChecks = getAllRecoveryChecks(),
        bodyMeasurements = getAllBodyMeasurements(),
        progressPhotos = getAllProgressPhotos(),
        sleepEntries = getAllSleepEntries(),
        studyFolders = getAllStudyFolders(),
        studyNotes = getAllStudyNotes(),
        studyTags = getAllStudyTags(),
        studyNoteTagCrossRefs = getAllStudyNoteTagCrossRefs(),
        studySessions = getAllStudySessions(),
        examCountdowns = getAllExamCountdowns(),
        activeTimers = getAllActiveTimers(),
        activeWorkoutSessions = getAllActiveWorkoutSessions(),
        pantryItems = getAllPantryItems(),
        shoppingListItems = getAllShoppingListItems(),
        mealPlans = getAllMealPlans(),
        mealPlanItems = getAllMealPlanItems(),
        workoutPrograms = getAllWorkoutPrograms(),
        workoutProgramExercises = getAllWorkoutProgramExercises(),
        aiMealAnalyses = getAllAiMealAnalyses(),
        aiBodyAnalyses = getAllAiBodyAnalyses(),
        weeklyCheckIns = getAllWeeklyCheckIns(),
        aiCoachMessages = getAllAiCoachMessages()
    )

    @Transaction
    suspend fun clearAllTablesInFkOrder() {
        // Delete child tables before parent tables to satisfy every ForeignKey.RESTRICT / CASCADE.
        deleteAllRecipeIngredients()
        deleteAllMealLogs()
        deleteAllRecipes()
        deleteAllFoodItems()
        deleteAllWaterLogs()

        deleteAllWorkoutSets()
        deleteAllWorkoutSessions()
        deleteAllExercises()
        deleteAllRecoveryChecks()

        deleteAllBodyMeasurements()
        deleteAllProgressPhotos()
        deleteAllSleepEntries()

        deleteAllStudyNoteTagCrossRefs()
        deleteAllStudySessions()
        deleteAllExamCountdowns()
        deleteAllStudyNotes()
        deleteAllStudyTags()
        // StudyFolderEntity.parentFolderId has no self-referencing FK constraint, so single-statement delete is safe.
        deleteAllStudyFolders()

        deleteAllActiveTimers()
        deleteAllActiveWorkoutSessions()
        deleteAllPantryItems()
        deleteAllShoppingListItems()
        deleteAllMealPlanItems()
        deleteAllMealPlans()
        deleteAllWorkoutProgramExercises()
        deleteAllWorkoutPrograms()
        deleteAllAiMealAnalyses()
        deleteAllAiBodyAnalyses()
        deleteAllWeeklyCheckIns()
        deleteAllAiCoachMessages()
        deleteAllUserProfiles()
    }

    @Transaction
    suspend fun replaceAllSnapshot(snapshot: DatabaseSnapshot) {
        val orderedStudyFolders = sortStudyFoldersTopologically(snapshot.studyFolders)
        clearAllTablesInFkOrder()

        // Insert parent tables before child tables to satisfy every foreign key constraint
        if (snapshot.userProfiles.isNotEmpty()) insertUserProfiles(snapshot.userProfiles)

        if (snapshot.foodItems.isNotEmpty()) insertFoodItems(snapshot.foodItems)
        if (snapshot.recipes.isNotEmpty()) insertRecipes(snapshot.recipes)
        if (snapshot.recipeIngredients.isNotEmpty()) insertRecipeIngredients(snapshot.recipeIngredients)
        if (snapshot.mealLogs.isNotEmpty()) insertMealLogs(snapshot.mealLogs)
        if (snapshot.waterLogs.isNotEmpty()) insertWaterLogs(snapshot.waterLogs)

        if (snapshot.exercises.isNotEmpty()) insertExercises(snapshot.exercises)
        if (snapshot.workoutSessions.isNotEmpty()) insertWorkoutSessions(snapshot.workoutSessions)
        if (snapshot.workoutSets.isNotEmpty()) insertWorkoutSets(snapshot.workoutSets)
        if (snapshot.recoveryChecks.isNotEmpty()) insertRecoveryChecks(snapshot.recoveryChecks)

        if (snapshot.bodyMeasurements.isNotEmpty()) insertBodyMeasurements(snapshot.bodyMeasurements)
        if (snapshot.progressPhotos.isNotEmpty()) insertProgressPhotos(snapshot.progressPhotos)
        if (snapshot.sleepEntries.isNotEmpty()) insertSleepEntries(snapshot.sleepEntries)

        if (orderedStudyFolders.isNotEmpty()) insertStudyFolders(orderedStudyFolders)
        if (snapshot.studyNotes.isNotEmpty()) insertStudyNotes(snapshot.studyNotes)
        if (snapshot.studyTags.isNotEmpty()) insertStudyTags(snapshot.studyTags)
        if (snapshot.studyNoteTagCrossRefs.isNotEmpty()) insertStudyNoteTagCrossRefs(snapshot.studyNoteTagCrossRefs)
        if (snapshot.studySessions.isNotEmpty()) insertStudySessions(snapshot.studySessions)
        if (snapshot.examCountdowns.isNotEmpty()) insertExamCountdowns(snapshot.examCountdowns)

        if (snapshot.activeTimers.isNotEmpty()) insertActiveTimers(snapshot.activeTimers)
        if (snapshot.activeWorkoutSessions.isNotEmpty()) insertActiveWorkoutSessions(snapshot.activeWorkoutSessions)
        if (snapshot.pantryItems.isNotEmpty()) insertPantryItems(snapshot.pantryItems)
        if (snapshot.shoppingListItems.isNotEmpty()) insertShoppingListItems(snapshot.shoppingListItems)
        if (snapshot.mealPlans.isNotEmpty()) insertMealPlans(snapshot.mealPlans)
        if (snapshot.mealPlanItems.isNotEmpty()) insertMealPlanItems(snapshot.mealPlanItems)
        if (snapshot.workoutPrograms.isNotEmpty()) insertWorkoutPrograms(snapshot.workoutPrograms)
        if (snapshot.workoutProgramExercises.isNotEmpty()) insertWorkoutProgramExercises(snapshot.workoutProgramExercises)
        if (snapshot.aiMealAnalyses.isNotEmpty()) insertAiMealAnalyses(snapshot.aiMealAnalyses)
        if (snapshot.aiBodyAnalyses.isNotEmpty()) insertAiBodyAnalyses(snapshot.aiBodyAnalyses)
        if (snapshot.weeklyCheckIns.isNotEmpty()) insertWeeklyCheckIns(snapshot.weeklyCheckIns)
        if (snapshot.aiCoachMessages.isNotEmpty()) insertAiCoachMessages(snapshot.aiCoachMessages)
    }
}

/**
 * Validates and orders [folders] topologically so every parent folder precedes its children.
 * Rejects duplicate IDs, self-references, orphan parentFolderId references, and cycles.
 */
internal fun sortStudyFoldersTopologically(
    folders: List<StudyFolderEntity>
): List<StudyFolderEntity> {
    if (folders.isEmpty()) return emptyList()

    val byId = LinkedHashMap<Long, StudyFolderEntity>(folders.size)
    for (folder in folders) {
        require(byId.put(folder.id, folder) == null) {
            "Doppelte Ordner-ID im Backup: ${folder.id}"
        }
    }

    val childrenByParent = HashMap<Long, MutableList<StudyFolderEntity>>()
    val ready = ArrayDeque<StudyFolderEntity>()

    for (folder in folders) {
        val parentId = folder.parentFolderId
        if (parentId == null) {
            ready.addLast(folder)
        } else {
            require(parentId != folder.id) {
                "Zyklischer Ordnerverweis: Ordner ${folder.id} verweist auf sich selbst."
            }
            require(parentId in byId) {
                "Verwaister Ordnerverweis: Ordner ${folder.id} verweist auf fehlenden Elternordner $parentId."
            }
            childrenByParent.getOrPut(parentId) { mutableListOf() }.add(folder)
        }
    }

    val ordered = ArrayList<StudyFolderEntity>(folders.size)
    while (ready.isNotEmpty()) {
        val current = ready.removeFirst()
        ordered.add(current)
        childrenByParent[current.id]?.forEach { child ->
            ready.addLast(child)
        }
    }

    require(ordered.size == folders.size) {
        "Zyklische Ordnerstruktur im Backup erkannt."
    }
    return ordered
}

// --- Database ---

@Database(
    entities = [
        UserProfileEntity::class,
        FoodItemEntity::class,
        MealLogEntity::class,
        RecipeEntity::class,
        RecipeIngredientEntity::class,
        WaterLogEntity::class,
        ExerciseEntity::class,
        WorkoutSessionEntity::class,
        WorkoutSetEntity::class,
        RecoveryCheckEntity::class,
        BodyMeasurementEntity::class,
        ProgressPhotoEntity::class,
        SleepEntryEntity::class,
        StudyFolderEntity::class,
        StudyNoteEntity::class,
        StudyTagEntity::class,
        StudyNoteTagCrossRef::class,
        StudySessionEntity::class,
        ExamCountdownEntity::class,
        ActiveTimerEntity::class,
        ActiveWorkoutSessionEntity::class,
        PantryItemEntity::class,
        ShoppingListItemEntity::class,
        MealPlanEntity::class,
        MealPlanItemEntity::class,
        WorkoutProgramEntity::class,
        WorkoutProgramExerciseEntity::class,
        AiMealAnalysisEntity::class,
        AiBodyAnalysisEntity::class,
        WeeklyCheckInEntity::class,
        AiCoachMessageEntity::class
    ],
    version = 3,
    exportSchema = true
)
@ConstructedBy(FitStudyDatabaseConstructor::class)
abstract class FitStudyDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun foodDao(): FoodItemDao
    abstract fun mealLogDao(): MealLogDao
    abstract fun recipeDao(): RecipeDao
    abstract fun waterDao(): WaterDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun recoveryDao(): RecoveryDao
    abstract fun bodyMeasurementDao(): BodyMeasurementDao
    abstract fun progressPhotoDao(): ProgressPhotoDao
    abstract fun sleepDao(): SleepDao
    abstract fun studyFolderDao(): StudyFolderDao
    abstract fun studyNoteDao(): StudyNoteDao
    abstract fun studyTagDao(): StudyTagDao
    abstract fun studySessionDao(): StudySessionDao
    abstract fun examCountdownDao(): ExamCountdownDao
    abstract fun activeTimerDao(): ActiveTimerDao
    abstract fun activeWorkoutDao(): ActiveWorkoutDao
    abstract fun pantryDao(): PantryDao
    abstract fun shoppingListDao(): ShoppingListDao
    abstract fun mealPlanDao(): MealPlanDao
    abstract fun workoutProgramDao(): WorkoutProgramDao
    abstract fun aiMealAnalysisDao(): AiMealAnalysisDao
    abstract fun aiBodyAnalysisDao(): AiBodyAnalysisDao
    abstract fun weeklyCheckInDao(): WeeklyCheckInDao
    abstract fun aiCoachMessageDao(): AiCoachMessageDao
    abstract fun backupDao(): BackupDao

    fun searchDao(): SearchDao = SearchDao(this)

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "ALTER TABLE sleep_entries ADD COLUMN entryType TEXT NOT NULL DEFAULT 'NIGHT'"
                )
                connection.execSQL(
                    "ALTER TABLE workout_sessions ADD COLUMN burnedKcal INTEGER NOT NULL DEFAULT 0"
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS active_workout_session (
                        id INTEGER NOT NULL PRIMARY KEY,
                        workoutType TEXT NOT NULL,
                        title TEXT NOT NULL,
                        startedAtEpochMillis INTEGER NOT NULL,
                        accumulatedActiveSeconds INTEGER NOT NULL,
                        pausedAtEpochMillis INTEGER,
                        isActive INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pantry_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        foodItemId INTEGER,
                        canonicalId TEXT,
                        displayName TEXT NOT NULL,
                        amount REAL NOT NULL,
                        unit TEXT NOT NULL,
                        updatedAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_pantry_items_canonicalId ON pantry_items (canonicalId)"
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_pantry_items_foodItemId ON pantry_items (foodItemId)"
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS shopping_list_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        canonicalId TEXT,
                        displayName TEXT NOT NULL,
                        amount REAL NOT NULL,
                        unit TEXT NOT NULL,
                        checked INTEGER NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_shopping_list_items_canonicalId ON shopping_list_items (canonicalId)"
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_shopping_list_items_checked ON shopping_list_items (checked)"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE user_profile ADD COLUMN adaptiveKcalOverride INTEGER DEFAULT NULL")
                connection.execSQL("ALTER TABLE user_profile ADD COLUMN activeProgramId TEXT DEFAULT NULL")
                connection.execSQL("ALTER TABLE user_profile ADD COLUMN activeProgramNextDayIndex INTEGER NOT NULL DEFAULT 0")
                connection.execSQL("ALTER TABLE recipes ADD COLUMN cuisineTag TEXT NOT NULL DEFAULT 'DACH'")
                connection.execSQL("ALTER TABLE recipes ADD COLUMN dietTagsCsv TEXT NOT NULL DEFAULT ''")
                connection.execSQL("ALTER TABLE recipes ADD COLUMN prepMinutes INTEGER NOT NULL DEFAULT 15")
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS meal_plans (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        daysCount INTEGER NOT NULL,
                        mealsPerDay INTEGER NOT NULL,
                        targetKcal INTEGER NOT NULL,
                        cuisinesCsv TEXT NOT NULL,
                        dietsCsv TEXT NOT NULL,
                        generatedByAi INTEGER NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS meal_plan_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        planId INTEGER NOT NULL,
                        dayIndex INTEGER NOT NULL,
                        mealSlot TEXT NOT NULL,
                        dishName TEXT NOT NULL,
                        cuisineTag TEXT NOT NULL,
                        prepMinutes INTEGER NOT NULL,
                        ingredientsText TEXT NOT NULL,
                        instructions TEXT NOT NULL,
                        kcal INTEGER NOT NULL,
                        proteinG REAL NOT NULL,
                        carbsG REAL NOT NULL,
                        fatG REAL NOT NULL,
                        loggedMealId INTEGER,
                        FOREIGN KEY(planId) REFERENCES meal_plans(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_meal_plan_items_planId ON meal_plan_items (planId)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_meal_plan_items_dayIndex ON meal_plan_items (dayIndex)")
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS workout_programs (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        location TEXT NOT NULL,
                        level TEXT NOT NULL,
                        daysPerWeek INTEGER NOT NULL,
                        goalTag TEXT NOT NULL,
                        description TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS workout_program_exercises (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        programId TEXT NOT NULL,
                        dayIndex INTEGER NOT NULL,
                        dayTitle TEXT NOT NULL,
                        exerciseOrder INTEGER NOT NULL,
                        exerciseCanonicalId TEXT NOT NULL,
                        targetSets INTEGER NOT NULL,
                        repRange TEXT NOT NULL,
                        restSeconds INTEGER NOT NULL,
                        FOREIGN KEY(programId) REFERENCES workout_programs(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_workout_program_exercises_programId ON workout_program_exercises (programId)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_workout_program_exercises_dayIndex ON workout_program_exercises (dayIndex)")
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_meal_analyses (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        dishName TEXT NOT NULL,
                        cuisineTag TEXT NOT NULL,
                        sourceKind TEXT NOT NULL,
                        componentsJson TEXT NOT NULL,
                        kcal INTEGER NOT NULL,
                        proteinG REAL NOT NULL,
                        carbsG REAL NOT NULL,
                        fatG REAL NOT NULL,
                        fiberG REAL NOT NULL,
                        qualityScore INTEGER NOT NULL,
                        verdictDe TEXT NOT NULL,
                        tipsText TEXT NOT NULL,
                        mealLogId INTEGER,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_ai_meal_analyses_dateIso ON ai_meal_analyses (dateIso)")
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_body_analyses (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        dateIso TEXT NOT NULL,
                        postureNotes TEXT NOT NULL,
                        muscleBalanceNotes TEXT NOT NULL,
                        focusRecommendations TEXT NOT NULL,
                        disclaimerDe TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_ai_body_analyses_dateIso ON ai_body_analyses (dateIso)")
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS weekly_checkins (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        weekEndDateIso TEXT NOT NULL,
                        avgWeightKg REAL,
                        weightDeltaKg REAL,
                        estimatedTdeeKcal INTEGER,
                        recommendedKcal INTEGER NOT NULL,
                        previousKcal INTEGER NOT NULL,
                        actionPlanText TEXT NOT NULL,
                        accepted INTEGER NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_weekly_checkins_weekEndDateIso ON weekly_checkins (weekEndDateIso)")
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_coach_messages (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        role TEXT NOT NULL,
                        content TEXT NOT NULL,
                        createdAtEpochMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun ftsCallback(): Callback = object : Callback() {
            override fun onCreate(connection: SQLiteConnection) {
                super.onCreate(connection)
                installFts5Schema(connection)
            }

            override fun onOpen(connection: SQLiteConnection) {
                super.onOpen(connection)
                installFts5Schema(connection)
            }
        }
    }
}

@Suppress("KotlinNoActualForExpect")
expect object FitStudyDatabaseConstructor : RoomDatabaseConstructor<FitStudyDatabase> {
    override fun initialize(): FitStudyDatabase
}

fun buildFitStudyDatabase(
    builder: RoomDatabase.Builder<FitStudyDatabase>
): FitStudyDatabase = builder
    .setDriver(BundledSQLiteDriver())
    .setQueryCoroutineContext(Dispatchers.IO)
    .addMigrations(FitStudyDatabase.MIGRATION_1_2, FitStudyDatabase.MIGRATION_2_3)
    .addCallback(FitStudyDatabase.ftsCallback())
    .build()

internal fun installFts5Schema(connection: SQLiteConnection) {
    connection.execSQL(
        """
        CREATE VIRTUAL TABLE IF NOT EXISTS search_index_fts USING fts5(
            entity_type UNINDEXED,
            entity_id UNINDEXED,
            title,
            body,
            tokenize='unicode61'
        )
        """.trimIndent()
    )

    // Food item triggers
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_food_items_ai AFTER INSERT ON food_items BEGIN
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES ('FOOD', new.id, new.name, COALESCE(new.barcode, '') || ' ' || new.sourceAttribution);
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_food_items_ad AFTER DELETE ON food_items BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'FOOD' AND entity_id = old.id;
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_food_items_au AFTER UPDATE ON food_items BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'FOOD' AND entity_id = old.id;
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES ('FOOD', new.id, new.name, COALESCE(new.barcode, '') || ' ' || new.sourceAttribution);
        END
        """.trimIndent()
    )

    // Recipe triggers
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_recipes_ai AFTER INSERT ON recipes BEGIN
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES ('RECIPE', new.id, new.name, new.notes);
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_recipes_ad AFTER DELETE ON recipes BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'RECIPE' AND entity_id = old.id;
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_recipes_au AFTER UPDATE ON recipes BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'RECIPE' AND entity_id = old.id;
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES ('RECIPE', new.id, new.name, new.notes);
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        INSERT INTO search_index_fts(entity_type, entity_id, title, body)
        SELECT 'RECIPE', r.id, r.name, r.notes
        FROM recipes r
        WHERE NOT EXISTS (
            SELECT 1 FROM search_index_fts s
            WHERE s.entity_type = 'RECIPE' AND s.entity_id = r.id
        )
        """.trimIndent()
    )

    // Exercise triggers
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_exercises_ai AFTER INSERT ON exercises BEGIN
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES ('EXERCISE', new.id, new.name, new.category || ' ' || new.primaryMuscle || ' ' || new.equipment || ' ' || new.instructions);
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_exercises_ad AFTER DELETE ON exercises BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'EXERCISE' AND entity_id = old.id;
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_exercises_au AFTER UPDATE ON exercises BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'EXERCISE' AND entity_id = old.id;
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES ('EXERCISE', new.id, new.name, new.category || ' ' || new.primaryMuscle || ' ' || new.equipment || ' ' || new.instructions);
        END
        """.trimIndent()
    )

    // Study folder triggers
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_study_folders_ai AFTER INSERT ON study_folders BEGIN
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES ('STUDY_FOLDER', new.id, new.name, '');
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_study_folders_ad AFTER DELETE ON study_folders BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'STUDY_FOLDER' AND entity_id = old.id;
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_study_folders_au AFTER UPDATE ON study_folders BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'STUDY_FOLDER' AND entity_id = old.id;
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES ('STUDY_FOLDER', new.id, new.name, '');
        END
        """.trimIndent()
    )

    // Study note triggers
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_study_notes_ai AFTER INSERT ON study_notes BEGIN
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES (
                'STUDY_NOTE',
                new.id,
                new.title,
                COALESCE((SELECT name FROM study_folders WHERE id = new.folderId), '') || ' ' || new.tagsCsv || ' ' || new.contentMarkdown
            );
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_study_notes_ad AFTER DELETE ON study_notes BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'STUDY_NOTE' AND entity_id = old.id;
        END
        """.trimIndent()
    )
    connection.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trg_study_notes_au AFTER UPDATE ON study_notes BEGIN
            DELETE FROM search_index_fts WHERE entity_type = 'STUDY_NOTE' AND entity_id = old.id;
            INSERT INTO search_index_fts(entity_type, entity_id, title, body)
            VALUES (
                'STUDY_NOTE',
                new.id,
                new.title,
                COALESCE((SELECT name FROM study_folders WHERE id = new.folderId), '') || ' ' || new.tagsCsv || ' ' || new.contentMarkdown
            );
        END
        """.trimIndent()
    )
}
