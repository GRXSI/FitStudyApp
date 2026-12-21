package com.fitstudy.shared.domain.training

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.ActiveTimerEntity
import com.fitstudy.shared.db.ActiveWorkoutSessionEntity
import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.RecoveryCheckEntity
import com.fitstudy.shared.db.WorkoutSessionEntity
import com.fitstudy.shared.db.WorkoutSetEntity
import com.fitstudy.shared.ports.TimerKind
import kotlinx.datetime.LocalDate

data class WorkoutSetInput(
    val exerciseId: Long,
    val weightKg: Double? = null,
    val reps: Int? = null,
    val distanceKm: Double? = null,
    val durationSeconds: Int? = null,
    val rpe: Double? = null,
    val isWarmup: Boolean = false,
    val completed: Boolean = true
) {
    init {
        require(exerciseId > 0L) { "exerciseId must be > 0, got $exerciseId" }
        weightKg?.let {
            require(it >= 0.0 && it.isFinite()) { "weightKg must be finite and >= 0.0, got $it" }
        }
        reps?.let { require(it >= 0) { "reps must be >= 0, got $it" } }
        distanceKm?.let {
            require(it >= 0.0 && it.isFinite()) { "distanceKm must be finite and >= 0.0, got $it" }
        }
        durationSeconds?.let { require(it >= 0) { "durationSeconds must be >= 0, got $it" } }
        rpe?.let { require(it in 1.0..10.0) { "rpe must be in 1.0..10.0, got $it" } }
    }
}

class WorkoutRepository(
    private val db: FitStudyDatabase,
    private val clock: AppClock = SystemAppClock()
) {
    suspend fun logWorkout(
        date: LocalDate = clock.today(),
        title: String,
        type: WorkoutType = WorkoutType.STRENGTH,
        sets: List<WorkoutSetInput> = emptyList(),
        durationMinutes: Int? = null,
        distanceKm: Double? = null,
        enduranceExerciseId: Long? = null,
        notes: String = "",
        startedAtEpochMillis: Long = clock.nowEpochMillis(),
        endedAtEpochMillis: Long? = null,
        burnedKcal: Int? = null,
        weightKgForEstimate: Double = CalorieBurnEstimator.DEFAULT_WEIGHT_KG
    ): Long {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Workout title must not be blank" }
        durationMinutes?.let { require(it >= 0) { "durationMinutes must be >= 0, got $it" } }
        distanceKm?.let {
            require(it >= 0.0 && it.isFinite()) { "distanceKm must be finite and >= 0.0, got $it" }
        }

        val resolvedSets = if (sets.isNotEmpty()) {
            sets.mapIndexed { index, input ->
                WorkoutSetEntity(
                    sessionId = 0L,
                    exerciseId = input.exerciseId,
                    setOrder = index + 1,
                    weightKg = input.weightKg,
                    reps = input.reps,
                    distanceKm = input.distanceKm,
                    durationSeconds = input.durationSeconds,
                    rpe = input.rpe,
                    isWarmup = input.isWarmup,
                    completed = input.completed
                )
            }
        } else if (enduranceExerciseId != null && (distanceKm != null || durationMinutes != null)) {
            listOf(
                WorkoutSetEntity(
                    sessionId = 0L,
                    exerciseId = enduranceExerciseId,
                    setOrder = 1,
                    distanceKm = distanceKm,
                    durationSeconds = durationMinutes?.let { it * SECONDS_PER_MINUTE }
                )
            )
        } else {
            emptyList()
        }

        val resolvedBurnedKcal = burnedKcal ?: if (durationMinutes != null && durationMinutes > 0) {
            CalorieBurnEstimator.estimateBurnedKcal(
                workoutType = type,
                activeSeconds = durationMinutes.toLong() * SECONDS_PER_MINUTE,
                weightKg = weightKgForEstimate,
                completedSetsCount = resolvedSets.count { !it.isWarmup }
            )
        } else {
            0
        }

        val session = WorkoutSessionEntity(
            dateIso = date.toString(),
            title = trimmedTitle,
            startedAtEpochMillis = startedAtEpochMillis,
            endedAtEpochMillis = endedAtEpochMillis,
            durationMinutes = durationMinutes,
            notes = notes.trim(),
            workoutType = type.name,
            distanceKm = distanceKm,
            burnedKcal = resolvedBurnedKcal
        )

        return db.workoutDao().insertSessionWithSets(session, resolvedSets)
    }

    suspend fun startLiveWorkout(
        type: WorkoutType,
        title: String = ""
    ): ActiveWorkoutState {
        val state = ActiveWorkoutEngine.start(
            workoutType = type,
            title = title,
            nowEpochMillis = clock.nowEpochMillis()
        )
        persistActiveWorkout(state)
        return state
    }

    suspend fun loadActiveWorkout(): ActiveWorkoutState? {
        val entity = db.activeWorkoutDao().getActive() ?: return null
        val type = WorkoutType.entries.firstOrNull { it.name == entity.workoutType } ?: WorkoutType.STRENGTH
        return ActiveWorkoutState(
            workoutType = type,
            title = entity.title,
            startedAtEpochMillis = entity.startedAtEpochMillis,
            accumulatedActiveSeconds = entity.accumulatedActiveSeconds,
            pausedAtEpochMillis = entity.pausedAtEpochMillis
        )
    }

    suspend fun pauseLiveWorkout(): ActiveWorkoutState? {
        val current = loadActiveWorkout() ?: return null
        val paused = ActiveWorkoutEngine.pause(current, clock.nowEpochMillis())
        persistActiveWorkout(paused)
        return paused
    }

    suspend fun resumeLiveWorkout(): ActiveWorkoutState? {
        val current = loadActiveWorkout() ?: return null
        val resumed = ActiveWorkoutEngine.resume(current, clock.nowEpochMillis())
        persistActiveWorkout(resumed)
        return resumed
    }

    suspend fun discardLiveWorkout() {
        db.activeWorkoutDao().clear()
    }

    suspend fun finishLiveWorkout(
        sets: List<WorkoutSetInput>,
        distanceKm: Double? = null,
        notes: String = "",
        weightKg: Double = CalorieBurnEstimator.DEFAULT_WEIGHT_KG,
        titleOverride: String? = null
    ): Long {
        val active = loadActiveWorkout()
            ?: throw IllegalStateException("Keine aktive Trainingssession vorhanden.")
        val now = clock.nowEpochMillis()
        val activeSeconds = ActiveWorkoutEngine.elapsedActiveSeconds(active, now)
        val durationMinutes = ((activeSeconds + 30L) / 60L).toInt().coerceAtLeast(1)
        val workingSetsCount = sets.count { !it.isWarmup }
        val burnedKcal = CalorieBurnEstimator.estimateBurnedKcal(
            workoutType = active.workoutType,
            activeSeconds = activeSeconds,
            weightKg = weightKg,
            completedSetsCount = workingSetsCount
        )
        val finalTitle = titleOverride?.trim()?.takeIf { it.isNotEmpty() } ?: active.title
        val sessionId = logWorkout(
            date = clock.today(),
            title = finalTitle,
            type = active.workoutType,
            sets = sets,
            durationMinutes = durationMinutes,
            distanceKm = distanceKm,
            notes = notes,
            startedAtEpochMillis = active.startedAtEpochMillis,
            endedAtEpochMillis = now,
            burnedKcal = burnedKcal,
            weightKgForEstimate = weightKg
        )
        db.activeWorkoutDao().clear()
        return sessionId
    }

    suspend fun burnedKcalOnDate(date: LocalDate): Int =
        db.workoutDao().sessionsForDate(date.toString()).sumOf { it.burnedKcal.coerceAtLeast(0) }

    private suspend fun persistActiveWorkout(state: ActiveWorkoutState) {
        db.activeWorkoutDao().upsert(
            ActiveWorkoutSessionEntity(
                id = 1,
                workoutType = state.workoutType.name,
                title = state.title,
                startedAtEpochMillis = state.startedAtEpochMillis,
                accumulatedActiveSeconds = state.accumulatedActiveSeconds,
                pausedAtEpochMillis = state.pausedAtEpochMillis,
                isActive = true
            )
        )
    }

    suspend fun sessionsForDate(date: LocalDate): List<WorkoutSessionEntity> =
        db.workoutDao().sessionsForDate(date.toString())

    suspend fun setsForSession(sessionId: Long): List<WorkoutSetEntity> =
        db.workoutDao().setsForSession(sessionId)

    suspend fun exerciseHistory(exerciseId: Long): List<ExerciseSessionRecord> {
        val workingSets = db.workoutDao().completedWorkingSetsForExercise(exerciseId)
        return workingSets
            .groupBy { it.sessionId }
            .values
            .map { sessionSets ->
                ExerciseSessionRecord(
                    sets = sessionSets.mapNotNull { set ->
                        val reps = set.reps ?: return@mapNotNull null
                        val weight = set.weightKg ?: 0.0
                        SetEntry(reps = reps, weightKg = weight)
                    }
                )
            }
            .filter { it.sets.isNotEmpty() }
    }

    suspend fun toggleFavoriteExercise(exerciseId: Long): Boolean {
        val existing = db.exerciseDao().getById(exerciseId)
            ?: throw IllegalArgumentException("Exercise $exerciseId not found")
        val nextFavorite = !existing.isFavorite
        db.exerciseDao().updateFavorite(exerciseId, nextFavorite)
        return nextFavorite
    }

    suspend fun listFavorites(): List<ExerciseEntity> =
        db.exerciseDao().getFavorites()

    suspend fun saveRecoveryCheck(
        date: LocalDate,
        soreness: Int,
        stress: Int,
        energy: Int,
        notes: String? = null,
        sleepQuality: Int = energy,
        sleepDebtHours: Double? = null
    ): RecoveryHint {
        require(sleepQuality in 1..5) { "sleepQuality must be in 1..5, got $sleepQuality" }
        val hint = RecoveryAdvisor.evaluate(
            soreness = soreness,
            stress = stress,
            energy = energy,
            sleepDebtHours = sleepDebtHours
        )
        db.recoveryDao().insert(
            RecoveryCheckEntity(
                dateIso = date.toString(),
                soreness = soreness,
                energy = energy,
                stress = stress,
                sleepQuality = sleepQuality,
                notes = notes?.trim().orEmpty(),
                createdAtEpochMillis = clock.nowEpochMillis()
            )
        )
        return hint
    }

    suspend fun recoveryChecksForDate(date: LocalDate): List<RecoveryCheckEntity> =
        db.recoveryDao().checksForDate(date.toString())

    suspend fun saveActiveTimer(state: ActiveTimerState) {
        val now = clock.nowEpochMillis()
        val remaining = TimerEngine.remainingSeconds(state, now)
        db.activeTimerDao().upsert(
            ActiveTimerEntity(
                id = ACTIVE_TIMER_ID,
                kind = state.kind.name,
                label = state.label,
                durationSeconds = remaining,
                targetEndEpochMillis = state.endEpochMillis,
                pausedRemainingSeconds = state.pausedRemainingSeconds,
                isRunning = state.pausedRemainingSeconds == null,
                startedAtEpochMillis = now
            )
        )
    }

    suspend fun loadActiveTimer(): ActiveTimerState? {
        val entity = db.activeTimerDao().getById(ACTIVE_TIMER_ID)
            ?: db.activeTimerDao().getAll().firstOrNull()
            ?: return null
        val kind = TimerKind.entries.firstOrNull { it.name == entity.kind } ?: return null
        return ActiveTimerState(
            kind = kind,
            endEpochMillis = entity.targetEndEpochMillis,
            pausedRemainingSeconds = entity.pausedRemainingSeconds,
            label = entity.label
        )
    }

    suspend fun clearActiveTimer() {
        db.activeTimerDao().deleteById(ACTIVE_TIMER_ID)
    }

    private companion object {
        const val ACTIVE_TIMER_ID = "active_timer"
        const val SECONDS_PER_MINUTE = 60
    }
}
