package io.github.impostor343.luma.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.AttendanceCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * Widget C: College & Personal Agenda Widget.
 * Strictly two mutually exclusive tabs: COLLEGE and PERSONAL.
 * Only one section can be expanded at a time.
 */
class AgendaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        updateWidgets(context, appWidgetManager, appWidgetIds) {
            pendingResult.finish()
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val prefs = LumaPreferences(context)
        when (intent.action) {
            ACTION_SELECT_COLLEGE -> {
                val pendingResult = goAsync()
                prefs.setWidgetPrefString(PREF_ACTIVE_SECTION, SECTION_COLLEGE)
                refreshAllInstances(context) { pendingResult.finish() }
            }
            ACTION_SELECT_PERSONAL -> {
                val pendingResult = goAsync()
                prefs.setWidgetPrefString(PREF_ACTIVE_SECTION, SECTION_PERSONAL)
                refreshAllInstances(context) { pendingResult.finish() }
            }
        }
    }

    companion object {
        const val ACTION_SELECT_COLLEGE = "io.github.impostor343.luma.WIDGET_AGENDA_SELECT_COLLEGE"
        const val ACTION_SELECT_PERSONAL = "io.github.impostor343.luma.WIDGET_AGENDA_SELECT_PERSONAL"
        const val PREF_ACTIVE_SECTION = "agenda_widget_active_section"
        const val SECTION_COLLEGE = "COLLEGE"
        const val SECTION_PERSONAL = "PERSONAL"

        private fun refreshAllInstances(context: Context, onComplete: () -> Unit = {}) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AgendaWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(context, mgr, ids) {
                    @Suppress("DEPRECATION")
                    mgr.notifyAppWidgetViewDataChanged(ids, R.id.agenda_list_view)
                    onComplete()
                }
            } else {
                onComplete()
            }
        }

        fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            onComplete: () -> Unit = {}
        ) {
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                val prefs = LumaPreferences(appCtx)
                val activeSection = prefs.getWidgetPrefString(PREF_ACTIVE_SECTION, SECTION_COLLEGE)
                val isCollege = activeSection != SECTION_PERSONAL

                val db = LumaDatabase.getInstance(appCtx)
                val activeSemester = db.collegeDao().getActiveSemester()
                val now = LocalDate.now(io.github.impostor343.luma.domain.LumaTime.zone())
                val todayIso = now.toString()
                val summary = if (activeSemester != null) {
                    val subjects = db.collegeDao().getSubjectsForSemester(activeSemester.id)
                    val records = db.collegeDao().getAttendanceForSemester(activeSemester.id)
                    AttendanceCalculator.calculateOverall(subjects, records, activeSemester.attendanceThresholdPercent, todayIso)
                } else null

                val collegeTabPi = PendingIntent.getBroadcast(
                    appCtx, 4101,
                    Intent(appCtx, AgendaWidgetProvider::class.java).setAction(ACTION_SELECT_COLLEGE),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val personalTabPi = PendingIntent.getBroadcast(
                    appCtx, 4102,
                    Intent(appCtx, AgendaWidgetProvider::class.java).setAction(ACTION_SELECT_PERSONAL),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val itemTemplateIntent = Intent(appCtx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val itemTemplatePi = PendingIntent.getActivity(
                    appCtx, 4103,
                    itemTemplateIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )

                for (widgetId in appWidgetIds) {
                    val rv = RemoteViews(appCtx.packageName, R.layout.widget_agenda)
                    rv.setOnClickPendingIntent(R.id.agenda_tab_college, collegeTabPi)
                    rv.setOnClickPendingIntent(R.id.agenda_tab_personal, personalTabPi)
                    val addPi = PendingIntent.getActivity(
                        appCtx, 4104,
                        Intent(appCtx, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(MainActivity.EXTRA_OPEN_TAB, "calendar")
                            putExtra(MainActivity.EXTRA_OPEN_ADD_EVENT, true)
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    rv.setOnClickPendingIntent(R.id.agenda_add_button, addPi)
                    val monthTitle = now.month.getDisplayName(
                        java.time.format.TextStyle.FULL, Locale.getDefault()
                    )
                    rv.setTextViewText(R.id.agenda_month_title, monthTitle)

                    if (isCollege) {
                        rv.setInt(R.id.agenda_tab_college, "setBackgroundResource", R.drawable.widget_tab_active_college)
                        rv.setTextColor(R.id.agenda_tab_college, Color.parseColor("#0F3566"))
                        rv.setInt(R.id.agenda_tab_personal, "setBackgroundResource", R.drawable.widget_tab_inactive)
                        rv.setTextColor(R.id.agenda_tab_personal, Color.parseColor("#475569"))

                        val showBanner = prefs.getWidgetPrefBoolean("agenda_show_att_banner", true)
                        rv.setViewVisibility(R.id.agenda_college_stats, if (showBanner) View.VISIBLE else View.GONE)
                        if (showBanner && activeSemester != null && summary != null) {
                            rv.setTextViewText(R.id.agenda_semester_name, activeSemester.name)
                            val pctStr = AttendanceCalculator.smartBunkBadge(summary)
                            rv.setTextViewText(R.id.agenda_attendance_pct, pctStr)
                            rv.setTextColor(
                                R.id.agenda_attendance_pct,
                                when {
                                    summary.totalConducted == 0 -> Color.parseColor("#475569")
                                    summary.isBelowThreshold -> Color.parseColor("#C6383F")
                                    summary.isNearThreshold -> Color.parseColor("#B86B11")
                                    else -> Color.parseColor("#1A7F55")
                                }
                            )
                            rv.setTextViewText(
                                R.id.agenda_attendance_counts,
                                "Attended ${summary.attended} / ${summary.totalConducted} • Absent ${summary.absent} • Target ${summary.thresholdPercent}%"
                            )
                            val skipLine = when {
                                summary.totalConducted == 0 -> "Tap any lecture to mark attendance"
                                summary.isBelowThreshold -> "Warning: Attend next ${summary.lecturesNeededToRecover} lecture${if (summary.lecturesNeededToRecover == 1) "" else "s"} to recover"
                                summary.skippableLectures == 0 -> "0 lectures can be skipped right now (at ${summary.thresholdPercent}%)"
                                else -> "Can skip ${summary.skippableLectures} lecture${if (summary.skippableLectures == 1) "" else "s"} safely"
                            }
                            rv.setTextViewText(R.id.agenda_skippable_status, skipLine)
                            rv.setTextColor(
                                R.id.agenda_skippable_status,
                                if (summary.isBelowThreshold) Color.parseColor("#C6383F") else Color.parseColor("#1A7F55")
                            )
                        } else {
                            rv.setTextViewText(R.id.agenda_semester_name, "No Active Semester")
                            rv.setTextViewText(R.id.agenda_attendance_pct, "--%")
                            rv.setTextViewText(R.id.agenda_attendance_counts, "Create a semester in Luma College")
                            rv.setTextViewText(R.id.agenda_skippable_status, "Or import your timetable with AI Import")
                        }
                    } else {
                        rv.setInt(R.id.agenda_tab_college, "setBackgroundResource", R.drawable.widget_tab_inactive)
                        rv.setTextColor(R.id.agenda_tab_college, Color.parseColor("#475569"))
                        rv.setInt(R.id.agenda_tab_personal, "setBackgroundResource", R.drawable.widget_tab_active_personal)
                        rv.setTextColor(R.id.agenda_tab_personal, Color.parseColor("#124D34"))
                        rv.setViewVisibility(R.id.agenda_college_stats, View.GONE)
                    }

                    val serviceIntent = Intent(appCtx, AgendaWidgetService::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        putExtra(PREF_ACTIVE_SECTION, activeSection)
                        data = Uri.parse("luma://agenda/$widgetId/$activeSection")
                    }
                    @Suppress("DEPRECATION")
                    rv.setRemoteAdapter(R.id.agenda_list_view, serviceIntent)
                    rv.setEmptyView(R.id.agenda_list_view, R.id.agenda_empty_view)
                    rv.setPendingIntentTemplate(R.id.agenda_list_view, itemTemplatePi)

                    appWidgetManager.updateAppWidget(widgetId, rv)
                }
                } finally {
                    onComplete()
                }
            }
        }
    }
}
