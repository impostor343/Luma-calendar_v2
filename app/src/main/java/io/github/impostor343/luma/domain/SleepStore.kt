package io.github.impostor343.luma.domain

import android.content.Context
import io.github.impostor343.luma.scoring.SleepRecord

/**
 * Stores sleep records in SharedPreferences, so no database change is needed.
 * One sleep can be active at a time. Finished sleeps are kept as "start|wake" pairs.
 */
class SleepStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("luma_sleep", Context.MODE_PRIVATE)

    /** Start time of the sleep in progress, or null when awake. */
    fun activeStartMs(): Long? = prefs.getLong("active_start", 0L).takeIf { it != 0L }

    fun load(): List<SleepRecord> {
        val history = prefs.getString("history", "").orEmpty()
            .split(";")
            .mapNotNull { part ->
                val pieces = part.split("|")
                if (pieces.size != 2) return@mapNotNull null
                val start = pieces[0].trim().toLongOrNull() ?: return@mapNotNull null
                val wake = pieces[1].trim().toLongOrNull() ?: return@mapNotNull null
                if (wake <= start) return@mapNotNull null
                SleepRecord(start, wake)
            }
        val active = activeStartMs()?.let { SleepRecord(it, null) }
        return history + listOfNotNull(active)
    }

    fun start(nowMs: Long) {
        if (activeStartMs() != null) return
        prefs.edit().putLong("active_start", nowMs).apply()
    }

    /**
     * Adds a past sleep. Rejected when the wake time is not after the start, is in the future,
     * or overlaps another sleep.
     */
    fun addRecord(startMs: Long, wakeMs: Long, nowMs: Long): Boolean {
        if (wakeMs <= startMs || wakeMs > nowMs) return false
        val overlaps = load().any { r ->
            val end = r.wakeMs ?: nowMs
            startMs < end && r.startMs < wakeMs
        }
        if (overlaps) return false
        val history = prefs.getString("history", "").orEmpty()
        val entry = "$startMs|$wakeMs"
        prefs.edit()
            .putString("history", if (history.isEmpty()) entry else "$history;$entry")
            .apply()
        return true
    }

    fun wake(nowMs: Long) {
        val start = activeStartMs() ?: return
        if (nowMs <= start) {
            prefs.edit().putLong("active_start", 0L).apply()
            return
        }
        val history = prefs.getString("history", "").orEmpty()
        val entry = "$start|$nowMs"
        prefs.edit()
            .putString("history", if (history.isEmpty()) entry else "$history;$entry")
            .putLong("active_start", 0L)
            .apply()
    }
}
