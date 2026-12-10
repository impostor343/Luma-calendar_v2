package io.github.impostor343.luma.scoring

import io.github.impostor343.luma.data.model.MascotExpression
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One scored item. pointsPerHour is its rate. It earns (or loses) points for every minute it covers.
 * Minutes of sleep do not count, unless appliesWhileAsleep is true (oversleep penalties).
 */
data class ScoreItem(
    val startMinute: Int,
    val endMinute: Int,
    val pointsPerHour: Double,
    val source: String,
    val appliesWhileAsleep: Boolean = false
)

/** One 3-hour block. points is already capped to 0..100. */
data class BlockScore(
    val index: Int,
    val startMinute: Int,
    val endMinute: Int,
    val points: Double,
    val percent: Int
)

data class DayScore(
    val dateIso: String,
    /** Average of the block percentages. Null when no block has started yet. */
    val percent: Int?,
    val blocks: List<BlockScore>,
    /** Points by source for this day, before the per-block cap. */
    val pointsBySource: Map<String, Double>,
    /** Active minutes attributed to each source for this day. */
    val minutesBySource: Map<String, Int> = emptyMap()
)

enum class Face { CELEBRATE, HAPPY, NEUTRAL, SAD, CRYING, PANIC, SLEEPY, ANGRY }

data class MascotResult(val percent: Int?, val face: Face)

/**
 * Block scoring. Pure Kotlin, no Android imports.
 *
 * Eight 3-hour blocks, each worth up to 100 points:
 *   12 AM-3 AM, 3-6 AM, 6-9 AM, 9 AM-12 PM, 12-3 PM, 3-6 PM, 6-9 PM, 9 PM-12 AM.
 *
 * Head start: 35% of the block's 100 points for every hour of sleep inside it.
 * Items: each minute an item covers, while awake, adds its rate / 60 points to the block it falls in.
 * Block points = clamp(head start + item points, 0, 100). Block percent = block points.
 * Day percent = average of the block percentages for blocks that have started.
 *
 * While sleeping, the mascot shows SLEEPY. After 8 hours of sleep it shows ANGRY.
 */
object LumaScoring {
    const val MINUTES_PER_DAY = 1440
    const val BLOCK_POINTS = 100.0
    const val HEAD_START_PERCENT = 35.0

    /** Sleep up to this long is acceptable (8 hours). */
    const val SLEEP_LIMIT_MINUTES = 480

    const val PANIC_MAX_DAYS = 3
    const val PANIC_BELOW_PERCENT = 60

    /** The eight blocks, in minutes from midnight. */
    val BLOCKS: List<Pair<Int, Int>> = listOf(
        0 to 180, 180 to 360, 360 to 540, 540 to 720,
        720 to 900, 900 to 1080, 1080 to 1260, 1260 to 1440
    )

    /** Minutes of [start, end) that fall inside any sleep interval. */
    fun sleepMinutesIn(start: Int, end: Int, sleeps: List<Pair<Int, Int>>): Int =
        sleeps.sumOf { (s, e) -> (min(end, e) - max(start, s)).coerceAtLeast(0) }

    fun isAsleep(minute: Int, sleeps: List<Pair<Int, Int>>): Boolean =
        sleeps.any { minute >= it.first && minute < it.second }

    /**
     * Scores one calendar day. Returns null for future days.
     * sleeps: the day's sleep intervals as [start, end) minutes.
     * nowMinute: for today, nothing after now counts and only started blocks are included.
     */
    fun scoreDay(
        dateIso: String,
        items: List<ScoreItem>,
        todayIso: String,
        nowMinute: Int,
        sleeps: List<Pair<Int, Int>> = emptyList()
    ): DayScore? {
        if (dateIso > todayIso) return null
        val now = if (dateIso == todayIso) nowMinute else MINUTES_PER_DAY

        val blocks = mutableListOf<BlockScore>()
        val pointsBySource = mutableMapOf<String, Double>()
        val minutesBySource = mutableMapOf<String, Int>()

        BLOCKS.forEachIndexed { index, (start, end) ->
            if (now <= start) return@forEachIndexed
            val blockEnd = min(end, now)

            var itemPoints = 0.0
            items.forEach { item ->
                val s = max(item.startMinute, start)
                val e = min(item.endMinute, blockEnd)
                if (e <= s) return@forEach
                val counted = if (item.appliesWhileAsleep) e - s else (e - s) - sleepMinutesIn(s, e, sleeps)
                if (counted <= 0) return@forEach
                val points = item.pointsPerHour * counted / 60.0
                itemPoints += points
                pointsBySource[item.source] = (pointsBySource[item.source] ?: 0.0) + points
                minutesBySource[item.source] = (minutesBySource[item.source] ?: 0) + counted
            }

            val headStart = BLOCK_POINTS * HEAD_START_PERCENT / 100.0 *
                sleepMinutesIn(start, blockEnd, sleeps) / (end - start)
            val points = (headStart + itemPoints).coerceIn(0.0, BLOCK_POINTS)
            blocks += BlockScore(index, start, end, points, points.roundToInt())
        }

        val percent = if (blocks.isEmpty()) null else blocks.map { it.points }.average().roundToInt()
        return DayScore(dateIso, percent, blocks, pointsBySource, minutesBySource)
    }

    /** Face for a percentage. The cut-offs are editable inside the app (see MascotRules). */
    fun bandFor(percent: Int): Face {
        val t = MascotRules.current
        return when {
            percent >= t.celebrate -> Face.CELEBRATE
            percent >= t.happy -> Face.HAPPY
            percent >= t.neutral -> Face.NEUTRAL
            percent >= t.sad -> Face.SAD
            else -> Face.CRYING
        }
    }

    /**
     * Mascot face. sleepMinutes: minutes of the sleep in progress, or null when not sleeping.
     * Sleeping: SLEEPY, and ANGRY after 8 hours. Awake: from the average of day and month.
     */
    fun mascot(
        sleepMinutes: Int?,
        dayPercent: Int?,
        monthPercent: Int?,
        overdueDeadlines: Int,
        daysToExam: Int?,
        examDayActive: Boolean = false
    ): MascotResult {
        val combined: Int? = if (dayPercent != null && monthPercent != null) {
            ((dayPercent + monthPercent) / 2.0).roundToInt()
        } else {
            dayPercent ?: monthPercent
        }

        if (sleepMinutes != null) {
            val face = if (sleepMinutes >= SLEEP_LIMIT_MINUTES) Face.ANGRY else Face.SLEEPY
            return MascotResult(combined, face)
        }
        // Exam day: panicked from the start of the day until the exam ends (see ExamMood).
        if (examDayActive) return MascotResult(combined, Face.PANIC)
        if (combined == null) return MascotResult(null, Face.NEUTRAL)

        var face = bandFor(combined)
        if (overdueDeadlines >= 2 && (face == Face.CELEBRATE || face == Face.HAPPY || face == Face.NEUTRAL)) {
            face = Face.SAD
        }
        if (daysToExam != null && daysToExam in 0..PANIC_MAX_DAYS && combined < PANIC_BELOW_PERCENT) {
            face = Face.PANIC
        }
        return MascotResult(combined, face)
    }

    /** Drawable for a face. Every face has its own image. */
    fun expressionFor(face: Face): MascotExpression = MascotExpression.valueOf(face.name)

    /** Month percentage: average of the day percentages from firstTrackedDate on. */
    fun monthPercent(days: List<DayScore>, firstTrackedDate: String?): Int? {
        val values = days
            .filter { firstTrackedDate == null || it.dateIso >= firstTrackedDate }
            .mapNotNull { it.percent }
        if (values.isEmpty()) return null
        return values.average().roundToInt()
    }

    /** "12:00 AM", "9:00 AM", "12:00 PM", "11:00 PM". */
    fun formatClock(minutes: Int): String {
        val h24 = (minutes / 60) % 24
        val m = minutes % 60
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        return "%d:%02d %s".format(h12, m, if (h24 < 12) "AM" else "PM")
    }

    /** "3:00 PM - 6:00 PM" for a block index. */
    fun blockLabel(index: Int): String {
        val (start, end) = BLOCKS[index]
        return "${formatClock(start)} - ${formatClock(end)}"
    }
}
