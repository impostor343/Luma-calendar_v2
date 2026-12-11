package io.github.impostor343.luma.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.ReminderRuleEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.MainCategory
import io.github.impostor343.luma.data.model.TimeMode
import io.github.impostor343.luma.data.model.ReminderUnit
import io.github.impostor343.luma.domain.CollegeImportParser
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.reminders.AlarmPlayer
import io.github.impostor343.luma.reminders.AlarmTone
import io.github.impostor343.luma.ui.components.CategoryPill
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.formatTimeRange
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.categoryColor
import java.time.LocalDate
import java.util.UUID

@Composable
fun EventDetailDialog(
    event: CalendarEventEntity,
    reminders: List<ReminderRuleEntity>,
    customColors: Map<String, String>,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onToggleComplete: () -> Unit,
    onDelete: () -> Unit,
    onWriteReview: (() -> Unit)?
) {
    val category = EventCategory.fromNameOrDefault(event.category)
    val color = categoryColor(event.category, customColors)

    Dialog(onDismissRequest = onDismiss) {
        LumaCard(contentPadding = PaddingValues(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    CategoryPill(label = category.label, color = color)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = event.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "${event.dateIso} • ${formatTimeRange(event.startTimeMinutes, event.endTimeMinutes)}",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = io.github.impostor343.luma.ui.theme.MonoFontFamily,
                    fontWeight = FontWeight.Medium
                )
            )
            if (event.location.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Location: ${event.location}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (event.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = event.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (reminders.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Reminders (${reminders.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                reminders.forEach { rule ->
                    val mode = if (rule.useFlashInterruption) "Notification + Flash" else "Notification"
                    Text(
                        text = "• ${reminderTimingText(rule.offsetValue, rule.offsetUnit, rule.offsetMinutes)} ($mode)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            if (category.main != MainCategory.EVENT) {
                io.github.impostor343.luma.ui.components.LumaPrimaryButton(
                    text = if (event.isCompleted) "Mark Incomplete" else "Mark Completed",
                    onClick = onToggleComplete,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("event_detail_toggle_complete")
                )
            }

            if (onWriteReview != null) {
                Spacer(Modifier.height(8.dp))
                io.github.impostor343.luma.ui.components.LumaTonalButton(
                    text = if (category == EventCategory.COLLEGE_EXAM) "Write Exam Review" else "Write Review",
                    icon = Icons.Rounded.RateReview,
                    onClick = onWriteReview,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("event_detail_write_review")
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("event_detail_edit"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Edit / Reschedule")
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("event_detail_delete"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete event")
                }
            }
        }
    }
}

@Composable
fun EventEditorDialog(
    initialEvent: CalendarEventEntity?,
    initialDateIso: String,
    initialReminders: List<ReminderRuleEntity>,
    initialStartMinutes: Int? = null,
    initialEndMinutes: Int? = null,
    categoryDefaults: List<ReminderRuleEntity> = emptyList(),
    customColors: Map<String, String>,
    subjects: List<io.github.impostor343.luma.data.db.SubjectEntity> = emptyList(),
    activeSemesterId: String? = null,
    series: List<io.github.impostor343.luma.data.db.SeriesEntity> = emptyList(),
    reviews: List<io.github.impostor343.luma.data.db.ReviewEntity> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (CalendarEventEntity, List<ReminderRuleEntity>) -> Unit
) {
    var title by remember { mutableStateOf(initialEvent?.title.orEmpty()) }
    var description by remember { mutableStateOf(initialEvent?.description.orEmpty()) }
    var category by remember { mutableStateOf(EventCategory.fromNameOrDefault(initialEvent?.category)) }
    var dateIso by remember { mutableStateOf(initialEvent?.dateIso ?: initialDateIso) }
    // Event main category is always date-only; Schedule and Task use start+end; Reminder uses start only.
    val isAllDay = category.main == MainCategory.EVENT
    var startTimeText by remember {
        mutableStateOf(
            initialEvent?.startTimeMinutes?.let { minsToHHmm(it) } ?: initialStartMinutes?.let { minsToHHmm(it) } ?: "09:00"
        )
    }
    var endTimeText by remember {
        mutableStateOf(
            initialEvent?.endTimeMinutes?.let { minsToHHmm(it) } ?: initialEndMinutes?.let { minsToHHmm(it) } ?: "10:00"
        )
    }
    var location by remember { mutableStateOf(initialEvent?.location.orEmpty()) }
    var selectedSubjectId by remember { mutableStateOf(initialEvent?.subjectId) }
    var customTag by remember { mutableStateOf(initialEvent?.customTag.orEmpty()) }
    var isDeadline by remember { mutableStateOf(initialEvent?.isDeadline ?: false) }
    var mainCategory by remember { mutableStateOf(category.main) }
    var earlyFinishAllowed by remember { mutableStateOf(initialEvent?.earlyFinishEnabled ?: false) }
    var earlyFinishOn by remember { mutableStateOf(initialEvent?.earlyFinishEnabled ?: false) }

    val reminders = remember { mutableStateListOf<ReminderRuleEntity>().apply { addAll(initialReminders) } }
    var newRemValue by remember { mutableStateOf("30") }
    var newRemUnit by remember { mutableStateOf(ReminderUnit.MINUTES) }
    var newRemBefore by remember { mutableStateOf(true) }
    var newRemFlash by remember { mutableStateOf(false) }
    var newRemAlarmMode by remember { mutableStateOf(AlarmPlayer.MODE_NONE) }
    var newRemToneUri by remember { mutableStateOf("") }
    var newRemToneTitle by remember { mutableStateOf("") }
    var showAlarmPicker by remember { mutableStateOf(false) }
    val reminderContext = androidx.compose.ui.platform.LocalContext.current
    val systemTones = remember { AlarmPlayer.listTones(reminderContext) }
    val ext = LocalLumaColors.current
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var plannedSeriesRef by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .imePadding()
                .navigationBarsPadding(),
            shape = RoundedCornerShape(28.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (initialEvent == null) "New Event / Task" else "Edit Event",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                LumaDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; errorMsg = null },
                        label = { Text("Title *") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("event_editor_title")
                    )

                    fun pickCategory(cat: EventCategory) {
                        category = cat
                        // New events pick up the category's default reminders (incl. alarm) automatically.
                        if (initialEvent == null) {
                            reminders.clear()
                            val own = categoryDefaults.filter { it.categoryGroup == "CAT_${cat.name}" }
                            val rules = own.ifEmpty { categoryDefaults.filter { it.categoryGroup == cat.reminderGroup.name } }
                            reminders.addAll(
                                rules.map { it.copy(id = "rem_${UUID.randomUUID().toString().take(8)}", eventId = null) }
                            )
                        }
                        if (cat == EventCategory.DEADLINE || cat == EventCategory.ASSIGNMENT || cat == EventCategory.COLLEGE_EXAM) {
                            isDeadline = true
                        }
                    }

                    Text("Main category", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MainCategory.entries) { main ->
                            FilterChip(
                                selected = mainCategory == main,
                                onClick = {
                                    if (mainCategory != main) {
                                        mainCategory = main
                                        pickCategory(EventCategory.inMain(main).first())
                                    }
                                },
                                label = { Text(main.label) },
                                modifier = Modifier.testTag("event_main_${main.name.lowercase()}")
                            )
                        }
                    }

                    Text("Type", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(EventCategory.inMain(mainCategory)) { cat ->
                            val c = categoryColor(cat.name, customColors)
                            FilterChip(
                                selected = category == cat,
                                onClick = { pickCategory(cat) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(c)
                                    )
                                },
                                label = { Text(cat.label) }
                            )
                        }
                    }

                    if (category == EventCategory.SERIES && series.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = ext.cardSoftBg,
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Plan Series Episode",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                io.github.impostor343.luma.ui.screens.reviews.SeriesEpisodePicker(
                                    series = series,
                                    reviews = reviews,
                                    currentTitle = title.substringBefore(" • ").trim(),
                                    episodeRef = plannedSeriesRef,
                                    onPick = { pickedTitle, pickedRef ->
                                        plannedSeriesRef = pickedRef
                                        val formatted = io.github.impostor343.luma.domain.DayViewHelpers.formatSeriesPlanTitle(
                                            pickedTitle,
                                            pickedRef
                                        )
                                        if (formatted.isNotBlank()) {
                                            title = formatted
                                            errorMsg = null
                                        }
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = dateIso,
                        onValueChange = { dateIso = it; errorMsg = null },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val today = LocalDate.now(LumaTime.zone())
                        LumaFilterPill(label = "Today", selected = dateIso == today.toString(), onClick = { dateIso = today.toString() })
                        LumaFilterPill(label = "Tomorrow", selected = dateIso == today.plusDays(1).toString(), onClick = { dateIso = today.plusDays(1).toString() })
                        LumaFilterPill(label = "+7 days", selected = dateIso == today.plusDays(7).toString(), onClick = { dateIso = today.plusDays(7).toString() })
                    }

                    if (!isAllDay) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = startTimeText,
                                onValueChange = { startTimeText = it },
                                label = { Text("Start (e.g. 9:00 AM)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (category.main.timeMode == TimeMode.START_END) {
                                OutlinedTextField(
                                    value = endTimeText,
                                    onValueChange = { endTimeText = it },
                                    label = { Text("End (e.g. 10:00 AM)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Class / Room / Floor (optional)") },
                        placeholder = { Text("e.g. Room 304 • 3rd Floor") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (category.isCollegeRelated || isDeadline) {
                        if (subjects.isNotEmpty()) {
                            Text("Link Subject (for widget initials)", style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    LumaFilterPill(
                                        label = "None",
                                        selected = selectedSubjectId == null,
                                        onClick = { selectedSubjectId = null }
                                    )
                                }
                                items(subjects, key = { it.id }) { sub ->
                                    val subInit = io.github.impostor343.luma.domain.SubjectInitials.resolve(sub)
                                    LumaFilterPill(
                                        label = "$subInit • ${sub.name}",
                                        selected = selectedSubjectId == sub.id,
                                        onClick = {
                                            selectedSubjectId = sub.id
                                            if (location.isBlank()) {
                                                location = listOf(sub.defaultRoom, sub.defaultBuilding)
                                                    .filter { it.isNotBlank() }
                                                    .joinToString(" • ")
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        Text("Widget Tag (Exam, Submission, Lecture, or custom)", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("Exam", "Submission", "Lecture", "Viva", "Quiz")) { preset ->
                                LumaFilterPill(
                                    label = preset,
                                    selected = customTag.equals(preset, ignoreCase = true),
                                    onClick = { customTag = if (customTag.equals(preset, ignoreCase = true)) "" else preset }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = customTag,
                            onValueChange = { customTag = it.take(20) },
                            label = { Text("Custom Tag (optional)") },
                            placeholder = { Text("e.g. Exam, Submission, Practical...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FilterChip(
                            selected = isDeadline,
                            onClick = { isDeadline = !isDeadline },
                            label = { Text("Count as Deadline") }
                        )
                    }

                    Text("Can this task be finished early?", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilterChip(
                            selected = earlyFinishAllowed,
                            onClick = { earlyFinishAllowed = true },
                            label = { Text("Yes") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !earlyFinishAllowed,
                            onClick = { earlyFinishAllowed = false; earlyFinishOn = false },
                            label = { Text("No") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (earlyFinishAllowed) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Early finishing", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(if (earlyFinishOn) "On" else "Off", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.width(8.dp))
                            Switch(checked = earlyFinishOn, onCheckedChange = { earlyFinishOn = it })
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description / Notes") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider()

                    // Multiple Reminders Section (Google-Calendar style)
                    Text(
                        text = "Reminders (${reminders.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    reminders.forEach { r ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = reminderTimingText(r.offsetValue, r.offsetUnit, r.offsetMinutes) +
                                        (if (r.useFlashInterruption) " • Flash" else "") + alarmSuffix(r),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                IconButton(
                                    onClick = { reminders.remove(r) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove reminder", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newRemValue,
                            onValueChange = { newRemValue = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Before") },
                            singleLine = true,
                            modifier = Modifier.width(82.dp)
                        )
                        ReminderUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = newRemUnit == unit,
                                onClick = { newRemUnit = unit },
                                label = { Text(unit.label.take(4)) }
                            )
                        }
                    }

                    FilterChip(
                        selected = newRemValue == "0",
                        onClick = { newRemValue = "0"; newRemUnit = ReminderUnit.MINUTES },
                        label = { Text("Remind at start time") }
                    )

                    OutlinedButton(
                        onClick = { showAlarmPicker = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("event_alarm_picker_btn")
                    ) {
                        Icon(Icons.Rounded.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Alarm: " + alarmChoiceLabel(newRemAlarmMode, newRemToneTitle))
                    }

                    if (showAlarmPicker) {
                        AlarmSoundPickerDialog(
                            tones = systemTones,
                            selectedMode = newRemAlarmMode,
                            selectedToneUri = newRemToneUri,
                            onPick = { mode, uri, title ->
                                newRemAlarmMode = mode
                                newRemToneUri = uri
                                newRemToneTitle = title
                                showAlarmPicker = false
                            },
                            onDismiss = { showAlarmPicker = false }
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = newRemBefore,
                            onClick = { newRemBefore = true },
                            label = { Text("Before start", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !newRemBefore,
                            onClick = { newRemBefore = false },
                            label = { Text("After start", maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FilterChip(
                            selected = newRemFlash,
                            onClick = { newRemFlash = !newRemFlash },
                            label = { Text("Flash Interruption") }
                        )
                        FilledTonalButton(
                            onClick = {
                                val v = newRemValue.toIntOrNull()?.coerceAtLeast(0) ?: 30
                                val mins = (if (newRemBefore) v else -v) * newRemUnit.minutesMultiplier
                                reminders.add(
                                    ReminderRuleEntity(
                                        id = "rem_${UUID.randomUUID().toString().take(8)}",
                                        eventId = initialEvent?.id,
                                        categoryGroup = category.reminderGroup.name,
                                        offsetValue = v,
                                        offsetUnit = newRemUnit.name,
                                        offsetMinutes = mins,
                                        useNotification = true,
                                        useFlashInterruption = newRemFlash,
                                        alarmMode = newRemAlarmMode,
                                        alarmSoundUri = if (newRemAlarmMode == AlarmPlayer.MODE_TONE) newRemToneUri.ifBlank { null } else null
                                    )
                                )
                            },
                            modifier = Modifier.testTag("event_add_reminder_btn")
                        ) {
                            Text("+ Add Reminder")
                        }
                    }

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                LumaDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (title.isBlank()) {
                                errorMsg = "Please enter an event title."
                                return@Button
                            }
                            if (!CollegeImportParser.isValidIsoDate(dateIso.trim())) {
                                errorMsg = "Enter a valid date in YYYY-MM-DD format."
                                return@Button
                            }
                            val startMin = if (isAllDay) null else CollegeImportParser.parseTimeMinutes(startTimeText)
                            val endMin = if (isAllDay || category.main.timeMode != TimeMode.START_END) null else CollegeImportParser.parseTimeMinutes(endTimeText)
                            if (!isAllDay && startMin == null) {
                                errorMsg = "Enter a valid start time (e.g., 9:00 AM or 2:30 PM)."
                                return@Button
                            }
                            if (!isAllDay && category.main.timeMode == TimeMode.START_END) {
                                if (endMin == null) {
                                    errorMsg = "Enter a valid end time (e.g., 10:00 AM or 3:30 PM)."
                                    return@Button
                                }
                                if (startMin != null && endMin <= startMin) {
                                    errorMsg = "End time must be after start time."
                                    return@Button
                                }
                            }
                            val id = initialEvent?.id ?: "evt_${UUID.randomUUID().toString().take(10)}"
                            val saved = CalendarEventEntity(
                                id = id,
                                title = title.trim(),
                                description = description.trim(),
                                category = category.name,
                                dateIso = dateIso.trim(),
                                startTimeMinutes = startMin,
                                endTimeMinutes = endMin,
                                location = location.trim(),
                                isCompleted = initialEvent?.isCompleted ?: false,
                                completedAt = initialEvent?.completedAt,
                                isDeadline = isDeadline,
                                isRoutine = category.main == MainCategory.SCHEDULE,
                                earlyFinishEnabled = earlyFinishAllowed && earlyFinishOn,
                                routineDaysCsv = initialEvent?.routineDaysCsv.orEmpty(),
                                semesterId = initialEvent?.semesterId ?: if (category.isCollegeRelated) activeSemesterId else null,
                                subjectId = selectedSubjectId,
                                colorHexOverride = initialEvent?.colorHexOverride,
                                customTag = customTag.trim(),
                                snoozeCount = initialEvent?.snoozeCount ?: 0,
                                createdAt = initialEvent?.createdAt ?: System.currentTimeMillis()
                            )
                            onSave(saved, reminders.toList())
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("event_editor_save"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save Event")
                    }
                }
            }
        }
    }
}

private fun minsToHHmm(mins: Int): String {
    val h = (mins / 60).coerceIn(0, 23)
    val m = (mins % 60).coerceIn(0, 59)
    return io.github.impostor343.luma.scoring.LumaScoring.formatClock(h * 60 + m)
}

private fun alarmSuffix(r: ReminderRuleEntity): String = when (r.alarmMode) {
    AlarmPlayer.MODE_READ_ALOUD -> " • Read aloud"
    AlarmPlayer.MODE_VIBRATE_ONLY -> " • Vibrate only"
    AlarmPlayer.MODE_TONE -> " • Alarm tone"
    else -> ""
}

internal fun alarmChoiceLabel(mode: String, toneTitle: String): String = when (mode) {
    AlarmPlayer.MODE_READ_ALOUD -> "Read aloud"
    AlarmPlayer.MODE_VIBRATE_ONLY -> "Vibrate only"
    AlarmPlayer.MODE_TONE -> toneTitle.ifBlank { "Tone" }
    else -> "None"
}

@Composable
internal fun AlarmSoundPickerDialog(
    tones: List<AlarmTone>,
    selectedMode: String,
    selectedToneUri: String,
    onPick: (mode: String, uri: String, title: String) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalLumaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Alarm sound") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                item {
                    AlarmPickerRow("None", selectedMode == AlarmPlayer.MODE_NONE) {
                        onPick(AlarmPlayer.MODE_NONE, "", "")
                    }
                }
                item {
                    AlarmPickerRow("Read aloud (speaks the task title)", selectedMode == AlarmPlayer.MODE_READ_ALOUD) {
                        onPick(AlarmPlayer.MODE_READ_ALOUD, "", "")
                    }
                }
                item {
                    AlarmPickerRow("Vibrate only", selectedMode == AlarmPlayer.MODE_VIBRATE_ONLY) {
                        onPick(AlarmPlayer.MODE_VIBRATE_ONLY, "", "")
                    }
                }
                items(tones) { tone ->
                    AlarmPickerRow(
                        tone.title.ifBlank { "Unnamed tone" },
                        selectedMode == AlarmPlayer.MODE_TONE && selectedToneUri == tone.uri
                    ) {
                        onPick(AlarmPlayer.MODE_TONE, tone.uri, tone.title)
                    }
                }
            }
        }
    )
}

@Composable
internal fun AlarmPickerRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(text = label, modifier = Modifier.padding(start = 8.dp))
    }
}


/** Timing text for a reminder: "At start time", "30 minutes before", or "15 minutes after". */
internal fun reminderTimingText(offsetValue: Int, offsetUnit: String, offsetMinutes: Int): String = when {
    offsetMinutes == 0 -> "At start time"
    offsetMinutes > 0 -> "$offsetValue ${offsetUnit.lowercase()} before"
    else -> "$offsetValue ${offsetUnit.lowercase()} after"
}
