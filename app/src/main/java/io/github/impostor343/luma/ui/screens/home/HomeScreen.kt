package io.github.impostor343.luma.ui.screens.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.FreestyleLogEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.ui.screens.bytewise.PlannedBytewiseLectureDialog
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.data.model.FreestyleState
import io.github.impostor343.luma.data.model.MainCategory
import io.github.impostor343.luma.data.prefs.CustomStore
import io.github.impostor343.luma.data.prefs.QuoteMode
import io.github.impostor343.luma.domain.DailyQuote
import io.github.impostor343.luma.domain.DailyQuoteProvider
import io.github.impostor343.luma.domain.FreestyleClock
import io.github.impostor343.luma.scoring.LumaScoringInput
import io.github.impostor343.luma.ui.FreestyleSplit
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.categoryColor
import io.github.impostor343.luma.ui.theme.readableOnColor
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private sealed class TodayTimelineItem(val sortMinutes: Int) {
    data class LectureItem(
        val lecture: TimetableLectureEntity,
        val subjectName: String,
        val status: String?
    ) : TodayTimelineItem(lecture.startTimeMinutes)

    data class EventItem(
        val event: CalendarEventEntity
    ) : TodayTimelineItem(event.startTimeMinutes ?: -1)

    data class BytewisePlanItem(
        val plan: BytewisePlannedLectureEntity,
        val completed: Boolean
    ) : TodayTimelineItem(-1000 + plan.orderInDay.coerceAtLeast(0))
}

@Composable
fun HomeScreen(
    state: LumaUiState,
    onWakeUp: () -> Unit = {},
    onAddSleep: (Long, Long) -> Boolean = { _, _ -> false },
    onAddEventClick: () -> Unit,
    onOpenEvent: (CalendarEventEntity) -> Unit,
    onToggleEvent: (CalendarEventEntity) -> Unit,
    onOpenLecture: (String, String) -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBytewise: () -> Unit = {},
    onOpenBytewiseApp: () -> Unit = {},
    onSetFreestyleState: (FreestyleState) -> Unit,
    onLogFreestyle: (List<FreestyleSplit>, String) -> Unit,
    onDeleteFreestyle: (String) -> Unit,
    freestyleClock: FreestyleClock = FreestyleClock(),
    onFreestyleStart: () -> Unit = {},
    onFreestylePause: () -> Unit = {},
    onFreestyleStop: (List<FreestyleSplit>) -> Unit = {},
    openFreestyleCheckIn: Boolean = false,
    onFreestyleCheckInConsumed: () -> Unit = {}
) {
    val today = remember(state.todayIso) { LocalDate.parse(state.todayIso) }
    val dayOfWeekLabel = remember(today) {
        today.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
    }
    val datePretty = remember(today) {
        today.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()))
    }

    var showFreestyleLogDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    if (showSleepDialog) {
        AddSleepDialog(onDismiss = { showSleepDialog = false }, onSave = onAddSleep)
    }
    LaunchedEffect(openFreestyleCheckIn) {
        if (openFreestyleCheckIn) {
            showFreestyleLogDialog = true
            onFreestyleCheckInConsumed()
        }
    }

    val todayEvents = remember(state.events, state.todayIso) {
        state.events.filter { it.dateIso == state.todayIso }
    }
    val todayTasks = remember(todayEvents) {
        todayEvents.filter {
            EventCategory.fromNameOrDefault(it.category).main == MainCategory.TASK &&
                LumaScoringInput.countsForProgress(it.category)
        }
    }
    val todayRoutines = remember(todayEvents) {
        todayEvents.filter {
            EventCategory.fromNameOrDefault(it.category).main == MainCategory.SCHEDULE &&
                LumaScoringInput.countsForProgress(it.category)
        }
    }
    var selectedPlannedLecture by remember { mutableStateOf<BytewisePlannedLectureEntity?>(null) }

    val bytewiseTodayCount = remember(state.bytewise.allCompletions, state.todayIso) {
        state.bytewise.allCompletions
            .filter { it.isActive && it.localDate == state.todayIso }
            .distinctBy { it.sessionId }
            .size
    }
    val todayPlannedBytewise = remember(state.bytewise.plannedLectures, state.todayIso) {
        state.bytewise.plannedForDate(state.todayIso)
    }
    val todayPlannedDoneCount = remember(todayPlannedBytewise, state.bytewise.activeCompletedDays, state.bytewise.activeCompletedSessionIds) {
        todayPlannedBytewise.count { state.bytewise.isPlanCompleted(it) }
    }
    val bytewiseTileValue = remember(bytewiseTodayCount, todayPlannedBytewise.size, todayPlannedDoneCount) {
        val plannedTotal = todayPlannedBytewise.size
        when {
            plannedTotal > 0 -> {
                val extra = (bytewiseTodayCount - todayPlannedDoneCount).coerceAtLeast(0)
                if (extra > 0) "$todayPlannedDoneCount/$plannedTotal +$extra"
                else "$todayPlannedDoneCount/$plannedTotal today"
            }
            else -> "$bytewiseTodayCount today"
        }
    }
    val studyColor = categoryColor(EventCategory.READING.name, state.settings.customCategoryColors)

    val subjectsById = remember(state.activeSubjects) { state.activeSubjects.associateBy { it.id } }
    val todayAttendanceByLecture = remember(state.activeAttendance, state.todayIso) {
        state.activeAttendance.filter { it.dateIso == state.todayIso }.associateBy { it.lectureId }
    }
    val todayLectures = remember(state.activeLectures, today) {
        state.activeLectures.filter { it.dayOfWeek == today.dayOfWeek.value }
    }

    val unifiedTimeline = remember(
        todayEvents,
        todayLectures,
        todayPlannedBytewise,
        state.bytewise.activeCompletedDays,
        state.bytewise.activeCompletedSessionIds,
        subjectsById,
        todayAttendanceByLecture
    ) {
        val list = mutableListOf<TodayTimelineItem>()
        todayPlannedBytewise.forEach { plan ->
            list.add(
                TodayTimelineItem.BytewisePlanItem(
                    plan = plan,
                    completed = state.bytewise.isPlanCompleted(plan)
                )
            )
        }
        todayLectures.forEach { lec ->
            list.add(
                TodayTimelineItem.LectureItem(
                    lecture = lec,
                    subjectName = subjectsById[lec.subjectId]?.name ?: "Lecture ${lec.lectureNumber}",
                    status = todayAttendanceByLecture[lec.id]?.status
                )
            )
        }
        todayEvents.forEach { evt -> list.add(TodayTimelineItem.EventItem(evt)) }
        list.sortedBy { it.sortMinutes }
    }

    val activeDeadlines = remember(state.events, state.todayIso) {
        state.events.filter {
            !it.isCompleted &&
                (it.isDeadline || it.category == EventCategory.DEADLINE.name ||
                    it.category == EventCategory.ASSIGNMENT.name ||
                    it.category == EventCategory.COLLEGE_EXAM.name)
        }.sortedWith(compareBy({ it.dateIso }, { it.startTimeMinutes ?: Int.MAX_VALUE }))
    }
    val overdueDeadlinesCount = remember(activeDeadlines, state.todayIso) {
        activeDeadlines.count { it.dateIso < state.todayIso }
    }

    val ext = LocalLumaColors.current

    val nowMinuteOfDay by produceState(initialValue = currentMinuteOfDay()) {
        while (true) {
            value = currentMinuteOfDay()
            delay(60_000L - (System.currentTimeMillis() % 60_000L))
        }
    }

    val todayFreestyleLogs = remember(state.freestyleLogs, state.todayIso) {
        state.freestyleLogs.filter { it.dateIso == state.todayIso }
    }

    val appContext = LocalContext.current
    val quoteMode = CustomStore.quoteMode.value
    val quoteLines = CustomStore.customLines.value
    var dailyQuote by remember(quoteMode, quoteLines) { mutableStateOf(DailyQuoteProvider.randomQuote(appContext)) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 660.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.sleepActive) {
            item {
                SleepBanner(startMs = state.sleepStartMs, onWakeUp = onWakeUp)
            }
        }

        // Architectural Editorial Header (Eyebrow + Luma identity + Interactive Mascot, zero personal greetings)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    LumaMascotImage(
                        expression = state.mascotExpression,
                        size = 70.dp,
                        deadlineCount = state.upcomingDeadlinesCount,
                        showDeadlineBadge = state.settings.mascotShowDeadlineNumber,
                        interactive = true
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = dayOfWeekLabel.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.6.sp
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                        Text(
                            text = "Luma",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = datePretty,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LumaIconPillButton(
                        icon = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("home_settings_button")
                    )
                    LumaIconPillButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Add event or task",
                        onClick = onAddEventClick,
                        active = true,
                        modifier = Modifier.testTag("home_add_event_button")
                    )
                }
            }
        }

        // Daily & Monthly Circular Progress Card (Preserved circular progress rings with sweep gradient + MonoFontFamily)
        item {
            LumaCard(
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Daily Progress",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LumaPillBadge(
                            label = dayOfWeekLabel,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LumaProgressRing(
                                progress = state.dailyProgressPercent / 100f,
                                centerLabel = "${state.dailyProgressPercent}%",
                                size = 104.dp,
                                strokeWidth = 7.dp,
                                ringColor = MaterialTheme.colorScheme.primary,
                                secondaryRingColor = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(0.85.dp)
                                .height(72.dp)
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LumaProgressRing(
                                progress = state.monthlyProgressPercent / 100f,
                                centerLabel = "${state.monthlyProgressPercent}%",
                                size = 104.dp,
                                strokeWidth = 7.dp,
                                ringColor = MaterialTheme.colorScheme.secondary,
                                secondaryRingColor = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "This Month",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    LumaDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ProgressMetricTile(
                                label = "Tasks",
                                value = "${todayTasks.count { it.isCompleted }}/${todayTasks.size}",
                                dotColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            ProgressMetricTile(
                                label = "Schedule",
                                value = "${todayRoutines.count { it.isCompleted }}/${todayRoutines.size}",
                                dotColor = ext.success,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ProgressMetricTile(
                                label = "Bytewise",
                                value = bytewiseTileValue,
                                dotColor = studyColor,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenBytewise)
                            )
                            ProgressMetricTile(
                                label = "Deadlines",
                                value = "${state.upcomingDeadlinesCount} active",
                                dotColor = if (state.upcomingDeadlinesCount > 0) ext.danger else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Horizontally Scrollable Deadlines (Overdue + Upcoming, aligned with Deadlines metric tile)
        if (activeDeadlines.isNotEmpty()) {
            item {
                val upcomingOnly = activeDeadlines.size - overdueDeadlinesCount
                val headerAction = when {
                    overdueDeadlinesCount > 0 && upcomingOnly > 0 -> "$overdueDeadlinesCount overdue • $upcomingOnly due"
                    overdueDeadlinesCount > 0 -> "$overdueDeadlinesCount overdue"
                    else -> "$upcomingOnly due"
                }
                SectionHeader(
                    title = if (overdueDeadlinesCount > 0) "Deadlines" else "Upcoming Deadlines",
                    actionLabel = headerAction,
                    onAction = onOpenCalendar
                )
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(activeDeadlines, key = { it.id }) { deadline ->
                        val cat = EventCategory.fromNameOrDefault(deadline.category)
                        val catColor = categoryColor(deadline.category, state.settings.customCategoryColors)
                        val daysLeft = runCatching {
                            ChronoUnit.DAYS.between(today, LocalDate.parse(deadline.dateIso)).toInt()
                        }.getOrDefault(0)
                        val isOverdue = daysLeft < 0
                        val badgeText = when {
                            daysLeft == -1 -> "1d overdue"
                            daysLeft < -1 -> "${-daysLeft}d overdue"
                            daysLeft == 0 -> "Today"
                            daysLeft == 1 -> "Tomorrow"
                            else -> "In $daysLeft days"
                        }
                        val prettyDueDate = runCatching {
                            LocalDate.parse(deadline.dateIso)
                                .format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
                        }.getOrDefault(deadline.dateIso)
                        val cardAccent = if (isOverdue) ext.danger else catColor

                        LumaCard(
                            modifier = Modifier.width(214.dp),
                            borderColor = if (isOverdue) ext.danger.copy(alpha = 0.48f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.85f),
                            contentPadding = PaddingValues(14.dp),
                            onClick = { onOpenEvent(deadline) }
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(catColor)
                                        )
                                        Text(
                                            text = cat.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    LumaPillBadge(
                                        label = badgeText,
                                        color = if (daysLeft <= 1) ext.danger else catColor
                                    )
                                }

                                Text(
                                    text = deadline.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Text(
                                    text = "$prettyDueDate • ${formatTimeMinutes(deadline.startTimeMinutes)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = if (isOverdue) ext.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Today's Schedule (Unified Chronological Timeline)
        item {
            SectionHeader(
                title = "Today's Schedule",
                actionLabel = "Calendar",
                onAction = onOpenCalendar
            )
        }

        if (unifiedTimeline.isEmpty()) {
            item {
                LumaEmptyState(
                    title = "Clear schedule today",
                    subtitle = "Add a personal task, event, or set up your College timetable to see your day here.",
                    actionLabel = "Add Event",
                    onAction = onAddEventClick,
                    icon = Icons.Rounded.EventAvailable
                )
            }
        } else {
            item {
                LumaCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Column {
                        unifiedTimeline.forEachIndexed { index, item ->
                            when (item) {
                                is TodayTimelineItem.LectureItem -> {
                                    val statusLabel = when (item.status) {
                                        AttendanceStatus.ATTENDED.name -> "Attended"
                                        AttendanceStatus.ABSENT.name -> "Absent"
                                        AttendanceStatus.CANCELLED.name -> "Cancelled"
                                        AttendanceStatus.HOLIDAY.name -> "Holiday"
                                        else -> "Mark"
                                    }
                                    val statusColor = when (item.status) {
                                        AttendanceStatus.ATTENDED.name -> ext.success
                                        AttendanceStatus.ABSENT.name -> ext.danger
                                        else -> ext.dustyBlue
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onOpenLecture(item.lecture.id, state.todayIso) }
                                            .padding(horizontal = 4.dp, vertical = 10.dp)
                                            .testTag("home_lecture_${item.lecture.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(38.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(ext.dustyBlue)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "L${item.lecture.lectureNumber} • ${item.subjectName}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val loc = listOf(item.lecture.room, item.lecture.building)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" • ")
                                            Text(
                                                text = formatTimeRange(item.lecture.startTimeMinutes, item.lecture.endTimeMinutes) +
                                                    if (loc.isNotBlank()) " • $loc" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        LumaPillBadge(
                                            label = statusLabel,
                                            color = statusColor
                                        )
                                    }
                                }

                                is TodayTimelineItem.EventItem -> {
                                    val evt = item.event
                                    val color = categoryColor(evt.category, state.settings.customCategoryColors)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onOpenEvent(evt) }
                                            .padding(horizontal = 2.dp, vertical = 8.dp)
                                            .testTag("home_event_${evt.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (evt.category == EventCategory.DIARY.name) {
                                            Box(
                                                modifier = Modifier.size(40.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.EditNote,
                                                    contentDescription = "Open diary entry",
                                                    tint = color,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        } else if (EventCategory.fromNameOrDefault(evt.category).main != MainCategory.EVENT) {
                                            Checkbox(
                                                checked = evt.isCompleted,
                                                onCheckedChange = { onToggleEvent(evt) },
                                                modifier = Modifier.testTag("home_event_check_${evt.id}")
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .padding(start = 10.dp, end = 4.dp)
                                                    .width(3.dp)
                                                    .height(34.dp)
                                                    .clip(RoundedCornerShape(99.dp))
                                                    .background(color)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                        )

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = evt.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                textDecoration = if (evt.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                                                color = if (evt.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant
                                                else MaterialTheme.colorScheme.onSurface
                                            )
                                            val rowStatus = taskStatusFor(evt, state.todayIso, nowMinuteOfDay)
                                            if (evt.category != EventCategory.DIARY.name) {
                                                val startMin = evt.startTimeMinutes
                                                val minutesToStart = if (rowStatus == TaskStatus.UPCOMING && evt.dateIso == state.todayIso && startMin != null) {
                                                    startMin - nowMinuteOfDay
                                                } else null
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    StatusChip(rowStatus)
                                                    if (minutesToStart != null) {
                                                        Text(
                                                            text = formatMinutesUntilStart(minutesToStart),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = formatTimeRange(evt.startTimeMinutes, evt.endTimeMinutes) +
                                                    if (evt.location.isNotBlank()) " • ${evt.location}" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (evt.earlyFinishEnabled && !evt.isCompleted && rowStatus != TaskStatus.MISSED) {
                                                Text(
                                                    text = "Finish early",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .clickable { onToggleEvent(evt) }
                                                        .padding(top = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                is TodayTimelineItem.BytewisePlanItem -> {
                                    val plan = item.plan
                                    val done = item.completed
                                    val badgeColor = if (done) ext.success else studyColor
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { selectedPlannedLecture = plan }
                                            .padding(horizontal = 4.dp, vertical = 10.dp)
                                            .testTag("home_bytewise_plan_${plan.planItemId}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(40.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(badgeColor)
                                        )
                                        Icon(
                                            imageVector = if (done) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.MenuBook,
                                            contentDescription = if (done) "Completed in Bytewise" else "Planned Bytewise lecture",
                                            tint = badgeColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = if (plan.day > 0) "Day ${plan.day} • ${plan.title}" else plan.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
                                                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val subtitle = buildList {
                                                val mod = plan.moduleName.ifBlank { plan.moduleId }
                                                if (mod.isNotBlank()) add(mod)
                                                if (plan.topicName.isNotBlank()) add(plan.topicName)
                                                if (plan.estimatedTime.isNotBlank()) add(plan.estimatedTime)
                                            }.joinToString(" • ")
                                            if (subtitle.isNotBlank()) {
                                                Text(
                                                    text = subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (plan.dayFocus.isNotBlank()) {
                                                Text(
                                                    text = plan.dayFocus,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = studyColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        LumaPillBadge(
                                            label = if (done) "Done" else EventCategory.READING.label,
                                            color = badgeColor
                                        )
                                    }
                                }
                            }
                            if (index < unifiedTimeline.lastIndex) {
                                LumaDivider(modifier = Modifier.padding(horizontal = 4.dp))
                            }
                        }
                    }
                }
            }
        }

        // Freestyle Mode Card
        item {
            FreestyleControlCard(
                freestyleState = state.settings.freestyleState,
                recentLogs = todayFreestyleLogs,
                onSetState = onSetFreestyleState,
                onAddManual = { showFreestyleLogDialog = true },
                clock = freestyleClock,
                onStart = onFreestyleStart,
                onPause = onFreestylePause,
                onStop = onFreestyleStop,
                onDeleteLog = onDeleteFreestyle
            )
        }

        // Standalone Calm Sleep Tracker Card (preserves exact AddSleepDialog & testTag)
        item {
            SleepTrackerHomeCard(
                sleepActive = state.sleepActive,
                onLogSleep = { showSleepDialog = true }
            )
        }

        // Daily Quote Card (understated parchment editorial presentation with shuffle animation)
        if (quoteMode != QuoteMode.OFF) {
            item {
                DailyQuoteCard(
                    quote = dailyQuote,
                    onShuffle = { dailyQuote = DailyQuoteProvider.randomQuote(appContext, avoid = dailyQuote) }
                )
            }
        }
    }

    if (showFreestyleLogDialog) {
        FreestyleLogDialog(
            onDismiss = { showFreestyleLogDialog = false },
            onSave = { splits, notes ->
                onLogFreestyle(splits, notes)
                showFreestyleLogDialog = false
            }
        )
    }

    selectedPlannedLecture?.let { plan ->
        PlannedBytewiseLectureDialog(
            plan = plan,
            completed = state.bytewise.isPlanCompleted(plan),
            todayIso = state.todayIso,
            customCategoryColors = state.settings.customCategoryColors,
            onDismiss = { selectedPlannedLecture = null },
            onOpenBytewiseApp = onOpenBytewiseApp
        )
    }
}

@Composable
private fun ProgressMetricTile(
    label: String,
    value: String,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.70f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SleepTrackerHomeCard(
    sleepActive: Boolean,
    onLogSleep: () -> Unit
) {
    val ext = LocalLumaColors.current
    LumaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(12.dp),
                color = ext.dustyBlue.copy(alpha = 0.11f),
                border = BorderStroke(0.7.dp, ext.dustyBlue.copy(alpha = 0.25f)),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Bedtime,
                        contentDescription = null,
                        tint = ext.dustyBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Sleep Tracker",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (sleepActive) "Sleep mode is active right now."
                    else "Log a past sleep to credit your daily rest blocks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LumaTonalButton(
                text = "Log Sleep",
                onClick = onLogSleep,
                modifier = Modifier.testTag("activity_add_sleep_button")
            )
        }
    }
}

@Composable
private fun FreestyleControlCard(
    freestyleState: FreestyleState,
    recentLogs: List<FreestyleLogEntity>,
    onSetState: (FreestyleState) -> Unit,
    onAddManual: () -> Unit,
    clock: FreestyleClock,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onStop: (List<FreestyleSplit>) -> Unit,
    onDeleteLog: (String) -> Unit
) {
    val ext = LocalLumaColors.current
    val reducedMotion = rememberReducedMotion()
    var showStopDialog by remember { mutableStateOf(false) }

    LumaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Freestyle Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Track unscheduled reading, movies, study, or breaks",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(10.dp))
            LumaIconPillButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Add freestyle activity manually",
                onClick = onAddManual,
                modifier = Modifier.testTag("freestyle_add_button")
            )
        }

        Spacer(Modifier.height(14.dp))

        // 3-state selector: START / PAUSE / STOP
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(FreestyleState.ON, FreestyleState.PAUSE, FreestyleState.OFF).forEach { mode ->
                val selected = freestyleState == mode
                val activeBg = when (mode) {
                    FreestyleState.ON -> MaterialTheme.colorScheme.primary
                    FreestyleState.PAUSE -> ext.warning
                    FreestyleState.OFF -> ext.stoneButtonBg
                }
                val bgColor by animateColorAsState(
                    targetValue = if (selected) activeBg else ext.cardSoftBg,
                    animationSpec = tween(if (reducedMotion) 0 else LumaMotion.FAST_MS),
                    label = "freestyle_btn_bg"
                )
                val contentColor = when {
                    selected && mode != FreestyleState.OFF -> readableOnColor(activeBg)
                    selected -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            when (mode) {
                                FreestyleState.ON -> onStart()
                                FreestyleState.PAUSE -> onPause()
                                FreestyleState.OFF -> if (clock.isActive) showStopDialog = true else onSetState(mode)
                            }
                        }
                        .testTag("freestyle_state_${mode.name.lowercase()}"),
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    border = BorderStroke(
                        1.dp,
                        if (selected) activeBg else ext.cardBorder
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = when (mode) {
                                FreestyleState.ON -> "START"
                                FreestyleState.PAUSE -> "PAUSE"
                                FreestyleState.OFF -> "STOP"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = contentColor
                        )
                    }
                }
            }
        }

        if (clock.isActive) {
            val nowMs by produceState(System.currentTimeMillis(), clock.sessionStartMs, clock.runningSinceMs) {
                while (true) {
                    value = System.currentTimeMillis()
                    delay(1_000L)
                }
            }
            Spacer(Modifier.height(10.dp))
            val clockAccent = if (clock.isRunning) MaterialTheme.colorScheme.primary else ext.warning
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = clockAccent.copy(alpha = 0.11f),
                border = BorderStroke(0.7.dp, clockAccent.copy(alpha = 0.25f))
            ) {
                Text(
                    text = if (clock.isRunning) {
                        "Started ${formatEpochTime(clock.sessionStartMs)} • ${formatClock(clock.elapsedMs(nowMs))}"
                    } else {
                        "Paused • ${formatClock(clock.elapsedMs(nowMs))}"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = clockAccent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        if (showStopDialog) {
            StopFreestyleDialog(
                elapsedMinutes = (clock.elapsedMs(System.currentTimeMillis()) / 60_000L).toInt().coerceAtLeast(0),
                onDismiss = { showStopDialog = false },
                onConfirm = { splits ->
                    onStop(splits)
                    showStopDialog = false
                }
            )
        }

        if (recentLogs.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Nothing logged today yet. Tap + to record an unscheduled activity.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Spacer(Modifier.height(12.dp))
            LumaDivider()
            Spacer(Modifier.height(6.dp))
            recentLogs.forEachIndexed { idx, log ->
                val typeLabel = FreestyleActivityType.entries.firstOrNull { it.name == log.activityType }?.label ?: log.activityType
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = log.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${formatEpochTime(log.startedAt)} – ${formatEpochTime(log.endedAt)} • $typeLabel • ${log.durationMinutes} min",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onDeleteLog(log.id) }) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete freestyle entry",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (idx < recentLogs.lastIndex) {
                    LumaDivider()
                }
            }
        }
    }
}

private data class FreestyleRow(val type: FreestyleActivityType, val title: String, val minutesText: String)

@Composable
private fun FreestyleLogDialog(
    onDismiss: () -> Unit,
    onSave: (List<FreestyleSplit>, String) -> Unit
) {
    val ext = LocalLumaColors.current
    val rows = remember { mutableStateListOf(FreestyleRow(FreestyleActivityType.MOVIES, "", "45")) }
    var notes by remember { mutableStateOf("") }
    val totalMinutes = rows.sumOf { it.minutesText.toIntOrNull() ?: 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                "Log Freestyle Activity",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rows.forEachIndexed { index, row ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Category ${index + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            if (rows.size > 1) {
                                TextButton(onClick = { rows.removeAt(index) }) { Text("Remove") }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(FreestyleActivityType.entries) { type ->
                                LumaFilterPill(
                                    label = type.label,
                                    selected = row.type == type,
                                    onClick = { rows[index] = row.copy(type = type) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = row.title,
                            onValueChange = { rows[index] = row.copy(title = it) },
                            label = { Text("Title (e.g., Interstellar)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = row.minutesText,
                            onValueChange = { rows[index] = row.copy(minutesText = it.filter { c -> c.isDigit() }) },
                            label = { Text("Minutes") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                TextButton(onClick = { rows.add(FreestyleRow(FreestyleActivityType.LEARNING, "", "30")) }) {
                    Text("+ Add another category")
                }
                Text(
                    "Total: $totalMinutes min",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            LumaPrimaryButton(
                text = "Save",
                onClick = {
                    val splits = rows.map {
                        FreestyleSplit(
                            type = it.type,
                            title = it.title.trim(),
                            minutes = (it.minutesText.toIntOrNull() ?: 30).coerceAtLeast(1)
                        )
                    }
                    onSave(splits, notes.trim())
                },
                modifier = Modifier.testTag("freestyle_save_button")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun currentMinuteOfDay(): Int {
    val now = java.time.LocalTime.now()
    return now.hour * 60 + now.minute
}

private fun formatMinutesUntilStart(minutes: Int): String = when {
    minutes <= 0 -> "Starting now"
    minutes < 60 -> "Starts in $minutes min"
    minutes % 60 == 0 -> "Starts in ${minutes / 60} h"
    else -> "Starts in ${minutes / 60} h ${minutes % 60} min"
}

private enum class TaskStatus(val label: String) {
    UPCOMING("Upcoming"), ACTIVE("Active"), MISSED("Missed"), DONE("Done"), FINISHED_EARLY("Finished early")
}

private fun taskStatusFor(evt: CalendarEventEntity, todayIso: String, nowMin: Int): TaskStatus {
    if (evt.isCompleted) {
        val completed = evt.completedAt
        val end = evt.endTimeMinutes
        if (evt.earlyFinishEnabled && completed != null && end != null && evt.dateIso == todayIso) {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = completed }
            val doneMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
            if (doneMin < end) return TaskStatus.FINISHED_EARLY
        }
        return TaskStatus.DONE
    }
    val start = evt.startTimeMinutes
    return when {
        evt.dateIso < todayIso -> TaskStatus.MISSED
        evt.dateIso > todayIso -> TaskStatus.UPCOMING
        start == null -> TaskStatus.ACTIVE
        nowMin < start -> TaskStatus.UPCOMING
        nowMin <= (evt.endTimeMinutes ?: (start + 60)) -> TaskStatus.ACTIVE
        else -> TaskStatus.MISSED
    }
}

@Composable
private fun StatusChip(status: TaskStatus) {
    val ext = LocalLumaColors.current
    val color = when (status) {
        TaskStatus.UPCOMING -> MaterialTheme.colorScheme.primary
        TaskStatus.ACTIVE, TaskStatus.DONE, TaskStatus.FINISHED_EARLY -> ext.success
        TaskStatus.MISSED -> ext.danger
    }
    LumaPillBadge(label = status.label, color = color)
}

@Composable
private fun DailyQuoteCard(quote: DailyQuote, onShuffle: () -> Unit) {
    LumaCard(
        contentPadding = PaddingValues(18.dp),
        onClick = onShuffle
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "DAILY NOTE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.4.sp
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Shuffle quote",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Tap for another",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LumaStatusCrossfade(
                targetState = quote,
                label = "daily_quote_crossfade"
            ) { q ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "\u201C${q.text}\u201D",
                        style = MaterialTheme.typography.titleMedium.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = buildString {
                            append("— ")
                            append(q.speaker)
                            if (q.source.isNotBlank()) append(" · ").append(q.source)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private data class StopRow(val type: FreestyleActivityType, val title: String, val minutesText: String)

@Composable
private fun StopFreestyleDialog(
    elapsedMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (List<FreestyleSplit>) -> Unit
) {
    val rows = remember { mutableStateListOf(StopRow(FreestyleActivityType.MOVIES, "", elapsedMinutes.coerceAtLeast(1).toString())) }
    val logged = rows.sumOf { it.minutesText.toIntOrNull() ?: 0 }
    val valid = logged > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                "Save freestyle session",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    "Each category starts where the previous one ended, beginning at your Start time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                rows.forEachIndexed { i, row ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FreestyleActivityType.entries.forEach { t ->
                                LumaFilterPill(
                                    label = t.label,
                                    selected = row.type == t,
                                    onClick = { rows[i] = row.copy(type = t) }
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = row.title,
                                onValueChange = { rows[i] = row.copy(title = it) },
                                label = { Text("Title") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = row.minutesText,
                                onValueChange = { rows[i] = row.copy(minutesText = it.filter(Char::isDigit)) },
                                label = { Text("Min") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.width(88.dp)
                            )
                            if (rows.size > 1) {
                                TextButton(onClick = { rows.removeAt(i) }) { Text("Remove") }
                            }
                        }
                    }
                }
                TextButton(onClick = { rows.add(StopRow(FreestyleActivityType.MOVIES, "", "")) }) {
                    Text("+ Add category")
                }
                Text(
                    "Logged $logged of $elapsedMinutes min",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                )
            }
        },
        confirmButton = {
            LumaPrimaryButton(
                text = "Save",
                enabled = valid,
                onClick = {
                    onConfirm(
                        rows.filter { (it.minutesText.toIntOrNull() ?: 0) > 0 }.map {
                            FreestyleSplit(it.type, it.title.trim(), it.minutesText.toInt())
                        }
                    )
                }
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun formatClock(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val sec = total % 60
    return if (h > 0) "%dh %02dm %02ds".format(h, m, sec) else "%dm %02ds".format(m, sec)
}
