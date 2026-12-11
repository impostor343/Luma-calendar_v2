package io.github.impostor343.luma.ui.screens.college

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.domain.CollegeImportParser
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.weekdayName
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import java.time.LocalDate
import java.util.UUID

@Composable
fun SemesterManagerDialog(
    semesters: List<SemesterEntity>,
    onDismiss: () -> Unit,
    onSaveSemester: (SemesterEntity, Boolean) -> Unit,
    onSwitchSemester: (String) -> Unit,
    onArchiveSemester: (SemesterEntity, Boolean) -> Unit
) {
    val ext = LocalLumaColors.current
    val today = remember { LocalDate.now(LumaTime.zone()) }
    var editing by remember { mutableStateOf<SemesterEntity?>(null) }
    var name by remember { mutableStateOf("Semester ${semesters.size + 1}") }
    var semNumber by remember { mutableStateOf((semesters.size + 1).toString()) }
    var startDate by remember { mutableStateOf(today.toString()) }
    var endDate by remember { mutableStateOf(today.plusMonths(5).toString()) }
    var threshold by remember { mutableStateOf("70") }
    var formError by remember { mutableStateOf<String?>(null) }
    var showForm by remember { mutableStateOf(semesters.isEmpty()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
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
                        text = "Semester Profiles",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!showForm) {
                        semesters.forEach { sem ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (sem.isActive) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { if (!sem.isArchived) onSwitchSemester(sem.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sem.name + if (sem.isArchived) " (Archived)" else "",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${sem.startDateIso} → ${sem.endDateIso} • Target ${sem.attendanceThresholdPercent}%",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (sem.isActive && !sem.isArchived) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        TextButton(onClick = {
                                            editing = sem
                                            name = sem.name
                                            semNumber = sem.semesterNumber.toString()
                                            startDate = sem.startDateIso
                                            endDate = sem.endDateIso
                                            threshold = sem.attendanceThresholdPercent.toString()
                                            showForm = true
                                        }) { Text("Edit") }
                                        TextButton(onClick = { onArchiveSemester(sem, !sem.isArchived) }) {
                                            Text(if (sem.isArchived) "Unarchive" else "Archive")
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                editing = null
                                name = "Semester ${semesters.size + 1}"
                                semNumber = (semesters.size + 1).toString()
                                startDate = today.toString()
                                endDate = today.plusMonths(5).toString()
                                threshold = "70"
                                formError = null
                                showForm = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("semester_new_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("+ Create New Semester")
                        }
                    } else {
                        Text(
                            text = if (editing == null) "Create Semester" else "Edit ${editing!!.name}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it; formError = null },
                            label = { Text("Semester Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("semester_name_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = semNumber,
                                onValueChange = { semNumber = it.filter { c -> c.isDigit() } },
                                label = { Text("Number") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = threshold,
                                onValueChange = { threshold = it.filter { c -> c.isDigit() } },
                                label = { Text("Target % (default 70)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = startDate,
                            onValueChange = { startDate = it; formError = null },
                            label = { Text("Start Date (YYYY-MM-DD)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = endDate,
                            onValueChange = { endDate = it; formError = null },
                            label = { Text("End Date (YYYY-MM-DD)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        formError?.let { err ->
                            Text(
                                text = err,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (semesters.isNotEmpty()) {
                                TextButton(onClick = { showForm = false; formError = null }) { Text("Back") }
                            }
                            Button(
                                onClick = {
                                    val resolvedStart = startDate.trim().takeIf { CollegeImportParser.isValidIsoDate(it) }
                                        ?: today.toString()
                                    val resolvedEnd = endDate.trim().takeIf { CollegeImportParser.isValidIsoDate(it) }
                                        ?: today.plusMonths(5).toString()
                                    if (resolvedEnd < resolvedStart) {
                                        formError = "End date must be on or after start date."
                                        return@Button
                                    }
                                    val sem = SemesterEntity(
                                        id = editing?.id ?: "sem_${UUID.randomUUID().toString().take(8)}",
                                        name = name.trim().ifBlank { "Semester 1" },
                                        semesterNumber = semNumber.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                        startDateIso = resolvedStart,
                                        endDateIso = resolvedEnd,
                                        attendanceThresholdPercent = (threshold.toIntOrNull() ?: 70).coerceIn(1, 100),
                                        countCancelledInTotal = editing?.countCancelledInTotal ?: false,
                                        isActive = editing?.isActive ?: true,
                                        isArchived = editing?.isArchived ?: false,
                                        notes = editing?.notes.orEmpty(),
                                        createdAt = editing?.createdAt ?: System.currentTimeMillis()
                                    )
                                    onSaveSemester(sem, editing == null)
                                    formError = null
                                    showForm = false
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("semester_save_button")
                            ) {
                                Text("Save Semester")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SubjectEditorDialog(
    semesterId: String,
    initial: SubjectEntity?,
    onDismiss: () -> Unit,
    onSave: (SubjectEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var initials by remember { mutableStateOf(initial?.initials.orEmpty()) }
    var code by remember { mutableStateOf(initial?.code.orEmpty()) }
    var teacher by remember { mutableStateOf(initial?.teacher.orEmpty()) }
    var room by remember { mutableStateOf(initial?.defaultRoom.orEmpty()) }
    var building by remember { mutableStateOf(initial?.defaultBuilding.orEmpty()) }
    var colorHex by remember { mutableStateOf(initial?.colorHex?.ifBlank { "#2563EB" } ?: "#2563EB") }
    var iconKey by remember { mutableStateOf(initial?.iconKey.orEmpty()) }
    var iconColorHex by remember { mutableStateOf(initial?.iconColorHex.orEmpty()) }

    val autoInitialsPreview = remember(name) {
        io.github.impostor343.luma.domain.SubjectInitials.autoInitials(name)
    }
    val resolvedInitials = initials.trim().ifBlank { autoInitialsPreview.ifBlank { "SU" } }
    val previewBg = io.github.impostor343.luma.domain.SubjectVisuals.parseColorOrDefault(colorHex)
    val previewFg = io.github.impostor343.luma.domain.SubjectVisuals.resolveIconTint(iconColorHex, previewBg)
    val previewIconOption = io.github.impostor343.luma.domain.SubjectVisuals.optionForKey(iconKey)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .imePadding()
                .navigationBarsPadding()
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(28.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        // Live subject badge preview
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = previewBg,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (previewIconOption.icon != null) {
                                    Icon(
                                        imageVector = previewIconOption.icon,
                                        contentDescription = null,
                                        tint = previewFg,
                                        modifier = Modifier.size(24.dp)
                                    )
                                } else {
                                    Text(
                                        text = resolvedInitials,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = previewFg,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Column {
                            Text(
                                text = if (initial == null) "Add Subject" else "Customize Subject",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Icon, colors & details sync to Subject Widget",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Full Subject Name *") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = initials,
                        onValueChange = { initials = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(5) },
                        label = { Text("Initials / Short Form (optional)") },
                        placeholder = {
                            Text(if (name.isBlank()) "Auto (e.g. OS, DSA)" else "Auto: $autoInitialsPreview")
                        },
                        supportingText = {
                            Text(
                                if (initials.isBlank()) {
                                    "Auto-detected from first letters (${if (name.isBlank()) "e.g. OS" else autoInitialsPreview})"
                                } else {
                                    "Displays as $initials on widgets & subject icons"
                                }
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Icon Selector
                    Text(
                        text = "Subject Icon",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(io.github.impostor343.luma.domain.SubjectVisuals.iconOptions, key = { it.key }) { opt ->
                            val selected = iconKey == opt.key
                            Surface(
                                onClick = { iconKey = opt.key },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else ext.cardSoftBg,
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (opt.icon != null) {
                                        Icon(
                                            imageVector = opt.icon,
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Text(
                                            text = resolvedInitials.take(3),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // Background / Accent Color Selector
                    Text(
                        text = "Background / Accent Color",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(io.github.impostor343.luma.domain.SubjectVisuals.backgroundPaletteHex) { hex ->
                            val selected = colorHex.equals(hex, ignoreCase = true)
                            val swatch = io.github.impostor343.luma.domain.SubjectVisuals.parseColorOrDefault(hex)
                            Surface(
                                onClick = { colorHex = hex },
                                shape = RoundedCornerShape(12.dp),
                                color = swatch,
                                border = BorderStroke(
                                    if (selected) 2.5.dp else 1.dp,
                                    if (selected) MaterialTheme.colorScheme.onSurface else ext.cardBorder
                                ),
                                modifier = Modifier.size(36.dp)
                            ) {
                                if (selected) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = io.github.impostor343.luma.domain.SubjectVisuals.resolveIconTint("", swatch),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Icon / Text Color Selector
                    Text(
                        text = "Icon / Text Color",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(io.github.impostor343.luma.domain.SubjectVisuals.iconColorPaletteHex, key = { it.first }) { (hex, label) ->
                            val selected = iconColorHex.equals(hex, ignoreCase = true)
                            LumaFilterPill(
                                label = label,
                                selected = selected,
                                onClick = { iconColorHex = hex }
                            )
                        }
                    }

                    LumaDivider()

                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("Subject Code (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = teacher,
                        onValueChange = { teacher = it },
                        label = { Text("Teacher (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = room,
                            onValueChange = { room = it },
                            label = { Text("Default Room") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = building,
                            onValueChange = { building = it },
                            label = { Text("Floor / Block") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                onSave(
                                    SubjectEntity(
                                        id = initial?.id ?: "sub_${UUID.randomUUID().toString().take(8)}",
                                        semesterId = semesterId,
                                        code = code.trim(),
                                        name = name.trim(),
                                        teacher = teacher.trim(),
                                        defaultRoom = room.trim(),
                                        defaultBuilding = building.trim(),
                                        colorHex = colorHex,
                                        notes = initial?.notes.orEmpty(),
                                        manualAttended = initial?.manualAttended ?: 0,
                                        manualAbsent = initial?.manualAbsent ?: 0,
                                        manualOverride = initial?.manualOverride ?: false,
                                        initials = initials.trim().uppercase().take(5),
                                        iconKey = iconKey,
                                        iconColorHex = iconColorHex
                                    )
                                )
                            }
                        },
                        enabled = name.isNotBlank(),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Save Subject") }
                }
            }
        }
    }
}

@Composable
fun LectureEditorDialog(
    semesterId: String,
    subjects: List<SubjectEntity>,
    defaultDow: Int,
    initial: TimetableLectureEntity?,
    onDismiss: () -> Unit,
    onSaveSubjectQuick: (SubjectEntity) -> Unit,
    onSaveLecture: (TimetableLectureEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    var dow by remember { mutableIntStateOf(initial?.dayOfWeek ?: defaultDow) }
    var lectureNumber by remember { mutableStateOf((initial?.lectureNumber ?: 1).toString()) }
    var selectedSubjectId by remember { mutableStateOf(initial?.subjectId ?: subjects.firstOrNull()?.id.orEmpty()) }
    var newSubjectName by remember { mutableStateOf("") }
    var newSubjectInitials by remember { mutableStateOf("") }
    var startTime by remember { mutableStateOf(initial?.let { io.github.impostor343.luma.scoring.LumaScoring.formatClock(it.startTimeMinutes) } ?: "09:00") }
    var endTime by remember { mutableStateOf(initial?.let { io.github.impostor343.luma.scoring.LumaScoring.formatClock(it.endTimeMinutes) } ?: "10:00") }
    var room by remember { mutableStateOf(initial?.room.orEmpty()) }
    var floor by remember { mutableStateOf(initial?.floor.orEmpty()) }
    var building by remember { mutableStateOf(initial?.building.orEmpty()) }
    val presetTags = remember { listOf("Lecture", "Exam", "Submission", "Lab", "Viva") }
    var tag by remember { mutableStateOf(initial?.tag?.ifBlank { "Lecture" } ?: "Lecture") }
    var teacher by remember { mutableStateOf(initial?.teacher.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text(if (initial == null) "Add Timetable Lecture" else "Edit Lecture", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items((1..7).toList()) { d ->
                        LumaFilterPill(
                            label = weekdayName(d),
                            selected = dow == d,
                            onClick = { dow = d }
                        )
                    }
                }

                if (subjects.isNotEmpty()) {
                    Text("Subject", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(subjects, key = { it.id }) { sub ->
                            val subInit = io.github.impostor343.luma.domain.SubjectInitials.resolve(sub)
                            LumaFilterPill(
                                label = "$subInit • ${sub.name}",
                                selected = selectedSubjectId == sub.id,
                                onClick = {
                                    selectedSubjectId = sub.id
                                    if (room.isBlank()) room = sub.defaultRoom
                                    if (building.isBlank()) building = sub.defaultBuilding
                                    if (teacher.isBlank()) teacher = sub.teacher
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = newSubjectName,
                    onValueChange = { newSubjectName = it },
                    label = { Text(if (subjects.isEmpty()) "Full Subject Name *" else "Or create new subject") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (newSubjectName.isNotBlank()) {
                    val autoInit = io.github.impostor343.luma.domain.SubjectInitials.autoInitials(newSubjectName)
                    OutlinedTextField(
                        value = newSubjectInitials,
                        onValueChange = { newSubjectInitials = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(5) },
                        label = { Text("Initials (optional, auto: $autoInit)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text("Tag (shown on Next Class/Exam widget)", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(presetTags) { preset ->
                        LumaFilterPill(
                            label = preset,
                            selected = tag.equals(preset, ignoreCase = true),
                            onClick = { tag = preset }
                        )
                    }
                }
                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it.take(20) },
                    label = { Text("Custom Tag") },
                    placeholder = { Text("Lecture, Exam, Submission, Quiz...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lectureNumber,
                        onValueChange = { lectureNumber = it.filter { c -> c.isDigit() } },
                        label = { Text("Lec #") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.width(80.dp)
                    )
                    OutlinedTextField(
                        value = startTime,
                        onValueChange = { startTime = it },
                        label = { Text("Start") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endTime,
                        onValueChange = { endTime = it },
                        label = { Text("End") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = room, onValueChange = { room = it }, label = { Text("Class / Room") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = floor, onValueChange = { floor = it }, label = { Text("Floor") }, placeholder = { Text("e.g. 2nd Floor") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = building, onValueChange = { building = it }, label = { Text("Building / Block (optional)") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = teacher, onValueChange = { teacher = it }, label = { Text("Teacher") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, maxLines = 2, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedNew = newSubjectName.trim().replace(Regex("\\s+"), " ")
                    val resolvedSubjectId = if (trimmedNew.isNotBlank()) {
                        val existingMatch = subjects.firstOrNull {
                            it.name.trim().replace(Regex("\\s+"), " ").equals(trimmedNew, ignoreCase = true)
                        }
                        if (existingMatch != null) {
                            existingMatch.id
                        } else {
                            val sub = SubjectEntity(
                                id = "sub_${UUID.randomUUID().toString().take(8)}",
                                semesterId = semesterId,
                                name = trimmedNew,
                                initials = newSubjectInitials.trim().uppercase().take(5),
                                teacher = teacher.trim(),
                                defaultRoom = room.trim(),
                                defaultBuilding = building.trim()
                            )
                            onSaveSubjectQuick(sub)
                            sub.id
                        }
                    } else selectedSubjectId

                    val start = CollegeImportParser.parseTimeMinutes(startTime) ?: (9 * 60)
                    val end = CollegeImportParser.parseTimeMinutes(endTime)?.takeIf { it > start } ?: (start + 60)
                    if (resolvedSubjectId.isNotBlank()) {
                        onSaveLecture(
                            TimetableLectureEntity(
                                id = initial?.id ?: "lec_${UUID.randomUUID().toString().take(8)}",
                                semesterId = semesterId,
                                subjectId = resolvedSubjectId,
                                dayOfWeek = dow,
                                lectureNumber = lectureNumber.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                startTimeMinutes = start,
                                endTimeMinutes = end,
                                room = room.trim(),
                                building = building.trim(),
                                floor = floor.trim(),
                                tag = tag.trim().ifBlank { "Lecture" },
                                teacher = teacher.trim(),
                                notes = notes.trim()
                            )
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
