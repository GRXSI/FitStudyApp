package com.fitstudy.shared.domain.body

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.BodyMeasurementEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.SleepEntryEntity
import kotlinx.datetime.LocalDate

class BodyAndSleepRepository(
    private val db: FitStudyDatabase,
    private val clock: AppClock = SystemAppClock()
) {
    suspend fun logMeasurement(
        date: LocalDate = clock.today(),
        weightKg: Double? = null,
        bodyFatPercent: Double? = null,
        waistCm: Double? = null,
        chestCm: Double? = null,
        armCm: Double? = null,
        thighCm: Double? = null,
        notes: String = ""
    ): Long {
        require(
            listOfNotNull(weightKg, bodyFatPercent, waistCm, chestCm, armCm, thighCm).isNotEmpty()
        ) {
            "Mindestens ein Körpermaß muss angegeben werden."
        }
        weightKg?.let { requirePositiveFinite(it, "weightKg") }
        bodyFatPercent?.let {
            require(it.isFinite() && it in 2.0..65.0) {
                "bodyFatPercent must be finite and in 2.0..65.0, got $it"
            }
        }
        waistCm?.let { requirePositiveFinite(it, "waistCm") }
        chestCm?.let { requirePositiveFinite(it, "chestCm") }
        armCm?.let { requirePositiveFinite(it, "armCm") }
        thighCm?.let { requirePositiveFinite(it, "thighCm") }

        return db.bodyMeasurementDao().insert(
            BodyMeasurementEntity(
                dateIso = date.toString(),
                weightKg = weightKg,
                bodyFatPercent = bodyFatPercent,
                waistCm = waistCm,
                chestCm = chestCm,
                armCm = armCm,
                thighCm = thighCm,
                notes = notes.trim()
            )
        )
    }

    suspend fun listMeasurements(): List<BodyMeasurementEntity> =
        db.bodyMeasurementDao().getAll()

    suspend fun logSleep(date: LocalDate, durationMinutes: Int): Long {
        require(durationMinutes in 0..MAX_MINUTES_PER_DAY) {
            "durationMinutes must be in 0..$MAX_MINUTES_PER_DAY, got $durationMinutes"
        }
        return db.sleepDao().insert(
            SleepEntryEntity(
                dateIso = date.toString(),
                durationMinutes = durationMinutes,
                source = MANUAL_SLEEP_SOURCE
            )
        )
    }

    suspend fun recentSleep(limit: Int = DEFAULT_SLEEP_WINDOW_NIGHTS): List<SleepEntryEntity> {
        require(limit > 0) { "limit must be > 0, got $limit" }
        return db.sleepDao().recent(limit)
    }

    private fun requirePositiveFinite(value: Double, fieldName: String) {
        require(value.isFinite() && value > 0.0) {
            "$fieldName must be finite and > 0.0, got $value"
        }
    }

    private companion object {
        const val MANUAL_SLEEP_SOURCE = "MANUAL"
        const val DEFAULT_SLEEP_WINDOW_NIGHTS = 7
        const val MAX_MINUTES_PER_DAY = 24 * 60
    }
}
