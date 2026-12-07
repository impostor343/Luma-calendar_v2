package io.github.impostor343.luma.data

import kotlinx.coroutines.flow.combine
import android.content.Context
import io.github.impostor343.luma.data.db.*
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.ReminderCategoryGroup
import io.github.impostor343.luma.data.model.ReminderUnit
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.BackupManager
import io.github.impostor343.luma.domain.CollegeImportParser
import io.github.impostor343.luma.domain.DataIntegrityReport
import io.github.impostor343.luma.domain.ImportedSemesterPayload
import io.github.impostor343.luma.reminders.ReminderScheduler
import io.github.impostor343.luma.sync.BytewiseCurriculumCatalog
import io.github.impostor343.luma.sync.BytewiseCurriculumIndex
import io.github.impostor343.luma.sync.BytewiseSyncManager
import io.github.impostor343.luma.sync.BytewiseSyncResult
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class LumaRepository(private val context: Context) {
    private val appContext = context.applicationContext
    val db: LumaDatabase = LumaDatabase.getInstance(appContext)
    val prefs: LumaPreferences = LumaPreferences(appContext)
    val syncManager: BytewiseSyncManager = BytewiseSyncManager(appContext)
    val backupManager: BackupManager = BackupManager(db, java.io.File(appContext.filesDir, "covers"))
    val bytewiseCatalog: BytewiseCurriculumCatalog by lazy { BytewiseCurriculumIndex.load(appContext) }

    val eventsFlow: Flow<List<CalendarEventEntity>> = db.calendarEventDao().observeAll()
    val remindersFlow: Flow<List<ReminderRuleEntity>> = db.reminderRuleDao().observeAll()
    val freestyleLogsFlow: Flow<List<FreestyleLogEntity>> = db.freestyleLogDao().observeAll()
    val semestersFlow: Flow<List<SemesterEntity>> = db.collegeDao().observeSemesters()
    val subjectsFlow: Flow<List<SubjectEntity>> = db.collegeDao().observeAllSubjects()
    val lecturesFlow: Flow<List<TimetableLectureEntity>> = db.collegeDao().observeAllLectures()
    val attendanceFlow: Flow<List<AttendanceRecordEntity>> = db.collegeDao().observeAllAttendance()
    val attendanceHistoryFlow: Flow<List<AttendanceHistoryEntity>> = db.collegeDao().observeAttendanceHistory()
    val reviewsFlow: Flow<List<ReviewEntity>> = db.reviewDao().observeAll()
    val seriesFlow: Flow<List<SeriesEntity>> = db.seriesDao().observeAll()
    suspend fun upsertSeries(series: SeriesEntity) = db.seriesDao().upsert(series)
    suspend fun importMedia(series: List<SeriesEntity>, reviews: List<ReviewEntity>) {
        // Upsert series first so every imported episode is attached to a known permanent ID.
        series.forEach { db.seriesDao().upsert(it) }
        // Re-importing the same file (even on a later day) must not duplicate existing movies or episodes.
        val existingKeys = db.reviewDao().getAllSnapshot().mapNotNull { review ->
            when {
                review.category == "SERIES" && review.episodeRef.isNotBlank() ->
                    "SERIES|${review.episodeRef.trim().uppercase()}"
                review.category == "MOVIES" ->
                    "MOVIES|${review.title.trim().lowercase()}"
                else -> null
            }
        }.toMutableSet()
        val unique = reviews.filter { review ->
            val key = when {
                review.category == "SERIES" && review.episodeRef.isNotBlank() ->
                    "SERIES|${review.episodeRef.trim().uppercase()}"
                review.category == "MOVIES" ->
                    "MOVIES|${review.title.trim().lowercase()}"
                else -> review.id
            }
            existingKeys.add(key)
        }
        saveReviews(unique)
    }
    suspend fun deleteSeries(id: String) {
        // Episode reviews are keyed by the permanent series ID, so remove only this series' history.
        val series = db.seriesDao().getById(id)
        db.reviewDao().deleteEpisodesForSeries("$id%", series?.title.orEmpty())
        db.seriesDao().deleteById(id)
    }
    val diaryEntriesFlow: Flow<List<DiaryEntryEntity>> = db.diaryDao().observeAll()
    val bytewiseCompletionsFlow: Flow<List<BytewiseCompletionEntity>> = db.bytewiseSyncDao().observeCompletions()
    val bytewisePlannedLecturesFlow: Flow<List<BytewisePlannedLectureEntity>> = db.bytewiseSyncDao().observePlannedLectures()
    val bytewiseSyncMetaFlow: Flow<List<BytewiseSyncMetaEntity>> = db.bytewiseSyncDao().observeMeta()
    val mascotStatesFlow: Flow<List<MascotDailyStateEntity>> = db.mascotStateDao().observeRecent()
    val mascotAlarmFlow = combine(db.mascotStateDao().observeRecent(), db.alarmDao().observeOutcomes()) { m, o -> m to o }
    val bytewiseSyncEventsFlow: Flow<List<BytewiseSyncEventLogEntity>> = db.bytewiseSyncDao().observeRecentEvents()

    suspend fun ensureDefaultCategoryReminders() {
        val existing = db.reminderRuleDao().getAllSnapshot().filter { it.eventId == null }
        if (existing.isNotEmpty()) {
            // Personal Tasks moved from a 30-minute default to "remind at start time".
            val personal = existing.firstOrNull { it.id == "def_personal_tasks" }
            if (personal != null && personal.offsetMinutes == 30) {
                db.reminderRuleDao().upsertAll(listOf(personal.copy(
                    offsetValue = 0,
                    offsetUnit = ReminderUnit.MINUTES.name,
                    offsetMinutes = 0,
                    useFlashInterruption = true
                )))
            }
            return
        }
        val defaults = ReminderCategoryGroup.entries.map { group ->
            val (value, unit) = when {
                group.defaultOffsetMinutes >= 1440 && group.defaultOffsetMinutes % 1440 == 0 ->
                    (group.defaultOffsetMinutes / 1440) to ReminderUnit.DAYS
                group.defaultOffsetMinutes >= 60 && group.defaultOffsetMinutes % 60 == 0 ->
                    (group.defaultOffsetMinutes / 60) to ReminderUnit.HOURS
                else -> group.defaultOffsetMinutes to ReminderUnit.MINUTES
            }
            ReminderRuleEntity(
                id = "def_${group.name.lowercase()}",
                eventId = null,
                categoryGroup = group.name,
                offsetValue = value,
                offsetUnit = unit.name,
                offsetMinutes = group.defaultOffsetMinutes,
                useNotification = true,
                useFlashInterruption = group == ReminderCategoryGroup.PERSONAL_TASKS || group == ReminderCategoryGroup.DEADLINES
            )
        }
        db.reminderRuleDao().upsertAll(defaults)
    }

    suspend fun saveEventWithReminders(
        event: CalendarEventEntity,
        reminders: List<ReminderRuleEntity>
    ) {
        val oldRules = db.reminderRuleDao().getForEvent(event.id)
        ReminderScheduler.cancelForEvent(appContext, event.id, oldRules)

        db.calendarEventDao().upsert(event.copy(updatedAt = System.currentTimeMillis()))
        db.reminderRuleDao().deleteForEvent(event.id)
        val linkedRules = reminders.map { it.copy(eventId = event.id) }
        if (linkedRules.isNotEmpty()) {
            db.reminderRuleDao().upsertAll(linkedRules)
        }
        // Task-end confirmation is independent of optional start-reminder rules.
        ReminderScheduler.scheduleForEvent(appContext, event, linkedRules)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun toggleEventCompleted(event: CalendarEventEntity, completed: Boolean) {
        val now = System.currentTimeMillis()
        db.calendarEventDao().setCompleted(event.id, completed, if (completed) now else null, now)
        val rules = db.reminderRuleDao().getForEvent(event.id)
        if (completed) {
            ReminderScheduler.cancelForEvent(appContext, event.id, rules)
        } else {
            ReminderScheduler.scheduleForEvent(appContext, event.copy(isCompleted = false), rules)
        }
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteEvent(eventId: String) {
        val rules = db.reminderRuleDao().getForEvent(eventId)
        ReminderScheduler.cancelForEvent(appContext, eventId, rules)
        db.reminderRuleDao().deleteForEvent(eventId)
        db.calendarEventDao().deleteById(eventId)
        // Note: reviews referencing sourceEventId are intentionally NEVER deleted
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun upsertDefaultReminderRule(rule: ReminderRuleEntity) {
        db.reminderRuleDao().upsert(rule.copy(eventId = null))
    }

    suspend fun deleteReminderRule(ruleId: String) {
        db.reminderRuleDao().deleteById(ruleId)
    }

    suspend fun addFreestyleLog(log: FreestyleLogEntity) {
        db.freestyleLogDao().upsert(log)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteFreestyleLog(id: String) {
        db.freestyleLogDao().deleteById(id)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun upsertSemester(semester: SemesterEntity, makeActive: Boolean = false) {
        val existing = db.collegeDao().getSemestersSnapshot()
        val shouldActivate = makeActive || existing.isEmpty() || semester.isActive
        db.collegeDao().upsertSemester(semester.copy(isActive = shouldActivate))
        if (shouldActivate) {
            db.collegeDao().setActiveSemester(semester.id)
        }
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun switchActiveSemester(semesterId: String) {
        db.collegeDao().setActiveSemester(semesterId)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun archiveSemester(semester: SemesterEntity, archived: Boolean) {
        db.collegeDao().upsertSemester(semester.copy(isArchived = archived, isActive = if (archived) false else semester.isActive))
        if (archived && semester.isActive) {
            val next = db.collegeDao().getSemestersSnapshot().firstOrNull { !it.isArchived && it.id != semester.id }
            if (next != null) db.collegeDao().setActiveSemester(next.id)
        }
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun upsertSubject(subject: SubjectEntity) {
        db.collegeDao().upsertSubject(subject)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteSubject(subjectId: String) {
        db.collegeDao().deleteAttendanceForSubject(subjectId)
        db.collegeDao().deleteLecturesForSubject(subjectId)
        db.resultsDao().deleteInternalForSubject(subjectId)
        db.collegeDao().deleteSubject(subjectId)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun upsertLecture(lecture: TimetableLectureEntity) {
        db.collegeDao().upsertLecture(lecture)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteLecture(lectureId: String) {
        db.collegeDao().deleteLecture(lectureId)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    /**
     * Marks or corrects attendance for a specific lecture occurrence without ever creating duplicates.
     * Always appends an audit entry to attendance_history.
     */
    suspend fun markAttendance(
        semesterId: String,
        subjectId: String,
        lectureId: String,
        dateIso: String,
        status: AttendanceStatus,
        reason: String = ""
    ) {
        val now = System.currentTimeMillis()
        val existing = db.collegeDao().findAttendanceRecord(semesterId, lectureId, dateIso)
        val recordId = existing?.id ?: "att_${UUID.randomUUID().toString().take(10)}"
        val previousStatus = existing?.status

        val updated = AttendanceRecordEntity(
            id = recordId,
            semesterId = semesterId,
            subjectId = subjectId,
            lectureId = lectureId,
            dateIso = dateIso,
            status = status.name,
            markedAt = existing?.markedAt ?: now,
            updatedAt = now,
            notes = reason
        )
        db.collegeDao().upsertAttendance(updated)
        val prevLabel = previousStatus?.let { raw ->
            AttendanceStatus.entries.firstOrNull { it.name == raw }?.label ?: raw
        }
        db.collegeDao().insertHistory(
            AttendanceHistoryEntity(
                id = "hist_${UUID.randomUUID().toString().take(10)}",
                attendanceRecordId = recordId,
                semesterId = semesterId,
                subjectId = subjectId,
                dateIso = dateIso,
                previousStatus = previousStatus,
                newStatus = status.name,
                changedAt = now,
                reason = reason.ifBlank {
                    if (prevLabel == null) "Marked ${status.label}"
                    else "Corrected from $prevLabel to ${status.label}"
                }
            )
        )
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun applyCollegeImport(
        payload: ImportedSemesterPayload,
        targetSemester: SemesterEntity?
    ): Triple<Int, Int, Int> {
        val existingSubjects = if (targetSemester != null) {
            db.collegeDao().getSubjectsForSemester(targetSemester.id)
        } else emptyList()
        val existingLectures = if (targetSemester != null) {
            db.collegeDao().getLecturesForSemester(targetSemester.id)
        } else emptyList()
        val existingEvents = db.calendarEventDao().getAllSnapshot()

        val mat = CollegeImportParser.materialize(
            payload = payload,
            targetSemester = targetSemester,
            existingSubjects = existingSubjects,
            existingLectures = existingLectures,
            existingEvents = existingEvents
        )

        mat.semesterToUpsert?.let { upsertSemester(it, makeActive = true) }
        if (mat.subjectsToUpsert.isNotEmpty()) db.collegeDao().upsertSubjects(mat.subjectsToUpsert)
        if (mat.lecturesToInsert.isNotEmpty()) db.collegeDao().upsertLectures(mat.lecturesToInsert)
        if (mat.eventsToInsert.isNotEmpty()) db.calendarEventDao().upsertAll(mat.eventsToInsert)
        // Imported events get their category's default reminders and notifications, like events created in the app.
        for (evt in mat.eventsToInsert) {
            val rules = defaultRulesCopyFor(evt)
            if (rules.isNotEmpty()) db.reminderRuleDao().upsertAll(rules)
            ReminderScheduler.scheduleForEvent(appContext, evt, rules)
        }

        LumaWidgetUpdater.refreshAll(appContext)
        return Triple(mat.subjectsToUpsert.size, mat.lecturesToInsert.size, mat.eventsToInsert.size)
    }

    suspend fun saveReview(review: ReviewEntity) {
        db.reviewDao().upsert(review.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun saveReviews(reviews: List<ReviewEntity>) {
        if (reviews.isNotEmpty()) {
            val now = System.currentTimeMillis()
            db.reviewDao().upsertAll(reviews.map { it.copy(updatedAt = now) })
        }
    }

    suspend fun deleteReview(id: String) {
        db.reviewDao().deleteById(id)
    }

    /**
     * Saves a diary entry and syncs a privacy-safe 'Diary entry' marker to Calendar
     * at the entry's date and time — NEVER copying paragraphs into Calendar or widgets.
     */
    suspend fun saveDiaryEntry(entry: DiaryEntryEntity) {
        val now = System.currentTimeMillis()
        val calendarEventId = entry.linkedCalendarEventId ?: "diary_cal_${entry.id}"
        val persistedEntry = entry.copy(
            linkedCalendarEventId = calendarEventId,
            updatedAt = now
        )
        db.diaryDao().upsert(persistedEntry)

        val existingCal = db.calendarEventDao().getById(calendarEventId)
        val calMarker = CalendarEventEntity(
            id = calendarEventId,
            title = "Diary entry",
            description = "",
            category = EventCategory.DIARY.name,
            dateIso = persistedEntry.dateIso,
            startTimeMinutes = persistedEntry.timeMinutes,
            endTimeMinutes = null,
            location = "",
            isCompleted = false,
            isDeadline = false,
            isRoutine = false,
            createdAt = existingCal?.createdAt ?: now,
            updatedAt = now
        )
        db.calendarEventDao().upsert(calMarker)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteDiaryEntry(entryId: String) {
        val existing = db.diaryDao().getById(entryId)
        val linkedCalId = existing?.linkedCalendarEventId ?: "diary_cal_$entryId"
        db.diaryDao().deleteById(entryId)
        db.calendarEventDao().deleteById(linkedCalId)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun saveDailyMascotState(state: MascotDailyStateEntity) {
        db.mascotStateDao().upsert(state)
    }

    suspend fun syncBytewiseNow(): BytewiseSyncResult = syncManager.reconcileNow()

    fun openBytewiseApp(): Boolean = syncManager.launchBytewiseApp()

    suspend fun exportBackupJson(): String = backupManager.exportJson()

    suspend fun restoreBackupJson(rawJson: String): Result<Int> {
        val res = backupManager.restoreFromJson(rawJson)
        return res.map { bundle ->
            // Restored alarms and event reminders exist only in the database until handed back to the system scheduler.
            bundle.alarms.filter { it.enabled }.forEach { io.github.impostor343.luma.alarms.AlarmScheduler.schedule(appContext, it) }
            val remindersByEvent = bundle.reminders.filter { it.eventId != null }.groupBy { it.eventId!! }
            bundle.events.filter { !it.isCompleted }.forEach { evt ->
                ReminderScheduler.scheduleForEvent(appContext, evt, remindersByEvent[evt.id].orEmpty())
            }
            LumaWidgetUpdater.refreshAll(appContext)
            bundle.events.size + bundle.semesters.size + bundle.lectures.size + bundle.reviews.size +
                bundle.diaryEntries.size + bundle.series.size + bundle.alarms.size
        }
    }

    suspend fun runDataIntegrityCheck(): DataIntegrityReport = backupManager.runIntegrityCheck()

    private suspend fun defaultRulesCopyFor(event: CalendarEventEntity): List<ReminderRuleEntity> {
        val cat = EventCategory.fromNameOrDefault(event.category)
        val own = db.reminderRuleDao().getDefaultsForGroup("CAT_${cat.name}")
        val rules = own.ifEmpty { db.reminderRuleDao().getDefaultsForGroup(cat.reminderGroup.name) }
        return rules.map {
            it.copy(id = "rem_${UUID.randomUUID().toString().take(8)}", eventId = event.id)
        }
    }

    suspend fun getDefaultRemindersForCategory(category: EventCategory): List<ReminderRuleEntity> {
        val own = db.reminderRuleDao().getDefaultsForGroup("CAT_${category.name}")
        val rules = own.ifEmpty { db.reminderRuleDao().getDefaultsForGroup(category.reminderGroup.name) }
        return rules.map {
            it.copy(id = "rem_${UUID.randomUUID().toString().take(8)}")
        }
    }
}
