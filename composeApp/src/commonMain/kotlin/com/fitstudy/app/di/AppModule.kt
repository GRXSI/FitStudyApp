package com.fitstudy.app.di

import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.domain.backup.BackupManager
import com.fitstudy.shared.domain.body.BodyAndSleepRepository
import com.fitstudy.shared.domain.body.ProgressPhotoRepository
import com.fitstudy.shared.domain.dashboard.DashboardSummaryUseCase
import com.fitstudy.shared.domain.nutrition.NutritionRepository
import com.fitstudy.shared.domain.nutrition.OpenFoodFactsClient
import com.fitstudy.shared.domain.nutrition.PantryRepository
import com.fitstudy.shared.domain.nutrition.WaterTracker
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.study.StudyRepository
import com.fitstudy.shared.domain.training.WorkoutRepository
import org.koin.dsl.module

/**
 * Shared Koin module wiring all domain repositories, engines, and the root state holder.
 * Platform modules supply FitStudyDatabase, BiometricPort, FileStoragePort, AiVisionPort,
 * TimerServicePort, and BackupCryptoPort.
 */
val fitStudyAppModule = module {
    single<AppClock> { SystemAppClock() }
    single { UserProfileRepository(db = get(), clock = get()) }
    single { NutritionRepository(db = get(), clock = get()) }
    single { WaterTracker(db = get(), clock = get()) }
    single { OpenFoodFactsClient(db = get()) }
    single { PantryRepository(db = get(), clock = get()) }
    single { WorkoutRepository(db = get(), clock = get()) }
    single { BodyAndSleepRepository(db = get(), clock = get()) }
    single { ProgressPhotoRepository(db = get(), storage = get(), clock = get()) }
    single { StudyRepository(db = get(), clock = get()) }
    single {
        BackupManager(
            db = get(),
            storage = get(),
            crypto = get(),
            clock = get()
        )
    }
    single {
        DashboardSummaryUseCase(
            db = get(),
            clock = get(),
            userProfileRepository = get(),
            nutritionRepository = get(),
            waterTracker = get(),
            workoutRepository = get(),
            bodyAndSleepRepository = get(),
            studyRepository = get()
        )
    }
    single {
        FitStudyRootStateHolder(
            db = get(),
            clock = get(),
            biometricPort = get(),
            fileStoragePort = get(),
            aiVisionPort = get(),
            timerServicePort = get(),
            backupCryptoPort = get(),
            openFoodFactsClient = get(),
            pantryRepository = get(),
            userProfileRepository = get(),
            nutritionRepository = get(),
            waterTracker = get(),
            workoutRepository = get(),
            bodyAndSleepRepository = get(),
            progressPhotoRepository = get(),
            studyRepository = get(),
            backupManager = get(),
            dashboardSummaryUseCase = get(),
            waterReminderStateStore = get()
        )
    }
}
