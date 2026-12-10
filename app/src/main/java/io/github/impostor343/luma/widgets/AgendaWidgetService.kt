package io.github.impostor343.luma.widgets

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.sync.BytewisePlansParser
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.util.Locale

class AgendaWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        AgendaRemoteViewsFactory(applicationContext)
}

private sealed class AgendaRow {
    data class CollegeLecture(
        val lectureId: String,
        val dateIso: String,
        val lectureNumber: Int,
        val fullSubjectName: String,
        val timeText: String,
        val locationText: String,
        val statusLabel: String,
        val statusColor: Int,
        val dayLabel: String,
        val subjectColor: Int,
        val smartBunkText: String,
        val smartBunkColor: Int
    ) : AgendaRow()

    data class PersonalTask(
        val eventId: String,
        val fullTitle: String,
        val timeText: String,
        val categoryLabel: String,
        val statusLabel: String,
        val statusColor: Int,
        val dayLabel: String,
        val categoryColor: Int,
        val completed: Boolean = false,
        val openBytewiseTab: Boolean = false
    ) : AgendaRow()
}

private class AgendaRemoteViewsFactory(
    private val context: Context
) : RemoteViewsService.RemoteViewsFactory {

    private var rows: List<AgendaRow> = emptyList()

    private var use24h: Boolean = false

    override fun onCreate() {}

    override fun onDataSetChanged() {
        val prefs = LumaPreferences(context)
        val section = prefs.getWidgetPrefString(
            AgendaWidgetProvider.PREF_ACTIVE_SECTION,
            AgendaWidgetProvider.SECTION_COLLEGE
        )
        val showLectures = prefs.getWidgetPrefBoolean("agenda_show_lectures", true)
        val showCollegeEvents = prefs.getWidgetPrefBoolean("agenda_show_college_events", true)
        val showPersonalEvents = prefs.getWidgetPrefBoolean("agenda_show_personal_events", true)
        val showCompleted = prefs.getWidgetPrefBoolean("agenda_show_completed", true)
        val horizonDays = prefs.getWidgetPrefInt("agenda_horizon_days", 7).coerceIn(1, 30)
        val maxItems = prefs.getWidgetPrefInt("agenda_max_items", 15).coerceIn(3, 40)
        use24h = prefs.getWidgetPrefBoolean("use_24h_time", false)

        val today = LocalDate.now(LumaTime.zone())
        val db = LumaDatabase.getInstance(context)

        rows = runBlocking {
            val built = if (section == AgendaWidgetProvider.SECTION_COLLEGE) {
                buildCollegeRows(db, today, showLectures, showCollegeEvents, showCompleted, horizonDays)
            } else {
                buildPersonalRows(db, today, showPersonalEvents, showCompleted, horizonDays)
            }
            built.take(maxItems)
        }
    }

    /**
     * College tab: today's timetable lectures first, then every college-related item
     * within the configured horizon. Respects all user section toggles.
     */
    private suspend fun buildCollegeRows(
        db: LumaDatabase,
        today: LocalDate,
        showLectures: Boolean,
        showCollegeEvents: Boolean,
        showCompleted: Boolean,
        horizonDays: Int
    ): List<AgendaRow> {
        val todayIso = today.toString()
        val out = mutableListOf<AgendaRow>()

        if (showLectures) {
            val activeSem = db.collegeDao().getActiveSemester()
            if (activeSem != null) {
                val subjectsById = db.collegeDao().getSubjectsForSemester(activeSem.id).associateBy { it.id }
                val todayDow = today.dayOfWeek.value
                val todayLectures = db.collegeDao().getLecturesForSemester(activeSem.id)
                    .filter { it.dayOfWeek == todayDow }
                    .sortedWith(compareBy({ it.lectureNumber }, { it.startTimeMinutes }))
                val allAttendance = db.collegeDao().getAttendanceForSemester(activeSem.id)
                val attendanceToday = allAttendance
                    .filter { it.dateIso == todayIso }
                    .associateBy { it.lectureId }
                val attendanceBySubject = allAttendance.groupBy { it.subjectId }

                todayLectures.forEach { lec ->
                    val subject = subjectsById[lec.subjectId]
                    val att = attendanceToday[lec.id]
                    val (statusLabel, statusColor) = when (att?.status) {
                        AttendanceStatus.ATTENDED.name -> "Attended" to Color.parseColor("#1A7F55")
                        AttendanceStatus.ABSENT.name -> "Absent" to Color.parseColor("#C6383F")
                        AttendanceStatus.CANCELLED.name -> "Cancelled" to Color.parseColor("#64748B")
                        AttendanceStatus.HOLIDAY.name -> "Holiday" to Color.parseColor("#3B82F6")
                        else -> "Pending" to Color.parseColor("#B86B11")
                    }
                    val subSummary = if (subject != null) {
                        AttendanceCalculator.calculateForSubject(
                            subject = subject,
                            subjectRecords = attendanceBySubject[subject.id].orEmpty(),
                            thresholdPercent = activeSem.attendanceThresholdPercent,
                            todayIso = todayIso
                        )
                    } else null
                    val bunkText = if (subSummary == null || subSummary.totalConducted == 0) {
                        "Attendance --% • Target ${activeSem.attendanceThresholdPercent}%"
                    } else {
                        val pctStr = String.format(Locale.US, "%.1f%%", subSummary.percentage)
                        val action = when {
                            subSummary.isBelowThreshold && subSummary.lecturesNeededToRecover == Int.MAX_VALUE -> "100% target missed"
                            subSummary.isBelowThreshold -> "Attend next ${subSummary.lecturesNeededToRecover} to recover"
                            subSummary.skippableLectures == 0 -> "0 skips left (at target)"
                            else -> "Can skip ${subSummary.skippableLectures} lecture${if (subSummary.skippableLectures == 1) "" else "s"}"
                        }
                        "$pctStr (${subSummary.attended}/${subSummary.totalConducted}) • $action"
                    }
                    val bunkColor = when {
                        subSummary == null || subSummary.totalConducted == 0 -> Color.parseColor("#475569")
                        subSummary.isBelowThreshold -> Color.parseColor("#C6383F")
                        subSummary.isNearThreshold -> Color.parseColor("#B86B11")
                        else -> Color.parseColor("#1A7F55")
                    }
                    val locationParts = listOf(lec.room, lec.building).filter { it.isNotBlank() }
                    val loc = when {
                        locationParts.isEmpty() -> "Classroom: Not set"
                        else -> "Classroom: " + locationParts.joinToString(" • ")
                    }
                    out.add(
                        AgendaRow.CollegeLecture(
                            lectureId = lec.id,
                            dateIso = todayIso,
                            lectureNumber = lec.lectureNumber,
                            fullSubjectName = subject?.name ?: "Lecture ${lec.lectureNumber}",
                            timeText = "${formatMins(lec.startTimeMinutes)} – ${formatMins(lec.endTimeMinutes)}",
                            locationText = loc,
                            statusLabel = statusLabel,
                            statusColor = statusColor,
                            dayLabel = dayBadge(today),
                            subjectColor = parseColor(subject?.colorHex ?: "#6FB1EC"),
                            smartBunkText = bunkText,
                            smartBunkColor = bunkColor
                        )
                    )
                }
            }
        }

        if (showCollegeEvents) {
            val endIso = today.plusDays(horizonDays.toLong()).toString()
            db.calendarEventDao().getInRange(todayIso, endIso)
                .filter { EventCategory.fromNameOrDefault(it.category).isCollegeRelated }
                .filter { showCompleted || !it.isCompleted }
                .sortedWith(compareBy({ it.dateIso }, { it.startTimeMinutes ?: -1 }))
                .forEach { out.add(toTaskRow(it, todayIso)) }
        }

        return out
    }

    private suspend fun buildPersonalRows(
        db: LumaDatabase,
        today: LocalDate,
        showPersonalEvents: Boolean,
        showCompleted: Boolean,
        horizonDays: Int
    ): List<AgendaRow> {
        if (!showPersonalEvents) return emptyList()
        val todayIso = today.toString()
        val endIso = today.plusDays(horizonDays.toLong()).toString()
        val customColors = LumaPreferences(context).getCustomCategoryColorsSync()

        data class SortableRow(val dateIso: String, val sortKey: Int, val row: AgendaRow.PersonalTask)

        val combined = mutableListOf<SortableRow>()
        val personalEvents = db.calendarEventDao().getInRange(todayIso, endIso)
            .filter { !EventCategory.fromNameOrDefault(it.category).isCollegeRelated }
        val existingEventIds = personalEvents.map { it.id }.toSet()
        personalEvents
            .filter { showCompleted || !it.isCompleted }
            .forEach { evt ->
                combined.add(
                    SortableRow(
                        dateIso = evt.dateIso,
                        sortKey = evt.startTimeMinutes ?: -1,
                        row = toTaskRow(evt, todayIso, customColors)
                    )
                )
            }

        val planned = db.bytewiseSyncDao().getPlannedLecturesInRange(todayIso, endIso)
            .filter { io.github.impostor343.luma.sync.BytewiseSyncManager.eventIdForPlan(it.planItemId) !in existingEventIds }
        if (planned.isNotEmpty()) {
            val activeCompletions = db.bytewiseSyncDao().getAllCompletionsSnapshot().filter { it.isActive }
            val completedDays = activeCompletions.map { it.day }.toSet()
            val completedSessionIds = activeCompletions.mapNotNull { it.sessionId.ifBlank { null } }.toSet()
            planned.forEach { plan ->
                val done = BytewisePlansParser.isCompleted(plan, completedDays, completedSessionIds)
                if (showCompleted || !done) {
                    combined.add(
                        SortableRow(
                            dateIso = plan.scheduledDate,
                            sortKey = -1000 + plan.orderInDay,
                            row = toBytewisePlanRow(plan, done, todayIso, customColors)
                        )
                    )
                }
            }
        }

        return combined
            .sortedWith(compareBy({ it.dateIso }, { it.sortKey }))
            .map { it.row }
    }

    private fun toTaskRow(
        evt: CalendarEventEntity,
        todayIso: String,
        customColors: Map<String, String> = LumaPreferences(context).getCustomCategoryColorsSync()
    ): AgendaRow.PersonalTask {
        val cat = EventCategory.fromNameOrDefault(evt.category)
        val shortDate = if (evt.dateIso.length >= 5) evt.dateIso.substring(5) else evt.dateIso
        val timeLabel = when {
            evt.dateIso == todayIso && evt.startTimeMinutes != null -> timeRange(evt.startTimeMinutes, evt.endTimeMinutes)
            evt.dateIso == todayIso -> "Today • All Day"
            evt.startTimeMinutes != null -> "$shortDate • ${timeRange(evt.startTimeMinutes, evt.endTimeMinutes)}"
            else -> shortDate
        }
        val parsedDate = runCatching { LocalDate.parse(evt.dateIso) }.getOrNull()
        return AgendaRow.PersonalTask(
            eventId = evt.id,
            fullTitle = evt.title,
            timeText = timeLabel,
            categoryLabel = cat.label,
            statusLabel = if (evt.isCompleted) "Done" else "Open",
            statusColor = if (evt.isCompleted) Color.parseColor("#1A7F55") else Color.parseColor("#0B57D0"),
            dayLabel = parsedDate?.let { dayBadge(it) } ?: shortDate,
            categoryColor = parseColor(evt.colorHexOverride ?: customColors[cat.name] ?: cat.defaultHex),
            completed = evt.isCompleted
        )
    }

    private fun toBytewisePlanRow(
        plan: BytewisePlannedLectureEntity,
        completed: Boolean,
        todayIso: String,
        customColors: Map<String, String>
    ): AgendaRow.PersonalTask {
        val studyCat = EventCategory.READING
        val shortDate = if (plan.scheduledDate.length >= 5) plan.scheduledDate.substring(5) else plan.scheduledDate
        val durationPart = plan.estimatedTime.ifBlank { "Bytewise Plan" }
        val timeLabel = if (plan.scheduledDate == todayIso) {
            "Today • $durationPart"
        } else {
            "$shortDate • $durationPart"
        }
        val parsedDate = runCatching { LocalDate.parse(plan.scheduledDate) }.getOrNull()
        val title = if (plan.day > 0) "Day ${plan.day}: ${plan.title}" else plan.title
        return AgendaRow.PersonalTask(
            eventId = plan.planItemId,
            fullTitle = title,
            timeText = timeLabel,
            categoryLabel = "${studyCat.label} • Bytewise",
            statusLabel = if (completed) "Done" else "Planned",
            statusColor = if (completed) Color.parseColor("#1A7F55") else Color.parseColor("#0B57D0"),
            dayLabel = parsedDate?.let { dayBadge(it) } ?: shortDate,
            categoryColor = parseColor(customColors[studyCat.name] ?: studyCat.defaultHex),
            completed = completed,
            openBytewiseTab = true
        )
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews {
        val item = rows.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.widget_agenda_item_personal)
        return when (item) {
            is AgendaRow.CollegeLecture -> {
                RemoteViews(context.packageName, R.layout.widget_agenda_item_college).apply {
                    setTextViewText(R.id.agenda_item_day_label, item.dayLabel)
                    setInt(R.id.lecture_subject_full, "setBackgroundColor", item.subjectColor)
                    setTextColor(R.id.lecture_subject_full, contrastTextColor(item.subjectColor))
                    setTextViewText(R.id.lecture_number_badge, "L${item.lectureNumber}")
                    setTextViewText(R.id.lecture_subject_full, item.fullSubjectName)
                    setTextViewText(R.id.lecture_time_text, item.timeText)
                    setTextViewText(R.id.lecture_location_text, item.locationText)
                    setTextViewText(R.id.lecture_status_text, item.statusLabel)
                    setTextColor(R.id.lecture_status_text, item.statusColor)
                    setTextViewText(R.id.lecture_smart_bunk_text, item.smartBunkText)
                    setTextColor(R.id.lecture_smart_bunk_text, item.smartBunkColor)
                    val fillIntent = Intent().apply {
                        putExtra(MainActivity.EXTRA_OPEN_LECTURE_ID, item.lectureId)
                        putExtra(MainActivity.EXTRA_OPEN_LECTURE_DATE, item.dateIso)
                    }
                    setOnClickFillInIntent(R.id.agenda_college_item_root, fillIntent)
                }
            }
            is AgendaRow.PersonalTask -> {
                RemoteViews(context.packageName, R.layout.widget_agenda_item_personal).apply {
                    setTextViewText(R.id.agenda_item_day_label, item.dayLabel)
                    setInt(R.id.personal_title_full, "setBackgroundColor", item.categoryColor)
                    setTextColor(R.id.personal_title_full, contrastTextColor(item.categoryColor))
                    setTextViewText(R.id.personal_title_full, struckText(item.fullTitle, item.completed))
                    setTextViewText(R.id.personal_time_text, struckText(item.timeText, item.completed))
                    setTextViewText(R.id.personal_category_text, item.categoryLabel)
                    setTextViewText(R.id.personal_status_text, item.statusLabel)
                    setTextColor(R.id.personal_status_text, item.statusColor)
                    val fillIntent = Intent().apply {
                        if (item.openBytewiseTab) {
                            putExtra(MainActivity.EXTRA_OPEN_TAB, "bytewise")
                        } else {
                            putExtra(MainActivity.EXTRA_OPEN_EVENT_ID, item.eventId)
                        }
                    }
                    setOnClickFillInIntent(R.id.agenda_personal_item_root, fillIntent)
                }
            }
        }
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 2
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = false

    private fun dayBadge(date: LocalDate): String {
        val weekday = date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault())
        return "$weekday\n${date.dayOfMonth}"
    }

    private fun parseColor(hex: String): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(Color.parseColor("#6FB1EC"))

    private fun contrastTextColor(bg: Int): Int {
        val luminance = 0.299 * Color.red(bg) + 0.587 * Color.green(bg) + 0.114 * Color.blue(bg)
        return if (luminance > 158) Color.parseColor("#0D223B") else Color.WHITE
    }

    /** Formats a time range in 12h or 24h based on user settings. */
    private fun timeRange(start: Int, end: Int?): String =
        if (end == null) formatMins(start) else "${formatMins(start)} – ${formatMins(end)}"

    private fun formatMins(mins: Int): String {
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
