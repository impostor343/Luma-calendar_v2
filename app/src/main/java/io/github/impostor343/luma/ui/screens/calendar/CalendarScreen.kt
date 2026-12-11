package io.github.impostor343.luma.ui.screens.calendar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.impostor343.luma.data.db.BytewiseCompletionEntity
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.DiaryEntryEntity
import io.github.impostor343.luma.data.db.FreestyleLogEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.data.model.MascotExpression
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.scoring.LumaScoringInput
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.sync.BytewiseSyncManager
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private enum class CalendarViewMode(val label: String) {
    MONTH("Month"),
    AGENDA("Agenda"),
    DAY("Day"),
    WRAP("Wrap")
}

/**
 * Calendar Screen — visual redesign in Quiet Editorial x Soft Botanical UI,
 * preserving all existing views (Month, Agenda, Day, Wrap), date selection,
 * category colours, lectures, freestyle logs, reviews, diary entries, and day history.
 */
@Composable
fun CalendarScreen(
    state: LumaUiState,
    initialSelectedDateIso: String?,
    onAddEventForDate: (String) -> Unit,
    onAddEventForRange: (String, Int, Int) -> Unit = { _, _, _ -> },
    onOpenEvent: (CalendarEventEntity) -> Unit,
    onRescheduleEvent: (String, Int, Int) -> Unit = { _, _, _ -> },
    onQuickCreateEvent: (String, EventCategory, String, Int, Int) -> Unit = { _, _, _, _, _ -> },
    onOpenLecture: (String, String) -> Unit = { _, _ -> },
    onOpenDiaryEntry: (DiaryEntryEntity) -> Unit,
    onAddDiaryEntry: (String) -> Unit,
    onOpenBytewiseApp: () -> Unit = {},
    onOpenBytewisePlan: (BytewisePlannedLectureEntity) -> Unit = {}
) {
    val today = remember(state.todayIso) { LocalDate.parse(state.todayIso) }
    var selectedDate by remember(initialSelectedDateIso) {
        mutableStateOf(
            runCatching { LocalDate.parse(initialSelectedDateIso ?: state.todayIso) }.getOrDefault(today)
        )
    }
    var displayedMonth by remember(selectedDate) { mutableStateOf(YearMonth.from(selectedDate)) }
    var viewMode by remember { mutableStateOf(CalendarViewMode.MONTH) }

    val eventsByDate = remember(state.events) { state.events.groupBy { it.dateIso } }
    val allEventIds = remember(state.events) { state.events.map { it.id }.toSet() }
    val unscheduledPlannedByDate = remember(state.bytewise.plannedLectures, allEventIds) {
        state.bytewise.plannedLectures
            .filter { BytewiseSyncManager.eventIdForPlan(it.planItemId) !in allEventIds }
            .groupBy { it.scheduledDate }
    }
    val plannedByDate = remember(state.bytewise.plannedLectures) {
        state.bytewise.plannedLectures.groupBy { it.scheduledDate }
    }
    val studyColor = categoryColor(EventCategory.BYTEWISE.name, state.settings.customCategoryColors)
    val ext = LocalLumaColors.current
    val reducedMotion = rememberReducedMotion()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .padding(horizontal = 16.dp)
    ) {
        // Architectural Editorial Header
        LumaScreenHeader(
            eyebrow = "Schedule",
            title = "Calendar",
            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
        ) {
            if (selectedDate != today || displayedMonth != YearMonth.from(today)) {
                Surface(
                    onClick = {
                        selectedDate = today
                        displayedMonth = YearMonth.from(today)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp
                ) {
                    Text(
                        text = "Today",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            LumaIconPillButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Add event",
                onClick = { onAddEventForDate(selectedDate.toString()) },
                active = true,
                modifier = Modifier.testTag("calendar_add_button")
            )
        }

        // Centered Month Navigator: < Month Year > (hidden in Day mode since Day view has its own 7-day strip)
        if (viewMode != CalendarViewMode.DAY) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LumaIconPillButton(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = "Previous month",
                    onClick = { displayedMonth = displayedMonth.minusMonths(1) },
                    modifier = Modifier.testTag("calendar_prev_month")
                )

                Text(
                    text = "${displayedMonth.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${displayedMonth.year}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            selectedDate = today
                            displayedMonth = YearMonth.from(today)
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )

                LumaIconPillButton(
                    icon = Icons.Rounded.ChevronRight,
                    contentDescription = "Next month",
                    onClick = { displayedMonth = displayedMonth.plusMonths(1) },
                    modifier = Modifier.testTag("calendar_next_month")
                )
            }
        }

        // Recessed Segmented Switch: Month | Agenda | Day | Wrap
        LumaSegmentedControl(
            items = CalendarViewMode.entries,
            selected = viewMode,
            labelFor = { it.label },
            onSelect = { viewMode = it },
            testTagPrefix = "calendar_mode_",
            modifier = Modifier.padding(bottom = 10.dp)
        )

        if (viewMode == CalendarViewMode.WRAP) {
            MonthlyWrapPanel(
                months = state.monthlyWraps,
                modifier = Modifier.weight(1f)
            )
        } else if (viewMode == CalendarViewMode.DAY) {
            DayHourlyPanel(
                state = state,
                date = selectedDate,
                onSelectDate = { d ->
                    selectedDate = d
                    displayedMonth = YearMonth.from(d)
                },
                onOpenEvent = onOpenEvent,
                onRescheduleEvent = onRescheduleEvent,
                onQuickCreateEvent = onQuickCreateEvent,
                onOpenDiaryEntry = onOpenDiaryEntry,
                onAddRange = { s, e -> onAddEventForRange(selectedDate.toString(), s, e) },
                onOpenPlannedLecture = onOpenBytewisePlan,
                onOpenLecture = onOpenLecture,
                modifier = Modifier.weight(1f)
            )
        } else if (viewMode == CalendarViewMode.MONTH) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Monthly Grid Card
                item(key = "month_grid") {
                    LumaCard(
                        contentPadding = PaddingValues(top = 12.dp, bottom = 10.dp, start = 6.dp, end = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { d ->
                                Text(
                                    text = d,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        val firstOfMonth = displayedMonth.atDay(1)
                        val startOffset = firstOfMonth.dayOfWeek.value % 7
                        val gridStart = firstOfMonth.minusDays(startOffset.toLong())
                        val totalCells = startOffset + displayedMonth.lengthOfMonth()
                        val rowCount = if (totalCells > 35) 6 else 5

                        for (row in 0 until rowCount) {
                            LumaDivider(modifier = Modifier.padding(horizontal = 4.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                            ) {
                                for (col in 0 until 7) {
                                    val date = gridStart.plusDays((row * 7 + col).toLong())
                                    val dateIso = date.toString()
                                    val isCurrentMonth = date.month == displayedMonth.month
                                    val isToday = date == today
                                    val isSelected = date == selectedDate
                                    val dayEvents = eventsByDate[dateIso].orEmpty()
                                    val dayPlanned = unscheduledPlannedByDate[dateIso].orEmpty()

                                    val circleBg by animateColorAsState(
                                        targetValue = when {
                                            isSelected -> MaterialTheme.colorScheme.primary
                                            isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            else -> Color.Transparent
                                        },
                                        animationSpec = tween(if (reducedMotion) 0 else LumaMotion.FAST_MS),
                                        label = "cal_day_bg"
                                    )
                                    val numberColor = when {
                                        isSelected -> MaterialTheme.colorScheme.onPrimary
                                        isToday -> MaterialTheme.colorScheme.primary
                                        isCurrentMonth -> MaterialTheme.colorScheme.onSurface
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 78.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                                                else Color.Transparent
                                            )
                                            .clickable { selectedDate = date }
                                            .padding(horizontal = 2.dp, vertical = 5.dp)
                                            .testTag("calendar_cell_$dateIso")
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(circleBg)
                                                    .then(
                                                        if (isToday && !isSelected) {
                                                            Modifier.border(
                                                                1.5.dp,
                                                                MaterialTheme.colorScheme.primary,
                                                                CircleShape
                                                            )
                                                        } else Modifier
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = date.dayOfMonth.toString(),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = MonoFontFamily
                                                    ),
                                                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = numberColor
                                                )
                                            }

                                            state.dailyMoods[dateIso]?.let { mood ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(moodDotColor(mood))
                                                        .testTag("calendar_mood_$dateIso")
                                                )
                                            }

                                            val totalChips = dayEvents.size + dayPlanned.size
                                            var renderedChips = 0
                                            dayEvents.take(2).forEach { evt ->
                                                val chipColor = evt.colorHexOverride?.ifBlank { null }?.let { parseHexColor(it) }
                                                    ?: categoryColor(evt.category, state.settings.customCategoryColors)
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(chipColor.copy(alpha = if (ext.isDark) 0.30f else 0.18f))
                                                        .padding(horizontal = 3.dp, vertical = 1.5.dp)
                                                ) {
                                                    Text(
                                                        text = evt.title,
                                                        fontSize = 9.sp,
                                                        lineHeight = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Clip,
                                                        textDecoration = if (evt.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                                    )
                                                }
                                                renderedChips++
                                            }
                                            if (renderedChips < 2 && dayPlanned.isNotEmpty()) {
                                                dayPlanned.take(2 - renderedChips).forEach { plan ->
                                                    val done = state.bytewise.isPlanCompleted(plan)
                                                    val chipLabel = if (plan.day > 0) "D${plan.day}: ${plan.title}" else plan.title
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(studyColor.copy(alpha = if (ext.isDark) 0.30f else 0.18f))
                                                            .padding(horizontal = 3.dp, vertical = 1.5.dp)
                                                    ) {
                                                        Text(
                                                            text = chipLabel,
                                                            fontSize = 9.sp,
                                                            lineHeight = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Clip,
                                                            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None
                                                        )
                                                    }
                                                }
                                            }

                                            if (totalChips > 2) {
                                                Text(
                                                    text = "+${totalChips - 2}",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Selected Day Full Agenda + History + Lectures + Freestyle + Reviews + Diary
                item(key = "selected_day_details") {
                    val dateIso = selectedDate.toString()
                    val dayEvents = eventsByDate[dateIso].orEmpty()
                        .filterNot { io.github.impostor343.luma.domain.DayViewHelpers.isDiaryCalendarMarker(it) }
                    val dayPlanned = plannedByDate[dateIso].orEmpty()
                    val dayUnscheduledPlanned = unscheduledPlannedByDate[dateIso].orEmpty()
                    val dayLectures = state.activeLectures
                        .filter { it.dayOfWeek == selectedDate.dayOfWeek.value }
                        .sortedBy { it.startTimeMinutes }
                    val subjectsById = state.activeSubjects.associateBy { it.id }
                    val attendanceByLecture = state.activeAttendance
                        .filter { it.dateIso == dateIso }
                        .associateBy { it.lectureId }
                    val dayFreestyle = state.freestyleLogs.filter { it.dateIso == dateIso }.sortedBy { it.startedAt }
                    val dayReviews = state.reviews.filter { it.dateIso == dateIso }.sortedByDescending { it.createdAt }
                    val dayDiary = state.diaryEntries.filter { it.dateIso == dateIso }.sortedByDescending { it.timeMinutes }

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SelectedDateAgendaCard(
                            wakeUpMs = state.wakeUpByDate[dateIso],
                            date = selectedDate,
                            isToday = selectedDate == today,
                            events = dayEvents,
                            customColors = state.settings.customCategoryColors,
                            onAddClick = { onAddEventForDate(dateIso) },
                            onEventClick = onOpenEvent
                        )

                        if (dayUnscheduledPlanned.isNotEmpty()) {
                            PlannedBytewiseDayCard(
                                plannedLectures = dayUnscheduledPlanned,
                                isPlanCompleted = state.bytewise::isPlanCompleted,
                                studyColor = studyColor,
                                onPlanClick = onOpenBytewisePlan
                            )
                        }

                        DayHistoryCard(
                            dateIso = dateIso,
                            todayIso = state.todayIso,
                            events = state.events,
                            bytewiseSessions = state.bytewise.allCompletions,
                            plannedBytewise = dayPlanned,
                            isPlanCompleted = state.bytewise::isPlanCompleted,
                            freestyle = state.freestyleLogs,
                            diary = state.diaryEntries
                        )

                        LumaCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.School,
                                    contentDescription = null,
                                    tint = ext.dustyBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "College Lectures",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            if (dayLectures.isEmpty()) {
                                Text(
                                    "No timetable lectures for this date.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                dayLectures.forEachIndexed { idx, lecture ->
                                    val subject = subjectsById[lecture.subjectId]
                                    val location = listOf(lecture.room, lecture.building)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                        .ifBlank { "Location not set" }
                                    val rawStatus = attendanceByLecture[lecture.id]?.status
                                    val attendance = rawStatus?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Not marked"
                                    val statusColor = when (rawStatus) {
                                        "ATTENDED" -> ext.success
                                        "ABSENT" -> ext.danger
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "L${lecture.lectureNumber} • ${subject?.name ?: "Lecture"}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                "${formatTimeRange(lecture.startTimeMinutes, lecture.endTimeMinutes)} • $location",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = statusColor.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                attendance,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = statusColor,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    if (idx < dayLectures.lastIndex) LumaDivider()
                                }
                            }
                        }

                        LumaCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.SelfImprovement,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Freestyle Logs",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            if (dayFreestyle.isEmpty()) {
                                Text(
                                    "No freestyle activities logged.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                dayFreestyle.forEachIndexed { idx, log ->
                                    val typeLabel = FreestyleActivityType.entries
                                        .firstOrNull { it.name == log.activityType }?.label ?: log.activityType
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 5.dp)
                                    ) {
                                        Text(
                                            log.title.ifBlank { typeLabel },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "$typeLabel • ${log.durationMinutes} min",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (log.notes.isNotBlank()) {
                                            Text(
                                                log.notes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    if (idx < dayFreestyle.lastIndex) LumaDivider()
                                }
                            }
                        }

                        LumaCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = ext.starGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Reviews",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            if (dayReviews.isEmpty()) {
                                Text(
                                    "No reviews saved for this date.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                dayReviews.forEachIndexed { idx, review ->
                                    val categoryLabel = ReviewCategory.entries
                                        .firstOrNull { it.name == review.category }?.label
                                        ?: review.customCategory.ifBlank { "Other" }
                                    val isOutOfTen = review.category == ReviewCategory.MOVIES.name || review.category == ReviewCategory.SERIES.name
                                    val maxScale = if (isOutOfTen) 10 else 5
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 5.dp)
                                    ) {
                                        Text(
                                            review.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "$categoryLabel • ${"%.1f".format(review.rating)}/$maxScale",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (review.writtenReview.isNotBlank()) {
                                            Text(
                                                review.writtenReview,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (idx < dayReviews.lastIndex) LumaDivider()
                                }
                            }
                        }

                        LumaCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.MenuBook,
                                        contentDescription = null,
                                        tint = ext.subtleLavender,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        "Diary Entry",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onAddDiaryEntry(dateIso) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = ext.heroSageBg
                                ) {
                                    Text(
                                        text = if (dayDiary.isEmpty()) "+ Write" else "+ New",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            if (dayDiary.isEmpty()) {
                                Text(
                                    "No diary entry for this date.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                dayDiary.forEachIndexed { idx, entry ->
                                    val locked = AppLockManager.isEntryLocked(entry)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onOpenDiaryEntry(entry) }
                                            .padding(vertical = 6.dp, horizontal = 4.dp)
                                    ) {
                                        Text(
                                            text = if (locked) "Diary entry" else entry.title.ifBlank { "Diary entry" },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (locked) "Locked. Tap to unlock." else entry.body.take(140),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (idx < dayDiary.lastIndex) LumaDivider()
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val agendaDates = remember(selectedDate) {
                (0..13).map { selectedDate.plusDays(it.toLong()) }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(agendaDates, key = { it.toString() }) { date ->
                    val dateIso = date.toString()
                    val dayEvents = eventsByDate[dateIso].orEmpty()
                    val dayPlanned = unscheduledPlannedByDate[dateIso].orEmpty()
                    AgendaDayRow(
                        date = date,
                        isToday = date == today,
                        events = dayEvents,
                        plannedLectures = dayPlanned,
                        isPlanCompleted = state.bytewise::isPlanCompleted,
                        studyColor = studyColor,
                        customColors = state.settings.customCategoryColors,
                        onDateClick = {
                            selectedDate = date
                            displayedMonth = YearMonth.from(date)
                            viewMode = CalendarViewMode.DAY
                        },
                        onEventClick = onOpenEvent,
                        onPlannedClick = onOpenBytewisePlan
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectedDateAgendaCard(
    date: LocalDate,
    isToday: Boolean,
    events: List<CalendarEventEntity>,
    customColors: Map<String, String>,
    onAddClick: () -> Unit,
    onEventClick: (CalendarEventEntity) -> Unit,
    wakeUpMs: Long? = null
) {
    val ext = LocalLumaColors.current
    val label = date.format(DateTimeFormatter.ofPattern("EEE, d MMMM", Locale.getDefault()))

    LumaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isToday) "Today • $label" else label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                wakeUpMs?.let {
                    Text(
                        text = "Woke up at ${formatEpochTime(it)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAddClick),
                shape = RoundedCornerShape(10.dp),
                color = ext.heroSageBg
            ) {
                Text(
                    text = "+ Add",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (events.isEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onAddClick),
                shape = RoundedCornerShape(14.dp),
                color = ext.cardSoftBg,
                border = BorderStroke(1.dp, ext.cardBorder)
            ) {
                Text(
                    text = "Nothing scheduled — tap to add an event",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                events.forEach { evt ->
                    FullAgendaPill(
                        event = evt,
                        customColors = customColors,
                        onClick = { onEventClick(evt) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AgendaDayRow(
    date: LocalDate,
    isToday: Boolean,
    events: List<CalendarEventEntity>,
    plannedLectures: List<BytewisePlannedLectureEntity>,
    isPlanCompleted: (BytewisePlannedLectureEntity) -> Boolean,
    studyColor: Color,
    customColors: Map<String, String>,
    onDateClick: () -> Unit,
    onEventClick: (CalendarEventEntity) -> Unit,
    onPlannedClick: (BytewisePlannedLectureEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    val dayShort = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

    LumaCard(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        containerColor = ext.cardBg
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(44.dp)
                    .clickable(onClick = onDateClick)
            ) {
                Text(
                    text = dayShort,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (isToday) MaterialTheme.colorScheme.primary
                            else ext.cardSoftBg
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (events.isEmpty() && plannedLectures.isEmpty()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onDateClick),
                        shape = RoundedCornerShape(12.dp),
                        color = ext.cardSoftBg
                    ) {
                        Text(
                            text = "Nothing scheduled",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                        )
                    }
                } else {
                    events.forEach { evt ->
                        FullAgendaPill(
                            event = evt,
                            customColors = customColors,
                            onClick = { onEventClick(evt) }
                        )
                    }
                    plannedLectures.forEach { plan ->
                        PlannedBytewiseAgendaPill(
                            plan = plan,
                            completed = isPlanCompleted(plan),
                            studyColor = studyColor,
                            onClick = { onPlannedClick(plan) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlannedBytewiseDayCard(
    plannedLectures: List<BytewisePlannedLectureEntity>,
    isPlanCompleted: (BytewisePlannedLectureEntity) -> Boolean,
    studyColor: Color,
    onPlanClick: (BytewisePlannedLectureEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    val doneCount = plannedLectures.count { isPlanCompleted(it) }
    val dayFocus = plannedLectures.firstOrNull { it.dayFocus.isNotBlank() }?.dayFocus.orEmpty()

    LumaCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Code,
                    contentDescription = null,
                    tint = studyColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "Planned Bytewise Lectures",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            LumaPillBadge(
                label = "$doneCount/${plannedLectures.size} done",
                color = if (doneCount == plannedLectures.size) ext.success else studyColor
            )
        }
        if (dayFocus.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = dayFocus,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            plannedLectures.forEach { plan ->
                PlannedBytewiseAgendaPill(
                    plan = plan,
                    completed = isPlanCompleted(plan),
                    studyColor = studyColor,
                    onClick = { onPlanClick(plan) }
                )
            }
        }
    }
}

@Composable
private fun PlannedBytewiseAgendaPill(
    plan: BytewisePlannedLectureEntity,
    completed: Boolean,
    studyColor: Color,
    onClick: () -> Unit
) {
    val ext = LocalLumaColors.current
    val accent = if (completed) ext.success else studyColor
    val titleText = if (plan.day > 0) "Day ${plan.day}: ${plan.title}" else plan.title
    val meta = buildString {
        append("${EventCategory.READING.label} • Bytewise")
        if (plan.moduleName.isNotBlank()) append(" • ${plan.moduleName}")
        if (plan.estimatedTime.isNotBlank()) append(" • ${plan.estimatedTime}")
        if (completed) append(" • Completed")
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .testTag("agenda_bytewise_plan_${plan.planItemId}"),
        shape = RoundedCornerShape(13.dp),
        color = accent.copy(alpha = if (ext.isDark) 0.16f else 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = if (ext.isDark) 0.34f else 0.22f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None
                )
            }
        }
    }
}

@Composable
private fun FullAgendaPill(
    event: CalendarEventEntity,
    customColors: Map<String, String>,
    onClick: () -> Unit
) {
    val ext = LocalLumaColors.current
    val accent = event.colorHexOverride?.ifBlank { null }?.let { parseHexColor(it) }
        ?: categoryColor(event.category, customColors)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .testTag("agenda_event_${event.id}"),
        shape = RoundedCornerShape(13.dp),
        color = accent.copy(alpha = if (ext.isDark) 0.16f else 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = if (ext.isDark) 0.34f else 0.22f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (event.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (event.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                )
                val meta = buildString {
                    append(formatTimeRange(event.startTimeMinutes, event.endTimeMinutes))
                    if (event.location.isNotBlank()) append(" • ${event.location}")
                    if (event.isCompleted) append(" • Completed")
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = if (event.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                )
            }
        }
    }
}

private fun moodDotColor(mood: MascotExpression): Color = when (mood) {
    MascotExpression.CELEBRATE -> Color(0xFF2F6E4E)
    MascotExpression.HAPPY -> Color(0xFF5A9A78)
    MascotExpression.NEUTRAL -> Color(0xFF8C968F)
    MascotExpression.SLEEPY -> Color(0xFF5D8BB0)
    MascotExpression.SAD -> Color(0xFFC98B5E)
    MascotExpression.PANIC -> Color(0xFFD19345)
    MascotExpression.CRYING -> Color(0xFFB8544E)
    MascotExpression.ANGRY -> Color(0xFFA8403A)
}

@Composable
private fun DayHistoryCard(
    dateIso: String,
    todayIso: String,
    events: List<CalendarEventEntity>,
    bytewiseSessions: List<BytewiseCompletionEntity>,
    plannedBytewise: List<BytewisePlannedLectureEntity>,
    isPlanCompleted: (BytewisePlannedLectureEntity) -> Boolean,
    freestyle: List<FreestyleLogEntity>,
    diary: List<DiaryEntryEntity>
) {
    val ext = LocalLumaColors.current
    val reducedMotion = rememberReducedMotion()
    var expanded by remember(dateIso) { mutableStateOf(true) }
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else LumaMotion.FAST_MS),
        label = "history_chevron"
    )

    val dayEvents = events.filter { it.dateIso == dateIso && LumaScoringInput.countsForProgress(it.category) }
    val completedEvents = dayEvents.filter { it.isCompleted }
    val pendingEvents = dayEvents.filter { !it.isCompleted }
    val sessions = bytewiseSessions
        .filter { it.isActive && it.localDate == dateIso }
        .distinctBy { it.sessionId }
        .sortedBy { it.day }
    val dayFreestyle = freestyle.filter { it.dateIso == dateIso }
    val dayDiary = diary.filter { it.dateIso == dateIso }.sortedBy { it.timeMinutes }
    val isPast = dateIso < todayIso

    LumaCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "Day History",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse history" else "Expand history",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(chevronAngle)
            )
        }

        LumaExpandable(visible = expanded) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                if (sessions.isEmpty() && plannedBytewise.isEmpty() && dayEvents.isEmpty() && dayFreestyle.isEmpty() && dayDiary.isEmpty()) {
                    Text(
                        "Nothing recorded on this date.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    if (sessions.isNotEmpty()) {
                        HistorySectionLabel(
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            tint = ext.dustyBlue,
                            text = "Bytewise sessions completed (${sessions.size})"
                        )
                        sessions.forEach { s ->
                            val time = if (s.localTime.isNotBlank()) " • ${s.localTime}" else ""
                            HistoryRow(
                                title = "Session ${s.day}: ${s.title}",
                                detail = "${s.moduleName} • ${s.topicName}$time",
                                struck = true
                            )
                        }
                    }

                    if (plannedBytewise.isNotEmpty()) {
                        val donePlanned = plannedBytewise.count { isPlanCompleted(it) }
                        HistorySectionLabel(
                            icon = Icons.Rounded.Code,
                            tint = ext.dustyBlue,
                            text = "Planned Bytewise ($donePlanned/${plannedBytewise.size} done)"
                        )
                        plannedBytewise.forEach { p ->
                            val done = isPlanCompleted(p)
                            val status = when {
                                done -> "Completed"
                                isPast -> "Missed"
                                else -> "Planned"
                            }
                            val detail = buildString {
                                append(status)
                                if (p.moduleName.isNotBlank()) append(" • ${p.moduleName}")
                                if (p.estimatedTime.isNotBlank()) append(" • ${p.estimatedTime}")
                            }
                            HistoryRow(
                                title = if (p.day > 0) "Day ${p.day}: ${p.title}" else p.title,
                                detail = detail,
                                struck = done
                            )
                        }
                    }

                    if (completedEvents.isNotEmpty()) {
                        HistorySectionLabel(
                            icon = Icons.Rounded.CheckCircleOutline,
                            tint = ext.success,
                            text = "Completed tasks (${completedEvents.size})"
                        )
                        completedEvents.forEach { e ->
                            HistoryRow(
                                title = e.title,
                                detail = historyCategoryLabel(e.category) + timeSuffix(e.startTimeMinutes, e.endTimeMinutes),
                                struck = true
                            )
                        }
                    }

                    if (pendingEvents.isNotEmpty()) {
                        HistorySectionLabel(
                            icon = Icons.Rounded.RadioButtonUnchecked,
                            tint = ext.mutedOrange,
                            text = "Not completed (${pendingEvents.size})"
                        )
                        pendingEvents.forEach { e ->
                            HistoryRow(
                                title = e.title,
                                detail = (if (isPast) "Missed" else "Pending") + " • " +
                                    historyCategoryLabel(e.category) + timeSuffix(e.startTimeMinutes, e.endTimeMinutes)
                            )
                        }
                    }

                    if (dayFreestyle.isNotEmpty()) {
                        HistorySectionLabel(
                            icon = Icons.Rounded.Timer,
                            tint = MaterialTheme.colorScheme.primary,
                            text = "Freestyle (${dayFreestyle.size})"
                        )
                        dayFreestyle.forEach { f ->
                            val typeLabel = FreestyleActivityType.entries
                                .firstOrNull { it.name == f.activityType }?.label ?: f.activityType
                            HistoryRow(
                                title = f.title.ifBlank { typeLabel },
                                detail = "$typeLabel • ${f.durationMinutes} min"
                            )
                        }
                    }

                    if (dayDiary.isNotEmpty()) {
                        HistorySectionLabel(
                            icon = Icons.Rounded.EditNote,
                            tint = ext.subtleLavender,
                            text = "Diary (${dayDiary.size})"
                        )
                        dayDiary.forEach { d ->
                            HistoryRow(
                                title = if (AppLockManager.isEntryLocked(d)) "Diary entry (locked)" else d.title.ifBlank { "Diary entry" },
                                detail = if (AppLockManager.isEntryLocked(d)) "Locked" else "Mood: ${d.mood.lowercase().replaceFirstChar { it.uppercase() }}"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySectionLabel(icon: ImageVector, tint: Color, text: String) {
    Spacer(Modifier.height(8.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun HistoryRow(title: String, detail: String, struck: Boolean = false) {
    val decoration = if (struck) TextDecoration.LineThrough else TextDecoration.None
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 21.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (struck) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            textDecoration = decoration
        )
        Text(
            detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textDecoration = decoration
        )
    }
}

private fun historyCategoryLabel(category: String): String =
    EventCategory.fromNameOrDefault(category).label

private fun timeSuffix(start: Int?, end: Int?): String =
    if (start == null) "" else " • ${formatTimeRange(start, end)}"
