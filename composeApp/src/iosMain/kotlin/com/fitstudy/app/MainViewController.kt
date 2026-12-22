package com.fitstudy.app

import androidx.compose.ui.window.ComposeUIViewController
import com.fitstudy.app.di.fitStudyAppModule
import com.fitstudy.app.ios.IosAiConfigStoreStub
import com.fitstudy.app.ios.IosAiVisionPortStub
import com.fitstudy.app.ios.IosBackupCryptoPortStub
import com.fitstudy.app.ios.IosBiometricPortStub
import com.fitstudy.app.ios.IosFileStoragePortStub
import com.fitstudy.app.ios.IosTimerServicePortStub
import com.fitstudy.app.ui.FitStudyRootStateHolder
import com.fitstudy.app.ui.InMemoryWaterReminderStateStore
import com.fitstudy.app.ui.WaterReminderStateStore
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.buildFitStudyDatabase
import androidx.room.Room
import org.koin.core.context.startKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIViewController
import kotlinx.cinterop.ExperimentalForeignApi

@OptIn(ExperimentalForeignApi::class)
private fun ensureIosKoinStarted(): FitStudyRootStateHolder {
    val existing = KoinPlatformTools.defaultContext().getOrNull()
    val koin = existing ?: startKoin {
        modules(
            fitStudyAppModule,
            module {
                single<FitStudyDatabase> {
                    val docDir = NSFileManager.defaultManager.URLForDirectory(
                        directory = NSDocumentDirectory,
                        inDomain = NSUserDomainMask,
                        appropriateForURL = null,
                        create = false,
                        error = null
                    )?.path ?: ""
                    buildFitStudyDatabase(
                        Room.databaseBuilder<FitStudyDatabase>(name = "$docDir/fitstudy.db")
                    )
                }
                single<com.fitstudy.shared.ports.BiometricPort> { IosBiometricPortStub() }
                single<com.fitstudy.shared.ports.FileStoragePort> { IosFileStoragePortStub() }
                single<com.fitstudy.shared.ports.AiVisionPort> { IosAiVisionPortStub() }
                single<com.fitstudy.shared.ports.TimerServicePort> { IosTimerServicePortStub() }
                single<com.fitstudy.shared.ports.BackupCryptoPort> { IosBackupCryptoPortStub() }
                single<com.fitstudy.shared.ports.AiConfigStore> { IosAiConfigStoreStub() }
                single<WaterReminderStateStore> { InMemoryWaterReminderStateStore() }
            }
        )
    }.koin
    return koin.get()
}

fun MainViewController(): UIViewController = ComposeUIViewController {
    FitStudyApp(stateHolder = ensureIosKoinStarted())
}
