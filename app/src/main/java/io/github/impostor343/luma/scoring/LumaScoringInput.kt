package io.github.impostor343.luma.scoring

import io.github.impostor343.luma.data.db.BytewiseCompletionEntity
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.FreestyleLogEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.sync.BytewisePlansParser
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One sleep. wakeMs is null while the user is still asleep. */
data class SleepRecord(val startMs: Long, val wakeMs: Long?)

/** One month's wrap. */
data class MonthWrap(
    val yearMonth: String,
    val percent: Int?,
    val daysScored: Int,
    /** Points by source for the whole month. */
    val pointsBySource: Map<String, Double>,
    val bestDay: DayScore?,
    val worstDay: DayScore?,
    val daysAtOrAbove70: Int,
    val suggestions: List<String>
)

/**
 * Turns stored records into scoring items. Every value is per hour (see PointRules).
 *
 * Only records that earn points are scored. Event, Reminder and Diary records are stored and shown,
 * but they never count, including for blank hours.
 *
 * Blank hour: a full waking hour with no scored record and no freestyle, Bytewise or planned record.
 * Each blank hour costs PointRules.BLANK_POINTS_PER_HOUR. Hours during sleep are not blank.
 */
object LumaScoringInput {
    private const val DEFAULT_BLOCK_MINUTES = 30
    private const val BYTEWISE_SOURCE = "Bytewise (unplanned)"
    private const val BYTEWISE_MISSED_SOURCE = "Missed Bytewise"
    private const val SKIPPED_SOURCE = "Skipped plan"
    private const val OVERSLEEP_SOURCE = "Oversleep"
    private const val BLANK_SOURCE = "Blank time"
    private const val HOUR_MS = 3_600_000L

    private val plannedRates: Map<EventCategory, Double> get() = PointRules.planned

    /** True for records that earn points. */
    fun countsForProgress(categoryName: String): Boolean =
        plannedRates.containsKey(EventCategory.fromNameOrDefault(categoryName))

    /** Minutes of the sleep in progress, or null when no sleep is active. */
    fun sleepMinutes(sleeps: List<SleepRecord>, nowMs: Long): Int? {
        val active = sleeps.firstOrNull { it.wakeMs == null } ?: return null
        return ((nowMs - active.startMs) / 60_000L).toInt().coerceAtLeast(0)
    }

    /** Wake-up time for each date: the first wake-up of that day. */
    fun wakeUpTimes(sleeps: List<SleepRecord>, zone: ZoneId): Map<String, Long> {
        val result = mutableMapOf<String, Long>()
        sleeps.mapNotNull { it.wakeMs }.sorted().forEach { wake ->
            val date = Instant.ofEpochMilli(wake).atZone(zone).toLocalDate().toString()
            if (!result.containsKey(date)) result[date] = wake
        }
        return result
    }

    /** Sleep intervals of one day, as [start, end) minutes from midnight. Sleep still running counts up to now. */
    private fun sleepIntervals(
        dateIso: String,
        sleeps: List<SleepRecord>,
        zone: ZoneId,
        nowMs: Long
    ): List<Pair<Int, Int>> {
        val day = LocalDate.parse(dateIso)
        val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return sleeps.mapNotNull { s ->
            val end = s.wakeMs ?: nowMs
            val from = max(s.startMs, dayStart)
            val to = min(end, dayEnd)
            if (to <= from) {
                null
            } else {
                (((from - dayStart) / 60_000L).toInt()) to (((to - dayStart) / 60_000L).toInt())
            }
        }
    }

    /** Oversleep penalty for each full hour after the 8-hour limit, until the user wakes up. */
    private fun oversleepItems(
        dateIso: String,
        sleeps: List<SleepRecord>,
        nowMs: Long,
        zone: ZoneId
    ): List<ScoreItem> {
        val items = mutableListOf<ScoreItem>()
        val limitMs = LumaScoring.SLEEP_LIMIT_MINUTES * 60_000L
        sleeps.forEach { s ->
            val endMs = s.wakeMs ?: nowMs
            var k = 1L
            while (s.startMs + limitMs + k * HOUR_MS <= endMs) {
                val (date, minute) = localDateAndMinute(s.startMs + limitMs + k * HOUR_MS, zone)
                if (date == dateIso) {
                    items += ScoreItem(
                        minute, minute + 60, PointRules.OVERSLEEP_POINTS_PER_HOUR,
                        OVERSLEEP_SOURCE, appliesWhileAsleep = true
                    )
                }
                k++
            }
        }
        return items
    }

    /** Scores one calendar day from the stored records. Null for future days. */
    fun dayScore(
        dateIso: String,
        todayIso: String,
        nowMinute: Int,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        zone: ZoneId,
        sleeps: List<SleepRecord> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
        plannedLectures: List<BytewisePlannedLectureEntity> = emptyList()
    ): DayScore? {
        val intervals = sleepIntervals(dateIso, sleeps, zone, nowMs)
        val items = itemsFor(dateIso, todayIso, nowMinute, events, freestyle, completions, zone, plannedLectures) +
            oversleepItems(dateIso, sleeps, nowMs, zone) +
            blankHourItems(dateIso, todayIso, nowMinute, events, freestyle, completions, zone, intervals)
        return LumaScoring.scoreDay(dateIso, items, todayIso, nowMinute, intervals)
    }

    private fun itemsFor(
        dateIso: String,
        todayIso: String,
        nowMinute: Int,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        zone: ZoneId,
        plannedLectures: List<BytewisePlannedLectureEntity> = emptyList()
    ): List<ScoreItem> {
        val now = if (dateIso == todayIso) nowMinute else LumaScoring.MINUTES_PER_DAY
        val items = mutableListOf<ScoreItem>()
        val dayEvents = events.filter { it.dateIso == dateIso }
        val eventIdsOnDay = dayEvents.map { it.id }.toSet()
        var completedBytewiseEventCount = 0

        dayEvents.forEach { e ->
            val category = EventCategory.fromNameOrDefault(e.category)
            val rate = plannedRates[category] ?: return@forEach   // Event, Reminder, Diary: no points
            val start = e.startTimeMinutes ?: return@forEach
            val end = e.endTimeMinutes?.takeIf { it > start } ?: (start + DEFAULT_BLOCK_MINUTES)
            if (e.isCompleted) {
                if (category == EventCategory.BYTEWISE) completedBytewiseEventCount++
                items += ScoreItem(start, end, rate, "Planned: ${category.label}")
            } else if (end <= now) {
                if (category == EventCategory.BYTEWISE) {
                    // Missing a planned Bytewise session always deducts flat -5 points (configurable).
                    val durationMins = (end - start).coerceAtLeast(1)
                    val hourlyPenalty = PointRules.BYTEWISE_MISSED_POINTS * 60.0 / durationMins.toDouble()
                    items += ScoreItem(start, end, hourlyPenalty, BYTEWISE_MISSED_SOURCE)
                } else {
                    items += ScoreItem(start, end, PointRules.SKIPPED_POINTS_PER_HOUR, SKIPPED_SOURCE)
                }
            }
        }

        // Also apply flat -5 deduction for past-due planned Bytewise lectures that were not scheduled as timed events and not completed.
        if (plannedLectures.isNotEmpty() && dateIso < todayIso) {
            val activeCompletions = completions.filter { it.isActive }
            val activeDays = activeCompletions.map { it.day }.toSet()
            val activeSessionIds = activeCompletions.mapNotNull { it.sessionId.ifBlank { null } }.toSet()
            plannedLectures
                .filter { it.scheduledDate == dateIso }
                .forEach { plan ->
                    val linkedEventId = "bw_plan_${plan.planItemId}"
                    if (linkedEventId in eventIdsOnDay) return@forEach
                    if (!BytewisePlansParser.isCompleted(plan, activeDays, activeSessionIds)) {
                        // Deduct exact BYTEWISE_MISSED_POINTS (-5.0) in the final waking hour of that past day.
                        items += ScoreItem(23 * 60, 24 * 60, PointRules.BYTEWISE_MISSED_POINTS, BYTEWISE_MISSED_SOURCE)
                    }
                }
        }

        freestyle.filter { it.dateIso == dateIso }.forEach { f ->
            val (source, rate) = PointRules.unplanned(f.activityType)
            val started = Instant.ofEpochMilli(f.startedAt).atZone(zone)
            val s = started.hour * 60 + started.minute
            items += ScoreItem(s, s + f.durationMinutes.coerceAtLeast(0), rate, source)
        }

        // Deduplicate completions already scored via completed planned BYTEWISE events on the same day.
        var skippedForPlanned = 0
        completions
            .filter { it.isActive && it.localDate == dateIso }
            .distinctBy { it.sessionId.ifBlank { "day_${it.day}" } }
            .forEach { c ->
                if (skippedForPlanned < completedBytewiseEventCount) {
                    skippedForPlanned++
                    return@forEach
                }
                val s = parseMinute(c.localTime) ?: return@forEach
                items += ScoreItem(s, s + DEFAULT_BLOCK_MINUTES, PointRules.BYTEWISE_POINTS_PER_HOUR, BYTEWISE_SOURCE)
            }

        return items
    }

    /**
     * One penalty per full waking hour with no scored record covering it.
     * Only scored records count, so a reminder or diary entry does not stop an hour being blank.
     */
    private fun blankHourItems(
        dateIso: String,
        todayIso: String,
        nowMinute: Int,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        zone: ZoneId,
        sleeps: List<Pair<Int, Int>>
    ): List<ScoreItem> {
        val now = if (dateIso == todayIso) nowMinute else LumaScoring.MINUTES_PER_DAY
        val covered = BooleanArray(LumaScoring.MINUTES_PER_DAY)
        fun mark(start: Int, end: Int) {
            for (m in start.coerceAtLeast(0) until end.coerceAtMost(LumaScoring.MINUTES_PER_DAY)) covered[m] = true
        }
        events.filter { it.dateIso == dateIso && countsForProgress(it.category) }.forEach { e ->
            val s = e.startTimeMinutes ?: return@forEach
            mark(s, e.endTimeMinutes?.takeIf { it > s } ?: (s + DEFAULT_BLOCK_MINUTES))
        }
        freestyle.filter { it.dateIso == dateIso }.forEach { f ->
            val started = Instant.ofEpochMilli(f.startedAt).atZone(zone)
            val s = started.hour * 60 + started.minute
            mark(s, s + f.durationMinutes.coerceAtLeast(0))
        }
        completions.filter { it.isActive && it.localDate == dateIso }.forEach { c ->
            val s = parseMinute(c.localTime) ?: return@forEach
            mark(s, s + DEFAULT_BLOCK_MINUTES)
        }

        val items = mutableListOf<ScoreItem>()
        for (hour in 0 until 24) {
            val start = hour * 60
            val end = start + 60
            if (end > now) break
            if ((start until end).any { covered[it] }) continue
            if ((start until end).any { LumaScoring.isAsleep(it, sleeps) }) continue
            items += ScoreItem(start, end, PointRules.BLANK_POINTS_PER_HOUR, BLANK_SOURCE)
        }
        return items
    }

    /** Face for every day from the first tracked day to today, from the scoring itself. */
    fun dailyFaces(
        todayIso: String,
        nowMinute: Int,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        zone: ZoneId,
        sleeps: List<SleepRecord>,
        nowMs: Long = System.currentTimeMillis(),
        plannedLectures: List<BytewisePlannedLectureEntity> = emptyList()
    ): Map<String, Face> {
        val first = firstTrackedDate(events, freestyle, zone) ?: return emptyMap()
        val result = mutableMapOf<String, Face>()
        var day = LocalDate.parse(first)
        val last = LocalDate.parse(todayIso)
        while (!day.isAfter(last)) {
            val iso = day.toString()
            dayScore(iso, todayIso, nowMinute, events, freestyle, completions, zone, sleeps, nowMs, plannedLectures)
                ?.percent?.let { result[iso] = LumaScoring.bandFor(it) }
            day = day.plusDays(1)
        }
        return result
    }

    /** First day anything was tracked. Earlier days are not counted in month scores. */
    fun firstTrackedDate(
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        zone: ZoneId
    ): String? {
        val dates = events.map { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate().toString() } +
            freestyle.map { it.dateIso }
        return dates.minOrNull()
    }

    /** Every month from the first tracked month to the current month, newest first. */
    fun allMonths(
        todayIso: String,
        nowMinute: Int,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        zone: ZoneId,
        sleeps: List<SleepRecord> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
        plannedLectures: List<BytewisePlannedLectureEntity> = emptyList()
    ): List<MonthWrap> {
        val first = firstTrackedDate(events, freestyle, zone) ?: return emptyList()
        var month = YearMonth.parse(first.take(7))
        val last = YearMonth.parse(todayIso.take(7))
        val result = mutableListOf<MonthWrap>()
        var previous: Int? = null
        while (!month.isAfter(last)) {
            val wrap = buildMonth(month, first, todayIso, nowMinute, events, freestyle, completions, zone, sleeps, nowMs, previous, plannedLectures)
            result += wrap
            previous = wrap.percent
            month = month.plusMonths(1)
        }
        return result.asReversed()
    }

    private fun buildMonth(
        month: YearMonth,
        firstTracked: String,
        todayIso: String,
        nowMinute: Int,
        events: List<CalendarEventEntity>,
        freestyle: List<FreestyleLogEntity>,
        completions: List<BytewiseCompletionEntity>,
        zone: ZoneId,
        sleeps: List<SleepRecord>,
        nowMs: Long,
        previousPercent: Int?,
        plannedLectures: List<BytewisePlannedLectureEntity> = emptyList()
    ): MonthWrap {
        val days = (1..month.lengthOfMonth())
            .map { month.atDay(it).toString() }
            .filter { it >= firstTracked && it <= todayIso }
            .mapNotNull { dateIso ->
                dayScore(dateIso, todayIso, nowMinute, events, freestyle, completions, zone, sleeps, nowMs, plannedLectures)
            }

        val percent = LumaScoring.monthPercent(days, null)

        val pointsBySource = mutableMapOf<String, Double>()
        days.forEach { d ->
            d.pointsBySource.forEach { (source, points) ->
                pointsBySource[source] = (pointsBySource[source] ?: 0.0) + points
            }
        }

        val blockAverage = mutableMapOf<Int, Double>()
        LumaScoring.BLOCKS.indices.forEach { idx ->
            val values = days.flatMap { d -> d.blocks.filter { it.index == idx }.map { it.percent.toDouble() } }
            if (values.isNotEmpty()) blockAverage[idx] = values.average()
        }

        return MonthWrap(
            yearMonth = month.toString(),
            percent = percent,
            daysScored = days.size,
            pointsBySource = pointsBySource,
            bestDay = days.maxByOrNull { it.percent ?: -1 },
            worstDay = days.minByOrNull { it.percent ?: 101 },
            daysAtOrAbove70 = days.count { (it.percent ?: 0) >= 70 },
            suggestions = suggestions(days, pointsBySource, percent, previousPercent, blockAverage)
        )
    }

    private fun suggestions(
        days: List<DayScore>,
        pointsBySource: Map<String, Double>,
        percent: Int?,
        previousPercent: Int?,
        blockAverage: Map<Int, Double>
    ): List<String> {
        val n = days.size
        val tips = mutableListOf<String>()
        if (n > 0) {
            val skipped = pointsBySource[SKIPPED_SOURCE] ?: 0.0
            if (skipped <= -15) {
                tips += "You skipped planned items worth %d points this month. Finish planned items or remove them from the plan."
                    .format(-skipped.roundToInt())
            }
            val oversleep = pointsBySource[OVERSLEEP_SOURCE] ?: 0.0
            if (oversleep <= -4) {
                tips += "Oversleeping cost %d points this month. Wake up within 8 hours.".format(-oversleep.roundToInt())
            }
            val blank = pointsBySource[BLANK_SOURCE] ?: 0.0
            if (blank <= -30) {
                tips += "Blank hours cost %d points this month. Record what you do in those hours.".format(-blank.roundToInt())
            }
            val wasted = pointsBySource["Wasted"] ?: 0.0
            if (wasted <= -20) {
                tips += "Wasted time cost %d points this month. Replace doomscrolling with a planned item.".format(-wasted.roundToInt())
            }
            blockAverage.minByOrNull { it.value }?.let { (idx, avg) ->
                tips += "Your weakest block was ${LumaScoring.blockLabel(idx)} (average %d%%). Plan a focused item there."
                    .format(avg.roundToInt())
            }
            val daysAt70 = days.count { (it.percent ?: 0) >= 70 }
            if (n >= 4 && daysAt70 * 2 < n) {
                tips += "Only %d of %d days reached 70%%. Aim for a strong block every day.".format(daysAt70, n)
            }
            if (percent != null && previousPercent != null && percent > previousPercent) {
                tips += "Up %d points on last month. Keep the routine that worked.".format(percent - previousPercent)
            }
        }
        if (tips.isEmpty()) tips += "No major gaps this month. Keep the same routine."
        return tips.take(3)
    }

    private fun localDateAndMinute(ms: Long, zone: ZoneId): Pair<String, Int> {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return t.toLocalDate().toString() to (t.hour * 60 + t.minute)
    }

    private fun parseMinute(text: String): Int? = try {
        val t = LocalTime.parse(text.trim().take(5))
        t.hour * 60 + t.minute
    } catch (e: Exception) {
        null
    }
}
