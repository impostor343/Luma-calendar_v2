package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.BytewiseCompletionEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.FreestyleLogEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.data.model.MainCategory
import java.time.LocalDate
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Converts stored Luma records into ProductivityEngine input for one date.
 * Both the app screen and the mascot widget call this, so they always agree.
 *
 * CATEGORY MAP (base weight before duration and importance)
 *   College lecture ........ ACADEMIC   2
 *   College exam ........... ACADEMIC   4   (deadline-type)
 *   Assignment ............. ACADEMIC   3   (deadline-type)
 *   Deadline ............... DEADLINE   3   (deadline-type)
 *   Personal task .......... PERSONAL   1
 *   Project ................ PERSONAL   3
 *   Custom event ........... PERSONAL   1
 *   Routine ................ HABIT      1
 *   Holiday, movie, series,
 *   book, reading, diary ... not planned work (leisure or reflection), ignored
 *
 * FREESTYLE MAP
 *   Productive: Learning, Reading, Personal
 *   Wasted: Doomscrolling, Did nothing, Social media
 *   Neutral: Movies, Series, Custom (no effect)
 *
 * BYTEWISE: counts each active session once per session ID. Reopened sessions
 * (isActive = false) are not counted, so reversals remove their credit.
 */
object ProductivityInputBuilder {

    private val productiveFreestyle = setOf(
        FreestyleActivityType.LEARNING.name,
        FreestyleActivityType.READING.name,
        FreestyleActivityType.PERSONAL.name
    )
    private val wastedFreestyle = setOf(
        FreestyleActivityType.DOOMSCROLLING.name,
        FreestyleActivityType.DID_NOTHING.name,
        FreestyleActivityType.SOCIAL_MEDIA.name
    )
    private val commitmentCategories = setOf(
        EventCategory.COLLEGE_LECTURE.name,
        EventCategory.COLLEGE_EXAM.name,
        EventCategory.ASSIGNMENT.name,
        EventCategory.DEADLINE.name,
        EventCategory.BYTEWISE.name
    )

    /** Current minute of the day on the device clock (0..1439). */
    fun nowMinuteOfDay(): Int {
        val now = LocalTime.now()
        return now.hour * 60 + now.minute
    }

    /** Working day, holiday and other Event-group entries only label the day. They give no points. */
    fun isDayMarker(category: String): Boolean =
        EventCategory.fromNameOrDefault(category).main == MainCategory.EVENT

    private fun bucketForCategory(category: String): TimeBucket =
        when (EventCategory.fromNameOrDefault(category)) {
            EventCategory.COLLEGE_LECTURE, EventCategory.COLLEGE_EXAM,
            EventCategory.ASSIGNMENT, EventCategory.DEADLINE -> TimeBucket.RESPONSIBILITY
            EventCategory.PERSONAL_TASK, EventCategory.PROJECT, EventCategory.BYTEWISE -> TimeBucket.PRODUCTIVE
            EventCategory.WORKING_DAY, EventCategory.HOLIDAY -> TimeBucket.LEISURE
            else -> TimeBucket.LEISURE
        }

    private fun bucketForFreestyle(type: String): TimeBucket = when (type) {
        in productiveFreestyle -> TimeBucket.PRODUCTIVE
        in wastedFreestyle -> TimeBucket.WASTED
        else -> TimeBucket.LEISURE
    }

    private fun toEventItem(e: CalendarEventEntity, zone: ZoneId): EventItem {
        val category = EventCategory.fromNameOrDefault(e.category)
        return EventItem(
            id = e.id,
            dateIso = e.dateIso,
            bucket = bucketForCategory(e.category),
            startMinute = e.startTimeMinutes,
            endMinute = e.endTimeMinutes,
            completed = e.isCompleted,
            completedDateIso = e.completedAt?.let {
                Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString()
            },
            isCommitment = e.isDeadline || category.name in commitmentCategories,
            excused = io.github.impostor343.luma.reminders.FlashExcuse.isExcused(e.id)
        )
    }

    /** Builds the scoring input for one date (yyyy-MM-dd). Only active Bytewise records count. */
    fun dayRecord(
        dateIso: String,
        todayIso: String,
        nowMinute: Int,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        zone: ZoneId
    ): DayRecord {
        val dayEvents = events
            .filter { it.dateIso == dateIso && !isDayMarker(it.category) }
            .map { toEventItem(it, zone) }
        val sessions = completions
            .filter { it.isActive && it.localDate == dateIso }
            .distinctBy { it.sessionId }
            .size
        val dayFreestyle = freestyle
            .filter { it.dateIso == dateIso }
            .map { FreestyleItem(bucketForFreestyle(it.activityType), it.durationMinutes.coerceAtLeast(0)) }
        return DayRecord(
            dateIso = dateIso,
            todayIso = todayIso,
            nowMinute = nowMinute,
            events = dayEvents,
            freestyle = dayFreestyle,
            bytewiseSessions = sessions
        )
    }

    /** The last LONG_TERM_WINDOW days ending today, oldest first. */
    fun recentDayScores(
        todayIso: String,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        nowMinute: Int = nowMinuteOfDay(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<DayScore> {
        val today = LocalDate.parse(todayIso)
        return (ProductivityEngine.LONG_TERM_WINDOW - 1 downTo 0).map { back ->
            val dateIso = today.minusDays(back.toLong()).toString()
            ProductivityEngine.score(
                dayRecord(dateIso, todayIso, nowMinute, events, freestyle, completions, zone)
            )
        }
    }

    /** Every day from the 1st of today's month through today. Future days are never included. */
    fun monthDayScores(
        todayIso: String,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        nowMinute: Int = nowMinuteOfDay(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<DayScore> {
        val today = LocalDate.parse(todayIso)
        val first = today.withDayOfMonth(1)
        val days = ChronoUnit.DAYS.between(first, today).toInt()
        return (0..days).map { back ->
            val dateIso = first.plusDays(back.toLong()).toString()
            ProductivityEngine.score(
                dayRecord(dateIso, todayIso, nowMinute, events, freestyle, completions, zone)
            )
        }
    }
}
