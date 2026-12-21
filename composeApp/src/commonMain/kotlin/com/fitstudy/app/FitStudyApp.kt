package com.fitstudy.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.app.ui.components.FitStudyIcons
import com.fitstudy.app.ui.lock.LockGateOverlay
import com.fitstudy.app.ui.nutrition.NutritionScreen
import com.fitstudy.app.ui.onboarding.OnboardingScreen
import com.fitstudy.app.ui.profile.ProfileBodyScreen
import com.fitstudy.app.ui.study.StudyScreen
import com.fitstudy.app.ui.theme.FitStudyTheme
import com.fitstudy.app.ui.today.TodayScreen
import com.fitstudy.app.ui.training.TrainingScreen
import com.fitstudy.shared.domain.body.PhotoPose
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.domain.security.AppTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun FitStudyApp(
    stateHolder: FitStudyRootStateHolder,
    onOpenGhostCamera: (PhotoPose, ByteArray?) -> Unit = { _, _ -> },
    onRequestScanLabel: () -> Unit = {},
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

    LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            stateHolder.dismissMessages()
        }
    }

    FitStudyTheme {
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
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar {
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
                                selected = uiState.selectedTab == AppTab.STUDY,
                                onClick = { stateHolder.selectTab(AppTab.STUDY) },
                                icon = { Icon(FitStudyIcons.Study, contentDescription = "Lernen") },
                                label = { Text("Lernen") }
                            )
                            NavigationBarItem(
                                selected = uiState.selectedTab == AppTab.PROFILE_BODY,
                                onClick = { stateHolder.selectTab(AppTab.PROFILE_BODY) },
                                icon = { Icon(FitStudyIcons.Profile, contentDescription = "Profil") },
                                label = { Text("Profil") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        when (uiState.selectedTab) {
                            AppTab.TODAY -> TodayScreen(
                                uiState = uiState,
                                onAddWater = { ml -> scope.launch { stateHolder.addQuickWater(ml) } },
                                onSelectPeriod = { period -> scope.launch { stateHolder.setOverviewPeriod(period) } },
                                onNavigateToStudy = { stateHolder.selectTab(AppTab.STUDY) }
                            )

                            AppTab.NUTRITION -> NutritionScreen(
                                uiState = uiState,
                                onSearchFoods = { q -> scope.launch { stateHolder.searchFoods(q) } },
                                onLogFood = { food, amount, unit, slot ->
                                    scope.launch { stateHolder.logFoodMeal(food, amount, unit, slot) }
                                },
                                onLogManualFood = { name, kcal, p, c, f, grams, slot ->
                                    scope.launch { stateHolder.logManualFoodAndMeal(name, kcal, p, c, f, grams, slot) }
                                },
                                onLookupBarcode = { code ->
                                    scope.launch { stateHolder.lookupBarcode(code) }
                                },
                                onRequestScanLabel = onRequestScanLabel,
                                onSaveRecipe = { name, servings, ingredients ->
                                    scope.launch { stateHolder.saveRecipe(name, servings, ingredients) }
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

                            AppTab.STUDY -> StudyScreen(
                                uiState = uiState,
                                onSelectPomodoroPreset = stateHolder::selectPomodoroPreset,
                                onStartPomodoro = {
                                    onTimerStarted()
                                    scope.launch { stateHolder.startPomodoroFocus() }
                                },
                                onPauseTimer = { scope.launch { stateHolder.pauseActiveTimer() } },
                                onResumeTimer = {
                                    onTimerStarted()
                                    scope.launch { stateHolder.resumeActiveTimer() }
                                },
                                onAdvancePomodoroPhase = {
                                    onTimerStarted()
                                    scope.launch { stateHolder.advancePomodoroPhase() }
                                },
                                onCancelTimer = { scope.launch { stateHolder.cancelActiveTimer() } },
                                onOpenFolder = { id -> scope.launch { stateHolder.openFolder(id) } },
                                onNavigateFolderUp = { scope.launch { stateHolder.navigateFolderUp() } },
                                onCreateFolder = { name -> scope.launch { stateHolder.createFolder(name) } },
                                onSaveNote = { title, md, tags, existingId ->
                                    scope.launch { stateHolder.saveNote(title, md, tags, existingId) }
                                },
                                onSearchStudyFts = { q -> scope.launch { stateHolder.searchStudyFts(q) } },
                                onCreateExam = { title, date, hours ->
                                    scope.launch { stateHolder.createExam(title, date, hours) }
                                },
                                onLogStudySession = { mins, isReading, note ->
                                    scope.launch { stateHolder.logStudySession(mins, isReading, note) }
                                }
                            )

                            AppTab.PROFILE_BODY -> ProfileBodyScreen(
                                uiState = uiState,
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
                                onLogSleep = { date, mins -> scope.launch { stateHolder.logSleep(date, mins) } },
                                onSelectPhotoPose = { pose -> scope.launch { stateHolder.selectPhotoPose(pose) } },
                                onOpenGhostCamera = onOpenGhostCamera,
                                onDeletePhoto = { entry -> scope.launch { stateHolder.deleteProgressPhoto(entry) } },
                                onSetLockMode = { mode -> scope.launch { stateHolder.setLockMode(mode) } },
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
