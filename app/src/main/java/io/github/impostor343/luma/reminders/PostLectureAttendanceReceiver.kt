package io.github.impostor343.luma.reminders

import android.Manifest
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.LumaRepository
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.LumaTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Handles post-lecture end alarms and direct Attended / Absent / Cancelled action buttons
 * tapped from the Android notification shade.
 */
class PostLectureAttendanceReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val appCtx = context.applicationContext
        val pending = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    PostLectureAttendanceManager.ACTION_PROMPT_LECTURE_END -> {
                        handleLectureEnded(appCtx, intent)
                    }
                    PostLectureAttendanceManager.ACTION_MARK_ATTENDED -> {
                        handleQuickMark(appCtx, intent, AttendanceStatus.ATTENDED)
                    }
                    PostLectureAttendanceManager.ACTION_MARK_ABSENT -> {
                        handleQuickMark(appCtx, intent, AttendanceStatus.ABSENT)
                    }
                    PostLectureAttendanceManager.ACTION_MARK_CANCELLED -> {
                        handleQuickMark(appCtx, intent, AttendanceStatus.CANCELLED)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handleLectureEnded(context: Context, intent: Intent) {
        val lectureId = intent.getStringExtra(PostLectureAttendanceManager.EXTRA_LECTURE_ID).orEmpty()
        if (lectureId.isBlank()) return

        val cfg = PostLectureAttendanceManager.loadConfig(context)
        val db = LumaDatabase.getInstance(context)
        val activeSem = db.collegeDao().getActiveSemester() ?: return
        val lecture = db.collegeDao().getLecturesForSemester(activeSem.id)
            .firstOrNull { it.id == lectureId }

        if (lecture == null) {
            PostLectureAttendanceManager.cancelLectureAlarm(context, lectureId)
            return
        }

        // Always arm next week's occurrence immediately if still enabled
        if (cfg.enabled) {
            PostLectureAttendanceManager.scheduleLecturePrompt(
                context = context,
                lecture = lecture,
                delayMinutes = cfg.delayMinutes,
                now = ZonedDateTime.now(LumaTime.zone()).plusMinutes(2)
            )
        } else {
            return
        }

        val prefs = LumaPreferences(context)
        if (cfg.respectQuietHours && isInQuietHours(prefs)) return

        val today = LocalDate.now(LumaTime.zone())
        val todayIso = today.toString()

        // Skip silently if attendance for this lecture today was already recorded
        val existing = db.collegeDao().findAttendanceRecord(activeSem.id, lecture.id, todayIso)
        if (existing != null) return

        val subjects = db.collegeDao().getSubjectsForSemester(activeSem.id)
        val subject = subjects.firstOrNull { it.id == lecture.subjectId } ?: return
        val records = db.collegeDao().getAttendanceForSemester(activeSem.id)
            .filter { it.subjectId == subject.id }
        val summary = AttendanceCalculator.calculateForSubject(
            subject = subject,
            subjectRecords = records,
            thresholdPercent = activeSem.attendanceThresholdPercent,
            todayIso = todayIso
        )

        val use24h = prefs.getWidgetPrefBoolean("use_24h_time", false)
        val timeRange = "${PostLectureAttendanceManager.formatMinutes(lecture.startTimeMinutes, use24h)} – " +
            PostLectureAttendanceManager.formatMinutes(lecture.endTimeMinutes, use24h)
        val subtitle = if (summary.totalConducted > 0) {
            "Currently ${AttendanceCalculator.smartBunkBadge(summary)}. Tap below to log."
        } else {
            "Tap Attended, Absent, or Cancelled to log."
        }

        PostLectureAttendanceManager.postPromptNotification(
            context = context,
            semesterId = activeSem.id,
            subjectId = subject.id,
            lectureId = lecture.id,
            dateIso = todayIso,
            subjectName = subject.name,
            timeRange = timeRange,
            subtitle = subtitle,
            isTest = false
        )
    }

    private suspend fun handleQuickMark(
        context: Context,
        intent: Intent,
        status: AttendanceStatus
    ) {
        val semesterId = intent.getStringExtra(PostLectureAttendanceManager.EXTRA_SEMESTER_ID).orEmpty()
        val subjectId = intent.getStringExtra(PostLectureAttendanceManager.EXTRA_SUBJECT_ID).orEmpty()
        val lectureId = intent.getStringExtra(PostLectureAttendanceManager.EXTRA_LECTURE_ID).orEmpty()
        val dateIso = intent.getStringExtra(PostLectureAttendanceManager.EXTRA_DATE_ISO).orEmpty()
            .ifBlank { LocalDate.now(LumaTime.zone()).toString() }
        val subjectName = intent.getStringExtra(PostLectureAttendanceManager.EXTRA_SUBJECT_NAME).orEmpty()
            .ifBlank { "Lecture" }
        val notifId = intent.getIntExtra(
            PostLectureAttendanceManager.EXTRA_NOTIFICATION_ID,
            PostLectureAttendanceManager.notificationIdFor(lectureId, dateIso)
        )
        val isTest = intent.getBooleanExtra(PostLectureAttendanceManager.EXTRA_IS_TEST, false)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (isTest) {
            showConfirmation(
                context = context,
                nm = nm,
                notifId = notifId,
                title = "$subjectName marked ${status.label} (Test)",
                body = "Quick Attendance action works! No test record was saved."
            )
            return
        }

        if (semesterId.isBlank() || subjectId.isBlank() || lectureId.isBlank()) {
            nm.cancel(notifId)
            return
        }

        val repo = LumaRepository(context)
        repo.markAttendance(
            semesterId = semesterId,
            subjectId = subjectId,
            lectureId = lectureId,
            dateIso = dateIso,
            status = status,
            reason = "Quick-marked from post-lecture notification"
        )

        val db = LumaDatabase.getInstance(context)
        val sem = db.collegeDao().getSemestersSnapshot().firstOrNull { it.id == semesterId }
        val subject = db.collegeDao().getSubjectsForSemester(semesterId).firstOrNull { it.id == subjectId }
        val body = if (sem != null && subject != null) {
            val records = db.collegeDao().getAttendanceForSemester(semesterId).filter { it.subjectId == subjectId }
            val summary = AttendanceCalculator.calculateForSubject(
                subject = subject,
                subjectRecords = records,
                thresholdPercent = sem.attendanceThresholdPercent,
                todayIso = dateIso
            )
            if (summary.totalConducted > 0) {
                "Updated: ${AttendanceCalculator.smartBunkBadge(summary)} (${summary.attended}/${summary.totalConducted})"
            } else {
                "Attendance logged for $dateIso."
            }
        } else {
            "Attendance logged for $dateIso."
        }

        showConfirmation(
            context = context,
            nm = nm,
            notifId = notifId,
            title = "$subjectName • ${status.label}",
            body = body
        )
    }

    private fun showConfirmation(
        context: Context,
        nm: NotificationManager,
        notifId: Int,
        title: String,
        body: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            nm.cancel(notifId)
            return
        }
        PostLectureAttendanceManager.ensureChannel(context)
        val confirm = NotificationCompat.Builder(context, PostLectureAttendanceManager.CHANNEL_ATTENDANCE_PROMPTS)
            .setSmallIcon(R.drawable.ic_luma_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(5_000L)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        nm.notify(notifId, confirm)
    }

    private fun isInQuietHours(prefs: LumaPreferences): Boolean {
        if (!prefs.getWidgetPrefBoolean("quiet_hours_enabled", false)) return false
        val start = prefs.getWidgetPrefInt("quiet_start_hour", 23)
        val end = prefs.getWidgetPrefInt("quiet_end_hour", 7)
        val hour = LocalTime.now(LumaTime.zone()).hour
        return if (start <= end) hour in start until end else (hour >= start || hour < end)
    }
}
