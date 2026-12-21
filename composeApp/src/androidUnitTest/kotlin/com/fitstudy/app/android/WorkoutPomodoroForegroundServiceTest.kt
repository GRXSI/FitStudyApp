package com.fitstudy.app.android

import com.fitstudy.shared.ports.TimerKind
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
