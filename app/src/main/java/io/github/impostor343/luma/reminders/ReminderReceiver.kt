package io.github.impostor343.luma.reminders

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
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleState
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.sync.BytewiseSyncManager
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
        val useNotification = intent.getBooleanExtra(ReminderScheduler.EXTRA_USE_NOTIFICATION, true)
        val soundEnabled = intent.getBooleanExtra(ReminderScheduler.EXTRA_SOUND_ENABLED, true)
        val vibrateEnabled = intent.getBooleanExtra(ReminderScheduler.EXTRA_VIBRATE_ENABLED, true)
        val snoozeMinutes = intent.getIntExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, 10).coerceIn(1, 60)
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

                ReminderScheduler.scheduleFreestyleCheckIn(context)
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                val respectScreenOff = prefs.getWidgetPrefBoolean("flash_respect_screen_off", false)
                val flashEnabled = prefs.getWidgetPrefBoolean("flash_enabled", true)
                if (FlashOverlayService.canShow(context) && flashEnabled && (!respectScreenOff || pm.isInteractive)) {
                    runCatching { FlashOverlayService.showFreestyleCheckIn(context) }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) return
                ReminderScheduler.ensureChannels(context)
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_FREESTYLE_CHECKIN, true)
                }
                val openPi = PendingIntent.getActivity(
                    context, 824611, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                nm.notify(
                    824611,
                    NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_FLASH)
                        .setSmallIcon(R.drawable.ic_luma_notification)
                        .setContentTitle("Luma • Hourly Freestyle check-in")
                        .setContentText("What did you do in the last hour? Tap to open Luma.")
                        .setPriority(NotificationCompat.PRIORITY_MAX)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                        .setAutoCancel(false)
                        .setContentIntent(openPi)
                        .build()
                )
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
                ReminderScheduler.scheduleSnooze(context, eventId, title, category, useFlash, snoozeMinutes, alarmMode, alarmUri)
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
                        if (category == EventCategory.BYTEWISE.name || eventId.startsWith("bw_plan_")) {
                            BytewiseSyncManager(context).recordLumaCompletionForEvent(eventId, true)
                        }
                        LumaWidgetUpdater.refreshAll(context)
                    } finally {
                        pending.finish()
                    }
                }
                return
            }
            ReminderScheduler.ACTION_TASK_END -> {
                // Verify event isn't already completed before interrupting the user.
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val db = LumaDatabase.getInstance(context)
                        val evt = db.calendarEventDao().getById(eventId)
                        if (evt != null && evt.isCompleted) return@launch

                        val prefs = LumaPreferences(context)
                        val inQuiet = isInQuietHours(prefs)
                        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                        val screenOn = pm.isInteractive
                        val flashEnabled = prefs.getWidgetPrefBoolean("flash_enabled", true)
                        val respectScreenOff = prefs.getWidgetPrefBoolean("flash_respect_screen_off", false)

                        if (!inQuiet && flashEnabled && screenOn && FlashOverlayService.canShow(context)) {
                            runCatching {
                                FlashOverlayService.show(
                                    context = context,
                                    eventId = eventId,
                                    title = title,
                                    category = category,
                                    timeText = timeText,
                                    notifId = notifId,
                                    useFlash = true,
                                    taskEnd = true,
                                    snoozeMinutes = snoozeMinutes
                                )
                            }
                        }

                        if (!inQuiet && alarmMode != AlarmPlayer.MODE_NONE) {
                            val speechLabel = if (category == EventCategory.BYTEWISE.name) {
                                "Bytewise session ended: $title"
                            } else {
                                "Time is up for $title"
                            }
                            AlarmPlayer.play(context, alarmMode, alarmUri, speechLabel)
                        } else if (!inQuiet && vibrateEnabled && !soundEnabled) {
                            AlarmPlayer.play(context, AlarmPlayer.MODE_VIBRATE_ONLY, "", title)
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED
                        ) return@launch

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
                        val yesPi = PendingIntent.getBroadcast(
                            context, notifId + 11,
                            Intent(context, ReminderReceiver::class.java).apply {
                                this.action = ReminderScheduler.ACTION_TASK_YES
                                putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                                putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                                putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        val noPi = PendingIntent.getBroadcast(
                            context, notifId + 12,
                            Intent(context, ReminderReceiver::class.java).apply {
                                this.action = ReminderScheduler.ACTION_TASK_NO
                                putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                                putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                                putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        val snoozeEndPi = PendingIntent.getBroadcast(
                            context, notifId + 13,
                            Intent(context, ReminderReceiver::class.java).apply {
                                this.action = ReminderScheduler.ACTION_TASK_SNOOZE
                                putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                                putExtra(ReminderScheduler.EXTRA_TITLE, title)
                                putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                                putExtra(ReminderScheduler.EXTRA_TIME_TEXT, timeText)
                                putExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                                putExtra(ReminderScheduler.EXTRA_ALARM_MODE, alarmMode)
                                putExtra(ReminderScheduler.EXTRA_ALARM_URI, alarmUri)
                                putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                            },
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )

                        val isBytewise = category == EventCategory.BYTEWISE.name || eventId.startsWith("bw_plan_")
                        val builder = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_FLASH)
                            .setSmallIcon(R.drawable.ic_luma_notification)
                            .setContentTitle(if (isBytewise) "Bytewise session ended: $title" else "Did you complete $title?")
                            .setContentText(
                                if (isBytewise) "Completed, Not Completed (-5 pts), or Snooze ${snoozeMinutes}m?"
                                else "Tap to record Completed, Not Completed, or Snooze in Luma."
                            )
                            .setPriority(NotificationCompat.PRIORITY_MAX)
                            .setCategory(NotificationCompat.CATEGORY_REMINDER)
                            .setAutoCancel(false)
                            .setContentIntent(openPi)
                            .addAction(0, "Completed", yesPi)
                            .addAction(0, "Not Completed", noPi)
                            .addAction(0, "Snooze ${snoozeMinutes}m", snoozeEndPi)

                        if (inQuiet || alarmMode != AlarmPlayer.MODE_NONE || (!soundEnabled && !vibrateEnabled)) {
                            builder.setSilent(true)
                        }
                        if (!inQuiet && flashEnabled && !screenOn && !respectScreenOff) {
                            builder.setFullScreenIntent(
                                FlashPopupActivity.pendingIntent(
                                    context, eventId, title, category, timeText, notifId,
                                    taskEnd = true, snoozeMinutes = snoozeMinutes
                                ),
                                true
                            )
                        }
                        nm.notify(notifId, builder.build())
                    } finally {
                        pending.finish()
                    }
                }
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
                        if (category == EventCategory.BYTEWISE.name || eventId.startsWith("bw_plan_")) {
                            BytewiseSyncManager(context).recordLumaCompletionForEvent(eventId, true)
                        }
                        LumaWidgetUpdater.refreshAll(context)
                        // Opens Luma directly on the Review & Notes prompt for this completed task/session.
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
                // Not completed: task remains incomplete so scoring deducts (-5 for Bytewise / skipped penalty).
                nm.cancel(notifId)
                AlarmPlayer.stopAll()
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        if (category == EventCategory.BYTEWISE.name || eventId.startsWith("bw_plan_")) {
                            BytewiseSyncManager(context).recordLumaMissedForEvent(eventId)
                        }
                        LumaWidgetUpdater.refreshAll(context)
                    } finally {
                        pending.finish()
                    }
                }
                return
            }
            ReminderScheduler.ACTION_TASK_SNOOZE -> {
                nm.cancel(notifId)
                AlarmPlayer.stopAll()
                ReminderScheduler.scheduleTaskEndSnooze(
                    context = context,
                    eventId = eventId,
                    title = title,
                    category = category,
                    minutes = snoozeMinutes,
                    timeText = timeText,
                    alarmMode = alarmMode,
                    alarmUri = alarmUri
                )
                return
            }
            ReminderScheduler.ACTION_FIRE_REMINDER -> {
                val prefs = LumaPreferences(context)
                if (isInQuietHours(prefs)) return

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

                if (shouldFlash && pm.isInteractive && FlashOverlayService.canShow(context)) {
                    runCatching {
                        FlashOverlayService.show(
                            context = context,
                            eventId = eventId,
                            title = title,
                            category = category,
                            timeText = timeText,
                            notifId = notifId,
                            useFlash = useFlash,
                            taskEnd = false,
                            snoozeMinutes = snoozeMinutes
                        )
                    }
                }

                val hasAlarm = alarmMode != AlarmPlayer.MODE_NONE
                val shouldVibrateFallback = !hasAlarm && vibrateEnabled && !soundEnabled

                if (useNotification && (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED)
                ) {
                    ReminderScheduler.ensureChannels(context)

                    val openIntent = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        putExtra(MainActivity.EXTRA_OPEN_EVENT_ID, eventId)
                        if (shouldFlash) putExtra(MainActivity.EXTRA_FLASH_EVENT_ID, eventId)
                    }
                    val openPi = PendingIntent.getActivity(
                        context, notifId, openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val donePi = PendingIntent.getBroadcast(
                        context, notifId + 1,
                        Intent(context, ReminderReceiver::class.java).apply {
                            this.action = ReminderScheduler.ACTION_MARK_DONE
                            putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                            putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                            putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val snoozePi = PendingIntent.getBroadcast(
                        context, notifId + 2,
                        Intent(context, ReminderReceiver::class.java).apply {
                            this.action = ReminderScheduler.ACTION_SNOOZE
                            putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                            putExtra(ReminderScheduler.EXTRA_TITLE, title)
                            putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                            putExtra(ReminderScheduler.EXTRA_USE_FLASH, useFlash)
                            putExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                            putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                            putExtra(ReminderScheduler.EXTRA_ALARM_MODE, alarmMode)
                            putExtra(ReminderScheduler.EXTRA_ALARM_URI, alarmUri)
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val dismissPi = PendingIntent.getBroadcast(
                        context, notifId + 3,
                        Intent(context, ReminderReceiver::class.java).apply {
                            this.action = ReminderScheduler.ACTION_DISMISS
                            putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val channel = if (shouldFlash) ReminderScheduler.CHANNEL_FLASH else ReminderScheduler.CHANNEL_REMINDERS
                    val builder = NotificationCompat.Builder(context, channel)
                        .setSmallIcon(R.drawable.ic_luma_notification)
                        .setContentTitle(
                            if (shouldFlash) {
                                "Flash Reminder: $title"
                            } else {
                                EventCategory.fromNameOrDefault(category).label.ifBlank { "Luma" }
                            }
                        )
                        .setContentText(
                            if (shouldFlash) {
                                listOf(timeText.ifBlank { null }, "Tap to open task panel or mark done")
                                    .filterNotNull().joinToString(" • ")
                            } else {
                                listOf(title, timeText).filter { it.isNotBlank() }.joinToString(" • ")
                            }
                        )
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_REMINDER)
                        .setAutoCancel(false)
                        .setContentIntent(openPi)
                        .addAction(0, context.getString(R.string.action_mark_done), donePi)
                        .addAction(0, "Snooze ${snoozeMinutes}m", snoozePi)
                        .addAction(0, context.getString(R.string.action_dismiss), dismissPi)

                    if (hasAlarm || (!soundEnabled && !vibrateEnabled) || shouldVibrateFallback) {
                        builder.setSilent(true)
                    }

                    if (shouldFlash && !pm.isInteractive) {
                        builder.setFullScreenIntent(
                            FlashPopupActivity.pendingIntent(
                                context, eventId, title, category, timeText, notifId,
                                taskEnd = false, snoozeMinutes = snoozeMinutes
                            ),
                            true
                        )
                    }
                    nm.notify(notifId, builder.build())
                }

                if (hasAlarm) {
                    AlarmPlayer.play(context, alarmMode, alarmUri, title)
                } else if (shouldVibrateFallback) {
                    AlarmPlayer.play(context, AlarmPlayer.MODE_VIBRATE_ONLY, "", title)
                }
            }
        }
    }

    private fun isInQuietHours(prefs: LumaPreferences): Boolean {
        if (!prefs.getWidgetPrefBoolean("quiet_enabled", false)) return false
        val startH = prefs.getWidgetPrefInt("quiet_start", 23)
        val endH = prefs.getWidgetPrefInt("quiet_end", 7)
        val hour = LocalTime.now().hour
        return if (startH > endH) (hour >= startH || hour < endH) else (hour in startH until endH)
    }
}
