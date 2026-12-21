package com.fitstudy.shared.core

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

interface AppClock {
    fun nowEpochMillis(): Long
    fun today(): LocalDate
}

class SystemAppClock(
    private val timeZone: TimeZone = TimeZone.currentSystemDefault()
) : AppClock {
    override fun nowEpochMillis(): Long = Clock.System.now().toEpochMilliseconds()

    override fun today(): LocalDate =
        Instant.fromEpochMilliseconds(nowEpochMillis()).toLocalDateTime(timeZone).date
}
