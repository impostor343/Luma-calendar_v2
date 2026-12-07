package io.github.impostor343.luma.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.scoring.LumaScoring
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import java.time.Instant

/**
 * Sleep mode switch in Settings. Starting it asks for confirmation.
 * While sleeping the switch is locked: wake up is done from the Home screen.
 */
@Composable
fun SleepModeCard(
    sleepActive: Boolean,
    sleepStartMs: Long,
    onStartSleep: () -> Unit
) {
    val ext = LocalLumaColors.current
    var showWarning by remember { mutableStateOf(false) }

    LumaCard(
        containerColor = ext.sleepCardBg,
        borderColor = ext.dustyBlue.copy(alpha = if (ext.isDark) 0.34f else 0.24f)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ext.cardBg.copy(alpha = if (ext.isDark) 0.65f else 0.78f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bedtime,
                        contentDescription = null,
                        tint = ext.dustyBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Sleep Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (sleepActive) {
                val local = Instant.ofEpochMilli(sleepStartMs).atZone(LumaTime.zone())
                val since = LumaScoring.formatClock(local.hour * 60 + local.minute)
                Text(
                    text = "Asleep since $since. This switch is locked. Wake up from the Home screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {},
                    enabled = false,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Sleeping (locked)")
                }
            } else {
                Text(
                    text = "Strictly for sleeping, not slacking off. While you sleep, progress does not change " +
                        "and the mascot shows sleepy. After 8 hours the mascot turns panicked, and each extra " +
                        "hour costs 2 points. The theme turns dark.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { showWarning = true },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Go to sleep")
                }
            }
        }
    }

    if (showWarning) {
        AlertDialog(
            onDismissRequest = { showWarning = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = ext.cardBg,
            title = { Text("Start sleep mode?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Sleep mode is for sleeping only. You can end it only with the Wake up button on the " +
                        "Home screen. Do not start it while you are awake and working."
                )
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        showWarning = false
                        onStartSleep()
                    }
                ) { Text("Start sleep") }
            },
            dismissButton = {
                TextButton(onClick = { showWarning = false }) { Text("Cancel") }
            }
        )
    }
}
