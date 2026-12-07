package io.github.impostor343.luma.security

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * App lock for the Diary and Reviews sections, plus the separate Power PIN.
 *
 * - PINs are never stored as text. Each PIN is hashed with SHA-256 and a random salt.
 * - Fingerprint and face unlock are handled by Android's BiometricPrompt (see LockComponents.kt).
 * - sectionUnlocked is the Diary/Reviews unlock for this app session.
 * - powerUnlocked is the second lock for Power diary entries. It is cleared whenever the app goes to the background.
 */
object AppLockManager {
    private const val PREFS = "luma_app_lock"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PIN_HASH = "pin_hash"
    private const val KEY_PIN_SALT = "pin_salt"
    private const val KEY_POWER_HASH = "power_hash"
    private const val KEY_POWER_SALT = "power_salt"
    private const val KEY_BIOMETRIC = "biometric"
    private const val KEY_TIMEOUT_SEC = "timeout_sec"

    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 8
    /** Allowed auto-lock timeouts in seconds: 0 = lock immediately when Luma goes to the background. */
    val TIMEOUT_OPTIONS = listOf(0, 60, 300, 900)

    val sectionUnlocked = mutableStateOf(false)
    val powerUnlocked = mutableStateOf(false)

    /** Goes up each time Luma goes to the background. An open Customize screen closes when it changes. */
    val customizeSession = mutableIntStateOf(0)

    /** Diary entry the user tapped while it was locked. It opens as soon as the right PIN is entered. */
    val pendingDiaryId = mutableStateOf<String?>(null)

    private var prefs: SharedPreferences? = null
    private var backgroundedAtMs: Long = 0L

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    private fun store(): SharedPreferences =
        checkNotNull(prefs) { "AppLockManager.init(context) must be called first" }

    fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest((salt + ":" + pin).toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(bytes)
    }

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }

    private fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.getEncoder().encodeToString(bytes)
    }

    // ---- App lock (Diary and Reviews) ----

    fun hasPin(): Boolean = store().contains(KEY_PIN_HASH)

    fun isEnabled(): Boolean = hasPin() && store().getBoolean(KEY_ENABLED, false)

    fun setEnabled(enabled: Boolean) {
        store().edit().putBoolean(KEY_ENABLED, enabled && hasPin()).apply()
        if (!enabled) sectionUnlocked.value = false
    }

    fun setPin(pin: String) {
        val salt = newSalt()
        store().edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hashPin(pin, salt))
            .putBoolean(KEY_ENABLED, true)
            .apply()
        sectionUnlocked.value = true
    }

    fun verifyPin(pin: String): Boolean {
        val salt = store().getString(KEY_PIN_SALT, null) ?: return false
        val expected = store().getString(KEY_PIN_HASH, null) ?: return false
        return hashPin(pin, salt) == expected
    }

    // ---- Power PIN (second lock) ----

    fun hasPowerPin(): Boolean = store().contains(KEY_POWER_HASH)

    fun setPowerPin(pin: String) {
        val salt = newSalt()
        store().edit()
            .putString(KEY_POWER_SALT, salt)
            .putString(KEY_POWER_HASH, hashPin(pin, salt))
            .apply()
        powerUnlocked.value = true
    }

    fun verifyPowerPin(pin: String): Boolean {
        val salt = store().getString(KEY_POWER_SALT, null) ?: return false
        val expected = store().getString(KEY_POWER_HASH, null) ?: return false
        return hashPin(pin, salt) == expected
    }

    // ---- Biometric and timeout settings ----

    fun biometricEnabled(): Boolean = store().getBoolean(KEY_BIOMETRIC, true)

    fun setBiometricEnabled(enabled: Boolean) {
        store().edit().putBoolean(KEY_BIOMETRIC, enabled).apply()
    }

    fun timeoutSeconds(): Int = store().getInt(KEY_TIMEOUT_SEC, 60)

    fun setTimeoutSeconds(seconds: Int) {
        store().edit().putInt(KEY_TIMEOUT_SEC, seconds).apply()
    }

    // ---- Session handling (called from MainActivity) ----

    fun onAppBackgrounded() {
        backgroundedAtMs = System.currentTimeMillis()
        powerUnlocked.value = false
        customizeSession.intValue = customizeSession.intValue + 1
    }

    fun onAppForegrounded() {
        if (!isEnabled()) {
            sectionUnlocked.value = false
            return
        }
        // Never lock within 2 seconds, so screen rotation (which stops and restarts the activity) does not lock the app.
        val timeoutMs = maxOf(timeoutSeconds() * 1000L, 2000L)
        val elapsed = System.currentTimeMillis() - backgroundedAtMs
        if (backgroundedAtMs == 0L || elapsed >= timeoutMs) {
            sectionUnlocked.value = false
        }
    }

    fun lockNow() {
        sectionUnlocked.value = false
        powerUnlocked.value = false
        customizeSession.intValue = customizeSession.intValue + 1
    }

    /** Power entries are hidden from every list until the Power PIN is entered. */
    fun visibleDiary(entries: List<io.github.impostor343.luma.data.db.DiaryEntryEntity>): List<io.github.impostor343.luma.data.db.DiaryEntryEntity> =
        if (isSectionLocked()) emptyList()
        else entries.filter { it.category != "POWER" || powerUnlocked.value }

    /** A Diary entry is locked when the Diary section is locked, or when it is a Power entry and the Power PIN is not entered. */
    fun isEntryLocked(entry: io.github.impostor343.luma.data.db.DiaryEntryEntity): Boolean =
        isSectionLocked() || (entry.category == "POWER" && !powerUnlocked.value)

    /** Diary and Reviews are hidden behind the lock only when the lock is turned on. */
    fun isSectionLocked(): Boolean = isEnabled() && !sectionUnlocked.value
}
