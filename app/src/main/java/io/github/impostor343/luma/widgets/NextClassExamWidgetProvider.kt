package io.github.impostor343.luma.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.db.SubjectChapterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.LumaTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Widget E (4×4): Next Class & Exam Countdown Widget.
 * Shows:
 * 1. Active semester + overall attendance % & Smart Bunk safe-skip badge.
 * 2. Next scheduled lecture (today or next college day) with room, time, countdown & per-subject Smart Bunk.
 * 3. Top 3 upcoming exams with day countdowns & chapter revision progress.
 */
class NextClassExamWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        updateWidgets(context, appWidgetManager, appWidgetIds) {
            pendingResult.finish()
        }
    }

    companion object {
        private data class NextLectureMatch(
            val lecture: TimetableLectureEntity,
            val subject: SubjectEntity?,
            val date: LocalDate,
            val daysAhead: Int,
            val isOngoing: Boolean
        )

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
                val today = LocalDate.now(zone)
                val todayIso = today.toString()
                val nowTime = LocalTime.now(zone)
                val nowMinutes = nowTime.hour * 60 + nowTime.minute

                val activeSem = db.collegeDao().getActiveSemester()
                val subjects = if (activeSem != null) db.collegeDao().getSubjectsForSemester(activeSem.id) else emptyList()
                val subjectsById = subjects.associateBy { it.id }
                val lectures = if (activeSem != null) db.collegeDao().getLecturesForSemester(activeSem.id) else emptyList()
                val attendance = if (activeSem != null) db.collegeDao().getAttendanceForSemester(activeSem.id) else emptyList()
                val threshold = activeSem?.attendanceThresholdPercent ?: 70

                val overallSummary = AttendanceCalculator.calculateOverall(subjects, attendance, threshold, todayIso)
                val attendanceBySubject = attendance.groupBy { it.subjectId }
                val nextMatch = findNextLecture(lectures, subjectsById, today, nowMinutes)

                // Upcoming exams & chapter revision progress
                val allChapters = db.studyVaultDao().getAllChaptersSnapshot()
                val chaptersBySubject = allChapters.groupBy { it.subjectId }
                val activeSubjectIds = subjects.map { it.id }.toSet()
                val activeChapters = allChapters.filter { activeSubjectIds.isEmpty() || it.subjectId in activeSubjectIds }
                val revisedTotal = activeChapters.count { it.isRevised }

                val upcomingExams = db.calendarEventDao().getAllSnapshot()
                    .filter {
                        it.category == EventCategory.COLLEGE_EXAM.name &&
                            !it.isCompleted &&
                            it.dateIso >= todayIso
                    }
                    .sortedWith(compareBy({ it.dateIso }, { it.startTimeMinutes ?: Int.MAX_VALUE }))
                    .take(3)

                val openCollegePi = PendingIntent.getActivity(
                    appCtx, 4501,
                    Intent(appCtx, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(MainActivity.EXTRA_OPEN_TAB, "college")
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val nextClassPi = if (nextMatch != null) {
                    PendingIntent.getActivity(
                        appCtx, 4502,
                        Intent(appCtx, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(MainActivity.EXTRA_OPEN_LECTURE_ID, nextMatch.lecture.id)
                            putExtra(MainActivity.EXTRA_OPEN_LECTURE_DATE, nextMatch.date.toString())
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                } else openCollegePi

                for (widgetId in appWidgetIds) {
                    val rv = RemoteViews(appCtx.packageName, R.layout.widget_next_class_exam)
                    rv.setOnClickPendingIntent(R.id.nce_widget_root, openCollegePi)
                    rv.setOnClickPendingIntent(R.id.nce_next_class_card, nextClassPi)
                    rv.setOnClickPendingIntent(R.id.nce_exams_card, openCollegePi)

                    rv.setTextViewText(R.id.nce_semester_title, activeSem?.name ?: "Luma College")
                    rv.setTextViewText(R.id.nce_overall_bunk_badge, AttendanceCalculator.smartBunkBadge(overallSummary))
                    rv.setTextColor(
                        R.id.nce_overall_bunk_badge,
                        when {
                            overallSummary.totalConducted == 0 -> Color.parseColor("#0F3566")
                            overallSummary.isBelowThreshold -> Color.parseColor("#C6383F")
                            overallSummary.isNearThreshold -> Color.parseColor("#B86B11")
                            else -> Color.parseColor("#1A7F55")
                        }
                    )

                    // Next Class Section
                    if (nextMatch == null) {
                        rv.setTextViewText(R.id.nce_next_class_tag, "NEXT CLASS")
                        rv.setTextViewText(R.id.nce_next_class_countdown, "Free")
                        rv.setTextColor(R.id.nce_next_class_countdown, Color.parseColor("#64748B"))
                        rv.setTextViewText(R.id.nce_next_class_subject, "No classes scheduled")
                        rv.setTextViewText(R.id.nce_next_class_meta, "Add your timetable in Luma College")
                        rv.setTextViewText(R.id.nce_next_class_bunk, "Smart Bunk ready once subjects are added")
                        rv.setTextColor(R.id.nce_next_class_bunk, Color.parseColor("#64748B"))
                    } else {
                        val lec = nextMatch.lecture
                        val sub = nextMatch.subject
                        val tag = when {
                            nextMatch.isOngoing -> "LIVE NOW · L${lec.lectureNumber}"
                            nextMatch.daysAhead == 0 -> "NEXT TODAY · L${lec.lectureNumber}"
                            nextMatch.daysAhead == 1 -> "TOMORROW · L${lec.lectureNumber}"
                            else -> "${nextMatch.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase(Locale.US)} · L${lec.lectureNumber}"
                        }
                        val countdown = when {
                            nextMatch.isOngoing -> "${(lec.endTimeMinutes - nowMinutes).coerceAtLeast(1)}m left"
                            nextMatch.daysAhead == 0 -> {
                                val diff = (lec.startTimeMinutes - nowMinutes).coerceAtLeast(0)
                                if (diff >= 60) "In ${diff / 60}h ${diff % 60}m" else "In ${diff}m"
                            }
                            nextMatch.daysAhead == 1 -> formatMins(lec.startTimeMinutes, use24h)
                            else -> "${nextMatch.daysAhead}d away"
                        }
                        rv.setTextViewText(R.id.nce_next_class_tag, tag)
                        rv.setTextViewText(R.id.nce_next_class_countdown, countdown)
                        rv.setTextColor(
                            R.id.nce_next_class_countdown,
                            if (nextMatch.isOngoing) Color.parseColor("#C6383F") else Color.parseColor("#0B57D0")
                        )
                        rv.setTextViewText(R.id.nce_next_class_subject, sub?.name ?: "Lecture ${lec.lectureNumber}")
                        val loc = listOf(lec.room, lec.building).filter { it.isNotBlank() }.joinToString(" • ")
                        val timeMeta = "${formatMins(lec.startTimeMinutes, use24h)} – ${formatMins(lec.endTimeMinutes, use24h)}" +
                            if (loc.isNotBlank()) " • $loc" else ""
                        rv.setTextViewText(R.id.nce_next_class_meta, timeMeta)

                        val subSummary = if (sub != null) {
                            AttendanceCalculator.calculateForSubject(
                                subject = sub,
                                subjectRecords = attendanceBySubject[sub.id].orEmpty(),
                                thresholdPercent = threshold,
                                todayIso = todayIso
                            )
                        } else null
                        val bunkLine = if (subSummary == null || subSummary.totalConducted == 0) {
                            "Attendance --% • Target $threshold%"
                        } else {
                            "${String.format(Locale.US, "%.1f%%", subSummary.percentage)} (${subSummary.attended}/${subSummary.totalConducted}) • ${AttendanceCalculator.smartBunkActionText(subSummary)}"
                        }
                        rv.setTextViewText(R.id.nce_next_class_bunk, bunkLine)
                        rv.setTextColor(
                            R.id.nce_next_class_bunk,
                            when {
                                subSummary == null || subSummary.totalConducted == 0 -> Color.parseColor("#475569")
                                subSummary.isBelowThreshold -> Color.parseColor("#C6383F")
                                subSummary.isNearThreshold -> Color.parseColor("#B86B11")
                                else -> Color.parseColor("#1A7F55")
                            }
                        )
                    }

                    // Exam Countdown Section
                    rv.setTextViewText(
                        R.id.nce_revision_summary,
                        if (activeChapters.isEmpty()) "Revision ready" else "$revisedTotal/${activeChapters.size} ch revised"
                    )

                    val rowIds = listOf(
                        Triple(R.id.nce_exam_row_1, R.id.nce_exam_days_1, Pair(R.id.nce_exam_title_1, R.id.nce_exam_sub_1)),
                        Triple(R.id.nce_exam_row_2, R.id.nce_exam_days_2, Pair(R.id.nce_exam_title_2, R.id.nce_exam_sub_2)),
                        Triple(R.id.nce_exam_row_3, R.id.nce_exam_days_3, Pair(R.id.nce_exam_title_3, R.id.nce_exam_sub_3))
                    )

                    if (upcomingExams.isEmpty()) {
                        rv.setViewVisibility(R.id.nce_exams_empty, View.VISIBLE)
                        rowIds.forEach { (rowId, _, _) -> rv.setViewVisibility(rowId, View.GONE) }
                    } else {
                        rv.setViewVisibility(R.id.nce_exams_empty, View.GONE)
                        rowIds.forEachIndexed { idx, (rowId, daysId, titleSub) ->
                            val exam = upcomingExams.getOrNull(idx)
                            if (exam == null) {
                                rv.setViewVisibility(rowId, View.GONE)
                            } else {
                                rv.setViewVisibility(rowId, View.VISIBLE)
                                val examDate = runCatching { LocalDate.parse(exam.dateIso) }.getOrNull()
                                val daysLeft = if (examDate != null) ChronoUnit.DAYS.between(today, examDate).toInt() else 0
                                val daysBadge = when {
                                    daysLeft <= 0 -> "TODAY"
                                    daysLeft == 1 -> "1d"
                                    else -> "${daysLeft}d"
                                }
                                rv.setTextViewText(daysId, daysBadge)
                                rv.setTextColor(
                                    daysId,
                                    when {
                                        daysLeft <= 1 -> Color.parseColor("#C6383F")
                                        daysLeft <= 5 -> Color.parseColor("#B86B11")
                                        else -> Color.parseColor("#0F3566")
                                    }
                                )
                                rv.setTextViewText(titleSub.first, exam.title)

                                val matchedSubjectChapters = resolveChaptersForExam(exam.subjectId, exam.title, subjects, chaptersBySubject)
                                val revProgress = if (matchedSubjectChapters.isNotEmpty()) {
                                    val revCount = matchedSubjectChapters.count { it.isRevised }
                                    " • $revCount/${matchedSubjectChapters.size} ch revised"
                                } else ""
                                val timePart = exam.startTimeMinutes?.let { " • ${formatMins(it, use24h)}" }.orEmpty()
                                rv.setTextViewText(titleSub.second, "${exam.dateIso}$timePart$revProgress")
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

        private fun resolveChaptersForExam(
            subjectId: String?,
            examTitle: String,
            subjects: List<SubjectEntity>,
            chaptersBySubject: Map<String, List<SubjectChapterEntity>>
        ): List<SubjectChapterEntity> {
            if (!subjectId.isNullOrBlank()) {
                chaptersBySubject[subjectId]?.let { return it }
            }
            val lower = examTitle.lowercase(Locale.US)
            val matched = subjects.firstOrNull { sub ->
                val n = sub.name.trim().lowercase(Locale.US)
                val c = sub.code.trim().lowercase(Locale.US)
                (n.length >= 3 && lower.contains(n)) || (c.length >= 2 && lower.contains(c))
            }
            return if (matched != null) chaptersBySubject[matched.id].orEmpty() else emptyList()
        }

        private fun findNextLecture(
            lectures: List<TimetableLectureEntity>,
            subjectsById: Map<String, SubjectEntity>,
            today: LocalDate,
            nowMinutes: Int
        ): NextLectureMatch? {
            if (lectures.isEmpty()) return null
            val byDow = lectures.groupBy { it.dayOfWeek }
                .mapValues { (_, list) -> list.sortedWith(compareBy({ it.startTimeMinutes }, { it.lectureNumber })) }

            for (offset in 0..6) {
                val date = today.plusDays(offset.toLong())
                val dow = date.dayOfWeek.value
                val dayList = byDow[dow].orEmpty()
                if (dayList.isEmpty()) continue
                if (offset == 0) {
                    val ongoing = dayList.firstOrNull { nowMinutes in it.startTimeMinutes until it.endTimeMinutes }
                    if (ongoing != null) {
                        return NextLectureMatch(ongoing, subjectsById[ongoing.subjectId], date, 0, isOngoing = true)
                    }
                    val upcoming = dayList.firstOrNull { it.startTimeMinutes > nowMinutes }
                    if (upcoming != null) {
                        return NextLectureMatch(upcoming, subjectsById[upcoming.subjectId], date, 0, isOngoing = false)
                    }
                } else {
                    val first = dayList.first()
                    return NextLectureMatch(first, subjectsById[first.subjectId], date, offset, isOngoing = false)
                }
            }
            return null
        }

        private fun formatMins(mins: Int, use24h: Boolean): String {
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
}
