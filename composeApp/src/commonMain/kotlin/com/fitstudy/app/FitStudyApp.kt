package com.fitstudy.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.app.ui.analytics.AnalyticsScreen
import com.fitstudy.app.ui.components.FitStudyIcons
import com.fitstudy.app.ui.components.LiveSessionMiniBar
import com.fitstudy.app.ui.components.formatCountdownMmSs
import com.fitstudy.app.ui.components.formatElapsedHhMmSs
import com.fitstudy.app.ui.lock.LockGateOverlay
import com.fitstudy.app.ui.nutrition.NutritionScreen
import com.fitstudy.app.ui.onboarding.OnboardingScreen
import com.fitstudy.app.ui.profile.ProfileBodyScreen
import com.fitstudy.app.ui.theme.FitStudyTheme
import com.fitstudy.app.ui.theme.fitStudyAccents
import com.fitstudy.app.ui.today.TodayScreen
import com.fitstudy.app.ui.training.TrainingScreen
import com.fitstudy.shared.domain.body.PhotoPose
import com.fitstudy.shared.domain.dashboard.CoachQuickAction
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.domain.security.AppTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun FitStudyApp(
    stateHolder: FitStudyRootStateHolder,
    onOpenGhostCamera: (PhotoPose, ByteArray?) -> Unit = { _, _ -> },
    onRequestScanLabel: () -> Unit = {},
    onOpenLiveScanner: () -> Unit = onRequestScanLabel,
    onOpenPoseCounter: () -> Unit = {},
    onCaptureFoodPhoto: (String?) -> Unit = {},
    onPickFoodPhoto: (String?) -> Unit = {},
    onCaptureBodyPhoto: () -> Unit = {},
    onPickBodyPhoto: () -> Unit = {},
    onShareToChatGpt: (String) -> Unit = {},
    onStartGoogleSignIn: () -> Unit = {},
    onBodyAnalysisVisibilityChanged: (Boolean) -> Unit = {},
    onWaterReminderChanged: (Boolean) -> Unit = {},
    onTimerStarted: () -> Unit = {},
    onExportEncryptedBackup: (String) -> Unit = {},
    onRestoreEncryptedBackup: (String) -> Unit = {},
    onExportNutritionCsv: () -> Unit = {},
    onExportWorkoutsCsv: () -> Unit = {},
    onExportAllJson: () -> Unit = {}
) {
    val uiState by stateHolder.state.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(stateHolder) {
        stateHolder.initialize()
    }

    LaunchedEffect(uiState.selectedTab, uiState.requiresOnboarding, uiState.showLockGate) {
        if (!uiState.isInitializing && !uiState.requiresOnboarding && !uiState.showLockGate) {
            stateHolder.refreshTab(uiState.selectedTab)
        }
    }

    LaunchedEffect(uiState.activeTimer?.endEpochMillis, uiState.activeTimer?.pausedRemainingSeconds) {
        val timer = uiState.activeTimer
        if (timer != null && timer.pausedRemainingSeconds == null) {
            while (true) {
                stateHolder.refreshTimerTick()
                if (stateHolder.state.value.activeTimerRemainingSeconds <= 0) {
                    break
                }
                delay(1_000L)
            }
        }
    }

    LaunchedEffect(
        uiState.activeWorkout?.startedAtEpochMillis,
        uiState.activeWorkout?.pausedAtEpochMillis
    ) {
        val workout = uiState.activeWorkout
        if (workout != null && !workout.isPaused) {
            while (true) {
                stateHolder.refreshActiveWorkoutTick()
                delay(1_000L)
            }
        }
    }

    LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            stateHolder.dismissMessages()
        }
    }

    FitStudyTheme {
        val accents = MaterialTheme.fitStudyAccents
        when {
            uiState.isInitializing -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            uiState.requiresOnboarding -> {
                OnboardingScreen(
                    errorMessage = uiState.onboardingError,
                    onSubmit = { profile ->
                        scope.launch {
                            stateHolder.submitOnboarding(profile)
                        }
                    }
                )
            }

            uiState.showLockGate -> {
                LockGateOverlay(
                    isBodyOnly = uiState.lockMode == AppLockMode.BODY_ONLY,
                    onUnlockClick = {
                        scope.launch {
                            stateHolder.attemptBiometricUnlock()
                        }
                    },
                    onBackClick = {
                        stateHolder.selectTab(AppTab.TODAY)
                    }
                )
            }

            else -> {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        Column {
                            val activeWorkout = uiState.activeWorkout
                            val activeTimer = uiState.activeTimer
                            if (activeWorkout != null && uiState.selectedTab != AppTab.TRAINING) {
                                LiveSessionMiniBar(
                                    title = "Live: ${activeWorkout.title} · ${formatElapsedHhMmSs(uiState.activeWorkoutElapsedSeconds)}",
                                    subtitle = "~${uiState.activeWorkoutBurnedKcal} kcal verbrannt · ${uiState.dailyMacros.kcal} kcal gegessen",
                                    accentColor = accents.training,
                                    isPaused = activeWorkout.isPaused,
                                    onClick = { stateHolder.selectTab(AppTab.TRAINING) }
                                )
                            } else if (activeTimer != null && uiState.selectedTab != AppTab.TRAINING) {
                                LiveSessionMiniBar(
                                    title = "${activeTimer.label} · ${formatCountdownMmSs(uiState.activeTimerRemainingSeconds)}",
                                    subtitle = if (activeTimer.pausedRemainingSeconds != null) "Pausiert" else "Läuft aktiv",
                                    accentColor = accents.training,
                                    isPaused = activeTimer.pausedRemainingSeconds != null,
                                    onClick = { stateHolder.selectTab(AppTab.TRAINING) }
                                )
                            }

                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp
                            ) {
                                NavigationBarItem(
                                    selected = uiState.selectedTab == AppTab.TODAY,
                                    onClick = { stateHolder.selectTab(AppTab.TODAY) },
                                    icon = { Icon(FitStudyIcons.Today, contentDescription = "Heute") },
                                    label = { Text("Heute") }
                                )
                                NavigationBarItem(
                                    selected = uiState.selectedTab == AppTab.NUTRITION,
                                    onClick = { stateHolder.selectTab(AppTab.NUTRITION) },
                                    icon = { Icon(FitStudyIcons.Nutrition, contentDescription = "Ernährung") },
                                    label = { Text("Ernährung") }
                                )
                                NavigationBarItem(
                                    selected = uiState.selectedTab == AppTab.TRAINING,
                                    onClick = { stateHolder.selectTab(AppTab.TRAINING) },
                                    icon = { Icon(FitStudyIcons.Training, contentDescription = "Training") },
                                    label = { Text("Training") }
                                )
                                NavigationBarItem(
                                    selected = uiState.selectedTab == AppTab.ANALYTICS,
                                    onClick = { stateHolder.selectTab(AppTab.ANALYTICS) },
                                    icon = { Icon(FitStudyIcons.Analytics, contentDescription = "Analyse") },
                                    label = { Text("Analyse") }
                                )
                                NavigationBarItem(
                                    selected = uiState.selectedTab == AppTab.PROFILE_BODY,
                                    onClick = { stateHolder.selectTab(AppTab.PROFILE_BODY) },
                                    icon = { Icon(FitStudyIcons.Profile, contentDescription = "Profil") },
                                    label = { Text("Profil") }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        when (uiState.selectedTab) {
                            AppTab.TODAY -> TodayScreen(
                                uiState = uiState,
                                onAddWater = { ml -> scope.launch { stateHolder.addQuickWater(ml) } },
                                onSelectPeriod = { period -> scope.launch { stateHolder.setOverviewPeriod(period) } },
                                onNavigateToAnalytics = { stateHolder.selectTab(AppTab.ANALYTICS) },
                                onNavigateToTraining = { stateHolder.selectTab(AppTab.TRAINING) },
                                onStartProgramDay = { day ->
                                    onTimerStarted()
                                    scope.launch {
                                        stateHolder.selectTab(AppTab.TRAINING)
                                        stateHolder.startProgramDayAsLiveSession(day)
                                    }
                                },
                                onCoachAction = { action ->
                                    if (action == CoachQuickAction.START_WORKOUT ||
                                        action == CoachQuickAction.START_LIGHT_WORKOUT
                                    ) {
                                        onTimerStarted()
                                    }
                                    scope.launch { stateHolder.executeCoachAction(action) }
                                },
                                onStartLiveWorkoutQuick = {
                                    onTimerStarted()
                                    scope.launch {
                                        stateHolder.selectTab(AppTab.TRAINING)
                                        if (stateHolder.state.value.activeWorkout == null) {
                                            stateHolder.startLiveWorkout()
                                        }
                                    }
                                }
                            )

                            AppTab.NUTRITION -> NutritionScreen(
                                uiState = uiState,
                                onSearchFoods = { q -> scope.launch { stateHolder.searchFoods(q) } },
                                onSearchOnlineFoods = { q -> scope.launch { stateHolder.searchOnlineFoods(q) } },
                                onLogFood = { food, amount, unit, slot ->
                                    scope.launch { stateHolder.logFoodMeal(food, amount, unit, slot) }
                                },
                                onLogOnlineFood = { food, amount, unit, slot ->
                                    scope.launch { stateHolder.logOnlineFoodMeal(food, amount, unit, slot) }
                                },
                                onLogManualFood = { name, kcal, p, c, f, grams, slot ->
                                    scope.launch { stateHolder.logManualFoodAndMeal(name, kcal, p, c, f, grams, slot) }
                                },
                                onLookupBarcode = { code ->
                                    scope.launch { stateHolder.lookupBarcode(code) }
                                },
                                onOpenLiveScanner = onOpenLiveScanner,
                                onCaptureFoodPhoto = onCaptureFoodPhoto,
                                onPickFoodPhoto = onPickFoodPhoto,
                                onAnalyzeFoodText = { desc ->
                                    scope.launch { stateHolder.analyzeFoodText(desc) }
                                },
                                onLogAiMealAnalysis = { result, mult, slot ->
                                    scope.launch { stateHolder.logAiMealAnalysis(result, mult, slot) }
                                },
                                onGenerateMealPlan = { req ->
                                    scope.launch { stateHolder.generateMealPlan(req) }
                                },
                                onLogMealPlanItemToday = { id ->
                                    scope.launch { stateHolder.logMealPlanItemToday(id) }
                                },
                                onAddMealPlanToShoppingList = { planId, dayIdx ->
                                    scope.launch { stateHolder.addMealPlanToShoppingList(planId, dayIdx) }
                                },
                                onStartGoogleSignIn = onStartGoogleSignIn,
                                onNavigateToAiSettings = { stateHolder.selectTab(AppTab.PROFILE_BODY) },
                                onSaveRecipe = { name, servings, ingredients ->
                                    scope.launch { stateHolder.saveRecipe(name, servings, ingredients) }
                                },
                                onUpsertPantryItem = { food, amount, unit ->
                                    scope.launch { stateHolder.upsertPantryItem(food, amount, unit) }
                                },
                                onRemovePantryItem = { id ->
                                    scope.launch { stateHolder.removePantryItem(id) }
                                },
                                onAddMissingToShoppingList = { match ->
                                    scope.launch { stateHolder.addMissingIngredientsToShoppingList(match) }
                                },
                                onLogRecipeServing = { match, slot ->
                                    scope.launch { stateHolder.logRecipeServing(match, 1.0, slot) }
                                },
                                onAddManualShoppingItem = { name, amount, unit ->
                                    scope.launch { stateHolder.addManualShoppingItem(name, amount, unit) }
                                },
                                onToggleShoppingItem = { id ->
                                    scope.launch { stateHolder.toggleShoppingItem(id) }
                                },
                                onDeleteShoppingItem = { id ->
                                    scope.launch { stateHolder.deleteShoppingItem(id) }
                                },
                                onClearCheckedShoppingItems = {
                                    scope.launch { stateHolder.clearCheckedShoppingItems() }
                                },
                                onAddWater = { ml -> scope.launch { stateHolder.addQuickWater(ml) } },
                                onToggleWaterReminder = { enabled ->
                                    stateHolder.setWaterReminderEnabled(enabled)
                                    onWaterReminderChanged(enabled)
                                }
                            )

                            AppTab.TRAINING -> TrainingScreen(
                                uiState = uiState,
                                onSelectWorkoutType = stateHolder::selectWorkoutType,
                                onStartLiveWorkout = { type, title ->
                                    onTimerStarted()
                                    scope.launch { stateHolder.startLiveWorkout(type, title) }
                                },
                                onPauseLiveWorkout = { scope.launch { stateHolder.pauseLiveWorkout() } },
                                onResumeLiveWorkout = {
                                    onTimerStarted()
                                    scope.launch { stateHolder.resumeLiveWorkout() }
                                },
                                onFinishLiveWorkout = { titleOverride, distanceKm, notes ->
                                    scope.launch { stateHolder.finishLiveWorkout(titleOverride, distanceKm, notes) }
                                },
                                onDiscardLiveWorkout = { scope.launch { stateHolder.discardLiveWorkout() } },
                                onOpenPoseCounter = onOpenPoseCounter,
                                onSelectProgram = { id -> scope.launch { stateHolder.selectWorkoutProgram(id) } },
                                onActivateProgram = { id -> scope.launch { stateHolder.activateWorkoutProgram(id) } },
                                onStartProgramDay = { day ->
                                    onTimerStarted()
                                    scope.launch { stateHolder.startProgramDayAsLiveSession(day) }
                                },
                                onFindSwapCandidates = { exId -> stateHolder.findSwapCandidates(exId) },
                                onSwapLiveQueueExercise = { idx, ex -> stateHolder.swapLiveQueueExercise(idx, ex) },
                                onSearchExercises = { q -> scope.launch { stateHolder.searchExercises(q) } },
                                onToggleFavorite = { id -> scope.launch { stateHolder.toggleExerciseFavorite(id) } },
                                onAddDraftSet = { exercise, weight, reps, isWarmup ->
                                    scope.launch { stateHolder.addDraftSet(exercise, weight, reps, isWarmup) }
                                },
                                onRemoveDraftSet = { idx -> scope.launch { stateHolder.removeDraftSet(idx) } },
                                onSaveWorkout = { title, duration, distance, notes ->
                                    scope.launch { stateHolder.saveWorkoutSession(title, duration, distance, notes) }
                                },
                                onStartTimer = { kind, label, secs ->
                                    onTimerStarted()
                                    scope.launch { stateHolder.startTimer(kind, label, secs) }
                                },
                                onPauseTimer = { scope.launch { stateHolder.pauseActiveTimer() } },
                                onResumeTimer = {
                                    onTimerStarted()
                                    scope.launch { stateHolder.resumeActiveTimer() }
                                },
                                onCancelTimer = { scope.launch { stateHolder.cancelActiveTimer() } },
                                onSaveRecoveryCheck = { soreness, stress, energy, notes ->
                                    scope.launch { stateHolder.saveRecoveryCheck(soreness, stress, energy, notes) }
                                }
                            )

                            AppTab.ANALYTICS -> AnalyticsScreen(
                                uiState = uiState,
                                onAcceptAdaptiveTarget = { scope.launch { stateHolder.acceptAdaptiveTdeeTarget() } },
                                onResetAdaptiveTarget = { scope.launch { stateHolder.resetAdaptiveTdeeTarget() } },
                                onUnlockBodyAnalysis = { scope.launch { stateHolder.unlockBodyAnalysisWithBiometrics() } },
                                onCaptureBodyPhoto = onCaptureBodyPhoto,
                                onPickBodyPhoto = onPickBodyPhoto,
                                onDeleteBodyAnalysis = { id -> scope.launch { stateHolder.deleteBodyAnalysis(id) } },
                                onSendCoachMessage = { text -> scope.launch { stateHolder.sendCoachChatMessage(text) } },
                                onClearCoachChat = { scope.launch { stateHolder.clearCoachChat() } },
                                onShareToChatGpt = { onShareToChatGpt(stateHolder.buildChatGptShareText()) },
                                onStartGoogleSignIn = onStartGoogleSignIn,
                                onNavigateToAiSettings = { stateHolder.selectTab(AppTab.PROFILE_BODY) },
                                onBodyAnalysisVisibilityChanged = onBodyAnalysisVisibilityChanged
                            )

                            AppTab.PROFILE_BODY -> ProfileBodyScreen(
                                uiState = uiState,
                                onUpdateProfile = { profile ->
                                    scope.launch { stateHolder.updateProfile(profile) }
                                },
                                onSaveMeasurement = { weight, neck, waist, hip, chest, arm, thigh, notes ->
                                    scope.launch {
                                        stateHolder.saveMeasurementWithNavyBodyFat(
                                            weightKg = weight,
                                            neckCm = neck,
                                            waistCm = waist,
                                            hipCm = hip,
                                            chestCm = chest,
                                            armCm = arm,
                                            thighCm = thigh,
                                            notes = notes
                                        )
                                    }
                                },
                                onSetNightSleep = { date, mins ->
                                    scope.launch { stateHolder.setNightSleep(date, mins) }
                                },
                                onAddPowernap = { date, mins ->
                                    scope.launch { stateHolder.addPowernap(date, mins) }
                                },
                                onDeleteSleepEntry = { id ->
                                    scope.launch { stateHolder.deleteSleepEntry(id) }
                                },
                                onSelectPhotoPose = { pose -> scope.launch { stateHolder.selectPhotoPose(pose) } },
                                onOpenGhostCamera = onOpenGhostCamera,
                                onDeletePhoto = { entry -> scope.launch { stateHolder.deleteProgressPhoto(entry) } },
                                onSetLockMode = { mode -> scope.launch { stateHolder.setLockMode(mode) } },
                                onSelectAiProvider = stateHolder::selectAiProvider,
                                onSaveAiConfig = stateHolder::saveAiConfig,
                                onClearAiKey = stateHolder::clearAiKey,
                                onSaveCloudBackendUrl = stateHolder::saveCloudBackendUrl,
                                onStartGoogleSignIn = onStartGoogleSignIn,
                                onSignOutCloudAccount = { scope.launch { stateHolder.signOutCloudAccount() } },
                                onTestAiConnection = { scope.launch { stateHolder.testAiConnection() } },
                                onExportEncryptedBackup = onExportEncryptedBackup,
                                onRestoreEncryptedBackup = onRestoreEncryptedBackup,
                                onExportNutritionCsv = onExportNutritionCsv,
                                onExportWorkoutsCsv = onExportWorkoutsCsv,
                                onExportAllJson = onExportAllJson
                            )
                        }
                    }
                }
            }
        }
    }
}
