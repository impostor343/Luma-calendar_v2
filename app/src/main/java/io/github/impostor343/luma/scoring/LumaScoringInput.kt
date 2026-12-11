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

/** Breakdown of one scoring source (earned OR spent/deducted) across a month. */
data class WrapSourceMetric(
    val source: String,
    val points: Double,
    val minutes: Int,
    val daysPresent: Int,
    val isGain: Boolean,
    val sharePercent: Int
)

/** Average performance for one 3-hour daily block across the month. */
data class WrapBlockMetric(
    val blockIndex: Int,
    val label: String,
    val shortLabel: String,
    val avgPercent: Int,
    val daysTracked: Int
)

/** Structured, actionable improvement mission for the Monthly Wrap Action Lab. */
data class WrapImprovementCard(
    val id: String,
    val title: String,
    val category: String,
    val priority: String,
    val metricBadge: String,
    val insight: String,
    val actionPlan: String,
    val recoverablePoints: Int,
    val potentialBoostPercent: Int
)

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
    val suggestions: List<String>,
    val previousPercent: Int? = null,
    val dailyScores: List<DayScore> = emptyList(),
    val minutesBySource: Map<String, Int> = emptyMap(),
    val earnedSources: List<WrapSourceMetric> = emptyList(),
    val spentSources: List<WrapSourceMetric> = emptyList(),
    val totalEarnedPoints: Double = 0.0,
    val totalSpentPoints: Double = 0.0,
    val longestStrongStreak: Int = 0,
    val blockBreakdown: List<WrapBlockMetric> = emptyList(),
    val improvementCards: List<WrapImprovementCard> = emptyList(),
    val personaTitle: String = "",
    val personaSubtitle: String = ""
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
    private const val SNOOZE_SOURCE = "Snoozed reminders"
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
            // Deduct -2 points for every time the user snoozed this event/task/reminder.
            if (e.snoozeCount > 0) {
                val slotStart = start.coerceIn(0, 23 * 60)
                items += ScoreItem(
                    startMinute = slotStart,
                    endMinute = slotStart + 60,
                    pointsPerHour = PointRules.SNOOZE_PENALTY_POINTS * e.snoozeCount.toDouble(),
                    source = SNOOZE_SOURCE,
                    appliesWhileAsleep = true
                )
            }
        }

        // Also apply -2 pts per snooze on Reminder-category events that don't earn completion points
        dayEvents.forEach { e ->
            val category = EventCategory.fromNameOrDefault(e.category)
            if (e.snoozeCount > 0 && !plannedRates.containsKey(category)) {
                val slotStart = (e.startTimeMinutes ?: 540).coerceIn(0, 23 * 60)
                items += ScoreItem(
                    startMinute = slotStart,
                    endMinute = slotStart + 60,
                    pointsPerHour = PointRules.SNOOZE_PENALTY_POINTS * e.snoozeCount.toDouble(),
                    source = SNOOZE_SOURCE,
                    appliesWhileAsleep = true
                )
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
        val minutesBySource = mutableMapOf<String, Int>()
        val daysPresentBySource = mutableMapOf<String, Int>()

        days.forEach { d ->
            d.pointsBySource.forEach { (source, points) ->
                pointsBySource[source] = (pointsBySource[source] ?: 0.0) + points
                daysPresentBySource[source] = (daysPresentBySource[source] ?: 0) + 1
            }
            d.minutesBySource.forEach { (source, mins) ->
                minutesBySource[source] = (minutesBySource[source] ?: 0) + mins
            }
        }

        val earnedRaw = pointsBySource.entries.filter { it.value > 0.0 }.sortedByDescending { it.value }
        val spentRaw = pointsBySource.entries.filter { it.value < 0.0 }.sortedBy { it.value }
        val totalEarned = earnedRaw.sumOf { it.value }
        val totalSpent = spentRaw.sumOf { -it.value }

        val earnedSources = earnedRaw.map { (src, pts) ->
            val share = if (totalEarned > 0.0) ((pts / totalEarned) * 100.0).roundToInt().coerceIn(1, 100) else 0
            WrapSourceMetric(
                source = src,
                points = pts,
                minutes = minutesBySource[src] ?: 0,
                daysPresent = daysPresentBySource[src] ?: 0,
                isGain = true,
                sharePercent = share
            )
        }
        val spentSources = spentRaw.map { (src, pts) ->
            val mag = -pts
            val share = if (totalSpent > 0.0) ((mag / totalSpent) * 100.0).roundToInt().coerceIn(1, 100) else 0
            WrapSourceMetric(
                source = src,
                points = pts,
                minutes = minutesBySource[src] ?: 0,
                daysPresent = daysPresentBySource[src] ?: 0,
                isGain = false,
                sharePercent = share
            )
        }

        val blockShortLabels = listOf("12-3a", "3-6a", "6-9a", "9-12p", "12-3p", "3-6p", "6-9p", "9-12a")
        val blockAverage = mutableMapOf<Int, Double>()
        val blockBreakdown = mutableListOf<WrapBlockMetric>()
        LumaScoring.BLOCKS.indices.forEach { idx ->
            val values = days.flatMap { d -> d.blocks.filter { it.index == idx }.map { it.percent.toDouble() } }
            if (values.isNotEmpty()) {
                val avg = values.average()
                blockAverage[idx] = avg
                blockBreakdown += WrapBlockMetric(
                    blockIndex = idx,
                    label = LumaScoring.blockLabel(idx),
                    shortLabel = blockShortLabels.getOrElse(idx) { "B${idx + 1}" },
                    avgPercent = avg.roundToInt(),
                    daysTracked = values.size
                )
            }
        }

        var longestStreak = 0
        var currentStreak = 0
        days.forEach { d ->
            if ((d.percent ?: 0) >= 70) {
                currentStreak++
                if (currentStreak > longestStreak) longestStreak = currentStreak
            } else {
                currentStreak = 0
            }
        }

        val daysAt70 = days.count { (it.percent ?: 0) >= 70 }
        val cards = buildImprovementCards(
            days = days,
            pointsBySource = pointsBySource,
            minutesBySource = minutesBySource,
            percent = percent,
            previousPercent = previousPercent,
            blockBreakdown = blockBreakdown,
            daysAt70 = daysAt70
        )
        val (personaTitle, personaSubtitle) = resolvePersona(
            percent = percent,
            previousPercent = previousPercent,
            daysScored = days.size,
            daysAt70 = daysAt70,
            longestStreak = longestStreak,
            earnedSources = earnedSources,
            blockBreakdown = blockBreakdown
        )

        return MonthWrap(
            yearMonth = month.toString(),
            percent = percent,
            daysScored = days.size,
            pointsBySource = pointsBySource,
            bestDay = days.maxByOrNull { it.percent ?: -1 },
            worstDay = days.minByOrNull { it.percent ?: 101 },
            daysAtOrAbove70 = daysAt70,
            suggestions = cards.take(3).map { "${it.title}: ${it.insight}" },
            previousPercent = previousPercent,
            dailyScores = days,
            minutesBySource = minutesBySource,
            earnedSources = earnedSources,
            spentSources = spentSources,
            totalEarnedPoints = totalEarned,
            totalSpentPoints = totalSpent,
            longestStrongStreak = longestStreak,
            blockBreakdown = blockBreakdown,
            improvementCards = cards,
            personaTitle = personaTitle,
            personaSubtitle = personaSubtitle
        )
    }

    private fun resolvePersona(
        percent: Int?,
        previousPercent: Int?,
        daysScored: Int,
        daysAt70: Int,
        longestStreak: Int,
        earnedSources: List<WrapSourceMetric>,
        blockBreakdown: List<WrapBlockMetric>
    ): Pair<String, String> {
        val p = percent ?: return "Fresh Canvas" to "Log your first blocks to unlock your monthly rhythm."
        val delta = if (previousPercent != null) p - previousPercent else 0
        val peakBlock = blockBreakdown.maxByOrNull { it.avgPercent }
        val topEarn = earnedSources.firstOrNull()?.source

        return when {
            p >= 85 && longestStreak >= 5 ->
                "Peak Performer" to "Elite consistency with a $longestStreak-day streak at 70%+."
            delta >= 8 ->
                "Comeback Surge" to "Up +$delta% over last month — your new routine is compounding."
            peakBlock != null && peakBlock.blockIndex in listOf(6, 7, 0) && p >= 65 ->
                "Night Owl Finisher" to "You do your sharpest work during ${peakBlock.label} (${peakBlock.avgPercent}%)."
            peakBlock != null && peakBlock.blockIndex in listOf(2, 3) && p >= 65 ->
                "Morning Architect" to "Strong starts in ${peakBlock.label} (${peakBlock.avgPercent}%) set your pace."
            p >= 70 ->
                "Steady Builder" to "$daysAt70 of $daysScored days hit 70%+" + (topEarn?.let { " led by $it." } ?: ".")
            p >= 50 ->
                "Momentum Seeker" to "Solid foundation — plugging your top point leaks unlocks 75%+."
            else ->
                "Reset & Rebuild" to "A few small habit tweaks next month can lift your score rapidly."
        }
    }

    private fun buildImprovementCards(
        days: List<DayScore>,
        pointsBySource: Map<String, Double>,
        minutesBySource: Map<String, Int>,
        percent: Int?,
        previousPercent: Int?,
        blockBreakdown: List<WrapBlockMetric>,
        daysAt70: Int
    ): List<WrapImprovementCard> {
        val n = days.size
        val cards = mutableListOf<WrapImprovementCard>()
        if (n > 0) {
            val skipped = pointsBySource[SKIPPED_SOURCE] ?: 0.0
            if (skipped <= -10) {
                val loss = (-skipped).roundToInt()
                val hrs = ((minutesBySource[SKIPPED_SOURCE] ?: 0) / 60.0)
                cards += WrapImprovementCard(
                    id = "fix_skipped",
                    title = "Trim Over-Planned Slots",
                    category = "Schedule",
                    priority = "HIGH IMPACT",
                    metricBadge = "-$loss pts · ${"%.1f".format(hrs)}h skipped",
                    insight = "Unfinished planned blocks cost $loss points this month.",
                    actionPlan = "Plan 20% fewer blocks per day and move incomplete tasks before their end time instead of letting them expire.",
                    recoverablePoints = loss,
                    potentialBoostPercent = (loss / (n * 4.0)).roundToInt().coerceIn(3, 14)
                )
            }

            val missedBw = pointsBySource[BYTEWISE_MISSED_SOURCE] ?: 0.0
            if (missedBw <= -5) {
                val loss = (-missedBw).roundToInt()
                val count = (loss / 5).coerceAtLeast(1)
                cards += WrapImprovementCard(
                    id = "fix_bytewise",
                    title = "Protect Bytewise Sessions",
                    category = "Study",
                    priority = "HIGH IMPACT",
                    metricBadge = "-$loss pts · ~$count missed",
                    insight = "Missed planned Bytewise sessions deducted $loss points.",
                    actionPlan = "Lock a fixed 45-minute daily slot in your strongest energy block for Bytewise so sessions never slip past midnight.",
                    recoverablePoints = loss,
                    potentialBoostPercent = (loss / (n * 3.5)).roundToInt().coerceIn(2, 10)
                )
            }

            val blank = pointsBySource[BLANK_SOURCE] ?: 0.0
            if (blank <= -20) {
                val loss = (-blank).roundToInt()
                val hrs = (minutesBySource[BLANK_SOURCE] ?: 0) / 60
                cards += WrapImprovementCard(
                    id = "fix_blank",
                    title = "Reclaim Untracked Hours",
                    category = "Tracking",
                    priority = "QUICK WIN",
                    metricBadge = "-$loss pts · ${hrs}h blank",
                    insight = "Untracked waking hours quietly drained $loss points across the month.",
                    actionPlan = "Log quick Freestyle entries (Study, Personal, or Break) whenever you switch activities — even a 15-min log closes a blank hour.",
                    recoverablePoints = (loss * 0.6).roundToInt().coerceAtLeast(10),
                    potentialBoostPercent = (loss / (n * 5.0)).roundToInt().coerceIn(3, 12)
                )
            }

            val wasted = pointsBySource["Wasted"] ?: 0.0
            if (wasted <= -10) {
                val loss = (-wasted).roundToInt()
                val hrs = ((minutesBySource["Wasted"] ?: 0) / 60.0)
                cards += WrapImprovementCard(
                    id = "fix_wasted",
                    title = "Swap Scroll Drains",
                    category = "Focus",
                    priority = "HIGH IMPACT",
                    metricBadge = "-$loss pts · ${"%.1f".format(hrs)}h drain",
                    insight = "Doomscrolling, social media, and idle sessions cost $loss points.",
                    actionPlan = "Replace your first 30 minutes of scrolling with a timed 25-minute Revision Mode sprint or a planned leisure block.",
                    recoverablePoints = loss,
                    potentialBoostPercent = (loss / (n * 3.5)).roundToInt().coerceIn(3, 14)
                )
            }

            val oversleep = pointsBySource[OVERSLEEP_SOURCE] ?: 0.0
            if (oversleep <= -4) {
                val loss = (-oversleep).roundToInt()
                val hrs = (minutesBySource[OVERSLEEP_SOURCE] ?: 0) / 60
                cards += WrapImprovementCard(
                    id = "fix_oversleep",
                    title = "Cap Sleep at 8 Hours",
                    category = "Sleep",
                    priority = "QUICK WIN",
                    metricBadge = "-$loss pts · ${hrs}h over",
                    insight = "Sleeping past the 8-hour window cost $loss points this month.",
                    actionPlan = "Set your morning alarm 7h 45m after starting Sleep Tracker so you keep the full 35% head-start bonus with zero penalty.",
                    recoverablePoints = loss,
                    potentialBoostPercent = (loss / (n * 4.0)).roundToInt().coerceIn(2, 8)
                )
            }

            val snoozed = pointsBySource[SNOOZE_SOURCE] ?: 0.0
            if (snoozed <= -4) {
                val loss = (-snoozed).roundToInt()
                val snoozeCount = (loss / 2).coerceAtLeast(1)
                cards += WrapImprovementCard(
                    id = "fix_snoozes",
                    title = "Stop Delaying Start Times",
                    category = "Discipline",
                    priority = "QUICK WIN",
                    metricBadge = "-$loss pts · ${snoozeCount}x snoozed",
                    insight = "Snoozing reminders cost $loss points (-2 pts each) and shifted your schedule.",
                    actionPlan = "Start with a 2-minute launch rule when the Flash alert hits instead of tapping Snooze 5m.",
                    recoverablePoints = loss,
                    potentialBoostPercent = (loss / (n * 3.0)).roundToInt().coerceIn(2, 8)
                )
            }

            val weakest = blockBreakdown.minByOrNull { it.avgPercent }
            val strongest = blockBreakdown.maxByOrNull { it.avgPercent }
            if (weakest != null && weakest.avgPercent < 65) {
                cards += WrapImprovementCard(
                    id = "fix_weak_block",
                    title = "Lift Your Energy Dip",
                    category = "Energy Peak",
                    priority = "ENERGY FIX",
                    metricBadge = "${weakest.shortLabel} · ${weakest.avgPercent}% avg",
                    insight = "${weakest.label} was your lowest block at ${weakest.avgPercent}% (vs ${strongest?.avgPercent ?: 0}% at your peak).",
                    actionPlan = "Anchor one light, easy-win planned task or chapter revision inside ${weakest.label} to raise your daily floor.",
                    recoverablePoints = ((70 - weakest.avgPercent) * 0.4 * n).roundToInt().coerceAtLeast(15),
                    potentialBoostPercent = ((70 - weakest.avgPercent) / 8.0).roundToInt().coerceIn(2, 9)
                )
            }

            if (n >= 4 && daysAt70 * 2 < n) {
                cards += WrapImprovementCard(
                    id = "fix_consistency",
                    title = "Build a 3-Day 70% Anchor",
                    category = "Consistency",
                    priority = "STREAK BOOST",
                    metricBadge = "$daysAt70/$n days ≥ 70%",
                    insight = "Less than half of your scored days reached the 70% Happy band.",
                    actionPlan = "Pick one non-negotiable 1-hour focus block every afternoon; hitting 70% three days in a row builds momentum fast.",
                    recoverablePoints = (n * 10),
                    potentialBoostPercent = 6
                )
            }

            if (percent != null && previousPercent != null && percent > previousPercent) {
                val gain = percent - previousPercent
                cards += WrapImprovementCard(
                    id = "keep_momentum",
                    title = "Double Down on What Worked",
                    category = "Momentum",
                    priority = "KEEP GOING",
                    metricBadge = "+$gain% vs last month",
                    insight = "You climbed +$gain% compared to last month — your current rhythm is paying off.",
                    actionPlan = "Keep protecting ${strongest?.label ?: "your strongest block"} and carry your top habits into next month.",
                    recoverablePoints = 0,
                    potentialBoostPercent = 3
                )
            }
        }

        if (cards.isEmpty()) {
            cards += WrapImprovementCard(
                id = "steady_excellence",
                title = "Maintain Your Winning Rhythm",
                category = "Momentum",
                priority = "KEEP GOING",
                metricBadge = "${percent ?: 0}% avg",
                insight = "No major point leaks detected this month — your tracking and execution stayed balanced.",
                actionPlan = "Challenge yourself with a longer 70%+ streak or add a daily Exam Planner revision target.",
                recoverablePoints = 0,
                potentialBoostPercent = 2
            )
        }

        return cards.sortedByDescending { it.recoverablePoints }.take(5)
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
