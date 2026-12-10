package io.github.impostor343.luma.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.LumaTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale

data class PostLecturePromptConfig(
    val enabled: Boolean = true,
    val delayMinutes: Int = 0,
    val respectQuietHours: Boolean = true
)

/**
 * Schedules silent, gentle post-lecture notifications right when each scheduled college lecture ends,
 * allowing direct 1-tap Attended / Absent / Cancelled marking from the notification shade.
 */
object PostLectureAttendanceManager {
    const val CHANNEL_ATTENDANCE_PROMPTS = "luma_attendance_prompts"

    const val ACTION_PROMPT_LECTURE_END = "io.github.impostor343.luma.ACTION_POST_LECTURE_PROMPT"
    const val ACTION_MARK_ATTENDED = "io.github.impostor343.luma.ACTION_QUICK_ATT_ATTENDED"
    const val ACTION_MARK_ABSENT = "io.github.impostor343.luma.ACTION_QUICK_ATT_ABSENT"
    const val ACTION_MARK_CANCELLED = "io.github.impostor343.luma.ACTION_QUICK_ATT_CANCELLED"

    const val EXTRA_SEMESTER_ID = "extra_pl_semester_id"
    const val EXTRA_SUBJECT_ID = "extra_pl_subject_id"
    const val EXTRA_LECTURE_ID = "extra_pl_lecture_id"
    const val EXTRA_DATE_ISO = "extra_pl_date_iso"
    const val EXTRA_SUBJECT_NAME = "extra_pl_subject_name"
    const val EXTRA_TIME_RANGE = "extra_pl_time_range"
    const val EXTRA_NOTIFICATION_ID = "extra_pl_notif_id"
    const val EXTRA_IS_TEST = "extra_pl_is_test"

    private const val PREFS = "luma_post_lecture_prompts"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DELAY_MINUTES = "delay_minutes"
    private const val KEY_RESPECT_QUIET = "respect_quiet_hours"
    private const val KEY_ARMED_IDS = "armed_lecture_ids"

    fun loadConfig(context: Context): PostLecturePromptConfig {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return PostLecturePromptConfig(
            enabled = p.getBoolean(KEY_ENABLED, true),
            delayMinutes = p.getInt(KEY_DELAY_MINUTES, 0).coerceIn(0, 30),
            respectQuietHours = p.getBoolean(KEY_RESPECT_QUIET, true)
        )
    }

    fun updateConfig(
        context: Context,
        enabled: Boolean? = null,
        delayMinutes: Int? = null,
        respectQuietHours: Boolean? = null
    ): PostLecturePromptConfig {
        val app = context.applicationContext
        val current = loadConfig(app)
        val next = current.copy(
            enabled = enabled ?: current.enabled,
            delayMinutes = (delayMinutes ?: current.delayMinutes).coerceIn(0, 30),
            respectQuietHours = respectQuietHours ?: current.respectQuietHours
        )
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, next.enabled)
            .putInt(KEY_DELAY_MINUTES, next.delayMinutes)
            .putBoolean(KEY_RESPECT_QUIET, next.respectQuietHours)
            .apply()
        return next
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ATTENDANCE_PROMPTS,
            context.getString(R.string.notification_channel_attendance),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Silent post-lecture prompts to mark attendance directly from the notification shade"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    /**
     * Pure helper returning the next trigger epoch millis for a weekly lecture's end time + delay.
     * [dayOfWeek] follows ISO-8601 (1 = Monday .. 7 = Sunday).
     */
    fun nextLectureEndMillis(
        dayOfWeek: Int,
        endTimeMinutes: Int,
        delayMinutes: Int,
        now: ZonedDateTime
    ): Long {
        val targetDow = DayOfWeek.of(dayOfWeek.coerceIn(1, 7))
        val safeEnd = endTimeMinutes.coerceIn(0, 23 * 60 + 59)
        val safeDelay = delayMinutes.coerceIn(0, 60)

        var daysDelta = (targetDow.value - now.dayOfWeek.value + 7) % 7
        var candidate = now.toLocalDate()
            .plusDays(daysDelta.toLong())
            .atTime(LocalTime.of(safeEnd / 60, safeEnd % 60))
            .plusMinutes(safeDelay.toLong())
            .atZone(now.zone)

        if (!candidate.isAfter(now.plusSeconds(15))) {
            daysDelta += 7
            candidate = now.toLocalDate()
                .plusDays(daysDelta.toLong())
                .atTime(LocalTime.of(safeEnd / 60, safeEnd % 60))
                .plusMinutes(safeDelay.toLong())
                .atZone(now.zone)
        }
        return candidate.toInstant().toEpochMilli()
    }

    /**
     * Cancels stale lecture alarms and schedules post-lecture prompts for all lectures in the active semester.
     */
    suspend fun rescheduleAll(context: Context): Int {
        val app = context.applicationContext
        ensureChannel(app)
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cfg = loadConfig(app)
        val previousIds = prefs.getStringSet(KEY_ARMED_IDS, emptySet()).orEmpty().toSet()

        if (!cfg.enabled) {
            previousIds.forEach { cancelLectureAlarm(app, it) }
            prefs.edit().putStringSet(KEY_ARMED_IDS, emptySet()).apply()
            return 0
        }

        val db = LumaDatabase.getInstance(app)
        val activeSem = db.collegeDao().getActiveSemester()
        if (activeSem == null) {
            previousIds.forEach { cancelLectureAlarm(app, it) }
            prefs.edit().putStringSet(KEY_ARMED_IDS, emptySet()).apply()
            return 0
        }

        val lectures = db.collegeDao().getLecturesForSemester(activeSem.id)
        val currentIds = lectures.map { it.id }.toSet()

        // Cancel alarms for deleted or inactive-semester lectures
        (previousIds - currentIds).forEach { staleId ->
            cancelLectureAlarm(app, staleId)
        }

        val now = ZonedDateTime.now(LumaTime.zone())
        lectures.forEach { lecture ->
            scheduleLecturePrompt(app, lecture, cfg.delayMinutes, now)
        }

        prefs.edit().putStringSet(KEY_ARMED_IDS, currentIds).apply()
        return lectures.size
    }

    fun scheduleLecturePrompt(
        context: Context,
        lecture: TimetableLectureEntity,
        delayMinutes: Int = loadConfig(context).delayMinutes,
        now: ZonedDateTime = ZonedDateTime.now(LumaTime.zone())
    ) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = nextLectureEndMillis(
            dayOfWeek = lecture.dayOfWeek,
            endTimeMinutes = lecture.endTimeMinutes,
            delayMinutes = delayMinutes,
            now = now
        )
        val pi = alarmPendingIntent(app, lecture.id, lecture.semesterId, lecture.subjectId)
        scheduleAlarmCompat(am, triggerAt, pi)
    }

    fun cancelLectureAlarm(context: Context, lectureId: String) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(app, PostLectureAttendanceReceiver::class.java).apply {
            action = ACTION_PROMPT_LECTURE_END
        }
        val pi = PendingIntent.getBroadcast(
            app,
            alarmRequestCode(lectureId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }

    /** Dismisses an active post-lecture notification when attendance is marked inside the app/widget. */
    fun dismissNotification(context: Context, lectureId: String, dateIso: String) {
        val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.cancel(notificationIdFor(lectureId, dateIso))
    }

    /**
     * Posts the silent/gentle post-lecture notification with direct Attended / Absent / Cancelled actions.
     * Returns true if posted, false if notification permission is not granted.
     */
    fun postPromptNotification(
        context: Context,
        semesterId: String,
        subjectId: String,
        lectureId: String,
        dateIso: String,
        subjectName: String,
        timeRange: String,
        subtitle: String,
        isTest: Boolean = false
    ): Boolean {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        ensureChannel(app)
        val notifId = if (isTest) TEST_NOTIF_ID else notificationIdFor(lectureId, dateIso)

        val openIntent = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, "college")
            if (!isTest) {
                putExtra(MainActivity.EXTRA_OPEN_LECTURE_ID, lectureId)
                putExtra(MainActivity.EXTRA_OPEN_LECTURE_DATE, dateIso)
            }
        }
        val openPi = PendingIntent.getActivity(
            app,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun actionPi(action: String, offset: Int): PendingIntent {
            val intent = Intent(app, PostLectureAttendanceReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_SEMESTER_ID, semesterId)
                putExtra(EXTRA_SUBJECT_ID, subjectId)
                putExtra(EXTRA_LECTURE_ID, lectureId)
                putExtra(EXTRA_DATE_ISO, dateIso)
                putExtra(EXTRA_SUBJECT_NAME, subjectName)
                putExtra(EXTRA_TIME_RANGE, timeRange)
                putExtra(EXTRA_NOTIFICATION_ID, notifId)
                putExtra(EXTRA_IS_TEST, isTest)
            }
            return PendingIntent.getBroadcast(
                app,
                notifId + offset,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val title = if (isTest) "Class ended • $subjectName (Test)" else "Class ended • $subjectName"
        val body = buildString {
            if (timeRange.isNotBlank()) append(timeRange).append(" • ")
            append(subtitle)
        }

        val notification = NotificationCompat.Builder(app, CHANNEL_ATTENDANCE_PROMPTS)
            .setSmallIcon(R.drawable.ic_luma_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, app.getString(R.string.action_attended), actionPi(ACTION_MARK_ATTENDED, 1))
            .addAction(0, app.getString(R.string.action_absent), actionPi(ACTION_MARK_ABSENT, 2))
            .addAction(0, app.getString(R.string.action_cancelled), actionPi(ACTION_MARK_CANCELLED, 3))
            .build()

        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notifId, notification)
        return true
    }

    /** Sends a preview prompt using the first real subject/lecture if available, or a harmless sample test. */
    suspend fun sendTestPrompt(context: Context): Boolean {
        val app = context.applicationContext
        val db = LumaDatabase.getInstance(app)
        val sem = db.collegeDao().getActiveSemester()
        val subjects = if (sem != null) db.collegeDao().getSubjectsForSemester(sem.id) else emptyList()
        val sampleSub = subjects.firstOrNull()
        val todayIso = LocalDate.now(LumaTime.zone()).toString()
        val subtitle = if (sem != null && sampleSub != null) {
            val records = db.collegeDao().getAttendanceForSemester(sem.id).filter { it.subjectId == sampleSub.id }
            val summary = AttendanceCalculator.calculateForSubject(sampleSub, records, sem.attendanceThresholdPercent, todayIso)
            if (summary.totalConducted > 0) {
                "${AttendanceCalculator.smartBunkBadge(summary)} — tap Attended, Absent, or Cancelled below."
            } else {
                "Tap Attended, Absent, or Cancelled right from the shade."
            }
        } else {
            "Tap Attended, Absent, or Cancelled right from the shade."
        }
        return postPromptNotification(
            context = app,
            semesterId = sem?.id ?: "test_sem",
            subjectId = sampleSub?.id ?: "test_sub",
            lectureId = "test_lecture",
            dateIso = todayIso,
            subjectName = sampleSub?.name ?: "Operating Systems",
            timeRange = "10:00 AM – 11:00 AM",
            subtitle = subtitle,
            isTest = true
        )
    }

    fun alarmRequestCode(lectureId: String): Int =
        ("pl_alarm|$lectureId".hashCode() and 0x7fffffff) % 400_000 + 2_100_000

    fun notificationIdFor(lectureId: String, dateIso: String): Int =
        ("pl_notif|$lectureId|$dateIso".hashCode() and 0x7fffffff) % 400_000 + 2_600_000

    private const val TEST_NOTIF_ID = 2_999_901

    private fun alarmPendingIntent(
        context: Context,
        lectureId: String,
        semesterId: String,
        subjectId: String
    ): PendingIntent {
        val intent = Intent(context, PostLectureAttendanceReceiver::class.java).apply {
            action = ACTION_PROMPT_LECTURE_END
            putExtra(EXTRA_LECTURE_ID, lectureId)
            putExtra(EXTRA_SEMESTER_ID, semesterId)
            putExtra(EXTRA_SUBJECT_ID, subjectId)
        }
        return PendingIntent.getBroadcast(
            context,
            alarmRequestCode(lectureId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
            runCatching { alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
        }
    }

    fun formatMinutes(mins: Int, use24h: Boolean): String {
        val h24 = (mins / 60).coerceIn(0, 23)
        val m = (mins % 60).coerceIn(0, 59)
        if (use24h) return String.format(Locale.US, "%02d:%02d", h24, m)
        val amPm = if (h24 >= 12) "PM" else "AM"
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return String.format(Locale.US, "%d:%02d %s", h12, m, amPm)
    }
}
