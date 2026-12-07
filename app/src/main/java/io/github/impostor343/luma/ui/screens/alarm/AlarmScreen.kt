package io.github.impostor343.luma.ui.screens.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.impostor343.luma.alarms.AlarmScheduler
import io.github.impostor343.luma.data.db.AlarmDays
import io.github.impostor343.luma.data.db.AlarmEntity
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.reminders.AlarmPlayer
import io.github.impostor343.luma.reminders.AlarmTone
import io.github.impostor343.luma.ui.AlarmViewModel
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaEmptyState
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.components.LumaPrimaryButton
import io.github.impostor343.luma.ui.components.LumaScreenHeader
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Google Clock–style Alarm tab in Luma's UI:
 * - Live "Next alarm in X hours and Y minutes" countdown header
 * - Expandable alarm cards with inline time tap, 7-day repeat circles, label editor,
 *   sound picker (Tones / Read aloud TTS / Vibrate only) with live preview, vibrate toggle,
 *   gradual volume increase, per-alarm snooze length, dismiss-upcoming (skip next), duplicate & delete with Undo
 * - Preserves all Luma alarm rules (exact AlarmClock scheduling, 5m auto-silence, outcome logging)
 */
@Composable
fun AlarmScreen(
    use24HourTime: Boolean = false,
    weekStartsMonday: Boolean = true,
    vm: AlarmViewModel = viewModel()
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val alarms by vm.alarms.collectAsState()
    val statusBanner by vm.statusBanner.collectAsState()
    val tones = remember { AlarmPlayer.listTones(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var expandedId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var timeEditTarget by remember { mutableStateOf<AlarmEntity?>(null) }
    var labelEditTarget by remember { mutableStateOf<AlarmEntity?>(null) }
    var soundPickerTarget by remember { mutableStateOf<AlarmEntity?>(null) }

    // Live ticker for countdown header (updates every 30s)
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
        vm.clearStatusBanner()
    }

    val nextAlarmInfo = remember(alarms, nowMs) {
        alarms.filter { it.enabled }
            .map { it to AlarmScheduler.nextTriggerMillis(it, nowMs) }
            .minByOrNull { it.second }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            LumaScreenHeader(
                eyebrow = "Clock",
                title = "Alarms"
            ) {
                LumaPrimaryButton(
                    text = "Add",
                    icon = Icons.Rounded.Add,
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("alarm_add_button")
                )
            }
            Spacer(Modifier.height(12.dp))

            // Google Clock–style Next Alarm Countdown Banner
            LumaCard(
                containerColor = if (nextAlarmInfo != null) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (ext.isDark) 0.42f else 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                borderColor = if (nextAlarmInfo != null) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                } else {
                    ext.cardBorder
                },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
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
                            .background(
                                if (nextAlarmInfo != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (nextAlarmInfo != null) Icons.Rounded.AlarmOn else Icons.Rounded.AlarmOff,
                            contentDescription = null,
                            tint = if (nextAlarmInfo != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (nextAlarmInfo != null) {
                            val (nextAlarm, triggerAt) = nextAlarmInfo
                            val zoned = Instant.ofEpochMilli(triggerAt).atZone(LumaTime.zone())
                            val dayLabel = zoned.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()))
                            Text(
                                text = "Alarm in ${AlarmScheduler.formatTimeUntil(triggerAt, nowMs)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$dayLabel • ${formatTime(nextAlarm.hour, nextAlarm.minute, use24HourTime)}" +
                                    if (nextAlarm.label.isNotBlank()) " • ${nextAlarm.label}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "All alarms are off",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Turn on an alarm or tap Add to schedule a wake-up or reminder.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (alarms.isEmpty()) {
                LumaEmptyState(
                    title = "No alarms set",
                    subtitle = "Rings on time even with the screen off. Supports alarm tones, read-aloud label, and vibrate-only mode.",
                    actionLabel = "Add Alarm",
                    onAction = { showCreateDialog = true },
                    icon = Icons.Rounded.Alarm
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(alarms, key = { it.id }) { alarm ->
                        GoogleClockAlarmCard(
                            alarm = alarm,
                            expanded = expandedId == alarm.id,
                            tones = tones,
                            use24HourTime = use24HourTime,
                            weekStartsMonday = weekStartsMonday,
                            nowMs = nowMs,
                            onToggleExpand = {
                                expandedId = if (expandedId == alarm.id) null else alarm.id
                            },
                            onToggleEnabled = { enabled -> vm.toggleEnabled(alarm, enabled) },
                            onEditTime = { timeEditTarget = alarm },
                            onEditLabel = { labelEditTarget = alarm },
                            onEditSound = { soundPickerTarget = alarm },
                            onUpdate = { updated, announce -> vm.save(updated, announceNext = announce) },
                            onSkipNext = { vm.skipNextOccurrence(alarm) },
                            onCancelSkip = { vm.cancelSkip(alarm) },
                            onDuplicate = { vm.duplicate(alarm) },
                            onDelete = {
                                val removed = alarm
                                if (expandedId == removed.id) expandedId = null
                                vm.delete(removed)
                                scope.launch {
                                    val res = snackbarHostState.showSnackbar(
                                        message = "Alarm deleted",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        vm.restore(removed)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 90.dp, start = 16.dp, end = 16.dp)
        )
    }

    if (showCreateDialog) {
        NewAlarmDialog(
            tones = tones,
            use24HourTime = use24HourTime,
            weekStartsMonday = weekStartsMonday,
            onSave = { newAlarm ->
                vm.save(newAlarm, announceNext = true)
                expandedId = newAlarm.id
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    timeEditTarget?.let { target ->
        TimeEditDialog(
            initialHour = target.hour,
            initialMinute = target.minute,
            use24HourTime = use24HourTime,
            onConfirm = { h, m ->
                vm.save(target.copy(hour = h, minute = m, enabled = true, skipUntilMillis = 0L), announceNext = true)
                timeEditTarget = null
            },
            onDismiss = { timeEditTarget = null }
        )
    }

    labelEditTarget?.let { target ->
        LabelEditDialog(
            initial = target.label,
            onConfirm = { newLabel ->
                vm.save(target.copy(label = newLabel.trim()), announceNext = false)
                labelEditTarget = null
            },
            onDismiss = { labelEditTarget = null }
        )
    }

    soundPickerTarget?.let { target ->
        AlarmSoundPickerDialog(
            tones = tones,
            selectedMode = target.soundMode,
            selectedUri = target.soundUri.orEmpty(),
            labelForSpeech = target.label.ifBlank { "Alarm" },
            onPick = { mode, uri ->
                vm.save(
                    target.copy(
                        soundMode = mode,
                        soundUri = if (mode == AlarmPlayer.MODE_TONE && uri.isNotBlank()) uri else null,
                        vibrate = if (mode == AlarmPlayer.MODE_VIBRATE_ONLY) true else target.vibrate
                    ),
                    announceNext = false
                )
                soundPickerTarget = null
            },
            onDismiss = { soundPickerTarget = null }
        )
    }
}

@Composable
private fun GoogleClockAlarmCard(
    alarm: AlarmEntity,
    expanded: Boolean,
    tones: List<AlarmTone>,
    use24HourTime: Boolean,
    weekStartsMonday: Boolean,
    nowMs: Long,
    onToggleExpand: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onEditTime: () -> Unit,
    onEditLabel: () -> Unit,
    onEditSound: () -> Unit,
    onUpdate: (AlarmEntity, Boolean) -> Unit,
    onSkipNext: () -> Unit,
    onCancelSkip: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalLumaColors.current
    val days = remember(alarm.repeatDays) { AlarmDays.parse(alarm.repeatDays) }
    val isSkipped = alarm.enabled && alarm.skipUntilMillis > nowMs
    val soundLabel = remember(alarm.soundMode, alarm.soundUri, tones) {
        soundText(alarm.soundMode, alarm.soundUri, tones)
    }
    val orderedWeekdays = remember(weekStartsMonday) {
        if (weekStartsMonday) listOf(1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S", 7 to "S")
        else listOf(7 to "S", 1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S")
    }

    LumaCard(
        containerColor = if (alarm.enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
        borderColor = if (expanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else ext.cardBorder,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onToggleExpand
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Top Row: Label (or "Add label" when expanded) + Expand chevron
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onEditLabel)
                        .padding(vertical = 2.dp)
                ) {
                    if (alarm.label.isNotBlank()) {
                        Icon(
                            Icons.Rounded.Label,
                            contentDescription = null,
                            tint = if (alarm.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = alarm.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (alarm.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (expanded) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Add label",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = AlarmDays.summary(alarm.repeatDays),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .clickable(onClick = onToggleExpand),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Main Row: Huge Google Clock Time (tappable to change time!) + Material3 Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onEditTime)
                        .padding(end = 8.dp, top = 2.dp, bottom = 2.dp)
                ) {
                    if (use24HourTime) {
                        Text(
                            text = "%02d:%02d".format(Locale.US, alarm.hour, alarm.minute),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp
                            ),
                            color = if (alarm.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val h12 = when {
                            alarm.hour == 0 -> 12
                            alarm.hour > 12 -> alarm.hour - 12
                            else -> alarm.hour
                        }
                        val ampm = if (alarm.hour < 12) "AM" else "PM"
                        Text(
                            text = "%d:%02d".format(Locale.US, h12, alarm.minute),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp
                            ),
                            color = if (alarm.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = ampm,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (alarm.enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.padding(bottom = 5.dp)
                        )
                    }
                }

                Switch(
                    checked = alarm.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("alarm_switch_${alarm.id}")
                )
            }

            // Summary Subtitle Row (schedule + sound mode + skip status)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val scheduleText = if (alarm.enabled && days.isEmpty()) {
                    val trigger = AlarmScheduler.nextTriggerMillis(alarm, nowMs)
                    val triggerDate = Instant.ofEpochMilli(trigger).atZone(LumaTime.zone()).toLocalDate()
                    val today = Instant.ofEpochMilli(nowMs).atZone(LumaTime.zone()).toLocalDate()
                    if (triggerDate == today) "Today" else "Tomorrow"
                } else {
                    AlarmDays.summary(alarm.repeatDays)
                }
                Text(
                    text = scheduleText,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                Icon(
                    imageVector = modeIcon(alarm.soundMode),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = if (alarm.enabled) 0.9f else 0.55f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = soundLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSkipped) {
                    LumaPillBadge(label = "Next skipped", color = ext.warning)
                }
            }

            // =========================================================================
            // Expanded Google Clock Inline Controls
            // =========================================================================
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LumaDivider()

                    // 7-day circular weekday selector + quick presets
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            orderedWeekdays.forEach { (dayInt, letter) ->
                                val selected = dayInt in days
                                Surface(
                                    onClick = {
                                        val nextDays = if (selected) days - dayInt else days + dayInt
                                        onUpdate(
                                            alarm.copy(repeatDays = AlarmDays.toCsv(nextDays), skipUntilMillis = 0L),
                                            alarm.enabled
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp),
                                    shape = CircleShape,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = letter,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            PresetChip("Once", days.isEmpty()) {
                                onUpdate(alarm.copy(repeatDays = "", skipUntilMillis = 0L), alarm.enabled)
                            }
                            PresetChip("Weekdays", days == AlarmDays.WEEKDAYS) {
                                onUpdate(alarm.copy(repeatDays = AlarmDays.toCsv(AlarmDays.WEEKDAYS), skipUntilMillis = 0L), alarm.enabled)
                            }
                            PresetChip("Weekends", days == AlarmDays.WEEKENDS) {
                                onUpdate(alarm.copy(repeatDays = AlarmDays.toCsv(AlarmDays.WEEKENDS), skipUntilMillis = 0L), alarm.enabled)
                            }
                            PresetChip("Every day", days == AlarmDays.ALL) {
                                onUpdate(alarm.copy(repeatDays = AlarmDays.toCsv(AlarmDays.ALL), skipUntilMillis = 0L), alarm.enabled)
                            }
                        }
                    }

                    // Sound & Mode row (Tone / Read Aloud / Vibrate Only)
                    Surface(
                        onClick = onEditSound,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = modeIcon(alarm.soundMode),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Alarm sound & mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = soundLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Vibrate toggle (always on for Vibrate Only, optional for Tone / Read Aloud)
                    val isVibrateOnly = alarm.soundMode == AlarmPlayer.MODE_VIBRATE_ONLY
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.Vibration,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text("Vibrate", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                if (isVibrateOnly) {
                                    Text(
                                        "Always on in Vibrate only mode",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Switch(
                            checked = if (isVibrateOnly) true else alarm.vibrate,
                            enabled = !isVibrateOnly,
                            onCheckedChange = { onUpdate(alarm.copy(vibrate = it), false) }
                        )
                    }

                    // Gradual Volume Increase (available in Tone mode)
                    if (alarm.soundMode == AlarmPlayer.MODE_TONE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text("Gradual volume increase", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        "Gently raises tone volume over 30 seconds",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = alarm.gradualVolume,
                                onCheckedChange = { onUpdate(alarm.copy(gradualVolume = it), false) }
                            )
                        }
                    }

                    // Snooze Duration Selector (5m, 10m, 15m, 20m, 30m)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Snooze,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Snooze length", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            listOf(5, 10, 15, 20, 30).forEach { sm ->
                                PresetChip("${sm}m", alarm.snoozeMinutes == sm) {
                                    onUpdate(alarm.copy(snoozeMinutes = sm), false)
                                }
                            }
                        }
                    }

                    // Skip Next (Dismiss upcoming) for enabled repeating alarms
                    if (alarm.enabled && days.isNotEmpty()) {
                        Surface(
                            onClick = { if (isSkipped) onCancelSkip() else onSkipNext() },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSkipped) ext.warning.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.75.dp, if (isSkipped) ext.warning.copy(alpha = 0.45f) else ext.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSkipped) Icons.Rounded.Restore else Icons.Rounded.AlarmOff,
                                    contentDescription = null,
                                    tint = if (isSkipped) ext.warning else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isSkipped) "Restore skipped alarm" else "Dismiss upcoming alarm",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    LumaDivider()

                    // Footer Actions: Duplicate + Delete
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDuplicate) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Duplicate")
                        }
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = ext.danger)
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
        border = BorderStroke(
            width = if (selected) 1.1.dp else 0.8.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewAlarmDialog(
    tones: List<AlarmTone>,
    use24HourTime: Boolean,
    weekStartsMonday: Boolean,
    onSave: (AlarmEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val nowTime = remember { LocalTime.now(LumaTime.zone()).plusMinutes(5) }
    val timeState = rememberTimePickerState(
        initialHour = nowTime.hour,
        initialMinute = nowTime.minute,
        is24Hour = use24HourTime
    )
    var useKeyboardInput by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf("") }
    var soundMode by remember { mutableStateOf(AlarmPlayer.MODE_TONE) }
    var soundUri by remember { mutableStateOf("") }
    var vibrate by remember { mutableStateOf(true) }
    var gradualVolume by remember { mutableStateOf(false) }
    var snoozeMinutes by remember { mutableIntStateOf(10) }
    var days by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showSoundPicker by remember { mutableStateOf(false) }

    val orderedWeekdays = remember(weekStartsMonday) {
        if (weekStartsMonday) listOf(1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S", 7 to "S")
        else listOf(7 to "S", 1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("New alarm", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = { useKeyboardInput = !useKeyboardInput }) {
                    Icon(
                        imageVector = if (useKeyboardInput) Icons.Rounded.AccessTime else Icons.Rounded.Keyboard,
                        contentDescription = if (useKeyboardInput) "Switch to clock dial" else "Switch to keyboard input"
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (useKeyboardInput) {
                        TimeInput(state = timeState)
                    } else {
                        TimePicker(state = timeState)
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (spoken in Read aloud mode)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Repeat", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    orderedWeekdays.forEach { (dayInt, letter) ->
                        val selected = dayInt in days
                        Surface(
                            onClick = { days = if (selected) days - dayInt else days + dayInt },
                            modifier = Modifier.weight(1f).height(36.dp),
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = letter,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PresetChip("Once", days.isEmpty()) { days = emptySet() }
                    PresetChip("Weekdays", days == AlarmDays.WEEKDAYS) { days = AlarmDays.WEEKDAYS }
                    PresetChip("Every day", days == AlarmDays.ALL) { days = AlarmDays.ALL }
                }

                OutlinedButton(
                    onClick = { showSoundPicker = true },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(modeIcon(soundMode), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = soundText(soundMode, soundUri, tones),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (soundMode != AlarmPlayer.MODE_VIBRATE_ONLY) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Vibrate", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = vibrate, onCheckedChange = { vibrate = it })
                    }
                }
                if (soundMode == AlarmPlayer.MODE_TONE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Gradual volume increase", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = gradualVolume, onCheckedChange = { gradualVolume = it })
                    }
                }

                Text("Snooze length", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(5, 10, 15, 20, 30).forEach { sm ->
                        PresetChip("${sm}m", snoozeMinutes == sm) { snoozeMinutes = sm }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    onSave(
                        AlarmEntity(
                            id = UUID.randomUUID().toString(),
                            hour = timeState.hour,
                            minute = timeState.minute,
                            label = label.trim(),
                            enabled = true,
                            soundMode = soundMode,
                            soundUri = if (soundMode == AlarmPlayer.MODE_TONE && soundUri.isNotBlank()) soundUri else null,
                            repeatDays = AlarmDays.toCsv(days),
                            vibrate = if (soundMode == AlarmPlayer.MODE_VIBRATE_ONLY) true else vibrate,
                            snoozeMinutes = snoozeMinutes,
                            gradualVolume = if (soundMode == AlarmPlayer.MODE_TONE) gradualVolume else false,
                            skipUntilMillis = 0L
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showSoundPicker) {
        AlarmSoundPickerDialog(
            tones = tones,
            selectedMode = soundMode,
            selectedUri = soundUri,
            labelForSpeech = label.ifBlank { "Alarm" },
            onPick = { mode, uri ->
                soundMode = mode
                soundUri = uri
                if (mode == AlarmPlayer.MODE_VIBRATE_ONLY) vibrate = true
                showSoundPicker = false
            },
            onDismiss = { showSoundPicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeEditDialog(
    initialHour: Int,
    initialMinute: Int,
    use24HourTime: Boolean,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val timeState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = use24HourTime
    )
    var useKeyboardInput by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Set time", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = { useKeyboardInput = !useKeyboardInput }) {
                    Icon(
                        imageVector = if (useKeyboardInput) Icons.Rounded.AccessTime else Icons.Rounded.Keyboard,
                        contentDescription = if (useKeyboardInput) "Clock dial" else "Keyboard input"
                    )
                }
            }
        },
        text = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (useKeyboardInput) TimeInput(state = timeState) else TimePicker(state = timeState)
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = { onConfirm(timeState.hour, timeState.minute) }
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun LabelEditDialog(
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Alarm label", fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("e.g., Morning workout, DSA session") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(shape = RoundedCornerShape(12.dp), onClick = { onConfirm(draft) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AlarmSoundPickerDialog(
    tones: List<AlarmTone>,
    selectedMode: String,
    selectedUri: String,
    labelForSpeech: String,
    onPick: (mode: String, uri: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var curMode by remember { mutableStateOf(selectedMode) }
    var curUri by remember { mutableStateOf(selectedUri) }

    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var previewTts by remember { mutableStateOf<TextToSpeech?>(null) }

    fun stopPreview() {
        runCatching { previewPlayer?.stop() }
        previewPlayer?.release()
        previewPlayer = null
        previewTts?.stop()
        previewTts?.shutdown()
        previewTts = null
    }

    fun playTonePreview(uriString: String?) {
        stopPreview()
        runCatching {
            val uri: Uri = if (!uriString.isNullOrBlank()) Uri.parse(uriString)
            else RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            previewPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                prepare()
                start()
            }
        }
    }

    fun playSpeechPreview() {
        stopPreview()
        previewTts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                previewTts?.language = Locale.getDefault()
                previewTts?.speak("Alarm. $labelForSpeech", TextToSpeech.QUEUE_FLUSH, null, "preview")
            }
        }
    }

    fun pulseVibrate() {
        stopPreview()
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vib.vibrate(VibrationEffect.createOneShot(220, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    AlertDialog(
        onDismissRequest = {
            stopPreview()
            onDismiss()
        },
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        confirmButton = {
            Button(
                onClick = {
                    stopPreview()
                    onPick(curMode, curUri)
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Done") }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    stopPreview()
                    onDismiss()
                }
            ) { Text("Cancel") }
        },
        title = {
            Column {
                Text("Alarm sound", fontWeight = FontWeight.Bold)
                Text(
                    "Tap any option to preview",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                item {
                    SoundOptionRow(
                        icon = Icons.Rounded.RecordVoiceOver,
                        label = "Read aloud (speaks the label)",
                        selected = curMode == AlarmPlayer.MODE_READ_ALOUD,
                        onClick = {
                            curMode = AlarmPlayer.MODE_READ_ALOUD
                            curUri = ""
                            playSpeechPreview()
                        }
                    )
                }
                item {
                    SoundOptionRow(
                        icon = Icons.Rounded.Vibration,
                        label = "Vibrate only",
                        selected = curMode == AlarmPlayer.MODE_VIBRATE_ONLY,
                        onClick = {
                            curMode = AlarmPlayer.MODE_VIBRATE_ONLY
                            curUri = ""
                            pulseVibrate()
                        }
                    )
                }
                item {
                    SoundOptionRow(
                        icon = Icons.Rounded.NotificationsActive,
                        label = "Default alarm tone",
                        selected = curMode == AlarmPlayer.MODE_TONE && curUri.isBlank(),
                        onClick = {
                            curMode = AlarmPlayer.MODE_TONE
                            curUri = ""
                            playTonePreview(null)
                        }
                    )
                }
                if (tones.isNotEmpty()) {
                    item {
                        LumaDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Text(
                            text = "DEVICE TONES",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }
                items(tones) { tone ->
                    SoundOptionRow(
                        icon = Icons.Rounded.MusicNote,
                        label = tone.title.ifBlank { "Unnamed tone" },
                        selected = curMode == AlarmPlayer.MODE_TONE && curUri == tone.uri,
                        onClick = {
                            curMode = AlarmPlayer.MODE_TONE
                            curUri = tone.uri
                            playTonePreview(tone.uri)
                        }
                    )
                }
            }
        }
    )
}

@Composable
private fun SoundOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun modeIcon(mode: String) = when (mode) {
    AlarmPlayer.MODE_READ_ALOUD -> Icons.Rounded.RecordVoiceOver
    AlarmPlayer.MODE_VIBRATE_ONLY -> Icons.Rounded.Vibration
    else -> Icons.Rounded.MusicNote
}

private fun formatTime(hour: Int, minute: Int, use24h: Boolean): String {
    val pattern = if (use24h) "HH:mm" else "h:mm a"
    return LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(pattern, Locale.US))
}

private fun soundText(mode: String, uri: String?, tones: List<AlarmTone>?): String = when (mode) {
    AlarmPlayer.MODE_READ_ALOUD -> "Read aloud"
    AlarmPlayer.MODE_VIBRATE_ONLY -> "Vibrate only"
    else -> if (uri.isNullOrBlank()) "Default alarm tone"
    else tones?.firstOrNull { it.uri == uri }?.title ?: "Chosen tone"
}
