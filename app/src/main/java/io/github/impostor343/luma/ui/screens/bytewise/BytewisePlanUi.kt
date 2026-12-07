package io.github.impostor343.luma.ui.screens.bytewise

import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.BytewiseSessionLinkEntity
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.prefs.UserSettings
import io.github.impostor343.luma.reminders.AlarmPlayer
import io.github.impostor343.luma.sync.BytewisePlansParser
import io.github.impostor343.luma.sync.BytewiseSyncManager
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.components.formatTimeMinutes
import io.github.impostor343.luma.ui.screens.calendar.AlarmSoundPickerDialog
import io.github.impostor343.luma.ui.screens.calendar.alarmChoiceLabel
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.categoryColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formats a planned lecture's scheduled date cleanly relative to today (e.g. "Today • 7 Dec").
 */
fun formatPlannedDateLabel(dateIso: String, todayIso: String): String {
    val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso
    val today = runCatching { LocalDate.parse(todayIso) }.getOrNull()
    val pretty = parsed.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))
    return when {
        today != null && parsed == today -> "Today • $pretty"
        today != null && parsed == today.plusDays(1) -> "Tomorrow • $pretty"
        today != null && parsed == today.minusDays(1) -> "Yesterday • $pretty"
        else -> pretty
    }
}

/**
 * Unified data carrier for opening the interactive Bytewise Session Planner & Review sheet
 * from a planned lecture, a calendar event, or the current curriculum session.
 */
data class BytewiseSessionSheetData(
    val planItemId: String,
    val day: Int,
    val sessionId: String,
    val title: String,
    val moduleId: String = "",
    val moduleName: String = "",
    val topicId: String = "",
    val topicName: String = "",
    val phase: String = "",
    val estimatedTime: String = "",
    val dayFocus: String = "",
    val scheduledDate: String,
    val completed: Boolean
) {
    companion object {
        fun fromPlan(plan: BytewisePlannedLectureEntity, completed: Boolean): BytewiseSessionSheetData =
            BytewiseSessionSheetData(
                planItemId = plan.planItemId,
                day = plan.day,
                sessionId = plan.sessionId,
                title = plan.title,
                moduleId = plan.moduleId,
                moduleName = plan.moduleName,
                topicId = plan.topicId,
                topicName = plan.topicName,
                phase = plan.phase,
                estimatedTime = plan.estimatedTime,
                dayFocus = plan.dayFocus,
                scheduledDate = plan.scheduledDate,
                completed = completed
            )
    }
}

/**
 * Full interactive Bytewise Session Planner, Alert Configurator, Completion & Review Sheet.
 * Replaces the old read-only modal so Bytewise sessions act as first-class Luma scheduled tasks.
 */
@Composable
fun BytewiseSessionSheetDialog(
    session: BytewiseSessionSheetData,
    existingLink: BytewiseSessionLinkEntity?,
    existingReview: ReviewEntity?,
    settings: UserSettings,
    todayIso: String,
    onDismiss: () -> Unit,
    onSavePlan: (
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
    ) -> Unit,
    onToggleCompleted: (Boolean) -> Unit,
    onOpenReview: (existing: ReviewEntity?, prefillTitle: String, sourceEventId: String) -> Unit,
    onOpenBytewiseApp: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val bwColor = categoryColor(EventCategory.BYTEWISE.name, settings.customCategoryColors)
    val tones = remember { AlarmPlayer.listTones(context) }

    val initialDuration = remember(session, existingLink, settings) {
        existingLink?.durationLimitMinutes
            ?: if (settings.bytewiseUseEstimatedDuration) {
                BytewisePlansParser.parseEstimatedMinutes(session.estimatedTime, settings.bytewiseDefaultDurationMinutes)
            } else {
                settings.bytewiseDefaultDurationMinutes
            }
    }
    var dateIso by remember(session, existingLink) {
        mutableStateOf(existingLink?.scheduledDate ?: session.scheduledDate.ifBlank { todayIso })
    }
    var startMin by remember(session, existingLink, settings) {
        mutableIntStateOf(existingLink?.startTimeMinutes ?: settings.bytewiseDefaultStartMinutes)
    }
    var endMin by remember(session, existingLink, initialDuration) {
        mutableIntStateOf(
            existingLink?.endTimeMinutes ?: (startMin + initialDuration).coerceAtMost(24 * 60 - 1)
        )
    }
    var remindBefore by remember(existingLink, settings) {
        mutableIntStateOf(existingLink?.remindBeforeMinutes ?: settings.bytewiseDefaultRemindBeforeMinutes)
    }
    var useNotification by remember(existingLink, settings) {
        mutableStateOf(existingLink?.useNotification ?: settings.bytewiseDefaultNotification)
    }
    var useFlashStart by remember(existingLink, settings) {
        mutableStateOf(existingLink?.useFlashStart ?: settings.bytewiseDefaultFlashStart)
    }
    var useFlashEnd by remember(existingLink, settings) {
        mutableStateOf(existingLink?.useFlashEnd ?: settings.bytewiseDefaultFlashEnd)
    }
    var soundEnabled by remember(existingLink, settings) {
        mutableStateOf(existingLink?.soundEnabled ?: settings.bytewiseDefaultSound)
    }
    var vibrateEnabled by remember(existingLink, settings) {
        mutableStateOf(existingLink?.vibrateEnabled ?: settings.bytewiseDefaultVibrate)
    }
    var alarmMode by remember(existingLink, settings) {
        mutableStateOf(existingLink?.alarmMode ?: settings.bytewiseDefaultAlarmMode)
    }
    var toneUri by remember(existingLink, settings) {
        mutableStateOf(existingLink?.alarmSoundUri ?: settings.bytewiseDefaultAlarmToneUri)
    }
    var toneTitle by remember(tones, toneUri) {
        mutableStateOf(tones.firstOrNull { it.uri == toneUri }?.title.orEmpty())
    }
    var snoozeMinutes by remember(existingLink, settings) {
        mutableIntStateOf(existingLink?.snoozeMinutes ?: settings.bytewiseDefaultSnoozeMinutes)
    }
    var showAlarmPicker by remember { mutableStateOf(false) }

    val durationMin = (endMin - startMin).coerceAtLeast(15)
    val eventId = remember(session.planItemId) { BytewiseSyncManager.eventIdForPlan(session.planItemId) }
    val displayTitle = if (session.day > 0 && !session.title.startsWith("Day ${session.day}")) {
        "Day ${session.day}: ${session.title}"
    } else {
        session.title
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(28.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LumaPillBadge(label = "Bytewise", color = bwColor, showDot = true)
                            LumaPillBadge(
                                label = if (session.completed) "Completed" else "Planned",
                                color = if (session.completed) ext.success else bwColor
                            )
                        }
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                LumaDivider()

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Completion + Points Action Banner
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (session.completed) ext.success.copy(alpha = 0.12f) else ext.cardSoftBg,
                        border = BorderStroke(
                            0.9.dp,
                            if (session.completed) ext.success.copy(alpha = 0.4f) else ext.cardBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (session.completed) "Session Completed" else "Session Status",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (session.completed) "Earned +30 pts/hr • synced with Bytewise"
                                    else "Earn +30 pts/hr • Missing planned session deducts -5 pts",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { onToggleCompleted(!session.completed) },
                                shape = RoundedCornerShape(12.dp),
                                colors = if (session.completed) {
                                    ButtonDefaults.filledTonalButtonColors()
                                } else {
                                    ButtonDefaults.buttonColors()
                                },
                                modifier = Modifier.testTag("bytewise_sheet_toggle_complete")
                            ) {
                                Icon(
                                    imageVector = if (session.completed) Icons.Rounded.Replay else Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(if (session.completed) "Reopen" else "Complete")
                            }
                        }
                    }

                    // Curriculum Metadata
                    if (session.moduleName.isNotBlank() || session.topicName.isNotBlank() || session.dayFocus.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ext.cardSoftBg,
                            border = BorderStroke(0.75.dp, ext.cardBorder)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (session.moduleName.isNotBlank() || session.moduleId.isNotBlank()) {
                                    MetaInfoRow(
                                        "Module",
                                        listOf(session.moduleId, session.moduleName).filter { it.isNotBlank() }.joinToString(" • ")
                                    )
                                }
                                if (session.topicName.isNotBlank()) MetaInfoRow("Topic", session.topicName)
                                if (session.phase.isNotBlank()) MetaInfoRow("Phase", session.phase)
                                if (session.estimatedTime.isNotBlank()) MetaInfoRow("Est. Time", session.estimatedTime)
                                if (session.dayFocus.isNotBlank()) MetaInfoRow("Focus", session.dayFocus)
                            }
                        }
                    }

                    // Timing & Time Limit Planner
                    Text(
                        text = "Schedule & Time Limit",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    // Date stepper
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = {
                            runCatching { LocalDate.parse(dateIso).minusDays(1).toString() }.getOrNull()?.let { dateIso = it }
                        }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous day")
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = formatPlannedDateLabel(dateIso, todayIso),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = dateIso,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            runCatching { LocalDate.parse(dateIso).plusDays(1).toString() }.getOrNull()?.let { dateIso = it }
                        }) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next day")
                        }
                    }

                    // Start / End time pickers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, m ->
                                        val nextStart = (h * 60 + m).coerceIn(0, 23 * 60 + 30)
                                        val prevDur = (endMin - startMin).coerceAtLeast(15)
                                        startMin = nextStart
                                        endMin = (nextStart + prevDur).coerceAtMost(24 * 60 - 1)
                                    },
                                    startMin / 60,
                                    startMin % 60,
                                    settings.use24HourTime
                                ).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Start: ${formatTimeMinutes(startMin)}", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, m ->
                                        val picked = h * 60 + m
                                        endMin = picked.coerceIn(startMin + 15, 24 * 60 - 1)
                                    },
                                    endMin / 60,
                                    endMin % 60,
                                    settings.use24HourTime
                                ).show()
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("End: ${formatTimeMinutes(endMin)}", maxLines = 1)
                        }
                    }

                    Text(
                        text = "Time Limit (${durationMin} min)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(30, 45, 60, 90, 120)) { mins ->
                            LumaFilterPill(
                                label = if (mins >= 60 && mins % 60 == 0) "${mins / 60}h" else "${mins}m",
                                selected = durationMin == mins,
                                onClick = { endMin = (startMin + mins).coerceAtMost(24 * 60 - 1) }
                            )
                        }
                    }

                    LumaDivider()

                    // Reminders, Flash & Audio Alerts
                    Text(
                        text = "Reminders, Flash & Alerts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Remind before start", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(0, 5, 10, 15, 30, 60)) { mins ->
                            LumaFilterPill(
                                label = if (mins == 0) "At start" else "${mins}m before",
                                selected = remindBefore == mins,
                                onClick = { remindBefore = mins }
                            )
                        }
                    }

                    SheetToggleRow("Notification", "Show Android notification before & at start", useNotification) { useNotification = it }
                    SheetToggleRow("Flash at Start", "Pop up Luma Flash banner when session starts", useFlashStart) { useFlashStart = it }
                    SheetToggleRow("Flash at End Time", "Prompt Completed / Not Done (-5) / Snooze when time ends", useFlashEnd) { useFlashEnd = it }
                    SheetToggleRow("Vibrate", "Vibrate when reminder or end-check fires", vibrateEnabled) { vibrateEnabled = it }
                    SheetToggleRow("Sound", "Play reminder sound / TTS", soundEnabled) { soundEnabled = it }

                    OutlinedButton(
                        onClick = { showAlarmPicker = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Alert Voice / Sound: ${alarmChoiceLabel(alarmMode, toneTitle)}", maxLines = 1)
                    }

                    Text("End-Check Snooze Duration", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15).forEach { sm ->
                            LumaFilterPill(
                                label = "${sm} min",
                                selected = snoozeMinutes == sm,
                                onClick = { snoozeMinutes = sm }
                            )
                        }
                    }

                    LumaDivider()

                    // Session Review & Notes (Two-Way Sync with Bytewise)
                    Text(
                        text = "Session Review & Notes",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.cardSoftBg,
                        border = BorderStroke(0.75.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (existingReview != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Rating: ${"%.1f".format(existingReview.rating)}/5 • Understanding: ${existingReview.understandingRating}/5",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (existingReview.needsRevision) {
                                        LumaPillBadge(label = "Revise", color = ext.warning)
                                    }
                                }
                                if (existingReview.writtenReview.isNotBlank()) {
                                    Text(
                                        text = existingReview.writtenReview,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (existingReview.personalNotes.isNotBlank()) {
                                    Text(
                                        text = "Notes: ${existingReview.personalNotes}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Text(
                                    text = "Record understanding, difficulty, takeaways, revision flag & personal notes for this Bytewise session.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    onDismiss()
                                    onOpenReview(existingReview, displayTitle, eventId)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("bytewise_sheet_review_btn")
                            ) {
                                Icon(Icons.Rounded.RateReview, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (existingReview != null) "Edit Review & Notes" else "Write Review & Notes")
                            }
                        }
                    }
                }

                LumaDivider()

                // Footer Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenBytewiseApp()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Text("Bytewise")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            onSavePlan(
                                session.planItemId,
                                session.day,
                                session.sessionId,
                                session.title,
                                session.moduleName,
                                session.topicName,
                                session.phase,
                                session.dayFocus,
                                dateIso,
                                startMin,
                                endMin,
                                remindBefore,
                                useNotification,
                                useFlashStart,
                                useFlashEnd,
                                soundEnabled,
                                vibrateEnabled,
                                alarmMode,
                                if (alarmMode == AlarmPlayer.MODE_TONE) toneUri.ifBlank { null } else null,
                                snoozeMinutes,
                                session.completed
                            )
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("bytewise_sheet_save_btn")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Save Schedule")
                    }
                }
            }
        }
    }

    if (showAlarmPicker) {
        AlarmSoundPickerDialog(
            tones = tones,
            selectedMode = alarmMode,
            selectedToneUri = toneUri,
            onPick = { mode, uri, title ->
                alarmMode = mode
                toneUri = uri
                toneTitle = title
                showAlarmPicker = false
            },
            onDismiss = { showAlarmPicker = false }
        )
    }
}

@Composable
private fun SheetToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun MetaInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(74.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = if (label == "Est. Time") MonoFontFamily else MaterialTheme.typography.bodySmall.fontFamily
            ),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
