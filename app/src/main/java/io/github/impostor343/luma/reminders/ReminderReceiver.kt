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
import io.github.impostor343.luma.domain.SnoozePolicy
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
        val snoozeMinutes = intent.getIntExtra(
            ReminderScheduler.EXTRA_SNOOZE_MINUTES,
            SnoozePolicy.DEFAULT_SNOOZE_MINUTES
        ).coerceIn(1, 60)
        val notifId = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 10001)
        val alarmMode = intent.getStringExtra(ReminderScheduler.EXTRA_ALARM_MODE) ?: AlarmPlayer.MODE_NONE
        val alarmUri = intent.getStringExtra(ReminderScheduler.EXTRA_ALARM_URI).orEmpty()
        val timeText = intent.getStringExtra(ReminderScheduler.EXTRA_TIME_TEXT).orEmpty()
        val scheduledDateIso = intent.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_DATE_ISO).orEmpty()
        val scheduledStartMin = intent.getIntExtra(ReminderScheduler.EXTRA_SCHEDULED_START_MIN, -1)
        val scheduledEndMin = intent.getIntExtra(ReminderScheduler.EXTRA_SCHEDULED_END_MIN, -1)
        val scheduledTriggerMs = intent.getLongExtra(ReminderScheduler.EXTRA_SCHEDULED_TRIGGER_MS, 0L)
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
                val palette = FlashThemeHelper.resolve(context)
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
                        .setColor(palette.accentArgb)
                        .setSubText("Freestyle")
                        .setContentTitle("Hourly Check-In")
                        .setContentText("Log what you worked on over the past hour.")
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
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val db = LumaDatabase.getInstance(context)
                        val evt = db.calendarEventDao().getById(eventId)
                        if (evt != null && !evt.isCompleted) {
                            val rules = db.reminderRuleDao().getForEvent(eventId)
                            ReminderScheduler.cancelForEvent(context, eventId, rules)

                            // Deduct -2 pts (snoozeCount + 1) AND shift BOTH start & end times forward by snoozeMinutes
                            val shifted = SnoozePolicy.applySnoozeToEvent(evt, snoozeMinutes)
                            db.calendarEventDao().upsert(shifted)

                            val bwLink = db.bytewiseSyncDao().getSessionLinkByEventId(eventId)
                            if (bwLink != null && shifted.startTimeMinutes != null) {
                                val newEnd = shifted.endTimeMinutes ?: (shifted.startTimeMinutes + bwLink.durationLimitMinutes)
                                db.bytewiseSyncDao().upsertSessionLink(
                                    bwLink.copy(
                                        startTimeMinutes = shifted.startTimeMinutes,
                                        endTimeMinutes = newEnd,
                                        updatedAt = shifted.updatedAt
                                    )
                                )
                            }

                            // Reschedule shifted event cleanly so old time NEVER fires again and new time triggers once
                            ReminderScheduler.scheduleForEvent(
                                context = context,
                                event = shifted,
                                rules = rules,
                                useFlashEnd = bwLink?.useFlashEnd ?: true,
                                snoozeMinutes = snoozeMinutes
                            )
                            LumaWidgetUpdater.refreshAll(context)
                        } else {
                            ReminderScheduler.scheduleSnooze(
                                context = context,
                                eventId = eventId,
                                title = title,
                                category = category,
                                useFlash = useFlash,
                                snoozeMinutes = snoozeMinutes,
                                alarmMode = alarmMode,
                                alarmUri = alarmUri,
                                timeText = timeText
                            )
                        }
                    } finally {
                        pending.finish()
                    }
                }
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
                // Verify live DB state so completed or edited-time events NEVER fire or speak stale times.
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val db = LumaDatabase.getInstance(context)
                        val evt = db.calendarEventDao().getById(eventId)
                        if (!SnoozePolicy.isAlarmStillValid(
                                liveEvent = evt,
                                scheduledDateIso = scheduledDateIso,
                                scheduledStartMin = scheduledStartMin,
                                scheduledEndMin = scheduledEndMin,
                                isTaskEnd = true
                            )
                        ) return@launch

                        val liveTitle = evt?.title?.ifBlank { title } ?: title
                        val liveTimeText = if (evt != null) {
                            ReminderScheduler.timeRangeText(evt.startTimeMinutes, evt.endTimeMinutes)
                        } else timeText

                        val dedupePrefs = context.getSharedPreferences("luma_fired_reminders", Context.MODE_PRIVATE)
                        val dedupeKey = "$eventId|task_end|$scheduledTriggerMs"
                        val lastFired = dedupePrefs.getLong(dedupeKey, 0L)
                        val now = System.currentTimeMillis()
                        if (now - lastFired < 90_000L) return@launch
                        dedupePrefs.edit().putLong(dedupeKey, now).apply()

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
                                    title = liveTitle,
                                    category = category,
                                    timeText = liveTimeText,
                                    notifId = notifId,
                                    useFlash = true,
                                    taskEnd = true,
                                    snoozeMinutes = snoozeMinutes
                                )
                            }
                        }

                        if (!inQuiet && alarmMode != AlarmPlayer.MODE_NONE) {
                            val speechLabel = if (category == EventCategory.BYTEWISE.name) {
                                "Bytewise session ended: $liveTitle"
                            } else {
                                "Time is up for $liveTitle"
                            }
                            AlarmPlayer.play(context, alarmMode, alarmUri, speechLabel)
                        } else if (!inQuiet && vibrateEnabled && !soundEnabled) {
                            AlarmPlayer.play(context, AlarmPlayer.MODE_VIBRATE_ONLY, "", liveTitle)
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED
                        ) return@launch

                        ReminderScheduler.ensureChannels(context)
                        val palette = FlashThemeHelper.resolve(context)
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
                                putExtra(ReminderScheduler.EXTRA_TITLE, liveTitle)
                                putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                                putExtra(ReminderScheduler.EXTRA_TIME_TEXT, liveTimeText)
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
                            .setColor(palette.accentArgb)
                            .setSubText(if (isBytewise) "Bytewise Check" else "Session Check")
                            .setContentTitle(liveTitle)
                            .setContentText(
                                listOf(
                                    liveTimeText.ifBlank { null },
                                    if (isBytewise) "Completed, Missed (-5 pts), or Snooze ${snoozeMinutes}m (-2 pts)"
                                    else "Finished? Snooze shifts +${snoozeMinutes}m (-2 pts)"
                                ).filterNotNull().joinToString(" · ")
                            )
                            .setPriority(NotificationCompat.PRIORITY_MAX)
                            .setCategory(NotificationCompat.CATEGORY_REMINDER)
                            .setAutoCancel(false)
                            .setContentIntent(openPi)
                            .addAction(0, "Completed", yesPi)
                            .addAction(0, "Not Completed", noPi)
                            .addAction(0, "Snooze ${snoozeMinutes}m (-2 pts)", snoozeEndPi)

                        if (inQuiet || alarmMode != AlarmPlayer.MODE_NONE || (!soundEnabled && !vibrateEnabled)) {
                            builder.setSilent(true)
                        }
                        if (!inQuiet && flashEnabled && !screenOn && !respectScreenOff) {
                            builder.setFullScreenIntent(
                                FlashPopupActivity.pendingIntent(
                                    context, eventId, liveTitle, category, liveTimeText, notifId,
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
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val db = LumaDatabase.getInstance(context)
                        val evt = db.calendarEventDao().getById(eventId)
                        if (evt != null && !evt.isCompleted) {
                            val rules = db.reminderRuleDao().getForEvent(eventId)
                            ReminderScheduler.cancelForEvent(context, eventId, rules)

                            // Deduct -2 pts AND shift BOTH start & end times by +snoozeMinutes
                            val shifted = SnoozePolicy.applySnoozeToEvent(evt, snoozeMinutes)
                            db.calendarEventDao().upsert(shifted)

                            val bwLink = db.bytewiseSyncDao().getSessionLinkByEventId(eventId)
                            if (bwLink != null && shifted.startTimeMinutes != null) {
                                val newEnd = shifted.endTimeMinutes ?: (shifted.startTimeMinutes + bwLink.durationLimitMinutes)
                                db.bytewiseSyncDao().upsertSessionLink(
                                    bwLink.copy(
                                        startTimeMinutes = shifted.startTimeMinutes,
                                        endTimeMinutes = newEnd,
                                        updatedAt = shifted.updatedAt
                                    )
                                )
                            }

                            val shiftedTimeText = ReminderScheduler.timeRangeText(
                                shifted.startTimeMinutes,
                                shifted.endTimeMinutes
                            )
                            ReminderScheduler.scheduleTaskEndSnooze(
                                context = context,
                                eventId = eventId,
                                title = shifted.title,
                                category = shifted.category,
                                minutes = snoozeMinutes,
                                timeText = shiftedTimeText,
                                alarmMode = alarmMode,
                                alarmUri = alarmUri,
                                scheduledDateIso = shifted.dateIso,
                                scheduledStartMin = shifted.startTimeMinutes ?: -1,
                                scheduledEndMin = shifted.endTimeMinutes ?: -1
                            )
                            LumaWidgetUpdater.refreshAll(context)
                        } else {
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
                        }
                    } finally {
                        pending.finish()
                    }
                }
                return
            }

            ReminderScheduler.ACTION_FIRE_REMINDER -> {
                val prefs = LumaPreferences(context)
                if (isInQuietHours(prefs)) return

                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        // Validate against live DB so edited/rescheduled/completed events NEVER fire or speak twice!
                        if (eventId.isNotBlank()) {
                            val db = LumaDatabase.getInstance(context)
                            val liveEvt = db.calendarEventDao().getById(eventId)
                            if (!SnoozePolicy.isAlarmStillValid(
                                    liveEvent = liveEvt,
                                    scheduledDateIso = scheduledDateIso,
                                    scheduledStartMin = scheduledStartMin,
                                    scheduledEndMin = scheduledEndMin,
                                    isTaskEnd = false
                                )
                            ) return@launch
                        }

                        val dedupePrefs = context.getSharedPreferences("luma_fired_reminders", Context.MODE_PRIVATE)
                        val dedupeKey = "$eventId|$ruleId|$scheduledTriggerMs"
                        val lastFired = dedupePrefs.getLong(dedupeKey, 0L)
                        val now = System.currentTimeMillis()
                        if (now - lastFired < 90_000L) return@launch
                        dedupePrefs.edit().putLong(dedupeKey, now).apply()

                        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                        val flashEnabled = prefs.getWidgetPrefBoolean("flash_enabled", true)
                        val respectScreenOff = prefs.getWidgetPrefBoolean("flash_respect_screen_off", false)
                        val shouldFlash = useFlash && flashEnabled && (!respectScreenOff || pm.isInteractive)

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
                            val palette = FlashThemeHelper.resolve(context)
                            val catLabel = EventCategory.fromNameOrDefault(category).label.ifBlank { "Schedule" }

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
                                    putExtra(ReminderScheduler.EXTRA_TIME_TEXT, timeText)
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
                                .setColor(palette.accentArgb)
                                .setSubText(catLabel)
                                .setContentTitle(title)
                                .setContentText(
                                    listOf(
                                        timeText.ifBlank { null },
                                        if (shouldFlash) "Flash Alert" else "Scheduled in Luma"
                                    ).filterNotNull().joinToString(" · ")
                                )
                                .setPriority(NotificationCompat.PRIORITY_HIGH)
                                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                                .setAutoCancel(false)
                                .setContentIntent(openPi)
                                .addAction(0, context.getString(R.string.action_mark_done), donePi)
                                .addAction(0, "Snooze ${snoozeMinutes}m (-2 pts)", snoozePi)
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
                    } finally {
                        pending.finish()
                    }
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
