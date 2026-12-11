package io.github.impostor343.luma.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.DiaryEntryEntity
import io.github.impostor343.luma.data.db.ReminderRuleEntity
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.ui.components.FlashInterruptionDialog
import io.github.impostor343.luma.ui.components.LumaAtmosphereBox
import io.github.impostor343.luma.ui.components.LumaMotion
import io.github.impostor343.luma.ui.components.LumaPrimaryButton
import io.github.impostor343.luma.ui.components.lumaPressScale
import io.github.impostor343.luma.ui.components.rememberReducedMotion
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.sync.BytewiseSyncManager
import io.github.impostor343.luma.ui.screens.alarm.AlarmScreen
import io.github.impostor343.luma.ui.screens.bytewise.BytewiseScreen
import io.github.impostor343.luma.ui.screens.bytewise.BytewiseSessionSheetData
import io.github.impostor343.luma.ui.screens.bytewise.BytewiseSessionSheetDialog
import io.github.impostor343.luma.ui.screens.calendar.CalendarScreen
import io.github.impostor343.luma.ui.screens.calendar.EventDetailDialog
import io.github.impostor343.luma.ui.screens.calendar.EventEditorDialog
import io.github.impostor343.luma.ui.screens.college.CollegeScreen
import io.github.impostor343.luma.ui.screens.college.LectureDetailScreen
import io.github.impostor343.luma.ui.screens.diary.DiaryEditorDialog
import io.github.impostor343.luma.ui.screens.diary.DiaryScreen
import io.github.impostor343.luma.ui.screens.home.HomeScreen
import io.github.impostor343.luma.ui.screens.reviews.ReviewEditorDialog
import io.github.impostor343.luma.ui.screens.reviews.ReviewsScreen
import io.github.impostor343.luma.ui.screens.settings.SettingsScreen
import io.github.impostor343.luma.ui.security.PowerLockBanner
import io.github.impostor343.luma.ui.security.SectionLockScreen
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.LumaTheme
import kotlinx.coroutines.launch

enum class LumaTab(
    val routeKey: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val showInBottomBar: Boolean = true
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    CALENDAR("calendar", "Calendar", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
    COLLEGE("college", "College", Icons.Rounded.School, Icons.Outlined.School),
    DIARY("diary", "Diary", Icons.Rounded.EditNote, Icons.Outlined.EditNote),
    BYTEWISE("bytewise", "Bytewise", Icons.Rounded.Code, Icons.Outlined.Code),
    REVIEWS("reviews", "Reviews", Icons.Rounded.Star, Icons.Outlined.StarOutline),
    ALARM("alarm", "Alarm", Icons.Rounded.Notifications, Icons.Outlined.Notifications),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, showInBottomBar = false)
}

data class LaunchDeepLink(
    val openTab: String? = null,
    val openDateIso: String? = null,
    val openAddEvent: Boolean = false,
    val openEventId: String? = null,
    val flashEventId: String? = null,
    val openLectureId: String? = null,
    val openLectureDateIso: String? = null,
    val openSubjectId: String? = null,
    val openFreestyleCheckIn: Boolean = false
)

@Composable
fun LumaApp(
    viewModel: LumaViewModel,
    deepLink: LaunchDeepLink?,
    onDeepLinkConsumed: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentTab by remember { mutableStateOf(LumaTab.HOME) }
    val tabHistory = remember { mutableStateListOf<LumaTab>() }
    fun navigateToTab(tab: LumaTab) {
        if (tab != currentTab) {
            tabHistory.add(currentTab)
            currentTab = tab
        }
    }
    var calendarJumpDateIso by remember { mutableStateOf<String?>(null) }
    var diaryFilterDateIso by remember { mutableStateOf<String?>(null) }

    // Sub-screen & modal states
    var openLectureTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var openSubjectTargetId by remember { mutableStateOf<String?>(null) }
    var viewingEvent by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var editingEvent by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var editingEventDateIso by remember { mutableStateOf(state.todayIso) }
    var editingEventReminders by remember { mutableStateOf<List<ReminderRuleEntity>>(emptyList()) }
    var showEventEditor by remember { mutableStateOf(false) }
    var showFreestyleCheckInOnHome by remember { mutableStateOf(false) }

    var editingReview by remember { mutableStateOf<ReviewEntity?>(null) }
    var reviewPrefillTitle by remember { mutableStateOf("") }
    var reviewPrefillCategory by remember { mutableStateOf(ReviewCategory.MOVIES) }
    var reviewSourceEventId by remember { mutableStateOf<String?>(null) }
    var reviewSourceFreestyleId by remember { mutableStateOf<String?>(null) }
    var reviewPrefillEpisode by remember { mutableStateOf("") }
    var showReviewEditor by remember { mutableStateOf(false) }
    val rateEpisode: (String, String, String) -> Unit = { _, title, ref ->
        editingReview = null
        reviewPrefillTitle = title
        reviewPrefillCategory = ReviewCategory.SERIES
        reviewPrefillEpisode = ref
        reviewSourceEventId = null
        showReviewEditor = true
    }

    var editingDiaryEntry by remember { mutableStateOf<DiaryEntryEntity?>(null) }
    var diaryEditorDateIso by remember { mutableStateOf(state.todayIso) }
    var showDiaryEditor by remember { mutableStateOf(false) }
    var activeBytewiseSession by remember { mutableStateOf<BytewiseSessionSheetData?>(null) }

    fun openBytewiseReview(existing: ReviewEntity?, prefillTitle: String, sourceEventId: String?) {
        editingReview = existing
        reviewPrefillTitle = prefillTitle
        reviewPrefillCategory = ReviewCategory.BYTEWISE
        reviewSourceEventId = sourceEventId
        reviewSourceFreestyleId = null
        reviewPrefillEpisode = ""
        showReviewEditor = true
    }

    fun openBytewisePlan(plan: BytewisePlannedLectureEntity) {
        activeBytewiseSession = BytewiseSessionSheetData.fromPlan(
            plan = plan,
            completed = state.bytewise.isPlanCompleted(plan)
        )
    }

    // Locked diary entries open the Diary tab first, where the PIN is asked. Unlocked ones open the editor.
    fun openDiaryEntry(entry: DiaryEntryEntity) {
        if (AppLockManager.isEntryLocked(entry)) {
            AppLockManager.pendingDiaryId.value = entry.id
            diaryFilterDateIso = null
            navigateToTab(LumaTab.DIARY)
        } else {
            editingDiaryEntry = entry
            diaryEditorDateIso = entry.dateIso
            showDiaryEditor = true
        }
    }

    fun openEventOrDiary(evt: CalendarEventEntity) {
        if (evt.category == EventCategory.DIARY.name || evt.id.startsWith("diary_cal_")) {
            val matched = state.diaryEntries.firstOrNull {
                it.linkedCalendarEventId == evt.id || "diary_cal_${it.id}" == evt.id
            }
            diaryFilterDateIso = evt.dateIso
            navigateToTab(LumaTab.DIARY)
            if (matched != null) {
                openDiaryEntry(matched)
            }
        } else if (evt.category == EventCategory.BYTEWISE.name || evt.id.startsWith("bw_plan_")) {
            val link = state.bytewise.linkForEvent(evt.id)
            val planId = link?.planItemId ?: evt.id.removePrefix("bw_plan_")
            val matchedPlan = state.bytewise.plannedLectures.firstOrNull { it.planItemId == planId }
            activeBytewiseSession = if (matchedPlan != null) {
                BytewiseSessionSheetData.fromPlan(
                    plan = matchedPlan,
                    completed = evt.isCompleted || state.bytewise.isPlanCompleted(matchedPlan)
                )
            } else {
                BytewiseSessionSheetData(
                    planItemId = planId,
                    day = link?.day ?: 0,
                    sessionId = link?.sessionId.orEmpty(),
                    title = evt.title,
                    scheduledDate = evt.dateIso,
                    completed = evt.isCompleted
                )
            }
        } else {
            viewingEvent = evt
        }
    }

    var editingEventStartMin by remember { mutableStateOf<Int?>(null) }
    var editingEventEndMin by remember { mutableStateOf<Int?>(null) }

    fun openNewEventEditor(
        dateIso: String,
        defaultCat: EventCategory = EventCategory.PERSONAL_TASK,
        startMin: Int? = null,
        endMin: Int? = null
    ) {
        scope.launch {
            editingEvent = null
            editingEventDateIso = dateIso
            editingEventStartMin = startMin
            editingEventEndMin = endMin
            editingEventReminders = viewModel.getDefaultRemindersForCategory(defaultCat)
            showEventEditor = true
        }
    }

    fun openEventForRange(dateIso: String, startMin: Int, endMin: Int) {
        openNewEventEditor(dateIso, startMin = startMin, endMin = endMin)
    }

    fun openEditEventEditor(evt: CalendarEventEntity) {
        editingEventStartMin = null
        editingEventEndMin = null
        editingEvent = evt
        editingEventDateIso = evt.dateIso
        editingEventReminders = state.reminders.filter { it.eventId == evt.id }
        showEventEditor = true
    }

    BackHandler(enabled = true) {
        when {
            openLectureTarget != null -> openLectureTarget = null
            activeBytewiseSession != null -> activeBytewiseSession = null
            viewingEvent != null -> viewingEvent = null
            showEventEditor -> showEventEditor = false
            showDiaryEditor -> showDiaryEditor = false
            showReviewEditor -> {
                showReviewEditor = false
                reviewPrefillEpisode = ""
            }
            showFreestyleCheckInOnHome -> showFreestyleCheckInOnHome = false
            tabHistory.isNotEmpty() -> {
                currentTab = tabHistory.removeAt(tabHistory.lastIndex)
            }
            currentTab != LumaTab.HOME -> currentTab = LumaTab.HOME
            else -> Unit
        }
    }

    LaunchedEffect(deepLink, state.events, state.diaryEntries) {
        val dl = deepLink ?: return@LaunchedEffect
        dl.openTab?.let { key ->
            LumaTab.entries.firstOrNull { it.routeKey.equals(key, ignoreCase = true) }?.let {
                tabHistory.clear()
                currentTab = it
            }
        }
        dl.openDateIso?.let { calendarJumpDateIso = it }
        if (dl.openAddEvent) {
            openNewEventEditor(dl.openDateIso ?: state.todayIso)
        }
        if (dl.openFreestyleCheckIn) {
            tabHistory.clear()
            currentTab = LumaTab.HOME
            showFreestyleCheckInOnHome = true
        }
        dl.openLectureId?.let { lecId ->
            tabHistory.clear()
            currentTab = LumaTab.COLLEGE
            openLectureTarget = lecId to (dl.openLectureDateIso ?: state.todayIso)
        }
        dl.openSubjectId?.let { subId ->
            tabHistory.clear()
            openLectureTarget = null
            currentTab = LumaTab.COLLEGE
            openSubjectTargetId = subId
        }
        dl.openEventId?.let { evtId ->
            state.events.firstOrNull { it.id == evtId }?.let { openEventOrDiary(it) }
        }
        dl.flashEventId?.let { evtId ->
            viewModel.triggerFlashForEventId(evtId)
        }
        onDeepLinkConsumed()
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearSnackbar()
    }

    LumaTheme(
        themeMode = if (state.sleepActive) io.github.impostor343.luma.data.model.ThemeMode.DARK else state.settings.themeMode,
        accentPreset = state.settings.accentPreset,
        fontScalePreset = state.settings.fontScalePreset,
        fontScaleMultiplier = state.settings.fontScaleMultiplier,
        autoFontScaling = state.settings.autoFontScaling,
        fontStylePreset = state.settings.fontStylePreset,
        colorMixPreset = state.settings.colorMixPreset,
        reducedMotionOverride = state.settings.reducedMotionOverride
    ) {
        val reducedMotion = rememberReducedMotion()
        val ext = LocalLumaColors.current

        LumaAtmosphereBox {
            if (openLectureTarget != null) {
                val (lecId, lecDate) = openLectureTarget!!
                LectureDetailScreen(
                    state = state,
                    lectureId = lecId,
                    initialDateIso = lecDate,
                    onBack = { openLectureTarget = null },
                    onMarkAttendance = { semId, subId, lid, dIso, status, reason ->
                        viewModel.markAttendance(semId, subId, lid, dIso, status, reason)
                    },
                    onWriteLectureReview = { title ->
                        openLectureTarget = null
                        editingReview = null
                        reviewPrefillTitle = title
                        reviewPrefillCategory = ReviewCategory.LECTURES
                        reviewSourceEventId = null
                        reviewSourceFreestyleId = null
                        showReviewEditor = true
                    }
                )
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp
                    val compactDock = maxWidth < 440.dp
                    val showCollege = state.settings.showCollegeTab
                    val collegeLabel = state.settings.collegeCustomLabel
                    val bottomTabs = remember(showCollege) {
                        LumaTab.entries.filter { it.showInBottomBar && (showCollege || it != LumaTab.COLLEGE) }
                    }
                    val railTabs = remember(showCollege) {
                        LumaTab.entries.filter { showCollege || it != LumaTab.COLLEGE }
                    }
                    fun labelForTab(tab: LumaTab): String =
                        if (tab == LumaTab.COLLEGE) collegeLabel else tab.label

                    if (useNavRail) {
                        Row(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                Spacer(Modifier.height(12.dp))
                                railTabs.forEach { tab ->
                                    NavigationRailItem(
                                        selected = currentTab == tab,
                                        onClick = { navigateToTab(tab) },
                                        icon = {
                                            Icon(
                                                if (currentTab == tab) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = labelForTab(tab),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        },
                                        label = {
                                            Text(
                                                labelForTab(tab),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primary,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("nav_tab_${tab.routeKey}")
                                    )
                                }
                            }
                            VerticalDivider(
                                thickness = 0.85.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
                            )
                            Scaffold(
                                containerColor = Color.Transparent,
                                snackbarHost = { LumaSnackbarHost(snackbarHostState) }
                            ) { innerPadding ->
                                Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
                                    AnimatedLumaTabHost(
                                        currentTab = currentTab,
                                        reducedMotion = reducedMotion,
                                        state = state,
                                        calendarJumpDateIso = calendarJumpDateIso,
                                        diaryFilterDateIso = diaryFilterDateIso,
                                        viewModel = viewModel,
                                        onNavigateTab = { navigateToTab(it) },
                                        onClearDiaryDateFilter = { diaryFilterDateIso = null },
                                        onAddDiaryEntry = { dateIso ->
                                            editingDiaryEntry = null
                                            diaryEditorDateIso = dateIso
                                            showDiaryEditor = true
                                        },
                                        onOpenDiaryEntry = ::openDiaryEntry,
                                        onOpenAddEvent = { date -> openNewEventEditor(date) },
                                        onOpenAddCollegeEvent = { openNewEventEditor(state.todayIso, EventCategory.COLLEGE_EXAM) },
                                        onOpenEventDetail = ::openEventOrDiary,
                                        onOpenLecture = { lid, d -> openLectureTarget = lid to d },
                                        onAddReview = {
                                            editingReview = null
                                            reviewPrefillTitle = ""
                                            reviewPrefillCategory = ReviewCategory.EXAMS
                                            reviewSourceEventId = null
                                            reviewSourceFreestyleId = null
                                            showReviewEditor = true
                                        },
                                        onEditReview = { rev ->
                                            editingReview = rev
                                            showReviewEditor = true
                                        },
                                        onRateEpisode = rateEpisode,
                                        onAddEventForRange = ::openEventForRange,
                                        onOpenBytewisePlan = ::openBytewisePlan,
                                        onOpenBytewiseSession = { activeBytewiseSession = it },
                                        onOpenBytewiseReview = ::openBytewiseReview,
                                        showFreestyleCheckInOnHome = showFreestyleCheckInOnHome,
                                        onFreestyleCheckInConsumed = { showFreestyleCheckInOnHome = false },
                                        openSubjectId = openSubjectTargetId,
                                        onOpenSubjectConsumed = { openSubjectTargetId = null }
                                    )
                                }
                            }
                        }
                    } else {
                        Scaffold(
                            containerColor = Color.Transparent,
                            snackbarHost = { LumaSnackbarHost(snackbarHostState) },
                            bottomBar = {
                                LumaBottomNavigationBar(
                                    tabs = bottomTabs,
                                    currentTab = currentTab,
                                    compact = compactDock,
                                    collegeLabel = collegeLabel,
                                    onSelectTab = { navigateToTab(it) }
                                )
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        top = innerPadding.calculateTopPadding(),
                                        bottom = innerPadding.calculateBottomPadding()
                                    )
                            ) {
                                AnimatedLumaTabHost(
                                    currentTab = currentTab,
                                    reducedMotion = reducedMotion,
                                    state = state,
                                    calendarJumpDateIso = calendarJumpDateIso,
                                    diaryFilterDateIso = diaryFilterDateIso,
                                    viewModel = viewModel,
                                    onNavigateTab = { navigateToTab(it) },
                                    onClearDiaryDateFilter = { diaryFilterDateIso = null },
                                    onAddDiaryEntry = { dateIso ->
                                        editingDiaryEntry = null
                                        diaryEditorDateIso = dateIso
                                        showDiaryEditor = true
                                    },
                                    onOpenDiaryEntry = ::openDiaryEntry,
                                    onOpenAddEvent = { date -> openNewEventEditor(date) },
                                    onOpenAddCollegeEvent = { openNewEventEditor(state.todayIso, EventCategory.COLLEGE_EXAM) },
                                    onOpenEventDetail = ::openEventOrDiary,
                                    onOpenLecture = { lid, d -> openLectureTarget = lid to d },
                                    onAddReview = {
                                        editingReview = null
                                        reviewPrefillTitle = ""
                                        reviewPrefillCategory = ReviewCategory.EXAMS
                                        reviewSourceEventId = null
                                        reviewSourceFreestyleId = null
                                        showReviewEditor = true
                                    },
                                    onEditReview = { rev ->
                                        editingReview = rev
                                        showReviewEditor = true
                                    },
                                    onRateEpisode = rateEpisode,
                                    onAddEventForRange = ::openEventForRange,
                                    onOpenBytewisePlan = ::openBytewisePlan,
                                    onOpenBytewiseSession = { activeBytewiseSession = it },
                                    onOpenBytewiseReview = ::openBytewiseReview,
                                    showFreestyleCheckInOnHome = showFreestyleCheckInOnHome,
                                    onFreestyleCheckInConsumed = { showFreestyleCheckInOnHome = false },
                                    openSubjectId = openSubjectTargetId,
                                    onOpenSubjectConsumed = { openSubjectTargetId = null }
                                )
                            }
                        }
                    }
                }
            }

            // Event Detail Dialog
            viewingEvent?.let { evt ->
                val freshEvent = state.events.firstOrNull { it.id == evt.id } ?: evt
                val cat = EventCategory.fromNameOrDefault(freshEvent.category)
                EventDetailDialog(
                    event = freshEvent,
                    reminders = state.reminders.filter { it.eventId == freshEvent.id },
                    customColors = state.settings.customCategoryColors,
                    onDismiss = { viewingEvent = null },
                    onEdit = {
                        viewingEvent = null
                        openEditEventEditor(freshEvent)
                    },
                    onToggleComplete = {
                        viewModel.toggleEventComplete(freshEvent)
                        viewingEvent = null
                    },
                    onDelete = {
                        viewModel.deleteEvent(freshEvent.id)
                        viewingEvent = null
                    },
                    onWriteReview = if (cat.reviewable) {
                        {
                            viewingEvent = null
                            editingReview = null
                            reviewPrefillTitle = freshEvent.title
                            reviewPrefillCategory = mapEventCategoryToReview(cat)
                            reviewSourceEventId = freshEvent.id
                            reviewSourceFreestyleId = null
                            showReviewEditor = true
                        }
                    } else null
                )
            }

            // Event Create / Edit Dialog
            if (showEventEditor) {
                EventEditorDialog(
                    initialEvent = editingEvent,
                    initialDateIso = editingEventDateIso,
                    initialStartMinutes = editingEventStartMin,
                    initialEndMinutes = editingEventEndMin,
                    initialReminders = editingEventReminders,
                    categoryDefaults = state.reminders.filter { it.eventId == null },
                    customColors = state.settings.customCategoryColors,
                    subjects = state.activeSubjects,
                    activeSemesterId = state.activeSemester?.id,
                    series = viewModel.seriesList.collectAsState().value,
                    reviews = state.reviews,
                    onDismiss = { showEventEditor = false },
                    onSave = { evt, rules ->
                        viewModel.saveEvent(evt, rules)
                        showEventEditor = false
                    }
                )
            }

            // Diary Entry Reader / Editor Dialog
            if (showDiaryEditor) {
                DiaryEditorDialog(
                    initial = editingDiaryEntry,
                    initialDateIso = diaryEditorDateIso,
                    onDismiss = { showDiaryEditor = false },
                    onSave = { entry ->
                        viewModel.saveDiaryEntry(entry)
                        showDiaryEditor = false
                    },
                    onDelete = { id ->
                        viewModel.deleteDiaryEntry(id)
                        showDiaryEditor = false
                    }
                )
            }

            // Review Create / Edit Dialog
            if (showReviewEditor) {
                ReviewEditorDialog(
                    initial = editingReview,
                    series = viewModel.seriesList.collectAsState().value,
                    existingReviews = state.reviews,
                    prefillTitle = reviewPrefillTitle,
                    prefillCategory = reviewPrefillCategory,
                    prefillEpisodeRef = reviewPrefillEpisode,
                    sourceEventId = reviewSourceEventId,
                    sourceFreestyleId = reviewSourceFreestyleId,
                    onDismiss = {
                        showReviewEditor = false
                        reviewPrefillEpisode = ""
                    },
                    onSave = { rev ->
                        viewModel.saveReview(rev)
                        showReviewEditor = false
                        reviewPrefillEpisode = ""
                    }
                )
            }

            // Interactive Bytewise Session Planner, Alerts, Completion & Review Sheet
            activeBytewiseSession?.let { target ->
                val freshPlan = state.bytewise.plannedLectures.firstOrNull { it.planItemId == target.planItemId }
                val freshEventId = BytewiseSyncManager.eventIdForPlan(target.planItemId)
                val freshEvent = state.events.firstOrNull { it.id == freshEventId }
                val freshLink = state.bytewise.linkForPlan(target.planItemId)
                    ?: state.bytewise.linkForEvent(freshEventId)
                val freshDone = when {
                    freshPlan != null -> state.bytewise.isPlanCompleted(freshPlan) || (freshEvent?.isCompleted == true)
                    target.day > 0 -> (target.day in state.bytewise.activeCompletedDays) || (freshEvent?.isCompleted == true)
                    else -> freshEvent?.isCompleted ?: target.completed
                }
                val freshReview = state.reviews.firstOrNull {
                    it.id == freshLink?.linkedReviewId || it.sourceEventId == freshEventId
                }
                BytewiseSessionSheetDialog(
                    session = target.copy(completed = freshDone),
                    existingLink = freshLink,
                    existingReview = freshReview,
                    settings = state.settings,
                    todayIso = state.todayIso,
                    onDismiss = { activeBytewiseSession = null },
                    onSavePlan = { planItemId, day, sessionId, title, moduleName, topicName, phase, dayFocus,
                                   dateIso, startMin, endMin, remindBefore, useNotif, useFlashStart, useFlashEnd,
                                   soundEnabled, vibrateEnabled, alarmMode, alarmSoundUri, snoozeMin, isCompleted ->
                        viewModel.saveBytewiseSessionPlan(
                            planItemId = planItemId,
                            day = day,
                            sessionId = sessionId,
                            title = title,
                            moduleName = moduleName,
                            topicName = topicName,
                            phase = phase,
                            dayFocus = dayFocus,
                            dateIso = dateIso,
                            startTimeMinutes = startMin,
                            endTimeMinutes = endMin,
                            remindBeforeMinutes = remindBefore,
                            useNotification = useNotif,
                            useFlashStart = useFlashStart,
                            useFlashEnd = useFlashEnd,
                            soundEnabled = soundEnabled,
                            vibrateEnabled = vibrateEnabled,
                            alarmMode = alarmMode,
                            alarmSoundUri = alarmSoundUri,
                            snoozeMinutes = snoozeMin,
                            isCompleted = isCompleted
                        )
                    },
                    onToggleCompleted = { nextDone ->
                        viewModel.toggleBytewiseSessionCompleted(
                            planItemId = target.planItemId,
                            day = target.day,
                            sessionId = target.sessionId,
                            title = target.title,
                            moduleId = target.moduleId,
                            moduleName = target.moduleName,
                            topicId = target.topicId,
                            topicName = target.topicName,
                            phase = target.phase,
                            completed = nextDone
                        )
                    },
                    onOpenReview = { existing, prefillTitle, srcEventId ->
                        openBytewiseReview(existing, prefillTitle, srcEventId)
                    },
                    onOpenBytewiseApp = viewModel::openBytewiseApp
                )
            }

            // Post-Task / Post-Exam / Post-Bytewise / Post-Freestyle Review Offer Dialog
            state.pendingReviewPromptEvent?.let { evt ->
                val isExam = evt.category == EventCategory.COLLEGE_EXAM.name
                val isBytewise = evt.category == EventCategory.BYTEWISE.name || evt.id.startsWith("bw_plan_")
                val existingLinkedReview = state.reviews.firstOrNull { it.sourceEventId == evt.id }
                AlertDialog(
                    onDismissRequest = { viewModel.dismissReviewPrompts() },
                    shape = RoundedCornerShape(28.dp),
                    containerColor = MaterialTheme.colorScheme.surface,
                    title = {
                        Text(
                            when {
                                isExam -> "How was your exam?"
                                isBytewise -> "Review Bytewise Session?"
                                else -> "Write a Review?"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            when {
                                isExam -> "You completed \"${evt.title}\". Write an exam review to record difficulty, expected score, and takeaways?"
                                isBytewise -> "You completed \"${evt.title}\". Add understanding, difficulty, takeaways & notes? They sync with Bytewise automatically."
                                else -> "You completed \"${evt.title}\". Would you like to save a review for it?"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    confirmButton = {
                        LumaPrimaryButton(
                            text = when {
                                isExam -> "Review Exam"
                                isBytewise -> "Write Review & Notes"
                                else -> "Write Review"
                            },
                            onClick = {
                                viewModel.dismissReviewPrompts()
                                editingReview = existingLinkedReview
                                reviewPrefillTitle = evt.title
                                reviewPrefillCategory = mapEventCategoryToReview(EventCategory.fromNameOrDefault(evt.category))
                                reviewSourceEventId = evt.id
                                reviewSourceFreestyleId = null
                                showReviewEditor = true
                            }
                        )
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.dismissReviewPrompts() }) { Text("Not Now") }
                    }
                )
            }

            state.pendingReviewPromptFreestyle?.let { log ->
                val type = FreestyleActivityType.entries.firstOrNull { it.name == log.activityType }
                AlertDialog(
                    onDismissRequest = { viewModel.dismissReviewPrompts() },
                    shape = RoundedCornerShape(28.dp),
                    containerColor = MaterialTheme.colorScheme.surface,
                    title = {
                        Text(
                            "Review This Activity?",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            "You logged \"${log.title}\" in Freestyle mode. Want to add a review?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    confirmButton = {
                        LumaPrimaryButton(
                            text = "Write Review",
                            onClick = {
                                viewModel.dismissReviewPrompts()
                                editingReview = null
                                reviewPrefillTitle = log.title
                                reviewPrefillCategory = type?.suggestedReviewCategory ?: ReviewCategory.CUSTOM
                                reviewSourceEventId = null
                                reviewSourceFreestyleId = log.id
                                showReviewEditor = true
                            }
                        )
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.dismissReviewPrompts() }) { Text("Skip") }
                    }
                )
            }

            // Flash Interruption Panel
            state.flashEvent?.let { evt ->
                FlashInterruptionDialog(
                    event = evt,
                    customColors = state.settings.customCategoryColors,
                    onOpenTask = {
                        viewModel.dismissFlashEvent()
                        openEventOrDiary(evt)
                    },
                    onMarkCompleted = {
                        viewModel.toggleEventComplete(evt)
                        viewModel.dismissFlashEvent()
                    },
                    onMarkNotCompleted = {
                        viewModel.markEventNotCompleted(evt)
                        viewModel.dismissFlashEvent()
                    },
                    onSnooze = { viewModel.snoozeFlashEvent(evt) },
                    onDismiss = { viewModel.dismissFlashEvent() },
                    onPauseInterruptions = {
                        viewModel.updateNotificationSettings(flashEnabled = false)
                        viewModel.dismissFlashEvent()
                        viewModel.showMessage("Flash interruptions paused in Settings.")
                    }
                )
            }
        }
    }
}

@Composable
private fun LumaBottomNavigationBar(
    tabs: List<LumaTab>,
    currentTab: LumaTab,
    compact: Boolean = false,
    collegeLabel: String = "College",
    onSelectTab: (LumaTab) -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val horizontalMargin = if (compact) 8.dp else 14.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = horizontalMargin, vertical = 8.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
            border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.90f)),
            tonalElevation = 0.dp,
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val selected = currentTab == tab
                    val tabLabel = if (tab == LumaTab.COLLEGE) collegeLabel else tab.label
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        animationSpec = tween(if (reducedMotion) 0 else LumaMotion.SELECTION_MS),
                        label = "nav_pill"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(if (reducedMotion) 0 else LumaMotion.SELECTION_MS),
                        label = "nav_tint"
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .lumaPressScale(interaction, LumaMotion.PRESS_DOCK)
                            .clip(RoundedCornerShape(16.dp))
                            .background(pillColor)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectTab(tab) }
                            )
                            .padding(vertical = 7.dp, horizontal = 1.dp)
                            .testTag("nav_tab_${tab.routeKey}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tabLabel,
                            tint = contentColor,
                            modifier = Modifier.size(if (compact) 19.dp else 20.dp)
                        )
                        Text(
                            text = tabLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = if (compact) 8.5.sp else 9.5.sp,
                                lineHeight = 11.sp,
                                letterSpacing = if (compact) (-0.2).sp else 0.sp
                            ),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LumaSnackbarHost(hostState: SnackbarHostState) {
    SnackbarHost(hostState = hostState) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
            actionColor = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun AnimatedLumaTabHost(
    currentTab: LumaTab,
    reducedMotion: Boolean,
    state: LumaUiState,
    calendarJumpDateIso: String?,
    diaryFilterDateIso: String?,
    viewModel: LumaViewModel,
    onNavigateTab: (LumaTab) -> Unit,
    onClearDiaryDateFilter: () -> Unit,
    onAddDiaryEntry: (String) -> Unit,
    onOpenDiaryEntry: (DiaryEntryEntity) -> Unit,
    onOpenAddEvent: (String) -> Unit,
    onOpenAddCollegeEvent: () -> Unit,
    onOpenEventDetail: (CalendarEventEntity) -> Unit,
    onOpenLecture: (String, String) -> Unit,
    onAddReview: () -> Unit,
    onEditReview: (ReviewEntity) -> Unit,
    onRateEpisode: (String, String, String) -> Unit,
    onAddEventForRange: (String, Int, Int) -> Unit,
    onOpenBytewisePlan: (BytewisePlannedLectureEntity) -> Unit,
    onOpenBytewiseSession: (BytewiseSessionSheetData) -> Unit,
    onOpenBytewiseReview: (ReviewEntity?, String, String?) -> Unit,
    showFreestyleCheckInOnHome: Boolean,
    onFreestyleCheckInConsumed: () -> Unit,
    openSubjectId: String? = null,
    onOpenSubjectConsumed: () -> Unit = {}
) {
    AnimatedContent(
        targetState = currentTab,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                fadeIn(tween(LumaMotion.TAB_ENTER_MS, easing = LumaMotion.EasingGentle)) togetherWith
                    fadeOut(tween(LumaMotion.TAB_EXIT_MS))
            }
        },
        label = "luma_tab_transition"
    ) { tab ->
        LumaTabContent(
            currentTab = tab,
            state = state,
            calendarJumpDateIso = calendarJumpDateIso,
            diaryFilterDateIso = diaryFilterDateIso,
            viewModel = viewModel,
            onNavigateTab = onNavigateTab,
            onClearDiaryDateFilter = onClearDiaryDateFilter,
            onAddDiaryEntry = onAddDiaryEntry,
            onOpenDiaryEntry = onOpenDiaryEntry,
            onOpenAddEvent = onOpenAddEvent,
            onOpenAddCollegeEvent = onOpenAddCollegeEvent,
            onOpenEventDetail = onOpenEventDetail,
            onOpenLecture = onOpenLecture,
            onAddReview = onAddReview,
            onEditReview = onEditReview,
            onRateEpisode = onRateEpisode,
            onAddEventForRange = onAddEventForRange,
            onOpenBytewisePlan = onOpenBytewisePlan,
            onOpenBytewiseSession = onOpenBytewiseSession,
            onOpenBytewiseReview = onOpenBytewiseReview,
            showFreestyleCheckInOnHome = showFreestyleCheckInOnHome,
            onFreestyleCheckInConsumed = onFreestyleCheckInConsumed,
            openSubjectId = openSubjectId,
            onOpenSubjectConsumed = onOpenSubjectConsumed
        )
    }
}

@Composable
private fun LumaTabContent(
    currentTab: LumaTab,
    state: LumaUiState,
    calendarJumpDateIso: String?,
    diaryFilterDateIso: String?,
    viewModel: LumaViewModel,
    onNavigateTab: (LumaTab) -> Unit,
    onClearDiaryDateFilter: () -> Unit,
    onAddDiaryEntry: (String) -> Unit,
    onOpenDiaryEntry: (DiaryEntryEntity) -> Unit,
    onOpenAddEvent: (String) -> Unit,
    onOpenAddCollegeEvent: () -> Unit,
    onOpenEventDetail: (CalendarEventEntity) -> Unit,
    onOpenLecture: (String, String) -> Unit,
    onAddReview: () -> Unit,
    onEditReview: (ReviewEntity) -> Unit,
    onRateEpisode: (String, String, String) -> Unit,
    onAddEventForRange: (String, Int, Int) -> Unit,
    onOpenBytewisePlan: (BytewisePlannedLectureEntity) -> Unit,
    onOpenBytewiseSession: (BytewiseSessionSheetData) -> Unit,
    onOpenBytewiseReview: (ReviewEntity?, String, String?) -> Unit,
    showFreestyleCheckInOnHome: Boolean,
    onFreestyleCheckInConsumed: () -> Unit,
    openSubjectId: String? = null,
    onOpenSubjectConsumed: () -> Unit = {}
) {
    if ((currentTab == LumaTab.DIARY || currentTab == LumaTab.REVIEWS) && AppLockManager.isSectionLocked()) {
        SectionLockScreen(sectionName = if (currentTab == LumaTab.DIARY) "Diary" else "Reviews")
        return
    }

    when (currentTab) {
        LumaTab.HOME -> HomeScreen(
            state = state,
            onWakeUp = viewModel::wakeUp,
            onAddSleep = viewModel::addSleep,
            onAddEventClick = { onOpenAddEvent(state.todayIso) },
            onOpenEvent = onOpenEventDetail,
            onToggleEvent = viewModel::toggleEventComplete,
            onOpenLecture = onOpenLecture,
            onOpenCalendar = { onNavigateTab(LumaTab.CALENDAR) },
            onOpenSettings = { onNavigateTab(LumaTab.SETTINGS) },
            onOpenBytewise = { onNavigateTab(LumaTab.BYTEWISE) },
            onOpenBytewiseApp = viewModel::openBytewiseApp,
            onOpenBytewisePlan = onOpenBytewisePlan,
            onSetFreestyleState = viewModel::setFreestyleState,
            onLogFreestyle = viewModel::logFreestyleSplits,
            freestyleClock = viewModel.freestyleClock.collectAsState().value,
            onFreestyleStart = viewModel::freestyleStart,
            onFreestylePause = viewModel::freestylePause,
            onFreestyleStop = viewModel::freestyleStop,
            onDeleteFreestyle = viewModel::deleteFreestyleLog,
            openFreestyleCheckIn = showFreestyleCheckInOnHome,
            onFreestyleCheckInConsumed = onFreestyleCheckInConsumed
        )

        LumaTab.CALENDAR -> CalendarScreen(
            state = state,
            initialSelectedDateIso = calendarJumpDateIso,
            onAddEventForDate = onOpenAddEvent,
            onAddEventForRange = onAddEventForRange,
            onOpenEvent = onOpenEventDetail,
            onRescheduleEvent = viewModel::rescheduleEventTime,
            onQuickCreateEvent = viewModel::quickCreateEvent,
            onOpenLecture = onOpenLecture,
            onOpenDiaryEntry = onOpenDiaryEntry,
            onAddDiaryEntry = onAddDiaryEntry,
            onOpenBytewiseApp = viewModel::openBytewiseApp,
            onOpenBytewisePlan = onOpenBytewisePlan
        )

        LumaTab.COLLEGE -> CollegeScreen(
            state = state,
            onSaveSemester = viewModel::saveSemester,
            onSwitchSemester = viewModel::switchSemester,
            onArchiveSemester = viewModel::archiveSemester,
            onSaveSubject = viewModel::saveSubject,
            onDeleteSubject = viewModel::deleteSubject,
            onSaveLecture = viewModel::saveLecture,
            onDeleteLecture = viewModel::deleteLecture,
            onOpenLecture = onOpenLecture,
            onAddCollegeEvent = onOpenAddCollegeEvent,
            onOpenEvent = onOpenEventDetail,
            onConfirmImport = viewModel::confirmCollegeImport,
            chapters = viewModel.subjectChapters.collectAsStateWithLifecycle().value,
            materials = viewModel.chapterMaterials.collectAsStateWithLifecycle().value,
            questions = viewModel.subjectQuestions.collectAsStateWithLifecycle().value,
            revisionSessions = viewModel.revisionSessions.collectAsStateWithLifecycle().value,
            examPlans = viewModel.examPlans.collectAsStateWithLifecycle().value,
            examPlanItems = viewModel.examPlanItems.collectAsStateWithLifecycle().value,
            onUpdateManualAttendance = viewModel::updateSubjectManualAttendance,
            onQuickAdjustAttendance = viewModel::quickAdjustSubjectAttendance,
            onSaveChapter = viewModel::saveSubjectChapter,
            onToggleChapterRevised = viewModel::toggleChapterRevised,
            onDeleteChapter = viewModel::deleteSubjectChapter,
            onSaveMaterial = viewModel::saveChapterMaterial,
            onSaveMaterials = viewModel::saveChapterMaterials,
            onDeleteMaterial = viewModel::deleteChapterMaterial,
            onSaveQuestion = viewModel::saveSubjectQuestion,
            onImportQuestionBank = viewModel::importQuestionBank,
            onDeleteQuestion = viewModel::deleteSubjectQuestion,
            onLogRevisionSession = viewModel::logRevisionSession,
            onSaveExamPlan = viewModel::saveExamPlan,
            onDeleteExamPlan = viewModel::deleteExamPlan,
            onSaveExamPlanItem = viewModel::saveExamPlanItem,
            onSaveExamPlanItems = viewModel::saveExamPlanItems,
            onDeleteExamPlanItem = viewModel::deleteExamPlanItem,
            onSetAllExamPlanItemsChecked = viewModel::setAllExamPlanItemsChecked,
            openSubjectId = openSubjectId,
            onOpenSubjectConsumed = onOpenSubjectConsumed,
            onShowMessage = viewModel::showMessage
        )

        LumaTab.DIARY -> DiaryTabWithPowerLock(
            state = state,
            filterDateIso = diaryFilterDateIso,
            onClearDateFilter = onClearDiaryDateFilter,
            onAddEntry = onAddDiaryEntry,
            onOpenEntry = onOpenDiaryEntry,
            onDeleteEntry = viewModel::deleteDiaryEntry
        )

        LumaTab.ALARM -> AlarmScreen(
            use24HourTime = state.settings.use24HourTime,
            weekStartsMonday = state.settings.weekStartsMonday
        )

        LumaTab.BYTEWISE -> BytewiseScreen(
            state = state,
            onOpenBytewiseApp = viewModel::openBytewiseApp,
            onSyncNow = viewModel::syncBytewiseNow,
            onOpenSession = onOpenBytewiseSession,
            onToggleSessionCompleted = { planItemId, day, sessionId, title, moduleId, moduleName, topicId, topicName, phase, completed ->
                viewModel.toggleBytewiseSessionCompleted(
                    planItemId = planItemId,
                    day = day,
                    sessionId = sessionId,
                    title = title,
                    moduleId = moduleId,
                    moduleName = moduleName,
                    topicId = topicId,
                    topicName = topicName,
                    phase = phase,
                    completed = completed
                )
            },
            onOpenSessionReview = { existing, title, srcEventId ->
                onOpenBytewiseReview(existing, title, srcEventId)
            }
        )

        LumaTab.REVIEWS -> ReviewsScreen(
            state = state,
            onAddReview = onAddReview,
            onEditReview = onEditReview,
            onDeleteReview = viewModel::deleteReview,
            series = viewModel.seriesList.collectAsState().value,
            onAddSeries = viewModel::saveSeries,
            onRateEpisode = onRateEpisode,
            onDeleteSeries = viewModel::deleteSeries,
            onImportMedia = viewModel::importMedia,
            personalTopLists = viewModel.personalTopLists.collectAsStateWithLifecycle().value,
            personalTopListItems = viewModel.personalTopListItems.collectAsStateWithLifecycle().value,
            onSaveTopList = viewModel::savePersonalTopList,
            onDeleteTopList = viewModel::deletePersonalTopList,
            onSaveTopListItem = viewModel::savePersonalTopListItem,
            onDeleteTopListItem = viewModel::deletePersonalTopListItem,
            onReorderTopListItems = viewModel::reorderPersonalTopListItems
        )

        LumaTab.SETTINGS -> SettingsScreen(
            state = state,
            onBack = { onNavigateTab(LumaTab.HOME) },
            onSetThemeMode = viewModel::setThemeMode,
            onStartSleep = viewModel::startSleep,
            onSetAccent = viewModel::setAccentPreset,
            onSetFontScale = viewModel::setFontScalePreset,
            onSetFontScaleMultiplier = viewModel::setFontScaleMultiplier,
            onSetAutoFontScaling = viewModel::setAutoFontScaling,
            onSetFontStyle = viewModel::setFontStyle,
            onSetColorMix = viewModel::setColorMix,
            onSetReducedMotion = viewModel::setReducedMotionOverride,
            onSetCategoryColor = viewModel::setCategoryColor,
            onResetCategoryColors = viewModel::resetCategoryColors,
            onUpdateMascot = viewModel::updateMascotSettings,
            onUpdateNotifications = viewModel::updateNotificationSettings,
            onUpdateCalendarTime = viewModel::updateCalendarTimeSettings,
            onUpdateModuleSettings = viewModel::updateModuleSettings,
            onUpdateWidgetSettings = viewModel::updateWidgetSettings,
            onRefreshWidgets = viewModel::refreshAllWidgets,
            onTestFlash = viewModel::triggerTestFlash,
            onSaveDefaultReminder = viewModel::saveDefaultReminder,
            onDeleteReminderRule = viewModel::deleteReminderRule,
            onOpenBytewise = viewModel::openBytewiseApp,
            onSyncBytewise = viewModel::syncBytewiseNow,
            onUpdateBytewiseDefaults = { autoSched, startMin, durMin, useEst, remindBefore, useNotif, flashStart, flashEnd, sound, vib, mode, toneUri, snooze ->
                viewModel.updateBytewiseSessionDefaults(
                    autoSchedulePlanned = autoSched,
                    defaultStartMinutes = startMin,
                    defaultDurationMinutes = durMin,
                    useEstimatedDuration = useEst,
                    remindBeforeMinutes = remindBefore,
                    useNotification = useNotif,
                    useFlashStart = flashStart,
                    useFlashEnd = flashEnd,
                    soundEnabled = sound,
                    vibrateEnabled = vib,
                    alarmMode = mode,
                    alarmToneUri = toneUri,
                    snoozeMinutes = snooze
                )
            },
            onApplyBytewiseDefaultsToUpcoming = viewModel::applyBytewiseDefaultsToUpcoming,
            onExportBackup = viewModel::exportBackupJson,
            onRestoreBackup = viewModel::restoreBackupJson,
            onRunIntegrityCheck = viewModel::runIntegrityCheck,
            onDismissIntegrity = viewModel::dismissIntegrityReport,
            onShowMessage = viewModel::showMessage,
            onCustomizationChanged = viewModel::onCustomizationChanged
        )
    }
}

private fun mapEventCategoryToReview(category: EventCategory): ReviewCategory = when (category) {
    EventCategory.COLLEGE_EXAM -> ReviewCategory.EXAMS
    EventCategory.MOVIE -> ReviewCategory.MOVIES
    EventCategory.SERIES -> ReviewCategory.SERIES
    EventCategory.BOOK, EventCategory.READING -> ReviewCategory.BOOKS
    EventCategory.COLLEGE_LECTURE -> ReviewCategory.LECTURES
    EventCategory.PROJECT -> ReviewCategory.PROJECTS
    EventCategory.BYTEWISE -> ReviewCategory.BYTEWISE
    else -> ReviewCategory.CUSTOM
}

/** Diary tab: hides Power entries until the Power PIN is entered, and shows the unlock banner. */
@Composable
private fun DiaryTabWithPowerLock(
    state: LumaUiState,
    filterDateIso: String?,
    onClearDateFilter: () -> Unit,
    onAddEntry: (String) -> Unit,
    onOpenEntry: (DiaryEntryEntity) -> Unit,
    onDeleteEntry: (String) -> Unit
) {
    val hiddenPower = if (AppLockManager.powerUnlocked.value) 0 else state.diaryEntries.count { it.category == "POWER" }
    val sectionOpen = !AppLockManager.isSectionLocked()
    val powerOpen = AppLockManager.powerUnlocked.value
    LaunchedEffect(AppLockManager.pendingDiaryId.value, sectionOpen, powerOpen) {
        val pendingId = AppLockManager.pendingDiaryId.value ?: return@LaunchedEffect
        val entry = state.diaryEntries.firstOrNull { it.id == pendingId }
        if (entry == null) {
            AppLockManager.pendingDiaryId.value = null
            return@LaunchedEffect
        }
        if (!AppLockManager.isEntryLocked(entry)) {
            AppLockManager.pendingDiaryId.value = null
            onOpenEntry(entry)
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        DiaryScreen(
            state = state.copy(diaryEntries = AppLockManager.visibleDiary(state.diaryEntries)),
            filterDateIso = filterDateIso,
            onClearDateFilter = onClearDateFilter,
            onAddEntry = onAddEntry,
            onOpenEntry = onOpenEntry,
            onDeleteEntry = onDeleteEntry
        )
        if (hiddenPower > 0) {
            PowerLockBanner(
                hiddenCount = hiddenPower,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}