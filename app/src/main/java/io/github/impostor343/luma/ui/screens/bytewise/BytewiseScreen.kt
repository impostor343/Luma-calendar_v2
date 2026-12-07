package io.github.impostor343.luma.ui.screens.bytewise

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.sync.BytewiseSyncManager
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.categoryColor
import java.util.Locale

/**
 * Interactive Bytewise learning workspace inside Luma.
 * Sessions act as first-class scheduled Luma items with time planning, reminders,
 * flash interruptions, points (+30/hr, -5 missed), reviews/notes, and two-way offline sync.
 */
@Composable
fun BytewiseScreen(
    state: LumaUiState,
    onOpenBytewiseApp: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenSession: (BytewiseSessionSheetData) -> Unit = {},
    onToggleSessionCompleted: (
        planItemId: String,
        day: Int,
        sessionId: String,
        title: String,
        moduleId: String,
        moduleName: String,
        topicId: String,
        topicName: String,
        phase: String,
        completed: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onOpenSessionReview: (existing: ReviewEntity?, prefillTitle: String, sourceEventId: String) -> Unit = { _, _, _ -> }
) {
    val bw = state.bytewise
    val ext = LocalLumaColors.current
    val reducedMotion = rememberReducedMotion()
    var showAllModules by remember { mutableStateOf(false) }
    var expandedModuleId by remember { mutableStateOf<String?>(null) }
    var showPastPlannedDates by remember { mutableStateOf(false) }

    val studyColor = categoryColor(EventCategory.BYTEWISE.name, state.settings.customCategoryColors)
    val reviewsBySourceEventId = remember(state.reviews) {
        state.reviews.mapNotNull { r -> r.sourceEventId?.let { it to r } }.toMap()
    }
    val plannedByDate = remember(bw.plannedLectures) {
        bw.plannedLectures.groupBy { it.scheduledDate }.toSortedMap()
    }
    val visiblePlannedDates = remember(plannedByDate, state.todayIso, showPastPlannedDates) {
        val allDates = plannedByDate.keys.toList()
        if (showPastPlannedDates) {
            allDates
        } else {
            val upcoming = allDates.filter { it >= state.todayIso }
            if (upcoming.isNotEmpty()) upcoming.take(7) else allDates.takeLast(5)
        }
    }

    val totalTopics = remember(bw.moduleProgress) {
        bw.moduleProgress.sumOf { it.topics.size }
    }

    val displayedModules = remember(bw.moduleProgress, showAllModules) {
        if (showAllModules) bw.moduleProgress
        else {
            val active = bw.moduleProgress.filter { it.completedSessions > 0 && it.completedSessions < it.totalSessions }
            if (active.size >= 4) active.take(6) else bw.moduleProgress.take(6)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Architectural Editorial Header
        item(key = "bytewise_header") {
            LumaScreenHeader(
                eyebrow = "Learning",
                title = "Bytewise",
                subtitle = "Two-way sync • ${bw.totalSessions} sessions • +30/hr • -5 missed"
            ) {
                LumaIconPillButton(
                    icon = Icons.Rounded.Sync,
                    contentDescription = "Sync Bytewise now",
                    onClick = onSyncNow,
                    active = true,
                    modifier = Modifier.testTag("bytewise_sync_icon")
                )
            }
        }

        // Architectural Current Session Card (interactive: Plan, Complete, Review, or Open App)
        item(key = "bytewise_current_session") {
            val ns = bw.nextSession
            val matchingPlan = ns?.let { s -> bw.plannedLectures.firstOrNull { it.day == s.day } }
            val currentPlanId = matchingPlan?.planItemId ?: ns?.let { "manual:day_${it.day}" }.orEmpty()
            val currentSessionId = matchingPlan?.sessionId ?: ns?.let { "D${it.day.toString().padStart(4, '0')}" }.orEmpty()
            val currentEventId = if (currentPlanId.isNotBlank()) BytewiseSyncManager.eventIdForPlan(currentPlanId) else ""

            LumaCard(
                contentPadding = PaddingValues(16.dp),
                onClick = {
                    if (ns != null) {
                        onOpenSession(
                            matchingPlan?.let { BytewiseSessionSheetData.fromPlan(it, bw.isPlanCompleted(it)) }
                                ?: BytewiseSessionSheetData(
                                    planItemId = currentPlanId,
                                    day = ns.day,
                                    sessionId = currentSessionId,
                                    title = ns.title,
                                    moduleId = bw.currentModule?.id.orEmpty(),
                                    moduleName = bw.currentModule?.name.orEmpty(),
                                    topicId = bw.currentTopic?.id.orEmpty(),
                                    topicName = bw.currentTopic?.name.orEmpty(),
                                    scheduledDate = state.todayIso,
                                    completed = ns.day in bw.activeCompletedDays
                                )
                        )
                    } else {
                        onOpenBytewiseApp()
                    }
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "CURRENT SESSION",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.0.sp
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = ns?.let { "Session ${it.day}: ${it.title}" } ?: "Curriculum Complete",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaLine = buildList {
                            bw.currentModule?.let { add(it.name) }
                            bw.currentTopic?.let { add(it.name) }
                        }.joinToString(" • ")
                        if (metaLine.isNotBlank()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Plan & edit session",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                if (ns != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                onOpenSession(
                                    matchingPlan?.let { BytewiseSessionSheetData.fromPlan(it, bw.isPlanCompleted(it)) }
                                        ?: BytewiseSessionSheetData(
                                            planItemId = currentPlanId,
                                            day = ns.day,
                                            sessionId = currentSessionId,
                                            title = ns.title,
                                            moduleId = bw.currentModule?.id.orEmpty(),
                                            moduleName = bw.currentModule?.name.orEmpty(),
                                            topicId = bw.currentTopic?.id.orEmpty(),
                                            topicName = bw.currentTopic?.name.orEmpty(),
                                            scheduledDate = state.todayIso,
                                            completed = ns.day in bw.activeCompletedDays
                                        )
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Plan Time", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        Button(
                            onClick = {
                                onToggleSessionCompleted(
                                    currentPlanId,
                                    ns.day,
                                    currentSessionId,
                                    ns.title,
                                    bw.currentModule?.id.orEmpty(),
                                    bw.currentModule?.name.orEmpty(),
                                    bw.currentTopic?.id.orEmpty(),
                                    bw.currentTopic?.name.orEmpty(),
                                    matchingPlan?.phase.orEmpty(),
                                    true
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Complete", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                onOpenSessionReview(
                                    reviewsBySourceEventId[currentEventId],
                                    "Day ${ns.day}: ${ns.title}",
                                    currentEventId
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Rounded.RateReview, contentDescription = "Write review", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
        }

        // Learning Progress Card (42 Modules • 344 Topics)
        item(key = "bytewise_learning_progress") {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Learning Progress",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${bw.moduleProgress.size} Modules • $totalTopics Topics",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = String.format(Locale.US, "%.1f%%", bw.overallPercent * 100f),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(Modifier.height(12.dp))
                LumaAnimatedProgressBar(
                    progress = bw.overallPercent,
                    color = MaterialTheme.colorScheme.primary,
                    height = 3.dp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${bw.completedSessions} / ${bw.totalSessions} sessions completed",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Side-by-Side Primary Action Buttons: Open App + Sync Now (matching reference)
        item(key = "bytewise_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenBytewiseApp,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("bytewise_open_app_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Open App", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onSyncNow)
                        .testTag("bytewise_sync_now_button"),
                    shape = RoundedCornerShape(14.dp),
                    color = ext.stoneButtonBg,
                    border = BorderStroke(1.dp, ext.cardBorder)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                    ) {
                        Icon(
                            Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Sync Now",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Offline Sync Status Card (calm editorial status)
        item(key = "bytewise_sync_status") {
            val statusColor = if (bw.bytewiseTrusted) ext.success else ext.warning
            LumaCard(containerColor = ext.cardSoftBg, contentPadding = PaddingValues(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = "Offline Sync Status",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (bw.bytewiseInstalled) "Installed" else "Not installed",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = bw.connectionStatus,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Trust: ${if (bw.bytewiseTrusted) "Signature Verified" else "Awaiting shared keystore"} • " +
                        "Planned: ${bw.plannedLectures.size} • " +
                        "Last Sync: ${bw.lastSyncAt.ifBlank { "Never" }} • " +
                        "Inbound: ${bw.pendingOutboxCount}" +
                        if (bw.pendingLumaOutboundCount > 0) " • To Bytewise: ${bw.pendingLumaOutboundCount}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (bw.lastError.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Note: ${bw.lastError}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                }
            }
        }

        // Planned Bytewise Lectures (read-only synced study schedule grouped by date)
        if (bw.plannedLectures.isNotEmpty()) {
            item(key = "bytewise_planned_header") {
                SectionHeader(
                    title = "Planned Lectures (${bw.plannedCompletedCount}/${bw.plannedLectures.size})",
                    actionLabel = if (showPastPlannedDates) "Upcoming" else "Show All (${plannedByDate.size}d)",
                    onAction = { showPastPlannedDates = !showPastPlannedDates }
                )
            }
            item(key = "bytewise_planned_card") {
                val summaryReason = bw.plannedLectures.firstOrNull { it.planReason.isNotBlank() }?.planReason.orEmpty()
                LumaCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (summaryReason.isNotBlank() || bw.plansModuleCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = summaryReason.ifBlank { "${bw.plansModuleCount} module(s) scheduled from Bytewise" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                LumaPillBadge(
                                    label = EventCategory.READING.label,
                                    color = studyColor,
                                    showDot = true
                                )
                            }
                        }

                        visiblePlannedDates.forEachIndexed { dateIdx, dateIso ->
                            val dayItems = plannedByDate[dateIso].orEmpty()
                            val dayDone = dayItems.count { bw.isPlanCompleted(it) }
                            val focus = dayItems.firstOrNull { it.dayFocus.isNotBlank() }?.dayFocus.orEmpty()

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = formatPlannedDateLabel(dateIso, state.todayIso),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (dateIso == state.todayIso) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "$dayDone/${dayItems.size} done",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (dayDone == dayItems.size) ext.success else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (focus.isNotBlank()) {
                                    Text(
                                        text = focus,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = studyColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                dayItems.forEach { plan ->
                                    val done = bw.isPlanCompleted(plan)
                                    val link = bw.linkForPlan(plan.planItemId)
                                    val rowTint = if (done) ext.success else studyColor
                                    val timeSummary = if (link != null) {
                                        val alertBits = buildList {
                                            add(formatTimeRange(link.startTimeMinutes, link.endTimeMinutes))
                                            if (link.remindBeforeMinutes > 0) add("${link.remindBeforeMinutes}m alert")
                                            if (link.useFlashEnd) add("Flash")
                                        }.joinToString(" • ")
                                        alertBits
                                    } else {
                                        plan.estimatedTime.ifBlank { "Tap to set time & alerts" }
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onOpenSession(BytewiseSessionSheetData.fromPlan(plan, done)) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = ext.cardSoftBg,
                                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                                        tonalElevation = 0.dp,
                                        shadowElevation = 0.dp
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 4.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Checkbox(
                                                checked = done,
                                                onCheckedChange = { checked ->
                                                    onToggleSessionCompleted(
                                                        plan.planItemId,
                                                        plan.day,
                                                        plan.sessionId,
                                                        plan.title,
                                                        plan.moduleId,
                                                        plan.moduleName,
                                                        plan.topicId,
                                                        plan.topicName,
                                                        plan.phase,
                                                        checked
                                                    )
                                                }
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(1.dp)
                                            ) {
                                                Text(
                                                    text = if (plan.day > 0) "Day ${plan.day} • ${plan.title}" else plan.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = timeSummary,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                    color = if (link != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val detail = listOf(
                                                    plan.moduleName.ifBlank { plan.moduleId },
                                                    plan.topicName
                                                ).filter { it.isNotBlank() }.joinToString(" • ")
                                                if (detail.isNotBlank()) {
                                                    Text(
                                                        text = detail,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            LumaPillBadge(
                                                label = if (done) "Done" else "Plan",
                                                color = rowTint
                                            )
                                        }
                                    }
                                }
                            }

                            if (dateIdx < visiblePlannedDates.lastIndex) {
                                LumaDivider()
                            }
                        }
                    }
                }
            }
        }

        // Recent Synced Activity
        if (bw.allCompletions.isNotEmpty()) {
            item(key = "bytewise_recent_header") {
                SectionHeader(title = "Recent Activity")
            }
            item(key = "bytewise_recent_card") {
                val recent = remember(bw.allCompletions) {
                    bw.allCompletions.sortedByDescending { it.completedAt }.take(12)
                }
                LumaCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    recent.forEachIndexed { idx, rec ->
                        val matchPlan = bw.plannedLectures.firstOrNull { it.day == rec.day }
                        val sourceEvtId = matchPlan?.let { BytewiseSyncManager.eventIdForPlan(it.planItemId) }
                            ?: "bw_plan_manual:day_${rec.day}"
                        val linkedRev = reviewsBySourceEventId[sourceEvtId]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (rec.isActive) Icons.Rounded.CheckCircle else Icons.Rounded.Replay,
                                contentDescription = if (rec.isActive) "Completed" else "Reopened",
                                tint = if (rec.isActive) ext.success else ext.warning,
                                modifier = Modifier.size(19.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Day ${rec.day} • ${rec.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${rec.moduleName.ifBlank { rec.moduleId }} • ${rec.localDate} ${rec.localTime}" +
                                        if (!rec.isActive) " • Reopened" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                onClick = {
                                    onOpenSessionReview(
                                        linkedRev,
                                        "Day ${rec.day}: ${rec.title}",
                                        sourceEvtId
                                    )
                                },
                                shape = RoundedCornerShape(9.dp),
                                color = ext.cardSoftBg,
                                border = BorderStroke(0.75.dp, ext.cardBorder)
                            ) {
                                Text(
                                    text = if (linkedRev != null) "Edit Notes" else "Review",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                        if (idx < recent.lastIndex) LumaDivider()
                    }
                }
            }
        }

        // Expandable Module & Topic Progress
        item(key = "bytewise_modules_header") {
            SectionHeader(
                title = "Modules (${bw.moduleProgress.size})",
                actionLabel = if (showAllModules) "Show Fewer" else "View All",
                onAction = { showAllModules = !showAllModules }
            )
        }

        items(displayedModules, key = { it.module.id }) { modItem ->
            val expanded = expandedModuleId == modItem.module.id
            val chevronAngle by animateFloatAsState(
                targetValue = if (expanded) 180f else 0f,
                animationSpec = tween(if (reducedMotion) 0 else LumaMotion.FAST_MS),
                label = "mod_chevron"
            )
            LumaCard(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        expandedModuleId = if (expanded) null else modItem.module.id
                    },
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${modItem.module.id} • ${modItem.module.name}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${modItem.completedSessions}/${modItem.totalSessions} sessions • ${modItem.topics.size} topics",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${(modItem.percent * 100).toInt()}%",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (expanded) "Collapse module" else "Expand module",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(chevronAngle)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                LumaAnimatedProgressBar(
                    progress = modItem.percent,
                    height = 6.dp
                )

                LumaExpandable(visible = expanded) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LumaDivider()
                        modItem.topics.forEach { t ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = t.topic.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${t.completedSessions}/${t.totalSessions} (${(t.percent * 100).toInt()}%)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
