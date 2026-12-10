package io.github.impostor343.luma.domain

import io.github.impostor343.luma.BuildConfig
import io.github.impostor343.luma.data.db.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import android.net.Uri
import android.util.Base64
import java.io.File
import java.time.Instant

@Serializable
data class LumaBackupBundle(
    val schemaVersion: Int = 1,
    val exportedAtIso: String = Instant.now().toString(),
    val appVersion: String = BuildConfig.VERSION_NAME,
    val events: List<CalendarEventEntity> = emptyList(),
    val reminders: List<ReminderRuleEntity> = emptyList(),
    val freestyleLogs: List<FreestyleLogEntity> = emptyList(),
    val semesters: List<SemesterEntity> = emptyList(),
    val subjects: List<SubjectEntity> = emptyList(),
    val lectures: List<TimetableLectureEntity> = emptyList(),
    val attendanceRecords: List<AttendanceRecordEntity> = emptyList(),
    val attendanceHistory: List<AttendanceHistoryEntity> = emptyList(),
    val reviews: List<ReviewEntity> = emptyList(),
    val diaryEntries: List<DiaryEntryEntity> = emptyList(),
    val mascotStates: List<MascotDailyStateEntity> = emptyList(),
    val bytewiseCompletions: List<BytewiseCompletionEntity> = emptyList(),
    val bytewiseMeta: List<BytewiseSyncMetaEntity> = emptyList(),
    // Added later: every field has a default, so older backup files still restore fine.
    val series: List<SeriesEntity> = emptyList(),
    val alarms: List<AlarmEntity> = emptyList(),
    val alarmOutcomes: List<AlarmOutcomeEntity> = emptyList(),
    val resultSemesters: List<ResultSemesterEntity> = emptyList(),
    val resultSubjects: List<ResultSubjectEntity> = emptyList(),
    val internalMarks: List<InternalMarksEntity> = emptyList(),
    val bytewisePlannedLectures: List<BytewisePlannedLectureEntity> = emptyList(),
    val bytewiseSessionLinks: List<BytewiseSessionLinkEntity> = emptyList(),
    val bytewiseOutboundEvents: List<BytewiseOutboundEventEntity> = emptyList(),
    /** Poster images: file name -> Base64 JPEG. Restored into the app's covers folder. */
    val coverImages: Map<String, String> = emptyMap(),
    // Study Vault & Personal Top Lists (all defaulted for backwards-compatible restores)
    val subjectChapters: List<SubjectChapterEntity> = emptyList(),
    val chapterMaterials: List<ChapterMaterialEntity> = emptyList(),
    val subjectQuestions: List<SubjectQuestionEntity> = emptyList(),
    val revisionSessions: List<RevisionSessionEntity> = emptyList(),
    val personalTopLists: List<PersonalTopListEntity> = emptyList(),
    val personalTopListItems: List<PersonalTopListItemEntity> = emptyList(),
    val examPlans: List<ExamPlanEntity> = emptyList(),
    val examPlanItems: List<ExamPlanItemEntity> = emptyList()
)

data class DataIntegrityReport(
    val totalEvents: Int,
    val totalSemesters: Int,
    val totalLectures: Int,
    val totalAttendanceRecords: Int,
    val totalReviews: Int,
    val totalBytewiseRecords: Int,
    val duplicateAttendanceIssues: Int,
    val orphanedLectureIssues: Int,
    val duplicateSubjectIssues: Int = 0,
    val orphanedResultIssues: Int = 0,
    val isHealthy: Boolean,
    val summary: String
)

class BackupManager(
    private val db: LumaDatabase,
    private val coversDir: File? = null
) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** File name of a poster stored in the app's covers folder, or null for anything else. */
    private fun ownCoverName(coverUri: String?): String? {
        val dir = coversDir ?: return null
        if (coverUri.isNullOrBlank() || !coverUri.startsWith("file:")) return null
        val file = File(Uri.parse(coverUri).path ?: return null)
        return if (file.parentFile?.absolutePath == dir.absolutePath && file.isFile) file.name else null
    }

    private fun readCoverImages(names: Set<String>): Map<String, String> {
        val dir = coversDir ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (name in names) {
            runCatching { out[name] = Base64.encodeToString(File(dir, name).readBytes(), Base64.NO_WRAP) }
        }
        return out
    }

    /** Writes backed-up posters to disk; returns the names that were restored. */
    private fun writeCoverImages(images: Map<String, String>): Set<String> {
        val dir = coversDir ?: return emptySet()
        dir.mkdirs()
        val restored = mutableSetOf<String>()
        for ((rawName, data) in images) {
            val name = File(rawName).name // never allow path tricks like ../
            if (!name.endsWith(".jpg")) continue
            runCatching {
                val target = File(dir, name)
                if (!target.exists()) target.writeBytes(Base64.decode(data, Base64.DEFAULT))
                restored += name
            }
        }
        return restored
    }

    private fun relocateCover(coverUri: String?, restored: Set<String>): String? {
        val dir = coversDir ?: return coverUri
        if (coverUri.isNullOrBlank() || !coverUri.startsWith("file:")) return coverUri
        val name = coverUri.substringAfterLast('/')
        return if (name in restored) Uri.fromFile(File(dir, name)).toString() else coverUri
    }

    suspend fun exportJson(): String {
        val reviews = db.reviewDao().getAllSnapshot()
        val series = db.seriesDao().getAllSnapshot()
        val coverNames = (reviews.mapNotNull { ownCoverName(it.coverUri) } + series.mapNotNull { ownCoverName(it.coverUri) }).toSet()
        val bundle = LumaBackupBundle(
            events = db.calendarEventDao().getAllSnapshot(),
            reminders = db.reminderRuleDao().getAllSnapshot(),
            freestyleLogs = db.freestyleLogDao().getAllSnapshot(),
            semesters = db.collegeDao().getSemestersSnapshot(),
            subjects = db.collegeDao().getAllSubjectsSnapshot(),
            lectures = db.collegeDao().getAllLecturesSnapshot(),
            attendanceRecords = db.collegeDao().getAllAttendanceSnapshot(),
            attendanceHistory = db.collegeDao().getAllHistorySnapshot(),
            reviews = reviews,
            diaryEntries = db.diaryDao().getAllSnapshot(),
            mascotStates = db.mascotStateDao().getAllSnapshot(),
            bytewiseCompletions = db.bytewiseSyncDao().getAllCompletionsSnapshot(),
            bytewiseMeta = db.bytewiseSyncDao().getAllMetaSnapshot(),
            series = series,
            alarms = db.alarmDao().getAllSnapshot(),
            alarmOutcomes = db.alarmDao().getOutcomesSnapshot(),
            resultSemesters = db.resultsDao().getSemestersSnapshot(),
            resultSubjects = db.resultsDao().getSubjectsSnapshot(),
            internalMarks = db.resultsDao().getInternalSnapshot(),
            bytewisePlannedLectures = db.bytewiseSyncDao().getAllPlannedLecturesSnapshot(),
            bytewiseSessionLinks = db.bytewiseSyncDao().getAllSessionLinksSnapshot(),
            bytewiseOutboundEvents = db.bytewiseSyncDao().getAllOutboundEventsSnapshot(),
            coverImages = readCoverImages(coverNames),
            subjectChapters = db.studyVaultDao().getAllChaptersSnapshot(),
            chapterMaterials = db.studyVaultDao().getAllMaterialsSnapshot(),
            subjectQuestions = db.studyVaultDao().getAllQuestionsSnapshot(),
            revisionSessions = db.studyVaultDao().getAllRevisionSessionsSnapshot(),
            personalTopLists = db.personalTopListDao().getAllListsSnapshot(),
            personalTopListItems = db.personalTopListDao().getAllItemsSnapshot(),
            examPlans = db.examPlanDao().getAllPlansSnapshot(),
            examPlanItems = db.examPlanDao().getAllItemsSnapshot()
        )
        return json.encodeToString(bundle)
    }

    suspend fun restoreFromJson(rawJson: String): Result<LumaBackupBundle> {
        val bundle = runCatching { json.decodeFromString<LumaBackupBundle>(rawJson) }
            .getOrElse { return Result.failure(IllegalArgumentException("Invalid Luma backup file: ${it.message}")) }

        // Merge-preserving restore (preserves IDs, timestamps, semesters, reviews, diary, and relationships without losing data)
        if (bundle.semesters.isNotEmpty()) db.collegeDao().upsertSemesters(bundle.semesters)
        if (bundle.subjects.isNotEmpty()) db.collegeDao().upsertSubjects(bundle.subjects)
        if (bundle.lectures.isNotEmpty()) db.collegeDao().upsertLectures(bundle.lectures)
        if (bundle.attendanceRecords.isNotEmpty()) db.collegeDao().upsertAllAttendance(bundle.attendanceRecords)
        if (bundle.attendanceHistory.isNotEmpty()) db.collegeDao().insertAllHistory(bundle.attendanceHistory)
        if (bundle.events.isNotEmpty()) db.calendarEventDao().upsertAll(bundle.events)
        if (bundle.reminders.isNotEmpty()) db.reminderRuleDao().upsertAll(bundle.reminders)
        if (bundle.freestyleLogs.isNotEmpty()) db.freestyleLogDao().upsertAll(bundle.freestyleLogs)
        val restoredCovers = writeCoverImages(bundle.coverImages)
        if (bundle.reviews.isNotEmpty()) {
            db.reviewDao().upsertAll(bundle.reviews.map { it.copy(coverUri = relocateCover(it.coverUri, restoredCovers)) })
        }
        if (bundle.series.isNotEmpty()) {
            db.seriesDao().upsertAll(bundle.series.map { it.copy(coverUri = relocateCover(it.coverUri, restoredCovers)) })
        }
        if (bundle.alarms.isNotEmpty()) db.alarmDao().upsertAll(bundle.alarms)
        if (bundle.alarmOutcomes.isNotEmpty()) db.alarmDao().insertOutcomes(bundle.alarmOutcomes)
        if (bundle.resultSemesters.isNotEmpty()) db.resultsDao().upsertSemesters(bundle.resultSemesters)
        if (bundle.resultSubjects.isNotEmpty()) db.resultsDao().upsertSubjects(bundle.resultSubjects)
        if (bundle.internalMarks.isNotEmpty()) db.resultsDao().upsertInternals(bundle.internalMarks)
        if (bundle.diaryEntries.isNotEmpty()) db.diaryDao().upsertAll(bundle.diaryEntries)
        if (bundle.mascotStates.isNotEmpty()) db.mascotStateDao().upsertAll(bundle.mascotStates)
        if (bundle.bytewiseCompletions.isNotEmpty()) db.bytewiseSyncDao().upsertCompletions(bundle.bytewiseCompletions)
        if (bundle.bytewisePlannedLectures.isNotEmpty()) db.bytewiseSyncDao().upsertPlannedLectures(bundle.bytewisePlannedLectures)
        if (bundle.bytewiseSessionLinks.isNotEmpty()) db.bytewiseSyncDao().upsertSessionLinks(bundle.bytewiseSessionLinks)
        if (bundle.bytewiseOutboundEvents.isNotEmpty()) db.bytewiseSyncDao().upsertOutboundEvents(bundle.bytewiseOutboundEvents)
        if (bundle.bytewiseMeta.isNotEmpty()) db.bytewiseSyncDao().putAllMeta(bundle.bytewiseMeta)
        if (bundle.subjectChapters.isNotEmpty()) db.studyVaultDao().upsertChapters(bundle.subjectChapters)
        if (bundle.chapterMaterials.isNotEmpty()) db.studyVaultDao().upsertMaterials(bundle.chapterMaterials)
        if (bundle.subjectQuestions.isNotEmpty()) db.studyVaultDao().upsertQuestions(bundle.subjectQuestions)
        if (bundle.revisionSessions.isNotEmpty()) db.studyVaultDao().upsertRevisionSessions(bundle.revisionSessions)
        if (bundle.personalTopLists.isNotEmpty()) db.personalTopListDao().upsertLists(bundle.personalTopLists)
        if (bundle.personalTopListItems.isNotEmpty()) db.personalTopListDao().upsertItems(bundle.personalTopListItems)
        if (bundle.examPlans.isNotEmpty()) db.examPlanDao().upsertPlans(bundle.examPlans)
        if (bundle.examPlanItems.isNotEmpty()) db.examPlanDao().upsertItems(bundle.examPlanItems)

        return Result.success(bundle)
    }

    suspend fun runIntegrityCheck(): DataIntegrityReport {
        val events = db.calendarEventDao().getAllSnapshot()
        val semesters = db.collegeDao().getSemestersSnapshot()
        val subjects = db.collegeDao().getAllSubjectsSnapshot()
        val lectures = db.collegeDao().getAllLecturesSnapshot()
        val attendance = db.collegeDao().getAllAttendanceSnapshot()
        val reviews = db.reviewDao().getAllSnapshot()
        val bytewise = db.bytewiseSyncDao().getAllCompletionsSnapshot()
        val resultDao = db.resultsDao()
        val resultSemesters = resultDao.getSemestersSnapshot()
        val resultSubjects = resultDao.getSubjectsSnapshot()
        val internalMarks = resultDao.getInternalSnapshot()

        val semesterIds = semesters.map { it.id }.toSet()
        val subjectIds = subjects.map { it.id }.toSet()
        val resultSemesterIds = resultSemesters.map { it.id }.toSet()
        val resultSubjectIds = resultSubjects.map { it.id }.toSet()

        val orphanedLectures = lectures.count { it.semesterId !in semesterIds || it.subjectId !in subjectIds }
        val uniqueAttKeys = attendance.map { "${it.semesterId}|${it.lectureId}|${it.dateIso}" }.toSet()
        val dupAttendance = (attendance.size - uniqueAttKeys.size).coerceAtLeast(0)
        val duplicateCollegeSubjects = subjects
            .groupBy { "${it.semesterId}|${it.name.trim().replace(Regex("\\s+"), " ").lowercase()}" }
            .values.sumOf { (it.size - 1).coerceAtLeast(0) }
        val duplicateResultSubjects = resultSubjects
            .groupBy { "${it.resultSemesterId}|${it.name.trim().replace(Regex("\\s+"), " ").lowercase()}" }
            .values.sumOf { (it.size - 1).coerceAtLeast(0) }
        val duplicateSubjects = duplicateCollegeSubjects + duplicateResultSubjects
        val orphanedResults = resultSubjects.count { it.resultSemesterId !in resultSemesterIds } +
            internalMarks.count { it.subjectId !in subjectIds && it.subjectId !in resultSubjectIds }

        val healthy = orphanedLectures == 0 && dupAttendance == 0 &&
            duplicateSubjects == 0 && orphanedResults == 0
        val summary = if (healthy) {
            "All local tables verified: no duplicate attendance or subjects, and no orphaned lecture or Results records."
        } else {
            "Detected $dupAttendance duplicate attendance entries, $orphanedLectures orphaned lectures, " +
                "$duplicateSubjects duplicate subjects, and $orphanedResults orphaned Results records."
        }

        return DataIntegrityReport(
            totalEvents = events.size,
            totalSemesters = semesters.size,
            totalLectures = lectures.size,
            totalAttendanceRecords = attendance.size,
            totalReviews = reviews.size,
            totalBytewiseRecords = bytewise.size,
            duplicateAttendanceIssues = dupAttendance,
            orphanedLectureIssues = orphanedLectures,
            duplicateSubjectIssues = duplicateSubjects,
            orphanedResultIssues = orphanedResults,
            isHealthy = healthy,
            summary = summary
        )
    }
}
