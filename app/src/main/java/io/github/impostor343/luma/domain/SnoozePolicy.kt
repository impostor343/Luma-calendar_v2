package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.CalendarEventEntity

/**
 * Pure snooze policy for LUMA scheduled events, tasks, and reminders:
 * - Default snooze duration is 5 minutes.
 * - Each snooze increments snoozeCount (deducting -2 points in LumaScoringInput).
 * - Snoozing actually pushes BOTH startTimeMinutes and endTimeMinutes (if present)
 *   forward by the snooze duration, keeping the event timeline consistent everywhere.
 */
object SnoozePolicy {
    const val DEFAULT_SNOOZE_MINUTES = 5
    const val MAX_DAY_MINUTE = 23 * 60 + 59

    fun applySnoozeToEvent(
        event: CalendarEventEntity,
        snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES,
        nowMillis: Long = System.currentTimeMillis()
    ): CalendarEventEntity {
        val delta = snoozeMinutes.coerceIn(1, 60)
        val oldStart = event.startTimeMinutes
        val oldEnd = event.endTimeMinutes

        val (newStart, newEnd) = when {
            oldStart == null -> null to oldEnd
            oldEnd != null && oldEnd > oldStart -> {
                val duration = oldEnd - oldStart
                val maxStart = (MAX_DAY_MINUTE - duration).coerceAtLeast(oldStart)
                val shiftedStart = (oldStart + delta).coerceAtMost(maxStart)
                val shiftedEnd = (shiftedStart + duration).coerceAtMost(MAX_DAY_MINUTE)
                shiftedStart to shiftedEnd
            }
            else -> {
                val shiftedStart = (oldStart + delta).coerceAtMost(MAX_DAY_MINUTE)
                shiftedStart to null
            }
        }

        return event.copy(
            startTimeMinutes = newStart,
            endTimeMinutes = newEnd,
            snoozeCount = event.snoozeCount + 1,
            updatedAt = nowMillis
        )
    }

    /**
     * Checks whether a scheduled alarm payload still matches the event's live database state.
     * Prevents edited/rescheduled events from firing or reading aloud at their old time.
     */
    fun isAlarmStillValid(
        liveEvent: CalendarEventEntity?,
        scheduledDateIso: String,
        scheduledStartMin: Int,
        scheduledEndMin: Int,
        isTaskEnd: Boolean
    ): Boolean {
        if (liveEvent == null || liveEvent.isCompleted) return false
        if (scheduledDateIso.isNotBlank() && liveEvent.dateIso != scheduledDateIso) return false
        if (scheduledStartMin >= 0 && liveEvent.startTimeMinutes != scheduledStartMin) return false
        if (isTaskEnd && scheduledEndMin >= 0 && liveEvent.endTimeMinutes != scheduledEndMin) return false
        return true
    }
}
