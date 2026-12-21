package com.fitstudy.shared.domain.training

import com.fitstudy.shared.ports.TimerKind

data class ActiveTimerState(
    val kind: TimerKind,
    val endEpochMillis: Long,
    val pausedRemainingSeconds: Int? = null,
    val label: String = ""
)

/**
 * Deterministic countdown math anchored to persisted epoch timestamps so process death
 * or crossing midnight never loses or drifts timer state.
 */
object TimerEngine {

    private const val MILLIS_PER_SECOND = 1_000L

    fun start(
        kind: TimerKind,
        durationSeconds: Int,
        nowEpochMillis: Long,
        label: String = ""
    ): ActiveTimerState {
        require(durationSeconds > 0) { "durationSeconds must be > 0, got $durationSeconds" }
        val endEpochMillis = nowEpochMillis + durationSeconds * MILLIS_PER_SECOND
        return ActiveTimerState(
            kind = kind,
            endEpochMillis = endEpochMillis,
            pausedRemainingSeconds = null,
            label = label
        )
    }

    fun remainingSeconds(state: ActiveTimerState, nowEpochMillis: Long): Int {
        state.pausedRemainingSeconds?.let { paused ->
            return maxOf(0, paused)
        }
        val diffMillis = state.endEpochMillis - nowEpochMillis
        if (diffMillis <= 0L) return 0
        val ceilingSeconds = (diffMillis + MILLIS_PER_SECOND - 1L) / MILLIS_PER_SECOND
        return ceilingSeconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    fun pause(state: ActiveTimerState, nowEpochMillis: Long): ActiveTimerState {
        if (state.pausedRemainingSeconds != null) return state
        return state.copy(pausedRemainingSeconds = remainingSeconds(state, nowEpochMillis))
    }

    fun resume(state: ActiveTimerState, nowEpochMillis: Long): ActiveTimerState {
        val pausedRemaining = state.pausedRemainingSeconds ?: return state
        val remaining = maxOf(0, pausedRemaining)
        return state.copy(
            endEpochMillis = nowEpochMillis + remaining * MILLIS_PER_SECOND,
            pausedRemainingSeconds = null
        )
    }
}
