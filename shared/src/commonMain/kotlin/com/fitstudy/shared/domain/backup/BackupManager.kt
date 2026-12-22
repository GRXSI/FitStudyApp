package com.fitstudy.shared.domain.backup

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.ActiveTimerEntity
import com.fitstudy.shared.db.ActiveWorkoutSessionEntity
import com.fitstudy.shared.db.AiBodyAnalysisEntity
import com.fitstudy.shared.db.AiCoachMessageEntity
import com.fitstudy.shared.db.AiMealAnalysisEntity
import com.fitstudy.shared.db.BodyMeasurementEntity
import com.fitstudy.shared.db.DatabaseSnapshot
import com.fitstudy.shared.db.ExamCountdownEntity
import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.MealLogEntity
import com.fitstudy.shared.db.MealPlanEntity
import com.fitstudy.shared.db.MealPlanItemEntity
import com.fitstudy.shared.db.PantryItemEntity
import com.fitstudy.shared.db.ProgressPhotoEntity
import com.fitstudy.shared.db.RecipeEntity
import com.fitstudy.shared.db.RecipeIngredientEntity
import com.fitstudy.shared.db.RecoveryCheckEntity
import com.fitstudy.shared.db.ShoppingListItemEntity
import com.fitstudy.shared.db.SleepEntryEntity
import com.fitstudy.shared.db.StudyFolderEntity
import com.fitstudy.shared.db.StudyNoteEntity
import com.fitstudy.shared.db.StudyNoteTagCrossRef
import com.fitstudy.shared.db.StudySessionEntity
import com.fitstudy.shared.db.StudyTagEntity
import com.fitstudy.shared.db.UserProfileEntity
import com.fitstudy.shared.db.WaterLogEntity
import com.fitstudy.shared.db.WeeklyCheckInEntity
import com.fitstudy.shared.db.WorkoutProgramEntity
import com.fitstudy.shared.db.WorkoutProgramExerciseEntity
import com.fitstudy.shared.db.WorkoutSessionEntity
import com.fitstudy.shared.db.WorkoutSetEntity
import com.fitstudy.shared.db.sortStudyFoldersTopologically
import com.fitstudy.shared.domain.security.AppLockController
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.PrivateFileCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Serializable
data class BackupManifest(
    val schemaVersion: Int,
    val createdAtEpochMillis: Long,
    val appVersion: String = "1.0.0",
    val fileCount: Int
)

sealed interface RestoreResult {
    data class Success(val manifest: BackupManifest) : RestoreResult
    data class Failed(val reason: String) : RestoreResult
}

@Serializable
internal data class BackupPrivateFile(
    val category: String,
    val fileName: String,
    val contentBase64: String
)

@Serializable
internal data class BackupPayload(
    val manifest: BackupManifest,
    val dbSnapshot: BackupDbSnapshot,
    val privateFiles: List<BackupPrivateFile> = emptyList()
)

@Serializable
internal data class BackupDbSnapshot(
    val userProfiles: List<UserProfileDto> = emptyList(),
    val foodItems: List<FoodItemDto> = emptyList(),
    val mealLogs: List<MealLogDto> = emptyList(),
    val recipes: List<RecipeDto> = emptyList(),
    val recipeIngredients: List<RecipeIngredientDto> = emptyList(),
    val waterLogs: List<WaterLogDto> = emptyList(),
    val exercises: List<ExerciseDto> = emptyList(),
    val workoutSessions: List<WorkoutSessionDto> = emptyList(),
    val workoutSets: List<WorkoutSetDto> = emptyList(),
    val recoveryChecks: List<RecoveryCheckDto> = emptyList(),
    val bodyMeasurements: List<BodyMeasurementDto> = emptyList(),
    val progressPhotos: List<ProgressPhotoDto> = emptyList(),
    val sleepEntries: List<SleepEntryDto> = emptyList(),
    val studyFolders: List<StudyFolderDto> = emptyList(),
    val studyNotes: List<StudyNoteDto> = emptyList(),
    val studyTags: List<StudyTagDto> = emptyList(),
    val studyNoteTagCrossRefs: List<StudyNoteTagCrossRefDto> = emptyList(),
    val studySessions: List<StudySessionDto> = emptyList(),
    val examCountdowns: List<ExamCountdownDto> = emptyList(),
    val activeTimers: List<ActiveTimerDto> = emptyList(),
    val activeWorkoutSessions: List<ActiveWorkoutSessionDto> = emptyList(),
    val pantryItems: List<PantryItemDto> = emptyList(),
    val shoppingListItems: List<ShoppingListItemDto> = emptyList(),
    val mealPlans: List<MealPlanDto> = emptyList(),
    val mealPlanItems: List<MealPlanItemDto> = emptyList(),
    val workoutPrograms: List<WorkoutProgramDto> = emptyList(),
    val workoutProgramExercises: List<WorkoutProgramExerciseDto> = emptyList(),
    val aiMealAnalyses: List<AiMealAnalysisDto> = emptyList(),
    val aiBodyAnalyses: List<AiBodyAnalysisDto> = emptyList(),
    val weeklyCheckIns: List<WeeklyCheckInDto> = emptyList(),
    val aiCoachMessages: List<AiCoachMessageDto> = emptyList()
)

@Serializable
internal data class UserProfileDto(
    val id: Int = 1,
    val birthDateIso: String,
    val sex: String,
    val heightCm: Double,
    val weightKg: Double,
    val activityLevel: String,
    val goal: String,
    val weeklyTrainingTarget: Int,
    val sleepTargetHours: Double,
    val lockMode: String = "OFF",
    val adaptiveKcalOverride: Int? = null,
    val activeProgramId: String? = null,
    val activeProgramNextDayIndex: Int = 0
)

@Serializable
internal data class FoodItemDto(
    val id: Long = 0,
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

@Serializable
internal data class MealLogDto(
    val id: Long = 0,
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

@Serializable
internal data class RecipeDto(
    val id: Long = 0,
    val name: String,
    val servings: Int = 1,
    val notes: String = "",
    val createdAtEpochMillis: Long,
    val cuisineTag: String = "DACH",
    val dietTagsCsv: String = "",
    val prepMinutes: Int = 15
)

@Serializable
internal data class RecipeIngredientDto(
    val id: Long = 0,
    val recipeId: Long,
    val foodItemId: Long,
    val amount: Double,
    val unit: String,
    val gramsResolved: Double
)

@Serializable
internal data class WaterLogDto(
    val id: Long = 0,
    val dateIso: String,
    val amountMl: Int,
    val loggedAtEpochMillis: Long
)

@Serializable
internal data class ExerciseDto(
    val id: Long = 0,
    val canonicalId: String? = null,
    val name: String,
    val category: String,
    val primaryMuscle: String,
    val equipment: String,
    val instructions: String,
    val isCustom: Boolean = false,
    val isFavorite: Boolean = false
)

@Serializable
internal data class WorkoutSessionDto(
    val id: Long = 0,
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
    val burnedKcal: Int = 0
)

@Serializable
internal data class WorkoutSetDto(
    val id: Long = 0,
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

@Serializable
internal data class RecoveryCheckDto(
    val id: Long = 0,
    val dateIso: String,
    val soreness: Int,
    val energy: Int,
    val stress: Int,
    val sleepQuality: Int,
    val notes: String = "",
    val createdAtEpochMillis: Long
)

@Serializable
internal data class BodyMeasurementDto(
    val id: Long = 0,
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

@Serializable
internal data class ProgressPhotoDto(
    val id: Long = 0,
    val dateIso: String,
    val relativePath: String,
    val pose: String = "FRONT",
    val notes: String = "",
    val createdAtEpochMillis: Long
)

@Serializable
internal data class SleepEntryDto(
    val id: Long = 0,
    val dateIso: String,
    val durationMinutes: Int,
    val source: String = "MANUAL",
    val externalSource: String? = null,
    val externalSyncId: String? = null,
    val entryType: String = "NIGHT"
)

@Serializable
internal data class StudyFolderDto(
    val id: Long = 0,
    val parentFolderId: Long? = null,
    val name: String,
    val sortOrder: Int = 0,
    val createdAtEpochMillis: Long
)

@Serializable
internal data class StudyNoteDto(
    val id: Long = 0,
    val folderId: Long? = null,
    val title: String,
    val contentMarkdown: String,
    val tagsCsv: String = "",
    val attachmentPath: String? = null,
    val updatedAtEpochMillis: Long,
    val createdAtEpochMillis: Long
)

@Serializable
internal data class StudyTagDto(
    val id: Long = 0,
    val name: String
)

@Serializable
internal data class StudyNoteTagCrossRefDto(
    val noteId: Long,
    val tagId: Long
)

@Serializable
internal data class StudySessionDto(
    val id: Long = 0,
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

@Serializable
internal data class ExamCountdownDto(
    val id: Long = 0,
    val title: String,
    val subject: String,
    val examDateIso: String,
    val targetStudyHours: Double? = null,
    val notes: String = "",
    val folderId: Long? = null
)

@Serializable
internal data class ActiveTimerDto(
    val id: String,
    val kind: String,
    val label: String,
    val durationSeconds: Int,
    val targetEndEpochMillis: Long,
    val pausedRemainingSeconds: Int? = null,
    val isRunning: Boolean,
    val startedAtEpochMillis: Long
)

@Serializable
internal data class ActiveWorkoutSessionDto(
    val id: Int = 1,
    val workoutType: String,
    val title: String,
    val startedAtEpochMillis: Long,
    val accumulatedActiveSeconds: Long,
    val pausedAtEpochMillis: Long? = null,
    val isActive: Boolean = true
)

@Serializable
internal data class PantryItemDto(
    val id: Long = 0,
    val foodItemId: Long? = null,
    val canonicalId: String? = null,
    val displayName: String,
    val amount: Double,
    val unit: String,
    val updatedAtEpochMillis: Long = 0L
)

@Serializable
internal data class ShoppingListItemDto(
    val id: Long = 0,
    val canonicalId: String? = null,
    val displayName: String,
    val amount: Double,
    val unit: String,
    val checked: Boolean = false,
    val createdAtEpochMillis: Long = 0L
)

@Serializable
internal data class MealPlanDto(
    val id: Long = 0,
    val title: String,
    val daysCount: Int,
    val mealsPerDay: Int,
    val targetKcal: Int,
    val cuisinesCsv: String = "",
    val dietsCsv: String = "",
    val generatedByAi: Boolean = false,
    val createdAtEpochMillis: Long
)

@Serializable
internal data class MealPlanItemDto(
    val id: Long = 0,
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

@Serializable
internal data class WorkoutProgramDto(
    val id: String,
    val name: String,
    val location: String,
    val level: String,
    val daysPerWeek: Int,
    val goalTag: String,
    val description: String
)

@Serializable
internal data class WorkoutProgramExerciseDto(
    val id: Long = 0,
    val programId: String,
    val dayIndex: Int,
    val dayTitle: String,
    val exerciseOrder: Int,
    val exerciseCanonicalId: String,
    val targetSets: Int,
    val repRange: String,
    val restSeconds: Int
)

@Serializable
internal data class AiMealAnalysisDto(
    val id: Long = 0,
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

@Serializable
internal data class AiBodyAnalysisDto(
    val id: Long = 0,
    val dateIso: String,
    val postureNotes: String,
    val muscleBalanceNotes: String,
    val focusRecommendations: String,
    val disclaimerDe: String,
    val createdAtEpochMillis: Long
)

@Serializable
internal data class WeeklyCheckInDto(
    val id: Long = 0,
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

@Serializable
internal data class AiCoachMessageDto(
    val id: Long = 0,
    val role: String,
    val content: String,
    val createdAtEpochMillis: Long
)

internal fun DatabaseSnapshot.toBackupDbSnapshot(): BackupDbSnapshot = BackupDbSnapshot(
    userProfiles = userProfiles.map { it.toDto() },
    foodItems = foodItems.map { it.toDto() },
    mealLogs = mealLogs.map { it.toDto() },
    recipes = recipes.map { it.toDto() },
    recipeIngredients = recipeIngredients.map { it.toDto() },
    waterLogs = waterLogs.map { it.toDto() },
    exercises = exercises.map { it.toDto() },
    workoutSessions = workoutSessions.map { it.toDto() },
    workoutSets = workoutSets.map { it.toDto() },
    recoveryChecks = recoveryChecks.map { it.toDto() },
    bodyMeasurements = bodyMeasurements.map { it.toDto() },
    progressPhotos = progressPhotos.map { it.toDto() },
    sleepEntries = sleepEntries.map { it.toDto() },
    studyFolders = studyFolders.map { it.toDto() },
    studyNotes = studyNotes.map { it.toDto() },
    studyTags = studyTags.map { it.toDto() },
    studyNoteTagCrossRefs = studyNoteTagCrossRefs.map { it.toDto() },
    studySessions = studySessions.map { it.toDto() },
    examCountdowns = examCountdowns.map { it.toDto() },
    activeTimers = activeTimers.map { it.toDto() },
    activeWorkoutSessions = activeWorkoutSessions.map { it.toDto() },
    pantryItems = pantryItems.map { it.toDto() },
    shoppingListItems = shoppingListItems.map { it.toDto() },
    mealPlans = mealPlans.map { it.toDto() },
    mealPlanItems = mealPlanItems.map { it.toDto() },
    workoutPrograms = workoutPrograms.map { it.toDto() },
    workoutProgramExercises = workoutProgramExercises.map { it.toDto() },
    aiMealAnalyses = aiMealAnalyses.map { it.toDto() },
    aiBodyAnalyses = aiBodyAnalyses.map { it.toDto() },
    weeklyCheckIns = weeklyCheckIns.map { it.toDto() },
    aiCoachMessages = aiCoachMessages.map { it.toDto() }
)

internal fun BackupDbSnapshot.toDatabaseSnapshot(): DatabaseSnapshot = DatabaseSnapshot(
    userProfiles = userProfiles.map { it.toEntity() },
    foodItems = foodItems.map { it.toEntity() },
    mealLogs = mealLogs.map { it.toEntity() },
    recipes = recipes.map { it.toEntity() },
    recipeIngredients = recipeIngredients.map { it.toEntity() },
    waterLogs = waterLogs.map { it.toEntity() },
    exercises = exercises.map { it.toEntity() },
    workoutSessions = workoutSessions.map { it.toEntity() },
    workoutSets = workoutSets.map { it.toEntity() },
    recoveryChecks = recoveryChecks.map { it.toEntity() },
    bodyMeasurements = bodyMeasurements.map { it.toEntity() },
    progressPhotos = progressPhotos.map { it.toEntity() },
    sleepEntries = sleepEntries.map { it.toEntity() },
    studyFolders = studyFolders.map { it.toEntity() },
    studyNotes = studyNotes.map { it.toEntity() },
    studyTags = studyTags.map { it.toEntity() },
    studyNoteTagCrossRefs = studyNoteTagCrossRefs.map { it.toEntity() },
    studySessions = studySessions.map { it.toEntity() },
    examCountdowns = examCountdowns.map { it.toEntity() },
    activeTimers = activeTimers.map { it.toEntity() },
    activeWorkoutSessions = activeWorkoutSessions.map { it.toEntity() },
    pantryItems = pantryItems.map { it.toEntity() },
    shoppingListItems = shoppingListItems.map { it.toEntity() },
    mealPlans = mealPlans.map { it.toEntity() },
    mealPlanItems = mealPlanItems.map { it.toEntity() },
    workoutPrograms = workoutPrograms.map { it.toEntity() },
    workoutProgramExercises = workoutProgramExercises.map { it.toEntity() },
    aiMealAnalyses = aiMealAnalyses.map { it.toEntity() },
    aiBodyAnalyses = aiBodyAnalyses.map { it.toEntity() },
    weeklyCheckIns = weeklyCheckIns.map { it.toEntity() },
    aiCoachMessages = aiCoachMessages.map { it.toEntity() }
)

private fun UserProfileEntity.toDto() = UserProfileDto(
    id = id,
    birthDateIso = birthDateIso,
    sex = sex,
    heightCm = heightCm,
    weightKg = weightKg,
    activityLevel = activityLevel,
    goal = goal,
    weeklyTrainingTarget = weeklyTrainingTarget,
    sleepTargetHours = sleepTargetHours,
    lockMode = lockMode,
    adaptiveKcalOverride = adaptiveKcalOverride,
    activeProgramId = activeProgramId,
    activeProgramNextDayIndex = activeProgramNextDayIndex
)

private fun UserProfileDto.toEntity() = UserProfileEntity(
    id = id,
    birthDateIso = birthDateIso,
    sex = sex,
    heightCm = heightCm,
    weightKg = weightKg,
    activityLevel = activityLevel,
    goal = goal,
    weeklyTrainingTarget = weeklyTrainingTarget,
    sleepTargetHours = sleepTargetHours,
    lockMode = lockMode,
    adaptiveKcalOverride = adaptiveKcalOverride,
    activeProgramId = activeProgramId,
    activeProgramNextDayIndex = activeProgramNextDayIndex
)

private fun FoodItemEntity.toDto() = FoodItemDto(
    id = id,
    canonicalId = canonicalId,
    barcode = barcode,
    name = name,
    kcalPer100g = kcalPer100g,
    proteinPer100g = proteinPer100g,
    carbsPer100g = carbsPer100g,
    fatPer100g = fatPer100g,
    gramsPerPiece = gramsPerPiece,
    densityGPerMl = densityGPerMl,
    sourceAttribution = sourceAttribution
)

private fun FoodItemDto.toEntity() = FoodItemEntity(
    id = id,
    canonicalId = canonicalId,
    barcode = barcode,
    name = name,
    kcalPer100g = kcalPer100g,
    proteinPer100g = proteinPer100g,
    carbsPer100g = carbsPer100g,
    fatPer100g = fatPer100g,
    gramsPerPiece = gramsPerPiece,
    densityGPerMl = densityGPerMl,
    sourceAttribution = sourceAttribution
)

private fun MealLogEntity.toDto() = MealLogDto(
    id = id,
    dateIso = dateIso,
    mealSlot = mealSlot,
    foodItemId = foodItemId,
    recipeId = recipeId,
    displayName = displayName,
    amount = amount,
    unit = unit,
    gramsResolved = gramsResolved,
    kcal = kcal,
    proteinG = proteinG,
    carbsG = carbsG,
    fatG = fatG,
    loggedAtEpochMillis = loggedAtEpochMillis
)

private fun MealLogDto.toEntity() = MealLogEntity(
    id = id,
    dateIso = dateIso,
    mealSlot = mealSlot,
    foodItemId = foodItemId,
    recipeId = recipeId,
    displayName = displayName,
    amount = amount,
    unit = unit,
    gramsResolved = gramsResolved,
    kcal = kcal,
    proteinG = proteinG,
    carbsG = carbsG,
    fatG = fatG,
    loggedAtEpochMillis = loggedAtEpochMillis
)

private fun RecipeEntity.toDto() = RecipeDto(
    id = id,
    name = name,
    servings = servings,
    notes = notes,
    createdAtEpochMillis = createdAtEpochMillis,
    cuisineTag = cuisineTag,
    dietTagsCsv = dietTagsCsv,
    prepMinutes = prepMinutes
)

private fun RecipeDto.toEntity() = RecipeEntity(
    id = id,
    name = name,
    servings = servings,
    notes = notes,
    createdAtEpochMillis = createdAtEpochMillis,
    cuisineTag = cuisineTag,
    dietTagsCsv = dietTagsCsv,
    prepMinutes = prepMinutes
)

private fun RecipeIngredientEntity.toDto() = RecipeIngredientDto(
    id = id,
    recipeId = recipeId,
    foodItemId = foodItemId,
    amount = amount,
    unit = unit,
    gramsResolved = gramsResolved
)

private fun RecipeIngredientDto.toEntity() = RecipeIngredientEntity(
    id = id,
    recipeId = recipeId,
    foodItemId = foodItemId,
    amount = amount,
    unit = unit,
    gramsResolved = gramsResolved
)

private fun WaterLogEntity.toDto() = WaterLogDto(
    id = id,
    dateIso = dateIso,
    amountMl = amountMl,
    loggedAtEpochMillis = loggedAtEpochMillis
)

private fun WaterLogDto.toEntity() = WaterLogEntity(
    id = id,
    dateIso = dateIso,
    amountMl = amountMl,
    loggedAtEpochMillis = loggedAtEpochMillis
)

private fun ExerciseEntity.toDto() = ExerciseDto(
    id = id,
    canonicalId = canonicalId,
    name = name,
    category = category,
    primaryMuscle = primaryMuscle,
    equipment = equipment,
    instructions = instructions,
    isCustom = isCustom,
    isFavorite = isFavorite
)

private fun ExerciseDto.toEntity() = ExerciseEntity(
    id = id,
    canonicalId = canonicalId,
    name = name,
    category = category,
    primaryMuscle = primaryMuscle,
    equipment = equipment,
    instructions = instructions,
    isCustom = isCustom,
    isFavorite = isFavorite
)

private fun WorkoutSessionEntity.toDto() = WorkoutSessionDto(
    id = id,
    dateIso = dateIso,
    title = title,
    startedAtEpochMillis = startedAtEpochMillis,
    endedAtEpochMillis = endedAtEpochMillis,
    durationMinutes = durationMinutes,
    notes = notes,
    externalSource = externalSource,
    externalSyncId = externalSyncId,
    workoutType = workoutType,
    distanceKm = distanceKm,
    burnedKcal = burnedKcal
)

private fun WorkoutSessionDto.toEntity() = WorkoutSessionEntity(
    id = id,
    dateIso = dateIso,
    title = title,
    startedAtEpochMillis = startedAtEpochMillis,
    endedAtEpochMillis = endedAtEpochMillis,
    durationMinutes = durationMinutes,
    notes = notes,
    externalSource = externalSource,
    externalSyncId = externalSyncId,
    workoutType = workoutType,
    distanceKm = distanceKm,
    burnedKcal = burnedKcal
)

private fun WorkoutSetEntity.toDto() = WorkoutSetDto(
    id = id,
    sessionId = sessionId,
    exerciseId = exerciseId,
    setOrder = setOrder,
    weightKg = weightKg,
    reps = reps,
    distanceKm = distanceKm,
    durationSeconds = durationSeconds,
    rpe = rpe,
    isWarmup = isWarmup,
    completed = completed
)

private fun WorkoutSetDto.toEntity() = WorkoutSetEntity(
    id = id,
    sessionId = sessionId,
    exerciseId = exerciseId,
    setOrder = setOrder,
    weightKg = weightKg,
    reps = reps,
    distanceKm = distanceKm,
    durationSeconds = durationSeconds,
    rpe = rpe,
    isWarmup = isWarmup,
    completed = completed
)

private fun RecoveryCheckEntity.toDto() = RecoveryCheckDto(
    id = id,
    dateIso = dateIso,
    soreness = soreness,
    energy = energy,
    stress = stress,
    sleepQuality = sleepQuality,
    notes = notes,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun RecoveryCheckDto.toEntity() = RecoveryCheckEntity(
    id = id,
    dateIso = dateIso,
    soreness = soreness,
    energy = energy,
    stress = stress,
    sleepQuality = sleepQuality,
    notes = notes,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun BodyMeasurementEntity.toDto() = BodyMeasurementDto(
    id = id,
    dateIso = dateIso,
    weightKg = weightKg,
    bodyFatPercent = bodyFatPercent,
    waistCm = waistCm,
    chestCm = chestCm,
    armCm = armCm,
    thighCm = thighCm,
    notes = notes,
    externalSource = externalSource,
    externalSyncId = externalSyncId
)

private fun BodyMeasurementDto.toEntity() = BodyMeasurementEntity(
    id = id,
    dateIso = dateIso,
    weightKg = weightKg,
    bodyFatPercent = bodyFatPercent,
    waistCm = waistCm,
    chestCm = chestCm,
    armCm = armCm,
    thighCm = thighCm,
    notes = notes,
    externalSource = externalSource,
    externalSyncId = externalSyncId
)

private fun ProgressPhotoEntity.toDto() = ProgressPhotoDto(
    id = id,
    dateIso = dateIso,
    relativePath = relativePath,
    pose = pose,
    notes = notes,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun ProgressPhotoDto.toEntity() = ProgressPhotoEntity(
    id = id,
    dateIso = dateIso,
    relativePath = relativePath,
    pose = pose,
    notes = notes,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun SleepEntryEntity.toDto() = SleepEntryDto(
    id = id,
    dateIso = dateIso,
    durationMinutes = durationMinutes,
    source = source,
    externalSource = externalSource,
    externalSyncId = externalSyncId,
    entryType = entryType
)

private fun SleepEntryDto.toEntity() = SleepEntryEntity(
    id = id,
    dateIso = dateIso,
    durationMinutes = durationMinutes,
    source = source,
    externalSource = externalSource,
    externalSyncId = externalSyncId,
    entryType = entryType
)

private fun StudyFolderEntity.toDto() = StudyFolderDto(
    id = id,
    parentFolderId = parentFolderId,
    name = name,
    sortOrder = sortOrder,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun StudyFolderDto.toEntity() = StudyFolderEntity(
    id = id,
    parentFolderId = parentFolderId,
    name = name,
    sortOrder = sortOrder,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun StudyNoteEntity.toDto() = StudyNoteDto(
    id = id,
    folderId = folderId,
    title = title,
    contentMarkdown = contentMarkdown,
    tagsCsv = tagsCsv,
    attachmentPath = attachmentPath,
    updatedAtEpochMillis = updatedAtEpochMillis,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun StudyNoteDto.toEntity() = StudyNoteEntity(
    id = id,
    folderId = folderId,
    title = title,
    contentMarkdown = contentMarkdown,
    tagsCsv = tagsCsv,
    attachmentPath = attachmentPath,
    updatedAtEpochMillis = updatedAtEpochMillis,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun StudyTagEntity.toDto() = StudyTagDto(
    id = id,
    name = name
)

private fun StudyTagDto.toEntity() = StudyTagEntity(
    id = id,
    name = name
)

private fun StudyNoteTagCrossRef.toDto() = StudyNoteTagCrossRefDto(
    noteId = noteId,
    tagId = tagId
)

private fun StudyNoteTagCrossRefDto.toEntity() = StudyNoteTagCrossRef(
    noteId = noteId,
    tagId = tagId
)

private fun StudySessionEntity.toDto() = StudySessionDto(
    id = id,
    dateIso = dateIso,
    folderId = folderId,
    noteId = noteId,
    subject = subject,
    focusMinutes = focusMinutes,
    startedAtEpochMillis = startedAtEpochMillis,
    endedAtEpochMillis = endedAtEpochMillis,
    completed = completed,
    isReading = isReading,
    notes = notes
)

private fun StudySessionDto.toEntity() = StudySessionEntity(
    id = id,
    dateIso = dateIso,
    folderId = folderId,
    noteId = noteId,
    subject = subject,
    focusMinutes = focusMinutes,
    startedAtEpochMillis = startedAtEpochMillis,
    endedAtEpochMillis = endedAtEpochMillis,
    completed = completed,
    isReading = isReading,
    notes = notes
)

private fun ExamCountdownEntity.toDto() = ExamCountdownDto(
    id = id,
    title = title,
    subject = subject,
    examDateIso = examDateIso,
    targetStudyHours = targetStudyHours,
    notes = notes,
    folderId = folderId
)

private fun ExamCountdownDto.toEntity() = ExamCountdownEntity(
    id = id,
    title = title,
    subject = subject,
    examDateIso = examDateIso,
    targetStudyHours = targetStudyHours,
    notes = notes,
    folderId = folderId
)

private fun ActiveTimerEntity.toDto() = ActiveTimerDto(
    id = id,
    kind = kind,
    label = label,
    durationSeconds = durationSeconds,
    targetEndEpochMillis = targetEndEpochMillis,
    pausedRemainingSeconds = pausedRemainingSeconds,
    isRunning = isRunning,
    startedAtEpochMillis = startedAtEpochMillis
)

private fun ActiveTimerDto.toEntity() = ActiveTimerEntity(
    id = id,
    kind = kind,
    label = label,
    durationSeconds = durationSeconds,
    targetEndEpochMillis = targetEndEpochMillis,
    pausedRemainingSeconds = pausedRemainingSeconds,
    isRunning = isRunning,
    startedAtEpochMillis = startedAtEpochMillis
)

private fun ActiveWorkoutSessionEntity.toDto() = ActiveWorkoutSessionDto(
    id = id,
    workoutType = workoutType,
    title = title,
    startedAtEpochMillis = startedAtEpochMillis,
    accumulatedActiveSeconds = accumulatedActiveSeconds,
    pausedAtEpochMillis = pausedAtEpochMillis,
    isActive = isActive
)

private fun ActiveWorkoutSessionDto.toEntity() = ActiveWorkoutSessionEntity(
    id = id,
    workoutType = workoutType,
    title = title,
    startedAtEpochMillis = startedAtEpochMillis,
    accumulatedActiveSeconds = accumulatedActiveSeconds,
    pausedAtEpochMillis = pausedAtEpochMillis,
    isActive = isActive
)

private fun PantryItemEntity.toDto() = PantryItemDto(
    id = id,
    foodItemId = foodItemId,
    canonicalId = canonicalId,
    displayName = displayName,
    amount = amount,
    unit = unit,
    updatedAtEpochMillis = updatedAtEpochMillis
)

private fun PantryItemDto.toEntity() = PantryItemEntity(
    id = id,
    foodItemId = foodItemId,
    canonicalId = canonicalId,
    displayName = displayName,
    amount = amount,
    unit = unit,
    updatedAtEpochMillis = updatedAtEpochMillis
)

private fun ShoppingListItemEntity.toDto() = ShoppingListItemDto(
    id = id,
    canonicalId = canonicalId,
    displayName = displayName,
    amount = amount,
    unit = unit,
    checked = checked,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun ShoppingListItemDto.toEntity() = ShoppingListItemEntity(
    id = id,
    canonicalId = canonicalId,
    displayName = displayName,
    amount = amount,
    unit = unit,
    checked = checked,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun MealPlanEntity.toDto() = MealPlanDto(
    id = id, title = title, daysCount = daysCount, mealsPerDay = mealsPerDay,
    targetKcal = targetKcal, cuisinesCsv = cuisinesCsv, dietsCsv = dietsCsv,
    generatedByAi = generatedByAi, createdAtEpochMillis = createdAtEpochMillis
)

private fun MealPlanDto.toEntity() = MealPlanEntity(
    id = id, title = title, daysCount = daysCount, mealsPerDay = mealsPerDay,
    targetKcal = targetKcal, cuisinesCsv = cuisinesCsv, dietsCsv = dietsCsv,
    generatedByAi = generatedByAi, createdAtEpochMillis = createdAtEpochMillis
)

private fun MealPlanItemEntity.toDto() = MealPlanItemDto(
    id = id, planId = planId, dayIndex = dayIndex, mealSlot = mealSlot, dishName = dishName,
    cuisineTag = cuisineTag, prepMinutes = prepMinutes, ingredientsText = ingredientsText,
    instructions = instructions, kcal = kcal, proteinG = proteinG, carbsG = carbsG,
    fatG = fatG, loggedMealId = loggedMealId
)

private fun MealPlanItemDto.toEntity() = MealPlanItemEntity(
    id = id, planId = planId, dayIndex = dayIndex, mealSlot = mealSlot, dishName = dishName,
    cuisineTag = cuisineTag, prepMinutes = prepMinutes, ingredientsText = ingredientsText,
    instructions = instructions, kcal = kcal, proteinG = proteinG, carbsG = carbsG,
    fatG = fatG, loggedMealId = loggedMealId
)

private fun WorkoutProgramEntity.toDto() = WorkoutProgramDto(
    id = id, name = name, location = location, level = level,
    daysPerWeek = daysPerWeek, goalTag = goalTag, description = description
)

private fun WorkoutProgramDto.toEntity() = WorkoutProgramEntity(
    id = id, name = name, location = location, level = level,
    daysPerWeek = daysPerWeek, goalTag = goalTag, description = description
)

private fun WorkoutProgramExerciseEntity.toDto() = WorkoutProgramExerciseDto(
    id = id, programId = programId, dayIndex = dayIndex, dayTitle = dayTitle,
    exerciseOrder = exerciseOrder, exerciseCanonicalId = exerciseCanonicalId,
    targetSets = targetSets, repRange = repRange, restSeconds = restSeconds
)

private fun WorkoutProgramExerciseDto.toEntity() = WorkoutProgramExerciseEntity(
    id = id, programId = programId, dayIndex = dayIndex, dayTitle = dayTitle,
    exerciseOrder = exerciseOrder, exerciseCanonicalId = exerciseCanonicalId,
    targetSets = targetSets, repRange = repRange, restSeconds = restSeconds
)

private fun AiMealAnalysisEntity.toDto() = AiMealAnalysisDto(
    id = id, dateIso = dateIso, dishName = dishName, cuisineTag = cuisineTag,
    sourceKind = sourceKind, componentsJson = componentsJson, kcal = kcal,
    proteinG = proteinG, carbsG = carbsG, fatG = fatG, fiberG = fiberG,
    qualityScore = qualityScore, verdictDe = verdictDe, tipsText = tipsText,
    mealLogId = mealLogId, createdAtEpochMillis = createdAtEpochMillis
)

private fun AiMealAnalysisDto.toEntity() = AiMealAnalysisEntity(
    id = id, dateIso = dateIso, dishName = dishName, cuisineTag = cuisineTag,
    sourceKind = sourceKind, componentsJson = componentsJson, kcal = kcal,
    proteinG = proteinG, carbsG = carbsG, fatG = fatG, fiberG = fiberG,
    qualityScore = qualityScore, verdictDe = verdictDe, tipsText = tipsText,
    mealLogId = mealLogId, createdAtEpochMillis = createdAtEpochMillis
)

private fun AiBodyAnalysisEntity.toDto() = AiBodyAnalysisDto(
    id = id, dateIso = dateIso, postureNotes = postureNotes,
    muscleBalanceNotes = muscleBalanceNotes, focusRecommendations = focusRecommendations,
    disclaimerDe = disclaimerDe, createdAtEpochMillis = createdAtEpochMillis
)

private fun AiBodyAnalysisDto.toEntity() = AiBodyAnalysisEntity(
    id = id, dateIso = dateIso, postureNotes = postureNotes,
    muscleBalanceNotes = muscleBalanceNotes, focusRecommendations = focusRecommendations,
    disclaimerDe = disclaimerDe, createdAtEpochMillis = createdAtEpochMillis
)

private fun WeeklyCheckInEntity.toDto() = WeeklyCheckInDto(
    id = id, weekEndDateIso = weekEndDateIso, avgWeightKg = avgWeightKg,
    weightDeltaKg = weightDeltaKg, estimatedTdeeKcal = estimatedTdeeKcal,
    recommendedKcal = recommendedKcal, previousKcal = previousKcal,
    actionPlanText = actionPlanText, accepted = accepted,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun WeeklyCheckInDto.toEntity() = WeeklyCheckInEntity(
    id = id, weekEndDateIso = weekEndDateIso, avgWeightKg = avgWeightKg,
    weightDeltaKg = weightDeltaKg, estimatedTdeeKcal = estimatedTdeeKcal,
    recommendedKcal = recommendedKcal, previousKcal = previousKcal,
    actionPlanText = actionPlanText, accepted = accepted,
    createdAtEpochMillis = createdAtEpochMillis
)

private fun AiCoachMessageEntity.toDto() = AiCoachMessageDto(
    id = id, role = role, content = content, createdAtEpochMillis = createdAtEpochMillis
)

private fun AiCoachMessageDto.toEntity() = AiCoachMessageEntity(
    id = id, role = role, content = content, createdAtEpochMillis = createdAtEpochMillis
)

@OptIn(ExperimentalEncodingApi::class)
class BackupManager(
    private val db: FitStudyDatabase,
    private val storage: FileStoragePort,
    private val crypto: BackupCryptoPort,
    private val clock: AppClock
) {
    private data class ValidatedFile(
        val category: PrivateFileCategory,
        val fileName: String,
        val bytes: ByteArray
    )

    suspend fun exportEncryptedBackup(password: String): ByteArray {
        require(password.length >= MIN_PASSWORD_LENGTH) {
            "Backup-Passwort muss mindestens $MIN_PASSWORD_LENGTH Zeichen lang sein."
        }

        val dbSnapshot = db.backupDao().captureSnapshot().toBackupDbSnapshot()
        val privateFiles = buildList {
            for (category in BACKED_UP_CATEGORIES) {
                for (rawFileName in storage.listFiles(category)) {
                    val safeName = AppLockController.sanitizeFileName(rawFileName)
                    val bytes = storage.readBytes(category, safeName) ?: continue
                    add(
                        BackupPrivateFile(
                            category = category.name,
                            fileName = safeName,
                            contentBase64 = Base64.encode(bytes)
                        )
                    )
                }
            }
        }

        val manifest = BackupManifest(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            createdAtEpochMillis = clock.nowEpochMillis(),
            appVersion = DEFAULT_APP_VERSION,
            fileCount = privateFiles.size
        )
        val payload = BackupPayload(
            manifest = manifest,
            dbSnapshot = dbSnapshot,
            privateFiles = privateFiles
        )
        val plainBytes = backupJson.encodeToString(BackupPayload.serializer(), payload).encodeToByteArray()
        return crypto.encrypt(plainBytes, password)
    }

    suspend fun restoreEncryptedBackup(password: String, archiveBytes: ByteArray): RestoreResult {
        if (password.isEmpty()) {
            return RestoreResult.Failed("Backup-Passwort darf nicht leer sein.")
        }
        if (archiveBytes.isEmpty()) {
            return RestoreResult.Failed("Backup-Datei ist leer.")
        }

        // 1. Decrypt strictly in memory before touching live DB or files.
        val plainBytes = try {
            crypto.decrypt(archiveBytes, password)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return RestoreResult.Failed("Entschlüsselung fehlgeschlagen: ${e.message ?: e::class.simpleName}")
        }

        // 2. Parse JSON & validate manifest, schema version, and file entries before mutating state.
        val payload = try {
            val jsonText = plainBytes.decodeToString(throwOnInvalidSequence = true)
            backupJson.decodeFromString(BackupPayload.serializer(), jsonText)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return RestoreResult.Failed("Backup-Inhalt ist beschädigt: ${e.message ?: e::class.simpleName}")
        }

        if (payload.manifest.schemaVersion !in SUPPORTED_SCHEMA_VERSIONS) {
            return RestoreResult.Failed(
                "Nicht unterstützte Backup-Schema-Version: ${payload.manifest.schemaVersion}"
            )
        }
        if (payload.manifest.fileCount != payload.privateFiles.size) {
            return RestoreResult.Failed(
                "Backup-Manifest inkonsistent: erwartet ${payload.manifest.fileCount} Dateien, gefunden ${payload.privateFiles.size}."
            )
        }

        val validatedFiles = try {
            validateAndDecodeFiles(payload.privateFiles)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return RestoreResult.Failed("Ungültige Dateieinträge im Backup: ${e.message ?: e::class.simpleName}")
        }

        val rawSnapshot = payload.dbSnapshot.toDatabaseSnapshot()
        val entitySnapshot = try {
            rawSnapshot.copy(
                studyFolders = sortStudyFoldersTopologically(rawSnapshot.studyFolders)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            return RestoreResult.Failed(
                "Ungültige Ordnerstruktur im Backup: ${e.message ?: e::class.simpleName}"
            )
        }

        // 3. Stage private files with rollback tracking, then replace DB atomically in one transaction.
        val existingFilesByCategory = BACKED_UP_CATEGORIES.associateWith { category ->
            storage.listFiles(category).toSet()
        }
        val restoredKeys = validatedFiles.map { it.category to it.fileName }.toSet()
        val overwrittenOriginals = mutableMapOf<Pair<PrivateFileCategory, String>, ByteArray>()
        val newlyWrittenKeys = mutableListOf<Pair<PrivateFileCategory, String>>()

        try {
            for (file in validatedFiles) {
                val key = file.category to file.fileName
                if (file.fileName in existingFilesByCategory[file.category].orEmpty()) {
                    val existingBytes = storage.readBytes(file.category, file.fileName)
                    if (existingBytes != null) {
                        overwrittenOriginals[key] = existingBytes
                    } else {
                        newlyWrittenKeys.add(key)
                    }
                } else {
                    newlyWrittenKeys.add(key)
                }
                storage.saveBytes(file.category, file.fileName, file.bytes)
            }

            db.backupDao().replaceAllSnapshot(entitySnapshot)
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                rollbackFiles(overwrittenOriginals, newlyWrittenKeys)
            }
            throw ce
        } catch (e: Exception) {
            val rollbackFailures = withContext(NonCancellable) {
                rollbackFiles(overwrittenOriginals, newlyWrittenKeys)
            }
            val causeSummary = e.message ?: e::class.simpleName
            return if (rollbackFailures.isEmpty()) {
                RestoreResult.Failed(
                    "Wiederherstellung fehlgeschlagen (Datenbestand unverändert): $causeSummary"
                )
            } else {
                RestoreResult.Failed(
                    "Wiederherstellung fehlgeschlagen mit unvollständigem Datei-Rollback " +
                        "(Warnung: private Dateien möglicherweise teilweise verändert; Fehler: " +
                        "${rollbackFailures.joinToString("; ")}): $causeSummary"
                )
            }
        }

        // 4. Clean up obsolete private files only after DB commit succeeds.
        for ((category, existingNames) in existingFilesByCategory) {
            for (existingName in existingNames) {
                if ((category to existingName) !in restoredKeys) {
                    runCatching { storage.deleteFile(category, existingName) }
                }
            }
        }

        return RestoreResult.Success(payload.manifest)
    }

    private fun validateAndDecodeFiles(rawFiles: List<BackupPrivateFile>): List<ValidatedFile> {
        val seenKeys = mutableSetOf<Pair<PrivateFileCategory, String>>()
        return rawFiles.map { entry ->
            val category = BACKED_UP_CATEGORIES.firstOrNull { it.name == entry.category }
                ?: throw IllegalArgumentException("Nicht erlaubte Dateikategorie: ${entry.category}")
            val safeName = AppLockController.sanitizeFileName(entry.fileName)
            val key = category to safeName
            require(seenKeys.add(key)) { "Doppelte Datei im Backup: ${category.name}/$safeName" }
            val bytes = Base64.decode(entry.contentBase64)
            ValidatedFile(category = category, fileName = safeName, bytes = bytes)
        }
    }

    private suspend fun rollbackFiles(
        overwrittenOriginals: Map<Pair<PrivateFileCategory, String>, ByteArray>,
        newlyWrittenKeys: List<Pair<PrivateFileCategory, String>>
    ): List<String> {
        val failures = mutableListOf<String>()
        for ((category, fileName) in newlyWrittenKeys) {
            val deleted = try {
                storage.deleteFile(category, fileName)
            } catch (e: Exception) {
                failures.add("DELETE ${category.name}/$fileName: ${e.message ?: e::class.simpleName}")
                continue
            }
            if (!deleted) {
                val stillExists = runCatching { storage.readBytes(category, fileName) != null }
                    .getOrDefault(true)
                if (stillExists) {
                    failures.add("DELETE ${category.name}/$fileName konnte Datei nicht entfernen")
                }
            }
        }
        for ((key, originalBytes) in overwrittenOriginals) {
            try {
                storage.saveBytes(key.first, key.second, originalBytes)
            } catch (e: Exception) {
                failures.add("RESTORE ${key.first.name}/${key.second}: ${e.message ?: e::class.simpleName}")
            }
        }
        return failures
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 3
        private const val MIN_PASSWORD_LENGTH = 6
        private const val DEFAULT_APP_VERSION = "2.0.0"

        private val SUPPORTED_SCHEMA_VERSIONS = setOf(1, 2, CURRENT_SCHEMA_VERSION)
        private val BACKED_UP_CATEGORIES = listOf(
            PrivateFileCategory.PROGRESS_PHOTOS,
            PrivateFileCategory.STUDY_ATTACHMENTS
        )

        private val backupJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
