package io.github.impostor343.luma.widgets

import io.github.impostor343.luma.domain.LumaTime
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.data.model.MascotExpression
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.MascotMoodInput
import io.github.impostor343.luma.domain.ExamMood
import io.github.impostor343.luma.domain.ProductivityInputBuilder
import io.github.impostor343.luma.scoring.LumaScoring
import io.github.impostor343.luma.scoring.LumaScoringInput
import io.github.impostor343.luma.domain.SleepStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Widget A: Transparent Face-Only Mascot Widget.
 * Uses the same scoring rules as the app (LumaScoring), so the widget and the app always agree.
 * If anything fails while reading data, it still draws the neutral mascot instead of
 * leaving the widget broken.
 */
class MascotWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        private const val TAG = "LumaMascotWidget"

        fun updateWidgets(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                var expression = MascotExpression.NEUTRAL
                var badgeCount = 0
                var showBadge = false
                try {
                    val db = LumaDatabase.getInstance(appCtx)
                    val prefs = LumaPreferences(appCtx)
                    val today = LocalDate.now(LumaTime.zone())
                    val todayIso = today.toString()
                    val horizonIso = today.plusDays(14).toString()
                    val threeDayIso = today.plusDays(3).toString() // badge: next 3 days only

                    val events = db.calendarEventDao().getAllSnapshot()
                    val isDeadline: (io.github.impostor343.luma.data.db.CalendarEventEntity) -> Boolean = {
                        it.isDeadline || it.category == EventCategory.DEADLINE.name ||
                            it.category == EventCategory.ASSIGNMENT.name || it.category == EventCategory.COLLEGE_EXAM.name
                    }
                    val todayEvents = events.filter { it.dateIso == todayIso && LumaScoringInput.countsForProgress(it.category) }
                    val completedToday = todayEvents.count { it.isCompleted }
                    val overdueDeadlines = events.count { !it.isCompleted && isDeadline(it) && it.dateIso < todayIso }
                    val upcomingDeadlines = events.count { !it.isCompleted && isDeadline(it) && it.dateIso in todayIso..horizonIso }

                    val activeSemester = db.collegeDao().getActiveSemester()
                    val attBelow = if (activeSemester != null) {
                        val attSubjects = db.collegeDao().getSubjectsForSemester(activeSemester.id)
                        val attRecords = db.collegeDao().getAttendanceForSemester(activeSemester.id)
                        AttendanceCalculator.calculateOverall(
                            attSubjects,
                            attRecords,
                            activeSemester.attendanceThresholdPercent,
                            todayIso
                        ).isBelowThreshold
                    } else false

                    val allCompletions = db.bytewiseSyncDao().getAllCompletionsSnapshot()
                    val allPlanned = db.bytewiseSyncDao().getAllPlannedLecturesSnapshot()
                    val allFreestyle = db.freestyleLogDao().getAllSnapshot()
                    val dayScores = ProductivityInputBuilder.recentDayScores(
                        todayIso = todayIso,
                        events = events,
                        freestyle = allFreestyle,
                        completions = allCompletions
                    )
                    val sleeps = SleepStore(appCtx).load()
                    val scoringZone = LumaTime.zone()
                    val nowMinuteNow = ProductivityInputBuilder.nowMinuteOfDay()
                    val todayPercent = LumaScoringInput.dayScore(
                        todayIso, todayIso, nowMinuteNow, events, allFreestyle, allCompletions, scoringZone, sleeps,
                        plannedLectures = allPlanned
                    )?.percent
                    val monthPercentNow = LumaScoringInput.allMonths(
                        todayIso, nowMinuteNow, events, allFreestyle, allCompletions, scoringZone, sleeps,
                        plannedLectures = allPlanned
                    ).firstOrNull()?.percent

                    val examInfo = ExamMood.evaluate(events, todayIso, nowMinuteNow)
                    val nextExamDays = examInfo.daysToNextExam

                    val ignoredAlarms = db.alarmDao().getOutcomesSnapshot()
                        .count { it.dateIso == todayIso && it.outcome == "IGNORED" }

                    val autoExpr = prefs.getWidgetPrefBoolean("mascot_auto_expr", true)
                    expression = if (autoExpr) {
                        LumaScoring.expressionFor(
                            LumaScoring.mascot(
                                sleepMinutes = LumaScoringInput.sleepMinutes(sleeps, System.currentTimeMillis()),
                                dayPercent = todayPercent,
                                monthPercent = monthPercentNow,
                                overdueDeadlines = overdueDeadlines,
                                daysToExam = nextExamDays,
                                examDayActive = examInfo.examDayActive
                            ).face
                        )
                    } else {
                        MascotExpression.fromNameOrDefault(prefs.getWidgetPrefString("mascot_manual_expr", MascotExpression.HAPPY.name))
                    }

                    showBadge = prefs.getWidgetPrefBoolean("mascot_show_deadline", true)
                    val deadlineDays = prefs.getWidgetPrefInt("mascot_deadline_days", 3).coerceIn(1, 30)
                    val includeExams = prefs.getWidgetPrefBoolean("mascot_include_exams", false)
                    val badgeHorizonIso = today.plusDays(deadlineDays.toLong()).toString()
                    badgeCount = events.count {
                        !it.isCompleted &&
                            (includeExams || it.category != EventCategory.COLLEGE_EXAM.name) &&
                            isDeadline(it) &&
                            it.dateIso in todayIso..badgeHorizonIso
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Mascot widget data failed, showing neutral mascot", e)
                }

                val tapAction = runCatching {
                    LumaPreferences(appCtx).getWidgetPrefString("mascot_tap_action", "home")
                }.getOrDefault("home")
                val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    when (tapAction) {
                        "calendar" -> putExtra(MainActivity.EXTRA_OPEN_TAB, "calendar")
                        "add_event" -> {
                            putExtra(MainActivity.EXTRA_OPEN_TAB, "calendar")
                            putExtra(MainActivity.EXTRA_OPEN_ADD_EVENT, true)
                        }
                        "freestyle" -> putExtra(MainActivity.EXTRA_FREESTYLE_CHECKIN, true)
                        else -> putExtra(MainActivity.EXTRA_OPEN_TAB, "home")
                    }
                }
                val launchPi = PendingIntent.getActivity(
                    appCtx,
                    2001,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                for (widgetId in appWidgetIds) {
                    try {
                        val rv = RemoteViews(appCtx.packageName, R.layout.widget_mascot)
                        rv.setImageViewResource(R.id.mascot_image, expression.drawableRes)
                        if (showBadge && badgeCount > 0) {
                            rv.setViewVisibility(R.id.mascot_deadline_badge, View.VISIBLE)
                            rv.setTextViewText(R.id.mascot_deadline_badge, if (badgeCount > 99) "99" else badgeCount.toString())
                        } else {
                            rv.setViewVisibility(R.id.mascot_deadline_badge, View.GONE)
                        }
                        rv.setOnClickPendingIntent(R.id.mascot_widget_root, launchPi)
                        appWidgetManager.updateAppWidget(widgetId, rv)
                    } catch (e: Exception) {
                        Log.e(TAG, "Mascot widget $widgetId could not be drawn", e)
                    }
                }
            }
        }
    }
}
