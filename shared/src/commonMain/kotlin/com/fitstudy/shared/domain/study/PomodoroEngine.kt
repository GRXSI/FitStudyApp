package com.fitstudy.shared.domain.study

import com.fitstudy.shared.domain.training.ActiveTimerState
import com.fitstudy.shared.domain.training.TimerEngine
import com.fitstudy.shared.ports.TimerKind

data class PomodoroConfig(
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val cyclesBeforeLongBreak: Int = 4
) {
    init {
        require(focusMinutes > 0) { "focusMinutes must be > 0, got $focusMinutes" }
        require(shortBreakMinutes > 0) { "shortBreakMinutes must be > 0, got $shortBreakMinutes" }
        require(longBreakMinutes > 0) { "longBreakMinutes must be > 0, got $longBreakMinutes" }
        require(cyclesBeforeLongBreak > 0) {
            "cyclesBeforeLongBreak must be > 0, got $cyclesBeforeLongBreak"
        }
    }
}

object PomodoroEngine {

    private const val SECONDS_PER_MINUTE = 60

    fun nextPhase(
        currentKind: TimerKind,
        completedFocusCycles: Int,
        config: PomodoroConfig = PomodoroConfig()
    ): Pair<TimerKind, Int> {
        require(completedFocusCycles >= 0) {
            "completedFocusCycles must be >= 0, got $completedFocusCycles"
        }
        return when (currentKind) {
            TimerKind.STUDY_POMODORO_FOCUS -> {
                val breakMinutes =
                    if (completedFocusCycles > 0 && completedFocusCycles % config.cyclesBeforeLongBreak == 0) {
                        config.longBreakMinutes
                    } else {
                        config.shortBreakMinutes
                    }
                TimerKind.STUDY_POMODORO_BREAK to breakMinutes
            }

            TimerKind.STUDY_POMODORO_BREAK -> {
                TimerKind.STUDY_POMODORO_FOCUS to config.focusMinutes
            }

            else -> throw IllegalArgumentException("Unsupported Pomodoro timer kind: $currentKind")
        }
    }

    fun startFocusTimer(
        config: PomodoroConfig = PomodoroConfig(),
        nowEpochMillis: Long,
        label: String = "Lern-Fokus"
    ): ActiveTimerState = TimerEngine.start(
        kind = TimerKind.STUDY_POMODORO_FOCUS,
        durationSeconds = config.focusMinutes * SECONDS_PER_MINUTE,
        nowEpochMillis = nowEpochMillis,
        label = label
    )
}
