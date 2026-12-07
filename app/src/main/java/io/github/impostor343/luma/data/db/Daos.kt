package io.github.impostor343.luma.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CalendarEventDao {
    @Query("SELECT * FROM calendar_events ORDER BY dateIso ASC, COALESCE(startTimeMinutes, -1) ASC, createdAt ASC")
    fun observeAll(): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM calendar_events WHERE dateIso = :dateIso ORDER BY COALESCE(startTimeMinutes, -1) ASC")
    fun observeForDate(dateIso: String): Flow<List<CalendarEventEntity>>

    @Query("SELECT * FROM calendar_events WHERE dateIso >= :startIso AND dateIso <= :endIso ORDER BY dateIso ASC, COALESCE(startTimeMinutes, -1) ASC")
    suspend fun getInRange(startIso: String, endIso: String): List<CalendarEventEntity>

    @Query("SELECT * FROM calendar_events WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CalendarEventEntity?

    @Query("SELECT * FROM calendar_events ORDER BY dateIso ASC, COALESCE(startTimeMinutes, -1) ASC")
    suspend fun getAllSnapshot(): List<CalendarEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(event: CalendarEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(events: List<CalendarEventEntity>)

    @Query("UPDATE calendar_events SET isCompleted = :completed, completedAt = :completedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setCompleted(id: String, completed: Boolean, completedAt: Long?, updatedAt: Long)

    @Query("DELETE FROM calendar_events WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM calendar_events")
    suspend fun clearAll()
}

@Dao
interface ReminderRuleDao {
    @Query("SELECT * FROM reminder_rules ORDER BY offsetMinutes DESC")
    fun observeAll(): Flow<List<ReminderRuleEntity>>

    @Query("SELECT * FROM reminder_rules WHERE eventId = :eventId ORDER BY offsetMinutes DESC")
    fun observeForEvent(eventId: String): Flow<List<ReminderRuleEntity>>

    @Query("SELECT * FROM reminder_rules WHERE eventId = :eventId ORDER BY offsetMinutes DESC")
    suspend fun getForEvent(eventId: String): List<ReminderRuleEntity>

    @Query("SELECT * FROM reminder_rules WHERE eventId IS NULL AND categoryGroup = :categoryGroup ORDER BY offsetMinutes DESC")
    suspend fun getDefaultsForGroup(categoryGroup: String): List<ReminderRuleEntity>

    @Query("SELECT * FROM reminder_rules")
    suspend fun getAllSnapshot(): List<ReminderRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: ReminderRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<ReminderRuleEntity>)

    @Query("DELETE FROM reminder_rules WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM reminder_rules WHERE eventId = :eventId")
    suspend fun deleteForEvent(eventId: String)

    @Query("DELETE FROM reminder_rules")
    suspend fun clearAll()
}

@Dao
interface FreestyleLogDao {
    @Query("SELECT * FROM freestyle_logs ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<FreestyleLogEntity>>

    @Query("SELECT * FROM freestyle_logs ORDER BY startedAt DESC")
    suspend fun getAllSnapshot(): List<FreestyleLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: FreestyleLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(logs: List<FreestyleLogEntity>)

    @Query("DELETE FROM freestyle_logs WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM freestyle_logs")
    suspend fun clearAll()
}

@Dao
interface CollegeDao {
    @Query("SELECT * FROM semesters ORDER BY isArchived ASC, semesterNumber DESC, createdAt DESC")
    fun observeSemesters(): Flow<List<SemesterEntity>>

    @Query("SELECT * FROM semesters ORDER BY isArchived ASC, semesterNumber DESC")
    suspend fun getSemestersSnapshot(): List<SemesterEntity>

    @Query("SELECT * FROM semesters WHERE isActive = 1 AND isArchived = 0 LIMIT 1")
    suspend fun getActiveSemester(): SemesterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSemester(semester: SemesterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSemesters(semesters: List<SemesterEntity>)

    @Query("UPDATE semesters SET isActive = CASE WHEN id = :semesterId THEN 1 ELSE 0 END")
    suspend fun setActiveSemester(semesterId: String)

    @Query("DELETE FROM semesters WHERE id = :semesterId")
    suspend fun deleteSemester(semesterId: String)

    // Subjects
    @Query("SELECT * FROM subjects ORDER BY name ASC")
    fun observeAllSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects WHERE semesterId = :semesterId ORDER BY name ASC")
    suspend fun getSubjectsForSemester(semesterId: String): List<SubjectEntity>

    @Query("SELECT * FROM subjects")
    suspend fun getAllSubjectsSnapshot(): List<SubjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(subject: SubjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjects(subjects: List<SubjectEntity>)

    @Query("DELETE FROM subjects WHERE id = :id")
    suspend fun deleteSubject(id: String)

    // Timetable lectures
    @Query("SELECT * FROM timetable_lectures ORDER BY dayOfWeek ASC, lectureNumber ASC, startTimeMinutes ASC")
    fun observeAllLectures(): Flow<List<TimetableLectureEntity>>

    @Query("SELECT * FROM timetable_lectures WHERE semesterId = :semesterId ORDER BY dayOfWeek ASC, lectureNumber ASC, startTimeMinutes ASC")
    suspend fun getLecturesForSemester(semesterId: String): List<TimetableLectureEntity>

    @Query("SELECT * FROM timetable_lectures WHERE id = :id LIMIT 1")
    suspend fun getLectureById(id: String): TimetableLectureEntity?

    @Query("SELECT * FROM timetable_lectures")
    suspend fun getAllLecturesSnapshot(): List<TimetableLectureEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLecture(lecture: TimetableLectureEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLectures(lectures: List<TimetableLectureEntity>)

    @Query("DELETE FROM timetable_lectures WHERE id = :id")
    suspend fun deleteLecture(id: String)

    @Query("DELETE FROM timetable_lectures WHERE subjectId = :subjectId")
    suspend fun deleteLecturesForSubject(subjectId: String)

    // Attendance records
    @Query("SELECT * FROM attendance_records ORDER BY dateIso DESC, updatedAt DESC")
    fun observeAllAttendance(): Flow<List<AttendanceRecordEntity>>

    @Query("SELECT * FROM attendance_records WHERE semesterId = :semesterId ORDER BY dateIso DESC")
    suspend fun getAttendanceForSemester(semesterId: String): List<AttendanceRecordEntity>

    @Query("SELECT * FROM attendance_records WHERE semesterId = :semesterId AND lectureId = :lectureId AND dateIso = :dateIso LIMIT 1")
    suspend fun findAttendanceRecord(semesterId: String, lectureId: String, dateIso: String): AttendanceRecordEntity?

    @Query("SELECT * FROM attendance_records")
    suspend fun getAllAttendanceSnapshot(): List<AttendanceRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttendance(record: AttendanceRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllAttendance(records: List<AttendanceRecordEntity>)

    @Query("DELETE FROM attendance_records WHERE id = :id")
    suspend fun deleteAttendance(id: String)

    @Query("DELETE FROM attendance_records WHERE subjectId = :subjectId")
    suspend fun deleteAttendanceForSubject(subjectId: String)

    // Attendance history
    @Query("SELECT * FROM attendance_history ORDER BY changedAt DESC")
    fun observeAttendanceHistory(): Flow<List<AttendanceHistoryEntity>>

    @Query("SELECT * FROM attendance_history")
    suspend fun getAllHistorySnapshot(): List<AttendanceHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: AttendanceHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllHistory(entries: List<AttendanceHistoryEntity>)

    @Query("DELETE FROM semesters")
    suspend fun clearSemesters()

    @Query("DELETE FROM subjects")
    suspend fun clearSubjects()

    @Query("DELETE FROM timetable_lectures")
    suspend fun clearLectures()

    @Query("DELETE FROM attendance_records")
    suspend fun clearAttendance()

    @Query("DELETE FROM attendance_history")
    suspend fun clearHistory()
}

@Dao
interface ReviewDao {
    @Query("SELECT * FROM reviews ORDER BY dateIso DESC, createdAt DESC")
    fun observeAll(): Flow<List<ReviewEntity>>

    @Query("SELECT * FROM reviews ORDER BY dateIso DESC, createdAt DESC")
    suspend fun getAllSnapshot(): List<ReviewEntity>

    @Query("SELECT * FROM reviews WHERE sourceEventId = :sourceEventId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getBySourceEventId(sourceEventId: String): ReviewEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(review: ReviewEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(reviews: List<ReviewEntity>)

    @Query("DELETE FROM reviews WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM reviews WHERE category = 'SERIES' AND (episodeRef LIKE :seriesPrefix OR (episodeRef = '' AND title = :legacyTitle))")
    suspend fun deleteEpisodesForSeries(seriesPrefix: String, legacyTitle: String)

    @Query("DELETE FROM reviews")
    suspend fun clearAll()
}

@Dao
interface MascotStateDao {
    @Query("SELECT * FROM mascot_daily_states ORDER BY dateIso DESC LIMIT 30")
    fun observeRecent(): Flow<List<MascotDailyStateEntity>>

    @Query("SELECT * FROM mascot_daily_states WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getForDate(dateIso: String): MascotDailyStateEntity?

    @Query("SELECT * FROM mascot_daily_states")
    suspend fun getAllSnapshot(): List<MascotDailyStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: MascotDailyStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(states: List<MascotDailyStateEntity>)

    @Query("DELETE FROM mascot_daily_states")
    suspend fun clearAll()
}

@Dao
interface BytewiseSyncDao {
    @Query("SELECT * FROM bytewise_completions ORDER BY completedAt DESC, completionId DESC")
    fun observeCompletions(): Flow<List<BytewiseCompletionEntity>>

    @Query("SELECT * FROM bytewise_completions")
    suspend fun getAllCompletionsSnapshot(): List<BytewiseCompletionEntity>

    @Query("SELECT * FROM bytewise_completions WHERE day = :day ORDER BY completedAt DESC, completionId DESC LIMIT 1")
    suspend fun findCompletionByDay(day: Int): BytewiseCompletionEntity?

    @Query("SELECT * FROM bytewise_completions WHERE sessionId = :sessionId ORDER BY completedAt DESC, completionId DESC LIMIT 1")
    suspend fun findCompletionBySessionId(sessionId: String): BytewiseCompletionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompletion(record: BytewiseCompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompletions(records: List<BytewiseCompletionEntity>)

    @Query("DELETE FROM bytewise_completions")
    suspend fun clearCompletions()

    @Query("SELECT * FROM bytewise_sync_event_log WHERE eventId = :eventId LIMIT 1")
    suspend fun findEventById(eventId: String): BytewiseSyncEventLogEntity?

    @Query("SELECT * FROM bytewise_sync_event_log ORDER BY receivedAt DESC LIMIT 50")
    fun observeRecentEvents(): Flow<List<BytewiseSyncEventLogEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEventLog(entry: BytewiseSyncEventLogEntity): Long

    @Query("DELETE FROM bytewise_sync_event_log")
    suspend fun clearEventLog()

    @Query("SELECT * FROM bytewise_sync_meta")
    fun observeMeta(): Flow<List<BytewiseSyncMetaEntity>>

    @Query("SELECT value FROM bytewise_sync_meta WHERE `key` = :key LIMIT 1")
    suspend fun getMetaValue(key: String): String?

    @Query("SELECT * FROM bytewise_sync_meta")
    suspend fun getAllMetaSnapshot(): List<BytewiseSyncMetaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(meta: BytewiseSyncMetaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putAllMeta(items: List<BytewiseSyncMetaEntity>)

    @Transaction
    suspend fun replaceSnapshotAtomically(
        records: List<BytewiseCompletionEntity>,
        epoch: String,
        latestSeq: Long,
        snapshotHash: String,
        syncedAtIso: String
    ) {
        clearCompletions()
        if (records.isNotEmpty()) {
            upsertCompletions(records)
        }
        putMeta(BytewiseSyncMetaEntity("source_epoch", epoch))
        putMeta(BytewiseSyncMetaEntity("last_applied_seq", latestSeq.toString()))
        putMeta(BytewiseSyncMetaEntity("snapshot_hash", snapshotHash))
        putMeta(BytewiseSyncMetaEntity("last_sync_at", syncedAtIso))
        putMeta(BytewiseSyncMetaEntity("last_error", ""))
        putMeta(BytewiseSyncMetaEntity("connection_status", "Synced"))
    }

    @Query("SELECT * FROM bytewise_planned_lectures ORDER BY scheduledDate ASC, orderInDay ASC, day ASC, planItemId ASC")
    fun observePlannedLectures(): Flow<List<BytewisePlannedLectureEntity>>

    @Query("SELECT * FROM bytewise_planned_lectures ORDER BY scheduledDate ASC, orderInDay ASC, day ASC, planItemId ASC")
    suspend fun getAllPlannedLecturesSnapshot(): List<BytewisePlannedLectureEntity>

    @Query("SELECT * FROM bytewise_planned_lectures WHERE scheduledDate >= :startIso AND scheduledDate <= :endIso ORDER BY scheduledDate ASC, orderInDay ASC, day ASC, planItemId ASC")
    suspend fun getPlannedLecturesInRange(startIso: String, endIso: String): List<BytewisePlannedLectureEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlannedLectures(records: List<BytewisePlannedLectureEntity>)

    @Query("DELETE FROM bytewise_planned_lectures")
    suspend fun clearPlannedLectures()

    @Transaction
    suspend fun replacePlannedLecturesAtomically(
        records: List<BytewisePlannedLectureEntity>,
        plansHash: String,
        plansUpdatedAt: String,
        plansReason: String,
        moduleCount: Int,
        epoch: String,
        syncedAtIso: String
    ) {
        clearPlannedLectures()
        if (records.isNotEmpty()) {
            upsertPlannedLectures(records)
        }
        if (epoch.isNotBlank()) {
            putMeta(BytewiseSyncMetaEntity("source_epoch", epoch))
        }
        putMeta(BytewiseSyncMetaEntity("plans_hash", plansHash))
        putMeta(BytewiseSyncMetaEntity("plans_updated_at", plansUpdatedAt))
        putMeta(BytewiseSyncMetaEntity("plans_reason", plansReason))
        putMeta(BytewiseSyncMetaEntity("planned_count", records.size.toString()))
        putMeta(BytewiseSyncMetaEntity("plans_module_count", moduleCount.toString()))
        putMeta(BytewiseSyncMetaEntity("last_sync_at", syncedAtIso))
        putMeta(BytewiseSyncMetaEntity("last_error", ""))
        putMeta(BytewiseSyncMetaEntity("connection_status", "Connected & Synced"))
    }

    // ---- Interactive Session Links ----

    @Query("SELECT * FROM bytewise_session_links ORDER BY scheduledDate ASC, startTimeMinutes ASC")
    fun observeSessionLinks(): Flow<List<BytewiseSessionLinkEntity>>

    @Query("SELECT * FROM bytewise_session_links")
    suspend fun getAllSessionLinksSnapshot(): List<BytewiseSessionLinkEntity>

    @Query("SELECT * FROM bytewise_session_links WHERE planItemId = :planItemId LIMIT 1")
    suspend fun getSessionLinkByPlanId(planItemId: String): BytewiseSessionLinkEntity?

    @Query("SELECT * FROM bytewise_session_links WHERE calendarEventId = :calendarEventId LIMIT 1")
    suspend fun getSessionLinkByEventId(calendarEventId: String): BytewiseSessionLinkEntity?

    @Query("SELECT * FROM bytewise_session_links WHERE day = :day")
    suspend fun getSessionLinksForDay(day: Int): List<BytewiseSessionLinkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessionLink(link: BytewiseSessionLinkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessionLinks(links: List<BytewiseSessionLinkEntity>)

    @Query("DELETE FROM bytewise_session_links WHERE planItemId = :planItemId")
    suspend fun deleteSessionLink(planItemId: String)

    // ---- Outbound Two-Way Sync Queue (Luma -> Bytewise) ----

    @Query("SELECT * FROM bytewise_outbound_events ORDER BY createdAt DESC LIMIT 100")
    fun observeOutboundEvents(): Flow<List<BytewiseOutboundEventEntity>>

    @Query("SELECT * FROM bytewise_outbound_events WHERE syncedToBytewise = 0 ORDER BY createdAt ASC")
    suspend fun getPendingOutboundEvents(): List<BytewiseOutboundEventEntity>

    @Query("SELECT * FROM bytewise_outbound_events ORDER BY createdAt ASC")
    suspend fun getAllOutboundEventsSnapshot(): List<BytewiseOutboundEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutboundEvent(event: BytewiseOutboundEventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutboundEvents(events: List<BytewiseOutboundEventEntity>)

    @Query("UPDATE bytewise_outbound_events SET syncedToBytewise = 1, syncedAt = :syncedAt WHERE eventId = :eventId")
    suspend fun markOutboundSynced(eventId: String, syncedAt: Long)

    @Query("UPDATE bytewise_outbound_events SET syncedToBytewise = 1, syncedAt = :syncedAt WHERE eventId IN (:eventIds)")
    suspend fun markOutboundEventsSynced(eventIds: List<String>, syncedAt: Long)
}

@Dao
interface DiaryDao {
    @Query("SELECT * FROM diary_entries ORDER BY dateIso DESC, timeMinutes DESC, createdAt DESC")
    fun observeAll(): Flow<List<DiaryEntryEntity>>

    @Query("SELECT * FROM diary_entries ORDER BY dateIso DESC, timeMinutes DESC, createdAt DESC")
    suspend fun getAllSnapshot(): List<DiaryEntryEntity>

    @Query("SELECT * FROM diary_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DiaryEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: DiaryEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<DiaryEntryEntity>)

    @Query("DELETE FROM diary_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM diary_entries")
    suspend fun clearAll()
}

@Dao
interface SeriesDao {
    @Query("SELECT * FROM series ORDER BY title")
    fun observeAll(): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SeriesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(series: SeriesEntity)

    @Query("SELECT * FROM series")
    suspend fun getAllSnapshot(): List<SeriesEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(series: List<SeriesEntity>)

    @Query("DELETE FROM series WHERE id = :id")
    suspend fun deleteById(id: String)
}
