package io.github.impostor343.luma.domain

import kotlin.math.roundToInt

/**
 * The single authoritative Luma calculation engine. Pure Kotlin, deterministic.
 *
 * DAILY SCORE (0..100) for one day:
 *   base 60
 *   + productive bonus, up to +25: productive minutes against a target that grows with the day.
 *       target = max(720 x elapsed waking fraction, 60 minutes); 720 is the 12 measured waking hours. Extra work earns nothing.
 *   + commitment adjustment, -10..+10: due college, exam, assignment, deadline and lecture items.
 *       on time = full credit, late = 0.75, missed = 0, pending today = not counted.
 *       All done = +10, all missed = -10. No due items = 0.
 *   + balance, +5: recovery (care and intentional leisure) is 10 to 35 percent of waking time.
 *       Leisure is never negative.
 *   - sleep, up to -10: sleep target outside 10 to 12 hours, 5 points per hour off.
 *   - wasted time, up to -20: 4 points per logged wasted hour.
 *   - unaccounted waking time, up to -5: 0.5 points per hour with no entry.
 *
 * Future time is never penalised: only minutes before now count.
 * A day with no entries is about 55 (small penalty), never 0.
 *
 * MONTH-TO-DATE SCORE: average of the daily scores from the 1st of the month through today.
 * MASCOT: (daily + month-to-date) / 2, handled by MascotMoodEngine.
 */
data class EventItem(
    val id: String,
    val dateIso: String,
    val bucket: TimeBucket,
    val startMinute: Int?,
    val endMinute: Int?,
    val completed: Boolean,
    val completedDateIso: String?,
    val isCommitment: Boolean,
    val excused: Boolean = false
)

data class FreestyleItem(val bucket: TimeBucket, val minutes: Int)

data class DayRecord(
    val dateIso: String,
    val todayIso: String,
    val nowMinute: Int,
    val events: List<EventItem>,
    val freestyle: List<FreestyleItem>,
    val bytewiseSessions: Int,
    val wakeMinute: Int = DEFAULT_WAKE_MINUTE,
    val sleepMinutes: Int = DEFAULT_SLEEP_MINUTES
)

/** Score plus the parts it was built from, so the result can always be explained. */
data class DayScore(
    val dateIso: String,
    val overall: Int,
    val breakdown: DayTimeBreakdown,
    val productiveBonus: Float,
    val commitmentAdj: Float,
    val balanceAdj: Float,
    val sleepAdj: Float,
    val wastedPenalty: Float,
    val unaccountedPenalty: Float,
    val commitmentsDue: Int,
    val commitmentsDone: Int
)

/** Supporting metrics for a month. These are shown as information, not as extra progress bars. */
data class MonthSummary(
    val score: Int?,
    val daysCounted: Int,
    val avgProductiveMinutes: Int,
    val avgWastedMinutes: Int,
    val avgUnaccountedMinutes: Int,
    val consistentDays: Int
)

object ProductivityEngine {
    const val LONG_TERM_WINDOW = 14
    const val BYTEWISE_SESSION_MINUTES = DEFAULT_ITEM_MINUTES
    const val CONSISTENT_DAY_THRESHOLD = 70

    const val BASE_SCORE: Float = 60f
    const val PRODUCTIVE_BONUS_MAX: Float = 25f
    const val PRODUCTIVE_TARGET_FULL_DAY: Float = 720f
    const val PRODUCTIVE_TARGET_FLOOR: Float = 60f
    const val COMMITMENT_ADJ_MAX: Float = 10f
    const val LATE_CREDIT: Float = 0.75f
    const val BALANCE_BONUS: Float = 5f
    const val SLEEP_PENALTY_PER_HOUR: Float = 5f
    const val SLEEP_PENALTY_CAP: Float = 10f
    const val WASTED_PENALTY_PER_HOUR: Float = 4f
    const val WASTED_PENALTY_CAP: Float = 20f
    const val UNACCOUNTED_PENALTY_PER_HOUR: Float = 0.5f
    const val UNACCOUNTED_PENALTY_CAP: Float = 5f

    fun score(day: DayRecord): DayScore {
        // Minutes that have actually happened. Past days are complete; today stops at "now".
        val elapsedEnd = when {
            day.dateIso < day.todayIso -> MINUTES_PER_DAY
            day.dateIso == day.todayIso -> day.nowMinute.coerceIn(0, MINUTES_PER_DAY)
            else -> 0
        }

        // Completed, timed items become fixed blocks.
        val blocks = day.events.mapNotNull { ev ->
            val start = ev.startMinute ?: return@mapNotNull null
            if (!ev.completed) return@mapNotNull null
            val s = start.coerceIn(0, MINUTES_PER_DAY)
            val rawEnd = ev.endMinute ?: (s + DEFAULT_ITEM_MINUTES)
            val e = if (rawEnd <= s) s + DEFAULT_ITEM_MINUTES else rawEnd
            TimedBlock(ev.bucket, s, e.coerceAtMost(MINUTES_PER_DAY))
        }

        // Completed untimed items, freestyle totals and Bytewise sessions fill free minutes.
        val claims = mutableListOf<UntimedClaim>()
        day.events.forEach { ev ->
            if (ev.completed && ev.startMinute == null) claims += UntimedClaim(ev.bucket, DEFAULT_ITEM_MINUTES)
        }
        day.freestyle.forEach { if (it.minutes > 0) claims += UntimedClaim(it.bucket, it.minutes) }
        if (day.bytewiseSessions > 0) {
            claims += UntimedClaim(TimeBucket.PRODUCTIVE, day.bytewiseSessions * BYTEWISE_SESSION_MINUTES)
        }

        val breakdown = DayTimeModel.allocate(blocks, claims, elapsedEnd, day.wakeMinute, day.sleepMinutes)
        val waking = breakdown.elapsedWaking

        // Productive bonus
        val wakingTotal = (MINUTES_PER_DAY - day.sleepMinutes).coerceAtLeast(1)
        val fraction = (waking.toFloat() / wakingTotal).coerceAtMost(1f)
        val productive = breakdown.of(TimeBucket.RESPONSIBILITY) + breakdown.of(TimeBucket.PRODUCTIVE)
        val target = (PRODUCTIVE_TARGET_FULL_DAY * fraction).coerceAtLeast(PRODUCTIVE_TARGET_FLOOR)
        val productiveBonus = PRODUCTIVE_BONUS_MAX * (productive.toFloat() / target).coerceAtMost(1f)

        // Commitments: pending items of today are excluded, so they never penalise
        val commitments = day.events.filter {
            it.isCommitment && !(it.excused && !it.completed) && (it.completed || day.dateIso < day.todayIso)
        }
        val credit = commitments.sumOf { ev ->
            when {
                !ev.completed -> 0.0
                (ev.completedDateIso ?: ev.dateIso) > ev.dateIso -> LATE_CREDIT.toDouble()
                else -> 1.0
            }
        }
        val commitmentAdj = if (commitments.isEmpty()) {
            0f
        } else {
            val ratio = (credit / commitments.size).toFloat()
            COMMITMENT_ADJ_MAX * (2f * ratio - 1f)
        }

        // Balance: recovery share of waking time (intentional leisure is never negative)
        val recovery = breakdown.of(TimeBucket.CARE) + breakdown.of(TimeBucket.LEISURE)
        val balanceAdj = if (waking < 30) {
            0f
        } else {
            val share = recovery.toFloat() / waking
            if (share >= 0.10f && share <= 0.35f) BALANCE_BONUS else 0f
        }

        // Sleep: penalty only when the target is outside 8 to 10 hours
        val sleepHoursOff = when {
            day.sleepMinutes < MIN_SLEEP_MINUTES -> (MIN_SLEEP_MINUTES - day.sleepMinutes) / 60f
            day.sleepMinutes > MAX_SLEEP_MINUTES -> (day.sleepMinutes - MAX_SLEEP_MINUTES) / 60f
            else -> 0f
        }
        val sleepAdj = -(SLEEP_PENALTY_PER_HOUR * sleepHoursOff).coerceAtMost(SLEEP_PENALTY_CAP)

        // Penalties: explicit waste, and a small capped amount for unrecorded waking time
        val wastedPenalty = (WASTED_PENALTY_PER_HOUR * breakdown.of(TimeBucket.WASTED) / 60f)
            .coerceAtMost(WASTED_PENALTY_CAP)
        val unaccountedPenalty = (UNACCOUNTED_PENALTY_PER_HOUR * breakdown.of(TimeBucket.UNACCOUNTED) / 60f)
            .coerceAtMost(UNACCOUNTED_PENALTY_CAP)

        val raw = BASE_SCORE + productiveBonus + commitmentAdj + balanceAdj + sleepAdj -
            wastedPenalty - unaccountedPenalty
        val overall = raw.roundToInt().coerceIn(0, 100)

        return DayScore(
            dateIso = day.dateIso,
            overall = overall,
            breakdown = breakdown,
            productiveBonus = productiveBonus,
            commitmentAdj = commitmentAdj,
            balanceAdj = balanceAdj,
            sleepAdj = sleepAdj,
            wastedPenalty = wastedPenalty,
            unaccountedPenalty = unaccountedPenalty,
            commitmentsDue = commitments.size,
            commitmentsDone = commitments.count { it.completed }
        )
    }

    /** Month-to-date score: average of days that have been scored. Null when there are none. */
    fun monthToDate(dailyScores: List<DayScore>): Int? {
        if (dailyScores.isEmpty()) return null
        return dailyScores.map { it.overall }.average().roundToInt().coerceIn(0, 100)
    }

    fun monthSummary(dailyScores: List<DayScore>): MonthSummary {
        if (dailyScores.isEmpty()) return MonthSummary(null, 0, 0, 0, 0, 0)
        val n = dailyScores.size
        return MonthSummary(
            score = monthToDate(dailyScores),
            daysCounted = n,
            avgProductiveMinutes = dailyScores.sumOf {
                it.breakdown.of(TimeBucket.RESPONSIBILITY) + it.breakdown.of(TimeBucket.PRODUCTIVE)
            } / n,
            avgWastedMinutes = dailyScores.sumOf { it.breakdown.of(TimeBucket.WASTED) } / n,
            avgUnaccountedMinutes = dailyScores.sumOf { it.breakdown.of(TimeBucket.UNACCOUNTED) } / n,
            consistentDays = dailyScores.count { it.overall >= CONSISTENT_DAY_THRESHOLD }
        )
    }
}
