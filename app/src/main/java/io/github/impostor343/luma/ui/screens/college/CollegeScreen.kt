package io.github.impostor343.luma.ui.screens.college

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.domain.ImportedSemesterPayload
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.botanicalTimetableColors
import io.github.impostor343.luma.ui.theme.categoryColor
import io.github.impostor343.luma.ui.theme.parseHexColor
import java.time.LocalDate
import java.util.Locale

private enum class CollegeSubTab(val label: String) {
    TIMETABLE("Timetable"),
    SUBJECTS("Attendance"),
    EXAMS("Exams & Tasks"),
    RESULTS("Results"),
    AI_IMPORT("AI Import")
}

@Composable
fun CollegeScreen(
    state: LumaUiState,
    onSaveSemester: (SemesterEntity, Boolean) -> Unit,
    onSwitchSemester: (String) -> Unit,
    onArchiveSemester: (SemesterEntity, Boolean) -> Unit,
    onSaveSubject: (SubjectEntity) -> Unit,
    onDeleteSubject: (String) -> Unit,
    onSaveLecture: (TimetableLectureEntity) -> Unit,
    onDeleteLecture: (String) -> Unit,
    onOpenLecture: (String, String) -> Unit,
    onAddCollegeEvent: () -> Unit,
    onOpenEvent: (CalendarEventEntity) -> Unit,
    onConfirmImport: (ImportedSemesterPayload, SemesterEntity?) -> Unit
) {
    val today = remember(state.todayIso) { LocalDate.parse(state.todayIso) }
    var activeSubTab by remember { mutableStateOf(CollegeSubTab.TIMETABLE) }
    var selectedDow by remember(state.todayIso) { mutableIntStateOf(today.dayOfWeek.value) }
    var showSemesterDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var showSubjectDialog by remember { mutableStateOf(false) }
    var editingLecture by remember { mutableStateOf<TimetableLectureEntity?>(null) }
    var showLectureDialog by remember { mutableStateOf(false) }

    val ext = LocalLumaColors.current
    val reducedMotion = rememberReducedMotion()
    val activeSemester = state.activeSemester
    val subjectsById = remember(state.activeSubjects) { state.activeSubjects.associateBy { it.id } }
    val subjectIndexById = remember(state.activeSubjects) {
        state.activeSubjects.mapIndexed { idx, s -> s.id to idx }.toMap()
    }
    val selectedDowDateIso = remember(today, selectedDow) {
        val delta = (today.dayOfWeek.value - selectedDow + 7) % 7
        today.minusDays(delta.toLong()).toString()
    }
    val selectedDateAttendanceByLecture = remember(state.activeAttendance, selectedDowDateIso) {
        state.activeAttendance.filter { it.dateIso == selectedDowDateIso }.associateBy { it.lectureId }
    }

    val collegeEvents = remember(state.events, activeSemester) {
        state.events.filter { evt ->
            val cat = EventCategory.fromNameOrDefault(evt.category)
            cat.isCollegeRelated && (activeSemester == null || evt.semesterId == null || evt.semesterId == activeSemester.id)
        }.sortedBy { it.dateIso }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Architectural Editorial Header
        item(key = "college_header") {
            LumaScreenHeader(
                eyebrow = "Academics",
                title = "College"
            ) {
                LumaIconPillButton(
                    icon = Icons.Rounded.School,
                    contentDescription = "Manage semesters",
                    onClick = { showSemesterDialog = true },
                    active = activeSemester != null
                )
            }
        }

        // Top Action Row: Semester Selector + Create/Manage Semesters + AI Import
        item(key = "college_action_row") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Surface(
                        onClick = { showSemesterDialog = true },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 42.dp)
                            .testTag("college_semester_selector"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeSemester?.name ?: "No Semester",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Switch semester",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                item {
                    LumaPrimaryButton(
                        text = if (activeSemester == null) "Create Semester" else "Semesters",
                        icon = Icons.Rounded.Add,
                        onClick = { showSemesterDialog = true },
                        modifier = Modifier.testTag("college_create_first_sem")
                    )
                }
                item {
                    LumaTonalButton(
                        text = "AI Import",
                        icon = Icons.Rounded.AutoAwesome,
                        onClick = { activeSubTab = CollegeSubTab.AI_IMPORT }
                    )
                }
            }
        }

        // Architectural Overall Attendance Hero Card
        item(key = "college_attendance_hero") {
            val att = state.overallAttendance
            val statusColor = when {
                att.totalConducted == 0 -> MaterialTheme.colorScheme.primary
                att.isBelowThreshold -> ext.danger
                att.isNearThreshold -> ext.warning
                else -> ext.success
            }
            val pctText = if (att.totalConducted == 0) "--%" else String.format(Locale.US, "%.1f%%", att.percentage)

            LumaCard {
                if (activeSemester == null) {
                    Text(
                        text = "No active semester yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Create a semester profile or import your college timetable with the offline AI Import Assistant.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ATTENDANCE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.4.sp
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = pctText,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = statusColor
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${activeSemester.startDateIso} → ${activeSemester.endDateIso} • Target ${activeSemester.attendanceThresholdPercent}%",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BarChart,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    LumaAnimatedProgressBar(
                        progress = if (att.totalConducted == 0) 0f else (att.percentage / 100.0).toFloat(),
                        color = statusColor,
                        trackColor = statusColor.copy(alpha = 0.16f),
                        height = 8.dp
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${att.attended} / ${att.totalConducted} Lectures",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (att.isBelowThreshold) {
                                "Attend ${att.lecturesNeededToRecover} in a row"
                            } else {
                                "Absent ${att.absent} • Skippable ${att.skippableLectures}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.cardBg.copy(alpha = if (ext.isDark) 0.55f else 0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = att.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Sub-Tabs: Timetable | Attendance | Exams & Tasks | Results | AI Import
        item(key = "college_subtabs") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CollegeSubTab.entries) { tab ->
                    LumaFilterPill(
                        label = tab.label,
                        selected = activeSubTab == tab,
                        onClick = { activeSubTab = tab },
                        modifier = Modifier.testTag("college_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (activeSubTab) {
            CollegeSubTab.RESULTS -> {
                item(key = "college_results_section") {
                    ResultsSection(
                        activeSubjects = state.activeSubjects,
                        activeAttendance = state.activeAttendance,
                        activeSemester = activeSemester
                    )
                }
            }

            CollegeSubTab.TIMETABLE -> {
                // Weekly Timetable Pastel Grid Overview (when lectures exist)
                if (state.activeLectures.isNotEmpty()) {
                    item(key = "weekly_timetable_grid") {
                        WeeklyTimetableOverviewCard(
                            lectures = state.activeLectures,
                            subjectsById = subjectsById,
                            subjectIndexById = subjectIndexById,
                            selectedDow = selectedDow,
                            onSelectDow = { selectedDow = it }
                        )
                    }
                }

                // Weekday Selector Strip (Mon..Sun)
                item(key = "weekday_strip") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        (1..7).forEach { dow ->
                            val selected = selectedDow == dow
                            val bg by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.primary else ext.cardBg,
                                animationSpec = tween(if (reducedMotion) 0 else LumaMotion.FAST_MS),
                                label = "dow_bg"
                            )
                            val fg by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                animationSpec = tween(if (reducedMotion) 0 else LumaMotion.FAST_MS),
                                label = "dow_fg"
                            )
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable { selectedDow = dow }
                                    .testTag("timetable_dow_$dow"),
                                shape = RoundedCornerShape(11.dp),
                                color = bg,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = weekdayName(dow),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = fg
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "day_lectures_header") {
                    SectionHeader(
                        title = "${fullWeekdayName(selectedDow)} Lectures",
                        actionLabel = if (activeSemester != null) "+ Add Lecture" else null,
                        onAction = {
                            if (activeSemester != null) {
                                editingLecture = null
                                showLectureDialog = true
                            }
                        }
                    )
                }

                val dayLectures = state.activeLectures.filter { it.dayOfWeek == selectedDow }
                    .sortedWith(compareBy({ it.lectureNumber }, { it.startTimeMinutes }))

                if (dayLectures.isEmpty()) {
                    item(key = "day_lectures_empty") {
                        LumaEmptyState(
                            title = "No lectures on ${fullWeekdayName(selectedDow)}",
                            subtitle = "Add lectures manually or use AI Import to bring in your full timetable.",
                            actionLabel = if (activeSemester != null) "Add Lecture" else "AI Import",
                            onAction = {
                                if (activeSemester != null) {
                                    editingLecture = null
                                    showLectureDialog = true
                                } else {
                                    activeSubTab = CollegeSubTab.AI_IMPORT
                                }
                            },
                            icon = Icons.AutoMirrored.Rounded.EventNote
                        )
                    }
                } else {
                    items(dayLectures, key = { it.id }) { lec ->
                        val subject = subjectsById[lec.subjectId]
                        val subIdx = subjectIndexById[lec.subjectId] ?: lec.lectureNumber
                        val (tileBg, tileFg) = botanicalTimetableColors(subIdx, ext.isDark)
                        val attForDay = selectedDateAttendanceByLecture[lec.id]
                        val statusBadge = when (attForDay?.status) {
                            AttendanceStatus.ATTENDED.name -> "Attended" to ext.success
                            AttendanceStatus.ABSENT.name -> "Absent" to ext.danger
                            AttendanceStatus.CANCELLED.name -> "Cancelled" to MaterialTheme.colorScheme.onSurfaceVariant
                            AttendanceStatus.HOLIDAY.name -> "Holiday" to ext.dustyBlue
                            else -> "Details" to MaterialTheme.colorScheme.primary
                        }
                        LumaCard(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onOpenLecture(lec.id, selectedDowDateIso) }
                                .testTag("college_lecture_${lec.id}"),
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(tileBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "L${lec.lectureNumber}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = tileFg
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = subject?.name ?: "Lecture ${lec.lectureNumber}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val loc = listOf(lec.room, lec.building).filter { it.isNotBlank() }.joinToString(" • ")
                                    Text(
                                        text = formatTimeRange(lec.startTimeMinutes, lec.endTimeMinutes) +
                                            if (loc.isNotBlank()) " • $loc" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (lec.teacher.isNotBlank()) {
                                        Text(
                                            text = lec.teacher,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = statusBadge.second.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = statusBadge.first,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = statusBadge.second,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                    Row {
                                        IconButton(
                                            onClick = {
                                                editingLecture = lec
                                                showLectureDialog = true
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Edit,
                                                contentDescription = "Edit lecture",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteLecture(lec.id) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete lecture",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom quick-action buttons matching reference ("Results" + "Manage Subjects")
                item(key = "college_quick_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { activeSubTab = CollegeSubTab.RESULTS },
                            shape = RoundedCornerShape(14.dp),
                            color = ext.stoneButtonBg,
                            border = BorderStroke(1.dp, ext.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    Icons.Rounded.Grade,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Results",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    if (activeSemester != null) {
                                        activeSubTab = CollegeSubTab.SUBJECTS
                                    } else {
                                        showSemesterDialog = true
                                    }
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = ext.stoneButtonBg,
                            border = BorderStroke(1.dp, ext.cardBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Manage Subjects",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            CollegeSubTab.SUBJECTS -> {
                item(key = "subjects_header") {
                    SectionHeader(
                        title = "Subject-wise Attendance",
                        actionLabel = if (activeSemester != null) "+ Add Subject" else null,
                        onAction = {
                            if (activeSemester != null) {
                                editingSubject = null
                                showSubjectDialog = true
                            }
                        }
                    )
                }
                if (state.subjectAttendances.isEmpty()) {
                    item(key = "subjects_empty") {
                        LumaEmptyState(
                            title = "No subjects yet",
                            subtitle = "Add subjects for this semester or import your timetable.",
                            actionLabel = if (activeSemester != null) "Add Subject" else "Create Semester",
                            onAction = {
                                if (activeSemester != null) {
                                    editingSubject = null
                                    showSubjectDialog = true
                                } else showSemesterDialog = true
                            },
                            icon = Icons.AutoMirrored.Rounded.MenuBook
                        )
                    }
                } else {
                    items(state.subjectAttendances, key = { it.subject.id }) { item ->
                        val s = item.summary
                        val dotColor = parseHexColor(item.subject.colorHex)
                        val barColor = when {
                            s.totalConducted == 0 -> MaterialTheme.colorScheme.primary
                            s.isBelowThreshold -> ext.danger
                            s.isNearThreshold -> ext.warning
                            else -> ext.success
                        }
                        LumaCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Column {
                                        Text(
                                            text = item.subject.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val subMeta = listOf(item.subject.code, item.subject.teacher)
                                            .filter { it.isNotBlank() }.joinToString(" • ")
                                        if (subMeta.isNotBlank()) {
                                            Text(
                                                text = subMeta,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (s.totalConducted == 0) "--%" else String.format(Locale.US, "%.1f%%", s.percentage),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = barColor
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            LumaAnimatedProgressBar(
                                progress = if (s.totalConducted == 0) 0f else (s.percentage / 100.0).toFloat(),
                                color = barColor,
                                trackColor = barColor.copy(alpha = 0.16f),
                                height = 7.dp
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Attended ${s.attended} / ${s.totalConducted} • Absent ${s.absent} • ${s.explanation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = {
                                    editingSubject = item.subject
                                    showSubjectDialog = true
                                }) { Text("Edit") }
                                TextButton(onClick = { onDeleteSubject(item.subject.id) }) {
                                    Text("Delete", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                if (state.attendanceHistory.isNotEmpty()) {
                    item(key = "attendance_history_header") {
                        SectionHeader(title = "Recent Attendance Changes")
                    }
                    items(state.attendanceHistory.take(10), key = { it.id }) { h ->
                        val subName = subjectsById[h.subjectId]?.name ?: "Subject"
                        val prevLabel = h.previousStatus?.let { raw ->
                            AttendanceStatus.entries.firstOrNull { it.name == raw }?.label ?: raw
                        } ?: "Unmarked"
                        val newLabel = AttendanceStatus.entries.firstOrNull { it.name == h.newStatus }?.label ?: h.newStatus
                        LumaCard(contentPadding = PaddingValues(14.dp)) {
                            Text(
                                text = "$subName • ${h.dateIso}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "$prevLabel → $newLabel" +
                                    if (h.reason.isNotBlank()) " (${h.reason})" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            CollegeSubTab.EXAMS -> {
                item(key = "college_exams_header") {
                    SectionHeader(
                        title = "Exams, Assignments & Holidays",
                        actionLabel = "+ Add",
                        onAction = onAddCollegeEvent
                    )
                }
                if (collegeEvents.isEmpty()) {
                    item(key = "college_exams_empty") {
                        LumaEmptyState(
                            title = "No college exams or assignments yet",
                            subtitle = "Add exams, assignments, or holidays here or import your academic calendar with AI Import.",
                            actionLabel = "Add Item",
                            onAction = onAddCollegeEvent,
                            icon = Icons.AutoMirrored.Rounded.Assignment
                        )
                    }
                } else {
                    items(collegeEvents, key = { it.id }) { evt ->
                        val cat = EventCategory.fromNameOrDefault(evt.category)
                        val catColor = categoryColor(evt.category, state.settings.customCategoryColors)
                        LumaCard(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onOpenEvent(evt) },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    CategoryPill(
                                        label = cat.label,
                                        color = catColor
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = evt.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${evt.dateIso} • ${formatTimeRange(evt.startTimeMinutes, evt.endTimeMinutes)}" +
                                            if (evt.location.isNotBlank()) " • ${evt.location}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (evt.isCompleted) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Completed", tint = ext.success)
                                }
                            }
                        }
                    }
                }
            }

            CollegeSubTab.AI_IMPORT -> {
                item(key = "college_ai_import") {
                    AiImportAssistantSection(
                        semesters = state.semesters.filter { !it.isArchived },
                        activeSemester = activeSemester,
                        existingSubjects = state.activeSubjects,
                        existingLectures = state.activeLectures,
                        existingEvents = state.events,
                        onConfirmImport = { payload, target ->
                            onConfirmImport(payload, target)
                            activeSubTab = CollegeSubTab.TIMETABLE
                        }
                    )
                }
            }
        }
    }

    if (showSemesterDialog) {
        SemesterManagerDialog(
            semesters = state.semesters,
            onDismiss = { showSemesterDialog = false },
            onSaveSemester = { sem, makeActive -> onSaveSemester(sem, makeActive) },
            onSwitchSemester = { id ->
                onSwitchSemester(id)
                showSemesterDialog = false
            },
            onArchiveSemester = onArchiveSemester
        )
    }

    if (showSubjectDialog && activeSemester != null) {
        SubjectEditorDialog(
            semesterId = activeSemester.id,
            initial = editingSubject,
            onDismiss = { showSubjectDialog = false },
            onSave = {
                onSaveSubject(it)
                showSubjectDialog = false
            }
        )
    }

    if (showLectureDialog && activeSemester != null) {
        LectureEditorDialog(
            semesterId = activeSemester.id,
            subjects = state.activeSubjects,
            defaultDow = selectedDow,
            initial = editingLecture,
            onDismiss = { showLectureDialog = false },
            onSaveSubjectQuick = onSaveSubject,
            onSaveLecture = {
                onSaveLecture(it)
                showLectureDialog = false
            }
        )
    }
}

@Composable
private fun WeeklyTimetableOverviewCard(
    lectures: List<TimetableLectureEntity>,
    subjectsById: Map<String, SubjectEntity>,
    subjectIndexById: Map<String, Int>,
    selectedDow: Int,
    onSelectDow: (Int) -> Unit
) {
    val ext = LocalLumaColors.current
    val hasSunday = remember(lectures) { lectures.any { it.dayOfWeek == 7 } }
    val days = if (hasSunday) (1..7).toList() else (1..6).toList()
    val byDay = remember(lectures) {
        lectures.groupBy { it.dayOfWeek }
            .mapValues { (_, list) -> list.sortedWith(compareBy({ it.lectureNumber }, { it.startTimeMinutes })) }
    }

    LumaCard(contentPadding = PaddingValues(12.dp)) {
        Text(
            text = "Weekly Timetable",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            days.forEach { dow ->
                val dayItems = byDay[dow].orEmpty()
                val isSelected = selectedDow == dow
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                            else Color.Transparent
                        )
                        .clickable { onSelectDow(dow) }
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = weekdayName(dow),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (dayItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(ext.cardSoftBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "—",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                    } else {
                        dayItems.take(4).forEach { lec ->
                            val sub = subjectsById[lec.subjectId]
                            val idx = subjectIndexById[lec.subjectId] ?: lec.lectureNumber
                            val (bg, fg) = botanicalTimetableColors(idx, ext.isDark)
                            val shortName = sub?.code?.ifBlank { null }
                                ?: sub?.name?.trim()?.split(" ")
                                    ?.filter { it.isNotBlank() }
                                    ?.let { parts ->
                                        if (parts.size == 1) parts[0].take(4).uppercase(Locale.US)
                                        else parts.take(3).joinToString("") { it.first().uppercase() }
                                    }
                                ?: "L${lec.lectureNumber}"
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(bg)
                                    .padding(vertical = 5.dp, horizontal = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = shortName,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        if (dayItems.size > 4) {
                            Text(
                                text = "+${dayItems.size - 4}",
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
