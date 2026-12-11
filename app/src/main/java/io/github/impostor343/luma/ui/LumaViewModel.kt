package io.github.impostor343.luma.ui
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.domain.SleepStore
import io.github.impostor343.luma.scoring.SleepRecord
import io.github.impostor343.luma.scoring.LumaScoring
import io.github.impostor343.luma.scoring.LumaScoringInput
import io.github.impostor343.luma.scoring.MonthWrap
import io.github.impostor343.luma.domain.FreestyleClock
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId
import java.time.Instant
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChangedBy
import io.github.impostor343.luma.data.db.MascotDailyStateEntity
import io.github.impostor343.luma.domain.MascotMoodInput
import io.github.impostor343.luma.domain.ExamMood

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.impostor343.luma.LumaApplication
import io.github.impostor343.luma.data.LumaRepository
import io.github.impostor343.luma.data.db.*
import io.github.impostor343.luma.data.model.*
import io.github.impostor343.luma.data.prefs.UserSettings
import io.github.impostor343.luma.domain.*
import io.github.impostor343.luma.reminders.ReminderScheduler
import io.github.impostor343.luma.sync.BytewiseCurriculumCatalog
import io.github.impostor343.luma.sync.BytewiseModuleCatalog
import io.github.impostor343.luma.sync.BytewiseSessionCatalog
import io.github.impostor343.luma.sync.BytewiseSyncAuth
import io.github.impostor343.luma.sync.BytewiseTopicCatalog
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

data class BytewiseModuleProgressItem(
    val module: BytewiseModuleCatalog,
    val completedSessions: Int,
    val totalSessions: Int,
    val percent: Float,
    val topics: List<BytewiseTopicProgressItem>
)

data class BytewiseTopicProgressItem(
    val topic: BytewiseTopicCatalog,
    val completedSessions: Int,
    val totalSessions: Int,
    val percent: Float
)

data class BytewiseOverviewState(
    val totalSessions: Int = 1179,
    val completedSessions: Int = 0,
    val overallPercent: Float = 0f,
    val nextSession: BytewiseSessionCatalog? = null,
    val currentModule: BytewiseModuleCatalog? = null,
    val currentTopic: BytewiseTopicCatalog? = null,
    val moduleProgress: List<BytewiseModuleProgressItem> = emptyList(),
    val recentCompletions: List<BytewiseCompletionEntity> = emptyList(),
    val allCompletions: List<BytewiseCompletionEntity> = emptyList(),
    val plannedLectures: List<BytewisePlannedLectureEntity> = emptyList(),
    val activeCompletedDays: Set<Int> = emptySet(),
    val activeCompletedSessionIds: Set<String> = emptySet(),
    val plansUpdatedAt: String = "",
    val plansReason: String = "",
    val plansModuleCount: Int = 0,
    val bytewiseInstalled: Boolean = false,
    val bytewiseTrusted: Boolean = false,
    val connectionStatus: String = "Not checked",
    val lastSyncAt: String = "",
    val pendingOutboxCount: Long = 0L,
    val sourceEpoch: String = "",
    val lastError: String = "",
    val sessionLinksByPlanId: Map<String, BytewiseSessionLinkEntity> = emptyMap(),
    val sessionLinksByEventId: Map<String, BytewiseSessionLinkEntity> = emptyMap(),
    val pendingLumaOutboundCount: Int = 0
) {
    fun isPlanCompleted(plan: BytewisePlannedLectureEntity): Boolean =
        io.github.impostor343.luma.sync.BytewisePlansParser.isCompleted(
            plan = plan,
            activeCompletedDays = activeCompletedDays,
            activeCompletedSessionIds = activeCompletedSessionIds
        )

    fun plannedForDate(dateIso: String): List<BytewisePlannedLectureEntity> =
        plannedLectures.filter { it.scheduledDate == dateIso }

    fun linkForPlan(planItemId: String): BytewiseSessionLinkEntity? = sessionLinksByPlanId[planItemId]

    fun linkForEvent(eventId: String): BytewiseSessionLinkEntity? = sessionLinksByEventId[eventId]

    val plannedCompletedCount: Int
        get() = plannedLectures.count { isPlanCompleted(it) }
}

/** One part of a freestyle session, e.g. 30 min Learning plus 60 min Social Media. */
data class FreestyleSplit(val type: FreestyleActivityType, val title: String, val minutes: Int)

data class LumaUiState(
    val todayIso: String = LocalDate.now(LumaTime.zone()).toString(),
    val settings: UserSettings = UserSettings(),
    val events: List<CalendarEventEntity> = emptyList(),
    val reminders: List<ReminderRuleEntity> = emptyList(),
    val dailyMoods: Map<String, MascotExpression> = emptyMap(),
    val freestyleLogs: List<FreestyleLogEntity> = emptyList(),
    val semesters: List<SemesterEntity> = emptyList(),
    val activeSemester: SemesterEntity? = null,
    val activeSubjects: List<SubjectEntity> = emptyList(),
    val activeLectures: List<TimetableLectureEntity> = emptyList(),
    val activeAttendance: List<AttendanceRecordEntity> = emptyList(),
    val attendanceHistory: List<AttendanceHistoryEntity> = emptyList(),
    val overallAttendance: AttendanceSummary = AttendanceCalculator.calculate(emptyList(), 70),
    val subjectAttendances: List<SubjectAttendanceSummary> = emptyList(),
    val reviews: List<ReviewEntity> = emptyList(),
    val diaryEntries: List<DiaryEntryEntity> = emptyList(),
    val mascotExpression: MascotExpression = MascotExpression.HAPPY,
    val upcomingDeadlinesCount: Int = 0,
    val dailyProgressPercent: Int = 0,
    val monthlyProgressPercent: Int = 0,
    val bytewise: BytewiseOverviewState = BytewiseOverviewState(),
    val snackbarMessage: String? = null,
    val pendingReviewPromptEvent: CalendarEventEntity? = null,
    val pendingReviewPromptFreestyle: FreestyleLogEntity? = null,
    val flashEvent: CalendarEventEntity? = null,
    val integrityReport: DataIntegrityReport? = null,
    val monthlyWraps: List<MonthWrap> = emptyList(),
    val sleepActive: Boolean = false,
    val sleepStartMs: Long = 0L,
    val wakeUpByDate: Map<String, Long> = emptyMap()
)

class LumaViewModel(application: Application) : AndroidViewModel(application) {
    private val repo: LumaRepository = (application as LumaApplication).repository
    private val catalog: BytewiseCurriculumCatalog = repo.bytewiseCatalog

    private val _snackbar = MutableStateFlow<String?>(null)
    private val _reviewPromptEvent = MutableStateFlow<CalendarEventEntity?>(null)
    private val _reviewPromptFreestyle = MutableStateFlow<FreestyleLogEntity?>(null)
    private val _flashEvent = MutableStateFlow<CalendarEventEntity?>(null)
    private val _integrityReport = MutableStateFlow<DataIntegrityReport?>(null)

    private val coreDataFlow = combine(
        repo.prefs.settingsFlow,
        repo.eventsFlow,
        repo.remindersFlow,
        repo.freestyleLogsFlow,
        combine(repo.reviewsFlow, repo.diaryEntriesFlow) { reviews, diary -> reviews to diary }
    ) { settings, events, reminders, freestyle, reviewsAndDiary ->
        CoreData(settings, events, reminders, freestyle, reviewsAndDiary.first, reviewsAndDiary.second)
    }

    private val collegeDataFlow = combine(
        repo.semestersFlow,
        repo.subjectsFlow,
        repo.lecturesFlow,
        repo.attendanceFlow,
        repo.attendanceHistoryFlow
    ) { semesters, subjects, lectures, attendance, history ->
        CollegeData(semesters, subjects, lectures, attendance, history)
    }

    private val bytewiseDataFlow = combine(
        repo.bytewiseCompletionsFlow,
        repo.bytewisePlannedLecturesFlow,
        repo.bytewiseSyncMetaFlow,
        repo.bytewiseSessionLinksFlow,
        repo.bytewiseOutboundEventsFlow
    ) { completions, planned, meta, links, outbound ->
        buildBytewiseOverview(completions, planned, meta, links, outbound)
    }

    private val uiOverlaysFlow = combine(
        _snackbar,
        _reviewPromptEvent,
        _reviewPromptFreestyle,
        _flashEvent,
        _integrityReport
    ) { snack, revEvt, revFree, flash, integrity ->
        UiOverlays(snack, revEvt, revFree, flash, integrity)
    }

    private val sleepStore = SleepStore(application)
    private val _sleepRecords = MutableStateFlow(sleepStore.load())

    private val overlaysAndSleepFlow = combine(uiOverlaysFlow, _sleepRecords) { overlays, sleeps ->
        overlays to sleeps
    }

    /** Settings switch. Sleep mode is locked on until Wake up is pressed on Home. */
    fun startSleep() {
        sleepStore.start(System.currentTimeMillis())
        _sleepRecords.value = sleepStore.load()
        LumaWidgetUpdater.refreshAll(getApplication())
    }

    /** Activity log: add a past sleep. It gives the head start for its hours. */
    fun addSleep(startMs: Long, wakeMs: Long): Boolean {
        val saved = sleepStore.addRecord(startMs, wakeMs, System.currentTimeMillis())
        if (saved) {
            _sleepRecords.value = sleepStore.load()
            LumaWidgetUpdater.refreshAll(getApplication())
        }
        return saved
    }

    /** Home Wake up button: ends sleep and starts the day. */
    fun wakeUp() {
        sleepStore.wake(System.currentTimeMillis())
        _sleepRecords.value = sleepStore.load()
        LumaWidgetUpdater.refreshAll(getApplication())
    }

    val uiState: StateFlow<LumaUiState> = combine(
        coreDataFlow,
        collegeDataFlow,
        bytewiseDataFlow,
        overlaysAndSleepFlow,
        repo.mascotAlarmFlow
    ) { core, college, bytewise, (overlays, sleepRecords), _ ->
        val activeSleep = sleepRecords.firstOrNull { it.wakeMs == null }
        val today = LocalDate.now(LumaTime.zone())
        val todayIso = today.toString()
        val deadlineHorizon = today.plusDays(14).toString()

        val activeSem = college.semesters.firstOrNull { it.isActive && !it.isArchived }
            ?: college.semesters.firstOrNull { !it.isArchived }

        val activeSubjects = if (activeSem != null) {
            college.subjects.filter { it.semesterId == activeSem.id }
        } else emptyList()

        val activeLectures = if (activeSem != null) {
            college.lectures.filter { it.semesterId == activeSem.id }
        } else emptyList()

        val activeAttendance = if (activeSem != null) {
            college.attendance.filter { it.semesterId == activeSem.id }
        } else emptyList()

        val threshold = activeSem?.attendanceThresholdPercent ?: 70
        val overallAtt = AttendanceCalculator.calculateOverall(activeSubjects, activeAttendance, threshold, todayIso)
        val subjectAtt = AttendanceCalculator.calculateBySubject(activeSubjects, activeAttendance, threshold, todayIso)

        val todayEvents = core.events.filter {
            it.dateIso == todayIso && LumaScoringInput.countsForProgress(it.category)
        }
        val completedToday = todayEvents.count { it.isCompleted }

        val overdueDeadlines = core.events.count {
            !it.isCompleted && isDeadlineEvent(it) && it.dateIso < todayIso
        }
        val upcomingDeadlines = core.events.count {
            !it.isCompleted && isDeadlineEvent(it) && it.dateIso in todayIso..deadlineHorizon
        }
        val totalDeadlinesBadge = overdueDeadlines + upcomingDeadlines

        // Scoring (LumaScoring): 10:00 to 23:00 in blocks. Day % = average of block %.
        val scoringZone = LumaTime.zone()
        val nowMinuteNow = ProductivityInputBuilder.nowMinuteOfDay()
        val scoringDay = LumaScoringInput.dayScore(
            todayIso, todayIso, nowMinuteNow, core.events, core.freestyle, bytewise.allCompletions, scoringZone, sleepRecords,
            plannedLectures = bytewise.plannedLectures
        )
        val dailyPct = scoringDay?.percent ?: 0
        val monthlyWraps: List<MonthWrap> = LumaScoringInput.allMonths(
            todayIso, nowMinuteNow, core.events, core.freestyle, bytewise.allCompletions, scoringZone, sleepRecords,
            plannedLectures = bytewise.plannedLectures
        )
        val monthScore = monthlyWraps.firstOrNull()?.percent

        val examInfo = ExamMood.evaluate(core.events, todayIso, nowMinuteNow)
        val nextExamDays = examInfo.daysToNextExam

        val mascotResult = LumaScoring.mascot(
            sleepMinutes = LumaScoringInput.sleepMinutes(sleepRecords, System.currentTimeMillis()),
            dayPercent = scoringDay?.percent,
            monthPercent = monthScore,
            overdueDeadlines = core.events.count { !it.isCompleted && isDeadlineEvent(it) && it.dateIso < todayIso },
            daysToExam = nextExamDays,
            examDayActive = examInfo.examDayActive
        )
        val mascotExpr = if (core.settings.mascotAutoExpression) {
            LumaScoring.expressionFor(mascotResult.face)
        } else {
            core.settings.mascotManualExpression
        }

        LumaUiState(
            todayIso = todayIso,
            settings = core.settings,
            events = core.events,
            reminders = core.reminders,
            freestyleLogs = core.freestyle,
            semesters = college.semesters,
            activeSemester = activeSem,
            activeSubjects = activeSubjects,
            activeLectures = activeLectures,
            activeAttendance = activeAttendance,
            attendanceHistory = college.history.filter { activeSem == null || it.semesterId == activeSem.id },
            overallAttendance = overallAtt,
            subjectAttendances = subjectAtt,
            reviews = core.reviews,
            diaryEntries = core.diaryEntries,
            mascotExpression = mascotExpr,
            dailyMoods = LumaScoringInput.dailyFaces(
                todayIso, nowMinuteNow, core.events, core.freestyle, bytewise.allCompletions, scoringZone, sleepRecords,
                plannedLectures = bytewise.plannedLectures
            ).mapValues { LumaScoring.expressionFor(it.value) },
            upcomingDeadlinesCount = totalDeadlinesBadge,
            dailyProgressPercent = dailyPct,
            monthlyProgressPercent = monthScore ?: 0,
            bytewise = bytewise,
            snackbarMessage = overlays.snackbar,
            pendingReviewPromptEvent = overlays.reviewPromptEvent,
            pendingReviewPromptFreestyle = overlays.reviewPromptFreestyle,
            flashEvent = overlays.flashEvent,
            integrityReport = overlays.integrityReport,
            monthlyWraps = monthlyWraps,
            sleepActive = activeSleep != null,
            sleepStartMs = activeSleep?.startMs ?: 0L,
            wakeUpByDate = LumaScoringInput.wakeUpTimes(sleepRecords, scoringZone)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LumaUiState()
    )


    private fun isDeadlineEvent(e: CalendarEventEntity): Boolean =
        e.isDeadline ||
            e.category == EventCategory.DEADLINE.name ||
            e.category == EventCategory.ASSIGNMENT.name ||
            e.category == EventCategory.COLLEGE_EXAM.name

    private fun buildBytewiseOverview(
        completions: List<BytewiseCompletionEntity>,
        plannedLectures: List<BytewisePlannedLectureEntity>,
        metaList: List<BytewiseSyncMetaEntity>,
        sessionLinks: List<BytewiseSessionLinkEntity>,
        outboundEvents: List<BytewiseOutboundEventEntity>
    ): BytewiseOverviewState {
        val meta = metaList.associate { it.key to it.value }
        val activeCompletions = completions.filter { it.isActive }
        val activeDays = activeCompletions.map { it.day }.toSet()
        val activeSessionIds = activeCompletions.mapNotNull { it.sessionId.ifBlank { null } }.toSet()
        val totalSessions = catalog.meta.totalSessions.coerceAtLeast(1)
        val completedCount = activeDays.size.coerceAtMost(totalSessions)
        val overallPct = completedCount.toFloat() / totalSessions.toFloat()

        val sessionsByModule = catalog.sessions.groupBy { it.moduleId }
        val sessionsByTopic = catalog.sessions.groupBy { it.topicId }
        val topicsByModule = catalog.topics.groupBy { it.moduleId }

        val moduleItems = catalog.modules.map { mod ->
            val modSessions = sessionsByModule[mod.id].orEmpty()
            val modTotal = modSessions.size.coerceAtLeast(mod.days).coerceAtLeast(1)
            val modDone = modSessions.count { it.day in activeDays }
            val topicItems = topicsByModule[mod.id].orEmpty().map { topic ->
                val tSessions = sessionsByTopic[topic.id].orEmpty()
                val tTotal = tSessions.size.coerceAtLeast(topic.days.size).coerceAtLeast(1)
                val tDone = tSessions.count { it.day in activeDays }
                BytewiseTopicProgressItem(
                    topic = topic,
                    completedSessions = tDone,
                    totalSessions = tTotal,
                    percent = (tDone.toFloat() / tTotal.toFloat()).coerceIn(0f, 1f)
                )
            }
            BytewiseModuleProgressItem(
                module = mod,
                completedSessions = modDone,
                totalSessions = modTotal,
                percent = (modDone.toFloat() / modTotal.toFloat()).coerceIn(0f, 1f),
                topics = topicItems
            )
        }

        val nextSession = catalog.sessions.firstOrNull { it.day !in activeDays } ?: catalog.sessions.lastOrNull()
        val currentMod = nextSession?.let { ns -> catalog.modules.firstOrNull { it.id == ns.moduleId } }
        val currentTopic = nextSession?.let { ns -> catalog.topics.firstOrNull { it.id == ns.topicId } }

        val appCtx = getApplication<Application>()
        val installed = BytewiseSyncAuth.isBytewiseInstalled(appCtx)
        val trusted = if (installed) BytewiseSyncAuth.isTrustedBytewiseInstalled(appCtx) else false

        val sortedPlanned = plannedLectures.sortedWith(
            compareBy<BytewisePlannedLectureEntity> { it.scheduledDate }
                .thenBy { it.orderInDay }
                .thenBy { it.day }
                .thenBy { it.planItemId }
        )
        val plansModuleCount = meta["plans_module_count"]?.toIntOrNull()
            ?: sortedPlanned.mapNotNull { it.moduleId.ifBlank { null } }.distinct().size

        return BytewiseOverviewState(
            totalSessions = totalSessions,
            completedSessions = completedCount,
            overallPercent = overallPct,
            nextSession = nextSession,
            currentModule = currentMod,
            currentTopic = currentTopic,
            moduleProgress = moduleItems,
            recentCompletions = completions.take(25),
            allCompletions = completions,
            plannedLectures = sortedPlanned,
            activeCompletedDays = activeDays,
            activeCompletedSessionIds = activeSessionIds,
            plansUpdatedAt = meta["plans_updated_at"].orEmpty(),
            plansReason = meta["plans_reason"].orEmpty(),
            plansModuleCount = plansModuleCount,
            bytewiseInstalled = installed,
            bytewiseTrusted = trusted,
            connectionStatus = meta["connection_status"] ?: if (installed) "Ready to sync" else "Bytewise not installed",
            lastSyncAt = meta["last_sync_at"].orEmpty(),
            pendingOutboxCount = meta["pending_outbox_count"]?.toLongOrNull() ?: 0L,
            sourceEpoch = meta["source_epoch"].orEmpty(),
            lastError = meta["last_error"].orEmpty(),
            sessionLinksByPlanId = sessionLinks.associateBy { it.planItemId },
            sessionLinksByEventId = sessionLinks.associateBy { it.calendarEventId },
            pendingLumaOutboundCount = outboundEvents.count { !it.syncedToBytewise }
        )
    }

    fun clearSnackbar() {
        _snackbar.value = null
    }

    fun showMessage(msg: String) {
        _snackbar.value = msg
    }

    fun triggerFlashForEventId(eventId: String) {
        viewModelScope.launch {
            val evt = repo.db.calendarEventDao().getById(eventId)
            if (evt != null) _flashEvent.value = evt
        }
    }

    fun dismissFlashEvent() {
        _flashEvent.value = null
    }

    fun snoozeFlashEvent(event: CalendarEventEntity) {
        val link = uiState.value.bytewise.linkForEvent(event.id)
        val snoozeMin = link?.snoozeMinutes?.takeIf { it > 0 }
            ?: io.github.impostor343.luma.domain.SnoozePolicy.DEFAULT_SNOOZE_MINUTES
        val nowMin = ProductivityInputBuilder.nowMinuteOfDay()
        val isEndCheck = event.endTimeMinutes != null && nowMin >= event.endTimeMinutes
        _flashEvent.value = null
        viewModelScope.launch {
            val latest = repo.db.calendarEventDao().getById(event.id) ?: event
            val updated = io.github.impostor343.luma.domain.SnoozePolicy.applySnoozeToEvent(latest, snoozeMin)
            repo.db.calendarEventDao().upsert(updated)
            val existingLink = repo.db.bytewiseSyncDao().getSessionLinkByEventId(updated.id)
            if (existingLink != null && updated.startTimeMinutes != null) {
                val newEnd = updated.endTimeMinutes ?: (updated.startTimeMinutes + existingLink.durationLimitMinutes)
                repo.db.bytewiseSyncDao().upsertSessionLink(
                    existingLink.copy(
                        startTimeMinutes = updated.startTimeMinutes,
                        endTimeMinutes = newEnd,
                        updatedAt = updated.updatedAt
                    )
                )
            }
            val rules = repo.db.reminderRuleDao().getForEvent(updated.id)
            val ctx = getApplication<android.app.Application>()
            ReminderScheduler.cancelForEvent(ctx, updated.id, rules)
            if (isEndCheck) {
                ReminderScheduler.scheduleTaskEndSnooze(
                    context = ctx,
                    eventId = updated.id,
                    title = updated.title,
                    category = updated.category,
                    minutes = snoozeMin,
                    scheduledDateIso = updated.dateIso,
                    scheduledStartMin = updated.startTimeMinutes ?: -1,
                    scheduledEndMin = updated.endTimeMinutes ?: -1
                )
            } else {
                ReminderScheduler.scheduleForEvent(
                    context = ctx,
                    event = updated,
                    rules = rules,
                    useFlashEnd = existingLink?.useFlashEnd ?: true,
                    snoozeMinutes = snoozeMin
                )
            }
            io.github.impostor343.luma.widgets.LumaWidgetUpdater.refreshAll(ctx)
            showMessage("Snoozed \"${updated.title}\" +${snoozeMin}m (-2 pts).")
        }
    }

    fun dismissReviewPrompts() {
        _reviewPromptEvent.value = null
        _reviewPromptFreestyle.value = null
    }

    // --- Calendar Events & Multi-Reminders ---
    fun saveEvent(event: CalendarEventEntity, reminders: List<ReminderRuleEntity>) {
        viewModelScope.launch {
            repo.saveEventWithReminders(event, reminders)
            showMessage("Saved \"${event.title}\".")
        }
    }

    fun quickCreateEvent(
        title: String,
        category: EventCategory,
        dateIso: String,
        startMinutes: Int,
        endMinutes: Int
    ) {
        viewModelScope.launch {
            val eventId = java.util.UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val event = CalendarEventEntity(
                id = eventId,
                title = title.trim().ifBlank { category.label },
                category = category.name,
                dateIso = dateIso,
                startTimeMinutes = startMinutes,
                endTimeMinutes = endMinutes,
                isDeadline = category == EventCategory.DEADLINE || category == EventCategory.ASSIGNMENT || category == EventCategory.COLLEGE_EXAM,
                createdAt = now,
                updatedAt = now
            )
            val defaults = repo.getDefaultRemindersForCategory(category)
            val boundRules = defaults.map { rule ->
                rule.copy(
                    id = java.util.UUID.randomUUID().toString(),
                    eventId = eventId
                )
            }
            repo.saveEventWithReminders(event, boundRules)
            showMessage("Added \"${event.title}\".")
        }
    }

    fun rescheduleEventTime(eventId: String, startMinutes: Int, endMinutes: Int) {
        viewModelScope.launch {
            repo.rescheduleEventTime(eventId, startMinutes, endMinutes)
            showMessage("Updated schedule time.")
        }
    }

    /** Opens the post-task review prompt for a task the user confirmed as done from the end-time check. */
    fun openReviewForEvent(eventId: String) {
        viewModelScope.launch {
            repo.db.calendarEventDao().getById(eventId)?.let { _reviewPromptEvent.value = it }
        }
    }

    fun toggleEventComplete(event: CalendarEventEntity) {
        viewModelScope.launch {
            val nextDone = !event.isCompleted
            repo.toggleEventCompleted(event, nextDone)
            if (nextDone && uiState.value.settings.postTaskReviewPrompts && EventCategory.fromNameOrDefault(event.category).reviewable) {
                _reviewPromptEvent.value = event
            }
        }
    }

    fun markEventNotCompleted(event: CalendarEventEntity) {
        viewModelScope.launch {
            repo.toggleEventCompleted(event, false)
            val isBw = event.category == EventCategory.BYTEWISE.name || event.id.startsWith("bw_plan_")
            if (isBw) {
                repo.recordBytewiseMissedForEvent(event.id)
                showMessage("Marked \"${event.title}\" not completed (-5 pts).")
            } else {
                showMessage("Marked \"${event.title}\" as not completed.")
            }
        }
    }

    fun deleteEvent(eventId: String) {
        viewModelScope.launch {
            repo.deleteEvent(eventId)
            showMessage("Event deleted. Linked reviews remain saved.")
        }
    }

    fun saveDefaultReminder(rule: ReminderRuleEntity) {
        viewModelScope.launch {
            repo.upsertDefaultReminderRule(rule)
            showMessage("Reminder rule saved.")
        }
    }

    fun deleteReminderRule(ruleId: String) {
        viewModelScope.launch {
            repo.deleteReminderRule(ruleId)
        }
    }

    suspend fun getDefaultRemindersForCategory(category: EventCategory): List<ReminderRuleEntity> =
        repo.getDefaultRemindersForCategory(category)

    // --- Freestyle Mode ---
    fun setFreestyleState(state: FreestyleState) {
        viewModelScope.launch {
            repo.prefs.setFreestyleState(state)
            when (state) {
                FreestyleState.ON -> {
                    if (uiState.value.settings.freestyleHourlyCheckIn) {
                        ReminderScheduler.scheduleFreestyleCheckIn(getApplication())
                    } else {
                        ReminderScheduler.cancelFreestyleCheckIn(getApplication())
                    }
                }
                FreestyleState.PAUSE, FreestyleState.OFF -> ReminderScheduler.cancelFreestyleCheckIn(getApplication())
            }
        }
    }

    val seriesList: StateFlow<List<SeriesEntity>> =
        repo.seriesFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveSeries(series: SeriesEntity) {
        viewModelScope.launch { repo.upsertSeries(series) }
    }

    fun deleteSeries(id: String) {
        viewModelScope.launch { repo.deleteSeries(id) }
    }

    // Freestyle clock: START begins or resumes, PAUSE freezes, STOP ends and records.
    private val clockPrefs = application.getSharedPreferences("freestyle_timer", android.content.Context.MODE_PRIVATE)
    private val _clock = MutableStateFlow(
        FreestyleClock(
            sessionStartMs = clockPrefs.getLong("session_start", 0L),
            accumulatedMs = clockPrefs.getLong("accumulated_ms", 0L),
            runningSinceMs = clockPrefs.getLong("running_since", 0L)
        )
    )
    val freestyleClock: StateFlow<FreestyleClock> = _clock

    private fun saveClock(c: FreestyleClock) {
        clockPrefs.edit()
            .putLong("session_start", c.sessionStartMs)
            .putLong("accumulated_ms", c.accumulatedMs)
            .putLong("running_since", c.runningSinceMs)
            .apply()
        _clock.value = c
    }

    /** START: begins a session, or resumes a paused one. The hourly check-in runs while ON. */
    fun freestyleStart() {
        val now = System.currentTimeMillis()
        val c = _clock.value
        val next = when {
            !c.isActive -> FreestyleClock(sessionStartMs = now, accumulatedMs = 0L, runningSinceMs = now)
            !c.isRunning -> c.copy(runningSinceMs = now)
            else -> c
        }
        saveClock(next)
        setFreestyleState(FreestyleState.ON)
    }

    /** PAUSE: freezes the clock and stops the hourly check-in until START is pressed again. */
    fun freestylePause() {
        val now = System.currentTimeMillis()
        val c = _clock.value
        val next = if (c.isRunning) c.copy(accumulatedMs = c.elapsedMs(now), runningSinceMs = 0L) else c
        saveClock(next)
        setFreestyleState(FreestyleState.PAUSE)
    }

    /**
     * STOP: saves the session using the minutes typed for each category, then ends the clock.
     * Any length is allowed, including under an hour. Categories run one after another from
     * the session's start.
     */
    fun freestyleStop(splits: List<FreestyleSplit>) {
        val start = _clock.value.sessionStartMs
        saveClock(FreestyleClock())
        setFreestyleState(FreestyleState.OFF)
        if (start == 0L || splits.isEmpty()) return
        viewModelScope.launch {
            val today = Instant.ofEpochMilli(start).atZone(LumaTime.zone()).toLocalDate().toString()
            var cursor = start
            var firstLog: FreestyleLogEntity? = null
            splits.forEach { split ->
                val mins = split.minutes.coerceAtLeast(1)
                val end = cursor + mins * 60_000L
                val log = FreestyleLogEntity(
                    id = "free_${UUID.randomUUID().toString().take(8)}",
                    activityType = split.type.name,
                    title = split.title.ifBlank { split.type.label },
                    startedAt = cursor,
                    endedAt = end,
                    durationMinutes = mins,
                    dateIso = today
                )
                repo.addFreestyleLog(log)
                if (firstLog == null) firstLog = log
                cursor = end
            }
            if (uiState.value.settings.postTaskReviewPrompts) {
                _reviewPromptFreestyle.value = firstLog
            }
        }
    }

    /** Saves each category as its own freestyle log, so every category syncs to its own counts and reviews. */
    fun logFreestyleSplits(splits: List<FreestyleSplit>, notes: String) {
        if (splits.isEmpty()) return
        viewModelScope.launch {
            val today = LocalDate.now(LumaTime.zone()).toString()
            val totalMs = splits.sumOf { it.minutes.coerceAtLeast(1) } * 60_000L
            var cursor = System.currentTimeMillis() - totalMs
            var firstLog: FreestyleLogEntity? = null
            splits.forEach { split ->
                val mins = split.minutes.coerceAtLeast(1)
                val start = cursor
                val end = cursor + mins * 60_000L
                val log = FreestyleLogEntity(
                    id = "free_${UUID.randomUUID().toString().take(8)}",
                    activityType = split.type.name,
                    title = split.title.ifBlank { split.type.label },
                    notes = notes,
                    startedAt = start,
                    endedAt = end,
                    durationMinutes = mins,
                    dateIso = today
                )
                repo.addFreestyleLog(log)
                if (firstLog == null) firstLog = log
                cursor = end
            }
            // Review prompt opens for the first category; every category can still be reviewed later.
            if (uiState.value.settings.postTaskReviewPrompts) {
                _reviewPromptFreestyle.value = firstLog
            }
        }
    }

    fun deleteFreestyleLog(id: String) {
        viewModelScope.launch { repo.deleteFreestyleLog(id) }
    }

    // --- College Semesters, Subjects, Timetable, Attendance ---
    fun saveSemester(semester: SemesterEntity, makeActive: Boolean = false) {
        viewModelScope.launch {
            repo.upsertSemester(semester, makeActive)
            showMessage("Saved ${semester.name}.")
        }
    }

    fun switchSemester(semesterId: String) {
        viewModelScope.launch {
            repo.switchActiveSemester(semesterId)
        }
    }

    fun archiveSemester(semester: SemesterEntity, archived: Boolean) {
        viewModelScope.launch {
            repo.archiveSemester(semester, archived)
            showMessage(if (archived) "${semester.name} archived." else "${semester.name} restored.")
        }
    }

    fun saveSubject(subject: SubjectEntity) {
        viewModelScope.launch {
            repo.upsertSubject(subject)
            showMessage("Saved subject ${subject.name}.")
        }
    }

    fun deleteSubject(id: String) {
        viewModelScope.launch { repo.deleteSubject(id) }
    }

    fun saveLecture(lecture: TimetableLectureEntity) {
        viewModelScope.launch {
            repo.upsertLecture(lecture)
            showMessage("Timetable lecture saved.")
        }
    }

    fun deleteLecture(id: String) {
        viewModelScope.launch { repo.deleteLecture(id) }
    }

    fun markAttendance(
        semesterId: String,
        subjectId: String,
        lectureId: String,
        dateIso: String,
        status: AttendanceStatus,
        reason: String = ""
    ) {
        viewModelScope.launch {
            repo.markAttendance(semesterId, subjectId, lectureId, dateIso, status, reason)
            showMessage("Attendance updated: ${status.label}.")
        }
    }

    fun confirmCollegeImport(payload: ImportedSemesterPayload, targetSemester: SemesterEntity?) {
        viewModelScope.launch {
            val (subs, lecs, evts) = repo.applyCollegeImport(payload, targetSemester)
            showMessage("Imported $subs subject(s), $lecs lecture(s), and $evts academic event(s).")
        }
    }

    // --- Reviews ---
    fun saveReview(review: ReviewEntity) {
        viewModelScope.launch {
            repo.saveReview(review)
            showMessage("Review saved.")
        }
    }

    fun importMedia(payload: io.github.impostor343.luma.ui.screens.reviews.ImportedMediaPayload) {
        viewModelScope.launch {
            repo.importMedia(payload.series, payload.reviews)
            showMessage(
                if (payload.series.isEmpty()) "Imported ${payload.reviews.size} movie(s)."
                else "Imported ${payload.series.size} series and ${payload.reviews.size} movie/episode record(s)."
            )
        }
    }

    fun deleteReview(id: String) {
        viewModelScope.launch {
            repo.deleteReview(id)
            showMessage("Review deleted.")
        }
    }

    // --- Diary ---
    fun saveDiaryEntry(entry: DiaryEntryEntity) {
        viewModelScope.launch {
            repo.saveDiaryEntry(entry)
            showMessage("Diary entry saved & synced to Calendar.")
        }
    }

    fun deleteDiaryEntry(id: String) {
        viewModelScope.launch {
            repo.deleteDiaryEntry(id)
            showMessage("Diary entry deleted.")
        }
    }

    // --- Bytewise Offline Two-Way Sync, Scheduling & App Switching ---
    fun syncBytewiseNow() {
        viewModelScope.launch {
            val res = repo.syncBytewiseNow()
            showMessage(res.message)
        }
    }

    fun openBytewiseApp() {
        val opened = repo.openBytewiseApp()
        if (!opened) {
            showMessage("Bytewise is not installed on this device yet. Install the separate Bytewise APK to switch directly.")
        }
    }

    fun saveBytewiseSessionPlan(
        planItemId: String,
        day: Int,
        sessionId: String,
        title: String,
        moduleName: String,
        topicName: String,
        phase: String,
        dayFocus: String,
        dateIso: String,
        startTimeMinutes: Int,
        endTimeMinutes: Int,
        remindBeforeMinutes: Int,
        useNotification: Boolean,
        useFlashStart: Boolean,
        useFlashEnd: Boolean,
        soundEnabled: Boolean,
        vibrateEnabled: Boolean,
        alarmMode: String,
        alarmSoundUri: String?,
        snoozeMinutes: Int,
        isCompleted: Boolean
    ) {
        viewModelScope.launch {
            repo.saveBytewiseSessionPlan(
                planItemId = planItemId,
                day = day,
                sessionId = sessionId,
                title = title,
                moduleName = moduleName,
                topicName = topicName,
                phase = phase,
                dayFocus = dayFocus,
                dateIso = dateIso,
                startTimeMinutes = startTimeMinutes,
                endTimeMinutes = endTimeMinutes,
                remindBeforeMinutes = remindBeforeMinutes,
                useNotification = useNotification,
                useFlashStart = useFlashStart,
                useFlashEnd = useFlashEnd,
                soundEnabled = soundEnabled,
                vibrateEnabled = vibrateEnabled,
                alarmMode = alarmMode,
                alarmSoundUri = alarmSoundUri,
                snoozeMinutes = snoozeMinutes,
                isCompleted = isCompleted
            )
            showMessage("Bytewise session schedule & alerts saved.")
        }
    }

    fun toggleBytewiseSessionCompleted(
        planItemId: String,
        day: Int,
        sessionId: String,
        title: String,
        moduleId: String = "",
        moduleName: String = "",
        topicId: String = "",
        topicName: String = "",
        phase: String = "",
        completed: Boolean
    ) {
        viewModelScope.launch {
            repo.setBytewiseSessionCompleted(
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
            showMessage(
                if (completed) "Completed Bytewise session (+points) & synced."
                else "Marked Bytewise session incomplete."
            )
            if (completed && uiState.value.settings.postTaskReviewPrompts) {
                val eventId = io.github.impostor343.luma.sync.BytewiseSyncManager.eventIdForPlan(planItemId)
                val linked = repo.db.calendarEventDao().getById(eventId)
                val promptEvent = linked ?: CalendarEventEntity(
                    id = eventId,
                    title = if (day > 0 && !title.startsWith("Day $day")) "Day $day: $title" else title,
                    description = listOf(moduleName, topicName).filter { it.isNotBlank() }.joinToString(" • "),
                    category = EventCategory.BYTEWISE.name,
                    dateIso = uiState.value.todayIso,
                    isCompleted = true
                )
                _reviewPromptEvent.value = promptEvent
            }
        }
    }

    fun updateBytewiseSessionDefaults(
        autoSchedulePlanned: Boolean? = null,
        defaultStartMinutes: Int? = null,
        defaultDurationMinutes: Int? = null,
        useEstimatedDuration: Boolean? = null,
        remindBeforeMinutes: Int? = null,
        useNotification: Boolean? = null,
        useFlashStart: Boolean? = null,
        useFlashEnd: Boolean? = null,
        soundEnabled: Boolean? = null,
        vibrateEnabled: Boolean? = null,
        alarmMode: String? = null,
        alarmToneUri: String? = null,
        snoozeMinutes: Int? = null
    ) = viewModelScope.launch {
        repo.prefs.updateBytewiseSessionDefaults(
            autoSchedulePlanned = autoSchedulePlanned,
            defaultStartMinutes = defaultStartMinutes,
            defaultDurationMinutes = defaultDurationMinutes,
            useEstimatedDuration = useEstimatedDuration,
            remindBeforeMinutes = remindBeforeMinutes,
            useNotification = useNotification,
            useFlashStart = useFlashStart,
            useFlashEnd = useFlashEnd,
            soundEnabled = soundEnabled,
            vibrateEnabled = vibrateEnabled,
            alarmMode = alarmMode,
            alarmToneUri = alarmToneUri,
            snoozeMinutes = snoozeMinutes
        )
    }

    fun applyBytewiseDefaultsToUpcoming() = viewModelScope.launch {
        repo.applyBytewiseDefaultsToUpcoming()
        showMessage("Applied Bytewise defaults to upcoming uncustomized sessions.")
    }

    // --- Settings & Backup ---
    /** Called after Customize saves lines, points, names or mascot percentages. */
    fun onCustomizationChanged() = viewModelScope.launch { repo.prefs.bumpCustomRevision() }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repo.prefs.setThemeMode(mode) }
    fun setAccentPreset(preset: AccentPreset) = viewModelScope.launch { repo.prefs.setAccentPreset(preset) }
    fun setFontScalePreset(preset: FontScalePreset) = viewModelScope.launch { repo.prefs.setFontScalePreset(preset) }
    fun setFontScaleMultiplier(multiplier: Float) = viewModelScope.launch { repo.prefs.setFontScaleMultiplier(multiplier) }
    fun setAutoFontScaling(enabled: Boolean) = viewModelScope.launch { repo.prefs.setAutoFontScaling(enabled) }
    fun setFontStyle(preset: FontStylePreset) = viewModelScope.launch { repo.prefs.setFontStylePreset(preset) }
    fun setColorMix(preset: ColorMixPreset) = viewModelScope.launch { repo.prefs.setColorMixPreset(preset) }
    fun setReducedMotionOverride(enabled: Boolean) = viewModelScope.launch { repo.prefs.setReducedMotionOverride(enabled) }
    fun setCategoryColor(category: EventCategory, hex: String) = viewModelScope.launch {
        repo.prefs.setCategoryColor(category, hex)
        LumaWidgetUpdater.refreshAll(getApplication())
    }
    fun resetCategoryColors() = viewModelScope.launch {
        repo.prefs.resetCategoryColors()
        LumaWidgetUpdater.refreshAll(getApplication())
    }

    fun updateCalendarTimeSettings(
        use24HourTime: Boolean? = null,
        weekStartsMonday: Boolean? = null,
        dayTimelineStartHour: Int? = null,
        dayTimelineEndHour: Int? = null
    ) = viewModelScope.launch {
        repo.prefs.updateCalendarTimeSettings(use24HourTime, weekStartsMonday, dayTimelineStartHour, dayTimelineEndHour)
        LumaWidgetUpdater.refreshAll(getApplication())
    }

    fun updateModuleSettings(
        showCollegeTab: Boolean? = null,
        collegeCustomLabel: String? = null,
        freestyleHourlyCheckIn: Boolean? = null,
        diaryCalendarMarkers: Boolean? = null,
        postTaskReviewPrompts: Boolean? = null
    ) = viewModelScope.launch {
        repo.prefs.updateModuleSettings(
            showCollegeTab, collegeCustomLabel, freestyleHourlyCheckIn, diaryCalendarMarkers, postTaskReviewPrompts
        )
        if (freestyleHourlyCheckIn == false) {
            ReminderScheduler.cancelFreestyleCheckIn(getApplication())
        } else if (freestyleHourlyCheckIn == true && uiState.value.settings.freestyleState == FreestyleState.ON) {
            ReminderScheduler.scheduleFreestyleCheckIn(getApplication())
        }
    }

    fun updateWidgetSettings(
        mascotDeadlineDays: Int? = null,
        mascotIncludeExams: Boolean? = null,
        mascotTapAction: String? = null,
        calendarShowEvents: Boolean? = null,
        calendarHideCompleted: Boolean? = null,
        calendarMaxChips: Int? = null,
        agendaDefaultSection: String? = null,
        agendaShowAttendanceBanner: Boolean? = null,
        agendaShowLectures: Boolean? = null,
        agendaShowCollegeEvents: Boolean? = null,
        agendaShowPersonalEvents: Boolean? = null,
        agendaShowCompleted: Boolean? = null,
        agendaHorizonDays: Int? = null,
        agendaMaxItems: Int? = null
    ) = viewModelScope.launch {
        repo.prefs.updateWidgetSettings(
            mascotDeadlineDays, mascotIncludeExams, mascotTapAction,
            calendarShowEvents, calendarHideCompleted, calendarMaxChips,
            agendaDefaultSection, agendaShowAttendanceBanner, agendaShowLectures,
            agendaShowCollegeEvents, agendaShowPersonalEvents, agendaShowCompleted,
            agendaHorizonDays, agendaMaxItems
        )
        LumaWidgetUpdater.refreshAll(getApplication())
    }

    fun refreshAllWidgets() {
        LumaWidgetUpdater.refreshAll(getApplication())
        showMessage("All home-screen widgets refreshed.")
    }

    fun triggerTestFlash() {
        val todayIso = LocalDate.now(LumaTime.zone()).toString()
        val nowMin = ProductivityInputBuilder.nowMinuteOfDay()
        _flashEvent.value = CalendarEventEntity(
            id = "test_flash_preview",
            title = "Flash Interruption Preview",
            description = "This is how Luma's flash reminder panel appears when a scheduled task triggers.",
            dateIso = todayIso,
            startTimeMinutes = nowMin,
            endTimeMinutes = (nowMin + 30).coerceAtMost(1439),
            category = EventCategory.PERSONAL_TASK.name,
            isCompleted = false,
            isDeadline = false
        )
    }

    fun updateMascotSettings(
        widgetEnabled: Boolean? = null,
        showDeadlineNumber: Boolean? = null,
        autoExpression: Boolean? = null,
        manualExpression: MascotExpression? = null
    ) = viewModelScope.launch {
        repo.prefs.updateMascotSettings(widgetEnabled, showDeadlineNumber, autoExpression, manualExpression)
        LumaWidgetUpdater.refreshAll(getApplication())
    }

    fun updateNotificationSettings(
        flashEnabled: Boolean? = null,
        respectScreenOff: Boolean? = null,
        soundEnabled: Boolean? = null,
        vibrateEnabled: Boolean? = null,
        quietEnabled: Boolean? = null,
        quietStartHour: Int? = null,
        quietEndHour: Int? = null
    ) = viewModelScope.launch {
        repo.prefs.updateNotificationSettings(
            flashEnabled, respectScreenOff, soundEnabled, vibrateEnabled, quietEnabled, quietStartHour, quietEndHour
        )
    }

    suspend fun exportBackupJson(): String = repo.exportBackupJson()

    fun restoreBackupJson(rawJson: String) {
        viewModelScope.launch {
            repo.restoreBackupJson(rawJson)
                .onSuccess { count -> showMessage("Restored $count local records safely.") }
                .onFailure { err -> showMessage("Restore failed: ${err.message}") }
        }
    }

    fun runIntegrityCheck() {
        viewModelScope.launch {
            _integrityReport.value = repo.runDataIntegrityCheck()
        }
    }

    fun dismissIntegrityReport() {
        _integrityReport.value = null
    }

    // --- Study Vault (Chapters, PDFs/Materials, Question Bank, Revision Sessions) ---
    val subjectChapters: StateFlow<List<SubjectChapterEntity>> = repo.subjectChaptersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val chapterMaterials: StateFlow<List<ChapterMaterialEntity>> = repo.chapterMaterialsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val subjectQuestions: StateFlow<List<SubjectQuestionEntity>> = repo.subjectQuestionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val revisionSessions: StateFlow<List<RevisionSessionEntity>> = repo.revisionSessionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun updateSubjectManualAttendance(
        subject: SubjectEntity,
        manualAttended: Int,
        manualAbsent: Int,
        manualOverride: Boolean
    ) {
        viewModelScope.launch {
            repo.updateSubjectManualAttendance(subject, manualAttended, manualAbsent, manualOverride)
            showMessage("Updated attendance for ${subject.name}.")
        }
    }

    fun quickAdjustSubjectAttendance(subject: SubjectEntity, attendedDelta: Int, absentDelta: Int) {
        viewModelScope.launch {
            val nextAtt = (subject.manualAttended + attendedDelta).coerceAtLeast(0)
            val nextAbs = (subject.manualAbsent + absentDelta).coerceAtLeast(0)
            repo.updateSubjectManualAttendance(subject, nextAtt, nextAbs, subject.manualOverride)
        }
    }

    fun saveSubjectChapter(chapter: SubjectChapterEntity) {
        viewModelScope.launch {
            repo.saveSubjectChapter(chapter)
            showMessage("Saved chapter \"${chapter.title}\".")
        }
    }

    fun toggleChapterRevised(chapter: SubjectChapterEntity) {
        viewModelScope.launch {
            val nextRevised = !chapter.isRevised
            repo.saveSubjectChapter(
                chapter.copy(
                    isRevised = nextRevised,
                    isCompleted = if (nextRevised) true else chapter.isCompleted,
                    revisionCount = if (nextRevised) chapter.revisionCount + 1 else chapter.revisionCount,
                    lastRevisedAt = if (nextRevised) System.currentTimeMillis() else chapter.lastRevisedAt
                )
            )
        }
    }

    fun deleteSubjectChapter(chapterId: String) {
        viewModelScope.launch {
            repo.deleteSubjectChapter(chapterId)
            showMessage("Chapter deleted.")
        }
    }

    fun saveChapterMaterial(material: ChapterMaterialEntity) {
        viewModelScope.launch {
            repo.saveChapterMaterial(material)
            showMessage("Saved material \"${material.title}\".")
        }
    }

    fun saveChapterMaterials(materials: List<ChapterMaterialEntity>) {
        if (materials.isEmpty()) return
        viewModelScope.launch {
            repo.saveChapterMaterials(materials)
            val count = materials.size
            showMessage(if (count == 1) "Uploaded \"${materials.first().title}\"." else "Uploaded $count PDFs.")
        }
    }

    fun deleteChapterMaterial(materialId: String) {
        viewModelScope.launch {
            repo.deleteChapterMaterial(materialId)
            showMessage("Material removed.")
        }
    }

    fun saveSubjectQuestion(question: SubjectQuestionEntity) {
        viewModelScope.launch {
            repo.saveSubjectQuestion(question)
            showMessage("Saved question to Question Bank.")
        }
    }

    fun importQuestionBank(
        newChapters: List<SubjectChapterEntity>,
        questions: List<SubjectQuestionEntity>
    ) {
        if (newChapters.isEmpty() && questions.isEmpty()) return
        viewModelScope.launch {
            repo.importQuestionBank(newChapters, questions)
            val chapPart = if (newChapters.isNotEmpty()) " across ${newChapters.size} new chapter${if (newChapters.size == 1) "" else "s"}" else ""
            showMessage("Imported ${questions.size} question${if (questions.size == 1) "" else "s"}$chapPart.")
        }
    }

    fun deleteSubjectQuestion(questionId: String) {
        viewModelScope.launch {
            repo.deleteSubjectQuestion(questionId)
            showMessage("Question deleted.")
        }
    }

    fun logRevisionSession(
        subjectId: String?,
        examEventId: String?,
        chapterId: String?,
        durationMinutes: Int,
        sessionTitle: String
    ) {
        viewModelScope.launch {
            val todayIso = LocalDate.now(LumaTime.zone()).toString()
            repo.logRevisionSession(
                subjectId = subjectId,
                examEventId = examEventId,
                chapterId = chapterId,
                durationMinutes = durationMinutes,
                dateIso = todayIso,
                alsoLogFreestyleStudy = true,
                sessionTitle = sessionTitle
            )
            showMessage("Logged ${durationMinutes}m revision session!")
        }
    }

    // --- Personal Top Lists (Reviews) ---
    val personalTopLists: StateFlow<List<PersonalTopListEntity>> = repo.personalTopListsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val personalTopListItems: StateFlow<List<PersonalTopListItemEntity>> = repo.personalTopListItemsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun savePersonalTopList(list: PersonalTopListEntity) {
        viewModelScope.launch {
            repo.savePersonalTopList(list)
            showMessage("Saved list \"${list.title}\".")
        }
    }

    fun deletePersonalTopList(listId: String) {
        viewModelScope.launch {
            repo.deletePersonalTopList(listId)
            showMessage("Top list deleted.")
        }
    }

    fun savePersonalTopListItem(item: PersonalTopListItemEntity) {
        viewModelScope.launch {
            repo.savePersonalTopListItem(item)
        }
    }

    fun deletePersonalTopListItem(itemId: String) {
        viewModelScope.launch {
            repo.deletePersonalTopListItem(itemId)
        }
    }

    fun reorderPersonalTopListItems(listId: String, orderedIds: List<String>) {
        viewModelScope.launch {
            repo.reorderPersonalTopListItems(listId, orderedIds)
        }
    }

    // --- Exam Planner (Chapters & Practice/Revision Topics Checklist) ---
    val examPlans: StateFlow<List<ExamPlanEntity>> = repo.examPlansFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val examPlanItems: StateFlow<List<ExamPlanItemEntity>> = repo.examPlanItemsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveExamPlan(plan: ExamPlanEntity, initialItems: List<ExamPlanItemEntity>? = null) {
        viewModelScope.launch {
            repo.saveExamPlan(plan, initialItems)
            showMessage("Saved exam plan \"${plan.title}\".")
        }
    }

    fun deleteExamPlan(planId: String) {
        viewModelScope.launch {
            repo.deleteExamPlan(planId)
            showMessage("Exam plan deleted.")
        }
    }

    fun saveExamPlanItem(item: ExamPlanItemEntity) {
        viewModelScope.launch {
            repo.saveExamPlanItem(item)
        }
    }

    fun saveExamPlanItems(items: List<ExamPlanItemEntity>) {
        viewModelScope.launch {
            repo.saveExamPlanItems(items)
            showMessage("Added ${items.size} item(s) to exam plan.")
        }
    }

    fun deleteExamPlanItem(itemId: String) {
        viewModelScope.launch {
            repo.deleteExamPlanItem(itemId)
        }
    }

    fun setAllExamPlanItemsChecked(planId: String, checked: Boolean) {
        viewModelScope.launch {
            repo.setAllExamPlanItemsChecked(planId, checked)
        }
    }
}

private data class CoreData(
    val settings: UserSettings,
    val events: List<CalendarEventEntity>,
    val reminders: List<ReminderRuleEntity>,
    val freestyle: List<FreestyleLogEntity>,
    val reviews: List<ReviewEntity>,
    val diaryEntries: List<DiaryEntryEntity>
)

private data class CollegeData(
    val semesters: List<SemesterEntity>,
    val subjects: List<SubjectEntity>,
    val lectures: List<TimetableLectureEntity>,
    val attendance: List<AttendanceRecordEntity>,
    val history: List<AttendanceHistoryEntity>
)

private data class UiOverlays(
    val snackbar: String?,
    val reviewPromptEvent: CalendarEventEntity?,
    val reviewPromptFreestyle: FreestyleLogEntity?,
    val flashEvent: CalendarEventEntity?,
    val integrityReport: DataIntegrityReport?
)
