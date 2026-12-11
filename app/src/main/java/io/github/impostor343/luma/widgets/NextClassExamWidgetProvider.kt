package io.github.impostor343.luma.widgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import io.github.impostor343.luma.LumaApplication
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.domain.NextUpItem
import io.github.impostor343.luma.domain.NextUpSelector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Widget E (4×4): Focused Single-Item Next Lecture / Exam / Submission Widget.
 * - Shows ONLY the single chronologically next lecture, exam, submission, or custom-tagged college item.
 * - Big prominent Subject Initials + Tag Pill (Lecture / Exam / Submission / Custom).
 * - Live countdown timer directly underneath.
 * - Class & Floor underneath the timer.
 * - Direct 1-tap Skipped & Attended buttons (no app open needed) synced through LumaRepository.markAttendance,
 *   automatically advancing to the next lecture/exam once marked or once time passes.
 */
class NextClassExamWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        updateWidgets(context, appWidgetManager, appWidgetIds) {
            pendingResult.finish()
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pendingResult = goAsync()
        updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId)) {
            pendingResult.finish()
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_MARK_ATTENDED, ACTION_MARK_SKIPPED -> {
                val semesterId = intent.getStringExtra(EXTRA_SEMESTER_ID).orEmpty()
                val subjectId = intent.getStringExtra(EXTRA_SUBJECT_ID).orEmpty()
                val lectureId = intent.getStringExtra(EXTRA_LECTURE_ID).orEmpty()
                val dateIso = intent.getStringExtra(EXTRA_DATE_ISO).orEmpty()
                if (semesterId.isBlank() || subjectId.isBlank() || lectureId.isBlank() || dateIso.isBlank()) return

                val status = if (intent.action == ACTION_MARK_ATTENDED) {
                    AttendanceStatus.ATTENDED
                } else {
                    AttendanceStatus.ABSENT
                }
                val reason = if (status == AttendanceStatus.ATTENDED) {
                    "Marked Attended from Next Up widget"
                } else {
                    "Marked Skipped from Next Up widget"
                }
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val repo = (context.applicationContext as LumaApplication).repository
                        repo.markAttendance(
                            semesterId = semesterId,
                            subjectId = subjectId,
                            lectureId = lectureId,
                            dateIso = dateIso,
                            status = status,
                            reason = reason
                        )
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ACTION_MARK_EVENT_DONE -> {
                val eventId = intent.getStringExtra(EXTRA_EVENT_ID).orEmpty()
                if (eventId.isBlank()) return
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val appCtx = context.applicationContext
                        val db = LumaDatabase.getInstance(appCtx)
                        val evt = db.calendarEventDao().getById(eventId)
                        if (evt != null && !evt.isCompleted) {
                            val repo = (appCtx as LumaApplication).repository
                            repo.toggleEventCompleted(evt, true)
                        } else {
                            LumaWidgetUpdater.refreshAll(appCtx)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ACTION_AUTO_ADVANCE -> {
                val pendingResult = goAsync()
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, NextClassExamWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    updateWidgets(context, mgr, ids) { pendingResult.finish() }
                } else {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_MARK_ATTENDED = "io.github.impostor343.luma.WIDGET_NEXTUP_MARK_ATTENDED"
        const val ACTION_MARK_SKIPPED = "io.github.impostor343.luma.WIDGET_NEXTUP_MARK_SKIPPED"
        const val ACTION_MARK_EVENT_DONE = "io.github.impostor343.luma.WIDGET_NEXTUP_MARK_EVENT_DONE"
        const val ACTION_AUTO_ADVANCE = "io.github.impostor343.luma.WIDGET_NEXTUP_AUTO_ADVANCE"

        private const val EXTRA_SEMESTER_ID = "extra_nu_sem_id"
        private const val EXTRA_SUBJECT_ID = "extra_nu_sub_id"
        private const val EXTRA_LECTURE_ID = "extra_nu_lec_id"
        private const val EXTRA_DATE_ISO = "extra_nu_date_iso"
        private const val EXTRA_EVENT_ID = "extra_nu_evt_id"

        private const val AUTO_ADVANCE_REQ_CODE = 4590

        fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            onComplete: () -> Unit = {}
        ) {
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = LumaDatabase.getInstance(appCtx)
                    val prefs = LumaPreferences(appCtx)
                    val use24h = prefs.getWidgetPrefBoolean("use_24h_time", false)

                    val zone = LumaTime.zone()
                    val now = ZonedDateTime.now(zone)
                    val nowMillis = now.toInstant().toEpochMilli()
                    val today = now.toLocalDate()
                    val todayIso = today.toString()

                    val activeSem = db.collegeDao().getActiveSemester()
                    val subjects = if (activeSem != null) db.collegeDao().getSubjectsForSemester(activeSem.id) else emptyList()
                    val lectures = if (activeSem != null) db.collegeDao().getLecturesForSemester(activeSem.id) else emptyList()
                    val attendance = if (activeSem != null) db.collegeDao().getAttendanceForSemester(activeSem.id) else emptyList()
                    val threshold = activeSem?.attendanceThresholdPercent ?: 70
                    val events = db.calendarEventDao().getAllSnapshot()

                    val nextItem = NextUpSelector.findNextSingleItem(
                        lectures = lectures,
                        subjects = subjects,
                        attendanceRecords = attendance,
                        events = events,
                        now = now,
                        use24h = use24h
                    )

                    val overallSummary = AttendanceCalculator.calculateOverall(subjects, attendance, threshold, todayIso)
                    val attendanceBySubject = attendance.groupBy { it.subjectId }

                    // Schedule next boundary refresh so the widget automatically flips after start/end
                    if (nextItem != null) {
                        val boundaryMs = if (nextItem.isOngoing) nextItem.endEpochMillis else nextItem.startEpochMillis
                        scheduleAutoAdvance(appCtx, boundaryMs + 2_000L)
                    } else {
                        cancelAutoAdvance(appCtx)
                    }

                    val openCollegePi = PendingIntent.getActivity(
                        appCtx, 4501,
                        Intent(appCtx, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(MainActivity.EXTRA_OPEN_TAB, "college")
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    for (widgetId in appWidgetIds) {
                        val rv = RemoteViews(appCtx.packageName, R.layout.widget_next_class_exam)
                        rv.setOnClickPendingIntent(R.id.nce_widget_root, openCollegePi)

                        if (nextItem == null) {
                            rv.setTextViewText(R.id.nce_tag_badge, "ALL CLEAR")
                            rv.setTextColor(R.id.nce_tag_badge, Color.parseColor("#1A7F55"))
                            rv.setTextViewText(R.id.nce_sync_bunk_badge, AttendanceCalculator.smartBunkBadge(overallSummary))
                            rv.setTextColor(R.id.nce_sync_bunk_badge, Color.parseColor("#475569"))

                            rv.setTextViewText(R.id.nce_big_initials, "FREE")
                            rv.setTextColor(R.id.nce_big_initials, Color.parseColor("#334155"))
                            rv.setTextViewText(R.id.nce_subject_subtitle, activeSem?.name ?: "No upcoming lectures or exams")

                            rv.setTextViewText(R.id.nce_timer_prefix, "")
                            rv.setViewVisibility(R.id.nce_timer_chronometer, View.GONE)
                            rv.setViewVisibility(R.id.nce_timer_fallback, View.VISIBLE)
                            rv.setTextViewText(R.id.nce_timer_fallback, "Nothing queued next")

                            rv.setTextViewText(R.id.nce_class_floor_text, "Tap to open College timetable")
                            rv.setTextViewText(R.id.nce_time_slot_text, "Add lectures, exams, or submissions")
                            rv.setViewVisibility(R.id.nce_actions_row, View.GONE)
                            rv.setOnClickPendingIntent(R.id.nce_hero_container, openCollegePi)
                        } else {
                            // Tag pill
                            rv.setTextViewText(R.id.nce_tag_badge, nextItem.tagLabel)
                            rv.setTextColor(R.id.nce_tag_badge, tagTextColor(nextItem.tagLabel))

                            // Live synced Smart Bunk badge for this subject (or overall if event has no subject)
                            val subjectSummary = nextItem.subject?.let { sub ->
                                AttendanceCalculator.calculateForSubject(
                                    subject = sub,
                                    subjectRecords = attendanceBySubject[sub.id].orEmpty(),
                                    thresholdPercent = threshold,
                                    todayIso = todayIso
                                )
                            } ?: overallSummary

                            rv.setTextViewText(R.id.nce_sync_bunk_badge, AttendanceCalculator.smartBunkBadge(subjectSummary))
                            rv.setTextColor(
                                R.id.nce_sync_bunk_badge,
                                when {
                                    subjectSummary.totalConducted == 0 -> Color.parseColor("#64748B")
                                    subjectSummary.isBelowThreshold -> Color.parseColor("#C6383F")
                                    subjectSummary.isNearThreshold -> Color.parseColor("#B86B11")
                                    else -> Color.parseColor("#1A7F55")
                                }
                            )

                            // Huge Subject Initials + Full Subject / Event subtitle
                            rv.setTextViewText(R.id.nce_big_initials, nextItem.initials)
                            rv.setTextColor(R.id.nce_big_initials, parseColorSafe(nextItem.accentHex, "#0F172A"))
                            rv.setTextViewText(R.id.nce_subject_subtitle, nextItem.fullTitle)

                            // Live Countdown Timer
                            val targetMs = if (nextItem.isOngoing) nextItem.endEpochMillis else nextItem.startEpochMillis
                            val deltaMs = (targetMs - nowMillis).coerceAtLeast(0L)
                            val twentyFourHoursMs = 24L * 60L * 60L * 1000L

                            if (deltaMs in 1L..twentyFourHoursMs) {
                                rv.setTextViewText(
                                    R.id.nce_timer_prefix,
                                    if (nextItem.isOngoing) "LIVE · ENDS IN  " else "STARTS IN  "
                                )
                                rv.setTextColor(
                                    R.id.nce_timer_prefix,
                                    if (nextItem.isOngoing) Color.parseColor("#C6383F") else Color.parseColor("#0B57D0")
                                )
                                rv.setViewVisibility(R.id.nce_timer_chronometer, View.VISIBLE)
                                rv.setViewVisibility(R.id.nce_timer_fallback, View.GONE)
                                val baseElapsed = SystemClock.elapsedRealtime() + deltaMs
                                rv.setChronometer(R.id.nce_timer_chronometer, baseElapsed, null, true)
                                rv.setChronometerCountDown(R.id.nce_timer_chronometer, true)
                            } else {
                                rv.setViewVisibility(R.id.nce_timer_chronometer, View.GONE)
                                rv.setViewVisibility(R.id.nce_timer_fallback, View.VISIBLE)
                                val itemDate = runCatching { LocalDate.parse(nextItem.dateIso) }.getOrNull()
                                val daysAway = if (itemDate != null) ChronoUnit.DAYS.between(today, itemDate).toInt() else 0
                                val hoursRem = ((deltaMs / (60L * 60L * 1000L)) % 24L).toInt()
                                val fallbackText = when {
                                    daysAway <= 0 -> "TODAY"
                                    daysAway == 1 -> "TOMORROW"
                                    else -> "IN ${daysAway}D ${hoursRem}H"
                                }
                                rv.setTextViewText(R.id.nce_timer_prefix, "")
                                rv.setTextViewText(R.id.nce_timer_fallback, fallbackText)
                                rv.setTextColor(
                                    R.id.nce_timer_fallback,
                                    if (daysAway <= 1) Color.parseColor("#B86B11") else Color.parseColor("#0F3566")
                                )
                            }

                            // Class & Floor + Day/Time Slot
                            val locDisplay = nextItem.locationLine.ifBlank { "Class & Floor not set" }
                            rv.setTextViewText(R.id.nce_class_floor_text, locDisplay)

                            val itemDate = runCatching { LocalDate.parse(nextItem.dateIso) }.getOrNull()
                            val dayPrefix = when {
                                itemDate == null || itemDate == today -> "Today"
                                itemDate == today.plusDays(1) -> "Tomorrow"
                                else -> itemDate.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) +
                                    " ${itemDate.dayOfMonth} " +
                                    itemDate.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                            }
                            rv.setTextViewText(R.id.nce_time_slot_text, "$dayPrefix • ${nextItem.timeRangeText}")

                            // Hero tap opens the specific lecture/event/subject
                            val heroPi = when (nextItem) {
                                is NextUpItem.LectureItem -> PendingIntent.getActivity(
                                    appCtx, 4502,
                                    Intent(appCtx, MainActivity::class.java).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                        putExtra(MainActivity.EXTRA_OPEN_LECTURE_ID, nextItem.lecture.id)
                                        putExtra(MainActivity.EXTRA_OPEN_LECTURE_DATE, nextItem.dateIso)
                                    },
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                                is NextUpItem.EventItem -> PendingIntent.getActivity(
                                    appCtx, 4503,
                                    Intent(appCtx, MainActivity::class.java).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                        putExtra(MainActivity.EXTRA_OPEN_EVENT_ID, nextItem.event.id)
                                    },
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            }
                            rv.setOnClickPendingIntent(R.id.nce_hero_container, heroPi)

                            // Bottom 1-Tap Action Buttons (no app open required!)
                            rv.setViewVisibility(R.id.nce_actions_row, View.VISIBLE)
                            when (nextItem) {
                                is NextUpItem.LectureItem -> {
                                    rv.setTextViewText(R.id.nce_btn_skipped, "Skipped")
                                    rv.setTextViewText(R.id.nce_btn_attended, "Attended")

                                    val skipIntent = Intent(appCtx, NextClassExamWidgetProvider::class.java).apply {
                                        action = ACTION_MARK_SKIPPED
                                        putExtra(EXTRA_SEMESTER_ID, nextItem.lecture.semesterId)
                                        putExtra(EXTRA_SUBJECT_ID, nextItem.lecture.subjectId)
                                        putExtra(EXTRA_LECTURE_ID, nextItem.lecture.id)
                                        putExtra(EXTRA_DATE_ISO, nextItem.dateIso)
                                    }
                                    val skipPi = PendingIntent.getBroadcast(
                                        appCtx, 4510, skipIntent,
                                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                    )
                                    val attIntent = Intent(appCtx, NextClassExamWidgetProvider::class.java).apply {
                                        action = ACTION_MARK_ATTENDED
                                        putExtra(EXTRA_SEMESTER_ID, nextItem.lecture.semesterId)
                                        putExtra(EXTRA_SUBJECT_ID, nextItem.lecture.subjectId)
                                        putExtra(EXTRA_LECTURE_ID, nextItem.lecture.id)
                                        putExtra(EXTRA_DATE_ISO, nextItem.dateIso)
                                    }
                                    val attPi = PendingIntent.getBroadcast(
                                        appCtx, 4511, attIntent,
                                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                    )
                                    rv.setOnClickPendingIntent(R.id.nce_btn_skipped, skipPi)
                                    rv.setOnClickPendingIntent(R.id.nce_btn_attended, attPi)
                                }

                                is NextUpItem.EventItem -> {
                                    rv.setTextViewText(R.id.nce_btn_skipped, "Open")
                                    rv.setTextViewText(R.id.nce_btn_attended, "Mark Done")

                                    val openTargetPi = if (nextItem.subject != null) {
                                        PendingIntent.getActivity(
                                            appCtx, 4512,
                                            Intent(appCtx, MainActivity::class.java).apply {
                                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                                putExtra(MainActivity.EXTRA_OPEN_SUBJECT_ID, nextItem.subject.id)
                                            },
                                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                        )
                                    } else heroPi

                                    val doneIntent = Intent(appCtx, NextClassExamWidgetProvider::class.java).apply {
                                        action = ACTION_MARK_EVENT_DONE
                                        putExtra(EXTRA_EVENT_ID, nextItem.event.id)
                                    }
                                    val donePi = PendingIntent.getBroadcast(
                                        appCtx, 4513, doneIntent,
                                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                    )
                                    rv.setOnClickPendingIntent(R.id.nce_btn_skipped, openTargetPi)
                                    rv.setOnClickPendingIntent(R.id.nce_btn_attended, donePi)
                                }
                            }
                        }

                        appWidgetManager.updateAppWidget(widgetId, rv)
                    }
                } finally {
                    onComplete()
                }
            }
        }

        private fun scheduleAutoAdvance(context: Context, triggerAtMillis: Long) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val safeTrigger = triggerAtMillis.coerceAtLeast(System.currentTimeMillis() + 15_000L)
            val pi = PendingIntent.getBroadcast(
                context,
                AUTO_ADVANCE_REQ_CODE,
                Intent(context, NextClassExamWidgetProvider::class.java).setAction(ACTION_AUTO_ADVANCE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
            runCatching {
                if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC, safeTrigger, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC, safeTrigger, pi)
            }.onFailure {
                runCatching { am.set(AlarmManager.RTC, safeTrigger, pi) }
            }
        }

        private fun cancelAutoAdvance(context: Context) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = PendingIntent.getBroadcast(
                context,
                AUTO_ADVANCE_REQ_CODE,
                Intent(context, NextClassExamWidgetProvider::class.java).setAction(ACTION_AUTO_ADVANCE),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: return
            am.cancel(pi)
            pi.cancel()
        }

        private fun tagTextColor(tag: String): Int = when {
            tag.contains("EXAM", ignoreCase = true) -> Color.parseColor("#B91C1C")
            tag.contains("SUBMISSION", ignoreCase = true) || tag.contains("ASSIGN", ignoreCase = true) -> Color.parseColor("#7C3AED")
            tag.contains("VIVA", ignoreCase = true) || tag.contains("LAB", ignoreCase = true) -> Color.parseColor("#B45309")
            else -> Color.parseColor("#0F3566")
        }

        private fun parseColorSafe(hex: String, fallback: String): Int {
            val raw = runCatching { Color.parseColor(hex) }.getOrDefault(Color.parseColor(fallback))
            // Darken very light colors slightly so big initials remain crisp on light widget surface
            val lum = 0.299 * Color.red(raw) + 0.587 * Color.green(raw) + 0.114 * Color.blue(raw)
            return if (lum > 185) Color.parseColor("#0F3566") else raw
        }
    }
}
