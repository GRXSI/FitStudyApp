package com.fitstudy.app.android

import android.content.Context
import androidx.fragment.app.FragmentActivity
import androidx.room.Room
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.ports.AiVisionPort
import com.fitstudy.shared.ports.BackupCryptoPort
import com.fitstudy.shared.ports.BiometricPort
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.TimerServicePort
import org.koin.dsl.module
import java.lang.ref.WeakReference

/**
 * Holds a weak reference to the active FragmentActivity so singleton BiometricPrompt
 * adapters remain safe across Activity recreation.
 */
class ActiveActivityHolder {
    private var activityRef: WeakReference<FragmentActivity>? = null

    fun set(activity: FragmentActivity?) {
        activityRef = activity?.let(::WeakReference)
    }

    fun get(): FragmentActivity? = activityRef?.get()
}

fun androidPlatformModule(
    appContext: Context,
    activityHolder: ActiveActivityHolder
) = module {
    single { activityHolder }
    single<FitStudyDatabase> {
        val dbFile = appContext.getDatabasePath("fitstudy.db")
        buildFitStudyDatabase(
            Room.databaseBuilder<FitStudyDatabase>(
                context = appContext,
                name = dbFile.absolutePath
            )
        )
    }
    single<BiometricPort> {
        AndroidBiometricAdapter(activityProvider = { activityHolder.get() })
    }
    single<FileStoragePort> {
        AndroidPrivateFileStorage(appContext)
    }
    single<AiVisionPort> {
        MlKitVisionAdapter(appContext)
    }
    single<TimerServicePort> {
        AndroidTimerServiceAdapter(appContext)
    }
    single<BackupCryptoPort> {
        AndroidAesZipBackupCrypto()
    }
}
