package io.github.impostor343.luma.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

/**
 * A once-a-day summary notification at a time the person chooses in Settings.
 * It shows today's college-day label (Regular teaching / Holiday) and the number of open tasks.
 */
object DailyDigest {
    private const val PREFS = "luma_daily_digest"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val REQUEST_CODE = 9_100_000

    const val CHANNEL_ID = "luma_daily_digest"
    const val NOTIFICATION_ID = 9_100_001
    const val ACTION_DAILY_DIGEST = "io.github.impostor343.luma.ACTION_DAILY_DIGEST"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)
    fun hour(context: Context): Int = prefs(context).getInt(KEY_HOUR, 7)
    fun minute(context: Context): Int = prefs(context).getInt(KEY_MINUTE, 30)

    fun save(context: Context, enabled: Boolean, hour: Int, minute: Int) {
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putInt(KEY_HOUR, hour)
            .putInt(KEY_MINUTE, minute)
            .apply()
        if (enabled) schedule(context) else cancel(context)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Daily digest", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A daily summary at the time you choose"
                }
            )
        }
    }

    /** Schedules the next digest: today at the chosen time if still ahead, otherwise tomorrow. */
    fun schedule(context: Context) {
        if (!isEnabled(context)) return
        ensureChannel(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour(context))
            set(Calendar.MINUTE, minute(context))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val pi = pendingIntent(context)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, DailyDigestReceiver::class.java).setAction(ACTION_DAILY_DIGEST)
        return PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
