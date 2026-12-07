package io.github.impostor343.luma.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Adds a past sleep from the activity log. onSave returns false when the sleep is not valid. */
@Composable
fun AddSleepDialog(
    onDismiss: () -> Unit,
    onSave: (Long, Long) -> Boolean
) {
    val ext = LocalLumaColors.current
    val today = LocalDate.now(LumaTime.zone())
    var startDate by remember { mutableStateOf(today.minusDays(1).toString()) }
    var startTime by remember { mutableStateOf("11:00 PM") }
    var wakeDate by remember { mutableStateOf(today.toString()) }
    var wakeTime by remember { mutableStateOf("7:00 AM") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                "Log Sleep",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sleep started", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = startDate,
                    onValueChange = { startDate = it },
                    label = { Text("Date (yyyy-MM-dd)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = startTime,
                    onValueChange = { startTime = it },
                    label = { Text("Time (e.g. 11:00 PM)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Woke up", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = wakeDate,
                    onValueChange = { wakeDate = it },
                    label = { Text("Date (yyyy-MM-dd)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = wakeTime,
                    onValueChange = { wakeTime = it },
                    label = { Text("Time (e.g. 7:00 AM)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Text(
                    "The hours asleep give the 35% head start to each block. Progress from activities is not counted while asleep.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            io.github.impostor343.luma.ui.components.LumaPrimaryButton(
                text = "Save",
                onClick = {
                    val start = toMillis(startDate, startTime)
                    val wake = toMillis(wakeDate, wakeTime)
                    when {
                        start == null || wake == null -> error = "Use the date format yyyy-MM-dd and a time such as 11:00 PM."
                        !onSave(start, wake) -> error = "Wake time must be after the sleep start, not in the future, and must not overlap another sleep."
                        else -> onDismiss()
                    }
                }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun toMillis(date: String, time: String): Long? {
    val local = parseTime(time) ?: return null
    return try {
        ZonedDateTime.of(LocalDate.parse(date.trim()), local, LumaTime.zone()).toInstant().toEpochMilli()
    } catch (e: Exception) {
        null
    }
}

/** Accepts "11:00 PM", "7:00 AM" and 24-hour "23:00". */
private fun parseTime(text: String): LocalTime? {
    val t = text.trim().uppercase(Locale.US)
    for (pattern in listOf("h:mm a", "H:mm")) {
        try {
            return LocalTime.parse(t, DateTimeFormatter.ofPattern(pattern, Locale.US))
        } catch (e: Exception) {
            // try the next format
        }
    }
    return null
}
