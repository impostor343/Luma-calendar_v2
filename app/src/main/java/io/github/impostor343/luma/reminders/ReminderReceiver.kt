package io.github.impostor343.luma.reminders

import io.github.impostor343.luma.data.model.EventCategory
import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.data.model.FreestyleState
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalTime

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val eventId = intent.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID).orEmpty()
        val ruleId = intent.getStringExtra(ReminderScheduler.EXTRA_RULE_ID).orEmpty()
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty().ifBlank { "Scheduled Task" }
        val category = intent.getStringExtra(ReminderScheduler.EXTRA_CATEGORY).orEmpty()
        val useFlash = intent.getBooleanExtra(ReminderScheduler.EXTRA_USE_FLASH, false)
        val notifId = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 10001)
        val alarmMode = intent.getStringExtra(ReminderScheduler.EXTRA_ALARM_MODE) ?: AlarmPlayer.MODE_NONE
        val alarmUri = intent.getStringExtra(ReminderScheduler.EXTRA_ALARM_URI).orEmpty()
        val timeText = intent.getStringExtra(ReminderScheduler.EXTRA_TIME_TEXT).orEmpty()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        when (action) {
            ReminderScheduler.ACTION_FREESTYLE_CHECKIN -> {
                val prefs = LumaPreferences(context)
                if (prefs.getWidgetPrefString("freestyle_state", "OFF") != FreestyleState.ON.name) {
                    ReminderScheduler.cancelFreestyleCheckIn(context)
                    return
                }

                // Schedule the next hour immediately so dismissing this panel cannot stop the cycle.
                ReminderScheduler.scheduleFreestyleCheckIn(context)
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                val respectScreenOff = prefs.getWidgetPrefBoolean("flash_respect_screen_off", false)
                val flashEnabled = prefs.getWidgetPrefBoolean("flash_enabled", true)
                if (FlashOverlayService.canShow(context) && flashEnabled && (!respectScreenOff || pm.isInteractive)) {
                    // Some Android builds can still reject a background FGS start. If that happens,
                    // fall through to the actionable notification instead of losing this check-in.
                    // The overlay is shown and the panel notification below is posted too.
                    runCatching { FlashOverlayService.showFreestyleCheckIn(context) }
                }

                // Permission/device fallback: a high-priority notification opens Luma.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) return
                ReminderScheduler.ensureChannels(context)
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_FREESTYLE_CHECKIN, true)
                }
                val openPi = PendingIntent.getActivity(context, 824611, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                nm.notify(824611, NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_FLASH)
                    .setSmallIcon(R.drawable.ic_luma_notification)
                    .setContentTitle("Luma • Hourly Freestyle check-in")
                    .setContentText("What did you do in the last hour? Tap to open Luma.")
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setAutoCancel(false)
                    .setContentIntent(openPi)
                    .build())
                return
            }
            ReminderScheduler.ACTION_DISMISS -> {
                AlarmPlayer.stopAll()
                nm.cancel(notifId)
                return
            }
            ReminderScheduler.ACTION_SNOOZE -> {
                AlarmPlayer.stopAll()
                nm.cancel(notifId)
                ReminderScheduler.scheduleSnooze(context, eventId, title, category, useFlash, 10, alarmMode, alarmUri)
                return
            }
            ReminderScheduler.ACTION_MARK_DONE -> {
                AlarmPlayer.stopAll()
                nm.cancel(notifId)
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val now = System.currentTimeMillis()
                        val db = LumaDatabase.getInstance(context)
                        db.calendarEventDao().setCompleted(eventId, true, now, now)
                        ReminderScheduler.cancelForEvent(context, eventId, db.reminderRuleDao().getForEvent(eventId))
                        LumaWidgetUpdater.refreshAll(context)
                    } finally {
                        pending.finish()
                    }
                }
                return
            }
            ReminderScheduler.ACTION_TASK_END -> {
                // The end alarm is a completion check, not an ordinary start reminder.
                // Full-screen check over any app. Falls back to the notification if overlays are not allowed.
                val screenOn = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
                if (screenOn && FlashOverlayService.canShow(context)) {
                    runCatching {
                        FlashOverlayService.show(context, eventId, title, category, timeText, notifId, false, taskEnd = true)
                    }
                }
                // Tapping its notification opens Luma directly on the Yes / No / Snooze panel.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) return

                ReminderScheduler.ensureChannels(context)
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_OPEN_EVENT_ID, eventId)
                    putExtra(MainActivity.EXTRA_FLASH_EVENT_ID, eventId)
                }
                val openPi = PendingIntent.getActivity(
                    context, notifId, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                nm.notify(
                    notifId,
                    NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_FLASH)
                        .setSmallIcon(R.drawable.ic_luma_notification)
                        .setContentTitle("Did you complete $title?")
                        .setContentText("Tap to record Yes, No, or Snooze in Luma.")
                        .setPriority(NotificationCompat.PRIORITY_MAX)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                        .setAutoCancel(false)
                        .setContentIntent(openPi)
                        .apply {
                            if (!screenOn) setFullScreenIntent(
                                FlashPopupActivity.pendingIntent(context, eventId, title, category, timeText, notifId, taskEnd = true),
                                true
                            )
                        }
                        .build()
                )
                return
            }
            ReminderScheduler.ACTION_TASK_YES -> {
                nm.cancel(notifId)
                AlarmPlayer.stopAll()
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val now = System.currentTimeMillis()
                        val db = LumaDatabase.getInstance(context)
                        db.calendarEventDao().setCompleted(eventId, true, now, now)
                        ReminderScheduler.cancelForEvent(context, eventId, db.reminderRuleDao().getForEvent(eventId))
                        LumaWidgetUpdater.refreshAll(context)
                        // Opens Luma on the review prompt for this task.
                        context.startActivity(Intent(context, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            putExtra(MainActivity.EXTRA_REVIEW_EVENT_ID, eventId)
                        })
                    } finally {
                        pending.finish()
                    }
                }
                return
            }
            ReminderScheduler.ACTION_TASK_NO -> {
                // Not finished: the task stays incomplete, so the productivity score counts it as missed.
                nm.cancel(notifId)
                AlarmPlayer.stopAll()
                return
            }
            ReminderScheduler.ACTION_TASK_SNOOZE -> {
                nm.cancel(notifId)
                AlarmPlayer.stopAll()
                ReminderScheduler.scheduleTaskEndSnooze(context, eventId, title, category, 10)
                return
            }
            ReminderScheduler.ACTION_FIRE_REMINDER -> {
                val prefs = LumaPreferences(context)
                if (prefs.getWidgetPrefBoolean("quiet_enabled", false)) {
                    val startH = prefs.getWidgetPrefInt("quiet_start", 23)
                    val endH = prefs.getWidgetPrefInt("quiet_end", 7)
                    val hour = LocalTime.now().hour
                    val inQuiet = if (startH > endH) (hour >= startH || hour < endH) else (hour in startH until endH)
                    if (inQuiet) return
                }

                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                val flashEnabled = prefs.getWidgetPrefBoolean("flash_enabled", true)
                val respectScreenOff = prefs.getWidgetPrefBoolean("flash_respect_screen_off", false)
                val shouldFlash = useFlash && flashEnabled && (!respectScreenOff || pm.isInteractive)

                val dedupePrefs = context.getSharedPreferences("luma_fired_reminders", Context.MODE_PRIVATE)
                val dedupeKey = "$eventId|$ruleId"
                val lastFired = dedupePrefs.getLong(dedupeKey, 0L)
                val now = System.currentTimeMillis()
                if (now - lastFired < 120_000L && ruleId != "snooze") return
                dedupePrefs.edit().putLong(dedupeKey, now).apply()

                // Start-time flash: a card over any app, with task details and Dismiss (no penalty).
                if (shouldFlash && pm.isInteractive && FlashOverlayService.canShow(context)) {
                    runCatching {
                        FlashOverlayService.show(context, eventId, title, category, timeText, notifId, useFlash, taskEnd = false)
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    return
                }

                ReminderScheduler.ensureChannels(context)

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_OPEN_EVENT_ID, eventId)
                    if (shouldFlash) putExtra(MainActivity.EXTRA_FLASH_EVENT_ID, eventId)
                }
                val openPi = PendingIntent.getActivity(
                    context,
                    notifId,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val donePi = PendingIntent.getBroadcast(
                    context,
                    notifId + 1,
                    Intent(context, ReminderReceiver::class.java).apply {
                        this.action = ReminderScheduler.ACTION_MARK_DONE
                        putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                        putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val snoozePi = PendingIntent.getBroadcast(
                    context,
                    notifId + 2,
                    Intent(context, ReminderReceiver::class.java).apply {
                        this.action = ReminderScheduler.ACTION_SNOOZE
                        putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                        putExtra(ReminderScheduler.EXTRA_TITLE, title)
                        putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                        putExtra(ReminderScheduler.EXTRA_USE_FLASH, useFlash)
                        putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                        putExtra(ReminderScheduler.EXTRA_ALARM_MODE, alarmMode)
                        putExtra(ReminderScheduler.EXTRA_ALARM_URI, alarmUri)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val dismissPi = PendingIntent.getBroadcast(
                    context,
                    notifId + 3,
                    Intent(context, ReminderReceiver::class.java).apply {
                        this.action = ReminderScheduler.ACTION_DISMISS
                        putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val channel = if (shouldFlash) ReminderScheduler.CHANNEL_FLASH else ReminderScheduler.CHANNEL_REMINDERS
                val builder = NotificationCompat.Builder(context, channel)
                    .setSmallIcon(R.drawable.ic_luma_notification)
                    // Watch layout: title = category, body = event title • timing.
                    .setContentTitle(
                        if (shouldFlash) {
                            "Flash Reminder: $title"
                        } else {
                            EventCategory.fromNameOrDefault(category).label.ifBlank { "Luma" }
                        }
                    )
                    .setContentText(
                        if (shouldFlash) {
                            "Tap to open task panel or mark done"
                        } else {
                            listOf(title, timeText).filter { it.isNotBlank() }.joinToString(" • ")
                        }
                    )
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setAutoCancel(false)
                    .setContentIntent(openPi)
                    .addAction(0, context.getString(R.string.action_mark_done), donePi)
                    .addAction(0, context.getString(R.string.action_dismiss), dismissPi)

                // When an alarm mode is chosen, the alarm itself makes the sound or vibration,
                // so the notification is silenced to avoid playing two sounds.
                val hasAlarm = alarmMode != AlarmPlayer.MODE_NONE
                if (hasAlarm) builder.setSilent(true)

                // Screen off: overlays cannot appear over the lock screen, so attach a
                // full-screen popup (auto-closes after 5 seconds) to this notification.
                if (shouldFlash && !pm.isInteractive) {
                    builder.setFullScreenIntent(
                        FlashPopupActivity.pendingIntent(context, eventId, title, category, timeText, notifId, taskEnd = false),
                        true
                    )
                }
                nm.notify(notifId, builder.build())

                if (hasAlarm) AlarmPlayer.play(context, alarmMode, alarmUri, title)
            }
        }
    }
}
