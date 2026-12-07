package io.github.impostor343.luma.alarms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.data.db.AlarmDays
import io.github.impostor343.luma.data.db.AlarmEntity
import io.github.impostor343.luma.domain.LumaTime
import java.time.Instant
import java.time.LocalDateTime
import kotlin.math.abs

/**
 * Uses AlarmManager.setAlarmClock, the same API that phone Clock apps use. This makes the
 * alarm ring on time with the screen off, through Doze, and shows the alarm icon in the status bar.
 */
object AlarmScheduler {
    const val ACTION_ALARM_FIRE = "io.github.impostor343.luma.ACTION_ALARM_FIRE"
    const val ACTION_SNOOZE_FIRE = "io.github.impostor343.luma.ACTION_ALARM_SNOOZE_FIRE"
    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val SNOOZE_MINUTES = 10L

    /**
     * Next ring time strictly after `now` (and strictly after `afterMillis` when skipping an occurrence).
     * With no repeat days, returns the next occurrence of hour:minute.
     * With repeat days, returns the next occurrence falling on one of those ISO weekdays (1=Mon..7=Sun).
     */
    fun nextTriggerMillis(
        hour: Int,
        minute: Int,
        days: Set<Int> = emptySet(),
        afterMillis: Long = 0L,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val zone = LumaTime.zone()
        val floorMillis = maxOf(nowMillis, afterMillis)
        val floor = Instant.ofEpochMilli(floorMillis).atZone(zone).toLocalDateTime()
        val startDate = floor.toLocalDate()
        if (days.isEmpty()) {
            var t = startDate.atTime(hour, minute)
            while (!t.isAfter(floor)) {
                t = t.plusDays(1)
            }
            return t.atZone(zone).toInstant().toEpochMilli()
        }
        for (offset in 0..14) {
            val date = startDate.plusDays(offset.toLong())
            val t = date.atTime(hour, minute)
            if (t.isAfter(floor) && date.dayOfWeek.value in days) {
                return t.atZone(zone).toInstant().toEpochMilli()
            }
        }
        return nextTriggerMillis(hour, minute, emptySet(), afterMillis, nowMillis)
    }

    fun nextTriggerMillis(alarm: AlarmEntity, nowMillis: Long = System.currentTimeMillis()): Long {
        return nextTriggerMillis(
            hour = alarm.hour,
            minute = alarm.minute,
            days = AlarmDays.parse(alarm.repeatDays),
            afterMillis = alarm.skipUntilMillis,
            nowMillis = nowMillis
        )
    }

    /** Formats remaining time like Google Clock: "7 hours and 14 minutes", "42 minutes", "less than a minute". */
    fun formatTimeUntil(triggerMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diffMs = (triggerMillis - nowMillis).coerceAtLeast(0L)
        val totalMinutes = (diffMs / 60_000L).toInt()
        if (totalMinutes < 1) return "less than a minute"
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val mins = totalMinutes % 60
        val parts = mutableListOf<String>()
        if (days > 0) parts += "$days ${if (days == 1) "day" else "days"}"
        if (hours > 0) parts += "$hours ${if (hours == 1) "hour" else "hours"}"
        if (mins > 0 && days == 0) parts += "$mins ${if (mins == 1) "minute" else "minutes"}"
        return when (parts.size) {
            0 -> "less than a minute"
            1 -> parts[0]
            else -> "${parts[0]} and ${parts[1]}"
        }
    }

    fun schedule(context: Context, alarm: AlarmEntity) {
        if (!alarm.enabled) {
            cancel(context, alarm.id)
            return
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val trigger = nextTriggerMillis(alarm)
        val openApp = PendingIntent.getActivity(
            context,
            requestCode(alarm.id),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, "alarm")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, openApp), firePendingIntent(context, alarm.id))
    }

    fun scheduleSnooze(context: Context, alarmId: String, snoozeMinutes: Int = SNOOZE_MINUTES.toInt()) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val safeMinutes = snoozeMinutes.coerceIn(1, 60)
        val at = System.currentTimeMillis() + safeMinutes * 60_000L
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, snoozePendingIntent(context, alarmId))
    }

    fun cancel(context: Context, alarmId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(firePendingIntent(context, alarmId))
        am.cancel(snoozePendingIntent(context, alarmId))
    }

    private fun firePendingIntent(context: Context, alarmId: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(alarmId),
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_ALARM_FIRE
                putExtra(EXTRA_ALARM_ID, alarmId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun snoozePendingIntent(context: Context, alarmId: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(alarmId) + 1,
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_SNOOZE_FIRE
                putExtra(EXTRA_ALARM_ID, alarmId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun requestCode(alarmId: String): Int =
        2_000_000 + (abs(alarmId.hashCode()) % 1_000_000) * 2
}
