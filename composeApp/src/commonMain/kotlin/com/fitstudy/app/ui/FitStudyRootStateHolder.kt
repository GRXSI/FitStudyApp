package com.fitstudy.app.ui

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.AiBodyAnalysisEntity
import com.fitstudy.shared.db.AiCoachMessageEntity
import com.fitstudy.shared.db.AiMealAnalysisEntity
import com.fitstudy.shared.db.BodyMeasurementEntity
import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.MealLogEntity
import com.fitstudy.shared.db.ProgressPhotoEntity
import com.fitstudy.shared.db.RecipeEntity
import com.fitstudy.shared.db.RecoveryCheckEntity
import com.fitstudy.shared.db.SeedDataLoader
import com.fitstudy.shared.db.SeedStats
import com.fitstudy.shared.db.ShoppingListItemEntity
import com.fitstudy.shared.db.SleepEntryEntity
import com.fitstudy.shared.db.WorkoutProgramEntity
import com.fitstudy.shared.db.WorkoutSessionEntity
import com.fitstudy.shared.domain.ai.GeminiFitnessAiClient
import com.fitstudy.shared.domain.analytics.AdaptiveTdeeEvaluation
import com.fitstudy.shared.domain.analytics.AnalyticsRepository
import com.fitstudy.shared.domain.analytics.DailyWeightPoint
import com.fitstudy.shared.domain.analytics.WeeklyCheckInSummary
import com.fitstudy.shared.domain.backup.BackupManager
import com.fitstudy.shared.domain.backup.CsvJsonExporter
import com.fitstudy.shared.domain.backup.RestoreResult
import com.fitstudy.shared.domain.body.BodyAndSleepRepository
import com.fitstudy.shared.domain.body.BodyFatResult
import com.fitstudy.shared.domain.body.NavyBodyFatCalculator
import com.fitstudy.shared.domain.body.PhotoPose
import com.fitstudy.shared.domain.body.ProgressPhotoRepository
import com.fitstudy.shared.domain.body.SleepDebtCalculator
import com.fitstudy.shared.domain.body.SleepDebtSummary
import com.fitstudy.shared.domain.dashboard.CoachQuickAction
import com.fitstudy.shared.domain.dashboard.DashboardSummary
import com.fitstudy.shared.domain.dashboard.DashboardSummaryUseCase
import com.fitstudy.shared.domain.dashboard.PeriodOverview
import com.fitstudy.shared.domain.nutrition.EuNutritionLabelParser
import com.fitstudy.shared.domain.nutrition.MacroTotals
import com.fitstudy.shared.domain.nutrition.MealPlanRepository
import com.fitstudy.shared.domain.nutrition.NutritionRepository
import com.fitstudy.shared.domain.nutrition.OpenFoodFactsClient
import com.fitstudy.shared.domain.nutrition.PantryItemWithFood
import com.fitstudy.shared.domain.nutrition.PantryRepository
import com.fitstudy.shared.domain.nutrition.ParsedNutritionPer100
import com.fitstudy.shared.domain.nutrition.RecipeIngredientDraft
import com.fitstudy.shared.domain.nutrition.RecipePantryMatch
import com.fitstudy.shared.domain.nutrition.StoredMealPlan
import com.fitstudy.shared.domain.nutrition.WaterTracker
import com.fitstudy.shared.domain.profile.AgeCheckResult
import com.fitstudy.shared.domain.profile.CalorieMacroCalculator
import com.fitstudy.shared.domain.profile.GoalType
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.security.AppLockController
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.domain.security.AppTab
import com.fitstudy.shared.domain.study.StudyRepository
import com.fitstudy.shared.domain.training.ActiveTimerState
import com.fitstudy.shared.domain.training.ActiveWorkoutEngine
import com.fitstudy.shared.domain.training.ActiveWorkoutState
import com.fitstudy.shared.domain.training.CalorieBurnEstimator
import com.fitstudy.shared.domain.training.ExerciseSessionRecord
import com.fitstudy.shared.domain.training.PoseExercise
import com.fitstudy.shared.domain.training.ProgramDayPlan
import com.fitstudy.shared.domain.training.ProgramExerciseItem
import com.fitstudy.shared.domain.training.ProgressionEngine
import com.fitstudy.shared.domain.training.ProgressionFeedback
import com.fitstudy.shared.domain.training.RecoveryHint
import com.fitstudy.shared.domain.training.SetEntry
import com.fitstudy.shared.domain.training.TimerEngine
import com.fitstudy.shared.domain.training.WorkoutProgramDetail
import com.fitstudy.shared.domain.training.WorkoutProgramRepository
import com.fitstudy.shared.domain.training.WorkoutRepository
import com.fitstudy.shared.domain.training.WorkoutSetInput
import com.fitstudy.shared.domain.training.WorkoutType
import com.fitstudy.shared.ports.AiCoachContext
import com.fitstudy.shared.ports.AiCoachTurn
import com.fitstudy.shared.ports.AiConfigStore
import com.fitstudy.shared.ports.AiMealAnalysisResult
import com.fitstudy.shared.ports.AiProviderKind
import com.fitstudy.shared.ports.AiResult
import com.fitstudy.shared.ports.AiVisionPort
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.BiometricPort
import com.fitstudy.shared.ports.CloudQuotaStatus
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.FitnessAiPort
import com.fitstudy.shared.ports.InMemoryAiConfigStore
import com.fitstudy.shared.ports.MealPlanRequest
import com.fitstudy.shared.ports.TimerKind
import com.fitstudy.shared.ports.TimerServicePort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.math.roundToInt

enum class OverviewPeriod(val labelDe: String, val days: Int) {
    WEEK("7 Tage", 7),
    MONTH("30 Tage", 30)
}

data class OnboardingSubmitResult(
    val accepted: Boolean,
    val error: String? = null
)

data class DraftWorkoutSet(
    val exerciseId: Long,
    val exerciseName: String,
    val weightKg: Double,
    val reps: Int,
    val isWarmup: Boolean = false
)

data class FitStudyUiState(
    val isInitializing: Boolean = true,
    val seedStats: SeedStats? = null,
    val today: LocalDate = LocalDate(2026, 1, 1),
    val requiresOnboarding: Boolean = true,
    val onboardingError: String? = null,
    val profile: UserProfile? = null,
    val lockMode: AppLockMode = AppLockMode.OFF,
    val isSessionUnlocked: Boolean = false,
    val showLockGate: Boolean = false,
    val pendingLockedTab: AppTab? = null,
    val selectedTab: AppTab = AppTab.TODAY,
    val statusMessage: String? = null,
    val errorMessage: String? = null,

    // KI-Konfiguration (FitStudy Cloud + optional Gemini & OpenAI)
    val aiProvider: AiProviderKind = AiProviderKind.FITSTUDY_CLOUD,
    val aiModel: String = AiProviderKind.FITSTUDY_CLOUD.defaultModel,
    val hasApiKeyForActiveProvider: Boolean = true,
    val cloudBaseUrl: String = AiProviderKind.FITSTUDY_CLOUD.defaultEndpoint,
    val cloudSignedInEmail: String? = null,
    val cloudSignedInName: String? = null,
    val cloudQuota: CloudQuotaStatus? = null,
    val isTestingAiConnection: Boolean = false,
    val aiConnectionStatus: String? = null,

    // Heute / Dashboard
    val dashboardSummary: DashboardSummary? = null,
    val overviewPeriod: OverviewPeriod = OverviewPeriod.WEEK,
    val periodOverview: PeriodOverview? = null,

    // Ernährung & Weltküche KI + Essensplan
    val foodSearchQuery: String = "",
    val foodSearchResults: List<FoodItemEntity> = emptyList(),
    val onlineFoodSearchQuery: String = "",
    val onlineFoodSearchResults: List<FoodItemEntity> = emptyList(),
    val isSearchingOnline: Boolean = false,
    val onlineSearchStatus: String? = null,
    val mealLogsToday: List<MealLogEntity> = emptyList(),
    val dailyMacros: MacroTotals = MacroTotals(0, 0.0, 0.0, 0.0),
    val dailyWaterMl: Int = 0,
    val waterReminderEnabled: Boolean = false,
    val recipes: List<RecipeEntity> = emptyList(),
    val pantryItems: List<PantryItemWithFood> = emptyList(),
    val recipePantryMatches: List<RecipePantryMatch> = emptyList(),
    val shoppingItems: List<ShoppingListItemEntity> = emptyList(),
    val lastParsedLabel: ParsedNutritionPer100? = null,
    val barcodeStatus: String? = null,
    val isAnalyzingFood: Boolean = false,
    val lastAiMealAnalysis: AiMealAnalysisResult? = null,
    val lastAiMealSourceKind: String = "TEXT",
    val aiMealHistory: List<AiMealAnalysisEntity> = emptyList(),
    val isGeneratingMealPlan: Boolean = false,
    val latestMealPlan: StoredMealPlan? = null,

    // Training & Verifizierte Programme
    val selectedWorkoutType: WorkoutType = WorkoutType.STRENGTH,
    val activeWorkout: ActiveWorkoutState? = null,
    val activeWorkoutElapsedSeconds: Long = 0L,
    val activeWorkoutBurnedKcal: Int = 0,
    val burnedKcalToday: Int = 0,
    val workoutPrograms: List<WorkoutProgramEntity> = emptyList(),
    val activeProgramDetail: WorkoutProgramDetail? = null,
    val selectedProgramDetail: WorkoutProgramDetail? = null,
    val liveSessionQueue: List<ProgramExerciseItem> = emptyList(),
    val activeProgramIdForLive: String? = null,
    val activeProgramDayIndexForLive: Int? = null,
    val favoriteExercises: List<ExerciseEntity> = emptyList(),
    val exerciseSearchQuery: String = "",
    val exerciseCatalog: List<ExerciseEntity> = emptyList(),
    val sessionsToday: List<WorkoutSessionEntity> = emptyList(),
    val draftSets: List<DraftWorkoutSet> = emptyList(),
    val lastProgressionFeedback: ProgressionFeedback? = null,
    val activeTimer: ActiveTimerState? = null,
    val activeTimerRemainingSeconds: Int = 0,
    val recoveryChecksToday: List<RecoveryCheckEntity> = emptyList(),
    val lastRecoveryHint: RecoveryHint? = null,

    // Analyse Tab (TDEE, Check-in, Bodyanalyse, KI-Coach)
    val weeklyCheckIn: WeeklyCheckInSummary? = null,
    val weightTrendPoints: List<DailyWeightPoint> = emptyList(),
    val isRunningBodyAnalysis: Boolean = false,
    val bodyAnalyses: List<AiBodyAnalysisEntity> = emptyList(),
    val coachMessages: List<AiCoachMessageEntity> = emptyList(),
    val isSendingCoachMessage: Boolean = false,

    // Profil & Körper
    val measurements: List<BodyMeasurementEntity> = emptyList(),
    val recentSleep: List<SleepEntryEntity> = emptyList(),
    val sleepDebtSummary: SleepDebtSummary? = null,
    val lastNavyBodyFat: BodyFatResult? = null,
    val selectedPhotoPose: PhotoPose = PhotoPose.FRONT,
    val photosForPose: List<ProgressPhotoEntity> = emptyList(),
    val latestGhostPhotoBytes: ByteArray? = null,
    val compareBeforePhotoBytes: ByteArray? = null,
    val compareAfterPhotoBytes: ByteArray? = null,
    val compareBeforeLabel: String = "",
    val compareAfterLabel: String = ""
)

interface WaterReminderStateStore {
    fun isEnabled(): Boolean
    fun setEnabled(enabled: Boolean)
}

class InMemoryWaterReminderStateStore(
    private var enabled: Boolean = false
) : WaterReminderStateStore {
    override fun isEnabled(): Boolean = enabled
    override fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }
}

class FitStudyRootStateHolder(
    private val db: FitStudyDatabase,
    private val clock: AppClock = SystemAppClock(),
    private val biometricPort: BiometricPort,
    private val fileStoragePort: FileStoragePort,
    val aiVisionPort: AiVisionPort,
    private val timerServicePort: TimerServicePort,
    private val backupCryptoPort: BackupCryptoPort,
    private val aiConfigStore: AiConfigStore = InMemoryAiConfigStore(),
    private val fitnessAiPort: FitnessAiPort = GeminiFitnessAiClient(configStore = aiConfigStore),
    private val openFoodFactsClient: OpenFoodFactsClient = OpenFoodFactsClient(db),
    private val pantryRepository: PantryRepository = PantryRepository(db, clock),
    private val userProfileRepository: UserProfileRepository = UserProfileRepository(db, clock),
    private val nutritionRepository: NutritionRepository = NutritionRepository(db, clock),
    private val waterTracker: WaterTracker = WaterTracker(db, clock),
    private val workoutRepository: WorkoutRepository = WorkoutRepository(db, clock),
    private val workoutProgramRepository: WorkoutProgramRepository = WorkoutProgramRepository(db),
    private val mealPlanRepository: MealPlanRepository = MealPlanRepository(db, fitnessAiPort, pantryRepository, clock),
    private val analyticsRepository: AnalyticsRepository = AnalyticsRepository(db, userProfileRepository, nutritionRepository, clock),
    private val bodyAndSleepRepository: BodyAndSleepRepository = BodyAndSleepRepository(db, clock),
    private val progressPhotoRepository: ProgressPhotoRepository = ProgressPhotoRepository(db, fileStoragePort, clock),
    private val backupManager: BackupManager = BackupManager(db, fileStoragePort, backupCryptoPort, clock),
    private val dashboardSummaryUseCase: DashboardSummaryUseCase = DashboardSummaryUseCase(
        db = db,
        clock = clock,
        userProfileRepository = userProfileRepository,
        nutritionRepository = nutritionRepository,
        waterTracker = waterTracker,
        workoutRepository = workoutRepository,
        bodyAndSleepRepository = bodyAndSleepRepository,
        studyRepository = StudyRepository(db, clock)
    ),
    private val waterReminderStateStore: WaterReminderStateStore = InMemoryWaterReminderStateStore()
) {
    private val _state = MutableStateFlow(
        FitStudyUiState(
            today = clock.today(),
            waterReminderEnabled = waterReminderStateStore.isEnabled(),
            aiProvider = aiConfigStore.getProvider(),
            aiModel = aiConfigStore.getModel(),
            hasApiKeyForActiveProvider = aiConfigStore.hasActiveAiAccess(),
            cloudBaseUrl = aiConfigStore.getBaseUrl(AiProviderKind.FITSTUDY_CLOUD),
            cloudSignedInEmail = aiConfigStore.getSignedInEmail(),
            cloudSignedInName = aiConfigStore.getSignedInName()
        )
    )
    val state: StateFlow<FitStudyUiState> = _state.asStateFlow()

    suspend fun initialize() {
        val seedStats = SeedDataLoader.seedIfEmpty(db)
        val today = clock.today()
        val storedProfile = userProfileRepository.loadProfile()
        val storedLockMode = parseLockMode(storedProfile?.lockMode)
        val lockRecovered = storedProfile != null &&
            storedLockMode != AppLockMode.OFF &&
            !biometricPort.isBiometricAvailable()
        val effectiveProfile = if (lockRecovered) {
            storedProfile!!.copy(lockMode = AppLockMode.OFF.name).also {
                userProfileRepository.saveProfile(it)
            }
        } else {
            storedProfile
        }
        val lockMode = if (lockRecovered) AppLockMode.OFF else storedLockMode
        val activeTimer = workoutRepository.loadActiveTimer()
        val remaining = activeTimer?.let { TimerEngine.remainingSeconds(it, clock.nowEpochMillis()) } ?: 0
        val activeWorkout = workoutRepository.loadActiveWorkout()
        val nowMillis = clock.nowEpochMillis()
        val weightKg = effectiveProfile?.weightKg ?: CalorieBurnEstimator.DEFAULT_WEIGHT_KG
        val activeWorkoutElapsed = activeWorkout?.let { ActiveWorkoutEngine.elapsedActiveSeconds(it, nowMillis) } ?: 0L
        val activeWorkoutBurned = activeWorkout?.let {
            ActiveWorkoutEngine.liveBurnedKcal(
                state = it,
                weightKg = weightKg,
                completedSetsCount = _state.value.draftSets.count { s -> !s.isWarmup },
                nowEpochMillis = nowMillis
            )
        } ?: 0
        val burnedToday = workoutRepository.burnedKcalOnDate(today)
        val reminderEnabled = waterReminderStateStore.isEnabled()
        val programs = workoutProgramRepository.listPrograms()
        val activeProgramDetail = effectiveProfile?.activeProgramId?.let {
            workoutProgramRepository.getProgramDetail(it)
        }
        val activeProvider = aiConfigStore.getProvider()

        _state.update { current ->
            val unlocked = if (lockRecovered) true else current.isSessionUnlocked
            val shouldLock = effectiveProfile != null && AppLockController.requiresAuth(
                mode = lockMode,
                targetTab = current.selectedTab,
                isSessionUnlocked = unlocked
            )
            current.copy(
                isInitializing = false,
                seedStats = seedStats,
                today = today,
                profile = effectiveProfile,
                requiresOnboarding = effectiveProfile == null,
                lockMode = lockMode,
                isSessionUnlocked = unlocked,
                showLockGate = shouldLock,
                pendingLockedTab = if (shouldLock) current.selectedTab else null,
                waterReminderEnabled = reminderEnabled,
                aiProvider = activeProvider,
                aiModel = aiConfigStore.getModel(activeProvider),
                hasApiKeyForActiveProvider = aiConfigStore.hasActiveAiAccess(activeProvider),
                cloudBaseUrl = aiConfigStore.getBaseUrl(AiProviderKind.FITSTUDY_CLOUD),
                cloudSignedInEmail = aiConfigStore.getSignedInEmail(),
                cloudSignedInName = aiConfigStore.getSignedInName(),
                workoutPrograms = programs,
                activeProgramDetail = activeProgramDetail,
                selectedProgramDetail = activeProgramDetail ?: current.selectedProgramDetail,
                activeTimer = activeTimer,
                activeTimerRemainingSeconds = remaining,
                activeWorkout = activeWorkout,
                activeWorkoutElapsedSeconds = activeWorkoutElapsed,
                activeWorkoutBurnedKcal = activeWorkoutBurned,
                burnedKcalToday = burnedToday,
                latestGhostPhotoBytes = if (shouldLock) null else current.latestGhostPhotoBytes,
                compareBeforePhotoBytes = if (shouldLock) null else current.compareBeforePhotoBytes,
                compareAfterPhotoBytes = if (shouldLock) null else current.compareAfterPhotoBytes,
                compareBeforeLabel = if (shouldLock) "" else current.compareBeforeLabel,
                compareAfterLabel = if (shouldLock) "" else current.compareAfterLabel,
                statusMessage = if (lockRecovered) LOCK_DISABLED_WARNING else current.statusMessage
            )
        }

        refreshDashboard()
        if (!_state.value.showLockGate) {
            refreshTab(_state.value.selectedTab)
        }
    }

    suspend fun submitOnboarding(profile: UserProfile): OnboardingSubmitResult {
        val check = userProfileRepository.saveProfile(profile)
        return when (check) {
            is AgeCheckResult.RejectedUnderage -> {
                _state.update {
                    it.copy(
                        requiresOnboarding = true,
                        onboardingError = check.message
                    )
                }
                OnboardingSubmitResult(accepted = false, error = check.message)
            }

            is AgeCheckResult.Allowed -> {
                val lockMode = parseLockMode(profile.lockMode)
                _state.update {
                    it.copy(
                        profile = profile,
                        requiresOnboarding = false,
                        onboardingError = null,
                        lockMode = lockMode,
                        showLockGate = false,
                        statusMessage = "Profil gespeichert. Willkommen bei FitStudy!"
                    )
                }
                refreshDashboard()
                refreshTab(_state.value.selectedTab)
                OnboardingSubmitResult(accepted = true)
            }
        }
    }

    suspend fun updateProfile(profile: UserProfile): OnboardingSubmitResult {
        val normalized = profile.copy(lockMode = _state.value.lockMode.name)
        val (check, adaptiveOverrideReset) = userProfileRepository.updateProfileFromEditor(normalized)
        return when (check) {
            is AgeCheckResult.RejectedUnderage -> {
                _state.update { it.copy(errorMessage = check.message) }
                OnboardingSubmitResult(accepted = false, error = check.message)
            }

            is AgeCheckResult.Allowed -> {
                val reloaded = userProfileRepository.loadProfile() ?: normalized
                val msg = if (adaptiveOverrideReset) {
                    "Profil aktualisiert – adaptives Kalorienziel wurde neu berechnet."
                } else {
                    "Profil & Tagesziele aktualisiert."
                }
                _state.update {
                    it.copy(
                        profile = reloaded,
                        errorMessage = null,
                        statusMessage = msg
                    )
                }
                refreshActiveWorkoutTick()
                refreshDashboard()
                refreshProfileBody()
                OnboardingSubmitResult(accepted = true)
            }
        }
    }

    suspend fun executeCoachAction(action: CoachQuickAction) {
        when (action) {
            CoachQuickAction.START_POMODORO,
            CoachQuickAction.START_WORKOUT -> {
                selectTab(AppTab.TRAINING)
                if (_state.value.activeWorkout == null) {
                    val activeDetail = _state.value.activeProgramDetail
                    val nextDayIdx = _state.value.profile?.activeProgramNextDayIndex ?: 0
                    val nextDay = activeDetail?.days?.getOrNull(nextDayIdx)
                    if (nextDay != null) {
                        startProgramDayAsLiveSession(nextDay)
                    } else {
                        startLiveWorkout(WorkoutType.STRENGTH)
                    }
                }
            }
            CoachQuickAction.START_LIGHT_WORKOUT -> {
                selectTab(AppTab.TRAINING)
                selectWorkoutType(WorkoutType.MOBILITY)
                if (_state.value.activeWorkout == null) {
                    startLiveWorkout(WorkoutType.MOBILITY, "Regenerations-Mobilität")
                }
            }
            CoachQuickAction.LOG_PROTEIN_MEAL -> {
                selectTab(AppTab.NUTRITION)
            }
            CoachQuickAction.LOG_SLEEP -> {
                selectTab(AppTab.PROFILE_BODY)
            }
        }
    }

    // --- AI Provider Configuration (FitStudy Cloud, Gemini & OpenAI) ---

    fun selectAiProvider(provider: AiProviderKind) {
        aiConfigStore.setProvider(provider)
        _state.update {
            it.copy(
                aiProvider = provider,
                aiModel = aiConfigStore.getModel(provider),
                hasApiKeyForActiveProvider = aiConfigStore.hasActiveAiAccess(provider),
                cloudBaseUrl = aiConfigStore.getBaseUrl(AiProviderKind.FITSTUDY_CLOUD),
                cloudSignedInEmail = aiConfigStore.getSignedInEmail(),
                cloudSignedInName = aiConfigStore.getSignedInName(),
                aiConnectionStatus = null
            )
        }
    }

    fun saveCloudBackendUrl(rawUrl: String) {
        val clean = rawUrl.trim().trimEnd('/')
        if (!clean.startsWith("https://") && !clean.startsWith("http://localhost") && !clean.startsWith("http://10.0.2.2")) {
            _state.update {
                it.copy(errorMessage = "Backend-URL muss mit https:// beginnen.")
            }
            return
        }
        aiConfigStore.setBaseUrl(AiProviderKind.FITSTUDY_CLOUD, clean)
        _state.update {
            it.copy(
                cloudBaseUrl = aiConfigStore.getBaseUrl(AiProviderKind.FITSTUDY_CLOUD),
                errorMessage = null,
                statusMessage = "FitStudy Cloud-URL gespeichert."
            )
        }
    }

    fun buildGoogleSignInLaunchUrl(clientState: String): String {
        val base = aiConfigStore.getBaseUrl(AiProviderKind.FITSTUDY_CLOUD).trimEnd('/')
        return "$base/v1/auth/google/start?client_state=$clientState"
    }

    suspend fun handleGoogleAuthCallback(token: String, email: String, name: String, tier: String) {
        try {
            aiConfigStore.setCloudSession(token, email, name, tier)
            aiConfigStore.setProvider(AiProviderKind.FITSTUDY_CLOUD)
            _state.update {
                it.copy(
                    aiProvider = AiProviderKind.FITSTUDY_CLOUD,
                    aiModel = aiConfigStore.getModel(AiProviderKind.FITSTUDY_CLOUD),
                    hasApiKeyForActiveProvider = true,
                    cloudSignedInEmail = aiConfigStore.getSignedInEmail(),
                    cloudSignedInName = aiConfigStore.getSignedInName(),
                    errorMessage = null,
                    statusMessage = "Mit Google angemeldet: $email (10 Gratis-Scans/Tag)!"
                )
            }
            refreshCloudQuota()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(errorMessage = "Anmeldung konnte nicht gespeichert werden: ${e.message ?: "Unbekannter Fehler"}")
            }
        }
    }

    suspend fun signOutCloudAccount() {
        aiConfigStore.clearCloudSession()
        _state.update {
            it.copy(
                cloudSignedInEmail = null,
                cloudSignedInName = null,
                cloudQuota = null,
                statusMessage = "Abgemeldet – du nutzt FitStudy Cloud wieder als Gast (5 Gratis-Scans/Tag)."
            )
        }
        refreshCloudQuota()
    }

    suspend fun refreshCloudQuota() {
        if (aiConfigStore.getProvider() != AiProviderKind.FITSTUDY_CLOUD) return
        when (val res = fitnessAiPort.fetchCloudQuota()) {
            is AiResult.Success -> _state.update {
                it.copy(
                    cloudQuota = res.data,
                    cloudSignedInEmail = aiConfigStore.getSignedInEmail(),
                    cloudSignedInName = aiConfigStore.getSignedInName()
                )
            }
            is AiResult.Error -> _state.update {
                it.copy(
                    cloudSignedInEmail = aiConfigStore.getSignedInEmail(),
                    cloudSignedInName = aiConfigStore.getSignedInName()
                )
            }
        }
    }

    fun saveAiConfig(provider: AiProviderKind, apiKey: String?, model: String) {
        try {
            aiConfigStore.setProvider(provider)
            if (!apiKey.isNullOrBlank()) {
                aiConfigStore.setApiKey(provider, apiKey.trim())
            }
            if (model.isNotBlank()) {
                aiConfigStore.setModel(provider, model.trim())
            }
            _state.update {
                it.copy(
                    aiProvider = provider,
                    aiModel = aiConfigStore.getModel(provider),
                    hasApiKeyForActiveProvider = aiConfigStore.hasActiveAiAccess(provider),
                    aiConnectionStatus = null,
                    errorMessage = null,
                    statusMessage = "KI-Einstellungen für ${provider.name} sicher lokal gespeichert."
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    errorMessage = "API-Key konnte nicht sicher im Android Keystore verschlüsselt werden: ${e.message ?: "Unbekannter Fehler"}"
                )
            }
        }
    }

    fun clearAiKey(provider: AiProviderKind = _state.value.aiProvider) {
        aiConfigStore.clearApiKey(provider)
        _state.update {
            it.copy(
                hasApiKeyForActiveProvider = aiConfigStore.hasActiveAiAccess(it.aiProvider),
                aiConnectionStatus = "API-Schlüssel entfernt.",
                statusMessage = "API-Schlüssel für ${provider.name} gelöscht."
            )
        }
    }

    suspend fun testAiConnection() {
        _state.update { it.copy(isTestingAiConnection = true, aiConnectionStatus = null) }
        try {
            when (val res = fitnessAiPort.testConnection()) {
                is AiResult.Success -> _state.update {
                    it.copy(
                        isTestingAiConnection = false,
                        cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                        aiConnectionStatus = res.data,
                        statusMessage = res.data
                    )
                }
                is AiResult.Error -> _state.update {
                    it.copy(
                        isTestingAiConnection = false,
                        cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                        aiConnectionStatus = res.messageDe,
                        errorMessage = res.messageDe
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isTestingAiConnection = false,
                    aiConnectionStatus = e.message ?: "Verbindungstest fehlgeschlagen.",
                    errorMessage = e.message ?: "Verbindungstest fehlgeschlagen."
                )
            }
        }
    }

    // --- App Lock & Biometrics ---

    suspend fun setLockMode(mode: AppLockMode) {
        if (mode != AppLockMode.OFF && !biometricPort.isBiometricAvailable()) {
            _state.update {
                it.copy(
                    errorMessage = "Bitte richte zuerst eine Geräte-Sperre (PIN, Muster oder Biometrie) in den Android-Einstellungen ein."
                )
            }
            return
        }
        val currentProfile = _state.value.profile
        val updatedProfile = currentProfile?.copy(lockMode = mode.name)
        if (updatedProfile != null) {
            userProfileRepository.saveProfile(updatedProfile)
        }
        _state.update { current ->
            val unlocked = mode == AppLockMode.OFF
            val mustLockNow = AppLockController.requiresAuth(mode, current.selectedTab, unlocked)
            val bodyLockedNow = AppLockController.requiresBodyAnalysisAuth(mode, unlocked)
            current.copy(
                profile = updatedProfile ?: current.profile,
                lockMode = mode,
                isSessionUnlocked = unlocked,
                showLockGate = mustLockNow,
                pendingLockedTab = if (mustLockNow) current.selectedTab else null,
                bodyAnalyses = if (bodyLockedNow) emptyList() else current.bodyAnalyses,
                latestGhostPhotoBytes = if (mustLockNow) null else current.latestGhostPhotoBytes,
                compareBeforePhotoBytes = if (mustLockNow) null else current.compareBeforePhotoBytes,
                compareAfterPhotoBytes = if (mustLockNow) null else current.compareAfterPhotoBytes,
                compareBeforeLabel = if (mustLockNow) "" else current.compareBeforeLabel,
                compareAfterLabel = if (mustLockNow) "" else current.compareAfterLabel,
                errorMessage = null,
                statusMessage = "App-Sperre geändert: ${lockModeLabel(mode)}"
            )
        }
    }

    fun selectTab(tab: AppTab) {
        _state.update { current ->
            val requiresAuth = AppLockController.requiresAuth(
                mode = current.lockMode,
                targetTab = tab,
                isSessionUnlocked = current.isSessionUnlocked
            )
            if (requiresAuth) {
                current.copy(
                    showLockGate = true,
                    pendingLockedTab = tab
                )
            } else {
                current.copy(
                    selectedTab = tab,
                    showLockGate = false,
                    pendingLockedTab = null
                )
            }
        }
    }

    suspend fun attemptBiometricUnlock(): Boolean {
        val current = _state.value
        if (current.lockMode != AppLockMode.OFF && !biometricPort.isBiometricAvailable()) {
            val targetTab = current.pendingLockedTab ?: current.selectedTab
            val updatedProfile = current.profile?.copy(lockMode = AppLockMode.OFF.name)
            _state.update {
                it.copy(
                    profile = updatedProfile ?: it.profile,
                    lockMode = AppLockMode.OFF,
                    isSessionUnlocked = true,
                    showLockGate = false,
                    pendingLockedTab = null,
                    selectedTab = targetTab,
                    errorMessage = null,
                    statusMessage = LOCK_DISABLED_WARNING
                )
            }
            if (updatedProfile != null) {
                userProfileRepository.saveProfile(updatedProfile)
            }
            refreshTab(targetTab)
            return true
        }
        val ok = biometricPort.authenticate(
            promptTitle = "FitStudy entsperren",
            promptSubtitle = "Bitte bestätige deine Identität für deine geschützten Daten."
        )
        if (ok) {
            val targetTab = _state.value.pendingLockedTab ?: _state.value.selectedTab
            _state.update {
                it.copy(
                    isSessionUnlocked = true,
                    showLockGate = false,
                    pendingLockedTab = null,
                    selectedTab = targetTab,
                    errorMessage = null
                )
            }
            refreshTab(targetTab)
        }
        return ok
    }

    suspend fun unlockBodyAnalysisWithBiometrics(): Boolean {
        val current = _state.value
        if (!AppLockController.requiresBodyAnalysisAuth(current.lockMode, current.isSessionUnlocked)) {
            return true
        }
        if (!biometricPort.isBiometricAvailable()) {
            val updatedProfile = current.profile?.copy(lockMode = AppLockMode.OFF.name)
            _state.update {
                it.copy(
                    profile = updatedProfile ?: it.profile,
                    lockMode = AppLockMode.OFF,
                    isSessionUnlocked = true,
                    statusMessage = LOCK_DISABLED_WARNING
                )
            }
            if (updatedProfile != null) {
                userProfileRepository.saveProfile(updatedProfile)
            }
            return true
        }
        val ok = biometricPort.authenticate(
            promptTitle = "KI-Bodyanalyse entsperren",
            promptSubtitle = "Bestätige deine Identität für deine privaten Körperanalysen."
        )
        if (ok) {
            _state.update { it.copy(isSessionUnlocked = true, errorMessage = null) }
            refreshAnalytics()
        }
        return ok
    }

    suspend fun onAppBackgrounded() {
        val snapshot = _state.value
        if (snapshot.lockMode == AppLockMode.OFF) {
            return
        }
        if (!biometricPort.isBiometricAvailable()) {
            val updatedProfile = snapshot.profile?.copy(lockMode = AppLockMode.OFF.name)
            _state.update { current ->
                current.copy(
                    profile = updatedProfile ?: current.profile,
                    lockMode = AppLockMode.OFF,
                    isSessionUnlocked = true,
                    showLockGate = false,
                    pendingLockedTab = null,
                    errorMessage = null,
                    statusMessage = LOCK_DISABLED_WARNING
                )
            }
            if (updatedProfile != null) {
                userProfileRepository.saveProfile(updatedProfile)
            }
            return
        }
        _state.update { current ->
            if (current.lockMode == AppLockMode.OFF) {
                current
            } else {
                val mustLock = AppLockController.requiresAuth(
                    mode = current.lockMode,
                    targetTab = current.selectedTab,
                    isSessionUnlocked = false
                )
                current.copy(
                    isSessionUnlocked = false,
                    showLockGate = mustLock,
                    pendingLockedTab = if (mustLock) current.selectedTab else null,
                    bodyAnalyses = emptyList(),
                    latestGhostPhotoBytes = null,
                    compareBeforePhotoBytes = null,
                    compareAfterPhotoBytes = null,
                    compareBeforeLabel = "",
                    compareAfterLabel = ""
                )
            }
        }
    }

    fun dismissMessages() {
        _state.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun reportError(message: String) {
        _state.update { it.copy(errorMessage = message) }
    }

    fun reportStatus(message: String) {
        _state.update { it.copy(statusMessage = message) }
    }

    // --- Dashboard ---

    suspend fun refreshDashboard() {
        val today = clock.today()
        val summary = dashboardSummaryUseCase.loadToday(today)
        val period = _state.value.overviewPeriod
        val startDate = today.minus(DatePeriod(days = period.days - 1))
        val overview = dashboardSummaryUseCase.loadPeriodOverview(startDate, today)
        val reloadedProfile = userProfileRepository.loadProfile()
        val activeProgramDetail = reloadedProfile?.activeProgramId?.let {
            workoutProgramRepository.getProgramDetail(it)
        }
        _state.update {
            it.copy(
                today = today,
                profile = reloadedProfile ?: it.profile,
                activeProgramDetail = activeProgramDetail,
                dashboardSummary = summary,
                periodOverview = overview,
                dailyWaterMl = summary.waterMl,
                dailyMacros = summary.consumedMacros,
                burnedKcalToday = summary.burnedKcalToday,
                sleepDebtSummary = summary.sleepSummary
            )
        }
    }

    suspend fun setOverviewPeriod(period: OverviewPeriod) {
        _state.update { it.copy(overviewPeriod = period) }
        refreshDashboard()
    }

    suspend fun addQuickWater(amountMl: Int) {
        waterTracker.addWater(clock.today(), amountMl)
        refreshDashboard()
        if (_state.value.selectedTab == AppTab.NUTRITION) {
            refreshNutrition()
        }
        _state.update { it.copy(statusMessage = "+$amountMl ml Wasser erfasst.") }
    }

    suspend fun refreshTab(tab: AppTab) {
        when (tab) {
            AppTab.TODAY -> refreshDashboard()
            AppTab.NUTRITION -> refreshNutrition()
            AppTab.TRAINING -> refreshTraining()
            AppTab.ANALYTICS -> refreshAnalytics()
            AppTab.PROFILE_BODY -> refreshProfileBody()
        }
    }

    // --- Nutrition, World-Cuisine AI & Meal Plans ---

    suspend fun refreshNutrition() {
        val today = clock.today()
        val meals = db.mealLogDao().entriesForDate(today.toString())
        val macros = nutritionRepository.dailyTotals(today)
        val water = waterTracker.dailyWaterMl(today)
        val recipes = db.recipeDao().getAll()
        val pantryItems = pantryRepository.listPantryWithFoods()
        val recipeMatches = pantryRepository.matchRecipesAgainstPantry()
        val shoppingItems = pantryRepository.listShoppingItems()
        val burnedToday = workoutRepository.burnedKcalOnDate(today)
        val aiMealHistory = analyticsRepository.listMealAnalyses(limit = 12)
        val latestMealPlan = mealPlanRepository.getLatestPlan()
        val query = _state.value.foodSearchQuery
        val searchResults = if (query.isBlank()) {
            db.foodDao().getAll().take(40)
        } else {
            nutritionRepository.searchFoods(query)
        }
        _state.update {
            it.copy(
                today = today,
                mealLogsToday = meals,
                dailyMacros = macros,
                dailyWaterMl = water,
                burnedKcalToday = burnedToday,
                recipes = recipes,
                pantryItems = pantryItems,
                recipePantryMatches = recipeMatches,
                shoppingItems = shoppingItems,
                aiMealHistory = aiMealHistory,
                latestMealPlan = latestMealPlan,
                foodSearchResults = searchResults
            )
        }
    }

    suspend fun analyzeFoodPhoto(jpegBytes: ByteArray, hintText: String? = null) {
        if (jpegBytes.isEmpty()) {
            _state.update { it.copy(errorMessage = "Foto konnte nicht gelesen werden.") }
            return
        }
        _state.update { it.copy(isAnalyzingFood = true, errorMessage = null) }
        try {
            val goalDe = goalLabelDe(_state.value.profile?.goal ?: GoalType.MAINTAIN)
            when (val res = fitnessAiPort.analyzeFoodPhoto(jpegBytes, hintText, goalDe)) {
                is AiResult.Success -> {
                    _state.update {
                        it.copy(
                            isAnalyzingFood = false,
                            cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                            lastAiMealAnalysis = res.data,
                            lastAiMealSourceKind = "PHOTO",
                            statusMessage = "Erkannt: ${res.data.dishName} (${res.data.totalKcal} kcal)"
                        )
                    }
                }
                is AiResult.Error -> {
                    _state.update {
                        it.copy(
                            isAnalyzingFood = false,
                            cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                            errorMessage = res.messageDe
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isAnalyzingFood = false,
                    errorMessage = e.message ?: "KI-Fotoanalyse fehlgeschlagen."
                )
            }
        }
    }

    suspend fun analyzeFoodText(description: String) {
        val clean = description.trim()
        if (clean.length < 2) {
            _state.update { it.copy(errorMessage = "Bitte beschreibe dein Gericht (z. B. '1 Teller syrische Makloubeh mit Joghurt').") }
            return
        }
        _state.update { it.copy(isAnalyzingFood = true, errorMessage = null) }
        try {
            val goalDe = goalLabelDe(_state.value.profile?.goal ?: GoalType.MAINTAIN)
            when (val res = fitnessAiPort.analyzeFoodText(clean, goalDe)) {
                is AiResult.Success -> {
                    _state.update {
                        it.copy(
                            isAnalyzingFood = false,
                            cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                            lastAiMealAnalysis = res.data,
                            lastAiMealSourceKind = "TEXT",
                            statusMessage = "Analysiert: ${res.data.dishName} (${res.data.totalKcal} kcal)"
                        )
                    }
                }
                is AiResult.Error -> {
                    _state.update {
                        it.copy(
                            isAnalyzingFood = false,
                            cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                            errorMessage = res.messageDe
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isAnalyzingFood = false,
                    errorMessage = e.message ?: "KI-Gerichtsanalyse fehlgeschlagen."
                )
            }
        }
    }

    suspend fun logAiMealAnalysis(
        result: AiMealAnalysisResult,
        portionMultiplier: Double = 1.0,
        mealSlot: String = "MITTAG"
    ) {
        val mult = portionMultiplier.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        val scaledKcal = (result.totalKcal * mult).roundToInt().coerceAtLeast(0)
        val scaledProtein = (result.proteinG * mult).coerceAtLeast(0.0)
        val scaledCarbs = (result.carbsG * mult).coerceAtLeast(0.0)
        val scaledFat = (result.fatG * mult).coerceAtLeast(0.0)
        val labelSuffix = if (mult == 1.0) "" else " (${((mult * 10).roundToInt() / 10.0)}×)"
        try {
            val mealLogId = db.mealLogDao().insert(
                MealLogEntity(
                    dateIso = clock.today().toString(),
                    mealSlot = mealSlot,
                    foodItemId = null,
                    recipeId = null,
                    displayName = "${result.dishName}$labelSuffix",
                    amount = mult,
                    unit = CanonicalUnit.PIECE.name,
                    gramsResolved = result.components.sumOf { it.estimatedGrams } * mult,
                    kcal = scaledKcal,
                    proteinG = scaledProtein,
                    carbsG = scaledCarbs,
                    fatG = scaledFat,
                    loggedAtEpochMillis = clock.nowEpochMillis()
                )
            )
            analyticsRepository.saveMealAnalysis(
                result = result.copy(
                    totalKcal = scaledKcal,
                    proteinG = scaledProtein,
                    carbsG = scaledCarbs,
                    fatG = scaledFat
                ),
                sourceKind = _state.value.lastAiMealSourceKind,
                mealLogId = mealLogId
            )
            refreshNutrition()
            refreshDashboard()
            _state.update {
                it.copy(
                    lastAiMealAnalysis = null,
                    statusMessage = "'${result.dishName}' ($scaledKcal kcal) ins Tagebuch übernommen!"
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Analyse konnte nicht geloggt werden.") }
        }
    }

    suspend fun generateMealPlan(request: MealPlanRequest) {
        _state.update { it.copy(isGeneratingMealPlan = true, errorMessage = null) }
        try {
            val outcome = mealPlanRepository.generateAndSavePlan(request)
            val latest = mealPlanRepository.getLatestPlan()
            _state.update {
                it.copy(
                    isGeneratingMealPlan = false,
                    latestMealPlan = latest,
                    statusMessage = outcome.noticeDe
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isGeneratingMealPlan = false,
                    errorMessage = e.message ?: "Essensplan konnte nicht erstellt werden."
                )
            }
        }
    }

    suspend fun logMealPlanItemToday(itemId: Long) {
        try {
            val id = mealPlanRepository.logPlanItemToday(itemId)
            if (id != null) {
                refreshNutrition()
                refreshDashboard()
                _state.update { it.copy(statusMessage = "Mahlzeit aus dem Essensplan geloggt.") }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Mahlzeit konnte nicht geloggt werden.") }
        }
    }

    suspend fun addMealPlanToShoppingList(planId: Long, dayIndex: Int? = null) {
        try {
            val count = mealPlanRepository.addPlanItemsToShoppingList(planId, dayIndex)
            refreshNutrition()
            _state.update {
                it.copy(statusMessage = "$count Zutaten auf die Einkaufsliste gesetzt.")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Einkaufsliste konnte nicht aktualisiert werden.") }
        }
    }

    suspend fun searchOnlineFoods(query: String) {
        val trimmed = query.trim()
        _state.update {
            it.copy(
                onlineFoodSearchQuery = query,
                isSearchingOnline = trimmed.length >= 2,
                onlineSearchStatus = if (trimmed.length < 2) "Mindestens 2 Zeichen für Online-Suche eingeben." else null
            )
        }
        if (trimmed.length < 2) {
            _state.update { it.copy(onlineFoodSearchResults = emptyList(), isSearchingOnline = false) }
            return
        }
        val results = try {
            openFoodFactsClient.searchByName(trimmed)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
        if (_state.value.onlineFoodSearchQuery != query) return
        _state.update {
            it.copy(
                isSearchingOnline = false,
                onlineFoodSearchResults = results,
                onlineSearchStatus = if (results.isEmpty()) {
                    "Keine Online-Treffer für '$trimmed' (offline oder nicht in Open Food Facts)."
                } else {
                    "${results.size} Treffer aus Open Food Facts (ODbL)."
                }
            )
        }
    }

    suspend fun logOnlineFoodMeal(
        food: FoodItemEntity,
        amount: Double,
        unit: CanonicalUnit,
        mealSlot: String
    ) {
        val cached = openFoodFactsClient.cacheOnlineProduct(food)
        logFoodMeal(cached, amount, unit, mealSlot)
    }

    suspend fun upsertPantryItem(
        food: FoodItemEntity,
        amount: Double,
        unit: CanonicalUnit
    ) {
        try {
            val persistedFood = if (food.id > 0L) food else openFoodFactsClient.cacheOnlineProduct(food)
            pantryRepository.upsertPantryItem(persistedFood, amount, unit)
            refreshNutrition()
            _state.update { it.copy(statusMessage = "${persistedFood.name} im Vorrat gespeichert.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Vorrat konnte nicht gespeichert werden.") }
        }
    }

    suspend fun removePantryItem(id: Long) {
        pantryRepository.removePantryItem(id)
        refreshNutrition()
        _state.update { it.copy(statusMessage = "Aus dem Vorrat entfernt.") }
    }

    suspend fun addMissingIngredientsToShoppingList(match: RecipePantryMatch) {
        if (match.missingIngredients.isEmpty()) {
            _state.update { it.copy(statusMessage = "Alle Zutaten für '${match.recipe.name}' sind bereits da!") }
            return
        }
        val count = pantryRepository.addMissingToShoppingList(match.missingIngredients)
        refreshNutrition()
        _state.update {
            it.copy(statusMessage = "$count fehlende Zutat(en) auf die Einkaufsliste gesetzt.")
        }
    }

    suspend fun addManualShoppingItem(name: String, amount: Double, unit: CanonicalUnit) {
        try {
            pantryRepository.addManualShoppingItem(name, amount, unit)
            refreshNutrition()
            _state.update { it.copy(statusMessage = "'${name.trim()}' auf die Einkaufsliste gesetzt.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Artikel konnte nicht hinzugefügt werden.") }
        }
    }

    suspend fun toggleShoppingItem(id: Long) {
        pantryRepository.toggleShoppingItem(id)
        refreshNutrition()
    }

    suspend fun deleteShoppingItem(id: Long) {
        pantryRepository.deleteShoppingItem(id)
        refreshNutrition()
    }

    suspend fun clearCheckedShoppingItems() {
        val removed = pantryRepository.clearCheckedShoppingItems()
        refreshNutrition()
        if (removed > 0) {
            _state.update { it.copy(statusMessage = "$removed abgehakte Artikel entfernt.") }
        }
    }

    suspend fun logRecipeServing(match: RecipePantryMatch, servings: Double = 1.0, mealSlot: String = "MITTAG") {
        if (!servings.isFinite() || servings <= 0.0) {
            _state.update { it.copy(errorMessage = "Portionen müssen > 0 sein.") }
            return
        }
        try {
            val per = match.perServingMacros
            db.mealLogDao().insert(
                MealLogEntity(
                    dateIso = clock.today().toString(),
                    mealSlot = mealSlot,
                    foodItemId = null,
                    recipeId = match.recipe.id,
                    displayName = "${match.recipe.name} (${servings.toInt().takeIf { servings == it.toDouble() } ?: servings} Port.)",
                    amount = servings,
                    unit = CanonicalUnit.PIECE.name,
                    gramsResolved = 0.0,
                    kcal = (per.kcal * servings).roundToInt().coerceAtLeast(0),
                    proteinG = per.proteinGrams * servings,
                    carbsG = per.carbsGrams * servings,
                    fatG = per.fatGrams * servings,
                    loggedAtEpochMillis = clock.nowEpochMillis()
                )
            )
            refreshNutrition()
            refreshDashboard()
            _state.update { it.copy(statusMessage = "Rezept '${match.recipe.name}' geloggt.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Rezept konnte nicht geloggt werden.") }
        }
    }

    suspend fun searchFoods(query: String) {
        _state.update { it.copy(foodSearchQuery = query) }
        val results = if (query.isBlank()) {
            db.foodDao().getAll().take(40)
        } else {
            nutritionRepository.searchFoods(query)
        }
        _state.update { it.copy(foodSearchResults = results) }
    }

    suspend fun logFoodMeal(
        food: FoodItemEntity,
        amount: Double,
        unit: CanonicalUnit,
        mealSlot: String
    ) {
        try {
            nutritionRepository.logMeal(
                date = clock.today(),
                mealSlot = mealSlot,
                foodItem = food,
                amount = amount,
                unit = unit
            )
            refreshNutrition()
            refreshDashboard()
            _state.update { it.copy(statusMessage = "${food.name} hinzugefügt.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Mahlzeit konnte nicht gespeichert werden.") }
        }
    }

    suspend fun logManualFoodAndMeal(
        name: String,
        kcalPer100g: Int,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        amountGrams: Double,
        mealSlot: String
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || amountGrams <= 0.0) {
            _state.update { it.copy(errorMessage = "Bitte Name und Menge (> 0 g) angeben.") }
            return
        }
        val food = FoodItemEntity(
            name = trimmed,
            kcalPer100g = kcalPer100g.coerceAtLeast(0),
            proteinPer100g = proteinG.coerceAtLeast(0.0),
            carbsPer100g = carbsG.coerceAtLeast(0.0),
            fatPer100g = fatG.coerceAtLeast(0.0),
            sourceAttribution = "Manueller Eintrag"
        )
        val id = db.foodDao().insert(food)
        val persisted = db.foodDao().getById(id) ?: food.copy(id = id)
        logFoodMeal(persisted, amountGrams, CanonicalUnit.GRAM, mealSlot)
    }

    suspend fun lookupBarcode(barcode: String): FoodItemEntity? {
        val clean = barcode.trim()
        if (clean.isEmpty()) {
            _state.update { it.copy(barcodeStatus = "Bitte einen gültigen Barcode eingeben.") }
            return null
        }
        val found = openFoodFactsClient.fetchByBarcode(clean)
        if (found != null) {
            val foundText = "Gefunden: ${found.name} (${found.kcalPer100g} kcal/100g) · ${found.sourceAttribution}"
            _state.update {
                it.copy(
                    barcodeStatus = foundText,
                    statusMessage = foundText,
                    foodSearchQuery = found.name,
                    foodSearchResults = listOf(found)
                )
            }
        } else {
            val missingText = "Kein Produkt zu Barcode '$clean' gefunden (offline oder unbekannt)."
            _state.update {
                it.copy(
                    barcodeStatus = missingText,
                    statusMessage = missingText
                )
            }
        }
        return found
    }

    suspend fun scanImageForNutrition(imageBytes: ByteArray) {
        if (!aiVisionPort.isAvailable()) {
            _state.update {
                it.copy(barcodeStatus = "On-Device-Scanner (ML Kit) ist auf diesem Gerät nicht verfügbar.")
            }
            return
        }
        val candidates = aiVisionPort.recognizeFoods(imageBytes)
        val barcodeHit = candidates.firstOrNull { it.name.startsWith("barcode:") }
            ?.name?.removePrefix("barcode:")?.trim()
        if (!barcodeHit.isNullOrEmpty()) {
            lookupBarcode(barcodeHit)
            return
        }
        val rawText = aiVisionPort.extractRawText(imageBytes)
        if (rawText.isNullOrBlank()) {
            _state.update {
                it.copy(
                    lastParsedLabel = null,
                    barcodeStatus = "Kein Barcode oder Nährwertetikett erkannt."
                )
            }
            return
        }
        val parsed = EuNutritionLabelParser.parse(rawText)
        val hasNutritionValue = parsed.kcal != null ||
            parsed.proteinGrams != null ||
            parsed.carbsGrams != null ||
            parsed.fatGrams != null
        if (!hasNutritionValue) {
            _state.update {
                it.copy(
                    lastParsedLabel = null,
                    barcodeStatus = "Kein Barcode oder Nährwertetikett erkannt."
                )
            }
            return
        }
        val parsedText = "Etikett ausgelesen: ${parsed.kcal ?: "?"} kcal, E ${parsed.proteinGrams ?: "?"} g, KH ${parsed.carbsGrams ?: "?"} g, F ${parsed.fatGrams ?: "?"} g"
        _state.update {
            it.copy(
                lastParsedLabel = parsed,
                barcodeStatus = parsedText,
                statusMessage = parsedText
            )
        }
    }

    suspend fun saveRecipe(
        name: String,
        servings: Int,
        ingredients: List<RecipeIngredientDraft>
    ) {
        try {
            nutritionRepository.saveRecipe(name, servings, ingredients)
            refreshNutrition()
            _state.update { it.copy(statusMessage = "Rezept '$name' gespeichert.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Rezept konnte nicht gespeichert werden.") }
        }
    }

    fun setWaterReminderEnabled(enabled: Boolean) {
        waterReminderStateStore.setEnabled(enabled)
        _state.update {
            it.copy(
                waterReminderEnabled = enabled,
                statusMessage = if (enabled) {
                    "Trink-Erinnerung aktiviert (alle 2 Stunden)."
                } else {
                    "Trink-Erinnerung deaktiviert."
                }
            )
        }
    }

    // --- Training & Verified Workout Programs ---

    suspend fun refreshTraining() {
        val today = clock.today()
        val favorites = workoutRepository.listFavorites()
        val query = _state.value.exerciseSearchQuery
        val catalog = if (query.isBlank()) {
            db.exerciseDao().getAll()
        } else {
            val hits = db.searchDao().search(query)
            hits.filter { it.entityType == "EXERCISE" }
                .mapNotNull { db.exerciseDao().getById(it.entityId) }
        }
        val sessions = workoutRepository.sessionsForDate(today)
        val recovery = workoutRepository.recoveryChecksForDate(today)
        val activeTimer = workoutRepository.loadActiveTimer()
        val remaining = activeTimer?.let { TimerEngine.remainingSeconds(it, clock.nowEpochMillis()) } ?: 0
        val activeWorkout = workoutRepository.loadActiveWorkout()
        val nowMillis = clock.nowEpochMillis()
        val weightKg = _state.value.profile?.weightKg ?: CalorieBurnEstimator.DEFAULT_WEIGHT_KG
        val activeWorkoutElapsed = activeWorkout?.let { ActiveWorkoutEngine.elapsedActiveSeconds(it, nowMillis) } ?: 0L
        val activeWorkoutBurned = activeWorkout?.let {
            ActiveWorkoutEngine.liveBurnedKcal(
                state = it,
                weightKg = weightKg,
                completedSetsCount = _state.value.draftSets.count { s -> !s.isWarmup },
                nowEpochMillis = nowMillis
            )
        } ?: 0
        val burnedToday = sessions.sumOf { it.burnedKcal.coerceAtLeast(0) }
        val dailyMacros = nutritionRepository.dailyTotals(today)
        val programs = workoutProgramRepository.listPrograms()
        val reloadedProfile = userProfileRepository.loadProfile()
        val activeProgramDetail = reloadedProfile?.activeProgramId?.let {
            workoutProgramRepository.getProgramDetail(it)
        }
        val selectedProgramDetail = _state.value.selectedProgramDetail?.let {
            workoutProgramRepository.getProgramDetail(it.program.id)
        } ?: activeProgramDetail ?: programs.firstOrNull()?.let { workoutProgramRepository.getProgramDetail(it.id) }

        _state.update {
            it.copy(
                today = today,
                profile = reloadedProfile ?: it.profile,
                workoutPrograms = programs,
                activeProgramDetail = activeProgramDetail,
                selectedProgramDetail = selectedProgramDetail,
                favoriteExercises = favorites,
                exerciseCatalog = catalog,
                sessionsToday = sessions,
                recoveryChecksToday = recovery,
                activeTimer = activeTimer,
                activeTimerRemainingSeconds = remaining,
                activeWorkout = activeWorkout,
                activeWorkoutElapsedSeconds = activeWorkoutElapsed,
                activeWorkoutBurnedKcal = activeWorkoutBurned,
                burnedKcalToday = burnedToday,
                dailyMacros = dailyMacros
            )
        }
    }

    suspend fun selectWorkoutProgram(programId: String) {
        val detail = workoutProgramRepository.getProgramDetail(programId) ?: return
        _state.update { it.copy(selectedProgramDetail = detail) }
    }

    suspend fun activateWorkoutProgram(programId: String, syncWeeklyTarget: Boolean = false) {
        val ok = workoutProgramRepository.activateProgram(programId, syncWeeklyTarget)
        if (ok) {
            refreshTraining()
            refreshDashboard()
            val name = _state.value.activeProgramDetail?.program?.name ?: "Trainingsplan"
            _state.update { it.copy(statusMessage = "Plan '$name' aktiviert!") }
        }
    }

    suspend fun startProgramDayAsLiveSession(dayPlan: ProgramDayPlan) {
        val planProgramId = dayPlan.exercises.firstOrNull()?.spec?.programId
        val program = planProgramId?.let { id ->
            _state.value.workoutPrograms.firstOrNull { it.id == id }
                ?: workoutProgramRepository.getProgramDetail(id)?.program
        } ?: _state.value.activeProgramDetail?.program
            ?: _state.value.selectedProgramDetail?.program
        val workoutType = if (program?.location == "HOME") WorkoutType.BODYWEIGHT else WorkoutType.STRENGTH
        val title = if (program != null) "${program.name}: ${dayPlan.dayTitle}" else dayPlan.dayTitle
        val active = workoutRepository.startLiveWorkout(type = workoutType, title = title)
        _state.update {
            it.copy(
                selectedWorkoutType = workoutType,
                activeWorkout = active,
                activeWorkoutElapsedSeconds = 0L,
                activeWorkoutBurnedKcal = 0,
                liveSessionQueue = dayPlan.exercises,
                activeProgramIdForLive = program?.id,
                activeProgramDayIndexForLive = dayPlan.dayIndex,
                statusMessage = "Session '${dayPlan.dayTitle}' gestartet!"
            )
        }
    }

    /**
     * Ephemeral 1-tap swap of an exercise inside the active live workout queue only
     * (never mutates the seeded verified workout program template).
     */
    fun swapLiveQueueExercise(index: Int, replacement: ExerciseEntity) {
        val currentQueue = _state.value.liveSessionQueue
        if (index !in currentQueue.indices) return
        val updated = currentQueue.toMutableList()
        val oldItem = updated[index]
        updated[index] = oldItem.copy(
            spec = oldItem.spec.copy(
                exerciseCanonicalId = replacement.canonicalId ?: oldItem.spec.exerciseCanonicalId
            ),
            exercise = replacement
        )
        _state.update {
            it.copy(
                liveSessionQueue = updated,
                statusMessage = "Für diese Session getauscht: ${replacement.name}"
            )
        }
    }

    suspend fun findSwapCandidates(exerciseId: Long): List<ExerciseEntity> {
        val activeIds = _state.value.liveSessionQueue.mapNotNull { it.exercise?.id }.toSet()
        return workoutProgramRepository.findSwapAlternatives(exerciseId, excludeExerciseIds = activeIds)
    }

    suspend fun startLiveWorkout(
        type: WorkoutType = _state.value.selectedWorkoutType,
        title: String = ""
    ) {
        val active = workoutRepository.startLiveWorkout(type = type, title = title)
        _state.update {
            it.copy(
                selectedWorkoutType = type,
                activeWorkout = active,
                activeWorkoutElapsedSeconds = 0L,
                activeWorkoutBurnedKcal = 0,
                statusMessage = "Live-Training '${active.title}' gestartet!"
            )
        }
    }

    suspend fun pauseLiveWorkout() {
        val paused = workoutRepository.pauseLiveWorkout() ?: return
        val now = clock.nowEpochMillis()
        val weightKg = _state.value.profile?.weightKg ?: CalorieBurnEstimator.DEFAULT_WEIGHT_KG
        val elapsed = ActiveWorkoutEngine.elapsedActiveSeconds(paused, now)
        val burned = ActiveWorkoutEngine.liveBurnedKcal(
            state = paused,
            weightKg = weightKg,
            completedSetsCount = _state.value.draftSets.count { !it.isWarmup },
            nowEpochMillis = now
        )
        _state.update {
            it.copy(
                activeWorkout = paused,
                activeWorkoutElapsedSeconds = elapsed,
                activeWorkoutBurnedKcal = burned,
                statusMessage = "Live-Training pausiert."
            )
        }
    }

    suspend fun resumeLiveWorkout() {
        val resumed = workoutRepository.resumeLiveWorkout() ?: return
        _state.update {
            it.copy(
                activeWorkout = resumed,
                statusMessage = "Live-Training fortgesetzt."
            )
        }
        refreshActiveWorkoutTick()
    }

    suspend fun finishLiveWorkout(
        titleOverride: String? = null,
        distanceKm: Double? = null,
        notes: String = ""
    ) {
        val current = _state.value
        val setInputs = current.draftSets.map { draft ->
            WorkoutSetInput(
                exerciseId = draft.exerciseId,
                weightKg = draft.weightKg,
                reps = draft.reps,
                isWarmup = draft.isWarmup,
                completed = true
            )
        }
        val weightKg = current.profile?.weightKg ?: CalorieBurnEstimator.DEFAULT_WEIGHT_KG
        try {
            val savedId = workoutRepository.finishLiveWorkout(
                sets = setInputs,
                distanceKm = distanceKm,
                notes = notes,
                weightKg = weightKg,
                titleOverride = titleOverride
            )
            val savedSession = db.workoutDao().getSessionById(savedId)
            val burned = savedSession?.burnedKcal ?: current.activeWorkoutBurnedKcal
            if (current.activeProgramDayIndexForLive != null &&
                current.activeProgramIdForLive != null &&
                current.activeProgramIdForLive == current.profile?.activeProgramId
            ) {
                workoutProgramRepository.advanceProgramDay(current.activeProgramDayIndexForLive)
            }
            _state.update {
                it.copy(
                    activeWorkout = null,
                    activeWorkoutElapsedSeconds = 0L,
                    activeWorkoutBurnedKcal = 0,
                    draftSets = emptyList(),
                    liveSessionQueue = emptyList(),
                    activeProgramIdForLive = null,
                    activeProgramDayIndexForLive = null,
                    statusMessage = "Session beendet! ~${burned} kcal verbrannt & gespeichert."
                )
            }
            refreshTraining()
            refreshDashboard()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Live-Training konnte nicht beendet werden.") }
        }
    }

    suspend fun discardLiveWorkout() {
        workoutRepository.discardLiveWorkout()
        _state.update {
            it.copy(
                activeWorkout = null,
                activeWorkoutElapsedSeconds = 0L,
                activeWorkoutBurnedKcal = 0,
                draftSets = emptyList(),
                liveSessionQueue = emptyList(),
                activeProgramIdForLive = null,
                activeProgramDayIndexForLive = null,
                statusMessage = "Live-Training verworfen."
            )
        }
    }

    fun refreshActiveWorkoutTick() {
        val active = _state.value.activeWorkout ?: return
        val now = clock.nowEpochMillis()
        val weightKg = _state.value.profile?.weightKg ?: CalorieBurnEstimator.DEFAULT_WEIGHT_KG
        val workingSets = _state.value.draftSets.count { !it.isWarmup }
        val elapsed = ActiveWorkoutEngine.elapsedActiveSeconds(active, now)
        val burned = ActiveWorkoutEngine.liveBurnedKcal(
            state = active,
            weightKg = weightKg,
            completedSetsCount = workingSets,
            nowEpochMillis = now
        )
        _state.update {
            it.copy(
                activeWorkoutElapsedSeconds = elapsed,
                activeWorkoutBurnedKcal = burned
            )
        }
    }

    suspend fun applyPoseRepsToDraftSet(exercise: PoseExercise, reps: Int) {
        if (reps <= 0) return
        val allExercises = db.exerciseDao().getAll()
        val targetKeywords = when (exercise) {
            PoseExercise.SQUAT -> listOf("kniebeuge", "squat")
            PoseExercise.PUSHUP -> listOf("liegestütz", "push")
        }
        val matched = allExercises.firstOrNull { ex ->
            targetKeywords.any { kw -> ex.name.contains(kw, ignoreCase = true) }
        } ?: run {
            val created = ExerciseEntity(
                canonicalId = "pose_${exercise.name.lowercase()}",
                name = exercise.labelDe,
                category = WorkoutType.BODYWEIGHT.name,
                primaryMuscle = if (exercise == PoseExercise.SQUAT) "Beine" else "Brust",
                equipment = "Eigengewicht",
                instructions = "Automatisch über KI-Wiederholungszähler angelegt.",
                isCustom = true,
                isFavorite = false
            )
            val id = db.exerciseDao().upsertByCanonicalId(created)
            db.exerciseDao().getById(id) ?: created.copy(id = id)
        }
        addDraftSet(matched, weightKg = 0.0, reps = reps, isWarmup = false)
        refreshActiveWorkoutTick()
        _state.update {
            it.copy(statusMessage = "KI-Satz übernommen: $reps × ${matched.name}")
        }
    }

    fun selectWorkoutType(type: WorkoutType) {
        _state.update { it.copy(selectedWorkoutType = type) }
    }

    suspend fun searchExercises(query: String) {
        _state.update { it.copy(exerciseSearchQuery = query) }
        val catalog = if (query.isBlank()) {
            db.exerciseDao().getAll()
        } else {
            val hits = db.searchDao().search(query)
            hits.filter { it.entityType == "EXERCISE" }
                .mapNotNull { db.exerciseDao().getById(it.entityId) }
        }
        _state.update { it.copy(exerciseCatalog = catalog) }
    }

    suspend fun toggleExerciseFavorite(exerciseId: Long) {
        try {
            workoutRepository.toggleFavoriteExercise(exerciseId)
            refreshTraining()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Favorit konnte nicht geändert werden.") }
        }
    }

    suspend fun addDraftSet(
        exercise: ExerciseEntity,
        weightKg: Double,
        reps: Int,
        isWarmup: Boolean = false
    ) {
        if (weightKg < 0.0 || reps <= 0) {
            _state.update { it.copy(errorMessage = "Bitte gültiges Gewicht (>= 0 kg) und Wiederholungen (> 0) eingeben.") }
            return
        }
        val nextDrafts = _state.value.draftSets + DraftWorkoutSet(
            exerciseId = exercise.id,
            exerciseName = exercise.name,
            weightKg = weightKg,
            reps = reps,
            isWarmup = isWarmup
        )
        val workingForExercise = nextDrafts.filter { it.exerciseId == exercise.id && !it.isWarmup }
        val feedback = if (workingForExercise.isNotEmpty()) {
            val history = workoutRepository.exerciseHistory(exercise.id)
            ProgressionEngine.evaluateSession(
                history = history,
                current = ExerciseSessionRecord(
                    sets = workingForExercise.map { SetEntry(reps = it.reps, weightKg = it.weightKg) }
                )
            )
        } else {
            _state.value.lastProgressionFeedback
        }
        _state.update {
            it.copy(
                draftSets = nextDrafts,
                lastProgressionFeedback = feedback,
                errorMessage = null
            )
        }
        refreshActiveWorkoutTick()
    }

    suspend fun removeDraftSet(index: Int) {
        val current = _state.value
        if (index !in current.draftSets.indices) return
        val updatedDrafts = current.draftSets.toMutableList().apply { removeAt(index) }
        val lastWorking = updatedDrafts.lastOrNull { !it.isWarmup }
        val recomputedFeedback = if (lastWorking != null) {
            val workingForExercise = updatedDrafts.filter { it.exerciseId == lastWorking.exerciseId && !it.isWarmup }
            val history = workoutRepository.exerciseHistory(lastWorking.exerciseId)
            ProgressionEngine.evaluateSession(
                history = history,
                current = ExerciseSessionRecord(
                    sets = workingForExercise.map { SetEntry(reps = it.reps, weightKg = it.weightKg) }
                )
            )
        } else {
            null
        }
        _state.update {
            it.copy(
                draftSets = updatedDrafts,
                lastProgressionFeedback = recomputedFeedback
            )
        }
        refreshActiveWorkoutTick()
    }

    suspend fun saveWorkoutSession(
        title: String,
        durationMinutes: Int?,
        distanceKm: Double?,
        notes: String
    ) {
        val current = _state.value
        val effectiveTitle = title.trim().ifEmpty { workoutTypeLabel(current.selectedWorkoutType) }
        val setInputs = current.draftSets.map { draft ->
            WorkoutSetInput(
                exerciseId = draft.exerciseId,
                weightKg = draft.weightKg,
                reps = draft.reps,
                isWarmup = draft.isWarmup,
                completed = true
            )
        }
        try {
            val weightKg = current.profile?.weightKg ?: CalorieBurnEstimator.DEFAULT_WEIGHT_KG
            workoutRepository.logWorkout(
                date = clock.today(),
                title = effectiveTitle,
                type = current.selectedWorkoutType,
                sets = setInputs,
                durationMinutes = durationMinutes,
                distanceKm = distanceKm,
                notes = notes,
                weightKgForEstimate = weightKg
            )
            _state.update {
                it.copy(
                    draftSets = emptyList(),
                    statusMessage = "Training '$effectiveTitle' gespeichert."
                )
            }
            refreshTraining()
            refreshDashboard()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Training konnte nicht gespeichert werden.") }
        }
    }

    suspend fun startTimer(
        kind: TimerKind,
        label: String,
        durationSeconds: Int
    ) {
        val replacedExisting = _state.value.activeTimer != null
        val now = clock.nowEpochMillis()
        val timer = TimerEngine.start(kind = kind, durationSeconds = durationSeconds, nowEpochMillis = now, label = label)
        workoutRepository.saveActiveTimer(timer)
        timerServicePort.startTimer(
            kind = kind,
            label = label,
            durationSeconds = durationSeconds,
            targetEndEpochMillis = timer.endEpochMillis
        )
        _state.update {
            it.copy(
                activeTimer = timer,
                activeTimerRemainingSeconds = durationSeconds,
                statusMessage = if (replacedExisting) TIMER_REPLACED_MESSAGE else it.statusMessage
            )
        }
    }

    suspend fun pauseActiveTimer() {
        val current = _state.value.activeTimer ?: return
        val paused = TimerEngine.pause(current, clock.nowEpochMillis())
        workoutRepository.saveActiveTimer(paused)
        timerServicePort.pauseTimer(paused.kind)
        _state.update {
            it.copy(
                activeTimer = paused,
                activeTimerRemainingSeconds = paused.pausedRemainingSeconds ?: 0
            )
        }
    }

    suspend fun resumeActiveTimer() {
        val current = _state.value.activeTimer ?: return
        val resumed = TimerEngine.resume(current, clock.nowEpochMillis())
        workoutRepository.saveActiveTimer(resumed)
        val remaining = TimerEngine.remainingSeconds(resumed, clock.nowEpochMillis())
        timerServicePort.startTimer(
            kind = resumed.kind,
            label = resumed.label,
            durationSeconds = maxOf(1, remaining),
            targetEndEpochMillis = resumed.endEpochMillis
        )
        _state.update {
            it.copy(
                activeTimer = resumed,
                activeTimerRemainingSeconds = remaining
            )
        }
    }

    suspend fun cancelActiveTimer() {
        val current = _state.value.activeTimer ?: return
        workoutRepository.clearActiveTimer()
        timerServicePort.cancelTimer(current.kind)
        _state.update {
            it.copy(
                activeTimer = null,
                activeTimerRemainingSeconds = 0
            )
        }
    }

    fun refreshTimerTick() {
        val timer = _state.value.activeTimer ?: return
        val remaining = TimerEngine.remainingSeconds(timer, clock.nowEpochMillis())
        _state.update { it.copy(activeTimerRemainingSeconds = remaining) }
    }

    suspend fun saveRecoveryCheck(soreness: Int, stress: Int, energy: Int, notes: String) {
        val sleepDebt = _state.value.sleepDebtSummary?.deficitHours
        val hint = workoutRepository.saveRecoveryCheck(
            date = clock.today(),
            soreness = soreness,
            stress = stress,
            energy = energy,
            notes = notes,
            sleepDebtHours = sleepDebt
        )
        refreshTraining()
        _state.update {
            it.copy(
                lastRecoveryHint = hint,
                statusMessage = "Erholungs-Check gespeichert."
            )
        }
    }

    // --- Analyse Tab (TDEE, Check-in, Opt-in Body Analysis, AI Coach + ChatGPT Share) ---

    suspend fun refreshAnalytics() {
        val today = clock.today()
        val checkIn = analyticsRepository.evaluateWeeklyCheckIn(today)
        val trend = analyticsRepository.weightTrendLast30Days(today)
        val bodyLocked = AppLockController.requiresBodyAnalysisAuth(_state.value.lockMode, _state.value.isSessionUnlocked)
        val bodyHistory = if (bodyLocked) emptyList() else analyticsRepository.listBodyAnalyses(limit = 10)
        val coachMsgs = analyticsRepository.listCoachMessages()
        _state.update {
            it.copy(
                today = today,
                weeklyCheckIn = checkIn,
                weightTrendPoints = trend,
                bodyAnalyses = bodyHistory,
                coachMessages = coachMsgs
            )
        }
    }

    suspend fun acceptAdaptiveTdeeTarget() {
        val summary = _state.value.weeklyCheckIn ?: return
        val ready = summary.adaptiveTdee as? AdaptiveTdeeEvaluation.Ready ?: return
        val ok = analyticsRepository.acceptAdaptiveTarget(ready.recommendedTargetKcal, summary)
        if (ok) {
            refreshDashboard()
            refreshAnalytics()
            _state.update {
                it.copy(statusMessage = "Adaptives Ziel (${ready.recommendedTargetKcal} kcal/Tag) übernommen!")
            }
        }
    }

    suspend fun resetAdaptiveTdeeTarget() {
        if (analyticsRepository.resetAdaptiveTarget()) {
            refreshDashboard()
            refreshAnalytics()
            _state.update {
                it.copy(statusMessage = "Kalorienziel auf Standard-Formel zurückgesetzt.")
            }
        }
    }

    suspend fun analyzeBodyPhoto(
        jpegBytes: ByteArray,
        allowPromptUnlock: Boolean = false
    ) {
        val current = _state.value
        if (AppLockController.requiresBodyAnalysisAuth(current.lockMode, current.isSessionUnlocked)) {
            if (!allowPromptUnlock) {
                _state.update { it.copy(errorMessage = "Bitte entsperre zuerst den Bereich KI-Bodyanalyse.") }
                return
            }
            val unlocked = unlockBodyAnalysisWithBiometrics()
            if (!unlocked) {
                _state.update { it.copy(errorMessage = "Bodyanalyse abgebrochen – biometrische Entsperrung erforderlich.") }
                return
            }
        }
        val activeState = _state.value
        if (jpegBytes.isEmpty()) {
            _state.update { it.copy(errorMessage = "Foto konnte nicht geladen werden.") }
            return
        }
        _state.update { it.copy(isRunningBodyAnalysis = true, errorMessage = null) }
        try {
            val profile = activeState.profile
            val goalDe = goalLabelDe(profile?.goal ?: GoalType.MAINTAIN)
            val sexDe = if (profile?.sex == Sex.FEMALE) "Weiblich" else "Männlich"
            when (val res = fitnessAiPort.analyzeBodyPhoto(jpegBytes, goalDe, sexDe)) {
                is AiResult.Success -> {
                    analyticsRepository.saveBodyAnalysis(res.data)
                    refreshAnalytics()
                    _state.update {
                        it.copy(
                            isRunningBodyAnalysis = false,
                            cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                            statusMessage = "KI-Bodyanalyse gespeichert (nur Text, Foto wird nicht dauerhaft gespeichert)."
                        )
                    }
                }
                is AiResult.Error -> {
                    _state.update {
                        it.copy(
                            isRunningBodyAnalysis = false,
                            cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                            errorMessage = res.messageDe
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isRunningBodyAnalysis = false,
                    errorMessage = e.message ?: "KI-Bodyanalyse fehlgeschlagen."
                )
            }
        }
    }

    suspend fun deleteBodyAnalysis(id: Long) {
        if (AppLockController.requiresBodyAnalysisAuth(_state.value.lockMode, _state.value.isSessionUnlocked)) {
            _state.update { it.copy(errorMessage = "Bitte entsperre zuerst den Bereich KI-Bodyanalyse.") }
            return
        }
        analyticsRepository.deleteBodyAnalysis(id)
        refreshAnalytics()
        _state.update { it.copy(statusMessage = "Bodyanalyse gelöscht.") }
    }

    suspend fun sendCoachChatMessage(userText: String) {
        val clean = userText.trim()
        if (clean.isEmpty()) return
        analyticsRepository.saveCoachMessage(role = "USER", content = clean)
        val history = analyticsRepository.listCoachMessages().takeLast(10)
            .dropLast(1)
            .map { AiCoachTurn(role = it.role, content = it.content) }
        _state.update {
            it.copy(
                coachMessages = analyticsRepository.listCoachMessages(),
                isSendingCoachMessage = true,
                errorMessage = null
            )
        }
        try {
            val ctx = buildAiCoachContext()
            when (val res = fitnessAiPort.sendCoachMessage(clean, ctx, history)) {
                is AiResult.Success -> {
                    analyticsRepository.saveCoachMessage(role = "ASSISTANT", content = res.data)
                    _state.update {
                        it.copy(
                            coachMessages = analyticsRepository.listCoachMessages(),
                            cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                            isSendingCoachMessage = false
                        )
                    }
                }
                is AiResult.Error -> {
                    _state.update {
                        it.copy(
                            isSendingCoachMessage = false,
                            cloudQuota = fitnessAiPort.lastKnownQuota() ?: it.cloudQuota,
                            errorMessage = res.messageDe
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isSendingCoachMessage = false,
                    errorMessage = e.message ?: "Coach-Anfrage fehlgeschlagen."
                )
            }
        }
    }

    suspend fun clearCoachChat() {
        analyticsRepository.clearCoachChat()
        _state.update {
            it.copy(
                coachMessages = emptyList(),
                statusMessage = "Coach-Chat geleert."
            )
        }
    }

    fun buildChatGptShareText(): String =
        FitnessAiPort.buildExternalChatGptPrompt(buildAiCoachContext())

    private fun buildAiCoachContext(): AiCoachContext {
        val st = _state.value
        val profile = st.profile
        val targets = st.dashboardSummary?.targets ?: profile?.let { CalorieMacroCalculator.calculateTargets(it, st.today) }
        return AiCoachContext(
            goalDe = goalLabelDe(profile?.goal ?: GoalType.MAINTAIN),
            targetKcal = targets?.kcal ?: 2200,
            eatenKcalToday = st.dailyMacros.kcal,
            burnedKcalToday = st.burnedKcalToday + st.activeWorkoutBurnedKcal,
            proteinTodayG = st.dailyMacros.proteinGrams.roundToInt(),
            proteinTargetG = targets?.proteinGrams ?: 140,
            workoutsThisWeek = st.dashboardSummary?.workoutStreak?.completedDaysThisWeek ?: 0,
            weeklyTarget = profile?.weeklyTrainingTarget ?: 4,
            avgSleepHours = st.sleepDebtSummary?.avgHoursLast7Days ?: 7.5,
            activeProgramName = st.activeProgramDetail?.program?.name
        )
    }

    // --- Profile & Body ---

    suspend fun refreshProfileBody() {
        val today = clock.today()
        val measurements = bodyAndSleepRepository.listMeasurements()
        val sleepWindowStartIso = today.minus(DatePeriod(days = 6)).toString()
        val boundedSleep = db.sleepDao().entriesBetween(sleepWindowStartIso, today.toString())
        val sleepHistory = bodyAndSleepRepository.listSleepEntries(limit = 14)
        val sleepTarget = _state.value.profile?.sleepTargetHours ?: 8.0
        val sleepDebt = SleepDebtCalculator.calculateDebt(boundedSleep, sleepTarget)
        val pose = _state.value.selectedPhotoPose
        val photos = progressPhotoRepository.listByPose(pose)
        val ghostBytes = photos.firstOrNull()?.let { readPhotoBytesOrNull(it) }

        val beforeEntry = photos.lastOrNull()
        val afterEntry = photos.firstOrNull()?.takeIf { photos.size >= 2 }
        val beforeBytes = beforeEntry?.takeIf { afterEntry != null }?.let { readPhotoBytesOrNull(it) }
        val afterBytes = afterEntry?.let { readPhotoBytesOrNull(it) }
        val activeProvider = aiConfigStore.getProvider()

        _state.update {
            it.copy(
                today = today,
                aiProvider = activeProvider,
                aiModel = aiConfigStore.getModel(activeProvider),
                hasApiKeyForActiveProvider = aiConfigStore.hasActiveAiAccess(activeProvider),
                cloudBaseUrl = aiConfigStore.getBaseUrl(AiProviderKind.FITSTUDY_CLOUD),
                cloudSignedInEmail = aiConfigStore.getSignedInEmail(),
                cloudSignedInName = aiConfigStore.getSignedInName(),
                measurements = measurements,
                recentSleep = sleepHistory,
                sleepDebtSummary = sleepDebt,
                photosForPose = photos,
                latestGhostPhotoBytes = ghostBytes,
                compareBeforePhotoBytes = beforeBytes,
                compareAfterPhotoBytes = afterBytes,
                compareBeforeLabel = beforeEntry?.dateIso.orEmpty(),
                compareAfterLabel = afterEntry?.dateIso.orEmpty()
            )
        }
    }

    suspend fun saveMeasurementWithNavyBodyFat(
        weightKg: Double?,
        neckCm: Double?,
        waistCm: Double?,
        hipCm: Double?,
        chestCm: Double?,
        armCm: Double?,
        thighCm: Double?,
        notes: String
    ) {
        val profile = _state.value.profile
        val navyResult = if (profile != null && neckCm != null && waistCm != null) {
            NavyBodyFatCalculator.calculate(
                sex = profile.sex,
                heightCm = profile.heightCm,
                neckCm = neckCm,
                waistCm = waistCm,
                hipCm = hipCm
            )
        } else {
            null
        }

        val computedBodyFat = (navyResult as? BodyFatResult.Valid)?.percent
        try {
            bodyAndSleepRepository.logMeasurement(
                date = clock.today(),
                weightKg = weightKg,
                bodyFatPercent = computedBodyFat,
                waistCm = waistCm,
                chestCm = chestCm,
                armCm = armCm,
                thighCm = thighCm,
                notes = notes
            )
            _state.update {
                it.copy(
                    lastNavyBodyFat = navyResult,
                    statusMessage = "Körperwerte gespeichert."
                )
            }
            refreshProfileBody()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    lastNavyBodyFat = navyResult,
                    errorMessage = e.message ?: "Messwerte konnten nicht gespeichert werden."
                )
            }
        }
    }

    suspend fun logSleep(date: LocalDate, durationMinutes: Int) {
        setNightSleep(date, durationMinutes)
    }

    suspend fun setNightSleep(date: LocalDate, durationMinutes: Int) {
        try {
            bodyAndSleepRepository.setNightSleep(date, durationMinutes)
            refreshProfileBody()
            refreshDashboard()
            val d = "${date.dayOfMonth.toString().padStart(2, '0')}.${date.monthNumber.toString().padStart(2, '0')}.${date.year}"
            _state.update { it.copy(statusMessage = "Nachtschlaf für $d gespeichert.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Schlaf konnte nicht gespeichert werden.") }
        }
    }

    suspend fun addPowernap(date: LocalDate, durationMinutes: Int) {
        try {
            bodyAndSleepRepository.addNap(date, durationMinutes)
            refreshProfileBody()
            refreshDashboard()
            _state.update { it.copy(statusMessage = "Powernap (+$durationMinutes Min.) eingetragen.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Powernap konnte nicht gespeichert werden.") }
        }
    }

    suspend fun deleteSleepEntry(id: Long) {
        try {
            bodyAndSleepRepository.deleteSleepEntry(id)
            refreshProfileBody()
            refreshDashboard()
            _state.update { it.copy(statusMessage = "Schlafeintrag gelöscht.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Schlafeintrag konnte nicht gelöscht werden.") }
        }
    }

    suspend fun selectPhotoPose(pose: PhotoPose) {
        _state.update { it.copy(selectedPhotoPose = pose) }
        refreshProfileBody()
    }

    suspend fun saveProgressPhoto(
        pose: PhotoPose,
        bytes: ByteArray,
        weightKg: Double? = null,
        notes: String? = null
    ) {
        try {
            progressPhotoRepository.savePhoto(
                pose = pose,
                takenAt = clock.today(),
                bytes = bytes,
                weightKg = weightKg,
                notes = notes
            )
            refreshProfileBody()
            _state.update { it.copy(statusMessage = "Fortschrittsfoto sicher im privaten Tresor gespeichert.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Foto konnte nicht gespeichert werden.") }
        }
    }

    suspend fun deleteProgressPhoto(entry: ProgressPhotoEntity) {
        progressPhotoRepository.deletePhoto(entry)
        refreshProfileBody()
        _state.update { it.copy(statusMessage = "Foto gelöscht.") }
    }

    suspend fun loadComparisonPair(beforeEntry: ProgressPhotoEntity, afterEntry: ProgressPhotoEntity) {
        val beforeBytes = readPhotoBytesOrNull(beforeEntry)
        val afterBytes = readPhotoBytesOrNull(afterEntry)
        _state.update {
            it.copy(
                compareBeforePhotoBytes = beforeBytes,
                compareAfterPhotoBytes = afterBytes,
                compareBeforeLabel = beforeEntry.dateIso,
                compareAfterLabel = afterEntry.dateIso
            )
        }
    }

    private suspend fun readPhotoBytesOrNull(entry: ProgressPhotoEntity): ByteArray? = try {
        progressPhotoRepository.readPhotoBytes(entry)
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        null
    }

    suspend fun exportEncryptedBackup(passphrase: String): ByteArray? = try {
        backupManager.exportEncryptedBackup(passphrase)
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        _state.update { it.copy(errorMessage = e.message ?: "Backup-Erstellung fehlgeschlagen.") }
        null
    }

    suspend fun restoreEncryptedBackup(passphrase: String, archiveBytes: ByteArray): RestoreResult {
        val result = backupManager.restoreEncryptedBackup(passphrase, archiveBytes)
        when (result) {
            is RestoreResult.Success -> {
                val restoredLockMode = parseLockMode(userProfileRepository.loadProfile()?.lockMode)
                val lockWillRecover = restoredLockMode != AppLockMode.OFF &&
                    !biometricPort.isBiometricAvailable()
                initialize()
                val baseMessage = "Backup erfolgreich wiederhergestellt (${result.manifest.fileCount} Dateien)."
                _state.update {
                    it.copy(
                        statusMessage = if (lockWillRecover) {
                            "$baseMessage $LOCK_DISABLED_WARNING"
                        } else {
                            baseMessage
                        },
                        errorMessage = null
                    )
                }
            }

            is RestoreResult.Failed -> {
                _state.update { it.copy(errorMessage = result.reason) }
            }
        }
        return result
    }

    suspend fun exportNutritionCsv(): String = CsvJsonExporter.exportNutritionCsv(db)

    suspend fun exportWorkoutsCsv(): String = CsvJsonExporter.exportWorkoutsCsv(db)

    suspend fun exportAllJson(): String = CsvJsonExporter.exportAllJson(db)

    companion object {
        const val LOCK_DISABLED_WARNING =
            "App-Sperre wurde deaktiviert, weil keine Geräte-Sperre (PIN/Muster/Biometrie) mehr eingerichtet ist."
        const val TIMER_REPLACED_MESSAGE = "Vorheriger Timer wurde ersetzt."

        fun parseLockMode(raw: String?): AppLockMode =
            raw?.let { name -> AppLockMode.entries.firstOrNull { it.name == name } }
                ?: AppLockMode.OFF

        fun lockModeLabel(mode: AppLockMode): String = when (mode) {
            AppLockMode.OFF -> "Aus"
            AppLockMode.BODY_ONLY -> "Nur Körper & Fotos"
            AppLockMode.FULL_APP -> "Ganze App"
        }

        fun workoutTypeLabel(type: WorkoutType): String = when (type) {
            WorkoutType.STRENGTH -> "Krafttraining"
            WorkoutType.BODYWEIGHT -> "Eigengewicht"
            WorkoutType.ENDURANCE_MANUAL -> "Ausdauer"
            WorkoutType.MOBILITY -> "Mobilität"
            WorkoutType.CUSTOM -> "Benutzerdefiniert"
        }

        fun poseLabel(pose: PhotoPose): String = when (pose) {
            PhotoPose.FRONT -> "Front"
            PhotoPose.SIDE -> "Seite"
            PhotoPose.BACK -> "Rücken"
            PhotoPose.CUSTOM -> "Sonstige"
        }

        fun goalLabelDe(goal: GoalType): String = when (goal) {
            GoalType.LOSE -> "Abnehmen"
            GoalType.MAINTAIN -> "Halten"
            GoalType.GAIN -> "Muskelaufbau"
        }
    }
}
