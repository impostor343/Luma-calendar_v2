package io.github.impostor343.luma.ui.screens.calendar

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.DiaryEntryEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.sync.BytewiseSyncManager
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.categoryColor
import io.github.impostor343.luma.ui.theme.parseHexColor
import io.github.impostor343.luma.ui.theme.readableOnColor
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val HOUR_HEIGHT = 92.dp
private val GUTTER_WIDTH = 58.dp
private const val SNAP_MIN = 15
private const val MIN_BLOCK_MIN = 15
private const val DEFAULT_NEW_EVENT_MIN = 60

private data class TimeBlock(
    val key: String,
    val eventId: String?, // non-null for draggable/resizable CalendarEventEntity
    val title: String,
    val subtitle: String,
    val startMin: Int,
    val endMin: Int,
    val color: Color,
    val struck: Boolean,
    val isBytewise: Boolean = false,
    val onClick: (() -> Unit)?
)

private data class PositionedBlock(
    val block: TimeBlock,
    val colIndex: Int,
    val colCount: Int
)

private data class AnytimeLine(
    val key: String,
    val title: String,
    val color: Color,
    val struck: Boolean,
    val onClick: (() -> Unit)?
)

private data class ResizingEventState(
    val event: CalendarEventEntity,
    val startMin: Int,
    val endMin: Int
)

private data class QuickTypeOption(
    val label: String,
    val category: EventCategory
)

private val QUICK_TYPES = listOf(
    QuickTypeOption("Task", EventCategory.PERSONAL_TASK),
    QuickTypeOption("Event", EventCategory.CUSTOM),
    QuickTypeOption("Assignment", EventCategory.ASSIGNMENT),
    QuickTypeOption("Exam", EventCategory.COLLEGE_EXAM),
    QuickTypeOption("Reminder", EventCategory.REMINDER_PERSONAL)
)

/**
 * Google Calendar–style hourly Day view rendered in Luma's visual system:
 * - Sticky top day badge (Mon / 30) aligned with the left time gutter + full-width colored All-Day bars beside it
 * - Optional collapsible 7-day week strip when tapping the day badge, plus horizontal swipe / arrows to switch days
 * - Spacious scrollable 24-hour grid with crisp hour lines, solid colored event bars (side-by-side on overlap),
 *   and live current-time dot + horizontal rule
 * - Tap any empty hour slot -> Google Calendar outlined box with diagonal top-left & bottom-right circular handles
 *   + live inline bottom quick-create sheet ("Add title", live "Today • 5:00 – 6:00 pm", category pills, Save & More)
 * - Long-press any timed Calendar event -> same diagonal circular handles + inline Save sheet to drag/resize live
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DayHourlyPanel(
    state: LumaUiState,
    date: LocalDate,
    onSelectDate: (LocalDate) -> Unit = {},
    onOpenEvent: (CalendarEventEntity) -> Unit,
    onRescheduleEvent: (String, Int, Int) -> Unit = { _, _, _ -> },
    onQuickCreateEvent: (title: String, category: EventCategory, dateIso: String, startMin: Int, endMin: Int) -> Unit = { _, _, _, _, _ -> },
    onOpenDiaryEntry: (DiaryEntryEntity) -> Unit,
    onAddRange: (Int, Int) -> Unit,
    onOpenPlannedLecture: (BytewisePlannedLectureEntity) -> Unit = {},
    onOpenLecture: ((String, String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val density = LocalDensity.current
    val prefs = remember { context.getSharedPreferences("day_view", Context.MODE_PRIVATE) }

    val defaultStartHour = state.settings.dayTimelineStartHour.coerceIn(0, 22)
    var startHour by remember { mutableIntStateOf(prefs.getInt("start_hour", 0).coerceIn(0, 23)) }
    var endHour by remember { mutableIntStateOf(prefs.getInt("end_hour", 24).coerceIn(1, 24)) }
    if (endHour <= startHour) {
        startHour = 0
        endHour = 24
    }

    var showHoursDialog by remember { mutableStateOf(false) }
    var showWeekStrip by remember { mutableStateOf(false) }
    var expandAllDay by remember { mutableStateOf(false) }

    var draftRange by remember(date) { mutableStateOf<Pair<Int, Int>?>(null) }
    var draftTitle by remember(date) { mutableStateOf("") }
    var draftCategory by remember(date) { mutableStateOf(EventCategory.PERSONAL_TASK) }
    var resizingEvent by remember(date) { mutableStateOf<ResizingEventState?>(null) }
    var isDraggingHandle by remember { mutableStateOf(false) }

    val iso = date.toString()
    val today = remember(state.todayIso) { LocalDate.parse(state.todayIso) }
    val zone = remember { LumaTime.zone() }
    val use24h = state.settings.use24HourTime
    val customColors = state.settings.customCategoryColors
    val freestyleColor = ext.dustyBlue
    val diaryColor = ext.subtleLavender
    val lectureFallbackColor = ext.dustyBlue
    val studyColor = categoryColor(EventCategory.BYTEWISE.name, customColors)

    // Live current time updating every 30s
    var nowMinutes by remember {
        val t = LocalTime.now(zone)
        mutableIntStateOf(t.hour * 60 + t.minute)
    }
    LaunchedEffect(iso, state.todayIso) {
        if (iso == state.todayIso) {
            while (true) {
                val t = LocalTime.now(zone)
                nowMinutes = t.hour * 60 + t.minute
                delay(30_000L)
            }
        }
    }

    val (anytime, positionedBlocks) = remember(
        iso,
        date,
        state.events,
        state.activeLectures,
        state.activeSubjects,
        state.bytewise.plannedLectures,
        state.bytewise.activeCompletedDays,
        state.bytewise.activeCompletedSessionIds,
        state.freestyleLogs,
        state.diaryEntries,
        state.reviews,
        customColors,
        use24h
    ) {
        val anyList = mutableListOf<AnytimeLine>()
        val blockList = mutableListOf<TimeBlock>()
        // Exclude private diary marker calendar events (`diary_cal_*`) because state.diaryEntries
        // renders each diary entry once below with exact time and click navigation.
        val dayEvents = io.github.impostor343.luma.domain.DayViewHelpers.filterCalendarEventsWithoutDiaryMarkers(state.events, iso)
        val dayEventIds = dayEvents.map { it.id }.toSet()

        dayEvents.forEach { e ->
            val col = colorOf(e, customColors)
            val s = e.startTimeMinutes
            if (s == null) {
                anyList.add(AnytimeLine("e_${e.id}", e.title, col, e.isCompleted) { onOpenEvent(e) })
            } else {
                val end = max(e.endTimeMinutes ?: (s + 30), s + MIN_BLOCK_MIN)
                val cat = EventCategory.fromNameOrDefault(e.category)
                val isBw = cat == EventCategory.BYTEWISE || e.id.startsWith("bw_plan_")
                val sub = buildString {
                    append(fmtRange(s, end, use24h))
                    if (e.location.isNotBlank()) append(" • ${e.location}")
                }
                blockList.add(
                    TimeBlock(
                        key = "e_${e.id}",
                        eventId = e.id,
                        title = e.title,
                        subtitle = sub,
                        startMin = s,
                        endMin = end,
                        color = col,
                        struck = e.isCompleted,
                        isBytewise = isBw,
                        onClick = { onOpenEvent(e) }
                    )
                )
            }
        }

        // Unscheduled Bytewise plans (deduplicated against materialized timed events)
        state.bytewise.plannedForDate(iso)
            .filter { BytewiseSyncManager.eventIdForPlan(it.planItemId) !in dayEventIds }
            .forEach { plan ->
                val done = state.bytewise.isPlanCompleted(plan)
                val label = buildString {
                    append(if (plan.day > 0) "Bytewise D${plan.day}: ${plan.title}" else "Bytewise: ${plan.title}")
                    if (plan.estimatedTime.isNotBlank()) append(" (${plan.estimatedTime})")
                }
                anyList.add(AnytimeLine("bw_${plan.planItemId}", label, studyColor, done) { onOpenPlannedLecture(plan) })
            }

        // College timetable lectures
        val subjectsById = state.activeSubjects.associateBy { it.id }
        state.activeLectures
            .filter { it.dayOfWeek == date.dayOfWeek.value }
            .forEach { lec ->
                val subject = subjectsById[lec.subjectId]
                val col = subject?.colorHex?.ifBlank { null }?.let { parseHexColor(it) } ?: lectureFallbackColor
                val loc = listOf(lec.room, lec.building).filter { it.isNotBlank() }.joinToString(" • ")
                val sub = buildString {
                    append(fmtRange(lec.startTimeMinutes, lec.endTimeMinutes, use24h))
                    if (loc.isNotBlank()) append(" • $loc")
                }
                blockList.add(
                    TimeBlock(
                        key = "lec_${lec.id}",
                        eventId = null,
                        title = "L${lec.lectureNumber} • ${subject?.name ?: "Lecture"}",
                        subtitle = sub,
                        startMin = lec.startTimeMinutes,
                        endMin = max(lec.endTimeMinutes, lec.startTimeMinutes + 30),
                        color = col,
                        struck = false,
                        onClick = onOpenLecture?.let { cb -> { cb(lec.id, iso) } }
                    )
                )
            }

        // Freestyle logs
        state.freestyleLogs.filter { it.dateIso == iso }.forEach { f ->
            val lt = Instant.ofEpochMilli(f.startedAt).atZone(zone).toLocalTime()
            val s = lt.hour * 60 + lt.minute
            val end = min(24 * 60, s + max(f.durationMinutes, 20))
            blockList.add(
                TimeBlock(
                    key = "f_${f.id}",
                    eventId = null,
                    title = "Freestyle: ${f.title}",
                    subtitle = "${fmtRange(s, end, use24h)} • ${f.durationMinutes}m",
                    startMin = s,
                    endMin = end,
                    color = freestyleColor,
                    struck = false,
                    onClick = null
                )
            )
        }

        // Diary entries
        if (state.settings.diaryCalendarMarkers) {
            state.diaryEntries.filter { it.dateIso == iso }.forEach { d ->
                val s = d.timeMinutes
                val end = min(24 * 60, s + 30)
                blockList.add(
                    TimeBlock(
                        key = "d_${d.id}",
                        eventId = null,
                        title = "Diary entry",
                        subtitle = fmtMin(s, use24h),
                        startMin = s,
                        endMin = end,
                        color = diaryColor,
                        struck = false,
                        onClick = { onOpenDiaryEntry(d) }
                    )
                )
            }
        }

        state.reviews.filter { it.dateIso == iso }.forEach { r ->
            anyList.add(AnytimeLine("r_${r.id}", "Review: ${r.title}", ext.starGold, false, null))
        }

        Pair(anyList.toList(), layoutOverlappingBlocks(blockList))
    }

    val rangeStart = startHour * 60
    val rangeEnd = endHour * 60
    val totalHours = (endHour - startHour).coerceAtLeast(1)
    val gridHeight = HOUR_HEIGHT * totalHours.toFloat()
    val pxPerMinute = with(density) { HOUR_HEIGHT.toPx() / 60f }
    fun yOf(min: Int): Dp = HOUR_HEIGHT * ((min - rangeStart) / 60f)

    val scroll = rememberScrollState()
    // Auto-scroll smoothly to current hour on Today (or first event / preferred start hour)
    LaunchedEffect(date, startHour, endHour) {
        val targetMin = when {
            iso == state.todayIso -> (nowMinutes - 90).coerceIn(rangeStart, (rangeEnd - 180).coerceAtLeast(rangeStart))
            positionedBlocks.isNotEmpty() -> (positionedBlocks.minOf { it.block.startMin } - 45).coerceIn(rangeStart, rangeEnd)
            else -> (defaultStartHour * 60).coerceIn(rangeStart, rangeEnd)
        }
        val targetPx = ((targetMin - rangeStart).coerceAtLeast(0) * pxPerMinute).roundToInt()
        scroll.scrollTo(targetPx)
    }

    // When a draft or resize opens, ensure the block is comfortably visible above the inline bottom sheet
    val activeDraft = draftRange
    val activeResize = resizingEvent
    val sheetOpen = activeDraft != null || activeResize != null

    val weekStart = remember(date, state.settings.weekStartsMonday) {
        val targetFirst = if (state.settings.weekStartsMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
        var cur = date
        while (cur.dayOfWeek != targetFirst) cur = cur.minusDays(1)
        cur
    }
    val weekDays = remember(weekStart) { (0..6).map { weekStart.plusDays(it.toLong()) } }
    val datesWithActivity = remember(state.events, state.bytewise.plannedLectures) {
        (state.events.map { it.dateIso } + state.bytewise.plannedLectures.map { it.scheduledDate }).toSet()
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = (if (sheetOpen) 80.dp else 88.dp) + navBottom)
    ) {
        // =========================================================================
        // Sticky Google Calendar–style Day Badge (Mon / 30) + Full-Width All-Day Bars
        // =========================================================================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(date) {
                    var totalDx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalDx = 0f },
                        onHorizontalDrag = { _, dragAmount -> totalDx += dragAmount },
                        onDragEnd = {
                            if (totalDx > 90f) onSelectDate(date.minusDays(1))
                            else if (totalDx < -90f) onSelectDate(date.plusDays(1))
                        }
                    )
                }
                .padding(bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                // Left column aligned with the hourly gutter: "Mon" + solid circle "30"
                Column(
                    modifier = Modifier
                        .width(GUTTER_WIDTH)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showWeekStrip = !showWeekStrip }
                        .padding(vertical = 2.dp)
                        .testTag("day_header_badge"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val isToday = date == today
                    Text(
                        text = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (isToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = date.dayOfMonth.toString(),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Right column: Full-width All-Day Bars (just like Google Calendar's "Improvement/Submission") + day nav
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Compact day navigator + hour range bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = { onSelectDate(date.minusDays(1)) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ChevronLeft,
                                    contentDescription = "Previous day",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = date.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showWeekStrip = !showWeekStrip }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                            IconButton(
                                onClick = { onSelectDate(date.plusDays(1)) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = "Next day",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { showHoursDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.75.dp, ext.cardBorder)
                            ) {
                                Text(
                                    text = "${fmtHourCompact(startHour, use24h)}–${if (endHour == 24) "24h" else fmtHourCompact(endHour, use24h)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                )
                            }
                            IconButton(
                                onClick = { showWeekStrip = !showWeekStrip },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = if (showWeekStrip) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = "Toggle week strip",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Full-width All-Day Bars stacked right next to Mon / 30 (exactly like the reference!)
                    if (anytime.isNotEmpty()) {
                        val visibleAllDay = if (expandAllDay) anytime else anytime.take(2)
                        visibleAllDay.forEach { a ->
                            val barBg = a.color.copy(alpha = if (ext.isDark) 0.82f else 0.88f)
                            val barFg = readableOnColor(barBg)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = barBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(if (a.onClick != null) Modifier.clickable { a.onClick.invoke() } else Modifier)
                            ) {
                                Text(
                                    text = a.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    textDecoration = if (a.struck) TextDecoration.LineThrough else TextDecoration.None,
                                    color = barFg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (anytime.size > 2) {
                            Text(
                                text = if (expandAllDay) "Show less" else "+${anytime.size - 2} more all-day",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable { expandAllDay = !expandAllDay }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Collapsible 7-day week selector strip
            AnimatedVisibility(
                visible = showWeekStrip,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.8.dp, ext.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        weekDays.forEach { d ->
                            val dIso = d.toString()
                            val isSelected = d == date
                            val isTodayCell = d == today
                            val hasItems = dIso in datesWithActivity
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectDate(d) }
                                    .padding(vertical = 4.dp)
                                    .testTag("day_strip_$dIso"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected || isTodayCell) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected || isTodayCell) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                isTodayCell -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                else -> Color.Transparent
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = d.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        fontWeight = if (isSelected || isTodayCell) FontWeight.Bold else FontWeight.SemiBold,
                                        color = when {
                                            isSelected -> MaterialTheme.colorScheme.onPrimary
                                            isTodayCell -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(if (hasItems) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else Color.Transparent)
                                )
                            }
                        }
                    }
                }
            }
        }

        // =========================================================================
        // Scrollable Hourly Canvas (Spacious Google Calendar Grid with Bars & Handles)
        // =========================================================================
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(state = scroll, enabled = !isDraggingHandle)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(gridHeight + 20.dp)
                    .padding(top = 8.dp)
            ) {
                // Left Hour Gutter ("4 pm", "5 pm", "6 pm", "7 pm")
                Box(
                    modifier = Modifier
                        .width(GUTTER_WIDTH)
                        .height(gridHeight)
                ) {
                    (0..totalHours).forEach { i ->
                        val hr = startHour + i
                        if (hr < 24) {
                            Text(
                                text = fmtHourLabel(hr, use24h),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(y = (HOUR_HEIGHT * i.toFloat() - 8.dp).coerceAtLeast(0.dp))
                                    .padding(end = 10.dp)
                            )
                        }
                    }
                }

                // Right Rounded Surface Grid Canvas
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, ext.cardBorder.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(gridHeight)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(date, rangeStart, rangeEnd, pxPerMinute) {
                                detectTapGestures { offset ->
                                    if (resizingEvent != null) {
                                        resizingEvent = null
                                        return@detectTapGestures
                                    }
                                    val rawMin = rangeStart + (offset.y / pxPerMinute).roundToInt()
                                    val snappedStart = ((rawMin / 60) * 60).coerceIn(
                                        rangeStart,
                                        (rangeEnd - MIN_BLOCK_MIN).coerceAtLeast(rangeStart)
                                    )
                                    val snappedEnd = min(rangeEnd, snappedStart + DEFAULT_NEW_EVENT_MIN)
                                    draftRange = snappedStart to max(snappedStart + MIN_BLOCK_MIN, snappedEnd)
                                }
                            }
                    ) {
                        val canvasWidth = maxWidth

                        // Clean Horizontal Hour Dividers (matching the reference's spacious clean white hour cells)
                        (1 until totalHours).forEach { i ->
                            Box(
                                modifier = Modifier
                                    .offset(y = HOUR_HEIGHT * i.toFloat())
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(ext.divider.copy(alpha = 0.85f))
                            )
                        }

                        // Positioned Event Bars (side-by-side columns when overlapping)
                        positionedBlocks.forEach { pb ->
                            val b = pb.block
                            if (activeResize != null && b.eventId == activeResize.event.id) return@forEach

                            val bs = max(b.startMin, rangeStart)
                            val be = min(b.endMin, rangeEnd)
                            if (be > bs) {
                                val topDp = yOf(bs)
                                val heightDp = maxOf(28.dp, HOUR_HEIGHT * ((be - bs) / 60f))
                                val colWidth = (canvasWidth - 8.dp) / pb.colCount.toFloat()
                                val leftDp = 4.dp + colWidth * pb.colIndex.toFloat()
                                val matchingEvent = b.eventId?.let { id -> state.events.firstOrNull { it.id == id } }
                                val barBg = b.color.copy(alpha = if (b.struck) 0.45f else if (ext.isDark) 0.82f else 0.88f)
                                val barFg = readableOnColor(barBg)

                                Surface(
                                    modifier = Modifier
                                        .offset(x = leftDp, y = topDp + 1.dp)
                                        .width((colWidth - 4.dp).coerceAtLeast(36.dp))
                                        .height((heightDp - 3.dp).coerceAtLeast(24.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .combinedClickable(
                                            onClick = { b.onClick?.invoke() },
                                            onLongClick = {
                                                if (matchingEvent != null && matchingEvent.startTimeMinutes != null) {
                                                    draftRange = null
                                                    resizingEvent = ResizingEventState(
                                                        event = matchingEvent,
                                                        startMin = b.startMin,
                                                        endMin = b.endMin
                                                    )
                                                }
                                            }
                                        ),
                                    shape = RoundedCornerShape(10.dp),
                                    color = barBg,
                                    tonalElevation = 0.dp,
                                    shadowElevation = 0.dp
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = b.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = barFg,
                                            maxLines = if (heightDp >= 56.dp) 2 else 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textDecoration = if (b.struck) TextDecoration.LineThrough else TextDecoration.None
                                        )
                                        if (heightDp >= 44.dp) {
                                            Text(
                                                text = b.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = barFg.copy(alpha = 0.86f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Google Calendar Outlined Draft Box with Diagonal Opposite Circular Handles
                        if (activeDraft != null) {
                            val (ds, de) = activeDraft
                            val accent = categoryColor(draftCategory.name, customColors)
                            GoogleCalendarResizableBox(
                                key = "draft_$date",
                                title = draftTitle.ifBlank { "" },
                                startMin = ds,
                                endMin = de,
                                rangeStart = rangeStart,
                                rangeEnd = rangeEnd,
                                pxPerMinute = pxPerMinute,
                                accentColor = accent,
                                surfaceBg = MaterialTheme.colorScheme.surface,
                                yOf = ::yOf,
                                onDragStateChange = { isDraggingHandle = it },
                                onChangeRange = { ns, ne -> draftRange = ns to ne }
                            )
                        }

                        // Google Calendar Outlined Existing Event Resize/Move Box with Diagonal Handles
                        if (activeResize != null) {
                            val accent = colorOf(activeResize.event, customColors)
                            GoogleCalendarResizableBox(
                                key = "resize_${activeResize.event.id}",
                                title = activeResize.event.title,
                                startMin = activeResize.startMin,
                                endMin = activeResize.endMin,
                                rangeStart = rangeStart,
                                rangeEnd = rangeEnd,
                                pxPerMinute = pxPerMinute,
                                accentColor = accent,
                                surfaceBg = MaterialTheme.colorScheme.surface,
                                yOf = ::yOf,
                                onDragStateChange = { isDraggingHandle = it },
                                onChangeRange = { ns, ne ->
                                    resizingEvent = activeResize.copy(startMin = ns, endMin = ne)
                                }
                            )
                        }

                        // Live Current-Time Indicator (solid dot on left edge + crisp line across, matching reference!)
                        if (iso == state.todayIso && nowMinutes in rangeStart..rangeEnd) {
                            val nowY = yOf(nowMinutes)
                            val lineColor = MaterialTheme.colorScheme.onSurface
                            Box(
                                modifier = Modifier
                                    .offset(x = (-1).dp, y = nowY - 5.dp)
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(lineColor)
                                    .zIndex(25f)
                            )
                            Box(
                                modifier = Modifier
                                    .offset(y = nowY - 0.75.dp)
                                    .fillMaxWidth()
                                    .height(1.5.dp)
                                    .background(lineColor)
                                    .zIndex(24f)
                            )
                        }
                    }
                }
            }
        }

        // =========================================================================
        // Inline Google Calendar Quick-Create / Quick-Resize Sheet (Visible LIVE While Dragging!)
        // =========================================================================
        AnimatedVisibility(
            visible = activeDraft != null,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()
        ) {
            val range = activeDraft ?: return@AnimatedVisibility
            val (ds, de) = range
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.9.dp, ext.cardBorder),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .testTag("day_inline_create_sheet")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Centered pill drag indicator
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
                    )

                    // Top Bar: X (close) on left, "More" + solid "Save" pill on right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = {
                                draftRange = null
                                draftTitle = ""
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Cancel",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    onAddRange(ds, de)
                                    draftRange = null
                                    draftTitle = ""
                                }
                            ) {
                                Text("More options", style = MaterialTheme.typography.labelLarge)
                            }
                            Button(
                                onClick = {
                                    val cleanTitle = draftTitle.trim().ifBlank { draftCategory.label }
                                    onQuickCreateEvent(cleanTitle, draftCategory, iso, ds, de)
                                    draftRange = null
                                    draftTitle = ""
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("day_draft_add_button")
                            ) {
                                Text("Save", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Large clean borderless "Add title" input (matching Google Calendar screenshot)
                    BasicTextField(
                        value = draftTitle,
                        onValueChange = { draftTitle = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .testTag("day_inline_title_input"),
                        decorationBox = { inner ->
                            Box {
                                if (draftTitle.isEmpty()) {
                                    Text(
                                        text = "Add title",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    )
                                }
                                inner()
                            }
                        }
                    )

                    // Live updating date & time subtitle: "Today • 5:00 – 6:00 pm"
                    val dayText = when (date) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        today.minusDays(1) -> "Yesterday"
                        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))
                    }
                    Text(
                        text = "$dayText  •  ${fmtRangePretty(ds, de, use24h)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    // Quick category pills (Event / Task / Assignment / Exam / Reminder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QUICK_TYPES.forEach { opt ->
                            val selected = draftCategory == opt.category
                            val catCol = categoryColor(opt.category.name, customColors)
                            Surface(
                                onClick = { draftCategory = opt.category },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) catCol.copy(alpha = if (ext.isDark) 0.30f else 0.18f) else Color.Transparent,
                                border = BorderStroke(
                                    width = if (selected) 1.2.dp else 0.9.dp,
                                    color = if (selected) catCol else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                                )
                            ) {
                                Text(
                                    text = opt.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Inline Existing Event Move / Resize Sheet (when user long-presses an existing timed event)
        AnimatedVisibility(
            visible = activeResize != null,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()
        ) {
            val res = activeResize ?: return@AnimatedVisibility
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.9.dp, ext.cardBorder),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { resizingEvent = null },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    val target = res.event
                                    resizingEvent = null
                                    onOpenEvent(target)
                                }
                            ) { Text("Details") }
                            Button(
                                onClick = {
                                    onRescheduleEvent(res.event.id, res.startMin, res.endMin)
                                    resizingEvent = null
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("day_resize_save_button")
                            ) {
                                Text("Save", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Text(
                        text = res.event.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    val dayText = when (date) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        today.minusDays(1) -> "Yesterday"
                        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))
                    }
                    Text(
                        text = "$dayText  •  ${fmtRangePretty(res.startMin, res.endMin, use24h)}  (${fmtDuration(res.endMin - res.startMin)})",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }

    if (showHoursDialog) {
        HourRangeDialog(
            startHour = startHour,
            endHour = endHour,
            use24h = use24h,
            onDismiss = { showHoursDialog = false },
            onSave = { s, e ->
                prefs.edit().putInt("start_hour", s).putInt("end_hour", e).apply()
                startHour = s
                endHour = e
                draftRange = null
                resizingEvent = null
                showHoursDialog = false
            }
        )
    }
}

/**
 * Exact Google Calendar outlined selection/resize rectangle with:
 * - Crisp 2dp accent border + clean translucent fill
 * - Diagonal opposite circular drag handles: TOP-LEFT (adjust start) & BOTTOM-RIGHT (adjust end)
 * - Vertical drag on body to slide entire block up/down in 15-minute increments
 */
@Composable
private fun BoxScope.GoogleCalendarResizableBox(
    key: String,
    title: String,
    startMin: Int,
    endMin: Int,
    rangeStart: Int,
    rangeEnd: Int,
    pxPerMinute: Float,
    accentColor: Color,
    surfaceBg: Color,
    yOf: (Int) -> Dp,
    onDragStateChange: (Boolean) -> Unit,
    onChangeRange: (Int, Int) -> Unit
) {
    val curStart by rememberUpdatedState(startMin)
    val curEnd by rememberUpdatedState(endMin)
    val clampedStart = max(startMin, rangeStart)
    val clampedEnd = min(endMin, rangeEnd)
    val topDp = yOf(clampedStart)
    val heightDp = maxOf(34.dp, HOUR_HEIGHT * ((clampedEnd - clampedStart).coerceAtLeast(MIN_BLOCK_MIN) / 60f))

    // Extra vertical padding (20.dp top & bottom) allows generous circular drag touch targets centered right on the borders
    Box(
        modifier = Modifier
            .offset(y = topDp - 20.dp)
            .fillMaxWidth()
            .height(heightDp + 40.dp)
            .padding(horizontal = 3.dp)
            .zIndex(18f)
    ) {
        // Outlined draggable box body
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .pointerInput(key, pxPerMinute, rangeStart, rangeEnd) {
                    var dragAccumPx = 0f
                    var originStart = 0
                    var originEnd = 0
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragAccumPx = 0f
                            originStart = curStart
                            originEnd = curEnd
                            onDragStateChange(true)
                        },
                        onDragEnd = { onDragStateChange(false) },
                        onDragCancel = { onDragStateChange(false) },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragAccumPx += dragAmount
                            val deltaMin = ((dragAccumPx / pxPerMinute) / SNAP_MIN).roundToInt() * SNAP_MIN
                            val dur = (originEnd - originStart).coerceAtLeast(MIN_BLOCK_MIN)
                            val newStart = (originStart + deltaMin).coerceIn(rangeStart, (rangeEnd - dur).coerceAtLeast(rangeStart))
                            onChangeRange(newStart, (newStart + dur).coerceAtMost(rangeEnd))
                        }
                    )
                },
            shape = RoundedCornerShape(10.dp),
            color = accentColor.copy(alpha = 0.08f),
            border = BorderStroke(2.dp, accentColor),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            if (title.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.TopStart
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // TOP-LEFT Circular Drag Handle (adjusts start time) — matches Google Calendar diagonal placement
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 8.dp, y = 0.dp)
                .size(40.dp)
                .pointerInput("${key}_top", pxPerMinute, rangeStart) {
                    var dragAccumPx = 0f
                    var originStart = 0
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragAccumPx = 0f
                            originStart = curStart
                            onDragStateChange(true)
                        },
                        onDragEnd = { onDragStateChange(false) },
                        onDragCancel = { onDragStateChange(false) },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragAccumPx += dragAmount
                            val deltaMin = ((dragAccumPx / pxPerMinute) / SNAP_MIN).roundToInt() * SNAP_MIN
                            val maxStart = (curEnd - MIN_BLOCK_MIN).coerceAtLeast(rangeStart)
                            val newStart = (originStart + deltaMin).coerceIn(rangeStart, maxStart)
                            onChangeRange(newStart, curEnd)
                        }
                    )
                }
                .testTag("day_handle_top"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(surfaceBg),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
            }
        }

        // BOTTOM-RIGHT Circular Drag Handle (adjusts end time) — matches Google Calendar diagonal placement
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-8).dp, y = 0.dp)
                .size(40.dp)
                .pointerInput("${key}_bottom", pxPerMinute, rangeEnd) {
                    var dragAccumPx = 0f
                    var originEnd = 0
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragAccumPx = 0f
                            originEnd = curEnd
                            onDragStateChange(true)
                        },
                        onDragEnd = { onDragStateChange(false) },
                        onDragCancel = { onDragStateChange(false) },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragAccumPx += dragAmount
                            val deltaMin = ((dragAccumPx / pxPerMinute) / SNAP_MIN).roundToInt() * SNAP_MIN
                            val minEnd = (curStart + MIN_BLOCK_MIN).coerceAtMost(rangeEnd)
                            val newEnd = (originEnd + deltaMin).coerceIn(minEnd, rangeEnd)
                            onChangeRange(curStart, newEnd)
                        }
                    )
                }
                .testTag("day_handle_bottom"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(surfaceBg),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
            }
        }
    }
}

/**
 * Assigns non-overlapping side-by-side columns to overlapping TimeBlocks (same interval-graph algorithm as Google Calendar).
 */
private fun layoutOverlappingBlocks(blocks: List<TimeBlock>): List<PositionedBlock> {
    if (blocks.isEmpty()) return emptyList()
    val sorted = blocks.sortedWith(compareBy({ it.startMin }, { -(it.endMin - it.startMin) }))
    val result = mutableListOf<PositionedBlock>()

    var cluster = mutableListOf<TimeBlock>()
    var clusterEnd = -1

    fun flushCluster() {
        if (cluster.isEmpty()) return
        val colEnds = mutableListOf<Int>()
        val assigned = mutableListOf<Pair<TimeBlock, Int>>()
        for (b in cluster) {
            var placedCol = -1
            for (c in colEnds.indices) {
                if (colEnds[c] <= b.startMin) {
                    placedCol = c
                    colEnds[c] = b.endMin
                    break
                }
            }
            if (placedCol == -1) {
                placedCol = colEnds.size
                colEnds.add(b.endMin)
            }
            assigned.add(b to placedCol)
        }
        val totalCols = colEnds.size.coerceAtLeast(1)
        assigned.forEach { (b, col) ->
            result.add(PositionedBlock(block = b, colIndex = col, colCount = totalCols))
        }
        cluster = mutableListOf()
        clusterEnd = -1
    }

    for (b in sorted) {
        if (cluster.isNotEmpty() && b.startMin >= clusterEnd) {
            flushCluster()
        }
        cluster.add(b)
        clusterEnd = max(clusterEnd, b.endMin)
    }
    flushCluster()
    return result
}

@Composable
private fun HourRangeDialog(
    startHour: Int,
    endHour: Int,
    use24h: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int, Int) -> Unit
) {
    var from by remember { mutableIntStateOf(startHour) }
    var to by remember { mutableIntStateOf(endHour) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Day view hours", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Choose the hours shown on the Day grid (0–24h shows the entire day).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HourStepRow("Starts at", from, use24h, onStep = { d ->
                    from = (from + d).coerceIn(0, 23)
                    if (to <= from) to = (from + 1).coerceAtMost(24)
                })
                HourStepRow("Ends at", to, use24h, onStep = { d ->
                    to = (to + d).coerceIn(1, 24)
                    if (from >= to) from = (to - 1).coerceAtLeast(0)
                })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { from = 0; to = 24 }, shape = RoundedCornerShape(10.dp)) { Text("Full 24h") }
                    OutlinedButton(onClick = { from = 6; to = 23 }, shape = RoundedCornerShape(10.dp)) { Text("6am–11pm") }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(from, to) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun HourStepRow(label: String, hour: Int, use24h: Boolean, onStep: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onStep(-1) }) { Icon(Icons.Rounded.Remove, contentDescription = "Earlier") }
            Text(
                text = if (hour == 24) "12 am" else fmtHourLabel(hour, use24h),
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(64.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            IconButton(onClick = { onStep(1) }) { Icon(Icons.Rounded.Add, contentDescription = "Later") }
        }
    }
}

private fun colorOf(e: CalendarEventEntity, custom: Map<String, String>): Color =
    e.colorHexOverride?.ifBlank { null }?.let { parseHexColor(it) } ?: categoryColor(e.category, custom)

private fun fmtHourLabel(hour: Int, use24h: Boolean): String {
    val h = hour % 24
    if (use24h) return "%02d:00".format(Locale.US, h)
    val ampm = if (h < 12) "am" else "pm"
    val h12 = when {
        h == 0 -> 12
        h > 12 -> h - 12
        else -> h
    }
    return "$h12 $ampm"
}

private fun fmtHourCompact(hour: Int, use24h: Boolean): String {
    val h = hour % 24
    if (use24h) return "${h}h"
    val ampm = if (h < 12) "a" else "p"
    val h12 = when {
        h == 0 -> 12
        h > 12 -> h - 12
        else -> h
    }
    return "$h12$ampm"
}

private fun fmtMin(min: Int, use24h: Boolean): String {
    val clamped = min.coerceIn(0, 24 * 60)
    val h = (clamped / 60) % 24
    val m = clamped % 60
    if (use24h) return "%02d:%02d".format(Locale.US, h, m)
    val ampm = if (h < 12) "am" else "pm"
    val h12 = when {
        h == 0 -> 12
        h > 12 -> h - 12
        else -> h
    }
    return "%d:%02d %s".format(Locale.US, h12, m, ampm)
}

private fun fmtRange(s: Int, e: Int, use24h: Boolean): String = "${fmtMin(s, use24h)} – ${fmtMin(e, use24h)}"

/** Formats Google Calendar style "5:00 – 6:00 pm" (omits duplicate am/pm when both share the same meridiem). */
private fun fmtRangePretty(s: Int, e: Int, use24h: Boolean): String {
    if (use24h) return fmtRange(s, e, true)
    val sh = (s.coerceIn(0, 24 * 60) / 60) % 24
    val sm = s.coerceIn(0, 24 * 60) % 60
    val eh = (e.coerceIn(0, 24 * 60) / 60) % 24
    val em = e.coerceIn(0, 24 * 60) % 60
    val sAmPm = if (sh < 12) "am" else "pm"
    val eAmPm = if (eh < 12) "am" else "pm"
    val s12 = if (sh % 12 == 0) 12 else sh % 12
    val e12 = if (eh % 12 == 0) 12 else eh % 12
    return if (sAmPm == eAmPm) {
        "%d:%02d – %d:%02d %s".format(Locale.US, s12, sm, e12, em, eAmPm)
    } else {
        "%d:%02d %s – %d:%02d %s".format(Locale.US, s12, sm, sAmPm, e12, em, eAmPm)
    }
}

private fun fmtDuration(minutes: Int): String {
    val m = minutes.coerceAtLeast(0)
    val h = m / 60
    val rem = m % 60
    return when {
        h > 0 && rem > 0 -> "${h}h ${rem}m"
        h > 0 -> "${h}h"
        else -> "${rem}m"
    }
}
