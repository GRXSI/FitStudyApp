package com.fitstudy.app.ui

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.CanonicalUnit
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.BodyMeasurementEntity
import com.fitstudy.shared.db.ExerciseEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.FoodItemEntity
import com.fitstudy.shared.db.MealLogEntity
import com.fitstudy.shared.db.ProgressPhotoEntity
import com.fitstudy.shared.db.RecipeEntity
import com.fitstudy.shared.db.RecoveryCheckEntity
import com.fitstudy.shared.db.SearchResult
import com.fitstudy.shared.db.SeedDataLoader
import com.fitstudy.shared.db.SeedStats
import com.fitstudy.shared.db.ShoppingListItemEntity
import com.fitstudy.shared.db.SleepEntryEntity
import com.fitstudy.shared.db.StudyFolderEntity
import com.fitstudy.shared.db.StudyNoteEntity
import com.fitstudy.shared.db.WorkoutSessionEntity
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
import com.fitstudy.shared.domain.nutrition.NutritionRepository
import com.fitstudy.shared.domain.nutrition.OpenFoodFactsClient
import com.fitstudy.shared.domain.nutrition.PantryItemWithFood
import com.fitstudy.shared.domain.nutrition.PantryRepository
import com.fitstudy.shared.domain.nutrition.ParsedNutritionPer100
import com.fitstudy.shared.domain.nutrition.RecipeIngredientDraft
import com.fitstudy.shared.domain.nutrition.RecipePantryMatch
import com.fitstudy.shared.domain.nutrition.WaterTracker
import com.fitstudy.shared.domain.profile.AgeCheckResult
import com.fitstudy.shared.domain.profile.UserProfile
import com.fitstudy.shared.domain.profile.UserProfileRepository
import com.fitstudy.shared.domain.security.AppLockController
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.domain.security.AppTab
import com.fitstudy.shared.domain.study.ExamCountdownStatus
import com.fitstudy.shared.domain.study.PomodoroConfig
import com.fitstudy.shared.domain.study.PomodoroEngine
import com.fitstudy.shared.domain.study.StudyRepository
import com.fitstudy.shared.domain.training.ActiveTimerState
import com.fitstudy.shared.domain.training.ActiveWorkoutEngine
import com.fitstudy.shared.domain.training.ActiveWorkoutState
import com.fitstudy.shared.domain.training.CalorieBurnEstimator
import com.fitstudy.shared.domain.training.ExerciseSessionRecord
import com.fitstudy.shared.domain.training.PoseExercise
import com.fitstudy.shared.domain.training.ProgressionEngine
import com.fitstudy.shared.domain.training.ProgressionFeedback
import com.fitstudy.shared.domain.training.RecoveryHint
import com.fitstudy.shared.domain.training.SetEntry
import com.fitstudy.shared.domain.training.TimerEngine
import com.fitstudy.shared.domain.training.WorkoutRepository
import com.fitstudy.shared.domain.training.WorkoutSetInput
import com.fitstudy.shared.domain.training.WorkoutType
import com.fitstudy.shared.ports.AiVisionPort
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.BiometricPort
import com.fitstudy.shared.ports.FileStoragePort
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

    // Heute / Dashboard
    val dashboardSummary: DashboardSummary? = null,
    val overviewPeriod: OverviewPeriod = OverviewPeriod.WEEK,
    val periodOverview: PeriodOverview? = null,

    // Ernährung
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

    // Training
    val selectedWorkoutType: WorkoutType = WorkoutType.STRENGTH,
    val activeWorkout: ActiveWorkoutState? = null,
    val activeWorkoutElapsedSeconds: Long = 0L,
    val activeWorkoutBurnedKcal: Int = 0,
    val burnedKcalToday: Int = 0,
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

    // Lernen
    val currentFolderId: Long? = null,
    val folderBreadcrumbs: List<StudyFolderEntity> = emptyList(),
    val foldersInCurrent: List<StudyFolderEntity> = emptyList(),
    val notesInCurrent: List<StudyNoteEntity> = emptyList(),
    val studySearchQuery: String = "",
    val studySearchResults: List<SearchResult> = emptyList(),
    val upcomingExams: List<ExamCountdownStatus> = emptyList(),
    val studyMinutesToday: Int = 0,
    val pomodoroConfig: PomodoroConfig = PomodoroConfig(),
    val completedPomodoroCycles: Int = 0,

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
    private val openFoodFactsClient: OpenFoodFactsClient = OpenFoodFactsClient(db),
    private val pantryRepository: PantryRepository = PantryRepository(db, clock),
    private val userProfileRepository: UserProfileRepository = UserProfileRepository(db, clock),
    private val nutritionRepository: NutritionRepository = NutritionRepository(db, clock),
    private val waterTracker: WaterTracker = WaterTracker(db, clock),
    private val workoutRepository: WorkoutRepository = WorkoutRepository(db, clock),
    private val bodyAndSleepRepository: BodyAndSleepRepository = BodyAndSleepRepository(db, clock),
    private val progressPhotoRepository: ProgressPhotoRepository = ProgressPhotoRepository(db, fileStoragePort, clock),
    private val studyRepository: StudyRepository = StudyRepository(db, clock),
    private val backupManager: BackupManager = BackupManager(db, fileStoragePort, backupCryptoPort, clock),
    private val dashboardSummaryUseCase: DashboardSummaryUseCase = DashboardSummaryUseCase(
        db = db,
        clock = clock,
        userProfileRepository = userProfileRepository,
        nutritionRepository = nutritionRepository,
        waterTracker = waterTracker,
        workoutRepository = workoutRepository,
        bodyAndSleepRepository = bodyAndSleepRepository,
        studyRepository = studyRepository
    ),
    private val waterReminderStateStore: WaterReminderStateStore = InMemoryWaterReminderStateStore()
) {
    private val _state = MutableStateFlow(
        FitStudyUiState(
            today = clock.today(),
            waterReminderEnabled = waterReminderStateStore.isEnabled()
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
        val check = userProfileRepository.saveProfile(normalized)
        return when (check) {
            is AgeCheckResult.RejectedUnderage -> {
                _state.update { it.copy(errorMessage = check.message) }
                OnboardingSubmitResult(accepted = false, error = check.message)
            }

            is AgeCheckResult.Allowed -> {
                _state.update {
                    it.copy(
                        profile = normalized,
                        errorMessage = null,
                        statusMessage = "Profil & Tagesziele aktualisiert."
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
            CoachQuickAction.START_POMODORO -> {
                selectTab(AppTab.STUDY)
                startPomodoroFocus()
            }
            CoachQuickAction.START_WORKOUT -> {
                selectTab(AppTab.TRAINING)
                if (_state.value.activeWorkout == null) {
                    startLiveWorkout(WorkoutType.STRENGTH)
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
            current.copy(
                profile = updatedProfile ?: current.profile,
                lockMode = mode,
                isSessionUnlocked = unlocked,
                showLockGate = mustLockNow,
                pendingLockedTab = if (mustLockNow) current.selectedTab else null,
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
        _state.update {
            it.copy(
                today = today,
                dashboardSummary = summary,
                periodOverview = overview,
                dailyWaterMl = summary.waterMl,
                dailyMacros = summary.consumedMacros,
                burnedKcalToday = summary.burnedKcalToday,
                studyMinutesToday = summary.studyMinutesToday,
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
            AppTab.STUDY -> refreshStudy()
            AppTab.PROFILE_BODY -> refreshProfileBody()
        }
    }

    // --- Nutrition ---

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
        val query = _state.value.foodSearchQuery
        val searchResults = if (query.isBlank()) {
            db.foodDao().getAll().take(30)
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
                foodSearchResults = searchResults
            )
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
            db.foodDao().getAll().take(30)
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

    // --- Training ---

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
        _state.update {
            it.copy(
                today = today,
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
            _state.update {
                it.copy(
                    activeWorkout = null,
                    activeWorkoutElapsedSeconds = 0L,
                    activeWorkoutBurnedKcal = 0,
                    draftSets = emptyList(),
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
        durationSeconds: Int,
        isPhaseAdvance: Boolean = false
    ) {
        val replacedExisting = !isPhaseAdvance && _state.value.activeTimer != null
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

    // --- Study ---

    suspend fun refreshStudy() {
        val today = clock.today()
        val folderId = _state.value.currentFolderId
        val folders = studyRepository.listFolders(folderId)
        val notes = studyRepository.listNotesInFolder(folderId)
        val exams = studyRepository.listUpcomingExams(today)
        val minutes = studyRepository.totalStudyMinutesOnDate(today)
        val breadcrumbs = buildBreadcrumbs(folderId)
        val query = _state.value.studySearchQuery
        val searchResults = if (query.isBlank()) emptyList() else studyRepository.searchFts(query)
        val activeTimer = workoutRepository.loadActiveTimer()
        val remaining = activeTimer?.let { TimerEngine.remainingSeconds(it, clock.nowEpochMillis()) } ?: 0

        _state.update {
            it.copy(
                today = today,
                folderBreadcrumbs = breadcrumbs,
                foldersInCurrent = folders,
                notesInCurrent = notes,
                upcomingExams = exams,
                studyMinutesToday = minutes,
                studySearchResults = searchResults,
                activeTimer = activeTimer,
                activeTimerRemainingSeconds = remaining
            )
        }
    }

    private suspend fun buildBreadcrumbs(folderId: Long?): List<StudyFolderEntity> {
        val chain = mutableListOf<StudyFolderEntity>()
        var currentId = folderId
        val visited = mutableSetOf<Long>()
        while (currentId != null && visited.add(currentId)) {
            val folder = db.studyFolderDao().getById(currentId) ?: break
            chain.add(folder)
            currentId = folder.parentFolderId
        }
        return chain.reversed()
    }

    suspend fun openFolder(folderId: Long?) {
        _state.update { it.copy(currentFolderId = folderId) }
        refreshStudy()
    }

    suspend fun navigateFolderUp() {
        val currentId = _state.value.currentFolderId ?: return
        val parentId = db.studyFolderDao().getById(currentId)?.parentFolderId
        openFolder(parentId)
    }

    suspend fun createFolder(name: String) {
        try {
            studyRepository.createFolder(name, _state.value.currentFolderId)
            refreshStudy()
            _state.update { it.copy(statusMessage = "Ordner '${name.trim()}' erstellt.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Ordner konnte nicht erstellt werden.") }
        }
    }

    suspend fun saveNote(title: String, markdown: String, tagsCsv: String, existingNoteId: Long = 0L) {
        try {
            val tags = tagsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            studyRepository.saveNote(
                folderId = _state.value.currentFolderId,
                title = title,
                markdown = markdown,
                tags = tags,
                existingNoteId = existingNoteId
            )
            refreshStudy()
            _state.update { it.copy(statusMessage = "Notiz '${title.trim()}' gespeichert.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Notiz konnte nicht gespeichert werden.") }
        }
    }

    suspend fun searchStudyFts(query: String) {
        _state.update { it.copy(studySearchQuery = query) }
        val hits = if (query.isBlank()) emptyList() else studyRepository.searchFts(query)
        _state.update { it.copy(studySearchResults = hits) }
    }

    suspend fun createExam(title: String, examDate: LocalDate, targetHours: Double) {
        try {
            studyRepository.saveExamCountdown(
                title = title,
                examDate = examDate,
                targetHours = targetHours,
                folderId = _state.value.currentFolderId
            )
            refreshStudy()
            refreshDashboard()
            _state.update { it.copy(statusMessage = "Prüfung '${title.trim()}' angelegt.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Prüfung konnte nicht gespeichert werden.") }
        }
    }

    suspend fun logStudySession(durationMinutes: Int, isReading: Boolean, note: String) {
        try {
            studyRepository.logStudySession(
                folderId = _state.value.currentFolderId,
                durationMinutes = durationMinutes,
                isReading = isReading,
                date = clock.today(),
                note = note.ifBlank { null }
            )
            refreshStudy()
            refreshDashboard()
            val label = if (isReading) "Lesezeit" else "Lernzeit"
            _state.update { it.copy(statusMessage = "$durationMinutes Min. $label eingetragen.") }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update { it.copy(errorMessage = e.message ?: "Einheit konnte nicht gespeichert werden.") }
        }
    }

    fun selectPomodoroPreset(config: PomodoroConfig) {
        _state.update { it.copy(pomodoroConfig = config) }
    }

    suspend fun startPomodoroFocus() {
        val replacedExisting = _state.value.activeTimer != null
        val config = _state.value.pomodoroConfig
        val now = clock.nowEpochMillis()
        val timer = PomodoroEngine.startFocusTimer(config, now, "Pomodoro-Fokus (${config.focusMinutes} Min.)")
        workoutRepository.saveActiveTimer(timer)
        timerServicePort.startTimer(
            kind = timer.kind,
            label = timer.label,
            durationSeconds = config.focusMinutes * 60,
            targetEndEpochMillis = timer.endEpochMillis
        )
        _state.update {
            it.copy(
                activeTimer = timer,
                activeTimerRemainingSeconds = config.focusMinutes * 60,
                statusMessage = if (replacedExisting) TIMER_REPLACED_MESSAGE else it.statusMessage
            )
        }
    }

    suspend fun advancePomodoroPhase() {
        val current = _state.value
        val activeKind = current.activeTimer?.kind ?: TimerKind.STUDY_POMODORO_FOCUS
        if (activeKind != TimerKind.STUDY_POMODORO_FOCUS && activeKind != TimerKind.STUDY_POMODORO_BREAK) {
            _state.update {
                it.copy(
                    statusMessage = "Ein Trainings-Timer ist aktiv. Bitte beende ihn zuerst, um eine Pomodoro-Phase zu starten."
                )
            }
            return
        }
        val completed = if (activeKind == TimerKind.STUDY_POMODORO_FOCUS) {
            current.completedPomodoroCycles + 1
        } else {
            current.completedPomodoroCycles
        }
        val (nextKind, nextMinutes) = PomodoroEngine.nextPhase(
            currentKind = activeKind,
            completedFocusCycles = completed,
            config = current.pomodoroConfig
        )
        val label = if (nextKind == TimerKind.STUDY_POMODORO_FOCUS) {
            "Pomodoro-Fokus ($nextMinutes Min.)"
        } else {
            "Pomodoro-Pause ($nextMinutes Min.)"
        }
        _state.update { it.copy(completedPomodoroCycles = completed) }
        startTimer(nextKind, label, nextMinutes * 60, isPhaseAdvance = true)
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

        _state.update {
            it.copy(
                today = today,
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
    }
}
