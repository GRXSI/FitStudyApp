package com.fitstudy.app.android

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.fitstudy.app.FitStudyApp
import com.fitstudy.app.di.fitStudyAppModule
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.shared.domain.body.PhotoPose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import java.io.ByteArrayOutputStream

class MainActivity : FragmentActivity() {

    private lateinit var stateHolder: FitStudyRootStateHolder
    private lateinit var activityHolder: ActiveActivityHolder

    private var pendingExportBytes: ByteArray? = null
    private var pendingRestorePassphrase: String? = null

    private var ghostCameraActive by mutableStateOf(false)
    private var ghostCameraPose by mutableStateOf(PhotoPose.FRONT)
    private var ghostOverlayBytes by mutableStateOf<ByteArray?>(null)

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
        val bytes = pendingExportBytes
        pendingExportBytes = null
        if (uri == null || bytes == null) return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val stream = contentResolver.openOutputStream(uri)
                    ?: error("Ziel-Datei konnte nicht geöffnet werden.")
                stream.use { it.write(bytes) }
                stateHolder.reportStatus("Export erfolgreich gespeichert.")
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                stateHolder.reportError(err.message ?: "Export fehlgeschlagen.")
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
            val bytes = try {
                contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
            if (bytes == null || bytes.isEmpty()) {
                stateHolder.reportError("Backup-Datei konnte nicht gelesen werden.")
                return@launch
            }
            stateHolder.restoreEncryptedBackup(passphrase, bytes)
        }
    }

    private val scanLabelLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap == null) return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            val jpegBytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                out.toByteArray()
            }
            stateHolder.scanImageForNutrition(jpegBytes)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

        requestNotificationPermissionIfNeeded()

        setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                FitStudyApp(
                    stateHolder = stateHolder,
                    onOpenGhostCamera = { pose, previousBytes ->
                        ghostCameraPose = pose
                        ghostOverlayBytes = previousBytes
                        ghostCameraActive = true
                    },
                    onRequestScanLabel = {
                        ensureCameraAndLaunchLabelScan()
                    },
                    onWaterReminderChanged = { enabled ->
                        if (enabled) {
                            requestNotificationPermissionIfNeeded()
                            WaterReminderWorker.schedule(applicationContext, intervalHours = 2L)
                        } else {
                            WaterReminderWorker.cancel(applicationContext)
                        }
                    },
                    onExportEncryptedBackup = { passphrase ->
                        lifecycleScope.launch {
                            val bytes = withContext(Dispatchers.IO) {
                                stateHolder.exportEncryptedBackup(passphrase)
                            } ?: return@launch
                            pendingExportBytes = bytes
                            createDocumentLauncher.launch("fitstudy-backup.fsbk")
                        }
                    },
                    onRestoreEncryptedBackup = { passphrase ->
                        pendingRestorePassphrase = passphrase
                        openBackupLauncher.launch(arrayOf("*/*"))
                    },
                    onExportNutritionCsv = {
                        lifecycleScope.launch {
                            val csv = withContext(Dispatchers.IO) { stateHolder.exportNutritionCsv() }
                            pendingExportBytes = csv.encodeToByteArray()
                            createDocumentLauncher.launch("fitstudy-ernaehrung.csv")
                        }
                    },
                    onExportWorkoutsCsv = {
                        lifecycleScope.launch {
                            val csv = withContext(Dispatchers.IO) { stateHolder.exportWorkoutsCsv() }
                            pendingExportBytes = csv.encodeToByteArray()
                            createDocumentLauncher.launch("fitstudy-training.csv")
                        }
                    },
                    onExportAllJson = {
                        lifecycleScope.launch {
                            val json = withContext(Dispatchers.IO) { stateHolder.exportAllJson() }
                            pendingExportBytes = json.encodeToByteArray()
                            createDocumentLauncher.launch("fitstudy-export.json")
                        }
                    }
                )

                if (ghostCameraActive) {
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
                            onClick = { ghostCameraActive = false },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(16.dp)
                        ) {
                            Text("Schließen", color = Color.White)
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            stateHolder.onAppBackgrounded()
        }
    }

    override fun onDestroy() {
        if (::activityHolder.isInitialized && activityHolder.get() === this) {
            activityHolder.set(null)
        }
        super.onDestroy()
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
        if (granted) {
            scanLabelLauncher.launch(null)
        } else {
            stateHolder.reportError("Kamerazugriff wird zum Scannen benötigt.")
        }
    }

    private fun ensureCameraAndLaunchLabelScan() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            scanLabelLauncher.launch(null)
        } else {
            cameraForLabelLauncher.launch(Manifest.permission.CAMERA)
        }
    }
}
