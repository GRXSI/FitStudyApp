package com.fitstudy.app.android

import com.fitstudy.shared.ports.TimerKind
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkoutPomodoroForegroundServiceTest {

    @Test
    fun foregroundTimerHelpers_formatCountdownAndResolveKindsSafely() {
        assertEquals("fitstudy_timers", WorkoutPomodoroForegroundService.CHANNEL_ID)
        assertEquals("01:30", WorkoutPomodoroForegroundService.formatCountdown(90))
        assertEquals("00:05", WorkoutPomodoroForegroundService.formatCountdown(5))
        assertEquals("00:00", WorkoutPomodoroForegroundService.formatCountdown(-10))
        assertEquals("25:00", WorkoutPomodoroForegroundService.formatCountdown(25 * 60))

        assertEquals(
            TimerKind.STUDY_POMODORO_FOCUS,
            WorkoutPomodoroForegroundService.parseTimerKind("STUDY_POMODORO_FOCUS")
        )
        assertEquals(
            TimerKind.WORKOUT_REST,
            WorkoutPomodoroForegroundService.parseTimerKind("UNKNOWN_OR_NULL")
        )
        assertEquals(
            TimerKind.WORKOUT_REST,
            WorkoutPomodoroForegroundService.parseTimerKind(null)
        )

        assertEquals("Satzpause", WorkoutPomodoroForegroundService.defaultLabelFor(TimerKind.WORKOUT_REST))
        assertEquals("Fokusphase", WorkoutPomodoroForegroundService.defaultLabelFor(TimerKind.STUDY_POMODORO_FOCUS))
        assertEquals("Pomodoro-Fokus", WorkoutPomodoroForegroundService.titlePrefixFor(TimerKind.STUDY_POMODORO_FOCUS))
        assertEquals(5003, WorkoutPomodoroForegroundService.WORKOUT_LIVE_NOTIFICATION_ID)
        assertEquals("com.fitstudy.app.action.WORKOUT_LIVE_START", WorkoutPomodoroForegroundService.ACTION_START_WORKOUT_LIVE)
        assertEquals("com.fitstudy.app.action.WORKOUT_LIVE_STOP", WorkoutPomodoroForegroundService.ACTION_STOP_WORKOUT_LIVE)
    }

    @Test
    fun cancelTimer_dispatchesActionCancelWithoutStoppingServiceAndLiveWorkoutCallsStartForeground() = runTest {
        val app = RuntimeEnvironment.getApplication()
        val adapter = AndroidTimerServiceAdapter(app)

        // cancelTimer must dispatch ACTION_CANCEL via startService (NOT stopService) so an active live workout stays alive
        adapter.cancelTimer(TimerKind.WORKOUT_REST)
        val startedIntent = shadowOf(app).nextStartedService
        assertNotNull(startedIntent)
        assertEquals(WorkoutPomodoroForegroundService.ACTION_CANCEL, startedIntent.action)
        assertNull(shadowOf(app).nextStoppedService)

        // Starting ACTION_START_WORKOUT_LIVE while a countdown is active must still satisfy startForeground()
        val controller = Robolectric.buildService(WorkoutPomodoroForegroundService::class.java).create()
        val service = controller.get()
        val countdownIntent = WorkoutPomodoroForegroundService.buildStartIntent(
            context = app,
            kind = TimerKind.WORKOUT_REST,
            label = "Satzpause",
            durationSeconds = 90,
            targetEndEpochMillis = System.currentTimeMillis() + 90_000L
        )
        service.onStartCommand(countdownIntent, 0, 1)

        val liveIntent = WorkoutPomodoroForegroundService.buildStartLiveWorkoutIntent(
            context = app,
            title = "Push Day",
            chronometerBaseEpochMillis = System.currentTimeMillis(),
            isPaused = false
        )
        service.onStartCommand(liveIntent, 0, 2)
        assertNotNull(shadowOf(service).lastForegroundNotification)

        // Cancelling the countdown keeps the live workout service alive instead of calling stopSelf()
        service.onStartCommand(WorkoutPomodoroForegroundService.buildCancelIntent(app, TimerKind.WORKOUT_REST), 0, 3)
        assertEquals(WorkoutPomodoroForegroundService.WORKOUT_LIVE_NOTIFICATION_ID, shadowOf(service).lastForegroundNotificationId)

        controller.destroy()
    }
}
