package io.github.impostor343.luma.ui.screens.alarm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.impostor343.luma.data.db.AlarmDays
import io.github.impostor343.luma.data.db.AlarmEntity
import io.github.impostor343.luma.reminders.AlarmPlayer
import io.github.impostor343.luma.ui.AlarmViewModel
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaEmptyState
import io.github.impostor343.luma.ui.components.LumaPrimaryButton
import io.github.impostor343.luma.ui.components.LumaScreenHeader
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** The Alarm tab: list of alarms with on/off switches, plus add and edit. */
@Composable
fun AlarmScreen(vm: AlarmViewModel = viewModel()) {
    val alarms by vm.alarms.collectAsState()
    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        LumaScreenHeader(
            eyebrow = "Schedule",
            title = "Alarms"
        ) {
            LumaPrimaryButton(
                text = "Add alarm",
                icon = Icons.Rounded.Add,
                onClick = { editing = null; showEditor = true }
            )
        }
        Spacer(Modifier.height(14.dp))

        if (alarms.isEmpty()) {
            LumaEmptyState(
                title = "No alarms set",
                subtitle = "Alarms ring at the set time even when the screen is off, and stop automatically after 5 minutes.",
                actionLabel = "Add Alarm",
                onAction = { editing = null; showEditor = true },
                icon = Icons.Rounded.Alarm
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(alarms, key = { it.id }) { alarm ->
                    AlarmRow(
                        alarm = alarm,
                        onToggle = { vm.save(alarm.copy(enabled = it)) },
                        onEdit = { editing = alarm; showEditor = true },
                        onDelete = { vm.delete(alarm) }
                    )
                }
            }
        }
    }

    if (showEditor) {
        AlarmEditorDialog(
            initial = editing,
            onSave = { vm.save(it); showEditor = false },
            onDismiss = { showEditor = false }
        )
    }
}

@Composable
private fun AlarmRow(
    alarm: AlarmEntity,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    LumaCard(
        containerColor = if (alarm.enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onEdit
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = formatTime(alarm.hour, alarm.minute),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (alarm.enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = (alarm.label.ifBlank { "Alarm" }) + " • " + AlarmDays.summary(alarm.repeatDays) +
                        " • " + soundText(alarm.soundMode, alarm.soundUri, null),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = alarm.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Delete alarm",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmEditorDialog(
    initial: AlarmEntity?,
    onSave: (AlarmEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val tones = remember { AlarmPlayer.listTones(context) }
    val timeState = rememberTimePickerState(
        initialHour = initial?.hour ?: 7,
        initialMinute = initial?.minute ?: 0,
        is24Hour = false
    )
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var soundMode by remember { mutableStateOf(initial?.soundMode ?: AlarmPlayer.MODE_TONE) }
    var soundUri by remember { mutableStateOf(initial?.soundUri ?: "") }
    var showPicker by remember { mutableStateOf(false) }
    var days by remember { mutableStateOf(AlarmDays.parse(initial?.repeatDays.orEmpty())) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                if (initial == null) "New alarm" else "Edit alarm",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                TimePicker(state = timeState)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showPicker = true },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Sound: " + soundText(soundMode, soundUri, tones))
                }
                Spacer(Modifier.height(12.dp))
                Text("Repeat", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    DAY_LETTERS.forEachIndexed { index, letter ->
                        val day = index + 1
                        val selected = day in days
                        Surface(
                            onClick = { days = if (selected) days - day else days + day },
                            modifier = Modifier.weight(1f).height(38.dp),
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    letter,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { days = emptySet() }) { Text("Once") }
                    TextButton(onClick = { days = AlarmDays.WEEKDAYS }) { Text("Weekdays") }
                    TextButton(onClick = { days = AlarmDays.ALL }) { Text("Every day") }
                }
                Text(
                    if (days.isEmpty()) "Rings once at the next set time, then turns off."
                    else "Repeats: ${AlarmDays.summary(AlarmDays.toCsv(days))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    onSave(
                        AlarmEntity(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            hour = timeState.hour,
                            minute = timeState.minute,
                            label = label.trim(),
                            enabled = initial?.enabled ?: true,
                            soundMode = soundMode,
                            soundUri = if (soundMode == AlarmPlayer.MODE_TONE && soundUri.isNotBlank()) soundUri else null,
                            repeatDays = AlarmDays.toCsv(days)
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showPicker) {
        AlarmSoundPicker(
            tones = tones,
            selectedMode = soundMode,
            selectedUri = soundUri,
            onPick = { mode, uri ->
                soundMode = mode
                soundUri = uri
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun AlarmSoundPicker(
    tones: List<io.github.impostor343.luma.reminders.AlarmTone>,
    selectedMode: String,
    selectedUri: String,
    onPick: (mode: String, uri: String) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalLumaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        confirmButton = {
            Button(onClick = onDismiss, shape = RoundedCornerShape(12.dp)) { Text("Done") }
        },
        title = { Text("Alarm sound", fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                item {
                    PickerRow("Default alarm tone", selectedMode == AlarmPlayer.MODE_TONE && selectedUri.isBlank()) {
                        onPick(AlarmPlayer.MODE_TONE, "")
                    }
                }
                item {
                    PickerRow("Read aloud (speaks the label)", selectedMode == AlarmPlayer.MODE_READ_ALOUD) {
                        onPick(AlarmPlayer.MODE_READ_ALOUD, "")
                    }
                }
                item {
                    PickerRow("Vibrate only", selectedMode == AlarmPlayer.MODE_VIBRATE_ONLY) {
                        onPick(AlarmPlayer.MODE_VIBRATE_ONLY, "")
                    }
                }
                items(tones) { tone ->
                    PickerRow(
                        tone.title.ifBlank { "Unnamed tone" },
                        selectedMode == AlarmPlayer.MODE_TONE && selectedUri == tone.uri
                    ) {
                        onPick(AlarmPlayer.MODE_TONE, tone.uri)
                    }
                }
            }
        }
    )
}

@Composable
private fun PickerRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")

private fun formatTime(hour: Int, minute: Int): String =
    LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))

private fun soundText(mode: String, uri: String?, tones: List<io.github.impostor343.luma.reminders.AlarmTone>?): String = when (mode) {
    AlarmPlayer.MODE_READ_ALOUD -> "Read aloud"
    AlarmPlayer.MODE_VIBRATE_ONLY -> "Vibrate only"
    else -> if (uri.isNullOrBlank()) "Default alarm tone"
    else tones?.firstOrNull { it.uri == uri }?.title ?: "Chosen tone"
}
