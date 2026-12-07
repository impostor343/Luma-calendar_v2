package io.github.impostor343.luma.ui.security

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.theme.LocalLumaColors

private enum class PendingCheck { CHANGE_PIN, DISABLE_LOCK, SET_POWER_PIN }

/**
 * Settings > Privacy Lock.
 * Diary and Reviews use the Luma PIN, with fingerprint or face as an option.
 * Power diary entries also need the separate Power PIN.
 */
@Composable
fun LockSettingsCard() {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var lockOn by remember { mutableStateOf(AppLockManager.isEnabled()) }
    var biometricOn by remember { mutableStateOf(AppLockManager.biometricEnabled()) }
    var timeout by remember { mutableStateOf(AppLockManager.timeoutSeconds()) }
    var hasPin by remember { mutableStateOf(AppLockManager.hasPin()) }
    var hasPowerPin by remember { mutableStateOf(AppLockManager.hasPowerPin()) }
    var pending by remember { mutableStateOf<PendingCheck?>(null) }
    var showNewPin by remember { mutableStateOf(false) }
    var showNewPowerPin by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val canUseBiometric = biometricAvailable(context)

    LumaCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ext.heroSageBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Privacy Lock",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = "Protects the Diary and Reviews sections. Power diary entries need a second PIN.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!hasPin) {
                Button(
                    onClick = { showNewPin = true },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Create lock PIN") }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "App lock",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = lockOn,
                        onCheckedChange = { wantOn ->
                            if (wantOn) {
                                AppLockManager.setEnabled(true)
                                lockOn = true
                            } else {
                                pending = PendingCheck.DISABLE_LOCK
                            }
                        }
                    )
                }

                if (canUseBiometric) {
                    LumaDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Fingerprint or face unlock",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = biometricOn,
                            onCheckedChange = {
                                AppLockManager.setBiometricEnabled(it)
                                biometricOn = it
                            }
                        )
                    }
                }

                LumaDivider()
                Text("Auto-lock after leaving Luma", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AppLockManager.TIMEOUT_OPTIONS) { seconds ->
                        LumaFilterPill(
                            label = timeoutLabel(seconds),
                            selected = timeout == seconds,
                            onClick = {
                                AppLockManager.setTimeoutSeconds(seconds)
                                timeout = seconds
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { pending = PendingCheck.CHANGE_PIN },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.weight(1f)
                    ) { Text("Change PIN") }
                    OutlinedButton(
                        onClick = {
                            AppLockManager.lockNow()
                            message = "Diary and Reviews are locked."
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.weight(1f)
                    ) { Text("Lock now") }
                }
            }

            LumaDivider()
            Text("Power section", style = MaterialTheme.typography.labelLarge)
            if (!hasPin) {
                Text(
                    text = "Create the lock PIN first, then set a Power PIN.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!hasPowerPin) {
                OutlinedButton(
                    onClick = { pending = PendingCheck.SET_POWER_PIN },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ext.cardBorder)
                ) { Text("Set Power PIN") }
            } else {
                OutlinedButton(
                    onClick = { pending = PendingCheck.SET_POWER_PIN },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ext.cardBorder)
                ) { Text("Change Power PIN") }
            }

            message?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }

    val runVerified: (PendingCheck) -> Unit = { action ->
        when (action) {
            PendingCheck.DISABLE_LOCK -> {
                AppLockManager.setEnabled(false)
                lockOn = false
                message = "App lock is off."
            }
            PendingCheck.CHANGE_PIN -> showNewPin = true
            PendingCheck.SET_POWER_PIN -> showNewPowerPin = true
        }
        pending = null
    }

    pending?.let { action ->
        PinDialog(
            title = "Enter your current PIN",
            message = when (action) {
                PendingCheck.CHANGE_PIN -> "Verify your PIN to change it."
                PendingCheck.DISABLE_LOCK -> "Verify your PIN to turn off the lock."
                PendingCheck.SET_POWER_PIN -> "Verify your PIN to set or change the Power PIN."
            },
            confirmText = "Continue",
            onDismiss = { pending = null },
            onBiometricSuccess = { runVerified(action) },
            onSubmit = { entered ->
                if (!AppLockManager.verifyPin(entered)) {
                    "Wrong PIN."
                } else {
                    runVerified(action)
                    null
                }
            }
        )
    }

    if (showNewPin) {
        PinSetupDialog(
            title = if (hasPin) "New lock PIN" else "Create lock PIN",
            onDismiss = { showNewPin = false },
            onSaved = { newPin ->
                AppLockManager.setPin(newPin)
                hasPin = true
                lockOn = true
                showNewPin = false
                message = "Lock PIN saved. Diary and Reviews are now protected."
            }
        )
    }

    if (showNewPowerPin) {
        PinSetupDialog(
            title = if (hasPowerPin) "New Power PIN" else "Set Power PIN",
            onDismiss = { showNewPowerPin = false },
            onSaved = { newPin ->
                AppLockManager.setPowerPin(newPin)
                hasPowerPin = true
                showNewPowerPin = false
                message = "Power PIN saved."
            }
        )
    }
}

private fun timeoutLabel(seconds: Int): String = when (seconds) {
    0 -> "Immediately"
    60 -> "1 minute"
    300 -> "5 minutes"
    900 -> "15 minutes"
    else -> "$seconds s"
}
