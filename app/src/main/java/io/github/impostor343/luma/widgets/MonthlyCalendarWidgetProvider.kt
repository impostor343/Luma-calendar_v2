package io.github.impostor343.luma.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.sync.BytewisePlansParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Widget B: Monthly Calendar Widget styled closely after the user's reference screenshot.
 * Displays large readable dates, month/year, prev/next month controls, add button,
 * cobalt today highlight, and colour-coded event title chips inside cells.
 */
class MonthlyCalendarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        val prefs = LumaPreferences(context)
        val currentOffset = prefs.getWidgetPrefInt(PREF_MONTH_OFFSET, 0)
        when (action) {
            ACTION_PREV -> {
                prefs.setWidgetPrefInt(PREF_MONTH_OFFSET, currentOffset - 1)
                refreshAllInstances(context)
            }
            ACTION_NEXT -> {
                prefs.setWidgetPrefInt(PREF_MONTH_OFFSET, currentOffset + 1)
                refreshAllInstances(context)
            }
            ACTION_TODAY -> {
                prefs.setWidgetPrefInt(PREF_MONTH_OFFSET, 0)
                refreshAllInstances(context)
            }
        }
    }

    companion object {
        const val ACTION_PREV = "io.github.impostor343.luma.WIDGET_CALENDAR_PREV"
        const val ACTION_NEXT = "io.github.impostor343.luma.WIDGET_CALENDAR_NEXT"
        const val ACTION_TODAY = "io.github.impostor343.luma.WIDGET_CALENDAR_TODAY"
        private const val PREF_MONTH_OFFSET = "calendar_widget_month_offset"

        private val ROW_IDS = intArrayOf(
            R.id.week_row_0, R.id.week_row_1, R.id.week_row_2,
            R.id.week_row_3, R.id.week_row_4, R.id.week_row_5
        )

        private val DOW_IDS = intArrayOf(
            R.id.cal_dow_0, R.id.cal_dow_1, R.id.cal_dow_2, R.id.cal_dow_3,
            R.id.cal_dow_4, R.id.cal_dow_5, R.id.cal_dow_6
        )

        private fun refreshAllInstances(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, MonthlyCalendarWidgetProvider::class.java))
            if (ids.isNotEmpty()) updateWidgets(context, mgr, ids)
        }

        fun updateWidgets(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                val prefs = LumaPreferences(appCtx)
                val offset = prefs.getWidgetPrefInt(PREF_MONTH_OFFSET, 0)
                val weekStartsMonday = prefs.getWidgetPrefBoolean("week_starts_monday", false)
                val showEvents = prefs.getWidgetPrefBoolean("cal_widget_show_events", true)
                val hideCompleted = prefs.getWidgetPrefBoolean("cal_widget_hide_completed", false)
                val maxChips = prefs.getWidgetPrefInt("cal_widget_max_chips", 2).coerceIn(1, 2)

                val today = LocalDate.now(LumaTime.zone())
                val displayedMonth = YearMonth.from(today).plusMonths(offset.toLong())
                val firstOfMonth = displayedMonth.atDay(1)
                val leadingOffset = if (weekStartsMonday) {
                    firstOfMonth.dayOfWeek.value - 1
                } else {
                    firstOfMonth.dayOfWeek.value % 7
                }
                val gridStart = firstOfMonth.minusDays(leadingOffset.toLong())
                val gridEnd = gridStart.plusDays(41)

                val db = LumaDatabase.getInstance(appCtx)
                val customColors = prefs.getCustomCategoryColorsSync()
                val eventsInRange = db.calendarEventDao().getInRange(gridStart.toString(), gridEnd.toString())
                    .filter { !hideCompleted || !it.isCompleted }
                val plannedInRange = db.bytewiseSyncDao().getPlannedLecturesInRange(gridStart.toString(), gridEnd.toString())
                val activeCompletions = if (plannedInRange.isNotEmpty()) {
                    db.bytewiseSyncDao().getAllCompletionsSnapshot().filter { it.isActive }
                } else emptyList()
                val completedDays = activeCompletions.map { it.day }.toSet()
                val completedSessionIds = activeCompletions.mapNotNull { it.sessionId.ifBlank { null } }.toSet()
                val studyColorInt = parseEventColor(null, EventCategory.READING.name, customColors)

                val chipsByDate = mutableMapOf<String, MutableList<CalendarWidgetChip>>()
                eventsInRange.forEach { evt ->
                    chipsByDate.getOrPut(evt.dateIso) { mutableListOf() }.add(
                        CalendarWidgetChip(
                            title = evt.title,
                            colorInt = parseEventColor(evt.colorHexOverride, evt.category, customColors),
                            completed = evt.isCompleted
                        )
                    )
                }
                plannedInRange.forEach { plan ->
                    val done = BytewisePlansParser.isCompleted(plan, completedDays, completedSessionIds)
                    if (!hideCompleted || !done) {
                        chipsByDate.getOrPut(plan.scheduledDate) { mutableListOf() }.add(
                            CalendarWidgetChip(
                                title = if (plan.day > 0) "D${plan.day}: ${plan.title}" else plan.title,
                                colorInt = studyColorInt,
                                completed = done
                            )
                        )
                    }
                }

                val monthLabel = displayedMonth.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
                val yearLabel = displayedMonth.year.toString()
                val dowLabels = if (weekStartsMonday) {
                    arrayOf("M", "T", "W", "T", "F", "S", "S")
                } else {
                    arrayOf("S", "M", "T", "W", "T", "F", "S")
                }

                val prevPi = PendingIntent.getBroadcast(
                    appCtx, 3101,
                    Intent(appCtx, MonthlyCalendarWidgetProvider::class.java).setAction(ACTION_PREV),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val nextPi = PendingIntent.getBroadcast(
                    appCtx, 3102,
                    Intent(appCtx, MonthlyCalendarWidgetProvider::class.java).setAction(ACTION_NEXT),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val todayPi = PendingIntent.getBroadcast(
                    appCtx, 3103,
                    Intent(appCtx, MonthlyCalendarWidgetProvider::class.java).setAction(ACTION_TODAY),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val addPi = PendingIntent.getActivity(
                    appCtx, 3104,
                    Intent(appCtx, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(MainActivity.EXTRA_OPEN_TAB, "calendar")
                        putExtra(MainActivity.EXTRA_OPEN_ADD_EVENT, true)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                for (widgetId in appWidgetIds) {
                    val rv = RemoteViews(appCtx.packageName, R.layout.widget_calendar)
                    rv.setTextViewText(R.id.cal_month_title, monthLabel)
                    rv.setTextViewText(R.id.cal_year_subtitle, yearLabel)
                    for (i in 0 until 7) {
                        rv.setTextViewText(DOW_IDS[i], dowLabels[i])
                    }
                    rv.setOnClickPendingIntent(R.id.cal_prev_btn, prevPi)
                    rv.setOnClickPendingIntent(R.id.cal_next_btn, nextPi)
                    rv.setOnClickPendingIntent(R.id.cal_month_title_box, todayPi)
                    rv.setOnClickPendingIntent(R.id.cal_add_btn, addPi)

                    for (row in 0 until 6) {
                        val rowId = ROW_IDS[row]
                        rv.removeAllViews(rowId)
                        for (col in 0 until 7) {
                            val cellDate = gridStart.plusDays((row * 7 + col).toLong())
                            val cellDateIso = cellDate.toString()
                            val isCurrentMonth = cellDate.month == displayedMonth.month
                            val isToday = cellDate == today
                            val dayChips = if (showEvents) chipsByDate[cellDateIso].orEmpty() else emptyList()

                            val cell = RemoteViews(appCtx.packageName, R.layout.widget_calendar_cell)
                            cell.setTextViewText(R.id.cal_cell_day, cellDate.dayOfMonth.toString())

                            if (isToday) {
                                cell.setInt(R.id.cal_cell_day, "setBackgroundResource", R.drawable.widget_today_circle)
                                cell.setTextColor(R.id.cal_cell_day, Color.WHITE)
                            } else {
                                cell.setInt(R.id.cal_cell_day, "setBackgroundResource", 0)
                                cell.setTextColor(
                                    R.id.cal_cell_day,
                                    if (isCurrentMonth) Color.parseColor("#182230") else Color.parseColor("#8A96A8")
                                )
                            }

                            if (dayChips.isNotEmpty()) {
                                val first = dayChips[0]
                                cell.setViewVisibility(R.id.cal_cell_event_1, View.VISIBLE)
                                cell.setTextViewText(R.id.cal_cell_event_1, struckText(first.title, first.completed))
                                cell.setInt(R.id.cal_cell_event_1, "setBackgroundColor", first.colorInt)
                                cell.setTextColor(R.id.cal_cell_event_1, contrastTextColor(first.colorInt))
                            } else {
                                cell.setViewVisibility(R.id.cal_cell_event_1, View.GONE)
                            }

                            if (maxChips >= 2 && dayChips.size >= 2) {
                                val second = dayChips[1]
                                cell.setViewVisibility(R.id.cal_cell_event_2, View.VISIBLE)
                                cell.setTextViewText(R.id.cal_cell_event_2, struckText(second.title, second.completed))
                                cell.setInt(R.id.cal_cell_event_2, "setBackgroundColor", second.colorInt)
                                cell.setTextColor(R.id.cal_cell_event_2, contrastTextColor(second.colorInt))
                            } else {
                                cell.setViewVisibility(R.id.cal_cell_event_2, View.GONE)
                            }

                            cell.setViewVisibility(
                                R.id.cal_cell_more,
                                if (dayChips.size > maxChips) View.VISIBLE else View.GONE
                            )

                            val cellIntent = Intent(appCtx, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                putExtra(MainActivity.EXTRA_OPEN_TAB, "calendar")
                                putExtra(MainActivity.EXTRA_OPEN_DATE_ISO, cellDateIso)
                            }
                            val cellPi = PendingIntent.getActivity(
                                appCtx,
                                3200 + row * 7 + col,
                                cellIntent,
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                            )
                            cell.setOnClickPendingIntent(R.id.cal_cell_root, cellPi)
                            rv.addView(rowId, cell)
                        }
                    }
                    appWidgetManager.updateAppWidget(widgetId, rv)
                }
            }
        }

        private fun parseEventColor(overrideHex: String?, categoryName: String, custom: Map<String, String>): Int {
            val hex = overrideHex?.ifBlank { null }
                ?: custom[categoryName]?.ifBlank { null }
                ?: EventCategory.fromNameOrDefault(categoryName).defaultHex
            return runCatching { Color.parseColor(hex) }.getOrDefault(Color.parseColor("#6FB1EC"))
        }

        private fun contrastTextColor(bg: Int): Int {
            val r = Color.red(bg)
            val g = Color.green(bg)
            val b = Color.blue(bg)
            val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
            return if (luminance > 158) Color.parseColor("#0D223B") else Color.WHITE
        }

        private data class CalendarWidgetChip(
            val title: String,
            val colorInt: Int,
            val completed: Boolean
        )
    }
}
