package io.github.impostor343.luma.ui.screens.bytewise

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.ui.components.LumaPillBadge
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
 * Read-only architectural detail dialog for a Planned Bytewise Lecture.
 * Displays full curriculum metadata and launches Bytewise for active completion.
 */
@Composable
fun PlannedBytewiseLectureDialog(
    plan: BytewisePlannedLectureEntity,
    completed: Boolean,
    todayIso: String,
    customCategoryColors: Map<String, String>,
    onDismiss: () -> Unit,
    onOpenBytewiseApp: () -> Unit
) {
    val ext = LocalLumaColors.current
    val studyColor = categoryColor(EventCategory.READING.name, customCategoryColors)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LumaPillBadge(
                        label = "${EventCategory.READING.label} • Bytewise",
                        color = studyColor,
                        showDot = true
                    )
                    LumaPillBadge(
                        label = if (completed) "Completed" else "Planned",
                        color = if (completed) ext.success else studyColor
                    )
                }
                Text(
                    text = if (plan.day > 0) "Day ${plan.day}: ${plan.title}" else plan.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MetaInfoRow("Scheduled", formatPlannedDateLabel(plan.scheduledDate, todayIso))
                        if (plan.sessionId.isNotBlank()) {
                            MetaInfoRow("Session", "${plan.sessionId} (${plan.orderInDay + 1} of ${plan.sessionsInDay} on date)")
                        }
                        if (plan.moduleName.isNotBlank() || plan.moduleId.isNotBlank()) {
                            MetaInfoRow(
                                "Module",
                                listOf(plan.moduleId, plan.moduleName).filter { it.isNotBlank() }.joinToString(" • ")
                            )
                        }
                        if (plan.topicName.isNotBlank()) {
                            MetaInfoRow("Topic", plan.topicName)
                        }
                        if (plan.phase.isNotBlank()) {
                            MetaInfoRow("Phase", plan.phase)
                        }
                        if (plan.estimatedTime.isNotBlank()) {
                            MetaInfoRow("Est. Time", plan.estimatedTime)
                        }
                    }
                }

                if (plan.dayFocus.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Day Focus",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = plan.dayFocus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (plan.planReason.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Plan Summary",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = plan.planReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = "Synced read-only from Bytewise. Mark sessions complete inside Bytewise to update Luma automatically.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    onDismiss()
                    onOpenBytewiseApp()
                }
            ) {
                Text("Open Bytewise")
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp)
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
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
            modifier = Modifier.width(82.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = if (label == "Session" || label == "Est. Time") MonoFontFamily else MaterialTheme.typography.bodySmall.fontFamily
            ),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
