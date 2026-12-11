package io.github.impostor343.luma.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.ReminderRuleEntity
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.domain.SnoozePolicy
import io.github.impostor343.luma.scoring.LumaScoring
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs

object ReminderScheduler {
    const val CHANNEL_REMINDERS = "luma_reminders"
    const val CHANNEL_FLASH = "luma_flash_interruptions"

    const val ACTION_FIRE_REMINDER = "io.github.impostor343.luma.ACTION_FIRE_REMINDER"
    const val ACTION_MARK_DONE = "io.github.impostor343.luma.ACTION_REMINDER_DONE"
    const val ACTION_SNOOZE = "io.github.impostor343.luma.ACTION_REMINDER_SNOOZE"
    const val ACTION_DISMISS = "io.github.impostor343.luma.ACTION_REMINDER_DISMISS"
    const val ACTION_TASK_END = "io.github.impostor343.luma.ACTION_TASK_END"
    const val ACTION_FREESTYLE_CHECKIN = "io.github.impostor343.luma.ACTION_FREESTYLE_CHECKIN"
    const val ACTION_TASK_YES = "io.github.impostor343.luma.ACTION_TASK_YES"
    const val ACTION_TASK_NO = "io.github.impostor343.luma.ACTION_TASK_NO"
    const val ACTION_TASK_SNOOZE = "io.github.impostor343.luma.ACTION_TASK_SNOOZE"

    /** Every event notifies at its start time, even with no reminder rules (Google Calendar behaviour). */
    const val IMPLICIT_START_RULE_ID = "start_at_time"

    fun implicitStartRule(eventId: String) = ReminderRuleEntity(
        id = IMPLICIT_START_RULE_ID,
        eventId = eventId,
        categoryGroup = null,
        offsetValue = 0,
        offsetUnit = "MINUTES",
        offsetMinutes = 0,
        useNotification = true,
        useFlashInterruption = false,
        alarmMode = null
    )

    const val EXTRA_EVENT_ID = "extra_event_id"
    const val EXTRA_RULE_ID = "extra_rule_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_CATEGORY = "extra_category"
    const val EXTRA_USE_FLASH = "extra_use_flash"
    const val EXTRA_USE_NOTIFICATION = "extra_use_notification"
    const val EXTRA_SOUND_ENABLED = "extra_sound_enabled"
    const val EXTRA_VIBRATE_ENABLED = "extra_vibrate_enabled"
    const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
    const val EXTRA_TIME_TEXT = "extra_time_text"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_ALARM_MODE = "extra_alarm_mode"
    const val EXTRA_ALARM_URI = "extra_alarm_uri"
    const val EXTRA_SCHEDULED_DATE_ISO = "extra_scheduled_date_iso"
    const val EXTRA_SCHEDULED_START_MIN = "extra_scheduled_start_min"
    const val EXTRA_SCHEDULED_END_MIN = "extra_scheduled_end_min"
    const val EXTRA_SCHEDULED_TRIGGER_MS = "extra_scheduled_trigger_ms"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            context.getString(R.string.notification_channel_reminders),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Scheduled reminders for tasks, exams, lectures, and events"
            enableVibration(true)
        }
        val flashChannel = NotificationChannel(
            CHANNEL_FLASH,
            context.getString(R.string.notification_channel_flash),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Actionable Luma flash interruption alerts"
            enableVibration(true)
        }
        nm.createNotificationChannel(reminderChannel)
        nm.createNotificationChannel(flashChannel)
    }

    fun scheduleForEvent(
        context: Context,
        event: CalendarEventEntity,
        rules: List<ReminderRuleEntity>,
        useFlashEnd: Boolean = true,
        snoozeMinutes: Int = SnoozePolicy.DEFAULT_SNOOZE_MINUTES
    ) {
        if (event.isCompleted) {
            cancelForEvent(context, event.id, rules)
            return
        }
        // Diary entries never get reminders.
        if (event.category == "DIARY") {
            cancelForEvent(context, event.id, rules)
            return
        }
        val eventDate = runCatching { LocalDate.parse(event.dateIso) }.getOrNull() ?: return
        val startMins = event.startTimeMinutes ?: (9 * 60)
        val eventTime = LocalTime.of((startMins / 60).coerceIn(0, 23), (startMins % 60).coerceIn(0, 59))
        val eventEpochMs = LocalDateTime.of(eventDate, eventTime)
            .atZone(LumaTime.zone())
            .toInstant()
            .toEpochMilli()

        val nowMs = System.currentTimeMillis()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val timeText = timeRangeText(event.startTimeMinutes, event.endTimeMinutes)
        val safeSnooze = snoozeMinutes.coerceIn(1, 60)

        // Add an at-start notification unless the user already has one.
        val hasStartRule = rules.any { it.enabled && it.offsetMinutes == 0 }
        val effectiveRules = if (hasStartRule) rules else rules + implicitStartRule(event.id)

        for (rule in effectiveRules) {
            if (!rule.enabled) continue
            val triggerAt = eventEpochMs - rule.offsetMinutes.toLong() * 60_000L
            if (triggerAt <= nowMs - 60_000L) continue

            val reqCode = requestCodeFor(event.id, rule.id)
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_FIRE_REMINDER
                putExtra(EXTRA_EVENT_ID, event.id)
                putExtra(EXTRA_RULE_ID, rule.id)
                putExtra(EXTRA_TITLE, event.title)
                putExtra(EXTRA_CATEGORY, event.category)
                putExtra(EXTRA_USE_FLASH, rule.useFlashInterruption)
                putExtra(EXTRA_USE_NOTIFICATION, rule.useNotification)
                putExtra(EXTRA_SOUND_ENABLED, rule.soundEnabled)
                putExtra(EXTRA_VIBRATE_ENABLED, rule.vibrateEnabled)
                putExtra(EXTRA_SNOOZE_MINUTES, safeSnooze)
                putExtra(EXTRA_NOTIFICATION_ID, reqCode)
                putExtra(EXTRA_ALARM_MODE, rule.alarmMode ?: AlarmPlayer.MODE_NONE)
                putExtra(EXTRA_ALARM_URI, rule.alarmSoundUri.orEmpty())
                putExtra(EXTRA_TIME_TEXT, timeText)
                putExtra(EXTRA_SCHEDULED_DATE_ISO, event.dateIso)
                putExtra(EXTRA_SCHEDULED_START_MIN, event.startTimeMinutes ?: -1)
                putExtra(EXTRA_SCHEDULED_END_MIN, event.endTimeMinutes ?: -1)
                putExtra(EXTRA_SCHEDULED_TRIGGER_MS, triggerAt)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            scheduleAlarmCompat(alarmManager, triggerAt, pi)
        }

        // Schedule end-of-session / end-of-task Flash interruption check (Completed / Not Completed / Snooze).
        val endMins = event.endTimeMinutes
        val cat = io.github.impostor343.luma.data.model.EventCategory.fromNameOrDefault(event.category)
        val supportsEndCheck = cat.main == io.github.impostor343.luma.data.model.MainCategory.SCHEDULE ||
            cat.main == io.github.impostor343.luma.data.model.MainCategory.TASK
        if (useFlashEnd && supportsEndCheck && endMins != null && endMins > startMins) {
            val endTime = LocalTime.of((endMins / 60).coerceIn(0, 23), (endMins % 60).coerceIn(0, 59))
            val endEpochMs = LocalDateTime.of(eventDate, endTime)
                .atZone(LumaTime.zone())
                .toInstant()
                .toEpochMilli()
            if (endEpochMs > nowMs - 60_000L) {
                val primaryRule = rules.firstOrNull { it.enabled && it.offsetMinutes == 0 } ?: rules.firstOrNull { it.enabled }
                val endCode = requestCodeFor(event.id, "task_end")
                val endIntent = Intent(context, ReminderReceiver::class.java).apply {
                    action = ACTION_TASK_END
                    putExtra(EXTRA_EVENT_ID, event.id)
                    putExtra(EXTRA_TITLE, event.title)
                    putExtra(EXTRA_CATEGORY, event.category)
                    putExtra(EXTRA_TIME_TEXT, timeText)
                    putExtra(EXTRA_NOTIFICATION_ID, endCode)
                    putExtra(EXTRA_SNOOZE_MINUTES, safeSnooze)
                    putExtra(EXTRA_USE_NOTIFICATION, primaryRule?.useNotification ?: true)
                    putExtra(EXTRA_SOUND_ENABLED, primaryRule?.soundEnabled ?: true)
                    putExtra(EXTRA_VIBRATE_ENABLED, primaryRule?.vibrateEnabled ?: true)
                    putExtra(EXTRA_ALARM_MODE, primaryRule?.alarmMode ?: AlarmPlayer.MODE_NONE)
                    putExtra(EXTRA_ALARM_URI, primaryRule?.alarmSoundUri.orEmpty())
                    putExtra(EXTRA_SCHEDULED_DATE_ISO, event.dateIso)
                    putExtra(EXTRA_SCHEDULED_START_MIN, event.startTimeMinutes ?: -1)
                    putExtra(EXTRA_SCHEDULED_END_MIN, endMins)
                    putExtra(EXTRA_SCHEDULED_TRIGGER_MS, endEpochMs)
                }
                val endPi = PendingIntent.getBroadcast(
                    context,
                    endCode,
                    endIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                scheduleAlarmCompat(alarmManager, endEpochMs, endPi)
            }
        }
    }

    fun scheduleSnooze(
        context: Context,
        eventId: String,
        title: String,
        category: String,
        useFlash: Boolean,
        snoozeMinutes: Int = SnoozePolicy.DEFAULT_SNOOZE_MINUTES,
        alarmMode: String = AlarmPlayer.MODE_NONE,
        alarmUri: String = "",
        timeText: String = "",
        scheduledDateIso: String = "",
        scheduledStartMin: Int = -1,
        scheduledEndMin: Int = -1
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val safeMinutes = snoozeMinutes.coerceIn(1, 60)
        val triggerAt = System.currentTimeMillis() + safeMinutes * 60_000L
        val reqCode = requestCodeFor(eventId, "snooze")
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_FIRE_REMINDER
            putExtra(EXTRA_EVENT_ID, eventId)
            putExtra(EXTRA_RULE_ID, "snooze")
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_CATEGORY, category)
            putExtra(EXTRA_USE_FLASH, useFlash)
            putExtra(EXTRA_SNOOZE_MINUTES, safeMinutes)
            putExtra(EXTRA_NOTIFICATION_ID, reqCode)
            putExtra(EXTRA_ALARM_MODE, alarmMode)
            putExtra(EXTRA_ALARM_URI, alarmUri)
            putExtra(EXTRA_TIME_TEXT, timeText)
            putExtra(EXTRA_SCHEDULED_DATE_ISO, scheduledDateIso)
            putExtra(EXTRA_SCHEDULED_START_MIN, scheduledStartMin)
            putExtra(EXTRA_SCHEDULED_END_MIN, scheduledEndMin)
            putExtra(EXTRA_SCHEDULED_TRIGGER_MS, triggerAt)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAlarmCompat(alarmManager, triggerAt, pi)
    }

    fun scheduleTaskEndSnooze(
        context: Context,
        eventId: String,
        title: String,
        category: String,
        minutes: Int = SnoozePolicy.DEFAULT_SNOOZE_MINUTES,
        timeText: String = "",
        alarmMode: String = AlarmPlayer.MODE_NONE,
        alarmUri: String = "",
        scheduledDateIso: String = "",
        scheduledStartMin: Int = -1,
        scheduledEndMin: Int = -1
    ) {
        val safeMinutes = minutes.coerceIn(1, 60)
        val triggerAt = System.currentTimeMillis() + safeMinutes * 60_000L
        val code = requestCodeFor(eventId, "task_end_snooze")
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_TASK_END
            putExtra(EXTRA_EVENT_ID, eventId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_CATEGORY, category)
            putExtra(EXTRA_TIME_TEXT, timeText)
            putExtra(EXTRA_SNOOZE_MINUTES, safeMinutes)
            putExtra(EXTRA_ALARM_MODE, alarmMode)
            putExtra(EXTRA_ALARM_URI, alarmUri)
            putExtra(EXTRA_NOTIFICATION_ID, code)
            putExtra(EXTRA_SCHEDULED_DATE_ISO, scheduledDateIso)
            putExtra(EXTRA_SCHEDULED_START_MIN, scheduledStartMin)
            putExtra(EXTRA_SCHEDULED_END_MIN, scheduledEndMin)
            putExtra(EXTRA_SCHEDULED_TRIGGER_MS, triggerAt)
        }
        val pi = PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        scheduleAlarmCompat(manager, triggerAt, pi)
    }

    fun scheduleFreestyleCheckIn(context: Context, atMillis: Long = System.currentTimeMillis() + 60 * 60_000L) {
        val code = 824611
        val intent = Intent(context, ReminderReceiver::class.java).apply { action = ACTION_FREESTYLE_CHECKIN }
        val pi = PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        scheduleAlarmCompat(manager, atMillis, pi)
    }

    fun cancelFreestyleCheckIn(context: Context) {
        val intent = Intent(context, ReminderReceiver::class.java).apply { action = ACTION_FREESTYLE_CHECKIN }
        val pi = PendingIntent.getBroadcast(
            context, 824611, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
            pi.cancel()
        }
    }

    fun cancelForEvent(context: Context, eventId: String, rules: List<ReminderRuleEntity>) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        for (specialId in listOf("task_end", "task_end_snooze")) {
            val specialCode = requestCodeFor(eventId, specialId)
            notificationManager.cancel(specialCode)
            val specialIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_TASK_END
            }
            val specialPi = PendingIntent.getBroadcast(
                context, specialCode, specialIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (specialPi != null) {
                alarmManager.cancel(specialPi)
                specialPi.cancel()
            }
        }
        for (ruleId in rules.map { it.id } + listOf(IMPLICIT_START_RULE_ID, "snooze")) {
            val reqCode = requestCodeFor(eventId, ruleId)
            notificationManager.cancel(reqCode)
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION_FIRE_REMINDER
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
        // Clear fired-reminder dedupe markers for this event so rescheduled times fire cleanly once.
        val dedupePrefs = context.getSharedPreferences("luma_fired_reminders", Context.MODE_PRIVATE)
        val keysToRemove = dedupePrefs.all.keys.filter { it.startsWith("$eventId|") }
        if (keysToRemove.isNotEmpty()) {
            dedupePrefs.edit().apply {
                keysToRemove.forEach { remove(it) }
            }.apply()
        }
    }

    private fun scheduleAlarmCompat(alarmManager: AlarmManager, triggerAt: Long, pi: PendingIntent) {
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else true

        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }.onFailure {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    /** "09:30 - 10:15", or just the start time when there is no end time. */
    fun timeRangeText(start: Int?, end: Int?): String {
        fun fmt(minutes: Int) = LumaScoring.formatClock(minutes)
        return when {
            start == null -> ""
            end == null -> fmt(start)
            else -> "${fmt(start)} - ${fmt(end)}"
        }
    }

    fun requestCodeFor(eventId: String, ruleId: String): Int =
        abs("$eventId|$ruleId".hashCode()) % 1_000_000 + 10_000
}
