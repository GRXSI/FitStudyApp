package com.fitstudy.shared.domain.nutrition

import androidx.room.Room
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.SeedDataLoader
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.profile.ActivityLevel
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.training.ExerciseBlueprintResolver
import com.fitstudy.shared.domain.training.WorkoutProgramRepository
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WorldCuisineAndProgramsTest {

    @Test
    fun seedLoader_seeds60PlusWorldDishesSearchableInGermanTransliterationAndArabic() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            val stats = SeedDataLoader.seedIfEmpty(db)
            assertTrue(stats.worldDishesUpserted >= 60, "Expected >=60 world dishes, got ${stats.worldDishesUpserted}")
            assertEquals(6, stats.programsUpserted)

            // Idempotent re-run inserts 0 duplicates
            val second = SeedDataLoader.ensureWorldCuisineAndProgramsSeeded(db)
            assertEquals(0, second.first)
            assertEquals(0, second.second)

            val nutrition = NutritionRepository(db)
            // Syrian/Arabic German name, transliteration & Arabic script search
            assertTrue(nutrition.searchFoods("Makloubeh").any { it.canonicalId == "wc.syr.makloubeh_chicken" })
            assertTrue(nutrition.searchFoods("Maqluba").any { it.canonicalId == "wc.syr.makloubeh_chicken" })
            assertTrue(nutrition.searchFoods("مقلوبة").any { it.canonicalId == "wc.syr.makloubeh_chicken" })
            assertTrue(nutrition.searchFoods("Kibbeh").size >= 2)
            assertTrue(nutrition.searchFoods("فتوش").any { it.canonicalId == "wc.syr.fattoush" })
            // German, Turkish, Asian, Indian
            assertTrue(nutrition.searchFoods("Käsespätzle").any { it.canonicalId == "wc.de.kaesespaetzle" })
            assertTrue(nutrition.searchFoods("Döner").isNotEmpty())
            assertTrue(nutrition.searchFoods("Ramen").isNotEmpty())
            assertTrue(nutrition.searchFoods("Biryani").isNotEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun verifiedWorkoutPrograms_resolveAllExercisesSupportActivationAdvanceSwapAndBlueprints() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        try {
            SeedDataLoader.seedIfEmpty(db)
            val profileRepo = UserProfileRepository(db, object : com.fitstudy.shared.core.AppClock {
                override fun nowEpochMillis(): Long = 1000L
                override fun today(): LocalDate = LocalDate(2026, 12, 22)
            })
            profileRepo.saveProfile(
                UserProfile(
                    birthDate = LocalDate(2002, 1, 1),
                    sex = Sex.MALE,
                    heightCm = 180.0,
                    weightKg = 78.0,
                    activityLevel = ActivityLevel.MODERATE,
                    goal = GoalType.GAIN,
                    weeklyTrainingTarget = 3,
                    sleepTargetHours = 8.0
                )
            )

            val programRepo = WorkoutProgramRepository(db)
            val programs = programRepo.listPrograms()
            assertEquals(6, programs.size)

            // Every single exercise in every verified program must resolve cleanly to a real ExerciseEntity
            for (p in programs) {
                val detail = assertNotNull(programRepo.getProgramDetail(p.id))
                assertTrue(detail.days.isNotEmpty(), "Program ${p.id} has no days")
                for (day in detail.days) {
                    assertTrue(day.exercises.isNotEmpty(), "Program ${p.id} day ${day.dayIndex} has no exercises")
                    for (ex in day.exercises) {
                        assertNotNull(
                            ex.exercise,
                            "Unresolved canonicalId ${ex.spec.exerciseCanonicalId} in program ${p.id}"
                        )
                    }
                }
            }

            // Activate 4-day Upper/Lower without overwriting weeklyTarget, advance day wraps cleanly
            assertTrue(programRepo.activateProgram("prog.gym.upper_lower_4d", syncWeeklyTarget = false))
            assertEquals("prog.gym.upper_lower_4d", profileRepo.loadProfile()?.activeProgramId)
            assertEquals(3, profileRepo.loadProfile()?.weeklyTrainingTarget)
            assertEquals(1, programRepo.advanceProgramDay())
            assertEquals(0, programRepo.advanceProgramDay(completedDayIndex = 3))

            // Ephemeral swap returns same-muscle alternatives excluding current exercise
            val bench = assertNotNull(db.exerciseDao().getByCanonicalId("de.ex.str.bankdruecken_lh"))
            val swaps = programRepo.findSwapAlternatives(bench.id)
            assertTrue(swaps.isNotEmpty())
            assertTrue(swaps.none { it.id == bench.id })

            // Every seeded exercise resolves to a valid blueprint with 3 cues and mistake warning
            val allExercises = db.exerciseDao().getAll()
            assertTrue(allExercises.size >= 50)
            for (ex in allExercises) {
                val bp = ExerciseBlueprintResolver.resolve(ex)
                assertEquals(3, bp.cuesDe.size, "Expected 3 cues for ${ex.name}")
                assertTrue(bp.mistakeWarningDe.isNotBlank())
                assertTrue(bp.primaryMusclesDe.isNotEmpty())
            }
        } finally {
            db.close()
        }
    }
}
