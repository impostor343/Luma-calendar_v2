package io.github.impostor343.luma.ui.screens.college

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.CollegeImportParser
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.readableOnColor
import java.time.LocalDate
import java.util.Locale

/**
 * Full Lecture Detail Screen — also deep-linked when tapping a lecture in the Android Agenda Widget.
 * Contains two unmistakable primary actions: ATTENDED and NOT ATTENDED,
 * plus Cancelled / Holiday, date correction, and live recalculated subject & semester attendance.
 */
@Composable
fun LectureDetailScreen(
    state: LumaUiState,
    lectureId: String,
    initialDateIso: String,
    onBack: () -> Unit,
    onMarkAttendance: (semesterId: String, subjectId: String, lectureId: String, dateIso: String, status: AttendanceStatus, reason: String) -> Unit,
    onWriteLectureReview: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val lecture = state.activeLectures.firstOrNull { it.id == lectureId }
    val subject = lecture?.let { l -> state.activeSubjects.firstOrNull { it.id == l.subjectId } }
    val semester = state.activeSemester
    var dateIso by remember(initialDateIso) { mutableStateOf(initialDateIso.ifBlank { state.todayIso }) }
    var correctionNote by remember { mutableStateOf("") }
    val todayIso = state.todayIso
    val isFutureDate = CollegeImportParser.isValidIsoDate(dateIso) && dateIso > todayIso

    val existingRecord = remember(state.activeAttendance, lectureId, dateIso) {
        state.activeAttendance.firstOrNull { it.lectureId == lectureId && it.dateIso == dateIso }
    }
    val subjectSummary = remember(state.activeAttendance, subject, semester, todayIso) {
        if (subject != null && semester != null) {
            AttendanceCalculator.calculateForSubject(
                subject = subject,
                subjectRecords = state.activeAttendance.filter { it.subjectId == subject.id },
                thresholdPercent = semester.attendanceThresholdPercent,
                todayIso = todayIso
            )
        } else null
    }
    val lectureHistory = remember(state.attendanceHistory, subject) {
        if (subject != null) state.attendanceHistory.filter { it.subjectId == subject.id }.take(8) else emptyList()
    }

    val ext = LocalLumaColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("lecture_detail_back")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Lecture Details",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        if (lecture == null || subject == null || semester == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                LumaEmptyState(
                    title = "Lecture not found",
                    subtitle = "This lecture may belong to another semester or was removed.",
                    actionLabel = "Go Back",
                    onAction = onBack
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Complete Lecture Information Card
            item {
                LumaCard {
                    Text(
                        text = "${semester.name} • Lecture ${lecture.lectureNumber} • ${fullWeekdayName(lecture.dayOfWeek)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    DetailMetaRow(Icons.Rounded.Schedule, formatTimeRange(lecture.startTimeMinutes, lecture.endTimeMinutes))
                    val loc = listOf(lecture.room, lecture.building).filter { it.isNotBlank() }.joinToString(" • ")
                    if (loc.isNotBlank()) {
                        DetailMetaRow(Icons.Rounded.LocationOn, loc)
                    }
                    if (lecture.teacher.isNotBlank()) {
                        DetailMetaRow(Icons.Rounded.Person, lecture.teacher)
                    }
                    if (lecture.notes.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = lecture.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Attendance Marking Card (ATTENDED / NOT ATTENDED)
            item {
                LumaCard {
                    Text(
                        text = "Mark or Correct Attendance",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = dateIso,
                        onValueChange = { dateIso = it },
                        label = { Text("Lecture Date (YYYY-MM-DD)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val today = LocalDate.now(LumaTime.zone())
                        LumaFilterPill(
                            label = "Today",
                            selected = dateIso == today.toString(),
                            onClick = { dateIso = today.toString() }
                        )
                        LumaFilterPill(
                            label = "Yesterday",
                            selected = dateIso == today.minusDays(1).toString(),
                            onClick = { dateIso = today.minusDays(1).toString() }
                        )
                        LumaFilterPill(
                            label = "Last week",
                            selected = dateIso == today.minusDays(7).toString(),
                            onClick = { dateIso = today.minusDays(7).toString() }
                        )
                    }

                    if (existingRecord != null) {
                        val statusLabel = AttendanceStatus.entries.firstOrNull { it.name == existingRecord.status }?.label
                            ?: existingRecord.status
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Current status for $dateIso: $statusLabel",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (isFutureDate) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Future lectures ($dateIso) cannot be counted in the attendance denominator.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.warning
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = correctionNote,
                        onValueChange = { correctionNote = it },
                        label = { Text("Optional note / correction reason") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (CollegeImportParser.isValidIsoDate(dateIso) && !isFutureDate) {
                                    onMarkAttendance(
                                        semester.id, subject.id, lecture.id, dateIso,
                                        AttendanceStatus.ATTENDED, correctionNote.trim()
                                    )
                                }
                            },
                            enabled = !isFutureDate && CollegeImportParser.isValidIsoDate(dateIso),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("lecture_mark_attended"),
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.success,
                                contentColor = readableOnColor(ext.success)
                            )
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("ATTENDED", fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                if (CollegeImportParser.isValidIsoDate(dateIso) && !isFutureDate) {
                                    onMarkAttendance(
                                        semester.id, subject.id, lecture.id, dateIso,
                                        AttendanceStatus.ABSENT, correctionNote.trim()
                                    )
                                }
                            },
                            enabled = !isFutureDate && CollegeImportParser.isValidIsoDate(dateIso),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("lecture_mark_not_attended"),
                            shape = RoundedCornerShape(13.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.danger,
                                contentColor = readableOnColor(ext.danger)
                            )
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("NOT ATTENDED", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (CollegeImportParser.isValidIsoDate(dateIso)) {
                                    onMarkAttendance(
                                        semester.id, subject.id, lecture.id, dateIso,
                                        AttendanceStatus.CANCELLED, correctionNote.trim().ifBlank { "Lecture cancelled" }
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ext.cardBorder)
                        ) {
                            Text("Cancelled")
                        }
                        OutlinedButton(
                            onClick = {
                                if (CollegeImportParser.isValidIsoDate(dateIso)) {
                                    onMarkAttendance(
                                        semester.id, subject.id, lecture.id, dateIso,
                                        AttendanceStatus.HOLIDAY, correctionNote.trim().ifBlank { "Holiday" }
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ext.cardBorder)
                        ) {
                            Text("Holiday")
                        }
                    }
                }
            }

            // Live Subject & Overall Attendance Impact
            if (subjectSummary != null) {
                item {
                    LumaCard {
                        Text(
                            text = "Live Subject Attendance",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        val pct = if (subjectSummary.totalConducted == 0) "--%" else
                            String.format(Locale.US, "%.1f%%", subjectSummary.percentage)
                        Text(
                            text = "$pct (${subjectSummary.attended} attended / ${subjectSummary.totalConducted} conducted, ${subjectSummary.absent} absent)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = subjectSummary.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (subjectSummary.isBelowThreshold) ext.danger else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = { onWriteLectureReview("${subject.name} (Lecture ${lecture.lectureNumber})") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.RateReview, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Write Lecture Review")
                        }
                    }
                }
            }

            if (lectureHistory.isNotEmpty()) {
                item {
                    Text(
                        text = "Change History",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(lectureHistory, key = { it.id }) { h ->
                    val prevLabel = h.previousStatus?.let { raw ->
                        AttendanceStatus.entries.firstOrNull { it.name == raw }?.label ?: raw
                    } ?: "Unmarked"
                    val newLabel = AttendanceStatus.entries.firstOrNull { it.name == h.newStatus }?.label ?: h.newStatus
                    LumaCard(contentPadding = PaddingValues(12.dp)) {
                        Text(
                            text = "${h.dateIso} • $prevLabel → $newLabel",
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (h.reason.isNotBlank()) {
                            Text(
                                text = h.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetaRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 2.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
