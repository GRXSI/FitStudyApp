package com.fitstudy.shared.domain.nutrition

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.WaterLogEntity
import kotlinx.datetime.LocalDate

class WaterTracker(
    private val db: FitStudyDatabase,
    private val clock: AppClock = SystemAppClock()
) {
    suspend fun addWater(date: LocalDate, amountMl: Int) {
        require(amountMl > 0) { "amountMl must be positive, got $amountMl" }
        db.waterDao().insert(
            WaterLogEntity(
                dateIso = date.toString(),
                amountMl = amountMl,
                loggedAtEpochMillis = clock.nowEpochMillis()
            )
        )
    }

    suspend fun dailyWaterMl(date: LocalDate): Int =
        db.waterDao().totalForDate(date.toString())
}
