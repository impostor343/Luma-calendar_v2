package io.github.impostor343.luma.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.impostor343.luma.data.model.AccentPreset
import io.github.impostor343.luma.data.model.ColorMixPreset
import io.github.impostor343.luma.data.model.FontStylePreset
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FontScalePreset
import io.github.impostor343.luma.data.model.FreestyleState
import io.github.impostor343.luma.data.model.MascotExpression
import io.github.impostor343.luma.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.lumaDataStore: DataStore<Preferences> by preferencesDataStore(name = "luma_prefs")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentPreset: AccentPreset = AccentPreset.EUCALYPTUS,
    val fontScalePreset: FontScalePreset = FontScalePreset.MEDIUM,
    val fontScaleMultiplier: Float = 1.0f,
    val autoFontScaling: Boolean = true,
    val fontStylePreset: FontStylePreset = FontStylePreset.LUMA,
    val colorMixPreset: ColorMixPreset = ColorMixPreset.NONE,
    val reducedMotionOverride: Boolean = false,
    val customCategoryColors: Map<String, String> = emptyMap(),
    // Mascot & Companion
    val mascotWidgetEnabled: Boolean = true,
    val mascotShowDeadlineNumber: Boolean = true,
    val mascotAutoExpression: Boolean = true,
    val mascotManualExpression: MascotExpression = MascotExpression.HAPPY,
    val widgetMascotDeadlineDays: Int = 3,
    val widgetMascotIncludeExams: Boolean = false,
    val widgetMascotTapAction: String = "home",
    // Notifications, Flash & Quiet Hours
    val flashInterruptionsEnabled: Boolean = true,
    val flashRespectScreenOff: Boolean = false,
    val notificationSoundEnabled: Boolean = true,
    val notificationVibrateEnabled: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    // Calendar & Time
    val use24HourTime: Boolean = false,
    val weekStartsMonday: Boolean = false,
    val dayTimelineStartHour: Int = 6,
    val dayTimelineEndHour: Int = 23,
    // College Module
    val showCollegeTab: Boolean = true,
    val collegeCustomLabel: String = "College",
    // Freestyle, Journal & Reviews
    val freestyleState: FreestyleState = FreestyleState.OFF,
    val freestyleSessionStartedAt: Long = 0L,
    val freestyleAccumulatedMinutes: Int = 0,
    val freestyleHourlyCheckIn: Boolean = true,
    val diaryCalendarMarkers: Boolean = true,
    val postTaskReviewPrompts: Boolean = true,
    // Calendar Widget
    val widgetCalendarShowEvents: Boolean = true,
    val widgetCalendarHideCompleted: Boolean = false,
    val widgetCalendarMaxChips: Int = 2,
    // Agenda Widget
    val widgetAgendaDefaultSection: String = "COLLEGE",
    val widgetAgendaShowAttendanceBanner: Boolean = true,
    val widgetAgendaShowLectures: Boolean = true,
    val widgetAgendaShowCollegeEvents: Boolean = true,
    val widgetAgendaShowPersonalEvents: Boolean = true,
    val widgetAgendaShowCompleted: Boolean = true,
    val widgetAgendaHorizonDays: Int = 7,
    val widgetAgendaMaxItems: Int = 15,
    // Bytewise Session Defaults
    val bytewiseAutoSchedulePlanned: Boolean = true,
    val bytewiseDefaultStartMinutes: Int = 19 * 60,
    val bytewiseDefaultDurationMinutes: Int = 60,
    val bytewiseUseEstimatedDuration: Boolean = true,
    val bytewiseDefaultRemindBeforeMinutes: Int = 15,
    val bytewiseDefaultNotification: Boolean = true,
    val bytewiseDefaultFlashStart: Boolean = true,
    val bytewiseDefaultFlashEnd: Boolean = true,
    val bytewiseDefaultVibrate: Boolean = true,
    val bytewiseDefaultSound: Boolean = true,
    val bytewiseDefaultAlarmMode: String = "READ_ALOUD",
    val bytewiseDefaultAlarmToneUri: String = "",
    val bytewiseDefaultSnoozeMinutes: Int = 5,
    /** Goes up whenever Customize settings change, so scores and the mascot are recalculated. */
    val customRevision: Int = 0
)

data class BytewiseSessionDefaults(
    val autoSchedulePlanned: Boolean = true,
    val defaultStartMinutes: Int = 19 * 60,
    val defaultDurationMinutes: Int = 60,
    val useEstimatedDuration: Boolean = true,
    val remindBeforeMinutes: Int = 15,
    val useNotification: Boolean = true,
    val useFlashStart: Boolean = true,
    val useFlashEnd: Boolean = true,
    val vibrateEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val alarmMode: String = "READ_ALOUD",
    val alarmToneUri: String = "",
    val snoozeMinutes: Int = 5
)

class LumaPreferences(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val widgetPrefs = context.getSharedPreferences(WIDGET_PREFS_NAME, Context.MODE_PRIVATE)

    val settingsFlow: Flow<UserSettings> = context.lumaDataStore.data.map { p ->
        val colorsMap: Map<String, String> = runCatching {
            val raw = p[KEY_CATEGORY_COLORS]
            if (raw.isNullOrBlank()) emptyMap() else json.decodeFromString<Map<String, String>>(raw)
        }.getOrDefault(emptyMap())

        val resolvedFontPreset = FontScalePreset.entries.firstOrNull { it.name == p[KEY_FONT_SCALE] } ?: FontScalePreset.MEDIUM
        val resolvedFontMultiplier = (p[KEY_FONT_SCALE_MULTIPLIER] ?: resolvedFontPreset.scale).coerceIn(0.75f, 1.50f)

        UserSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == p[KEY_THEME_MODE] } ?: ThemeMode.SYSTEM,
            accentPreset = AccentPreset.fromNameOrDefault(p[KEY_ACCENT]),
            fontScalePreset = resolvedFontPreset,
            fontScaleMultiplier = resolvedFontMultiplier,
            autoFontScaling = p[KEY_AUTO_FONT_SCALING] ?: true,
            fontStylePreset = FontStylePreset.entries.firstOrNull { it.name == p[KEY_FONT_STYLE] } ?: FontStylePreset.LUMA,
            colorMixPreset = ColorMixPreset.entries.firstOrNull { it.name == p[KEY_COLOR_MIX] } ?: ColorMixPreset.NONE,
            reducedMotionOverride = p[KEY_REDUCED_MOTION] ?: false,
            customCategoryColors = colorsMap,
            mascotWidgetEnabled = p[KEY_MASCOT_WIDGET_ENABLED] ?: true,
            mascotShowDeadlineNumber = p[KEY_MASCOT_SHOW_DEADLINE] ?: true,
            mascotAutoExpression = p[KEY_MASCOT_AUTO] ?: true,
            mascotManualExpression = MascotExpression.fromNameOrDefault(p[KEY_MASCOT_MANUAL]),
            widgetMascotDeadlineDays = (p[KEY_WIDGET_MASCOT_DAYS] ?: 3).coerceIn(1, 30),
            widgetMascotIncludeExams = p[KEY_WIDGET_MASCOT_INCLUDE_EXAMS] ?: false,
            widgetMascotTapAction = p[KEY_WIDGET_MASCOT_TAP] ?: "home",
            flashInterruptionsEnabled = p[KEY_FLASH_ENABLED] ?: true,
            flashRespectScreenOff = p[KEY_FLASH_RESPECT_SCREEN_OFF] ?: false,
            notificationSoundEnabled = p[KEY_NOTIF_SOUND] ?: true,
            notificationVibrateEnabled = p[KEY_NOTIF_VIBRATE] ?: true,
            quietHoursEnabled = p[KEY_QUIET_ENABLED] ?: false,
            quietStartHour = p[KEY_QUIET_START] ?: 23,
            quietEndHour = p[KEY_QUIET_END] ?: 7,
            use24HourTime = p[KEY_USE_24H] ?: false,
            weekStartsMonday = p[KEY_WEEK_STARTS_MON] ?: false,
            dayTimelineStartHour = (p[KEY_TIMELINE_START] ?: 6).coerceIn(0, 12),
            dayTimelineEndHour = (p[KEY_TIMELINE_END] ?: 23).coerceIn(16, 24),
            showCollegeTab = p[KEY_SHOW_COLLEGE_TAB] ?: true,
            collegeCustomLabel = p[KEY_COLLEGE_LABEL]?.takeIf { it.isNotBlank() } ?: "College",
            freestyleState = FreestyleState.entries.firstOrNull { it.name == p[KEY_FREESTYLE_STATE] } ?: FreestyleState.OFF,
            freestyleSessionStartedAt = p[KEY_FREESTYLE_STARTED] ?: 0L,
            freestyleAccumulatedMinutes = p[KEY_FREESTYLE_ACCUM] ?: 0,
            freestyleHourlyCheckIn = p[KEY_FREESTYLE_CHECKIN] ?: true,
            diaryCalendarMarkers = p[KEY_DIARY_CAL_MARKERS] ?: true,
            postTaskReviewPrompts = p[KEY_REVIEW_PROMPTS] ?: true,
            widgetCalendarShowEvents = p[KEY_WIDGET_CAL_EVENTS] ?: true,
            widgetCalendarHideCompleted = p[KEY_WIDGET_CAL_HIDE_DONE] ?: false,
            widgetCalendarMaxChips = (p[KEY_WIDGET_CAL_MAX_CHIPS] ?: 2).coerceIn(1, 2),
            widgetAgendaDefaultSection = p[KEY_WIDGET_AGENDA_SECTION] ?: "COLLEGE",
            widgetAgendaShowAttendanceBanner = p[KEY_WIDGET_AGENDA_ATT_BANNER] ?: true,
            widgetAgendaShowLectures = p[KEY_WIDGET_AGENDA_LECTURES] ?: true,
            widgetAgendaShowCollegeEvents = p[KEY_WIDGET_AGENDA_COLLEGE_EVENTS] ?: true,
            widgetAgendaShowPersonalEvents = p[KEY_WIDGET_AGENDA_PERSONAL_EVENTS] ?: true,
            widgetAgendaShowCompleted = p[KEY_WIDGET_AGENDA_SHOW_DONE] ?: true,
            widgetAgendaHorizonDays = (p[KEY_WIDGET_AGENDA_HORIZON] ?: 7).coerceIn(1, 30),
            widgetAgendaMaxItems = (p[KEY_WIDGET_AGENDA_MAX_ITEMS] ?: 15).coerceIn(3, 40),
            bytewiseAutoSchedulePlanned = p[KEY_BW_AUTO_SCHEDULE] ?: true,
            bytewiseDefaultStartMinutes = (p[KEY_BW_DEFAULT_START] ?: (19 * 60)).coerceIn(0, 23 * 60 + 45),
            bytewiseDefaultDurationMinutes = (p[KEY_BW_DEFAULT_DURATION] ?: 60).coerceIn(15, 360),
            bytewiseUseEstimatedDuration = p[KEY_BW_USE_ESTIMATED] ?: true,
            bytewiseDefaultRemindBeforeMinutes = (p[KEY_BW_REMIND_BEFORE] ?: 15).coerceIn(0, 1440),
            bytewiseDefaultNotification = p[KEY_BW_NOTIFICATION] ?: true,
            bytewiseDefaultFlashStart = p[KEY_BW_FLASH_START] ?: true,
            bytewiseDefaultFlashEnd = p[KEY_BW_FLASH_END] ?: true,
            bytewiseDefaultVibrate = p[KEY_BW_VIBRATE] ?: true,
            bytewiseDefaultSound = p[KEY_BW_SOUND] ?: true,
            bytewiseDefaultAlarmMode = p[KEY_BW_ALARM_MODE] ?: "READ_ALOUD",
            bytewiseDefaultAlarmToneUri = p[KEY_BW_ALARM_TONE_URI] ?: "",
            bytewiseDefaultSnoozeMinutes = (p[KEY_BW_SNOOZE_MINS] ?: 10).coerceIn(1, 60),
            customRevision = p[KEY_CUSTOM_REV] ?: 0
        )
    }

    suspend fun bumpCustomRevision() {
        context.lumaDataStore.edit { it[KEY_CUSTOM_REV] = (it[KEY_CUSTOM_REV] ?: 0) + 1 }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.lumaDataStore.edit { it[KEY_THEME_MODE] = mode.name }
        widgetPrefs.edit().putString("theme_mode", mode.name).apply()
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.lumaDataStore.edit { it[KEY_ACCENT] = preset.name }
        widgetPrefs.edit().putString("accent_preset", preset.name).apply()
    }

    suspend fun setFontScalePreset(preset: FontScalePreset) {
        context.lumaDataStore.edit {
            it[KEY_FONT_SCALE] = preset.name
            it[KEY_FONT_SCALE_MULTIPLIER] = preset.scale
        }
    }

    suspend fun setFontScaleMultiplier(multiplier: Float) {
        val clamped = multiplier.coerceIn(0.75f, 1.50f)
        val nearest = FontScalePreset.entries.minByOrNull { kotlin.math.abs(it.scale - clamped) } ?: FontScalePreset.MEDIUM
        context.lumaDataStore.edit {
            it[KEY_FONT_SCALE_MULTIPLIER] = clamped
            it[KEY_FONT_SCALE] = nearest.name
        }
    }

    suspend fun setAutoFontScaling(enabled: Boolean) {
        context.lumaDataStore.edit { it[KEY_AUTO_FONT_SCALING] = enabled }
    }

    suspend fun setFontStylePreset(preset: FontStylePreset) {
        context.lumaDataStore.edit { it[KEY_FONT_STYLE] = preset.name }
    }

    suspend fun setColorMixPreset(preset: ColorMixPreset) {
        context.lumaDataStore.edit { it[KEY_COLOR_MIX] = preset.name }
        widgetPrefs.edit().putString("color_mix_preset", preset.name).apply()
    }

    suspend fun setReducedMotionOverride(enabled: Boolean) {
        context.lumaDataStore.edit { it[KEY_REDUCED_MOTION] = enabled }
    }

    suspend fun updateCalendarTimeSettings(
        use24HourTime: Boolean? = null,
        weekStartsMonday: Boolean? = null,
        dayTimelineStartHour: Int? = null,
        dayTimelineEndHour: Int? = null
    ) {
        context.lumaDataStore.edit { prefs ->
            use24HourTime?.let {
                prefs[KEY_USE_24H] = it
                widgetPrefs.edit().putBoolean("use_24h_time", it).apply()
            }
            weekStartsMonday?.let {
                prefs[KEY_WEEK_STARTS_MON] = it
                widgetPrefs.edit().putBoolean("week_starts_monday", it).apply()
            }
            dayTimelineStartHour?.let {
                prefs[KEY_TIMELINE_START] = it.coerceIn(0, 12)
            }
            dayTimelineEndHour?.let {
                prefs[KEY_TIMELINE_END] = it.coerceIn(16, 24)
            }
        }
    }

    suspend fun updateModuleSettings(
        showCollegeTab: Boolean? = null,
        collegeCustomLabel: String? = null,
        freestyleHourlyCheckIn: Boolean? = null,
        diaryCalendarMarkers: Boolean? = null,
        postTaskReviewPrompts: Boolean? = null
    ) {
        context.lumaDataStore.edit { prefs ->
            showCollegeTab?.let { prefs[KEY_SHOW_COLLEGE_TAB] = it }
            collegeCustomLabel?.let { prefs[KEY_COLLEGE_LABEL] = it.trim().take(18).ifBlank { "College" } }
            freestyleHourlyCheckIn?.let { prefs[KEY_FREESTYLE_CHECKIN] = it }
            diaryCalendarMarkers?.let { prefs[KEY_DIARY_CAL_MARKERS] = it }
            postTaskReviewPrompts?.let { prefs[KEY_REVIEW_PROMPTS] = it }
        }
    }

    suspend fun updateWidgetSettings(
        mascotDeadlineDays: Int? = null,
        mascotIncludeExams: Boolean? = null,
        mascotTapAction: String? = null,
        calendarShowEvents: Boolean? = null,
        calendarHideCompleted: Boolean? = null,
        calendarMaxChips: Int? = null,
        agendaDefaultSection: String? = null,
        agendaShowAttendanceBanner: Boolean? = null,
        agendaShowLectures: Boolean? = null,
        agendaShowCollegeEvents: Boolean? = null,
        agendaShowPersonalEvents: Boolean? = null,
        agendaShowCompleted: Boolean? = null,
        agendaHorizonDays: Int? = null,
        agendaMaxItems: Int? = null
    ) {
        val editor = widgetPrefs.edit()
        context.lumaDataStore.edit { prefs ->
            mascotDeadlineDays?.let {
                val clamped = it.coerceIn(1, 30)
                prefs[KEY_WIDGET_MASCOT_DAYS] = clamped
                editor.putInt("mascot_deadline_days", clamped)
            }
            mascotIncludeExams?.let {
                prefs[KEY_WIDGET_MASCOT_INCLUDE_EXAMS] = it
                editor.putBoolean("mascot_include_exams", it)
            }
            mascotTapAction?.let {
                prefs[KEY_WIDGET_MASCOT_TAP] = it
                editor.putString("mascot_tap_action", it)
            }
            calendarShowEvents?.let {
                prefs[KEY_WIDGET_CAL_EVENTS] = it
                editor.putBoolean("cal_widget_show_events", it)
            }
            calendarHideCompleted?.let {
                prefs[KEY_WIDGET_CAL_HIDE_DONE] = it
                editor.putBoolean("cal_widget_hide_completed", it)
            }
            calendarMaxChips?.let {
                val clamped = it.coerceIn(1, 2)
                prefs[KEY_WIDGET_CAL_MAX_CHIPS] = clamped
                editor.putInt("cal_widget_max_chips", clamped)
            }
            agendaDefaultSection?.let {
                prefs[KEY_WIDGET_AGENDA_SECTION] = it
                editor.putString("agenda_widget_active_section", it)
            }
            agendaShowAttendanceBanner?.let {
                prefs[KEY_WIDGET_AGENDA_ATT_BANNER] = it
                editor.putBoolean("agenda_show_att_banner", it)
            }
            agendaShowLectures?.let {
                prefs[KEY_WIDGET_AGENDA_LECTURES] = it
                editor.putBoolean("agenda_show_lectures", it)
            }
            agendaShowCollegeEvents?.let {
                prefs[KEY_WIDGET_AGENDA_COLLEGE_EVENTS] = it
                editor.putBoolean("agenda_show_college_events", it)
            }
            agendaShowPersonalEvents?.let {
                prefs[KEY_WIDGET_AGENDA_PERSONAL_EVENTS] = it
                editor.putBoolean("agenda_show_personal_events", it)
            }
            agendaShowCompleted?.let {
                prefs[KEY_WIDGET_AGENDA_SHOW_DONE] = it
                editor.putBoolean("agenda_show_completed", it)
            }
            agendaHorizonDays?.let {
                val clamped = it.coerceIn(1, 30)
                prefs[KEY_WIDGET_AGENDA_HORIZON] = clamped
                editor.putInt("agenda_horizon_days", clamped)
            }
            agendaMaxItems?.let {
                val clamped = it.coerceIn(3, 40)
                prefs[KEY_WIDGET_AGENDA_MAX_ITEMS] = clamped
                editor.putInt("agenda_max_items", clamped)
            }
        }
        editor.apply()
    }

    suspend fun setCategoryColor(category: EventCategory, hex: String) {
        context.lumaDataStore.edit { prefs ->
            val current = runCatching {
                val raw = prefs[KEY_CATEGORY_COLORS]
                if (raw.isNullOrBlank()) mutableMapOf()
                else json.decodeFromString<Map<String, String>>(raw).toMutableMap()
            }.getOrDefault(mutableMapOf())
            current[category.name] = hex
            val encoded = json.encodeToString(current)
            prefs[KEY_CATEGORY_COLORS] = encoded
            widgetPrefs.edit().putString("category_colors_json", encoded).apply()
        }
    }

    suspend fun resetCategoryColors() {
        context.lumaDataStore.edit { it.remove(KEY_CATEGORY_COLORS) }
        widgetPrefs.edit().remove("category_colors_json").apply()
    }

    suspend fun updateMascotSettings(
        widgetEnabled: Boolean? = null,
        showDeadlineNumber: Boolean? = null,
        autoExpression: Boolean? = null,
        manualExpression: MascotExpression? = null
    ) {
        context.lumaDataStore.edit { prefs ->
            widgetEnabled?.let {
                prefs[KEY_MASCOT_WIDGET_ENABLED] = it
                widgetPrefs.edit().putBoolean("mascot_widget_enabled", it).apply()
            }
            showDeadlineNumber?.let {
                prefs[KEY_MASCOT_SHOW_DEADLINE] = it
                widgetPrefs.edit().putBoolean("mascot_show_deadline", it).apply()
            }
            autoExpression?.let {
                prefs[KEY_MASCOT_AUTO] = it
                widgetPrefs.edit().putBoolean("mascot_auto_expr", it).apply()
            }
            manualExpression?.let {
                prefs[KEY_MASCOT_MANUAL] = it.name
                widgetPrefs.edit().putString("mascot_manual_expr", it.name).apply()
            }
        }
    }

    suspend fun updateNotificationSettings(
        flashEnabled: Boolean? = null,
        respectScreenOff: Boolean? = null,
        soundEnabled: Boolean? = null,
        vibrateEnabled: Boolean? = null,
        quietEnabled: Boolean? = null,
        quietStartHour: Int? = null,
        quietEndHour: Int? = null
    ) {
        context.lumaDataStore.edit { prefs ->
            flashEnabled?.let {
                prefs[KEY_FLASH_ENABLED] = it
                widgetPrefs.edit().putBoolean("flash_enabled", it).apply()
            }
            respectScreenOff?.let {
                prefs[KEY_FLASH_RESPECT_SCREEN_OFF] = it
                widgetPrefs.edit().putBoolean("flash_respect_screen_off", it).apply()
            }
            soundEnabled?.let {
                prefs[KEY_NOTIF_SOUND] = it
                widgetPrefs.edit().putBoolean("notif_sound", it).apply()
            }
            vibrateEnabled?.let {
                prefs[KEY_NOTIF_VIBRATE] = it
                widgetPrefs.edit().putBoolean("notif_vibrate", it).apply()
            }
            quietEnabled?.let {
                prefs[KEY_QUIET_ENABLED] = it
                widgetPrefs.edit().putBoolean("quiet_enabled", it).apply()
            }
            quietStartHour?.let {
                prefs[KEY_QUIET_START] = it
                widgetPrefs.edit().putInt("quiet_start", it).apply()
            }
            quietEndHour?.let {
                prefs[KEY_QUIET_END] = it
                widgetPrefs.edit().putInt("quiet_end", it).apply()
            }
        }
    }

    suspend fun updateBytewiseSessionDefaults(
        autoSchedulePlanned: Boolean? = null,
        defaultStartMinutes: Int? = null,
        defaultDurationMinutes: Int? = null,
        useEstimatedDuration: Boolean? = null,
        remindBeforeMinutes: Int? = null,
        useNotification: Boolean? = null,
        useFlashStart: Boolean? = null,
        useFlashEnd: Boolean? = null,
        vibrateEnabled: Boolean? = null,
        soundEnabled: Boolean? = null,
        alarmMode: String? = null,
        alarmToneUri: String? = null,
        snoozeMinutes: Int? = null
    ) {
        val editor = widgetPrefs.edit()
        context.lumaDataStore.edit { prefs ->
            autoSchedulePlanned?.let {
                prefs[KEY_BW_AUTO_SCHEDULE] = it
                editor.putBoolean("bw_auto_schedule", it)
            }
            defaultStartMinutes?.let {
                val c = it.coerceIn(0, 23 * 60 + 45)
                prefs[KEY_BW_DEFAULT_START] = c
                editor.putInt("bw_default_start", c)
            }
            defaultDurationMinutes?.let {
                val c = it.coerceIn(15, 360)
                prefs[KEY_BW_DEFAULT_DURATION] = c
                editor.putInt("bw_default_duration", c)
            }
            useEstimatedDuration?.let {
                prefs[KEY_BW_USE_ESTIMATED] = it
                editor.putBoolean("bw_use_estimated", it)
            }
            remindBeforeMinutes?.let {
                val c = it.coerceIn(0, 1440)
                prefs[KEY_BW_REMIND_BEFORE] = c
                editor.putInt("bw_remind_before", c)
            }
            useNotification?.let {
                prefs[KEY_BW_NOTIFICATION] = it
                editor.putBoolean("bw_notification", it)
            }
            useFlashStart?.let {
                prefs[KEY_BW_FLASH_START] = it
                editor.putBoolean("bw_flash_start", it)
            }
            useFlashEnd?.let {
                prefs[KEY_BW_FLASH_END] = it
                editor.putBoolean("bw_flash_end", it)
            }
            vibrateEnabled?.let {
                prefs[KEY_BW_VIBRATE] = it
                editor.putBoolean("bw_vibrate", it)
            }
            soundEnabled?.let {
                prefs[KEY_BW_SOUND] = it
                editor.putBoolean("bw_sound", it)
            }
            alarmMode?.let {
                prefs[KEY_BW_ALARM_MODE] = it
                editor.putString("bw_alarm_mode", it)
            }
            alarmToneUri?.let {
                prefs[KEY_BW_ALARM_TONE_URI] = it
                editor.putString("bw_alarm_tone_uri", it)
            }
            snoozeMinutes?.let {
                val c = it.coerceIn(1, 60)
                prefs[KEY_BW_SNOOZE_MINS] = c
                editor.putInt("bw_snooze_mins", c)
            }
        }
        editor.apply()
    }

    fun getBytewiseSessionDefaultsSync(): BytewiseSessionDefaults = BytewiseSessionDefaults(
        autoSchedulePlanned = widgetPrefs.getBoolean("bw_auto_schedule", true),
        defaultStartMinutes = widgetPrefs.getInt("bw_default_start", 19 * 60).coerceIn(0, 23 * 60 + 45),
        defaultDurationMinutes = widgetPrefs.getInt("bw_default_duration", 60).coerceIn(15, 360),
        useEstimatedDuration = widgetPrefs.getBoolean("bw_use_estimated", true),
        remindBeforeMinutes = widgetPrefs.getInt("bw_remind_before", 15).coerceIn(0, 1440),
        useNotification = widgetPrefs.getBoolean("bw_notification", true),
        useFlashStart = widgetPrefs.getBoolean("bw_flash_start", true),
        useFlashEnd = widgetPrefs.getBoolean("bw_flash_end", true),
        vibrateEnabled = widgetPrefs.getBoolean("bw_vibrate", true),
        soundEnabled = widgetPrefs.getBoolean("bw_sound", true),
        alarmMode = widgetPrefs.getString("bw_alarm_mode", "READ_ALOUD") ?: "READ_ALOUD",
        alarmToneUri = widgetPrefs.getString("bw_alarm_tone_uri", "") ?: "",
        snoozeMinutes = widgetPrefs.getInt("bw_snooze_mins", 5).coerceIn(1, 60)
    )

    suspend fun setFreestyleState(next: FreestyleState) {
        val now = System.currentTimeMillis()
        widgetPrefs.edit().putString("freestyle_state", next.name).apply()
        context.lumaDataStore.edit { prefs ->
            val current = FreestyleState.entries.firstOrNull { it.name == prefs[KEY_FREESTYLE_STATE] }
                ?: FreestyleState.OFF
            val started = prefs[KEY_FREESTYLE_STARTED] ?: 0L
            val accum = prefs[KEY_FREESTYLE_ACCUM] ?: 0

            when (next) {
                FreestyleState.ON -> {
                    prefs[KEY_FREESTYLE_STATE] = FreestyleState.ON.name
                    if (current != FreestyleState.ON) {
                        prefs[KEY_FREESTYLE_STARTED] = now
                    }
                }
                FreestyleState.PAUSE -> {
                    val elapsed = if (current == FreestyleState.ON && started > 0L) {
                        ((now - started) / 60_000L).toInt().coerceAtLeast(0)
                    } else 0
                    prefs[KEY_FREESTYLE_STATE] = FreestyleState.PAUSE.name
                    prefs[KEY_FREESTYLE_ACCUM] = accum + elapsed
                    prefs[KEY_FREESTYLE_STARTED] = 0L
                }
                FreestyleState.OFF -> {
                    prefs[KEY_FREESTYLE_STATE] = FreestyleState.OFF.name
                    prefs[KEY_FREESTYLE_STARTED] = 0L
                    prefs[KEY_FREESTYLE_ACCUM] = 0
                }
            }
        }
    }

    fun getWidgetPrefBoolean(key: String, default: Boolean): Boolean =
        widgetPrefs.getBoolean(key, default)

    fun getWidgetPrefString(key: String, default: String): String =
        widgetPrefs.getString(key, default) ?: default

    fun getWidgetPrefInt(key: String, default: Int): Int =
        widgetPrefs.getInt(key, default)

    fun setWidgetPrefString(key: String, value: String) {
        widgetPrefs.edit().putString(key, value).apply()
    }

    fun setWidgetPrefInt(key: String, value: Int) {
        widgetPrefs.edit().putInt(key, value).apply()
    }

    fun getCustomCategoryColorsSync(): Map<String, String> = runCatching {
        val raw = widgetPrefs.getString("category_colors_json", null)
        if (raw.isNullOrBlank()) emptyMap() else json.decodeFromString<Map<String, String>>(raw)
    }.getOrDefault(emptyMap())

    companion object {
        const val WIDGET_PREFS_NAME = "luma_widget_sync_prefs"
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_ACCENT = stringPreferencesKey("accent_preset")
        private val KEY_FONT_SCALE = stringPreferencesKey("font_scale")
        private val KEY_FONT_SCALE_MULTIPLIER = floatPreferencesKey("font_scale_multiplier")
        private val KEY_AUTO_FONT_SCALING = booleanPreferencesKey("auto_font_scaling")
        private val KEY_FONT_STYLE = stringPreferencesKey("font_style")
        private val KEY_COLOR_MIX = stringPreferencesKey("color_mix")
        private val KEY_REDUCED_MOTION = booleanPreferencesKey("reduced_motion_override")
        private val KEY_CATEGORY_COLORS = stringPreferencesKey("category_colors_json")
        private val KEY_MASCOT_WIDGET_ENABLED = booleanPreferencesKey("mascot_widget_enabled")
        private val KEY_MASCOT_SHOW_DEADLINE = booleanPreferencesKey("mascot_show_deadline")
        private val KEY_MASCOT_AUTO = booleanPreferencesKey("mascot_auto")
        private val KEY_MASCOT_MANUAL = stringPreferencesKey("mascot_manual")
        private val KEY_WIDGET_MASCOT_DAYS = intPreferencesKey("widget_mascot_days")
        private val KEY_WIDGET_MASCOT_INCLUDE_EXAMS = booleanPreferencesKey("widget_mascot_include_exams")
        private val KEY_WIDGET_MASCOT_TAP = stringPreferencesKey("widget_mascot_tap")
        private val KEY_FLASH_ENABLED = booleanPreferencesKey("flash_enabled")
        private val KEY_FLASH_RESPECT_SCREEN_OFF = booleanPreferencesKey("flash_respect_screen_off")
        private val KEY_NOTIF_SOUND = booleanPreferencesKey("notif_sound")
        private val KEY_NOTIF_VIBRATE = booleanPreferencesKey("notif_vibrate")
        private val KEY_QUIET_ENABLED = booleanPreferencesKey("quiet_enabled")
        private val KEY_QUIET_START = intPreferencesKey("quiet_start")
        private val KEY_QUIET_END = intPreferencesKey("quiet_end")
        private val KEY_USE_24H = booleanPreferencesKey("use_24h_time")
        private val KEY_WEEK_STARTS_MON = booleanPreferencesKey("week_starts_monday")
        private val KEY_TIMELINE_START = intPreferencesKey("timeline_start_hour")
        private val KEY_TIMELINE_END = intPreferencesKey("timeline_end_hour")
        private val KEY_SHOW_COLLEGE_TAB = booleanPreferencesKey("show_college_tab")
        private val KEY_COLLEGE_LABEL = stringPreferencesKey("college_custom_label")
        private val KEY_FREESTYLE_STATE = stringPreferencesKey("freestyle_state")
        private val KEY_FREESTYLE_STARTED = longPreferencesKey("freestyle_started")
        private val KEY_FREESTYLE_ACCUM = intPreferencesKey("freestyle_accum")
        private val KEY_FREESTYLE_CHECKIN = booleanPreferencesKey("freestyle_hourly_checkin")
        private val KEY_DIARY_CAL_MARKERS = booleanPreferencesKey("diary_calendar_markers")
        private val KEY_REVIEW_PROMPTS = booleanPreferencesKey("post_task_review_prompts")
        private val KEY_WIDGET_CAL_EVENTS = booleanPreferencesKey("widget_cal_show_events")
        private val KEY_WIDGET_CAL_HIDE_DONE = booleanPreferencesKey("widget_cal_hide_done")
        private val KEY_WIDGET_CAL_MAX_CHIPS = intPreferencesKey("widget_cal_max_chips")
        private val KEY_WIDGET_AGENDA_SECTION = stringPreferencesKey("widget_agenda_section")
        private val KEY_WIDGET_AGENDA_ATT_BANNER = booleanPreferencesKey("widget_agenda_att_banner")
        private val KEY_WIDGET_AGENDA_LECTURES = booleanPreferencesKey("widget_agenda_lectures")
        private val KEY_WIDGET_AGENDA_COLLEGE_EVENTS = booleanPreferencesKey("widget_agenda_college_events")
        private val KEY_WIDGET_AGENDA_PERSONAL_EVENTS = booleanPreferencesKey("widget_agenda_personal_events")
        private val KEY_WIDGET_AGENDA_SHOW_DONE = booleanPreferencesKey("widget_agenda_show_done")
        private val KEY_WIDGET_AGENDA_HORIZON = intPreferencesKey("widget_agenda_horizon")
        private val KEY_WIDGET_AGENDA_MAX_ITEMS = intPreferencesKey("widget_agenda_max_items")
        private val KEY_BW_AUTO_SCHEDULE = booleanPreferencesKey("bw_auto_schedule")
        private val KEY_BW_DEFAULT_START = intPreferencesKey("bw_default_start")
        private val KEY_BW_DEFAULT_DURATION = intPreferencesKey("bw_default_duration")
        private val KEY_BW_USE_ESTIMATED = booleanPreferencesKey("bw_use_estimated")
        private val KEY_BW_REMIND_BEFORE = intPreferencesKey("bw_remind_before")
        private val KEY_BW_NOTIFICATION = booleanPreferencesKey("bw_notification")
        private val KEY_BW_FLASH_START = booleanPreferencesKey("bw_flash_start")
        private val KEY_BW_FLASH_END = booleanPreferencesKey("bw_flash_end")
        private val KEY_BW_VIBRATE = booleanPreferencesKey("bw_vibrate")
        private val KEY_BW_SOUND = booleanPreferencesKey("bw_sound")
        private val KEY_BW_ALARM_MODE = stringPreferencesKey("bw_alarm_mode")
        private val KEY_BW_ALARM_TONE_URI = stringPreferencesKey("bw_alarm_tone_uri")
        private val KEY_BW_SNOOZE_MINS = intPreferencesKey("bw_snooze_mins")
        private val KEY_CUSTOM_REV = intPreferencesKey("custom_revision")
    }
}
