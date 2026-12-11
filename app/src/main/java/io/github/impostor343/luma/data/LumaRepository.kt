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
import io.github.impostor343.luma.reminders.PostLectureAttendanceManager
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
    val bytewiseSessionLinksFlow: Flow<List<BytewiseSessionLinkEntity>> = db.bytewiseSyncDao().observeSessionLinks()
    val bytewiseOutboundEventsFlow: Flow<List<BytewiseOutboundEventEntity>> = db.bytewiseSyncDao().observeOutboundEvents()
    val mascotStatesFlow: Flow<List<MascotDailyStateEntity>> = db.mascotStateDao().observeRecent()
    val mascotAlarmFlow = combine(db.mascotStateDao().observeRecent(), db.alarmDao().observeOutcomes()) { m, o -> m to o }
    val bytewiseSyncEventsFlow: Flow<List<BytewiseSyncEventLogEntity>> = db.bytewiseSyncDao().observeRecentEvents()
    val subjectChaptersFlow: Flow<List<SubjectChapterEntity>> = db.studyVaultDao().observeAllChapters()
    val chapterMaterialsFlow: Flow<List<ChapterMaterialEntity>> = db.studyVaultDao().observeAllMaterials()
    val subjectQuestionsFlow: Flow<List<SubjectQuestionEntity>> = db.studyVaultDao().observeAllQuestions()
    val revisionSessionsFlow: Flow<List<RevisionSessionEntity>> = db.studyVaultDao().observeAllRevisionSessions()
    val personalTopListsFlow: Flow<List<PersonalTopListEntity>> = db.personalTopListDao().observeAllLists()
    val personalTopListItemsFlow: Flow<List<PersonalTopListItemEntity>> = db.personalTopListDao().observeAllItems()
    val examPlansFlow: Flow<List<ExamPlanEntity>> = db.examPlanDao().observeAllPlans()
    val examPlanItemsFlow: Flow<List<ExamPlanItemEntity>> = db.examPlanDao().observeAllItems()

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
            // Ensure Bytewise Sessions default rule exists on upgrades from earlier DB versions.
            if (existing.none { it.categoryGroup == ReminderCategoryGroup.BYTEWISE_SESSIONS.name }) {
                db.reminderRuleDao().upsert(
                    ReminderRuleEntity(
                        id = "def_bytewise_sessions",
                        eventId = null,
                        categoryGroup = ReminderCategoryGroup.BYTEWISE_SESSIONS.name,
                        offsetValue = ReminderCategoryGroup.BYTEWISE_SESSIONS.defaultOffsetMinutes,
                        offsetUnit = ReminderUnit.MINUTES.name,
                        offsetMinutes = ReminderCategoryGroup.BYTEWISE_SESSIONS.defaultOffsetMinutes,
                        useNotification = true,
                        useFlashInterruption = true,
                        alarmMode = io.github.impostor343.luma.reminders.AlarmPlayer.MODE_READ_ALOUD
                    )
                )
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
                useFlashInterruption = group == ReminderCategoryGroup.PERSONAL_TASKS ||
                    group == ReminderCategoryGroup.DEADLINES ||
                    group == ReminderCategoryGroup.BYTEWISE_SESSIONS,
                alarmMode = if (group == ReminderCategoryGroup.BYTEWISE_SESSIONS) {
                    io.github.impostor343.luma.reminders.AlarmPlayer.MODE_READ_ALOUD
                } else {
                    io.github.impostor343.luma.reminders.AlarmPlayer.MODE_NONE
                }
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

        val now = System.currentTimeMillis()
        db.calendarEventDao().upsert(event.copy(updatedAt = now))
        db.reminderRuleDao().deleteForEvent(event.id)
        val linkedRules = reminders.map { it.copy(eventId = event.id) }
        if (linkedRules.isNotEmpty()) {
            db.reminderRuleDao().upsertAll(linkedRules)
        }
        val bwLink = db.bytewiseSyncDao().getSessionLinkByEventId(event.id)
        if (bwLink != null && event.startTimeMinutes != null) {
            val safeEnd = (event.endTimeMinutes ?: (event.startTimeMinutes + bwLink.durationLimitMinutes))
                .coerceIn(event.startTimeMinutes + 15, 24 * 60 - 1)
            db.bytewiseSyncDao().upsertSessionLink(
                bwLink.copy(
                    scheduledDate = event.dateIso,
                    startTimeMinutes = event.startTimeMinutes,
                    endTimeMinutes = safeEnd,
                    durationLimitMinutes = (safeEnd - event.startTimeMinutes).coerceAtLeast(15),
                    userCustomizedTiming = true,
                    updatedAt = now
                )
            )
        }
        // Task-end confirmation is independent of optional start-reminder rules.
        ReminderScheduler.scheduleForEvent(
            context = appContext,
            event = event,
            rules = linkedRules,
            useFlashEnd = bwLink?.useFlashEnd ?: true,
            snoozeMinutes = bwLink?.snoozeMinutes ?: io.github.impostor343.luma.domain.SnoozePolicy.DEFAULT_SNOOZE_MINUTES
        )
        LumaWidgetUpdater.refreshAll(appContext)
    }

    /**
     * Updates an event's start/end time directly (e.g. from Day view drag handles),
     * keeping Bytewise session links and system reminders synchronized.
     */
    suspend fun rescheduleEventTime(eventId: String, newStartMinutes: Int, newEndMinutes: Int) {
        val evt = db.calendarEventDao().getById(eventId) ?: return
        val safeStart = newStartMinutes.coerceIn(0, 23 * 60 + 45)
        val safeEnd = newEndMinutes.coerceIn(safeStart + 15, 24 * 60 - 1)
        val bwLink = db.bytewiseSyncDao().getSessionLinkByEventId(eventId)
        if (bwLink != null) {
            val plan = db.bytewiseSyncDao().getAllPlannedLecturesSnapshot().firstOrNull { it.planItemId == bwLink.planItemId }
            syncManager.saveBytewiseSessionPlan(
                planItemId = bwLink.planItemId,
                day = bwLink.day,
                sessionId = bwLink.sessionId,
                title = plan?.title ?: evt.title,
                moduleName = plan?.moduleName.orEmpty(),
                topicName = plan?.topicName.orEmpty(),
                phase = plan?.phase.orEmpty(),
                dayFocus = plan?.dayFocus.orEmpty(),
                dateIso = evt.dateIso,
                startTimeMinutes = safeStart,
                endTimeMinutes = safeEnd,
                remindBeforeMinutes = bwLink.remindBeforeMinutes,
                useNotification = bwLink.useNotification,
                useFlashStart = bwLink.useFlashStart,
                useFlashEnd = bwLink.useFlashEnd,
                soundEnabled = bwLink.soundEnabled,
                vibrateEnabled = bwLink.vibrateEnabled,
                alarmMode = bwLink.alarmMode,
                alarmSoundUri = bwLink.alarmSoundUri,
                snoozeMinutes = bwLink.snoozeMinutes,
                isCompleted = evt.isCompleted
            )
            return
        }
        val updated = evt.copy(
            startTimeMinutes = safeStart,
            endTimeMinutes = safeEnd,
            updatedAt = System.currentTimeMillis()
        )
        val rules = db.reminderRuleDao().getForEvent(eventId)
        ReminderScheduler.cancelForEvent(appContext, eventId, rules)
        db.calendarEventDao().upsert(updated)
        if (!updated.isCompleted) {
            ReminderScheduler.scheduleForEvent(appContext, updated, rules)
        }
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun toggleEventCompleted(event: CalendarEventEntity, completed: Boolean) {
        val bwLink = db.bytewiseSyncDao().getSessionLinkByEventId(event.id)
        if (bwLink != null || event.category == EventCategory.BYTEWISE.name || event.id.startsWith("bw_plan_")) {
            if (bwLink != null) {
                syncManager.recordLumaCompletionForEvent(event.id, completed)
                return
            }
        }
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
        PostLectureAttendanceManager.rescheduleAll(appContext)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun switchActiveSemester(semesterId: String) {
        db.collegeDao().setActiveSemester(semesterId)
        PostLectureAttendanceManager.rescheduleAll(appContext)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun archiveSemester(semester: SemesterEntity, archived: Boolean) {
        db.collegeDao().upsertSemester(semester.copy(isArchived = archived, isActive = if (archived) false else semester.isActive))
        if (archived && semester.isActive) {
            val next = db.collegeDao().getSemestersSnapshot().firstOrNull { !it.isArchived && it.id != semester.id }
            if (next != null) db.collegeDao().setActiveSemester(next.id)
        }
        PostLectureAttendanceManager.rescheduleAll(appContext)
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
        db.studyVaultDao().deleteChaptersForSubject(subjectId)
        db.studyVaultDao().deleteMaterialsForSubject(subjectId)
        db.studyVaultDao().deleteQuestionsForSubject(subjectId)
        db.collegeDao().deleteSubject(subjectId)
        PostLectureAttendanceManager.rescheduleAll(appContext)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun upsertLecture(lecture: TimetableLectureEntity) {
        db.collegeDao().upsertLecture(lecture)
        PostLectureAttendanceManager.rescheduleAll(appContext)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteLecture(lectureId: String) {
        db.collegeDao().deleteLecture(lectureId)
        PostLectureAttendanceManager.cancelLectureAlarm(appContext, lectureId)
        PostLectureAttendanceManager.rescheduleAll(appContext)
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
        PostLectureAttendanceManager.dismissNotification(appContext, lectureId, dateIso)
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

        PostLectureAttendanceManager.rescheduleAll(appContext)
        LumaWidgetUpdater.refreshAll(appContext)
        return Triple(mat.subjectsToUpsert.size, mat.lecturesToInsert.size, mat.eventsToInsert.size)
    }

    suspend fun saveReview(review: ReviewEntity) {
        val persisted = review.copy(updatedAt = System.currentTimeMillis())
        db.reviewDao().upsert(persisted)
        val isBytewise = persisted.category == io.github.impostor343.luma.data.model.ReviewCategory.BYTEWISE.name ||
            persisted.sourceEventId?.startsWith("bw_plan_") == true
        if (isBytewise) {
            val link = persisted.sourceEventId?.let { db.bytewiseSyncDao().getSessionLinkByEventId(it) }
            val planItemId = link?.planItemId
                ?: persisted.sourceEventId?.removePrefix("bw_plan_").orEmpty().ifBlank { "manual:${persisted.id}" }
            val day = link?.day ?: Regex("""Day\s+(\d+)""", RegexOption.IGNORE_CASE)
                .find(persisted.title)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val sessionId = link?.sessionId.orEmpty()
                .ifBlank { if (day > 0) "D${day.toString().padStart(4, '0')}" else "" }
            syncManager.recordBytewiseSessionReview(
                planItemId = planItemId,
                day = day,
                sessionId = sessionId,
                review = persisted
            )
        }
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

    suspend fun saveBytewiseSessionPlan(
        planItemId: String,
        day: Int,
        sessionId: String,
        title: String,
        moduleName: String,
        topicName: String,
        phase: String,
        dayFocus: String,
        dateIso: String,
        startTimeMinutes: Int,
        endTimeMinutes: Int,
        remindBeforeMinutes: Int,
        useNotification: Boolean,
        useFlashStart: Boolean,
        useFlashEnd: Boolean,
        soundEnabled: Boolean,
        vibrateEnabled: Boolean,
        alarmMode: String,
        alarmSoundUri: String?,
        snoozeMinutes: Int,
        isCompleted: Boolean
    ): BytewiseSessionLinkEntity = syncManager.saveBytewiseSessionPlan(
        planItemId = planItemId,
        day = day,
        sessionId = sessionId,
        title = title,
        moduleName = moduleName,
        topicName = topicName,
        phase = phase,
        dayFocus = dayFocus,
        dateIso = dateIso,
        startTimeMinutes = startTimeMinutes,
        endTimeMinutes = endTimeMinutes,
        remindBeforeMinutes = remindBeforeMinutes,
        useNotification = useNotification,
        useFlashStart = useFlashStart,
        useFlashEnd = useFlashEnd,
        soundEnabled = soundEnabled,
        vibrateEnabled = vibrateEnabled,
        alarmMode = alarmMode,
        alarmSoundUri = alarmSoundUri,
        snoozeMinutes = snoozeMinutes,
        isCompleted = isCompleted
    )

    suspend fun setBytewiseSessionCompleted(
        planItemId: String,
        day: Int,
        sessionId: String,
        title: String,
        moduleId: String = "",
        moduleName: String = "",
        topicId: String = "",
        topicName: String = "",
        phase: String = "",
        completed: Boolean
    ) = syncManager.setBytewiseSessionCompleted(
        planItemId = planItemId,
        day = day,
        sessionId = sessionId,
        title = title,
        moduleId = moduleId,
        moduleName = moduleName,
        topicId = topicId,
        topicName = topicName,
        phase = phase,
        completed = completed
    )

    suspend fun recordBytewiseMissedForEvent(eventId: String) =
        syncManager.recordLumaMissedForEvent(eventId)

    suspend fun applyBytewiseDefaultsToUpcoming() {
        syncManager.materializePlannedLecturesToSchedule(forceApplyDefaultsToUpcomingUncustomized = true)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun exportBackupJson(): String = backupManager.exportJson()

    suspend fun restoreBackupJson(rawJson: String): Result<Int> {
        val res = backupManager.restoreFromJson(rawJson)
        return res.map { bundle ->
            // Restored alarms and event reminders exist only in the database until handed back to the system scheduler.
            bundle.alarms.filter { it.enabled }.forEach { io.github.impostor343.luma.alarms.AlarmScheduler.schedule(appContext, it) }
            val remindersByEvent = bundle.reminders.filter { it.eventId != null }.groupBy { it.eventId!! }
            val linksByEvent = bundle.bytewiseSessionLinks.associateBy { it.calendarEventId }
            bundle.events.filter { !it.isCompleted }.forEach { evt ->
                val link = linksByEvent[evt.id]
                ReminderScheduler.scheduleForEvent(
                    context = appContext,
                    event = evt,
                    rules = remindersByEvent[evt.id].orEmpty(),
                    useFlashEnd = link?.useFlashEnd ?: true,
                    snoozeMinutes = link?.snoozeMinutes ?: 10
                )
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

    // ---- Manual Subject-Wise Attendance ----

    suspend fun updateSubjectManualAttendance(
        subject: SubjectEntity,
        manualAttended: Int,
        manualAbsent: Int,
        manualOverride: Boolean
    ) {
        val updated = subject.copy(
            manualAttended = manualAttended.coerceAtLeast(0),
            manualAbsent = manualAbsent.coerceAtLeast(0),
            manualOverride = manualOverride
        )
        db.collegeDao().upsertSubject(updated)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    // ---- Subject Study Vault (Chapters, PDFs/Materials, Question Bank, Revision Sessions) ----

    suspend fun saveSubjectChapter(chapter: SubjectChapterEntity) {
        db.studyVaultDao().upsertChapter(chapter.copy(updatedAt = System.currentTimeMillis()))
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteSubjectChapter(chapterId: String) {
        db.studyVaultDao().deleteMaterialsForChapter(chapterId)
        db.studyVaultDao().clearChapterFromQuestions(chapterId)
        db.studyVaultDao().deleteChapter(chapterId)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun saveChapterMaterial(material: ChapterMaterialEntity) {
        db.studyVaultDao().upsertMaterial(material)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun saveChapterMaterials(materials: List<ChapterMaterialEntity>) {
        if (materials.isEmpty()) return
        db.studyVaultDao().upsertMaterials(materials)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteChapterMaterial(materialId: String) {
        db.studyVaultDao().deleteMaterial(materialId)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun saveSubjectQuestion(question: SubjectQuestionEntity) {
        db.studyVaultDao().upsertQuestion(question.copy(updatedAt = System.currentTimeMillis()))
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun importQuestionBank(
        newChapters: List<SubjectChapterEntity>,
        questions: List<SubjectQuestionEntity>
    ) {
        val now = System.currentTimeMillis()
        if (newChapters.isNotEmpty()) {
            db.studyVaultDao().upsertChapters(newChapters.map { it.copy(updatedAt = now) })
        }
        if (questions.isNotEmpty()) {
            db.studyVaultDao().upsertQuestions(questions.map { it.copy(updatedAt = now) })
        }
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteSubjectQuestion(questionId: String) {
        db.studyVaultDao().deleteQuestion(questionId)
        LumaWidgetUpdater.refreshAll(appContext)
    }

    suspend fun logRevisionSession(
        subjectId: String?,
        examEventId: String?,
        chapterId: String?,
        durationMinutes: Int,
        dateIso: String,
        alsoLogFreestyleStudy: Boolean = true,
        sessionTitle: String = "Exam Revision"
    ) {
        val mins = durationMinutes.coerceAtLeast(1)
        val now = System.currentTimeMillis()
        db.studyVaultDao().upsertRevisionSession(
            RevisionSessionEntity(
                id = "rev_sess_${UUID.randomUUID().toString().take(10)}",
                subjectId = subjectId,
                examEventId = examEventId,
                chapterId = chapterId,
                durationMinutes = mins,
                dateIso = dateIso,
                completedAt = now
            )
        )
        if (alsoLogFreestyleStudy) {
            db.freestyleLogDao().upsert(
                FreestyleLogEntity(
                    id = "free_rev_${UUID.randomUUID().toString().take(8)}",
                    activityType = io.github.impostor343.luma.data.model.FreestyleActivityType.LEARNING.name,
                    title = sessionTitle,
                    notes = "Logged via Exam Revision Mode",
                    startedAt = now - mins * 60_000L,
                    endedAt = now,
                    durationMinutes = mins,
                    dateIso = dateIso
                )
            )
        }
        LumaWidgetUpdater.refreshAll(appContext)
    }

    // ---- Personal Top Lists (Reviews) ----

    suspend fun savePersonalTopList(list: PersonalTopListEntity) {
        db.personalTopListDao().upsertList(list.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deletePersonalTopList(listId: String) {
        db.personalTopListDao().deleteItemsForList(listId)
        db.personalTopListDao().deleteList(listId)
    }

    suspend fun savePersonalTopListItem(item: PersonalTopListItemEntity) {
        db.personalTopListDao().upsertItem(item)
    }

    suspend fun deletePersonalTopListItem(itemId: String) {
        db.personalTopListDao().deleteItem(itemId)
    }

    suspend fun reorderPersonalTopListItems(listId: String, orderedIds: List<String>) {
        val current = db.personalTopListDao().getItemsForListSnapshot(listId).associateBy { it.id }
        val updated = orderedIds.mapIndexedNotNull { idx, id ->
            current[id]?.copy(rankOrder = idx + 1)
        }
        if (updated.isNotEmpty()) {
            db.personalTopListDao().upsertItems(updated)
        }
    }

    // ---- Exam Planner (Checklists of Chapters & Practice/Revision Topics) ----

    suspend fun saveExamPlan(plan: ExamPlanEntity, initialItems: List<ExamPlanItemEntity>? = null) {
        val now = System.currentTimeMillis()
        db.examPlanDao().upsertPlan(plan.copy(updatedAt = now))
        if (!initialItems.isNullOrEmpty()) {
            db.examPlanDao().upsertItems(initialItems.map { it.copy(planId = plan.id, updatedAt = now) })
        }
    }

    suspend fun deleteExamPlan(planId: String) {
        db.examPlanDao().deleteItemsForPlan(planId)
        db.examPlanDao().deletePlan(planId)
    }

    suspend fun saveExamPlanItem(item: ExamPlanItemEntity) {
        db.examPlanDao().upsertItem(item.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun saveExamPlanItems(items: List<ExamPlanItemEntity>) {
        if (items.isNotEmpty()) {
            val now = System.currentTimeMillis()
            db.examPlanDao().upsertItems(items.map { it.copy(updatedAt = now) })
        }
    }

    suspend fun deleteExamPlanItem(itemId: String) {
        db.examPlanDao().deleteItem(itemId)
    }

    suspend fun setAllExamPlanItemsChecked(planId: String, checked: Boolean) {
        db.examPlanDao().setAllCheckedForPlan(planId, checked, System.currentTimeMillis())
    }
}
