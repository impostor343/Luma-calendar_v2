package io.github.impostor343.luma.domain

/**
 * Minute-by-minute model of one day (1,440 minutes). Pure Kotlin, no Android imports.
 *
 * Every minute of the day belongs to exactly one TimeBucket, so nothing is counted twice and the
 * total can never exceed 1,440 minutes.
 */

const val MINUTES_PER_DAY = 1440
const val DEFAULT_WAKE_MINUTE = 480       // 08:00
const val DEFAULT_SLEEP_MINUTES = 720     // 12 hours; leaves 12 measured waking hours
const val MIN_SLEEP_MINUTES = 600         // 10 hours
const val MAX_SLEEP_MINUTES = 720         // 12 hours
const val DEFAULT_ITEM_MINUTES = 30       // used when an item has no usable duration

enum class TimeBucket {
    SLEEP,            // planned sleep block
    RESPONSIBILITY,   // college lectures, exams, assignments, deadlines
    PRODUCTIVE,       // study, personal tasks, projects, Bytewise learning, productive freestyle
    CARE,             // routines, exercise, health and personal care
    LEISURE,          // intentional entertainment, social time, hobbies
    WASTED,           // explicitly logged doomscrolling or idle screen time
    UNACCOUNTED,      // waking time before now with no entry
    FUTURE            // not happened yet; never penalised
}

/** Minutes per bucket for one day. The buckets always sum to MINUTES_PER_DAY. */
data class DayTimeBreakdown(
    val minutes: Map<TimeBucket, Int>,
    val overflowMinutes: Int
) {
    fun of(bucket: TimeBucket): Int = minutes[bucket] ?: 0

    /** Waking minutes that have already happened (sleep and future excluded). */
    val elapsedWaking: Int
        get() = TimeBucket.entries
            .filter { it != TimeBucket.SLEEP && it != TimeBucket.FUTURE }
            .sumOf { of(it) }
}

/** A completed item with a known start and end, in minutes from midnight. */
data class TimedBlock(val bucket: TimeBucket, val startMinute: Int, val endMinute: Int)

/** Completed time with no fixed position in the day (freestyle totals, all-day items, Bytewise). */
data class UntimedClaim(val bucket: TimeBucket, val minutes: Int)

object DayTimeModel {

    /** True when minute m (0..1439) falls inside the sleep block that starts at bedtime. */
    fun isSleepMinute(m: Int, wakeMinute: Int, sleepMinutes: Int): Boolean {
        val bedtime = (wakeMinute + MINUTES_PER_DAY - sleepMinutes) % MINUTES_PER_DAY
        return (m - bedtime + MINUTES_PER_DAY) % MINUTES_PER_DAY < sleepMinutes
    }

    /**
     * Allocates the day.
     * elapsedEnd: minute index up to which the day has happened (1440 for a finished day).
     * Overlaps: timed blocks are placed by bucket priority (enum order), so the first bucket wins.
     * Untimed claims fill free waking minutes that have already happened, starting at wake-up.
     * Anything left is UNACCOUNTED (if it already happened) or FUTURE (if not).
     */
    fun allocate(
        blocks: List<TimedBlock>,
        claims: List<UntimedClaim>,
        elapsedEnd: Int,
        wakeMinute: Int,
        sleepMinutes: Int
    ): DayTimeBreakdown {
        val end = elapsedEnd.coerceIn(0, MINUTES_PER_DAY)
        val sleep = BooleanArray(MINUTES_PER_DAY) { isSleepMinute(it, wakeMinute, sleepMinutes) }
        val grid = arrayOfNulls<TimeBucket>(MINUTES_PER_DAY)

        // 1. Timed blocks. Sleep is never overwritten; earlier buckets in enum order win overlaps.
        for (block in blocks.sortedBy { it.bucket.ordinal }) {
            val from = block.startMinute.coerceIn(0, MINUTES_PER_DAY)
            val to = block.endMinute.coerceIn(from, MINUTES_PER_DAY)
            for (m in from until to) {
                if (grid[m] == null && !sleep[m]) grid[m] = block.bucket
            }
        }

        // 2. Untimed claims fill free, already-elapsed, waking minutes starting from wake-up.
        val order = IntArray(MINUTES_PER_DAY) { (wakeMinute + it) % MINUTES_PER_DAY }
        var pos = 0
        var overflow = 0
        for (claim in claims.sortedBy { it.bucket.ordinal }) {
            var need = claim.minutes.coerceAtLeast(0)
            while (need > 0 && pos < MINUTES_PER_DAY) {
                val m = order[pos]
                pos++
                if (m < end && !sleep[m] && grid[m] == null) {
                    grid[m] = claim.bucket
                    need--
                }
            }
            overflow += need
        }

        // 3. Classify every minute exactly once.
        val counts = TimeBucket.entries.associateWith { 0 }.toMutableMap()
        for (m in 0 until MINUTES_PER_DAY) {
            val bucket = when {
                m >= end -> TimeBucket.FUTURE
                sleep[m] -> TimeBucket.SLEEP
                else -> grid[m] ?: TimeBucket.UNACCOUNTED
            }
            counts[bucket] = (counts[bucket] ?: 0) + 1
        }
        return DayTimeBreakdown(counts, overflow)
    }
}
