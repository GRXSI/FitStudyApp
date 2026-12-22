package com.fitstudy.app.android

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.fitstudy.app.FitStudyApp
import com.fitstudy.app.di.fitStudyAppModule
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.shared.domain.body.PhotoPose
import com.fitstudy.shared.domain.security.AppLockMode
import com.fitstudy.shared.domain.security.AppTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class MainActivity : FragmentActivity() {

    private lateinit var stateHolder: FitStudyRootStateHolder
    private lateinit var activityHolder: ActiveActivityHolder

    private var pendingExportFilePath: String? = null
    private var pendingScanFilePath: String? = null
    private var pendingAiFoodFilePath: String? = null
    private var pendingAiBodyFilePath: String? = null
    private var pendingAiFoodHint: String? = null
    private var pendingRestorePassphrase: String? = null

    private var ghostCameraActive by mutableStateOf(false)
    private var ghostCameraPose by mutableStateOf(PhotoPose.FRONT)
    private var ghostOverlayBytes by mutableStateOf<ByteArray?>(null)
    private var liveScannerActive by mutableStateOf(false)
    private var poseCounterActive by mutableStateOf(false)
    private var isViewingBodyAnalysis by mutableStateOf(false)
    private var pendingCameraAction: PendingCameraAction = PendingCameraAction.NONE

    private enum class PendingCameraAction {
        NONE,
        LIVE_SCANNER,
        POSE_COUNTER,
        LEGACY_LABEL,
        AI_FOOD_PHOTO,
        AI_BODY_PHOTO
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            stateHolder.reportStatus("Benachrichtigungsberechtigung nicht erteilt.")
        }
    }

    private val createDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val stagedFile = pendingExportFilePath?.let(::File)
        pendingExportFilePath = null
        if (uri == null || stagedFile == null || !stagedFile.exists()) {
            stagedFile?.delete()
            return@registerForActivityResult
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val stream = contentResolver.openOutputStream(uri)
                    ?: error("Ziel-Datei konnte nicht geöffnet werden.")
                stream.use { output ->
                    stagedFile.inputStream().use { input ->
                        input.copyTo(output)
                    }
                }
                stateHolder.reportStatus("Export erfolgreich gespeichert.")
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                stateHolder.reportError(err.message ?: "Export fehlgeschlagen.")
            } finally {
                stagedFile.delete()
            }
        }
    }

    private val openBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val passphrase = pendingRestorePassphrase
        pendingRestorePassphrase = null
        if (uri == null || passphrase.isNullOrEmpty()) return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            val readResult = try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    readStreamBounded(stream, MAX_BACKUP_IMPORT_BYTES)
                } ?: BoundedReadResult.Error
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                BoundedReadResult.Error
            }
            when (readResult) {
                BoundedReadResult.TooLarge -> {
                    stateHolder.reportError("Backup-Datei ist zu groß (max. 64 MB).")
                }

                BoundedReadResult.Error -> {
                    stateHolder.reportError("Backup-Datei konnte nicht gelesen werden.")
                }

                is BoundedReadResult.Success -> {
                    if (readResult.bytes.isEmpty()) {
                        stateHolder.reportError("Backup-Datei konnte nicht gelesen werden.")
                        return@launch
                    }
                    stateHolder.restoreEncryptedBackup(passphrase, readResult.bytes)
                }
            }
        }
    }

    private val scanLabelLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val tempFile = pendingScanFilePath?.let(::File)
            ?: File(File(cacheDir, EXPORTS_DIR_NAME), SCAN_TEMP_FILE_NAME)
        pendingScanFilePath = null
        if (!success) {
            tempFile.delete()
            return@registerForActivityResult
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (!tempFile.exists() || !tempFile.isFile) {
                    stateHolder.reportError("Aufgenommenes Foto konnte nicht geladen werden.")
                    return@launch
                }
                val readResult = tempFile.inputStream().use { stream ->
                    readStreamBounded(stream, MAX_SCAN_IMAGE_BYTES)
                }
                when (readResult) {
                    BoundedReadResult.TooLarge -> {
                        stateHolder.reportError("Aufgenommenes Foto ist zu groß (max. 16 MB).")
                    }
                    BoundedReadResult.Error -> {
                        stateHolder.reportError("Aufgenommenes Foto konnte nicht gelesen werden.")
                    }
                    is BoundedReadResult.Success -> {
                        if (readResult.bytes.isEmpty()) {
                            stateHolder.reportError("Aufgenommenes Foto ist leer.")
                            return@launch
                        }
                        stateHolder.scanImageForNutrition(readResult.bytes)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                stateHolder.reportError(err.message ?: "Scan fehlgeschlagen.")
            } finally {
                tempFile.delete()
            }
        }
    }

    // AI Food Camera Launcher (downsampled <= 1024px JPEG, cache file deleted in finally)
    private val aiFoodCameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val tempFile = pendingAiFoodFilePath?.let(::File)
            ?: File(File(cacheDir, EXPORTS_DIR_NAME), AI_FOOD_TEMP_FILE_NAME)
        val hint = pendingAiFoodHint
        pendingAiFoodFilePath = null
        pendingAiFoodHint = null
        if (!success) {
            tempFile.delete()
            return@registerForActivityResult
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (!tempFile.exists() || !tempFile.isFile) {
                    stateHolder.reportError("Essensfoto konnte nicht geladen werden.")
                    return@launch
                }
                val compressed = tempFile.inputStream().use { stream ->
                    decodeAndCompressJpeg(stream)
                }
                if (compressed == null || compressed.isEmpty()) {
                    stateHolder.reportError("Essensfoto konnte nicht verarbeitet werden.")
                    return@launch
                }
                stateHolder.analyzeFoodPhoto(compressed, hint)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                stateHolder.reportError(err.message ?: "Essensfoto-Analyse fehlgeschlagen.")
            } finally {
                tempFile.delete()
            }
        }
    }

    // AI Food Gallery Picker Launcher
    private val aiFoodGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val hint = pendingAiFoodHint
        pendingAiFoodHint = null
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val compressed = contentResolver.openInputStream(uri)?.use { stream ->
                    decodeAndCompressJpeg(stream)
                }
                if (compressed == null || compressed.isEmpty()) {
                    stateHolder.reportError("Ausgewähltes Bild konnte nicht geladen werden.")
                    return@launch
                }
                stateHolder.analyzeFoodPhoto(compressed, hint)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                stateHolder.reportError(err.message ?: "Bild-Analyse fehlgeschlagen.")
            }
        }
    }

    // Opt-in AI Body Photo Camera Launcher (strictly isolated from private_vault/, cache deleted in finally)
    private val aiBodyCameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val tempFile = pendingAiBodyFilePath?.let(::File)
            ?: File(File(cacheDir, EXPORTS_DIR_NAME), AI_BODY_TEMP_FILE_NAME)
        pendingAiBodyFilePath = null
        if (!success) {
            tempFile.delete()
            return@registerForActivityResult
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                if (!tempFile.exists() || !tempFile.isFile) {
                    stateHolder.reportError("Bodyanalyse-Foto konnte nicht geladen werden.")
                    return@launch
                }
                val compressed = tempFile.inputStream().use { stream ->
                    decodeAndCompressJpeg(stream)
                }
                if (compressed == null || compressed.isEmpty()) {
                    stateHolder.reportError("Bodyanalyse-Foto konnte nicht verarbeitet werden.")
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    stateHolder.analyzeBodyPhoto(compressed, allowPromptUnlock = true)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                stateHolder.reportError(err.message ?: "Bodyanalyse fehlgeschlagen.")
            } finally {
                tempFile.delete()
            }
        }
    }

    // Opt-in AI Body Photo Gallery Picker Launcher (strictly isolated from private_vault/)
    private val aiBodyGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val compressed = contentResolver.openInputStream(uri)?.use { stream ->
                    decodeAndCompressJpeg(stream)
                }
                if (compressed == null || compressed.isEmpty()) {
                    stateHolder.reportError("Ausgewähltes Bild konnte nicht geladen werden.")
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    stateHolder.analyzeBodyPhoto(compressed, allowPromptUnlock = true)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                stateHolder.reportError(err.message ?: "Bodyanalyse fehlgeschlagen.")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pendingExportFilePath = savedInstanceState?.getString(KEY_PENDING_EXPORT_PATH)
        pendingScanFilePath = savedInstanceState?.getString(KEY_PENDING_SCAN_PATH)
        pendingAiFoodFilePath = savedInstanceState?.getString(KEY_PENDING_AI_FOOD_PATH)
        pendingAiBodyFilePath = savedInstanceState?.getString(KEY_PENDING_AI_BODY_PATH)
        pendingAiFoodHint = savedInstanceState?.getString(KEY_PENDING_AI_FOOD_HINT)

        if (savedInstanceState == null) {
            val exportsDir = File(cacheDir, EXPORTS_DIR_NAME)
            listOf(SCAN_TEMP_FILE_NAME, AI_FOOD_TEMP_FILE_NAME, AI_BODY_TEMP_FILE_NAME).forEach { name ->
                runCatching { File(exportsDir, name).delete() }
            }
        }

        val koin = GlobalContext.getOrNull() ?: startKoin {
            modules(
                fitStudyAppModule,
                androidPlatformModule(
                    appContext = applicationContext,
                    activityHolder = ActiveActivityHolder()
                )
            )
        }.koin

        activityHolder = koin.get()
        activityHolder.set(this)
        stateHolder = koin.get()
        handleOAuthCallbackIntent(intent)

        setContent {
            val uiState by stateHolder.state.collectAsState()
            val shouldSecureWindow = ghostCameraActive ||
                isViewingBodyAnalysis ||
                uiState.selectedTab == AppTab.PROFILE_BODY ||
                uiState.lockMode != AppLockMode.OFF
            LaunchedEffect(shouldSecureWindow) {
                if (shouldSecureWindow) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            var hadActiveWorkout by androidx.compose.runtime.remember { mutableStateOf(false) }
            LaunchedEffect(
                uiState.activeWorkout?.title,
                uiState.activeWorkout?.startedAtEpochMillis,
                uiState.activeWorkout?.accumulatedActiveSeconds,
                uiState.activeWorkout?.pausedAtEpochMillis
            ) {
                val active = uiState.activeWorkout
                if (active != null) {
                    hadActiveWorkout = true
                    val baseMillis = System.currentTimeMillis() - (uiState.activeWorkoutElapsedSeconds * 1_000L)
                    runCatching {
                        ContextCompat.startForegroundService(
                            applicationContext,
                            WorkoutPomodoroForegroundService.buildStartLiveWorkoutIntent(
                                context = applicationContext,
                                title = active.title,
                                chronometerBaseEpochMillis = baseMillis,
                                isPaused = active.isPaused
                            )
                        )
                    }
                } else if (hadActiveWorkout) {
                    hadActiveWorkout = false
                    runCatching {
                        applicationContext.startService(
                            WorkoutPomodoroForegroundService.buildStopLiveWorkoutIntent(applicationContext)
                        )
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                FitStudyApp(
                    stateHolder = stateHolder,
                    onOpenGhostCamera = { pose, previousBytes ->
                        ghostCameraPose = pose
                        ghostOverlayBytes = previousBytes
                        ghostCameraActive = true
                    },
                    onRequestScanLabel = {
                        ensureCameraAndRun(PendingCameraAction.LEGACY_LABEL)
                    },
                    onOpenLiveScanner = {
                        ensureCameraAndRun(PendingCameraAction.LIVE_SCANNER)
                    },
                    onOpenPoseCounter = {
                        ensureCameraAndRun(PendingCameraAction.POSE_COUNTER)
                    },
                    onCaptureFoodPhoto = { hint ->
                        pendingAiFoodHint = hint
                        ensureCameraAndRun(PendingCameraAction.AI_FOOD_PHOTO)
                    },
                    onPickFoodPhoto = { hint ->
                        pendingAiFoodHint = hint
                        aiFoodGalleryLauncher.launch("image/*")
                    },
                    onCaptureBodyPhoto = {
                        ensureCameraAndRun(PendingCameraAction.AI_BODY_PHOTO)
                    },
                    onPickBodyPhoto = {
                        aiBodyGalleryLauncher.launch("image/*")
                    },
                    onShareToChatGpt = { promptText ->
                        sharePromptToChatGpt(promptText)
                    },
                    onStartGoogleSignIn = {
                        launchGoogleOAuthFlow()
                    },
                    onBodyAnalysisVisibilityChanged = { visible ->
                        isViewingBodyAnalysis = visible
                    },
                    onWaterReminderChanged = { enabled ->
                        if (enabled) {
                            requestNotificationPermissionIfNeeded()
                            WaterReminderWorker.schedule(applicationContext, intervalHours = 2L)
                        } else {
                            WaterReminderWorker.cancel(applicationContext)
                        }
                    },
                    onTimerStarted = {
                        requestNotificationPermissionIfNeeded()
                    },
                    onExportEncryptedBackup = { passphrase ->
                        lifecycleScope.launch {
                            val bytes = withContext(Dispatchers.IO) {
                                stateHolder.exportEncryptedBackup(passphrase)
                            } ?: return@launch
                            launchStagedExport("fitstudy-backup.fsbk", bytes)
                        }
                    },
                    onRestoreEncryptedBackup = { passphrase ->
                        pendingRestorePassphrase = passphrase
                        openBackupLauncher.launch(arrayOf("*/*"))
                    },
                    onExportNutritionCsv = {
                        lifecycleScope.launch {
                            val csv = withContext(Dispatchers.IO) { stateHolder.exportNutritionCsv() }
                            launchStagedExport("fitstudy-ernaehrung.csv", csv.encodeToByteArray())
                        }
                    },
                    onExportWorkoutsCsv = {
                        lifecycleScope.launch {
                            val csv = withContext(Dispatchers.IO) { stateHolder.exportWorkoutsCsv() }
                            launchStagedExport("fitstudy-training.csv", csv.encodeToByteArray())
                        }
                    },
                    onExportAllJson = {
                        lifecycleScope.launch {
                            val json = withContext(Dispatchers.IO) { stateHolder.exportAllJson() }
                            launchStagedExport("fitstudy-export.json", json.encodeToByteArray())
                        }
                    }
                )

                if (ghostCameraActive && !uiState.showLockGate) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .safeDrawingPadding()
                    ) {
                        CameraXGhostCapture(
                            previousPhotoBytes = ghostOverlayBytes,
                            onCaptured = { bytes ->
                                ghostCameraActive = false
                                ghostOverlayBytes = null
                                lifecycleScope.launch {
                                    stateHolder.saveProgressPhoto(
                                        pose = ghostCameraPose,
                                        bytes = bytes
                                    )
                                }
                            },
                            onError = { err ->
                                stateHolder.reportError(err.message ?: "Kamera-Fehler.")
                            }
                        )
                        OutlinedButton(
                            onClick = {
                                ghostCameraActive = false
                                ghostOverlayBytes = null
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(16.dp)
                        ) {
                            Text("Schließen", color = Color.White)
                        }
                    }
                }

                if (liveScannerActive && !uiState.showLockGate) {
                    LiveFoodScannerOverlay(
                        onBarcodeDetected = { code ->
                            liveScannerActive = false
                            lifecycleScope.launch {
                                stateHolder.lookupBarcode(code)
                            }
                        },
                        onNutritionImageCaptured = { bytes ->
                            liveScannerActive = false
                            lifecycleScope.launch(Dispatchers.IO) {
                                stateHolder.scanImageForNutrition(bytes)
                            }
                        },
                        onClose = { liveScannerActive = false }
                    )
                }

                if (poseCounterActive && !uiState.showLockGate) {
                    PoseCameraCounterOverlay(
                        onApplyReps = { exercise, reps ->
                            poseCounterActive = false
                            lifecycleScope.launch {
                                stateHolder.applyPoseRepsToDraftSet(exercise, reps)
                            }
                        },
                        onClose = { poseCounterActive = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthCallbackIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_EXPORT_PATH, pendingExportFilePath)
        outState.putString(KEY_PENDING_SCAN_PATH, pendingScanFilePath)
        outState.putString(KEY_PENDING_AI_FOOD_PATH, pendingAiFoodFilePath)
        outState.putString(KEY_PENDING_AI_BODY_PATH, pendingAiBodyFilePath)
        outState.putString(KEY_PENDING_AI_FOOD_HINT, pendingAiFoodHint)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            ghostCameraActive = false
            ghostOverlayBytes = null
            liveScannerActive = false
            poseCounterActive = false
            if (::stateHolder.isInitialized) {
                lifecycleScope.launch(Dispatchers.Main.immediate) {
                    stateHolder.onAppBackgrounded()
                }
            }
        }
    }

    override fun onDestroy() {
        if (::activityHolder.isInitialized && activityHolder.get() === this) {
            activityHolder.set(null)
        }
        super.onDestroy()
    }

    private fun launchGoogleOAuthFlow() {
        val state = UUID.randomUUID().toString()
        getSharedPreferences(OAUTH_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_OAUTH_STATE, state)
            .apply()
        val url = stateHolder.buildGoogleSignInLaunchUrl(state)
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            stateHolder.reportError("Browser für Google-Anmeldung konnte nicht geöffnet werden.")
        }
    }

    private fun handleOAuthCallbackIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "fitstudy" || uri.host != "auth" || uri.path != "/callback") return
        val prefs = getSharedPreferences(OAUTH_PREFS_NAME, Context.MODE_PRIVATE)
        val expectedState = prefs.getString(KEY_PENDING_OAUTH_STATE, null)
        prefs.edit().remove(KEY_PENDING_OAUTH_STATE).apply()

        val returnedState = uri.getQueryParameter("state")
        val token = uri.getQueryParameter("token").orEmpty()
        val email = uri.getQueryParameter("email").orEmpty()
        val name = uri.getQueryParameter("name").orEmpty()
        val tier = uri.getQueryParameter("tier").orEmpty().ifBlank { "GOOGLE" }

        if (expectedState.isNullOrBlank() || returnedState != expectedState || token.isBlank() || email.isBlank()) {
            stateHolder.reportError("Google-Anmeldung konnte nicht verifiziert werden. Bitte erneut versuchen.")
            return
        }
        lifecycleScope.launch {
            stateHolder.handleGoogleAuthCallback(token = token, email = email, name = name, tier = tier)
        }
    }

    private fun sharePromptToChatGpt(promptText: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("FitStudy Coach Prompt", promptText))
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "FitStudy Fitness-Status für ChatGPT")
            putExtra(Intent.EXTRA_TEXT, promptText)
        }
        runCatching {
            startActivity(Intent.createChooser(sendIntent, "An ChatGPT oder App senden"))
        }
        stateHolder.reportStatus("Fitness-Prompt kopiert & zum Teilen bereit.")
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private val cameraForLabelLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingCameraAction
        pendingCameraAction = PendingCameraAction.NONE
        if (granted) {
            dispatchCameraAction(action)
        } else {
            stateHolder.reportError("Kamerazugriff wird für Scanner, KI-Fotoanalyse & Rep-Zähler benötigt.")
        }
    }

    private fun ensureCameraAndRun(action: PendingCameraAction) {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            dispatchCameraAction(action)
        } else {
            pendingCameraAction = action
            cameraForLabelLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun dispatchCameraAction(action: PendingCameraAction) {
        when (action) {
            PendingCameraAction.LIVE_SCANNER -> liveScannerActive = true
            PendingCameraAction.POSE_COUNTER -> poseCounterActive = true
            PendingCameraAction.LEGACY_LABEL -> launchFullResolutionLabelScan()
            PendingCameraAction.AI_FOOD_PHOTO -> launchAiFoodCamera()
            PendingCameraAction.AI_BODY_PHOTO -> launchAiBodyCamera()
            PendingCameraAction.NONE -> Unit
        }
    }

    private fun launchFullResolutionLabelScan() {
        val exportsDir = File(cacheDir, EXPORTS_DIR_NAME).apply { mkdirs() }
        val tempFile = File(exportsDir, SCAN_TEMP_FILE_NAME)
        if (tempFile.exists()) tempFile.delete()
        pendingScanFilePath = tempFile.absolutePath
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", tempFile)
        scanLabelLauncher.launch(uri)
    }

    private fun launchAiFoodCamera() {
        val exportsDir = File(cacheDir, EXPORTS_DIR_NAME).apply { mkdirs() }
        val tempFile = File(exportsDir, AI_FOOD_TEMP_FILE_NAME)
        if (tempFile.exists()) tempFile.delete()
        pendingAiFoodFilePath = tempFile.absolutePath
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", tempFile)
        aiFoodCameraLauncher.launch(uri)
    }

    private fun launchAiBodyCamera() {
        val exportsDir = File(cacheDir, EXPORTS_DIR_NAME).apply { mkdirs() }
        val tempFile = File(exportsDir, AI_BODY_TEMP_FILE_NAME)
        if (tempFile.exists()) tempFile.delete()
        pendingAiBodyFilePath = tempFile.absolutePath
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", tempFile)
        aiBodyCameraLauncher.launch(uri)
    }

    private suspend fun launchStagedExport(suggestedFileName: String, bytes: ByteArray) {
        val stagedFile = try {
            withContext(Dispatchers.IO) {
                val exportsDir = File(cacheDir, EXPORTS_DIR_NAME).apply { mkdirs() }
                val file = File(exportsDir, EXPORT_TEMP_FILE_NAME)
                file.writeBytes(bytes)
                file
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Exception) {
            stateHolder.reportError(err.message ?: "Export konnte nicht vorbereitet werden.")
            return
        }
        pendingExportFilePath = stagedFile.absolutePath
        createDocumentLauncher.launch(suggestedFileName)
    }

    private fun decodeAndCompressJpeg(
        input: InputStream,
        maxEdgePx: Int = 1024,
        jpegQuality: Int = 82
    ): ByteArray? {
        val read = readStreamBounded(input, MAX_SCAN_IMAGE_BYTES)
        val rawBytes = (read as? BoundedReadResult.Success)?.bytes ?: return null
        if (rawBytes.isEmpty()) return null

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while (max(srcW / sampleSize, srcH / sampleSize) > maxEdgePx * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null
        val rotationDegrees = runCatching {
            val exif = ExifInterface(ByteArrayInputStream(rawBytes))
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)

        var rotated: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            val oriented = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                    .also { rotated = it }
            } else {
                decoded
            }
            val longest = max(oriented.width, oriented.height)
            val target = if (longest > maxEdgePx) {
                val ratio = maxEdgePx.toFloat() / longest.toFloat()
                val nw = (oriented.width * ratio).roundToInt().coerceAtLeast(1)
                val nh = (oriented.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(oriented, nw, nh, true).also { scaled = it }
            } else {
                oriented
            }
            val out = ByteArrayOutputStream()
            target.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
            out.toByteArray()
        } finally {
            if (scaled != null && scaled !== rotated && scaled !== decoded) {
                scaled?.recycle()
            }
            if (rotated != null && rotated !== decoded) {
                rotated?.recycle()
            }
            decoded.recycle()
        }
    }

    private sealed interface BoundedReadResult {
        data class Success(val bytes: ByteArray) : BoundedReadResult
        data object TooLarge : BoundedReadResult
        data object Error : BoundedReadResult
    }

    private fun readStreamBounded(input: InputStream, maxBytes: Long): BoundedReadResult {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return BoundedReadResult.TooLarge
            out.write(buffer, 0, read)
        }
        return BoundedReadResult.Success(out.toByteArray())
    }

    private companion object {
        const val EXPORTS_DIR_NAME = "exports"
        const val SCAN_TEMP_FILE_NAME = "scan_temp.jpg"
        const val AI_FOOD_TEMP_FILE_NAME = "ai_food_temp.jpg"
        const val AI_BODY_TEMP_FILE_NAME = "ai_body_temp.jpg"
        const val EXPORT_TEMP_FILE_NAME = "pending_export.tmp"
        const val MAX_SCAN_IMAGE_BYTES = 16L * 1024L * 1024L
        const val MAX_BACKUP_IMPORT_BYTES = 64L * 1024L * 1024L
        const val KEY_PENDING_EXPORT_PATH = "pending_export_file_path"
        const val KEY_PENDING_SCAN_PATH = "pending_scan_file_path"
        const val KEY_PENDING_AI_FOOD_PATH = "pending_ai_food_file_path"
        const val KEY_PENDING_AI_BODY_PATH = "pending_ai_body_file_path"
        const val KEY_PENDING_AI_FOOD_HINT = "pending_ai_food_hint"
        const val OAUTH_PREFS_NAME = "fitstudy_oauth_temp"
        const val KEY_PENDING_OAUTH_STATE = "pending_oauth_state"
    }
}
