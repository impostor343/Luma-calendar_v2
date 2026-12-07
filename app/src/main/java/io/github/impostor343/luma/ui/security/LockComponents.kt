package io.github.impostor343.luma.ui.security

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.theme.LocalLumaColors

/** Finds the FragmentActivity that hosts this Compose screen (needed by BiometricPrompt). */
fun Context.findFragmentActivity(): FragmentActivity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is FragmentActivity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/** True when this phone has a fingerprint or face unlock enrolled that Luma can use. */
fun biometricAvailable(context: Context): Boolean =
    BiometricManager.from(context)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

/** Opens the system fingerprint or face prompt. "Use PIN" closes it so the PIN field can be used. */
fun showBiometricPrompt(activity: FragmentActivity, title: String, onSuccess: () -> Unit) {
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle("Use your fingerprint or face")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        .setNegativeButtonText("Use PIN")
        .build()
    prompt.authenticate(info)
}

@Composable
fun PinField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { typed ->
            if (typed.all { it.isDigit() } && typed.length <= AppLockManager.MAX_PIN_LENGTH) onValueChange(typed)
        },
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        visualTransformation = PasswordVisualTransformation(),
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Enter a PIN to verify it. onSubmit returns null when the PIN is correct (the caller should then close
 * the dialog), or an error message to show.
 */
@Composable
fun PinDialog(
    title: String,
    message: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> String?,
    onBiometricSuccess: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val biometricHost = remember(context, onBiometricSuccess) {
        if (onBiometricSuccess != null && AppLockManager.biometricEnabled() && biometricAvailable(context)) {
            context.findFragmentActivity()
        } else null
    }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    // Fingerprint or face prompt opens straight away; the PIN field stays as the fallback.
    LaunchedEffect(Unit) {
        if (biometricHost != null && onBiometricSuccess != null) {
            showBiometricPrompt(biometricHost, title) { onBiometricSuccess.invoke() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (biometricHost != null && onBiometricSuccess != null) {
                    OutlinedButton(
                        onClick = { showBiometricPrompt(biometricHost, title) { onBiometricSuccess.invoke() } },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Use fingerprint or face") }
                }
                PinField(value = pin, onValueChange = { pin = it; error = null }, label = "PIN (4 to 8 digits)")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    error = if (!AppLockManager.isValidPinFormat(pin)) {
                        "PIN must be 4 to 8 digits."
                    } else {
                        onSubmit(pin)
                    }
                },
                enabled = pin.isNotEmpty(),
                shape = RoundedCornerShape(12.dp)
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Create a new PIN: type it twice to confirm. */
@Composable
fun PinSetupDialog(title: String, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val ext = LocalLumaColors.current
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PinField(value = pin, onValueChange = { pin = it; error = null }, label = "New PIN (4 to 8 digits)")
                PinField(value = confirm, onValueChange = { confirm = it; error = null }, label = "Confirm PIN")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    error = when {
                        !AppLockManager.isValidPinFormat(pin) -> "PIN must be 4 to 8 digits."
                        pin != confirm -> "The two PINs do not match."
                        else -> { onSaved(pin); null }
                    }
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Save PIN") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Full-screen lock shown in place of Diary or Reviews until the PIN or biometric unlock succeeds. */
@Composable
fun SectionLockScreen(sectionName: String) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val canUseBiometric = AppLockManager.biometricEnabled() && biometricAvailable(context)

    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        LumaCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ext.heroSageBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    "$sectionName is locked",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Enter your Luma PIN or use fingerprint or face to open it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                PinField(
                    value = pin,
                    onValueChange = { pin = it; error = null },
                    label = "PIN",
                    modifier = Modifier.width(260.dp)
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = {
                        if (AppLockManager.verifyPin(pin)) {
                            AppLockManager.sectionUnlocked.value = true
                        } else {
                            error = "Wrong PIN. Try again."
                        }
                    },
                    enabled = pin.length >= AppLockManager.MIN_PIN_LENGTH,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.width(260.dp)
                ) {
                    Text("Unlock")
                }
                if (canUseBiometric) {
                    OutlinedButton(
                        onClick = {
                            context.findFragmentActivity()?.let { activity ->
                                showBiometricPrompt(activity, "Unlock $sectionName") {
                                    AppLockManager.sectionUnlocked.value = true
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.width(260.dp)
                    ) {
                        Text("Use fingerprint or face")
                    }
                }
            }
        }
    }
}

/** Second lock for Power diary entries. Shows how many entries are hidden and asks for the Power PIN. */
@Composable
fun PowerLockBanner(hiddenCount: Int, modifier: Modifier = Modifier) {
    val ext = LocalLumaColors.current
    var showDialog by remember { mutableStateOf(false) }
    LumaCard(
        modifier = modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
        containerColor = ext.heroSageBg,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Power entries locked", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    if (AppLockManager.hasPowerPin()) "$hiddenCount hidden. Enter your Power PIN to view them."
                    else "$hiddenCount hidden. Set a Power PIN in Settings to view them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (AppLockManager.hasPowerPin()) {
                Button(
                    onClick = { showDialog = true },
                    shape = RoundedCornerShape(11.dp)
                ) { Text("Unlock") }
            }
        }
    }
    if (showDialog) {
        PinDialog(
            title = "Power PIN",
            message = "Enter your Power PIN to view Power entries.",
            confirmText = "Unlock",
            onDismiss = { showDialog = false },
            onBiometricSuccess = {
                AppLockManager.powerUnlocked.value = true
                showDialog = false
            },
            onSubmit = { pin ->
                if (AppLockManager.verifyPowerPin(pin)) {
                    AppLockManager.powerUnlocked.value = true
                    showDialog = false
                    null
                } else {
                    "Wrong Power PIN."
                }
            }
        )
    }
}
