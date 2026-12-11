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
import io.github.impostor343.luma.data.db.ChapterMaterialEntity
import io.github.impostor343.luma.data.db.ExamPlanEntity
import io.github.impostor343.luma.data.db.ExamPlanItemEntity
import io.github.impostor343.luma.data.db.RevisionSessionEntity
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.SubjectChapterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.SubjectQuestionEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.domain.AttendanceCalculator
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
    SUBJECTS("Subjects"),
    EXAMS("Exams & Planner"),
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
    onConfirmImport: (ImportedSemesterPayload, SemesterEntity?) -> Unit,
    chapters: List<SubjectChapterEntity> = emptyList(),
    materials: List<ChapterMaterialEntity> = emptyList(),
    questions: List<SubjectQuestionEntity> = emptyList(),
    revisionSessions: List<RevisionSessionEntity> = emptyList(),
    examPlans: List<ExamPlanEntity> = emptyList(),
    examPlanItems: List<ExamPlanItemEntity> = emptyList(),
    onUpdateManualAttendance: (SubjectEntity, Int, Int, Boolean) -> Unit = { _, _, _, _ -> },
    onQuickAdjustAttendance: (SubjectEntity, Int, Int) -> Unit = { _, _, _ -> },
    onSaveChapter: (SubjectChapterEntity) -> Unit = {},
    onToggleChapterRevised: (SubjectChapterEntity) -> Unit = {},
    onDeleteChapter: (String) -> Unit = {},
    onSaveMaterial: (ChapterMaterialEntity) -> Unit = {},
    onSaveMaterials: (List<ChapterMaterialEntity>) -> Unit = { list -> list.forEach(onSaveMaterial) },
    onDeleteMaterial: (String) -> Unit = {},
    onSaveQuestion: (SubjectQuestionEntity) -> Unit = {},
    onImportQuestionBank: (List<SubjectChapterEntity>, List<SubjectQuestionEntity>) -> Unit = { chs, qs ->
        chs.forEach(onSaveChapter)
        qs.forEach(onSaveQuestion)
    },
    onDeleteQuestion: (String) -> Unit = {},
    onLogRevisionSession: (String?, String?, String?, Int, String) -> Unit = { _, _, _, _, _ -> },
    onSaveExamPlan: (ExamPlanEntity, List<ExamPlanItemEntity>?) -> Unit = { _, _ -> },
    onDeleteExamPlan: (String) -> Unit = {},
    onSaveExamPlanItem: (ExamPlanItemEntity) -> Unit = {},
    onSaveExamPlanItems: (List<ExamPlanItemEntity>) -> Unit = {},
    onDeleteExamPlanItem: (String) -> Unit = {},
    onSetAllExamPlanItemsChecked: (String, Boolean) -> Unit = { _, _ -> },
    openSubjectId: String? = null,
    onOpenSubjectConsumed: () -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    val today = remember(state.todayIso) { LocalDate.parse(state.todayIso) }
    var activeSubTab by remember { mutableStateOf(CollegeSubTab.TIMETABLE) }
    var selectedDow by remember(state.todayIso) { mutableIntStateOf(today.dayOfWeek.value) }
    var showSemesterDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var showSubjectDialog by remember { mutableStateOf(false) }
    var editingLecture by remember { mutableStateOf<TimetableLectureEntity?>(null) }
    var showLectureDialog by remember { mutableStateOf(false) }

    // Study Vault, Manual Attendance, Smart Bunk Simulator, Exam Revision Mode, Exam Planner state
    var openVaultSubjectId by remember { mutableStateOf<String?>(null) }
    var openVaultInitialTab by remember { mutableStateOf(SubjectVaultTab.CHAPTERS) }
    var openVaultChapterFilter by remember { mutableStateOf<String?>(null) }
    var manualAttSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var simulateSkipTomorrow by remember { mutableStateOf(false) }

    var revisionExam by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var revisionSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var showRevisionDialog by remember { mutableStateOf(false) }

    var openExamPlanId by remember { mutableStateOf<String?>(null) }
    var editingExamPlan by remember { mutableStateOf<ExamPlanEntity?>(null) }
    var showExamPlanEditor by remember { mutableStateOf(false) }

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
    val threshold = activeSemester?.attendanceThresholdPercent ?: 70

    LaunchedEffect(openSubjectId, state.activeSubjects) {
        val targetId = openSubjectId ?: return@LaunchedEffect
        if (state.activeSubjects.any { it.id == targetId }) {
            activeSubTab = CollegeSubTab.SUBJECTS
            openExamPlanId = null
            openVaultSubjectId = targetId
            openVaultInitialTab = SubjectVaultTab.CHAPTERS
            openVaultChapterFilter = null
            onOpenSubjectConsumed()
        }
    }

    // Full-screen Subject Study Vault overlay (takes precedence even when opened from Exam Planner)
    val openVaultSubject = openVaultSubjectId?.let { subjectsById[it] }
    if (openVaultSubject != null) {
        val vaultSummary = state.subjectAttendances.firstOrNull { it.subject.id == openVaultSubject.id }?.summary
            ?: AttendanceCalculator.calculateForSubject(
                openVaultSubject,
                state.activeAttendance.filter { it.subjectId == openVaultSubject.id },
                threshold,
                state.todayIso
            )
        val loggedAtt = state.activeAttendance.count {
            it.subjectId == openVaultSubject.id && it.status == AttendanceStatus.ATTENDED.name
        }
        val loggedAbs = state.activeAttendance.count {
            it.subjectId == openVaultSubject.id && it.status == AttendanceStatus.ABSENT.name
        }
        SubjectStudyVaultScreen(
            subject = openVaultSubject,
            attendanceSummary = vaultSummary,
            loggedAttended = loggedAtt,
            loggedAbsent = loggedAbs,
            chapters = chapters.filter { it.subjectId == openVaultSubject.id },
            materials = materials.filter { it.subjectId == openVaultSubject.id },
            questions = questions.filter { it.subjectId == openVaultSubject.id },
            onBack = {
                openVaultSubjectId = null
                openVaultInitialTab = SubjectVaultTab.CHAPTERS
                openVaultChapterFilter = null
            },
            onUpdateManualAttendance = onUpdateManualAttendance,
            onQuickAdjustAttendance = onQuickAdjustAttendance,
            onSaveChapter = onSaveChapter,
            onToggleChapterRevised = onToggleChapterRevised,
            onDeleteChapter = onDeleteChapter,
            onSaveMaterial = onSaveMaterial,
            onSaveMaterials = onSaveMaterials,
            onDeleteMaterial = onDeleteMaterial,
            onSaveQuestion = onSaveQuestion,
            onImportQuestionBank = onImportQuestionBank,
            onDeleteQuestion = onDeleteQuestion,
            onShowMessage = onShowMessage,
            initialTab = openVaultInitialTab,
            initialChapterIdFilter = openVaultChapterFilter
        )
        return
    }

    // Full-screen Exam Plan Detail screen
    val openExamPlan = openExamPlanId?.let { id -> examPlans.firstOrNull { it.id == id } }
    if (openExamPlan != null) {
        ExamPlanDetailScreen(
            plan = openExamPlan,
            planItems = examPlanItems.filter { it.planId == openExamPlan.id },
            todayIso = state.todayIso,
            subjects = state.activeSubjects,
            allChapters = chapters,
            allMaterials = materials,
            allQuestions = questions,
            onBack = { openExamPlanId = null },
            onEditPlan = {
                editingExamPlan = openExamPlan
                showExamPlanEditor = true
            },
            onSavePlanItem = onSaveExamPlanItem,
            onSavePlanItems = onSaveExamPlanItems,
            onDeletePlanItem = onDeleteExamPlanItem,
            onSetAllChecked = onSetAllExamPlanItemsChecked,
            onOpenSubjectVault = { subId, tab, chapId ->
                openVaultSubjectId = subId
                openVaultInitialTab = tab
                openVaultChapterFilter = chapId
            },
            onSaveQuestion = onSaveQuestion,
            onStartRevision = { sub ->
                revisionExam = null
                revisionSubject = sub
                showRevisionDialog = true
            },
            onShowMessage = onShowMessage
        )
        if (showExamPlanEditor) {
            ExamPlanEditorDialog(
                initial = editingExamPlan,
                todayIso = state.todayIso,
                subjects = state.activeSubjects,
                allChapters = chapters,
                onDismiss = { showExamPlanEditor = false },
                onSave = { plan, items ->
                    onSaveExamPlan(plan, items)
                    showExamPlanEditor = false
                }
            )
        }
        if (showRevisionDialog) {
            ExamRevisionModeDialog(
                exam = revisionExam,
                initialSubject = revisionSubject,
                subjects = state.activeSubjects,
                allChapters = chapters,
                allQuestions = questions,
                onDismiss = { showRevisionDialog = false },
                onToggleChapterRevised = onToggleChapterRevised,
                onToggleQuestionRevised = { q -> onSaveQuestion(q.copy(isRevised = !q.isRevised)) },
                onLogRevisionSession = onLogRevisionSession,
                onShowMessage = onShowMessage
            )
        }
        return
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
                // Smart Bunk "What if I skip tomorrow?" interactive simulator
                if (state.activeSubjects.isNotEmpty() && state.activeLectures.isNotEmpty()) {
                    item(key = "smart_bunk_simulator") {
                        val tomorrow = remember(today) { today.plusDays(1) }
                        val tomorrowDow = tomorrow.dayOfWeek.value
                        val skipPlan = remember(
                            state.activeSubjects,
                            state.activeLectures,
                            state.activeAttendance,
                            threshold,
                            today,
                            tomorrow
                        ) {
                            AttendanceCalculator.simulateSkipDay(
                                subjects = state.activeSubjects,
                                records = state.activeAttendance,
                                lectures = state.activeLectures,
                                thresholdPercent = threshold,
                                today = today,
                                targetDate = tomorrow
                            )
                        }
                        LumaCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "SMART BUNK PLANNER",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "What if I skip ${fullWeekdayName(tomorrowDow)}?",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (skipPlan.totalScheduledLectures == 0) {
                                            "No lectures scheduled tomorrow."
                                        } else {
                                            "${skipPlan.totalScheduledLectures} lecture(s) scheduled tomorrow"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = simulateSkipTomorrow,
                                    onCheckedChange = { simulateSkipTomorrow = it }
                                )
                            }

                            if (simulateSkipTomorrow && skipPlan.totalScheduledLectures > 0) {
                                Spacer(Modifier.height(10.dp))
                                LumaDivider()
                                Spacer(Modifier.height(10.dp))
                                val simColor = if (skipPlan.isSafeToSkipAll) ext.success else ext.danger
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (skipPlan.isSafeToSkipAll) "Safe to skip tomorrow" else "Skipping drops below $threshold%",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = simColor
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%.1f%% → %.1f%%",
                                            skipPlan.overallBefore.percentage,
                                            skipPlan.overallAfter.percentage
                                        ),
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                        fontWeight = FontWeight.Bold,
                                        color = simColor
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    skipPlan.subjectImpacts.forEach { impact ->
                                        val impactColor = if (!impact.after.isBelowThreshold) ext.success else ext.danger
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = impactColor.copy(alpha = 0.09f),
                                            border = BorderStroke(1.dp, impactColor.copy(alpha = 0.30f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${impact.subject.name} (-${impact.lecturesSkipped})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = String.format(
                                                        Locale.US,
                                                        "%.1f%% → %.1f%%",
                                                        impact.before.percentage,
                                                        impact.after.percentage
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                    fontWeight = FontWeight.Bold,
                                                    color = impactColor
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "subjects_header") {
                    SectionHeader(
                        title = "Subjects, Smart Bunk & Study Vault",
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
                        val subChaptersCount = chapters.count { it.subjectId == item.subject.id }
                        val subQCount = questions.count { it.subjectId == item.subject.id }

                        LumaCard(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    openVaultSubjectId = item.subject.id
                                    openVaultInitialTab = SubjectVaultTab.CHAPTERS
                                    openVaultChapterFilter = null
                                }
                        ) {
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
                                    val subInitials = io.github.impostor343.luma.domain.SubjectInitials.resolve(item.subject)
                                    val iconOpt = io.github.impostor343.luma.domain.SubjectVisuals.optionForKey(item.subject.iconKey)
                                    val onBadge = io.github.impostor343.luma.domain.SubjectVisuals.resolveIconTint(item.subject.iconColorHex, dotColor)
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(dotColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (iconOpt.icon != null) {
                                            Icon(
                                                imageVector = iconOpt.icon,
                                                contentDescription = subInitials,
                                                tint = onBadge,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        } else {
                                            Text(
                                                text = subInitials,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = onBadge,
                                                maxLines = 1
                                            )
                                        }
                                    }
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
                                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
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
                                text = "Attended ${s.attended} / ${s.totalConducted} • Absent ${s.absent}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = AttendanceCalculator.smartBunkActionText(s),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = barColor
                            )

                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LumaTonalButton(
                                    text = if (subChaptersCount > 0 || subQCount > 0) {
                                        "Vault (${subChaptersCount}ch • ${subQCount}Q)"
                                    } else {
                                        "Chapters & Q-Bank"
                                    },
                                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                                    onClick = {
                                        openVaultSubjectId = item.subject.id
                                        openVaultInitialTab = SubjectVaultTab.CHAPTERS
                                        openVaultChapterFilter = null
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = { manualAttSubject = item.subject },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.EditCalendar, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Manual")
                                }
                            }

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
                // 1. Exam Planner (Custom Checklists of Chapters & Practice/Revision Topics)
                item(key = "exam_planner_header") {
                    SectionHeader(
                        title = "Exam Planner Checklists",
                        actionLabel = "+ New Plan",
                        onAction = {
                            editingExamPlan = null
                            showExamPlanEditor = true
                        }
                    )
                }
                if (examPlans.isEmpty()) {
                    item(key = "exam_planner_empty") {
                        LumaCard(contentPadding = PaddingValues(14.dp)) {
                            Text(
                                text = "Plan your syllabus by exam",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Create an exam plan with optional date or time limit, select all chapters or pick manually, add Practice/Revision tags, and tap any item to open its Notes & Question Bank.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            LumaPrimaryButton(
                                text = "Create Exam Plan",
                                icon = Icons.Rounded.Checklist,
                                onClick = {
                                    editingExamPlan = null
                                    showExamPlanEditor = true
                                }
                            )
                        }
                    }
                } else {
                    items(examPlans, key = { "plan_${it.id}" }) { plan ->
                        ExamPlanOverviewCard(
                            plan = plan,
                            items = examPlanItems.filter { it.planId == plan.id },
                            todayIso = state.todayIso,
                            subjectsById = subjectsById,
                            onOpen = { openExamPlanId = plan.id },
                            onEdit = {
                                editingExamPlan = plan
                                showExamPlanEditor = true
                            },
                            onDelete = { onDeleteExamPlan(plan.id) }
                        )
                    }
                }

                // 2. Exam Countdown & Revision Mode
                val examEvents = collegeEvents.filter { it.category == EventCategory.COLLEGE_EXAM.name }
                val otherCollegeEvents = collegeEvents.filter { it.category != EventCategory.COLLEGE_EXAM.name }

                item(key = "college_exams_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Exam Countdown & Revision",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LumaTonalButton(
                                text = "Revision Mode",
                                icon = Icons.Rounded.Timer,
                                onClick = {
                                    revisionExam = examEvents.firstOrNull { !it.isCompleted && it.dateIso >= state.todayIso }
                                    revisionSubject = revisionExam?.let { resolveSubjectForExam(it, state.activeSubjects) }
                                        ?: state.activeSubjects.firstOrNull()
                                    showRevisionDialog = true
                                }
                            )
                            TextButton(onClick = onAddCollegeEvent) { Text("+ Add") }
                        }
                    }
                }

                if (examEvents.isEmpty() && otherCollegeEvents.isEmpty()) {
                    item(key = "college_exams_empty") {
                        LumaEmptyState(
                            title = "No scheduled exams or assignments yet",
                            subtitle = "Add exam dates for live countdowns & widget tracking, or use Revision Mode anytime.",
                            actionLabel = "Add Exam / Event",
                            onAction = onAddCollegeEvent,
                            icon = Icons.AutoMirrored.Rounded.Assignment
                        )
                    }
                } else {
                    items(examEvents, key = { it.id }) { examEvt ->
                        ExamCountdownCard(
                            exam = examEvt,
                            todayIso = state.todayIso,
                            subjects = state.activeSubjects,
                            chapters = chapters,
                            questions = questions,
                            revisionSessions = revisionSessions,
                            onOpenExam = { onOpenEvent(examEvt) },
                            onStartRevision = { matchedSub ->
                                revisionExam = examEvt
                                revisionSubject = matchedSub ?: state.activeSubjects.firstOrNull()
                                showRevisionDialog = true
                            }
                        )
                    }

                    if (otherCollegeEvents.isNotEmpty()) {
                        item(key = "college_other_events_header") {
                            SectionHeader(
                                title = "Assignments & Holidays",
                                actionLabel = "+ Add",
                                onAction = onAddCollegeEvent
                            )
                        }
                        items(otherCollegeEvents, key = { it.id }) { evt ->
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

    manualAttSubject?.let { sub ->
        val loggedAtt = state.activeAttendance.count {
            it.subjectId == sub.id && it.status == AttendanceStatus.ATTENDED.name
        }
        val loggedAbs = state.activeAttendance.count {
            it.subjectId == sub.id && it.status == AttendanceStatus.ABSENT.name
        }
        ManualSubjectAttendanceDialog(
            subject = sub,
            loggedAttended = loggedAtt,
            loggedAbsent = loggedAbs,
            thresholdPercent = threshold,
            onDismiss = { manualAttSubject = null },
            onSave = { att, abs, overrideMode ->
                onUpdateManualAttendance(sub, att, abs, overrideMode)
                manualAttSubject = null
            }
        )
    }

    if (showRevisionDialog) {
        ExamRevisionModeDialog(
            exam = revisionExam,
            initialSubject = revisionSubject,
            subjects = state.activeSubjects,
            allChapters = chapters,
            allQuestions = questions,
            onDismiss = { showRevisionDialog = false },
            onToggleChapterRevised = onToggleChapterRevised,
            onToggleQuestionRevised = { q -> onSaveQuestion(q.copy(isRevised = !q.isRevised)) },
            onLogRevisionSession = onLogRevisionSession,
            onShowMessage = onShowMessage
        )
    }

    if (showExamPlanEditor) {
        ExamPlanEditorDialog(
            initial = editingExamPlan,
            todayIso = state.todayIso,
            subjects = state.activeSubjects,
            allChapters = chapters,
            onDismiss = { showExamPlanEditor = false },
            onSave = { plan, items ->
                onSaveExamPlan(plan, items)
                showExamPlanEditor = false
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
