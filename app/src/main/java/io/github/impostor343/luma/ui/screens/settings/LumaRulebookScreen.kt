package io.github.impostor343.luma.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.data.prefs.CustomStore
import io.github.impostor343.luma.scoring.LumaScoring
import io.github.impostor343.luma.scoring.MascotRules
import io.github.impostor343.luma.scoring.PointRules
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.components.LumaSecondaryButton
import io.github.impostor343.luma.ui.components.LumaTonalButton
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import java.util.Locale

private enum class RulebookFilter(val label: String) {
    ALL("All (15)"),
    SCORING("Scoring & Mood"),
    COLLEGE("College"),
    PRIVACY("Privacy & Alerts"),
    WIDGETS("Widgets & Sync")
}

private data class RuleMetric(val label: String, val value: String)

private data class RuleChapter(
    val number: Int,
    val title: String,
    val subtitle: String,
    val badge: String,
    val filter: RulebookFilter,
    val icon: ImageVector,
    val metrics: List<RuleMetric>,
    val rules: List<String>,
    val actionLabel: String? = null,
    val targetSection: SettingsSection? = null
)

@Composable
fun LumaRulebookScreen(
    state: LumaUiState,
    initialQuery: String = "",
    onBack: () -> Unit,
    onJumpToSection: (SettingsSection) -> Unit
) {
    val ext = LocalLumaColors.current
    var query by remember { mutableStateOf(initialQuery) }
    var filter by remember { mutableStateOf(RulebookFilter.ALL) }
    var expandedNumbers by remember { mutableStateOf(setOf(1, 2, 3)) }

    val chapters = remember(state, state.settings.customRevision) {
        buildRulebookChapters(state)
    }

    val filtered = remember(chapters, query, filter) {
        val q = query.trim().lowercase(Locale.US)
        chapters.filter { ch ->
            val matchesFilter = filter == RulebookFilter.ALL || ch.filter == filter
            val matchesQuery = q.isEmpty() ||
                ch.title.lowercase(Locale.US).contains(q) ||
                ch.subtitle.lowercase(Locale.US).contains(q) ||
                ch.badge.lowercase(Locale.US).contains(q) ||
                ch.rules.any { it.lowercase(Locale.US).contains(q) } ||
                ch.metrics.any {
                    it.label.lowercase(Locale.US).contains(q) || it.value.lowercase(Locale.US).contains(q)
                }
            matchesFilter && matchesQuery
        }
    }

    val allExpanded = filtered.isNotEmpty() && filtered.all { it.number in expandedNumbers }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Settings",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LIVE SYSTEM MANUAL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Rules & Rulebook",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                LumaPillBadge(
                    label = "15 CH",
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        item {
            LumaCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "Every formula, threshold, scoring rate, and privacy rule running inside Luma right now. Values update automatically when you edit Customize Points, Mascot Cut-offs, or Semester Targets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            "Search chapters, points, thresholds, formulas...",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${filtered.size} of 15 chapters shown",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            expandedNumbers = if (allExpanded) emptySet() else filtered.map { it.number }.toSet()
                        }
                    ) {
                        Text(if (allExpanded) "Collapse All" else "Expand All")
                    }
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(RulebookFilter.entries) { f ->
                    LumaFilterPill(
                        label = f.label,
                        selected = filter == f,
                        onClick = { filter = f }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                LumaCard {
                    Text(
                        text = "No matching chapters",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Try searching for \"sleep\", \"blocks\", \"mascot\", \"attendance\", \"10\", or \"backup\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filtered, key = { it.number }) { chapter ->
                val expanded = chapter.number in expandedNumbers
                RulebookChapterCard(
                    chapter = chapter,
                    expanded = expanded,
                    onToggle = {
                        expandedNumbers = if (expanded) expandedNumbers - chapter.number else expandedNumbers + chapter.number
                    },
                    onAction = chapter.targetSection?.let { sec -> { onJumpToSection(sec) } }
                )
            }
        }
    }
}

@Composable
private fun RulebookChapterCard(
    chapter: RuleChapter,
    expanded: Boolean,
    onToggle: () -> Unit,
    onAction: (() -> Unit)?
) {
    val ext = LocalLumaColors.current
    val chNum = String.format(Locale.US, "%02d", chapter.number)

    LumaCard(
        onClick = onToggle,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = chNum,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = chapter.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) 4 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LumaPillBadge(
                    label = chapter.badge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LumaDivider()

                if (chapter.metrics.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.cardSoftBg,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            chapter.metrics.forEach { metric ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = metric.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = metric.value,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    chapter.rules.forEach { line ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (chapter.actionLabel != null && onAction != null) {
                    LumaTonalButton(
                        text = chapter.actionLabel,
                        onClick = onAction,
                        icon = Icons.Rounded.Tune,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private fun fmtPts(v: Double): String {
    val sign = if (v > 0) "+" else ""
    return if (v % 1.0 == 0.0) "$sign${v.toInt()} pts/hr" else String.format(Locale.US, "%s%.1f pts/hr", sign, v)
}

private fun buildRulebookChapters(state: LumaUiState): List<RuleChapter> {
    val s = state.settings
    val m = MascotRules.current
    val planned = PointRules.planned
    val sem = state.activeSemester
    val threshold = sem?.attendanceThresholdPercent ?: 75
    val hasLumaPin = AppLockManager.hasPin()
    val hasPowerPin = AppLockManager.hasPowerPin()
    val quietLabel = if (s.quietHoursEnabled) {
        String.format(Locale.US, "%02d:00–%02d:00", s.quietStartHour, s.quietEndHour)
    } else "Off"

    return listOf(
        RuleChapter(
            number = 1,
            title = "Local-First & Zero-Cloud Architecture",
            subtitle = "Everything stays on your device with zero tracking, zero ads, and full offline ownership.",
            badge = "OFFLINE",
            filter = RulebookFilter.PRIVACY,
            icon = Icons.Rounded.Shield,
            metrics = listOf(
                RuleMetric("Database Engine", "Room SQLite (On-Device)"),
                RuleMetric("Settings Store", "Preferences DataStore"),
                RuleMetric("Cloud Telemetry / Ads", "0% — Strictly Disabled")
            ),
            rules = listOf(
                "All calendar events, timetable lectures, attendance records, diary entries, reviews, and freestyle logs live exclusively in local encrypted app storage.",
                "Luma never requires an account or internet connection. Backups are exported as portable JSON files controlled solely by you.",
                "Widget preferences are synchronously mirrored into luma_widget_sync_prefs so home-screen widgets stay instant and crash-free."
            ),
            actionLabel = "Open Privacy Locks & Backup",
            targetSection = SettingsSection.PRIVACY_BACKUP
        ),
        RuleChapter(
            number = 2,
            title = "Eight 3-Hour Day Blocks",
            subtitle = "How every 24-hour day is divided into eight equal 100-point scoring windows.",
            badge = "8 BLOCKS",
            filter = RulebookFilter.SCORING,
            icon = Icons.Rounded.ViewAgenda,
            metrics = listOf(
                RuleMetric("Block Length", "3 hours (180 minutes)"),
                RuleMetric("Block Score Range", "0 to 100 pts (clamped)"),
                RuleMetric("Today's Live Score", "${state.dailyProgressPercent}%")
            ),
            rules = listOf(
                "Every day consists of 8 consecutive 3-hour blocks: 12 AM–3 AM, 3–6 AM, 6–9 AM, 9 AM–12 PM, 12–3 PM, 3–6 PM, 6–9 PM, and 9 PM–12 AM.",
                "For today, only blocks that have already started are evaluated, and nothing past the current minute counts yet.",
                "Each block's score is clamped to 0..100 points, so an extraordinary afternoon cannot artificially hide a blank morning—and one bad block never drags another below 0."
            )
        ),
        RuleChapter(
            number = 3,
            title = "Daily & Monthly Productivity Scoring",
            subtitle = "Live per-hour point rates for planned events, Bytewise study, blank hours, and skipped items.",
            badge = "${state.monthlyProgressPercent}% MO",
            filter = RulebookFilter.SCORING,
            icon = Icons.Rounded.Insights,
            metrics = listOf(
                RuleMetric("Personal Task / Reading", fmtPts(planned[EventCategory.PERSONAL_TASK] ?: 30.0)),
                RuleMetric("Assignment / Project / Deadline", fmtPts(planned[EventCategory.ASSIGNMENT] ?: 25.0)),
                RuleMetric("Bytewise Session (Done / Missed)", "${fmtPts(PointRules.BYTEWISE_POINTS_PER_HOUR)} / ${PointRules.BYTEWISE_MISSED_POINTS.toInt()} pts"),
                RuleMetric("Lecture / Exam / Movie / Series", fmtPts(planned[EventCategory.COLLEGE_LECTURE] ?: 10.0)),
                RuleMetric("Blank Hour / Skipped Item", "${fmtPts(PointRules.BLANK_POINTS_PER_HOUR)} / ${fmtPts(PointRules.SKIPPED_POINTS_PER_HOUR)}")
            ),
            rules = listOf(
                "Points are pro-rated per minute while awake: 30 minutes of a +30 pts/hr activity earns exactly +15 points inside the block(s) it spans.",
                "Day % equals the rounded average of all started blocks' percentages. Month % equals the average of every tracked day from your first tracked date onward.",
                "Unplanned waking hours with zero recorded activity incur the Blank Hour rate, scheduled items left incomplete past their end time incur the Skipped rate, and missed planned Bytewise sessions deduct ${PointRules.BYTEWISE_MISSED_POINTS.toInt()} points."
            ),
            actionLabel = "Edit Points & Rules",
            targetSection = SettingsSection.CUSTOMIZE_RULES
        ),
        RuleChapter(
            number = 4,
            title = "Sleep Mode & 35% Head-Start Rule",
            subtitle = "Protecting healthy rest without gaming productivity scores.",
            badge = if (state.sleepActive) "SLEEPING" else "35% / 8H",
            filter = RulebookFilter.SCORING,
            icon = Icons.Rounded.Bedtime,
            metrics = listOf(
                RuleMetric("Sleep Status", if (state.sleepActive) "Active (Locked)" else "Awake"),
                RuleMetric("Block Head-Start", "${LumaScoring.HEAD_START_PERCENT.toInt()}% of slept block share"),
                RuleMetric("Healthy Sleep Limit", "${LumaScoring.SLEEP_LIMIT_MINUTES / 60} hours"),
                RuleMetric("Oversleep Penalty (>8h)", fmtPts(PointRules.OVERSLEEP_POINTS_PER_HOUR))
            ),
            rules = listOf(
                "While Sleep Mode is active, the theme switches to Dark, progress freezes against waking blank-hour penalties, and the mascot shows Sleepy.",
                "Each hour of sleep inside a 3-hour block grants a proportional 35% head-start (e.g., sleeping the full 3 hours grants 35 pts for that block).",
                "Sleep Mode can only be ended using the Wake Up button on Home. Sleeping past 8 hours turns the mascot Angry and applies the oversleep penalty per extra hour."
            ),
            actionLabel = "Open Sleep & Rest",
            targetSection = SettingsSection.SLEEP_REST
        ),
        RuleChapter(
            number = 5,
            title = "Freestyle Mode & Unplanned Splits",
            subtitle = "Tracking spontaneous study, personal work, or wasted time without pre-scheduling.",
            badge = if (s.freestyleHourlyCheckIn) "1H CHECK" else "MANUAL",
            filter = RulebookFilter.SCORING,
            icon = Icons.Rounded.Timer,
            metrics = listOf(
                RuleMetric("Learning / Reading / Personal", fmtPts(PointRules.unplanned(FreestyleActivityType.LEARNING.name).second)),
                RuleMetric("Unplanned Movies / Series", fmtPts(PointRules.unplanned(FreestyleActivityType.MOVIES.name).second)),
                RuleMetric("Social / Doomscroll / Idle", fmtPts(PointRules.unplanned(FreestyleActivityType.DOOMSCROLLING.name).second)),
                RuleMetric("Hourly Check-In Alert", if (s.freestyleHourlyCheckIn) "Enabled" else "Paused")
            ),
            rules = listOf(
                "Start the Freestyle stopwatch on Home when working off-schedule. Pause freezes elapsed time and suspends hourly check-ins.",
                "Stopping Freestyle lets you split the session across multiple categories (e.g., 40m Learning + 20m Social Media) recorded sequentially from session start.",
                "Planned movies/series earn +10 pts/hr (intentional leisure), whereas unplanned freestyle movies/series default to -5 pts/hr to discourage procrastination."
            ),
            actionLabel = "Configure Freestyle & Quotes",
            targetSection = SettingsSection.FREESTYLE_QUOTES
        ),
        RuleChapter(
            number = 6,
            title = "Mascot Mood Engine & Expressions",
            subtitle = "How Luma picks your companion's face from live productivity, sleep, exams, and deadlines.",
            badge = if (s.mascotAutoExpression) "AUTO" else "MANUAL",
            filter = RulebookFilter.SCORING,
            icon = Icons.Rounded.Mood,
            metrics = listOf(
                RuleMetric("Celebrating / Happy", "≥ ${m.celebrate}%  /  ≥ ${m.happy}%"),
                RuleMetric("Neutral / Sad / Crying", "≥ ${m.neutral}%  /  ≥ ${m.sad}%  /  < ${m.sad}%"),
                RuleMetric("Exam Panic Rule", "≤ ${LumaScoring.PANIC_MAX_DAYS}d & < ${LumaScoring.PANIC_BELOW_PERCENT}%"),
                RuleMetric("Current Expression", state.mascotExpression.label)
            ),
            rules = listOf(
                "When Auto Expression is ON, Luma combines your Day % and Month % equally: combined = round((day% + month%) / 2).",
                "Priority overrides run before percentage bands: Active Sleep (<8h → Sleepy, ≥8h → Angry), then Exam Day Active (Panicked until exam ends).",
                "If 2 or more deadlines are overdue, Celebrate/Happy/Neutral drops to Sad. If an exam is within 3 days and combined score < 60%, the mascot turns Panicked."
            ),
            actionLabel = "Open Mascot & Companion",
            targetSection = SettingsSection.MASCOT
        ),
        RuleChapter(
            number = 7,
            title = "Calendar Views, Timeline & Monthly Wrap",
            subtitle = "Month grid, weekly columns, drag-to-schedule day timeline, and monthly score archive.",
            badge = if (s.use24HourTime) "24H" else "12H",
            filter = RulebookFilter.WIDGETS,
            icon = Icons.Rounded.CalendarMonth,
            metrics = listOf(
                RuleMetric("Clock Format", if (s.use24HourTime) "24-hour (14:30)" else "12-hour (2:30 PM)"),
                RuleMetric("Week Starts On", if (s.weekStartsMonday) "Monday" else "Sunday"),
                RuleMetric("Visible Day Timeline", String.format(Locale.US, "%02d:00 – %02d:00", s.dayTimelineStartHour, s.dayTimelineEndHour)),
                RuleMetric("Diary Calendar Markers", if (s.diaryCalendarMarkers) "Visible" else "Hidden")
            ),
            rules = listOf(
                "Every diary entry automatically links to its date on the calendar when Diary Calendar Markers are enabled.",
                "Completed items show strikethrough styling on both the in-app calendar and home-screen widgets.",
                "Monthly Wraps archive each month's average productivity score and daily mascot mood history."
            ),
            actionLabel = "Configure Calendar & Time",
            targetSection = SettingsSection.CALENDAR_TIME
        ),
        RuleChapter(
            number = 8,
            title = "Categories, Custom Labels & Colours",
            subtitle = "Organizing tasks across Main Categories, Sub-Categories, custom display names, and colour palettes.",
            badge = "${s.customCategoryColors.size} CUSTOM",
            filter = RulebookFilter.SCORING,
            icon = Icons.Rounded.Category,
            metrics = listOf(
                RuleMetric("Category Colour Overrides", "${s.customCategoryColors.size} customized"),
                RuleMetric("Custom Quotes Mode", CustomStore.quoteMode.value.label),
                RuleMetric("Saved Custom Quotes", "${CustomStore.customLines.value.size} / ${CustomStore.MAX_LINES}")
            ),
            rules = listOf(
                "Every calendar event belongs to a category (College Lecture, Exam, Assignment, Personal Task, Project, Deadline, Book, Reading, Movie, Series, Diary, Custom).",
                "Custom category colours apply instantaneously across Calendar chips, Event cards, and all Android home-screen widgets.",
                "Category display names can be renamed inside Customize (protected by Luma PIN + Power PIN) without altering underlying database keys."
            ),
            actionLabel = "Manage Categories & Labels",
            targetSection = SettingsSection.CATEGORIES_LABELS
        ),
        RuleChapter(
            number = 9,
            title = "College Timetable & Attendance Rules",
            subtitle = "Subject-wise attendance percentage, safe skip count, and recovery lecture formulas.",
            badge = "$threshold% TARGET",
            filter = RulebookFilter.COLLEGE,
            icon = Icons.Rounded.School,
            metrics = listOf(
                RuleMetric("Active Semester", sem?.name ?: "None selected"),
                RuleMetric("Attendance Target", "$threshold%"),
                RuleMetric("Overall Attendance", if (state.overallAttendance.totalConducted == 0) "--%" else String.format(Locale.US, "%.1f%%", state.overallAttendance.percentage)),
                RuleMetric("Module Tab", if (s.showCollegeTab) "Visible (${s.collegeCustomLabel})" else "Hidden")
            ),
            rules = listOf(
                "Conducted lectures count only ATTENDED and ABSENT entries; CANCELLED and HOLIDAY lectures are excluded from the denominator.",
                "When at or above your target %, Luma calculates the maximum consecutive lectures you can safely skip without dropping below target.",
                "When below target %, Luma calculates the exact number of consecutive lectures you must attend to recover back to target."
            ),
            actionLabel = "Open College Module Settings",
            targetSection = SettingsSection.COLLEGE_MODULE
        ),
        RuleChapter(
            number = 10,
            title = "Internal Marks, Per-Semester Bonus & GTU Results",
            subtitle = "Independent per-semester bonus pools (attendance + first 4 days + extra bonus) and GTU SPI/CPI/CGPA tracking.",
            badge = "INTERNALS & GTU",
            filter = RulebookFilter.COLLEGE,
            icon = Icons.Rounded.Grading,
            metrics = listOf(
                RuleMetric("Active Subjects", "${state.activeSubjects.size}"),
                RuleMetric("Internal Scale", "30 marks (Mid 1 + Mid 2 ÷ 4)"),
                RuleMetric("Bonus Pool", "Attendance (15) + 4d (4) + Extra")
            ),
            rules = listOf(
                "Each semester keeps its own completely independent bonus pool: Attendance (0–15) + First 4 class days (+4) + direct Extra bonus marks. Changing one semester never affects another.",
                "Bonus allocation raises subjects below 26 toward 26 first (proportionally if short), then distributes leftovers to subjects originally above 26 (lowest first) up to the hard 30-mark cap.",
                "The dedicated GTU Results sub-section tracks Semester-Wise and Year-Wise SPI, CPI, CGPA (Sem 5–8), GTU Percentage = (CGPA - 0.5) × 10, subject grades (AA–FF), backlogs, and result PDFs."
            )
        ),
        RuleChapter(
            number = 11,
            title = "Results, SPI / CPI / CGPA & Academic Guard",
            subtitle = "Credit-weighted grade point averages and semester result verification.",
            badge = "GTU / GPA",
            filter = RulebookFilter.COLLEGE,
            icon = Icons.Rounded.WorkspacePremium,
            metrics = listOf(
                RuleMetric("Total Semesters Stored", "${state.semesters.size}"),
                RuleMetric("SPI Formula", "Σ(Credits × GradePoint) / ΣCredits"),
                RuleMetric("CPI / CGPA", "Cumulative across semesters")
            ),
            rules = listOf(
                "Semester Performance Index (SPI) weights each subject's grade points by its assigned credit count.",
                "Cumulative indices (CPI / CGPA) aggregate all completed semesters stored locally in Luma College.",
                "Use AI College Import to paste structured JSON timetables, subjects, and academic exam schedules cleanly with validation."
            )
        ),
        RuleChapter(
            number = 12,
            title = "Alarms, Flash Interruptions & Quiet Hours",
            subtitle = "Multi-reminder scheduling, full-screen flash overlays, screen-off respect, and daily digest.",
            badge = if (s.flashInterruptionsEnabled) "FLASH ON" else "FLASH OFF",
            filter = RulebookFilter.PRIVACY,
            icon = Icons.Rounded.NotificationsActive,
            metrics = listOf(
                RuleMetric("Flash Interruptions", if (s.flashInterruptionsEnabled) "Enabled" else "Paused"),
                RuleMetric("Respect Screen-Off", if (s.flashRespectScreenOff) "Yes (no wake)" else "No (can alert)"),
                RuleMetric("Sound / Vibration", "${if (s.notificationSoundEnabled) "On" else "Off"} / ${if (s.notificationVibrateEnabled) "On" else "Off"}"),
                RuleMetric("Quiet Hours", quietLabel)
            ),
            rules = listOf(
                "Every event supports multiple custom reminders (before, at start, or after start) with Tone, Read-Aloud TTS, or Vibrate-Only alarm modes.",
                "Category Default Reminders automatically attach to new events in that category without modifying previously created events.",
                "During Quiet Hours, intrusive flash interruptions and reminder sounds are suppressed automatically."
            ),
            actionLabel = "Configure Alarms & Flash",
            targetSection = SettingsSection.ALARMS_FLASH
        ),
        RuleChapter(
            number = 13,
            title = "Diary, Moods & Two-Tier Power Lock",
            subtitle = "Independent Luma PIN for Diary/Reviews plus typed Power PIN for hidden entries & Customize.",
            badge = if (hasLumaPin) "LOCKED" else "OPEN",
            filter = RulebookFilter.PRIVACY,
            icon = Icons.Rounded.Lock,
            metrics = listOf(
                RuleMetric("Luma Privacy PIN", if (hasLumaPin) "Configured" else "Not set"),
                RuleMetric("Power PIN (Tier 2)", if (hasPowerPin) "Configured" else "Not set"),
                RuleMetric("Diary Entries Saved", "${state.diaryEntries.size}")
            ),
            rules = listOf(
                "Luma PIN protects the Diary and Reviews tabs (supports device biometrics if enabled) and automatically re-locks when the app backgrounds.",
                "Power PIN is a separate typed-only PIN that hides POWER-category diary entries behind a subtle bottom unlock banner.",
                "Opening Settings > Customize Points & Rules requires BOTH Luma PIN and Power PIN so you cannot impulsively alter scoring rules."
            ),
            actionLabel = "Manage Privacy Locks",
            targetSection = SettingsSection.PRIVACY_BACKUP
        ),
        RuleChapter(
            number = 14,
            title = "Reviews (0–10 Media & 1–5 Academic) & AI Import",
            subtitle = "Dual rating precision for Movies/Series vs Exams/Lectures/Books and post-task review offers.",
            badge = "0–10 / 1–5",
            filter = RulebookFilter.SCORING,
            icon = Icons.Rounded.StarRate,
            metrics = listOf(
                RuleMetric("Movies & Series Scale", "0.0 to 10.0 (10-point)"),
                RuleMetric("Exams / Books / Lectures", "1 to 5 stars"),
                RuleMetric("Post-Task Review Prompts", if (s.postTaskReviewPrompts) "Enabled" else "Muted"),
                RuleMetric("Total Reviews Stored", "${state.reviews.size}")
            ),
            rules = listOf(
                "Movies and Series (including individual Series episodes) always use a 10-point rating scale for fine-grained media tracking.",
                "Academic and personal reviews (Exams, Lectures, Books, Projects, Custom) use a 1–5 rating scale with structured takeaways.",
                "Deleting a calendar event never deletes its linked review—your reflections remain preserved in Reviews."
            ),
            actionLabel = "Open Journal & Reviews Settings",
            targetSection = SettingsSection.JOURNAL_REVIEWS
        ),
        RuleChapter(
            number = 15,
            title = "Widgets, Bytewise Offline Sync & Backups",
            subtitle = "Three live Android widgets, signature-verified Bytewise sync, and lossless JSON backups.",
            badge = "3 WIDGETS",
            filter = RulebookFilter.WIDGETS,
            icon = Icons.Rounded.Widgets,
            metrics = listOf(
                RuleMetric("Mascot Deadline Window", "Next ${s.widgetMascotDeadlineDays} day(s)"),
                RuleMetric("Agenda Horizon / Cap", "${s.widgetAgendaHorizonDays}d • max ${s.widgetAgendaMaxItems} items"),
                RuleMetric("Bytewise Progress", "${state.bytewise.completedSessions} / ${state.bytewise.totalSessions} sessions")
            ),
            rules = listOf(
                "Luma ships 3 native Android widgets: Transparent Mascot, Monthly Calendar Grid, and Dual-Tab College/Personal Agenda—all updated immediately on DB or settings changes.",
                "Bytewise sync is 100% offline via signature-verified Android ContentProvider two-way IPC: Bytewise sessions support full start/end timing, pre-start reminders, end-of-session Flash checks (Completed / Not Completed / Snooze), scoring (+30/hr or -5 missed), and session reviews & notes.",
                "Export Backup writes a complete JSON snapshot of events, reminders, semesters, subjects, lectures, attendance, reviews, series, Bytewise session plans, and diary entries."
            ),
            actionLabel = "Configure Home-Screen Widgets",
            targetSection = SettingsSection.WIDGETS
        )
    )
}
