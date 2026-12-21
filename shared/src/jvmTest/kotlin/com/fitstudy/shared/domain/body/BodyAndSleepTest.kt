package com.fitstudy.shared.domain.body

import androidx.room.Room
import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.SleepEntryEntity
import com.fitstudy.shared.db.buildFitStudyDatabase
import com.fitstudy.shared.domain.profile.Sex
import com.fitstudy.shared.ports.FileStoragePort
import com.fitstudy.shared.ports.PrivateFileCategory
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BodyAndSleepTest {

    private class FakeAppClock(
        var nowMillis: Long = 1_797_844_374_000L,
        var currentDate: LocalDate = LocalDate(2026, 12, 21)
    ) : AppClock {
        override fun nowEpochMillis(): Long = nowMillis
        override fun today(): LocalDate = currentDate
    }

    private class FakeFileStoragePort : FileStoragePort {
        val files = linkedMapOf<Pair<PrivateFileCategory, String>, ByteArray>()
        val recordedCategories = mutableListOf<PrivateFileCategory>()

        override suspend fun saveBytes(
            category: PrivateFileCategory,
            fileName: String,
            bytes: ByteArray
        ): String {
            recordedCategories += category
            files[category to fileName] = bytes.copyOf()
            return fileName
        }

        override suspend fun readBytes(
            category: PrivateFileCategory,
            relativePath: String
        ): ByteArray? {
            recordedCategories += category
            return files[category to relativePath]?.copyOf()
        }

        override suspend fun deleteFile(
            category: PrivateFileCategory,
            relativePath: String
        ): Boolean {
            recordedCategories += category
            return files.remove(category to relativePath) != null
        }

        override suspend fun listFiles(category: PrivateFileCategory): List<String> {
            recordedCategories += category
            return files.keys
                .filter { it.first == category }
                .map { it.second }
                .sorted()
        }
    }

    @Test
    fun navyCalculator_computesValidBodyFatAndRejectsImpossibleMeasurementsWithoutNaN() {
        val validMale = NavyBodyFatCalculator.calculate(
            sex = Sex.MALE,
            heightCm = 180.0,
            neckCm = 38.0,
            waistCm = 84.0
        )
        val maleResult = assertIs<BodyFatResult.Valid>(validMale)
        assertTrue(
            maleResult.percent in 12.0..18.0,
            "Expected male BF in 12.0..18.0, got ${maleResult.percent}"
        )

        val validFemale = NavyBodyFatCalculator.calculate(
            sex = Sex.FEMALE,
            heightCm = 165.0,
            neckCm = 32.0,
            waistCm = 72.0,
            hipCm = 96.0
        )
        val femaleResult = assertIs<BodyFatResult.Valid>(validFemale)
        assertTrue(
            femaleResult.percent in 22.0..30.0,
            "Expected female BF in 22.0..30.0, got ${femaleResult.percent}"
        )

        assertIs<BodyFatResult.InvalidMeasurement>(
            NavyBodyFatCalculator.calculate(
                sex = Sex.MALE,
                heightCm = 180.0,
                neckCm = 42.0,
                waistCm = 40.0
            )
        )
        assertIs<BodyFatResult.InvalidMeasurement>(
            NavyBodyFatCalculator.calculate(
                sex = Sex.MALE,
                heightCm = 180.0,
                neckCm = 40.0,
                waistCm = 40.0
            )
        )

        assertIs<BodyFatResult.InvalidMeasurement>(
            NavyBodyFatCalculator.calculate(
                sex = Sex.MALE,
                heightCm = Double.NaN,
                neckCm = 38.0,
                waistCm = 84.0
            )
        )
        assertIs<BodyFatResult.InvalidMeasurement>(
            NavyBodyFatCalculator.calculate(
                sex = Sex.MALE,
                heightCm = 180.0,
                neckCm = Double.POSITIVE_INFINITY,
                waistCm = 84.0
            )
        )
        assertIs<BodyFatResult.InvalidMeasurement>(
            NavyBodyFatCalculator.calculate(
                sex = Sex.MALE,
                heightCm = 180.0,
                neckCm = 38.0,
                waistCm = Double.NEGATIVE_INFINITY
            )
        )
        assertIs<BodyFatResult.InvalidMeasurement>(
            NavyBodyFatCalculator.calculate(
                sex = Sex.MALE,
                heightCm = -180.0,
                neckCm = 38.0,
                waistCm = 84.0
            )
        )

        assertIs<BodyFatResult.InvalidMeasurement>(
            NavyBodyFatCalculator.calculate(
                sex = Sex.FEMALE,
                heightCm = 165.0,
                neckCm = 32.0,
                waistCm = 72.0,
                hipCm = null
            )
        )
        assertIs<BodyFatResult.InvalidMeasurement>(
            NavyBodyFatCalculator.calculate(
                sex = Sex.FEMALE,
                heightCm = 165.0,
                neckCm = 50.0,
                waistCm = 25.0,
                hipCm = 25.0
            )
        )
    }

    @Test
    fun sleepDebtCalculator_detectsDeficitOver7Nights() {
        val deficitEntries = (1..7).map { day ->
            SleepEntryEntity(
                id = day.toLong(),
                dateIso = "2026-12-1$day",
                durationMinutes = 390
            )
        }
        val deficitSummary = SleepDebtCalculator.calculateDebt(
            entries = deficitEntries,
            targetHoursPerNight = 8.0
        )
        assertTrue(deficitSummary.needsMoreSleep)
        assertEquals(6.5, deficitSummary.avgHoursLast7Days, 0.05)
        assertEquals(1.5, deficitSummary.deficitHours, 0.05)
        assertTrue(deficitSummary.recommendation.isNotBlank())

        val emptySummary = SleepDebtCalculator.calculateDebt(
            entries = emptyList(),
            targetHoursPerNight = 8.0
        )
        assertEquals(0.0, emptySummary.avgHoursLast7Days, 1e-6)
        assertEquals(0.0, emptySummary.deficitHours, 1e-6)
        assertFalse(emptySummary.needsMoreSleep)
        assertTrue(emptySummary.recommendation.isNotBlank())

        val surplusEntries = (1..7).map { day ->
            SleepEntryEntity(
                id = day.toLong(),
                dateIso = "2026-12-1$day",
                durationMinutes = 510
            )
        }
        val surplusSummary = SleepDebtCalculator.calculateDebt(
            entries = surplusEntries,
            targetHoursPerNight = 8.0
        )
        assertEquals(8.5, surplusSummary.avgHoursLast7Days, 0.05)
        assertEquals(0.0, surplusSummary.deficitHours, 1e-6)
        assertFalse(surplusSummary.needsMoreSleep)

        // When more than 7 nights exist, only the most recent 7 nights are evaluated
        val olderShortNights = (1..3).map { day ->
            SleepEntryEntity(id = day.toLong(), dateIso = "2026-12-0$day", durationMinutes = 240)
        }
        val recentFullNights = (10..16).map { day ->
            SleepEntryEntity(id = day.toLong(), dateIso = "2026-12-$day", durationMinutes = 480)
        }
        val recentOnlySummary = SleepDebtCalculator.calculateDebt(
            entries = olderShortNights + recentFullNights,
            targetHoursPerNight = 8.0
        )
        assertEquals(8.0, recentOnlySummary.avgHoursLast7Days, 0.05)
        assertEquals(0.0, recentOnlySummary.deficitHours, 1e-6)
        assertFalse(recentOnlySummary.needsMoreSleep)
    }

    @Test
    fun sleepDebtCalculator_sumsMultipleEntriesOnSameDateIntoOneNight() {
        val entries = listOf(
            // Oldest 8th distinct date -> must be excluded after grouping
            SleepEntryEntity(id = 1L, dateIso = "2026-12-13", durationMinutes = 180),
            // 7 distinct nights (Dec 14..Dec 20), with Dec 20 split into main sleep + nap (390 + 90 = 480m)
            SleepEntryEntity(id = 2L, dateIso = "2026-12-14", durationMinutes = 480),
            SleepEntryEntity(id = 3L, dateIso = "2026-12-15", durationMinutes = 480),
            SleepEntryEntity(id = 4L, dateIso = "2026-12-16", durationMinutes = 480),
            SleepEntryEntity(id = 5L, dateIso = "2026-12-17", durationMinutes = 480),
            SleepEntryEntity(id = 6L, dateIso = "2026-12-18", durationMinutes = 480),
            SleepEntryEntity(id = 7L, dateIso = "2026-12-19", durationMinutes = 480),
            SleepEntryEntity(id = 8L, dateIso = "2026-12-20", durationMinutes = 390),
            SleepEntryEntity(id = 9L, dateIso = "2026-12-20", durationMinutes = 90)
        )
        val summary = SleepDebtCalculator.calculateDebt(
            entries = entries,
            targetHoursPerNight = 8.0
        )
        assertEquals(8.0, summary.avgHoursLast7Days, 1e-6)
        assertEquals(0.0, summary.deficitHours, 1e-6)
        assertFalse(summary.needsMoreSleep)
    }

    @Test
    fun progressPhotoRepository_storesBytesStrictlyViaPrivateStoragePort() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        val storage = FakeFileStoragePort()
        val clock = FakeAppClock()
        try {
            val repo = ProgressPhotoRepository(db = db, storage = storage, clock = clock)

            val frontBytes1 = byteArrayOf(10, 20, 30, 40)
            val savedFront1 = repo.savePhoto(
                pose = PhotoPose.FRONT,
                takenAt = LocalDate(2026, 12, 14),
                bytes = frontBytes1,
                weightKg = 76.0,
                notes = "Start"
            )
            assertTrue(savedFront1.id > 0L)
            assertEquals("FRONT", savedFront1.pose)

            clock.nowMillis += 1_000L
            val frontBytes2 = byteArrayOf(50, 60, 70, 80, 90)
            val savedFront2 = repo.savePhoto(
                pose = PhotoPose.FRONT,
                takenAt = LocalDate(2026, 12, 21),
                bytes = frontBytes2,
                notes = "Woche 1"
            )

            clock.nowMillis += 1_000L
            val sideBytes = byteArrayOf(1, 2, 3)
            val savedSide = repo.savePhoto(
                pose = PhotoPose.SIDE,
                takenAt = LocalDate(2026, 12, 21),
                bytes = sideBytes
            )

            assertTrue(storage.recordedCategories.isNotEmpty())
            assertTrue(
                storage.recordedCategories.all { it == PrivateFileCategory.PROGRESS_PHOTOS },
                "All file operations must use PrivateFileCategory.PROGRESS_PHOTOS"
            )
            assertEquals(3, storage.files.size)

            val latestFront = assertNotNull(repo.latestPhotoForPose(PhotoPose.FRONT))
            assertEquals(savedFront2.id, latestFront.id)
            assertContentEquals(frontBytes2, repo.readPhotoBytes(latestFront))
            assertContentEquals(frontBytes1, repo.readPhotoBytes(savedFront1))
            assertContentEquals(sideBytes, repo.readPhotoBytes(savedSide))

            val frontList = repo.listByPose(PhotoPose.FRONT)
            assertEquals(listOf(savedFront2.id, savedFront1.id), frontList.map { it.id })

            assertTrue(repo.deletePhoto(savedFront2))
            assertFalse(repo.deletePhoto(savedFront2))
            val newLatestFront = assertNotNull(repo.latestPhotoForPose(PhotoPose.FRONT))
            assertEquals(savedFront1.id, newLatestFront.id)
            assertEquals(2, storage.files.size)

            assertTrue(repo.deletePhoto(savedFront1))
            assertTrue(repo.deletePhoto(savedSide))
            assertNull(repo.latestPhotoForPose(PhotoPose.FRONT))
            assertTrue(storage.files.isEmpty())
            assertTrue(db.progressPhotoDao().getAll().isEmpty())

            // Verify no orphaned private file remains when DB insert fails
            db.close()
            var insertFailed = false
            try {
                repo.savePhoto(
                    pose = PhotoPose.BACK,
                    takenAt = LocalDate(2026, 12, 21),
                    bytes = byteArrayOf(9, 8, 7)
                )
            } catch (_: Throwable) {
                insertFailed = true
            }
            assertTrue(insertFailed, "savePhoto must propagate DB insert failure")
            assertTrue(
                storage.files.isEmpty(),
                "Orphaned private photo file must be deleted when DB insert fails"
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun bodyAndSleepRepository_persistsMeasurementsAndRecentSleep() = runTest {
        val db = buildFitStudyDatabase(Room.inMemoryDatabaseBuilder<FitStudyDatabase>())
        val clock = FakeAppClock()
        try {
            val repo = BodyAndSleepRepository(db = db, clock = clock)

            val measurementId = repo.logMeasurement(
                date = LocalDate(2026, 12, 21),
                weightKg = 75.4,
                bodyFatPercent = 15.3,
                waistCm = 84.0,
                chestCm = 102.0,
                armCm = 36.5,
                thighCm = 57.0,
                notes = "Morgens nüchtern"
            )
            assertTrue(measurementId > 0L)

            val measurements = repo.listMeasurements()
            assertEquals(1, measurements.size)
            assertEquals(75.4, measurements.single().weightKg)
            assertEquals(15.3, measurements.single().bodyFatPercent)

            for (day in 13..21) {
                repo.logSleep(date = LocalDate(2026, 12, day), durationMinutes = 390 + day)
            }
            val recent = repo.recentSleep(limit = 7)
            assertEquals(7, recent.size)
            assertEquals("2026-12-21", recent.first().dateIso)
            assertEquals("2026-12-15", recent.last().dateIso)
        } finally {
            db.close()
        }
    }
}
