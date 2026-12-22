package com.fitstudy.shared.domain.training

import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.WorkoutProgramEntity
import com.fitstudy.shared.db.WorkoutProgramExerciseEntity

data class ProgramExerciseItem(
    val spec: WorkoutProgramExerciseEntity,
    val exercise: ExerciseEntity?
)

data class ProgramDayPlan(
    val dayIndex: Int,
    val dayTitle: String,
    val exercises: List<ProgramExerciseItem>
)

data class WorkoutProgramDetail(
    val program: WorkoutProgramEntity,
    val days: List<ProgramDayPlan>
)

class WorkoutProgramRepository(
    private val db: FitStudyDatabase
) {
    suspend fun listPrograms(): List<WorkoutProgramEntity> =
        db.workoutProgramDao().getAllPrograms()

    suspend fun getProgramDetail(programId: String): WorkoutProgramDetail? {
        val program = db.workoutProgramDao().getProgramById(programId) ?: return null
        val rows = db.workoutProgramDao().exercisesForProgram(programId)
        val byDay = rows.groupBy { it.dayIndex }.toList().sortedBy { it.first }
        val days = byDay.map { (dayIndex, items) ->
            val sorted = items.sortedBy { it.exerciseOrder }
            ProgramDayPlan(
                dayIndex = dayIndex,
                dayTitle = sorted.firstOrNull()?.dayTitle ?: "Tag ${dayIndex + 1}",
                exercises = sorted.map { row ->
                    ProgramExerciseItem(
                        spec = row,
                        exercise = db.exerciseDao().getByCanonicalId(row.exerciseCanonicalId)
                    )
                }
            )
        }
        return WorkoutProgramDetail(program = program, days = days)
    }

    suspend fun activateProgram(
        programId: String,
        syncWeeklyTarget: Boolean = false
    ): Boolean {
        val program = db.workoutProgramDao().getProgramById(programId) ?: return false
        val profile = db.userProfileDao().getProfile() ?: return false
        val updated = profile.copy(
            activeProgramId = program.id,
            activeProgramNextDayIndex = 0,
            weeklyTrainingTarget = if (syncWeeklyTarget) {
                program.daysPerWeek.coerceIn(1, 7)
            } else {
                profile.weeklyTrainingTarget
            }
        )
        db.userProfileDao().upsert(updated)
        return true
    }

    suspend fun advanceProgramDay(completedDayIndex: Int? = null): Int {
        val profile = db.userProfileDao().getProfile() ?: return 0
        val programId = profile.activeProgramId ?: return 0
        val detail = getProgramDetail(programId) ?: return 0
        val dayCount = detail.days.size.coerceAtLeast(1)
        val base = completedDayIndex ?: profile.activeProgramNextDayIndex
        val nextIndex = (base + 1) % dayCount
        db.userProfileDao().upsert(profile.copy(activeProgramNextDayIndex = nextIndex))
        return nextIndex
    }

    /**
     * Returns same-muscle-group replacement exercises for an ephemeral 1-tap swap during a live workout
     * (e.g., when a gym machine is busy) without mutating the verified program template.
     */
    suspend fun findSwapAlternatives(
        exerciseId: Long,
        excludeExerciseIds: Set<Long> = emptySet()
    ): List<ExerciseEntity> {
        val current = db.exerciseDao().getById(exerciseId) ?: return emptyList()
        val all = db.exerciseDao().getAll()
        val targetTokens = current.primaryMuscle
            .lowercase()
            .split('/', '(', ')', ',', ' ')
            .map { it.trim() }
            .filter { it.length >= 3 }
            .toSet()

        val excluded = excludeExerciseIds + exerciseId
        val sameMuscle = all.filter { candidate ->
            if (candidate.id in excluded) return@filter false
            val candLower = candidate.primaryMuscle.lowercase()
            targetTokens.any { token -> candLower.contains(token) }
        }
        if (sameMuscle.isNotEmpty()) return sameMuscle.take(8)
        return all.filter { it.id !in excluded && it.category == current.category }.take(8)
    }
}
