package com.fitstudy.app.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.fitstudy.shared.domain.training.ActiveTimerState
import com.fitstudy.shared.domain.training.TimerEngine
import com.fitstudy.shared.ports.TimerKind
import com.fitstudy.shared.ports.TimerServicePort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AndroidTimerServiceAdapter(
    private val context: Context
) : TimerServicePort {

    override suspend fun startTimer(
        kind: TimerKind,
        label: String,
        durationSeconds: Int,
        targetEndEpochMillis: Long
    ) {
        val intent = WorkoutPomodoroForegroundService.buildStartIntent(
            context = context,
            kind = kind,
            label = label,
            durationSeconds = durationSeconds,
            targetEndEpochMillis = targetEndEpochMillis
        )
        ContextCompat.startForegroundService(context, intent)
    }

    override suspend fun pauseTimer(kind: TimerKind) {
        val intent = WorkoutPomodoroForegroundService.buildPauseIntent(context, kind)
        try {
            context.startService(intent)
        } catch (_: IllegalStateException) {
            // Service may not be running or background start is restricted; persisted DB state remains authoritative.
        }
    }

    override suspend fun cancelTimer(kind: TimerKind) {
        val intent = WorkoutPomodoroForegroundService.buildCancelIntent(context, kind)
        try {
            context.startService(intent)
        } catch (_: IllegalStateException) {
            // Service may not be running or background start is restricted.
        }
        NotificationManagerCompat.from(context).cancel(WorkoutPomodoroForegroundService.NOTIFICATION_ID)
    }
}

class WorkoutPomodoroForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var countdownJob: Job? = null
    private var activeCountdownState: ActiveTimerState? = null
    private var activeWorkoutLiveTitle: String? = null
    private var activeWorkoutChronometerBaseMillis: Long = 0L
    private var activeWorkoutPaused: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel(this)

        when (intent?.action) {
            ACTION_START_WORKOUT_LIVE -> {
                val title = intent.getStringExtra(EXTRA_WORKOUT_TITLE)
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
                    ?: "Live-Training"
                val baseMillis = intent.getLongExtra(
                    EXTRA_WORKOUT_BASE_EPOCH_MILLIS,
                    System.currentTimeMillis()
                )
                val paused = intent.getBooleanExtra(EXTRA_WORKOUT_PAUSED, false)
                activeWorkoutLiveTitle = title
                activeWorkoutChronometerBaseMillis = baseMillis
                activeWorkoutPaused = paused
                val notification = buildLiveWorkoutNotification(
                    context = this,
                    title = title,
                    chronometerBaseEpochMillis = baseMillis,
                    isPaused = paused
                )
                val runningCountdown = activeCountdownState
                if (countdownJob == null || runningCountdown == null) {
                    startForegroundWithNotification(notification, WORKOUT_LIVE_NOTIFICATION_ID)
                } else {
                    // Always satisfy startForegroundService() contract on API 26-30+ even when countdown is already active.
                    val remaining = TimerEngine.remainingSeconds(runningCountdown, System.currentTimeMillis())
                    startForegroundWithNotification(
                        buildOngoingNotification(
                            context = this,
                            kind = runningCountdown.kind,
                            label = runningCountdown.label,
                            remainingSeconds = remaining
                        ),
                        NOTIFICATION_ID
                    )
                    updateNotification(WORKOUT_LIVE_NOTIFICATION_ID, notification)
                }
                return START_REDELIVER_INTENT
            }

            ACTION_STOP_WORKOUT_LIVE -> {
                activeWorkoutLiveTitle = null
                NotificationManagerCompat.from(this).cancel(WORKOUT_LIVE_NOTIFICATION_ID)
                if (countdownJob == null) {
                    stopForegroundCompat()
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_PAUSE -> {
                countdownJob?.cancel()
                countdownJob = null
                activeCountdownState = null
                val workoutTitle = activeWorkoutLiveTitle
                if (workoutTitle != null) {
                    NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
                    startForegroundWithNotification(
                        buildLiveWorkoutNotification(
                            context = this,
                            title = workoutTitle,
                            chronometerBaseEpochMillis = activeWorkoutChronometerBaseMillis,
                            isPaused = activeWorkoutPaused
                        ),
                        WORKOUT_LIVE_NOTIFICATION_ID
                    )
                } else {
                    stopForegroundCompat()
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_CANCEL -> {
                countdownJob?.cancel()
                countdownJob = null
                activeCountdownState = null
                NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
                val workoutTitle = activeWorkoutLiveTitle
                if (workoutTitle != null) {
                    startForegroundWithNotification(
                        buildLiveWorkoutNotification(
                            context = this,
                            title = workoutTitle,
                            chronometerBaseEpochMillis = activeWorkoutChronometerBaseMillis,
                            isPaused = activeWorkoutPaused
                        ),
                        WORKOUT_LIVE_NOTIFICATION_ID
                    )
                } else {
                    stopForegroundCompat()
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_START, null -> {
                val kind = parseTimerKind(intent?.getStringExtra(EXTRA_KIND))
                val label = intent?.getStringExtra(EXTRA_LABEL)
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
                    ?: defaultLabelFor(kind)
                val durationSeconds = intent?.getIntExtra(EXTRA_DURATION_SECONDS, DEFAULT_DURATION_SECONDS)
                    ?.takeIf { it > 0 }
                    ?: DEFAULT_DURATION_SECONDS
                val targetEndEpochMillis = intent?.getLongExtra(
                    EXTRA_TARGET_END_EPOCH_MILLIS,
                    System.currentTimeMillis() + durationSeconds * 1_000L
                ) ?: (System.currentTimeMillis() + durationSeconds * 1_000L)

                val timerState = ActiveTimerState(
                    kind = kind,
                    endEpochMillis = targetEndEpochMillis,
                    pausedRemainingSeconds = null,
                    label = label
                )
                activeCountdownState = timerState

                val initialRemaining = TimerEngine.remainingSeconds(timerState, System.currentTimeMillis())
                startForegroundWithNotification(
                    buildOngoingNotification(
                        context = this,
                        kind = kind,
                        label = label,
                        remainingSeconds = initialRemaining
                    )
                )

                countdownJob?.cancel()
                countdownJob = serviceScope.launch {
                    runCountdownLoop(timerState)
                }
                return START_REDELIVER_INTENT
            }

            else -> return START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        countdownJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun runCountdownLoop(state: ActiveTimerState) {
        while (serviceScope.isActive) {
            val remaining = TimerEngine.remainingSeconds(state, System.currentTimeMillis())
            if (remaining <= 0) {
                notifyCompletion(state.kind, state.label)
                triggerCompletionVibration()
                countdownJob = null
                activeCountdownState = null
                val workoutTitle = activeWorkoutLiveTitle
                if (workoutTitle != null) {
                    NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
                    startForegroundWithNotification(
                        buildLiveWorkoutNotification(
                            context = this,
                            title = workoutTitle,
                            chronometerBaseEpochMillis = activeWorkoutChronometerBaseMillis,
                            isPaused = activeWorkoutPaused
                        ),
                        WORKOUT_LIVE_NOTIFICATION_ID
                    )
                } else {
                    stopForegroundCompat()
                    stopSelf()
                }
                return
            }

            updateNotification(
                NOTIFICATION_ID,
                buildOngoingNotification(
                    context = this,
                    kind = state.kind,
                    label = state.label,
                    remainingSeconds = remaining
                )
            )
            delay(TICK_INTERVAL_MILLIS)
        }
    }

    private fun startForegroundWithNotification(
        notification: Notification,
        notificationId: Int = NOTIFICATION_ID
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(notificationId, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun notifyCompletion(kind: TimerKind, label: String) {
        if (!canPostNotifications(this)) return
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("${titlePrefixFor(kind)} abgeschlossen")
            .setContentText("$label ist abgelaufen.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .build()

        try {
            NotificationManagerCompat.from(this).notify(COMPLETION_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission may be revoked concurrently on Android 13+.
        }
    }

    private fun updateNotification(notificationId: Int, notification: Notification) {
        if (!canPostNotifications(this)) return
        try {
            NotificationManagerCompat.from(this).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission may be revoked concurrently on Android 13+.
        }
    }

    private fun triggerCompletionVibration() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(
                        VIBRATION_PATTERN_MILLIS,
                        VIBRATION_NO_REPEAT
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(VIBRATION_PATTERN_MILLIS, VIBRATION_NO_REPEAT)
            }
        } catch (_: SecurityException) {
            // Ignore if VIBRATE is unavailable or restricted by OEM policy.
        }
    }

    companion object {
        const val CHANNEL_ID = "fitstudy_timers"
        const val NOTIFICATION_ID = 5001
        const val COMPLETION_NOTIFICATION_ID = 5002
        const val WORKOUT_LIVE_NOTIFICATION_ID = 5003

        const val ACTION_START = "com.fitstudy.app.action.TIMER_START"
        const val ACTION_PAUSE = "com.fitstudy.app.action.TIMER_PAUSE"
        const val ACTION_CANCEL = "com.fitstudy.app.action.TIMER_CANCEL"
        const val ACTION_START_WORKOUT_LIVE = "com.fitstudy.app.action.WORKOUT_LIVE_START"
        const val ACTION_STOP_WORKOUT_LIVE = "com.fitstudy.app.action.WORKOUT_LIVE_STOP"

        const val EXTRA_KIND = "extra_timer_kind"
        const val EXTRA_LABEL = "extra_timer_label"
        const val EXTRA_DURATION_SECONDS = "extra_timer_duration_seconds"
        const val EXTRA_TARGET_END_EPOCH_MILLIS = "extra_timer_target_end_epoch_millis"
        const val EXTRA_WORKOUT_TITLE = "extra_workout_title"
        const val EXTRA_WORKOUT_BASE_EPOCH_MILLIS = "extra_workout_base_epoch_millis"
        const val EXTRA_WORKOUT_PAUSED = "extra_workout_paused"

        private const val CHANNEL_NAME = "Trainings- & Lern-Timer"
        private const val CHANNEL_DESCRIPTION = "Live-Countdown für Satzpausen, Warm-up und Pomodoro-Fokus"
        private const val DEFAULT_DURATION_SECONDS = 60
        private const val TICK_INTERVAL_MILLIS = 1_000L
        private const val VIBRATION_NO_REPEAT = -1
        private val VIBRATION_PATTERN_MILLIS = longArrayOf(0L, 250L, 120L, 250L)

        fun buildStartIntent(
            context: Context,
            kind: TimerKind,
            label: String,
            durationSeconds: Int,
            targetEndEpochMillis: Long
        ): Intent = Intent(context, WorkoutPomodoroForegroundService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_KIND, kind.name)
            putExtra(EXTRA_LABEL, label)
            putExtra(EXTRA_DURATION_SECONDS, durationSeconds)
            putExtra(EXTRA_TARGET_END_EPOCH_MILLIS, targetEndEpochMillis)
        }

        fun buildPauseIntent(context: Context, kind: TimerKind): Intent =
            Intent(context, WorkoutPomodoroForegroundService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_KIND, kind.name)
            }

        fun buildCancelIntent(context: Context, kind: TimerKind): Intent =
            Intent(context, WorkoutPomodoroForegroundService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_KIND, kind.name)
            }

        fun buildStartLiveWorkoutIntent(
            context: Context,
            title: String,
            chronometerBaseEpochMillis: Long,
            isPaused: Boolean
        ): Intent = Intent(context, WorkoutPomodoroForegroundService::class.java).apply {
            action = ACTION_START_WORKOUT_LIVE
            putExtra(EXTRA_WORKOUT_TITLE, title)
            putExtra(EXTRA_WORKOUT_BASE_EPOCH_MILLIS, chronometerBaseEpochMillis)
            putExtra(EXTRA_WORKOUT_PAUSED, isPaused)
        }

        fun buildStopLiveWorkoutIntent(context: Context): Intent =
            Intent(context, WorkoutPomodoroForegroundService::class.java).apply {
                action = ACTION_STOP_WORKOUT_LIVE
            }

        internal fun buildLiveWorkoutNotification(
            context: Context,
            title: String,
            chronometerBaseEpochMillis: Long,
            isPaused: Boolean
        ): Notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(if (isPaused) "$title (Pausiert)" else "Live-Training: $title")
            .setContentText(if (isPaused) "Tippe in FitStudy zum Fortsetzen." else "Aktive Trainingssession läuft")
            .setWhen(chronometerBaseEpochMillis)
            .setUsesChronometer(!isPaused)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        internal fun parseTimerKind(raw: String?): TimerKind =
            raw?.let { name -> TimerKind.entries.firstOrNull { it.name == name } }
                ?: TimerKind.WORKOUT_REST

        internal fun defaultLabelFor(kind: TimerKind): String = when (kind) {
            TimerKind.WORKOUT_WARMUP -> "Warm-up"
            TimerKind.WORKOUT_REST -> "Satzpause"
            TimerKind.STUDY_POMODORO_FOCUS -> "Fokusphase"
            TimerKind.STUDY_POMODORO_BREAK -> "Lernpause"
        }

        internal fun titlePrefixFor(kind: TimerKind): String = when (kind) {
            TimerKind.WORKOUT_WARMUP -> "Warm-up-Timer"
            TimerKind.WORKOUT_REST -> "Satzpausen-Timer"
            TimerKind.STUDY_POMODORO_FOCUS -> "Pomodoro-Fokus"
            TimerKind.STUDY_POMODORO_BREAK -> "Pomodoro-Pause"
        }

        internal fun formatCountdown(seconds: Int): String {
            val safe = maxOf(0, seconds)
            val minutes = safe / 60
            val secs = safe % 60
            val minText = minutes.toString().padStart(2, '0')
            val secText = secs.toString().padStart(2, '0')
            return "$minText:$secText"
        }

        internal fun buildOngoingNotification(
            context: Context,
            kind: TimerKind,
            label: String,
            remainingSeconds: Int
        ): Notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("${titlePrefixFor(kind)} · ${formatCountdown(remainingSeconds)}")
            .setContentText(label)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        internal fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = CHANNEL_DESCRIPTION
                }
                manager.createNotificationChannel(channel)
            }
        }

        private fun canPostNotifications(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
            }
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }
}
