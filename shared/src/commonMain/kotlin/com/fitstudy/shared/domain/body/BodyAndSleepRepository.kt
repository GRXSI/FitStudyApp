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

    /**
     * Legacy alias delegating to [setNightSleep] so correcting sleep for the same date
     * overwrites the night entry instead of double-adding.
     */
    suspend fun logSleep(date: LocalDate, durationMinutes: Int): Long =
        setNightSleep(date, durationMinutes)

    /**
     * Sets or corrects the night sleep entry for [date], atomically replacing any existing
     * NIGHT entry for that date while preserving explicit powernaps ([ENTRY_TYPE_NAP]).
     */
    suspend fun setNightSleep(date: LocalDate, durationMinutes: Int): Long {
        require(durationMinutes in 0..MAX_MINUTES_PER_DAY) {
            "durationMinutes must be in 0..$MAX_MINUTES_PER_DAY, got $durationMinutes"
        }
        return db.sleepDao().replaceNightSleep(
            dateIso = date.toString(),
            durationMinutes = durationMinutes,
            source = MANUAL_SLEEP_SOURCE
        )
    }

    /**
     * Adds an explicit daytime powernap entry for [date] (1..180 minutes), kept separate from
     * the main night sleep entry so night corrections never delete powernaps.
     */
    suspend fun addNap(date: LocalDate, durationMinutes: Int): Long {
        require(durationMinutes in 1..MAX_NAP_MINUTES) {
            "Powernap muss zwischen 1 und $MAX_NAP_MINUTES Minuten liegen, erhalten: $durationMinutes"
        }
        return db.sleepDao().insert(
            SleepEntryEntity(
                dateIso = date.toString(),
                durationMinutes = durationMinutes,
                source = MANUAL_SLEEP_SOURCE,
                entryType = ENTRY_TYPE_NAP
            )
        )
    }

    suspend fun deleteSleepEntry(id: Long): Boolean {
        require(id > 0L) { "id must be > 0, got $id" }
        return db.sleepDao().deleteById(id) > 0
    }

    suspend fun listSleepEntries(limit: Int = DEFAULT_SLEEP_HISTORY_LIMIT): List<SleepEntryEntity> {
        require(limit > 0) { "limit must be > 0, got $limit" }
        return db.sleepDao().recent(limit)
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

    companion object {
        const val ENTRY_TYPE_NIGHT = "NIGHT"
        const val ENTRY_TYPE_NAP = "NAP"
        const val MAX_NAP_MINUTES = 180
        private const val MANUAL_SLEEP_SOURCE = "MANUAL"
        private const val DEFAULT_SLEEP_WINDOW_NIGHTS = 7
        private const val DEFAULT_SLEEP_HISTORY_LIMIT = 14
        private const val MAX_MINUTES_PER_DAY = 24 * 60
    }
}
