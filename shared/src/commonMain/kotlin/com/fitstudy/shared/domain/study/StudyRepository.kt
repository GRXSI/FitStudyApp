package com.fitstudy.shared.domain.study

import com.fitstudy.shared.core.AppClock
import com.fitstudy.shared.core.SystemAppClock
import com.fitstudy.shared.db.ExamCountdownEntity
import com.fitstudy.shared.db.FitStudyDatabase
import com.fitstudy.shared.db.SearchResult
import com.fitstudy.shared.db.StudyFolderEntity
import com.fitstudy.shared.db.StudyNoteEntity
import com.fitstudy.shared.db.StudySessionEntity
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

typealias SearchHit = SearchResult

data class ExamCountdownStatus(
    val examId: Long,
    val title: String,
    val examDate: LocalDate,
    val daysRemaining: Int,
    val loggedHours: Double,
    val targetHours: Double,
    val progressFraction: Double
)

class StudyRepository(
    private val db: FitStudyDatabase,
    private val clock: AppClock = SystemAppClock()
) {

    suspend fun createFolder(name: String, parentId: Long? = null): Long {
        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "Ordnername darf nicht leer sein." }
        if (parentId != null) {
            requireNotNull(db.studyFolderDao().getById(parentId)) {
                "Übergeordneter Ordner $parentId nicht gefunden."
            }
        }
        return db.studyFolderDao().insert(
            StudyFolderEntity(
                parentFolderId = parentId,
                name = trimmedName,
                createdAtEpochMillis = clock.nowEpochMillis()
            )
        )
    }

    suspend fun listFolders(parentId: Long? = null): List<StudyFolderEntity> =
        db.studyFolderDao().getByParent(parentId)

    suspend fun saveNote(
        folderId: Long?,
        title: String,
        markdown: String,
        tags: List<String> = emptyList(),
        existingNoteId: Long = 0L
    ): Long {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Notiztitel darf nicht leer sein." }
        if (folderId != null) {
            requireNotNull(db.studyFolderDao().getById(folderId)) {
                "Ordner $folderId nicht gefunden."
            }
        }

        val normalizedTags = normalizeTags(tags)
        val tagsCsv = normalizedTags.joinToString(separator = ", ")
        val now = clock.nowEpochMillis()
        val noteDao = db.studyNoteDao()

        val noteEntity = if (existingNoteId > 0L) {
            val existing = requireNotNull(noteDao.getById(existingNoteId)) {
                "Notiz $existingNoteId nicht gefunden."
            }
            existing.copy(
                folderId = folderId,
                title = trimmedTitle,
                contentMarkdown = markdown,
                tagsCsv = tagsCsv,
                updatedAtEpochMillis = now
            )
        } else {
            StudyNoteEntity(
                folderId = folderId,
                title = trimmedTitle,
                contentMarkdown = markdown,
                tagsCsv = tagsCsv,
                updatedAtEpochMillis = now,
                createdAtEpochMillis = now
            )
        }

        return noteDao.upsertNoteWithTags(noteEntity, normalizedTags)
    }

    suspend fun listNotesInFolder(folderId: Long?): List<StudyNoteEntity> =
        db.studyNoteDao().notesInFolder(folderId)

    suspend fun searchFts(query: String, limit: Int = 25): List<SearchHit> {
        if (query.isBlank() || limit <= 0) return emptyList()
        return db.searchDao().search(query, limit)
    }

    suspend fun logStudySession(
        folderId: Long?,
        durationMinutes: Int,
        isReading: Boolean,
        date: LocalDate = clock.today(),
        note: String? = null
    ): Long {
        require(durationMinutes > 0) { "durationMinutes must be > 0, got $durationMinutes" }
        val folder = if (folderId != null) {
            requireNotNull(db.studyFolderDao().getById(folderId)) {
                "Ordner $folderId nicht gefunden."
            }
        } else {
            null
        }
        val subject = folder?.name ?: if (isReading) "Lesen" else "Lernen"
        val now = clock.nowEpochMillis()
        return db.studySessionDao().insert(
            StudySessionEntity(
                dateIso = date.toString(),
                folderId = folderId,
                subject = subject,
                focusMinutes = durationMinutes,
                startedAtEpochMillis = now,
                endedAtEpochMillis = now,
                completed = true,
                isReading = isReading,
                notes = note?.trim().orEmpty()
            )
        )
    }

    suspend fun totalStudyMinutesOnDate(date: LocalDate): Int =
        db.studySessionDao().totalMinutesForDate(date.toString())

    suspend fun saveExamCountdown(
        title: String,
        examDate: LocalDate,
        targetHours: Double,
        folderId: Long? = null
    ): Long {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Prüfungstitel darf nicht leer sein." }
        require(targetHours.isFinite() && targetHours > 0.0) {
            "targetHours must be finite and > 0.0, got $targetHours"
        }
        val folder = if (folderId != null) {
            requireNotNull(db.studyFolderDao().getById(folderId)) {
                "Ordner $folderId nicht gefunden."
            }
        } else {
            null
        }
        return db.examCountdownDao().insert(
            ExamCountdownEntity(
                title = trimmedTitle,
                subject = folder?.name ?: trimmedTitle,
                examDateIso = examDate.toString(),
                targetStudyHours = targetHours,
                folderId = folderId
            )
        )
    }

    suspend fun examProgress(examId: Long, today: LocalDate = clock.today()): ExamCountdownStatus? {
        val exam = db.examCountdownDao().getById(examId) ?: return null
        return buildExamStatus(exam, today)
    }

    suspend fun listUpcomingExams(today: LocalDate = clock.today()): List<ExamCountdownStatus> =
        db.examCountdownDao().getAll()
            .map { buildExamStatus(it, today) }
            .filter { it.daysRemaining >= 0 }

    private suspend fun buildExamStatus(
        exam: ExamCountdownEntity,
        today: LocalDate
    ): ExamCountdownStatus {
        val examDate = LocalDate.parse(exam.examDateIso)
        val daysRemaining = today.daysUntil(examDate)
        val loggedMinutes = if (exam.folderId != null) {
            db.studySessionDao().totalMinutesForFolder(exam.folderId)
        } else {
            db.studySessionDao().totalMinutesAll()
        }
        val loggedHours = loggedMinutes / MINUTES_PER_HOUR
        val targetHours = exam.targetStudyHours ?: 0.0
        val progressFraction = if (targetHours > 0.0) {
            (loggedHours / targetHours).coerceIn(0.0, 1.0)
        } else {
            0.0
        }
        return ExamCountdownStatus(
            examId = exam.id,
            title = exam.title,
            examDate = examDate,
            daysRemaining = daysRemaining,
            loggedHours = loggedHours,
            targetHours = targetHours,
            progressFraction = progressFraction
        )
    }

    private fun normalizeTags(rawTags: List<String>): List<String> =
        rawTags
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

    private companion object {
        const val MINUTES_PER_HOUR = 60.0
    }
}
