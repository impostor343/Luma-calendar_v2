package io.github.impostor343.luma.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "calendar_events",
    indices = [Index("dateIso"), Index("category"), Index("semesterId")]
)
data class CalendarEventEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val category: String = "PERSONAL_TASK",
    val dateIso: String, // YYYY-MM-DD
    val startTimeMinutes: Int? = null, // null = all-day
    val endTimeMinutes: Int? = null,
    val location: String = "",
    val isCompleted: Boolean = false,
    val completedAt: Long? = null,
    val isDeadline: Boolean = false,
    val isRoutine: Boolean = false,
    val earlyFinishEnabled: Boolean = false,
    val routineDaysCsv: String = "", // e.g., "1,2,3,4,5"
    val semesterId: String? = null,
    val subjectId: String? = null,
    val colorHexOverride: String? = null,
    @ColumnInfo(defaultValue = "''") val customTag: String = "",
    @ColumnInfo(defaultValue = "0") val snoozeCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "reminder_rules",
    indices = [Index("eventId"), Index("categoryGroup")]
)
data class ReminderRuleEntity(
    @PrimaryKey val id: String,
    val eventId: String? = null, // null => category default rule
    val categoryGroup: String? = null,
    val offsetValue: Int,
    val offsetUnit: String, // MINUTES, HOURS, DAYS
    val offsetMinutes: Int,
    val useNotification: Boolean = true,
    val useFlashInterruption: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true,
    val enabled: Boolean = true,
    val alarmMode: String? = null, // null or NONE, READ_ALOUD, VIBRATE_ONLY, TONE
    val alarmSoundUri: String? = null // system tone URI when alarmMode is TONE
)

@Serializable
@Entity(tableName = "freestyle_logs", indices = [Index("dateIso")])
data class FreestyleLogEntity(
    @PrimaryKey val id: String,
    val activityType: String,
    val title: String,
    val notes: String = "",
    val startedAt: Long,
    val endedAt: Long,
    val durationMinutes: Int,
    val dateIso: String,
    val reviewCreated: Boolean = false
)

@Serializable
@Entity(tableName = "semesters")
data class SemesterEntity(
    @PrimaryKey val id: String,
    val name: String,
    val semesterNumber: Int = 1,
    val startDateIso: String,
    val endDateIso: String,
    val attendanceThresholdPercent: Int = 70,
    val countCancelledInTotal: Boolean = false,
    val isActive: Boolean = false,
    val isArchived: Boolean = false,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "subjects",
    indices = [Index("semesterId")]
)
data class SubjectEntity(
    @PrimaryKey val id: String,
    val semesterId: String,
    val code: String = "",
    val name: String,
    val teacher: String = "",
    val defaultRoom: String = "",
    val defaultBuilding: String = "",
    val colorHex: String = "#6FB1EC",
    val notes: String = "",
    @ColumnInfo(defaultValue = "0") val manualAttended: Int = 0,
    @ColumnInfo(defaultValue = "0") val manualAbsent: Int = 0,
    @ColumnInfo(defaultValue = "0") val manualOverride: Boolean = false,
    @ColumnInfo(defaultValue = "''") val initials: String = "",
    @ColumnInfo(defaultValue = "''") val iconKey: String = "",
    @ColumnInfo(defaultValue = "''") val iconColorHex: String = ""
)

@Serializable
@Entity(
    tableName = "timetable_lectures",
    indices = [Index("semesterId"), Index("subjectId"), Index("dayOfWeek")]
)
data class TimetableLectureEntity(
    @PrimaryKey val id: String,
    val semesterId: String,
    val subjectId: String,
    val dayOfWeek: Int, // 1 = Monday .. 7 = Sunday
    val lectureNumber: Int,
    val startTimeMinutes: Int,
    val endTimeMinutes: Int,
    val room: String = "",
    val building: String = "",
    @ColumnInfo(defaultValue = "''") val floor: String = "",
    @ColumnInfo(defaultValue = "'Lecture'") val tag: String = "Lecture",
    val teacher: String = "",
    val notes: String = ""
)

@Serializable
@Entity(
    tableName = "attendance_records",
    indices = [
        Index(value = ["semesterId", "lectureId", "dateIso"], unique = true),
        Index("semesterId"),
        Index("subjectId"),
        Index("dateIso")
    ]
)
data class AttendanceRecordEntity(
    @PrimaryKey val id: String,
    val semesterId: String,
    val subjectId: String,
    val lectureId: String,
    val dateIso: String, // YYYY-MM-DD
    val status: String, // ATTENDED, ABSENT, CANCELLED, HOLIDAY
    val markedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val notes: String = ""
)

@Serializable
@Entity(
    tableName = "attendance_history",
    indices = [Index("semesterId"), Index("attendanceRecordId")]
)
data class AttendanceHistoryEntity(
    @PrimaryKey val id: String,
    val attendanceRecordId: String,
    val semesterId: String,
    val subjectId: String,
    val dateIso: String,
    val previousStatus: String?,
    val newStatus: String,
    val changedAt: Long = System.currentTimeMillis(),
    val reason: String = ""
)

/**
 * Reviews persist independently: deleting a task/event NEVER deletes its review.
 */
@Serializable
@Entity(tableName = "reviews", indices = [Index("category"), Index("dateIso"), Index("seriesId")])
data class ReviewEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val customCategory: String = "",
    val dateIso: String,
    val rating: Float = 4f,
    val writtenReview: String = "",
    @ColumnInfo(defaultValue = "''") val goodThings: String = "",
    @ColumnInfo(defaultValue = "''") val badThings: String = "",
    val tagsCsv: String = "",
    val description: String = "",
    val coverUri: String? = null,
    @ColumnInfo(defaultValue = "''") val episodeRef: String = "",
    @ColumnInfo(defaultValue = "NULL") val seriesId: String? = null,
    val personalNotes: String = "",
    // Movies & Series specific
    val genre: String = "",
    val emotionalReaction: String = "",
    val favouriteMoments: String = "",
    // Lectures & Study specific
    val understandingRating: Int = 0, // 1..5
    val difficulty: String = "", // Easy, Medium, Hard
    val keyTakeaways: String = "",
    val whatWasLearned: String = "",
    val needsRevision: Boolean = false,
    // Soft reference only (no foreign key cascade delete!)
    val sourceEventId: String? = null,
    val sourceFreestyleId: String? = null,
    @ColumnInfo(defaultValue = "0") val trackCompletion: Boolean = false,
    @ColumnInfo(defaultValue = "1") val isCompleted: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "mascot_daily_states")
data class MascotDailyStateEntity(
    @PrimaryKey val dateIso: String,
    val expression: String,
    val dailyProgressPercent: Int,
    val completedCount: Int,
    val totalCount: Int,
    val deadlineCount: Int,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Read-only local replica of Bytewise completion records.
 * Bytewise (io.github.impostor343.cseroadmap) remains the sole owner of original data.
 */
@Serializable
@Entity(
    tableName = "bytewise_completions",
    indices = [Index("day"), Index("moduleId"), Index("topicId"), Index("isActive")]
)
data class BytewiseCompletionEntity(
    @PrimaryKey val completionId: Long,
    val day: Int,
    val sessionId: String,
    val moduleId: String,
    val moduleName: String,
    val topicId: String,
    val topicName: String,
    val title: String,
    val phase: String,
    val completedAt: String,
    val localDate: String,
    val localTime: String,
    val reopenedAt: String? = null,
    val isActive: Boolean = true,
    val sourceEpoch: String = "",
    val syncedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "bytewise_sync_event_log", indices = [Index("seq")])
data class BytewiseSyncEventLogEntity(
    @PrimaryKey val eventId: String,
    val seq: Long,
    val sourceEpoch: String,
    val eventType: String,
    val completionId: Long,
    val day: Int,
    val receivedAt: Long = System.currentTimeMillis(),
    val status: String
)

@Serializable
@Entity(tableName = "bytewise_sync_meta")
data class BytewiseSyncMetaEntity(
    @PrimaryKey val key: String,
    val value: String
)

/**
 * Read-only local replica of Bytewise planned study lectures synced via offline IPC.
 * Bytewise (io.github.impostor343.cseroadmap) remains the sole owner of the schedule.
 */
@Serializable
@Entity(
    tableName = "bytewise_planned_lectures",
    indices = [Index("scheduledDate"), Index("moduleId"), Index("day"), Index("sessionId")]
)
data class BytewisePlannedLectureEntity(
    @PrimaryKey val planItemId: String,
    val moduleId: String,
    val moduleName: String,
    val scheduledDate: String, // YYYY-MM-DD
    val day: Int,
    val sessionId: String,
    val topicId: String,
    val topicName: String,
    val title: String,
    val phase: String,
    val estimatedTime: String = "",
    val dayFocus: String = "",
    val orderInDay: Int = 0,
    val sessionsInDay: Int = 1,
    val planReason: String = "",
    val planUpdatedAt: String = "",
    val sourceEpoch: String = "",
    val syncedAt: Long = System.currentTimeMillis()
)

/**
 * Local interactive schedule, timing, reminder, and review link for a Bytewise session.
 * Persists across PLANS_UPDATED full snapshots so user-planned start/end times, reminders,
 * and review links are never wiped when Bytewise re-syncs plans.
 */
@Serializable
@Entity(
    tableName = "bytewise_session_links",
    indices = [Index("calendarEventId"), Index("day"), Index("sessionId"), Index("scheduledDate")]
)
data class BytewiseSessionLinkEntity(
    @PrimaryKey val planItemId: String,
    val calendarEventId: String,
    val day: Int,
    val sessionId: String,
    val scheduledDate: String,
    val startTimeMinutes: Int,
    val endTimeMinutes: Int,
    val durationLimitMinutes: Int,
    val remindBeforeMinutes: Int = 15,
    val useNotification: Boolean = true,
    val useFlashStart: Boolean = true,
    val useFlashEnd: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true,
    val alarmMode: String = "READ_ALOUD",
    val alarmSoundUri: String? = null,
    val snoozeMinutes: Int = 5,
    val linkedReviewId: String? = null,
    val userCustomizedTiming: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Outbound two-way sync queue from Luma -> Bytewise.
 * Captures completions, reopens, planned timing updates, and session reviews/notes
 * so Bytewise receives updates immediately (when v2 IPC is available) or pulls them later.
 */
@Serializable
@Entity(
    tableName = "bytewise_outbound_events",
    indices = [Index("syncedToBytewise"), Index("createdAt"), Index("day")]
)
data class BytewiseOutboundEventEntity(
    @PrimaryKey val eventId: String,
    val eventType: String,
    val day: Int,
    val sessionId: String,
    val planItemId: String = "",
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val syncedToBytewise: Boolean = false,
    val syncedAt: Long? = null
)

/**
 * Private timely daily diary entries. Syncs to Calendar strictly as a short
 * 'Diary entry' marker (never exposing full paragraphs on Calendar or widgets).
 */
@Serializable
@Entity(
    tableName = "diary_entries",
    indices = [Index("dateIso")]
)
data class DiaryEntryEntity(
    @PrimaryKey val id: String,
    val dateIso: String, // YYYY-MM-DD
    val timeMinutes: Int, // Minutes from midnight for timely entries
    val title: String = "",
    val body: String,
    val mood: String = "CALM",
    val tagsCsv: String = "",
    val linkedCalendarEventId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val category: String = "PERSONAL" // DiaryCategory name; POWER entries need the Power PIN
)

/** A series with its season/episode counts. seasonEpisodesCsv is episodes per season, e.g. "12,12,10". */
@Serializable
@Entity(tableName = "series")
data class SeriesEntity(
    @PrimaryKey val id: String,
    val title: String,
    val coverText: String,
    val seasonEpisodesCsv: String,
    @ColumnInfo(defaultValue = "NULL") val coverUri: String? = null,
    @ColumnInfo(defaultValue = "''") val description: String = "",
    @ColumnInfo(defaultValue = "''") val genre: String = "",
    @ColumnInfo(defaultValue = "''") val releaseYear: String = ""
)
