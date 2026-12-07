package io.github.impostor343.luma.alarms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.data.db.AlarmDays
import io.github.impostor343.luma.data.db.AlarmEntity
import io.github.impostor343.luma.domain.LumaTime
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
     * Next ring time. With no days, it is the next occurrence of hour:minute (within 24 hours).
     * With days, it is the next occurrence that falls on one of those weekdays.
     */
    fun nextTriggerMillis(hour: Int, minute: Int, days: Set<Int> = emptySet()): Long {
        val zone = LumaTime.zone()
        val now = LocalDateTime.now(zone)
        val today = now.toLocalDate()
        if (days.isEmpty()) {
            var t = today.atTime(hour, minute)
            if (!t.isAfter(now)) t = t.plusDays(1)
            return t.atZone(zone).toInstant().toEpochMilli()
        }
        for (offset in 0..7) {
            val date = today.plusDays(offset.toLong())
            val t = date.atTime(hour, minute)
            if (t.isAfter(now) && date.dayOfWeek.value in days) {
                return t.atZone(zone).toInstant().toEpochMilli()
            }
        }
        return nextTriggerMillis(hour, minute)
    }

    fun schedule(context: Context, alarm: AlarmEntity) {
        if (!alarm.enabled) {
            cancel(context, alarm.id)
            return
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val trigger = nextTriggerMillis(alarm.hour, alarm.minute, AlarmDays.parse(alarm.repeatDays))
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

    fun scheduleSnooze(context: Context, alarmId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L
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
