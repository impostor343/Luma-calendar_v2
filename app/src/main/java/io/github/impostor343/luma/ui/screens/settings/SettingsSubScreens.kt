package io.github.impostor343.luma.ui.screens.settings

import android.Manifest
import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ScheduleSend
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.impostor343.luma.BuildConfig
import io.github.impostor343.luma.data.model.*
import io.github.impostor343.luma.data.prefs.CustomStore
import io.github.impostor343.luma.data.prefs.QuoteMode
import io.github.impostor343.luma.diagnostics.CrashReporter
import io.github.impostor343.luma.domain.AutoBackupManager
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.reminders.PostLectureAttendanceManager
import io.github.impostor343.luma.scoring.LumaScoring
import io.github.impostor343.luma.scoring.MascotRules
import io.github.impostor343.luma.scoring.PointRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.LumaIconPillButton
import io.github.impostor343.luma.ui.components.LumaMascotImage
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.components.LumaPrimaryButton
import io.github.impostor343.luma.ui.components.LumaSecondaryButton
import io.github.impostor343.luma.ui.components.LumaSegmentedControl
import io.github.impostor343.luma.ui.components.LumaTonalButton
import io.github.impostor343.luma.ui.screens.customize.CustomizeCard
import io.github.impostor343.luma.ui.security.LockSettingsCard
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.categoryColor
import io.github.impostor343.luma.ui.theme.parseHexColor
import io.github.impostor343.luma.ui.theme.previewTextStyleFor
import io.github.impostor343.luma.ui.theme.refinedAccentTriple
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
internal fun SettingsSubHeader(
    eyebrow: String,
    title: String,
    onBack: () -> Unit,
    badge: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            onClick = onBack,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)),
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = eyebrow.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (badge != null) {
            LumaPillBadge(
                label = badge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
internal fun SettingsSectionHeading(icon: ImageVector, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

// ------------------------------------------------------------------ 1. Appearance & Display

@Composable
internal fun AppearanceSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccent: (AccentPreset) -> Unit,
    onSetFontScale: (FontScalePreset) -> Unit,
    onSetFontScaleMultiplier: (Float) -> Unit,
    onSetAutoFontScaling: (Boolean) -> Unit,
    onSetFontStyle: (FontStylePreset) -> Unit,
    onSetColorMix: (ColorMixPreset) -> Unit,
    onSetReducedMotion: (Boolean) -> Unit
) {
    val settings = state.settings
    val ext = LocalLumaColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "VISUAL SYSTEM",
                title = "Appearance & Display",
                onBack = onBack,
                badge = settings.themeMode.label.uppercase(Locale.US)
            )
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Contrast, title = "Theme & Accent")
                Spacer(Modifier.height(14.dp))

                Text("Surface Mode", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LumaSegmentedControl(
                    items = ThemeMode.entries,
                    selected = settings.themeMode,
                    labelFor = { it.label },
                    onSelect = onSetThemeMode,
                    testTagPrefix = "settings_theme_"
                )

                Spacer(Modifier.height(16.dp))
                Text("Accent Palette", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AccentPreset.entries) { preset ->
                        val (swatchPrimary, swatchSecondary, _) = refinedAccentTriple(preset, ext.isDark)
                        val selected = settings.accentPreset == preset
                        LumaFilterPill(
                            label = preset.label,
                            selected = selected,
                            onClick = { onSetAccent(preset) },
                            leadingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(swatchPrimary)
                                            .border(
                                                0.8.dp,
                                                if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                                                else MaterialTheme.colorScheme.outline,
                                                CircleShape
                                            )
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(swatchSecondary)
                                    )
                                }
                            }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("Colour Mix Override", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ColorMixPreset.entries) { mix ->
                        LumaFilterPill(
                            label = mix.label,
                            selected = settings.colorMixPreset == mix,
                            onClick = { onSetColorMix(mix) },
                            leadingContent = if (mix.colors.isEmpty()) null else {
                                {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        mix.colors.forEach { hex ->
                                            Box(
                                                modifier = Modifier
                                                    .size(9.dp)
                                                    .clip(CircleShape)
                                                    .background(parseHexColor(hex))
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("settings_mix_${mix.name.lowercase()}")
                        )
                    }
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.TextFields, title = "Typography & Motion")
                Spacer(Modifier.height(14.dp))

                val pct = (settings.fontScaleMultiplier * 100f).toInt()

                // Live Typography Preview Box
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LIVE TEXT PREVIEW",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Today's Focus & Notes",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Clear, comfortable typography across Calendar, Diary, Reviews, and College.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                SettingsSwitchRow(
                    title = "Automatic Scaling",
                    subtitle = "Automatically adapts to screen size and Android system font scale; turn off for fixed Luma scaling only",
                    checked = settings.autoFontScaling,
                    onCheckedChange = onSetAutoFontScaling
                )

                Spacer(Modifier.height(10.dp))
                Text("Font Size Presets", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FontScalePreset.entries) { scale ->
                        LumaFilterPill(
                            label = "${scale.label} (${(scale.scale * 100).toInt()}%)",
                            selected = kotlin.math.abs(settings.fontScaleMultiplier - scale.scale) < 0.025f,
                            onClick = { onSetFontScale(scale) }
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Fine Font Scaling: $pct%",
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (pct != 100) {
                        TextButton(
                            onClick = { onSetFontScale(FontScalePreset.MEDIUM) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("Reset 100%", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Slider(
                    value = settings.fontScaleMultiplier,
                    onValueChange = { raw ->
                        val snapped = (kotlin.math.round(raw * 50f) / 50f).coerceIn(0.75f, 1.50f)
                        onSetFontScaleMultiplier(snapped)
                    },
                    valueRange = 0.75f..1.50f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("75% Compact", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("100%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("150% Giant", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Spacer(Modifier.height(16.dp))
                Text("Font Style", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FontStylePreset.entries) { style ->
                        LumaFilterPill(
                            label = style.label,
                            selected = settings.fontStylePreset == style,
                            onClick = { onSetFontStyle(style) },
                            textStyle = previewTextStyleFor(style),
                            modifier = Modifier.testTag("settings_font_${style.name.lowercase()}")
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                LumaDivider()
                Spacer(Modifier.height(4.dp))
                SettingsSwitchRow(
                    title = "Reduce Motion",
                    subtitle = "Disables spring bounces and transitions inside Luma (also respects Android system setting)",
                    checked = settings.reducedMotionOverride,
                    onCheckedChange = onSetReducedMotion
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 2. Mascot & Companion

@Composable
internal fun MascotSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onUpdateMascot: (Boolean?, Boolean?, Boolean?, MascotExpression?) -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenRulebook: () -> Unit
) {
    val settings = state.settings
    val thresholds = MascotRules.current
    val ext = LocalLumaColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "COMPANION",
                title = "Mascot & Companion",
                onBack = onBack,
                badge = state.mascotExpression.label.uppercase(Locale.US)
            )
        }

        item {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    LumaMascotImage(
                        expression = state.mascotExpression,
                        size = 76.dp,
                        interactive = true
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Current Mood: ${state.mascotExpression.label}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Day ${state.dailyProgressPercent}% • Month ${state.monthlyProgressPercent}% • ${state.upcomingDeadlinesCount} due",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Tap the mascot anywhere in Luma for an interactive bounce.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Mood, title = "Expression & Widget Behaviour")
                Spacer(Modifier.height(8.dp))

                SettingsSwitchRow(
                    title = "Auto Expression Engine",
                    subtitle = "Automatically reflects productivity %, sleep state, exams & overdue deadlines",
                    checked = settings.mascotAutoExpression,
                    onCheckedChange = { onUpdateMascot(null, null, it, null) }
                )

                if (!settings.mascotAutoExpression) {
                    Spacer(Modifier.height(8.dp))
                    Text("Choose Manual Expression", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MascotExpression.entries) { expr ->
                            LumaFilterPill(
                                label = expr.label,
                                selected = settings.mascotManualExpression == expr,
                                onClick = { onUpdateMascot(null, null, null, expr) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                SettingsSwitchRow(
                    title = "Enable Mascot Home Widget",
                    subtitle = "Keep the transparent companion widget updated on your home screen",
                    checked = settings.mascotWidgetEnabled,
                    onCheckedChange = { onUpdateMascot(it, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "Show Deadline Number Badge",
                    subtitle = "Displays upcoming due count on the mascot widget",
                    checked = settings.mascotShowDeadlineNumber,
                    onCheckedChange = { onUpdateMascot(null, it, null, null) }
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Speed, title = "Active Mood Cut-offs")
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyValueMonoRow("Celebrating", "≥ ${thresholds.celebrate}%")
                        KeyValueMonoRow("Happy", "≥ ${thresholds.happy}%")
                        KeyValueMonoRow("Neutral", "≥ ${thresholds.neutral}%")
                        KeyValueMonoRow("Sad", "≥ ${thresholds.sad}%")
                        KeyValueMonoRow("Crying", "< ${thresholds.sad}%")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaTonalButton(
                        text = "Widget Options",
                        onClick = onOpenWidgets,
                        icon = Icons.Rounded.Widgets,
                        modifier = Modifier.weight(1f)
                    )
                    LumaSecondaryButton(
                        text = "Mood Rules",
                        onClick = onOpenRulebook,
                        icon = Icons.Rounded.MenuBook,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 3. Categories & Labels

@Composable
internal fun CategoriesSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onOpenCategoryColors: () -> Unit,
    onOpenReminderDefaults: () -> Unit,
    onOpenCustomize: () -> Unit
) {
    val settings = state.settings
    val ext = LocalLumaColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "TAXONOMY",
                title = "Categories & Labels",
                onBack = onBack,
                badge = "${EventCategory.entries.size} TYPES"
            )
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Palette, title = "Category Colours")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Custom colours immediately sync across Calendar chips, Event cards, and all Android widgets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EventCategory.entries) { cat ->
                        val c = categoryColor(cat.name, settings.customCategoryColors)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ext.cardSoftBg,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(c))
                                Text(cat.label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                LumaPrimaryButton(
                    text = "Edit Category Colours",
                    onClick = onOpenCategoryColors,
                    icon = Icons.Rounded.ColorLens,
                    modifier = Modifier.fillMaxWidth().testTag("settings_category_colors_btn")
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.NotificationsActive, title = "Category Default Reminders")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Configure automatic lead times, flash interruptions, and alarm sounds per category for every new event.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                LumaTonalButton(
                    text = "Manage Default Reminders",
                    onClick = onOpenReminderDefaults,
                    icon = Icons.Rounded.Tune,
                    modifier = Modifier.fillMaxWidth().testTag("settings_reminder_defaults_btn")
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Edit, title = "Rename Categories & Sub-Categories")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Category display names are editable inside Customize (PIN-protected) so your personal labels stay deliberate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                LumaSecondaryButton(
                    text = "Open Customize Points & Names",
                    onClick = onOpenCustomize,
                    icon = Icons.Rounded.LockOpen,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 4. Customize Points & Rules

@Composable
internal fun CustomizeRulesSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onCustomizationChanged: () -> Unit,
    onOpenRulebook: () -> Unit
) {
    val ext = LocalLumaColors.current
    val planned = PointRules.planned

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "SCORING ENGINE",
                title = "Customize Points & Rules",
                onBack = onBack,
                badge = "2-PIN LOCK"
            )
        }

        item {
            CustomizeCard(onChanged = onCustomizationChanged)
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Calculate, title = "Live Active Point Rates")
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyValueMonoRow("Personal Task", "+${(planned[EventCategory.PERSONAL_TASK] ?: 30.0).toInt()} pts/hr")
                        KeyValueMonoRow("Assignment / Project", "+${(planned[EventCategory.ASSIGNMENT] ?: 25.0).toInt()} pts/hr")
                        KeyValueMonoRow("Bytewise Session", "+${PointRules.BYTEWISE_POINTS_PER_HOUR.toInt()} pts/hr")
                        KeyValueMonoRow("Missed Bytewise Session", "${PointRules.BYTEWISE_MISSED_POINTS.toInt()} pts")
                        KeyValueMonoRow("Blank Waking Hour", "${PointRules.BLANK_POINTS_PER_HOUR.toInt()} pts/hr")
                        KeyValueMonoRow("Skipped Planned Task", "${PointRules.SKIPPED_POINTS_PER_HOUR.toInt()} pts/hr")
                        KeyValueMonoRow("Oversleep (>8h)", "${PointRules.OVERSLEEP_POINTS_PER_HOUR.toInt()} pts/hr")
                    }
                }
                Spacer(Modifier.height(12.dp))
                LumaTonalButton(
                    text = "Read Full Scoring Rulebook",
                    onClick = onOpenRulebook,
                    icon = Icons.Rounded.MenuBook,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 5. Sleep & Rest

@Composable
internal fun SleepRestSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onStartSleep: () -> Unit,
    onOpenRulebook: () -> Unit
) {
    val ext = LocalLumaColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "RECOVERY",
                title = "Sleep & Rest",
                onBack = onBack,
                badge = if (state.sleepActive) "SLEEPING" else "AWAKE"
            )
        }

        item {
            SleepModeCard(
                sleepActive = state.sleepActive,
                sleepStartMs = state.sleepStartMs,
                onStartSleep = onStartSleep
            )
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Rule, title = "Sleep Scoring Rules")
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyValueMonoRow("Head-Start Credit", "${LumaScoring.HEAD_START_PERCENT.toInt()}% per slept block share")
                        KeyValueMonoRow("Healthy Cap", "${LumaScoring.SLEEP_LIMIT_MINUTES / 60} hours")
                        KeyValueMonoRow("Oversleep Penalty", "${PointRules.OVERSLEEP_POINTS_PER_HOUR.toInt()} pts/hr after 8h")
                        KeyValueMonoRow("Wake Up Control", "Home screen only")
                    }
                }
                Spacer(Modifier.height(12.dp))
                LumaSecondaryButton(
                    text = "View Sleep Chapter in Rulebook",
                    onClick = onOpenRulebook,
                    icon = Icons.Rounded.MenuBook,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 6. Freestyle & Quotes

@Composable
internal fun FreestyleQuotesSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onUpdateModuleSettings: (Boolean?, String?, Boolean?, Boolean?, Boolean?) -> Unit,
    onCustomizationChanged: () -> Unit,
    onOpenCustomize: () -> Unit
) {
    val settings = state.settings
    val quoteMode = CustomStore.quoteMode.value
    val linesCount = CustomStore.customLines.value.size

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "SPONTANEOUS FOCUS",
                title = "Freestyle & Quotes",
                onBack = onBack,
                badge = settings.freestyleState.name
            )
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Timer, title = "Freestyle Check-Ins")
                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = "Hourly Check-In Reminders",
                    subtitle = "Nudge every hour while Freestyle timer is running so you can split & log time",
                    checked = settings.freestyleHourlyCheckIn,
                    onCheckedChange = { onUpdateModuleSettings(null, null, it, null, null) }
                )
                SettingsSwitchRow(
                    title = "Offer Review After Logging",
                    subtitle = "Prompt to write a reflection/review right after finishing a Freestyle session",
                    checked = settings.postTaskReviewPrompts,
                    onCheckedChange = { onUpdateModuleSettings(null, null, null, null, it) }
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.FormatQuote, title = "Home Motivational Card")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Choose whether Home shows built-in lines, your custom quotes ($linesCount saved), both, or hides the card.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                QuoteMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                CustomStore.setQuoteMode(mode)
                                onCustomizationChanged()
                            }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(
                            selected = quoteMode == mode,
                            onClick = {
                                CustomStore.setQuoteMode(mode)
                                onCustomizationChanged()
                            }
                        )
                        Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                LumaTonalButton(
                    text = "Add or Edit Custom Lines",
                    onClick = onOpenCustomize,
                    icon = Icons.Rounded.Edit,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 7. Calendar & Time

@Composable
internal fun CalendarTimeSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onUpdateCalendarTime: (Boolean?, Boolean?, Int?, Int?) -> Unit,
    onUpdateModuleSettings: (Boolean?, String?, Boolean?, Boolean?, Boolean?) -> Unit
) {
    val settings = state.settings
    val ext = LocalLumaColors.current
    val zoneId = remember { LumaTime.zone().id }

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "SCHEDULE",
                title = "Calendar & Time",
                onBack = onBack,
                badge = if (settings.use24HourTime) "24H" else "12H"
            )
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Schedule, title = "Clock & Week Grid")
                Spacer(Modifier.height(12.dp))

                Text("Time Format", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LumaSegmentedControl(
                    items = listOf(false, true),
                    selected = settings.use24HourTime,
                    labelFor = { if (it) "24-Hour (14:30)" else "12-Hour (2:30 PM)" },
                    onSelect = { onUpdateCalendarTime(it, null, null, null) }
                )

                Spacer(Modifier.height(14.dp))
                Text("Week Starts On", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LumaSegmentedControl(
                    items = listOf(false, true),
                    selected = settings.weekStartsMonday,
                    labelFor = { if (it) "Monday" else "Sunday" },
                    onSelect = { onUpdateCalendarTime(null, it, null, null) }
                )

                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        KeyValueMonoRow("Active Device Timezone", zoneId)
                        KeyValueMonoRow("Today (ISO)", state.todayIso)
                    }
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.ViewTimeline, title = "Visible Day Timeline Hours")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Set your preferred waking window for Day Timeline focus.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                Text("Day Starts At", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 6, 7, 8, 9).forEach { hr ->
                        LumaFilterPill(
                            label = formatHourShort(hr, settings.use24HourTime),
                            selected = settings.dayTimelineStartHour == hr,
                            onClick = { onUpdateCalendarTime(null, null, hr, null) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Day Ends At", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(21, 22, 23, 24).forEach { hr ->
                        LumaFilterPill(
                            label = if (hr == 24) "12 AM" else formatHourShort(hr, settings.use24HourTime),
                            selected = settings.dayTimelineEndHour == hr,
                            onClick = { onUpdateCalendarTime(null, null, null, hr) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                LumaDivider()
                Spacer(Modifier.height(4.dp))
                SettingsSwitchRow(
                    title = "Show Diary Markers on Calendar",
                    subtitle = "Display diary entry chips on their corresponding calendar dates",
                    checked = settings.diaryCalendarMarkers,
                    onCheckedChange = { onUpdateModuleSettings(null, null, null, it, null) }
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 8. College Module & Bytewise

@Composable
internal fun CollegeModuleSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onUpdateModuleSettings: (Boolean?, String?, Boolean?, Boolean?, Boolean?) -> Unit,
    onOpenBytewise: () -> Unit,
    onSyncBytewise: () -> Unit,
    onUpdateBytewiseDefaults: (
        Boolean?, Int?, Int?, Boolean?, Int?, Boolean?, Boolean?, Boolean?, Boolean?, Boolean?, String?, String?, Int?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onApplyBytewiseDefaultsToUpcoming: () -> Unit = {},
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val settings = state.settings
    val ext = LocalLumaColors.current
    val scope = rememberCoroutineScope()
    var labelDraft by remember(settings.collegeCustomLabel) { mutableStateOf(settings.collegeCustomLabel) }
    var promptCfg by remember { mutableStateOf(PostLectureAttendanceManager.loadConfig(context)) }
    val tones = remember { io.github.impostor343.luma.reminders.AlarmPlayer.listTones(context) }
    var showBwAlarmPicker by remember { mutableStateOf(false) }
    val currentToneTitle = remember(tones, settings.bytewiseDefaultAlarmToneUri) {
        tones.firstOrNull { it.uri == settings.bytewiseDefaultAlarmToneUri }?.title.orEmpty()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "ACADEMICS",
                title = "College & Bytewise",
                onBack = onBack,
                badge = if (settings.showCollegeTab) "ACTIVE" else "HIDDEN"
            )
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.School, title = "College Module")
                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = "Show College Tab in Navigation",
                    subtitle = "Hide the academic tab when on vacation; your semesters & attendance remain safely stored",
                    checked = settings.showCollegeTab,
                    onCheckedChange = { onUpdateModuleSettings(it, null, null, null, null) }
                )

                Spacer(Modifier.height(10.dp))
                Text("Custom Tab Label", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = labelDraft,
                        onValueChange = { labelDraft = it.take(18) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        placeholder = { Text("College") },
                        modifier = Modifier.weight(1f)
                    )
                    LumaTonalButton(
                        text = "Save",
                        onClick = {
                            onUpdateModuleSettings(null, labelDraft, null, null, null)
                            onShowMessage("Tab label updated to \"${labelDraft.ifBlank { "College" }}\".")
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("College", "University", "Campus", "School", "Uni")) { preset ->
                        LumaFilterPill(
                            label = preset,
                            selected = settings.collegeCustomLabel.equals(preset, ignoreCase = true),
                            onClick = {
                                labelDraft = preset
                                onUpdateModuleSettings(null, preset, null, null, null)
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyValueMonoRow("Active Semester", state.activeSemester?.name ?: "None")
                        KeyValueMonoRow("Attendance Target", "${state.activeSemester?.attendanceThresholdPercent ?: 75}%")
                        KeyValueMonoRow("Subjects / Weekly Lectures", "${state.activeSubjects.size} / ${state.activeLectures.size}")
                    }
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Post-Lecture Quick Attendance"
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Sends a silent, gentle notification right when a scheduled lecture ends with direct Attended, Absent, and Cancelled buttons in the notification shade.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = "Enable Post-Lecture Prompt",
                    subtitle = if (promptCfg.enabled) {
                        if (state.activeLectures.isEmpty()) "Enabled — add lectures to your timetable to arm prompts"
                        else "${state.activeLectures.size} weekly lecture prompt(s) armed"
                    } else "Off — mark attendance manually in app or widget",
                    checked = promptCfg.enabled,
                    onCheckedChange = { enabled ->
                        promptCfg = PostLectureAttendanceManager.updateConfig(context, enabled = enabled)
                        scope.launch {
                            val count = withContext(Dispatchers.IO) {
                                PostLectureAttendanceManager.rescheduleAll(context)
                            }
                            onShowMessage(
                                if (enabled) "Armed $count post-lecture prompt(s)."
                                else "Post-lecture prompts turned off."
                            )
                        }
                    }
                )
                SettingsSwitchRow(
                    title = "Respect Quiet Hours",
                    subtitle = "Skip post-lecture prompts during your Quiet Hours window",
                    checked = promptCfg.respectQuietHours,
                    onCheckedChange = { respect ->
                        promptCfg = PostLectureAttendanceManager.updateConfig(context, respectQuietHours = respect)
                    }
                )

                Spacer(Modifier.height(8.dp))
                Text("Prompt Timing After Lecture Ends", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0 to "At End", 2 to "+2 min", 5 to "+5 min", 10 to "+10 min")) { (mins, label) ->
                        LumaFilterPill(
                            label = label,
                            selected = promptCfg.delayMinutes == mins,
                            onClick = {
                                promptCfg = PostLectureAttendanceManager.updateConfig(context, delayMinutes = mins)
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        PostLectureAttendanceManager.rescheduleAll(context)
                                    }
                                    onShowMessage("Post-lecture prompt timing set to $label.")
                                }
                            }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                LumaTonalButton(
                    text = "Send Test Attendance Notification",
                    icon = Icons.Rounded.MarkChatRead,
                    onClick = {
                        scope.launch {
                            val sent = withContext(Dispatchers.IO) {
                                PostLectureAttendanceManager.sendTestPrompt(context)
                            }
                            onShowMessage(
                                if (sent) "Test attendance prompt sent to your notification shade."
                                else "Enable notification permission in Android Settings first."
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Code, title = "Bytewise Two-Way Sync")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Signature-verified two-way offline sync • +30 pts/hr completed • -5 pts if planned session is missed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Status: ${state.bytewise.connectionStatus} • ${state.bytewise.completedSessions}/${state.bytewise.totalSessions} sessions",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaPrimaryButton(
                        text = "Switch to Bytewise",
                        onClick = onOpenBytewise,
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        modifier = Modifier.weight(1f).testTag("settings_switch_bytewise")
                    )
                    LumaTonalButton(
                        text = "Sync Now",
                        onClick = onSyncBytewise,
                        icon = Icons.Rounded.Sync
                    )
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.NotificationsActive, title = "Bytewise Session Defaults")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Default timing, time limit, reminders, voice/sound & end-of-session flash check applied to synced Bytewise plans.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))

                SettingsSwitchRow(
                    title = "Auto-Schedule Synced Plans",
                    subtitle = "Automatically place Bytewise planned dates onto your Luma timeline with reminders & flash checks",
                    checked = settings.bytewiseAutoSchedulePlanned,
                    onCheckedChange = { onUpdateBytewiseDefaults(it, null, null, null, null, null, null, null, null, null, null, null, null) }
                )

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Default Start Time", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "Starting time used when Bytewise only provides a planned date",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, h, m ->
                                    onUpdateBytewiseDefaults(null, h * 60 + m, null, null, null, null, null, null, null, null, null, null, null)
                                },
                                settings.bytewiseDefaultStartMinutes / 60,
                                settings.bytewiseDefaultStartMinutes % 60,
                                settings.use24HourTime
                            ).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Text(
                            io.github.impostor343.luma.ui.components.formatTimeMinutes(settings.bytewiseDefaultStartMinutes),
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = "Use Bytewise Estimated Duration",
                    subtitle = "Parse Bytewise's estimated time automatically (falls back to default duration below)",
                    checked = settings.bytewiseUseEstimatedDuration,
                    onCheckedChange = { onUpdateBytewiseDefaults(null, null, null, it, null, null, null, null, null, null, null, null, null) }
                )

                Spacer(Modifier.height(6.dp))
                Text("Default Time Limit", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(30, 45, 60, 90, 120)) { mins ->
                        LumaFilterPill(
                            label = if (mins >= 60 && mins % 60 == 0) "${mins / 60}h" else "${mins}m",
                            selected = settings.bytewiseDefaultDurationMinutes == mins,
                            onClick = { onUpdateBytewiseDefaults(null, null, mins, null, null, null, null, null, null, null, null, null, null) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Remind Before Start", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0, 5, 10, 15, 30, 60)) { mins ->
                        LumaFilterPill(
                            label = if (mins == 0) "At start" else "${mins}m before",
                            selected = settings.bytewiseDefaultRemindBeforeMinutes == mins,
                            onClick = { onUpdateBytewiseDefaults(null, null, null, null, mins, null, null, null, null, null, null, null, null) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = "Notifications",
                    subtitle = "Show notification before and at session start",
                    checked = settings.bytewiseDefaultNotification,
                    onCheckedChange = { onUpdateBytewiseDefaults(null, null, null, null, null, it, null, null, null, null, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "Flash Interruption at Start",
                    subtitle = "Pop up Luma Flash alert when a Bytewise session begins",
                    checked = settings.bytewiseDefaultFlashStart,
                    onCheckedChange = { onUpdateBytewiseDefaults(null, null, null, null, null, null, it, null, null, null, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "End-of-Session Flash Check",
                    subtitle = "When end time hits, prompt Completed / Not Completed (-5 pts) / Snooze",
                    checked = settings.bytewiseDefaultFlashEnd,
                    onCheckedChange = { onUpdateBytewiseDefaults(null, null, null, null, null, null, null, it, null, null, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "Vibrate",
                    subtitle = "Vibrate when Bytewise alerts trigger",
                    checked = settings.bytewiseDefaultVibrate,
                    onCheckedChange = { onUpdateBytewiseDefaults(null, null, null, null, null, null, null, null, null, it, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "Sound / Read Label",
                    subtitle = "Play configured sound or read session title aloud",
                    checked = settings.bytewiseDefaultSound,
                    onCheckedChange = { onUpdateBytewiseDefaults(null, null, null, null, null, null, null, null, it, null, null, null, null) }
                )

                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showBwAlarmPicker = true },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Default Alert Mode: " + io.github.impostor343.luma.ui.screens.calendar.alarmChoiceLabel(
                            settings.bytewiseDefaultAlarmMode,
                            currentToneTitle
                        ),
                        maxLines = 1
                    )
                }

                Spacer(Modifier.height(10.dp))
                Text("End-Check Snooze Duration", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15).forEach { sm ->
                        LumaFilterPill(
                            label = "$sm min",
                            selected = settings.bytewiseDefaultSnoozeMinutes == sm,
                            onClick = { onUpdateBytewiseDefaults(null, null, null, null, null, null, null, null, null, null, null, null, sm) }
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                LumaTonalButton(
                    text = "Apply Defaults to Upcoming Sessions",
                    onClick = onApplyBytewiseDefaultsToUpcoming,
                    icon = Icons.Rounded.EventRepeat,
                    modifier = Modifier.fillMaxWidth().testTag("settings_apply_bytewise_defaults")
                )
            }
        }
    }

    if (showBwAlarmPicker) {
        io.github.impostor343.luma.ui.screens.calendar.AlarmSoundPickerDialog(
            tones = tones,
            selectedMode = settings.bytewiseDefaultAlarmMode,
            selectedToneUri = settings.bytewiseDefaultAlarmToneUri,
            onPick = { mode, uri, _ ->
                onUpdateBytewiseDefaults(null, null, null, null, null, null, null, null, null, null, mode, uri, null)
                showBwAlarmPicker = false
            },
            onDismiss = { showBwAlarmPicker = false }
        )
    }
}

// ------------------------------------------------------------------ 9. Journal & Reviews

@Composable
internal fun JournalReviewsSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onUpdateModuleSettings: (Boolean?, String?, Boolean?, Boolean?, Boolean?) -> Unit,
    onOpenPrivacy: () -> Unit
) {
    val settings = state.settings
    val ext = LocalLumaColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "REFLECTIONS",
                title = "Journal & Reviews",
                onBack = onBack,
                badge = "${state.diaryEntries.size + state.reviews.size} ITEMS"
            )
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.EditNote, title = "Diary & Review Behaviour")
                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = "Diary Calendar Markers",
                    subtitle = "Automatically mirror diary entries onto Calendar dates",
                    checked = settings.diaryCalendarMarkers,
                    onCheckedChange = { onUpdateModuleSettings(null, null, null, it, null) }
                )
                SettingsSwitchRow(
                    title = "Post-Task & Freestyle Review Offers",
                    subtitle = "Ask to write a review when completing reviewable events (Exams, Movies, Books, Series)",
                    checked = settings.postTaskReviewPrompts,
                    onCheckedChange = { onUpdateModuleSettings(null, null, null, null, it) }
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.StarRate, title = "Rating Scales & Privacy")
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyValueMonoRow("Movies & Series Scale", "0.0 – 10.0 / 10")
                        KeyValueMonoRow("Exams, Books, Lectures, Projects", "1 – 5 Stars")
                        KeyValueMonoRow("Saved Diary Entries", "${state.diaryEntries.size}")
                        KeyValueMonoRow("Saved Reviews", "${state.reviews.size}")
                    }
                }
                Spacer(Modifier.height(12.dp))
                LumaTonalButton(
                    text = "Manage Diary & Power PIN Lock",
                    onClick = onOpenPrivacy,
                    icon = Icons.Rounded.Lock,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 10. Alarms, Flash & Quiet Hours

@Composable
internal fun AlarmsFlashSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onUpdateNotifications: (Boolean?, Boolean?, Boolean?, Boolean?, Boolean?, Int?, Int?) -> Unit,
    onOpenReminderDefaults: () -> Unit,
    onTestFlash: () -> Unit
) {
    val context = LocalContext.current
    val settings = state.settings
    val quietBadge = if (settings.quietHoursEnabled) {
        String.format(Locale.US, "%02d–%02d", settings.quietStartHour, settings.quietEndHour)
    } else "ACTIVE"

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "ALERT ENGINE",
                title = "Alarms, Flash & Quiet Hours",
                onBack = onBack,
                badge = quietBadge
            )
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.FlashOn, title = "Flash Interruption & Alerts")
                Spacer(Modifier.height(8.dp))

                ExactAlarmPermissionRow()

                SettingsSwitchRow(
                    title = "Flash Interruptions",
                    subtitle = "High-visibility reminder dialog when a scheduled task triggers",
                    checked = settings.flashInterruptionsEnabled,
                    onCheckedChange = { onUpdateNotifications(it, null, null, null, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "Respect Screen-Off",
                    subtitle = "Do not wake the screen for flash reminders when locked",
                    checked = settings.flashRespectScreenOff,
                    onCheckedChange = { onUpdateNotifications(null, it, null, null, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "Notification Sound",
                    subtitle = "Play alert chime for reminders",
                    checked = settings.notificationSoundEnabled,
                    onCheckedChange = { onUpdateNotifications(null, null, it, null, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "Vibration",
                    subtitle = "Haptic pulse when reminders trigger",
                    checked = settings.notificationVibrateEnabled,
                    onCheckedChange = { onUpdateNotifications(null, null, null, it, null, null, null) }
                )

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaPrimaryButton(
                        text = "Test Flash Panel",
                        onClick = onTestFlash,
                        icon = Icons.Rounded.Bolt,
                        modifier = Modifier.weight(1f)
                    )
                    LumaTonalButton(
                        text = "Default Rules",
                        onClick = onOpenReminderDefaults,
                        icon = Icons.Rounded.Tune,
                        modifier = Modifier.weight(1f).testTag("settings_reminder_defaults_btn")
                    )
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.DoNotDisturbOn, title = "Quiet Hours")
                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = "Enable Quiet Hours",
                    subtitle = "Suppresses flash interruptions & alert sounds during your quiet window",
                    checked = settings.quietHoursEnabled,
                    onCheckedChange = { onUpdateNotifications(null, null, null, null, it, null, null) }
                )

                if (settings.quietHoursEnabled) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        LumaSecondaryButton(
                            text = "Start: ${formatHourShort(settings.quietStartHour, settings.use24HourTime)}",
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, _ -> onUpdateNotifications(null, null, null, null, null, h, null) },
                                    settings.quietStartHour,
                                    0,
                                    settings.use24HourTime
                                ).show()
                            },
                            icon = Icons.Rounded.NightsStay,
                            modifier = Modifier.weight(1f)
                        )
                        LumaSecondaryButton(
                            text = "End: ${formatHourShort(settings.quietEndHour, settings.use24HourTime)}",
                            onClick = {
                                TimePickerDialog(
                                    context,
                                    { _, h, _ -> onUpdateNotifications(null, null, null, null, null, null, h) },
                                    settings.quietEndHour,
                                    0,
                                    settings.use24HourTime
                                ).show()
                            },
                            icon = Icons.Rounded.WbTwilight,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            DailyDigestCard()
        }
    }
}

// ------------------------------------------------------------------ 11. Privacy Locks & Backup

@Composable
internal fun PrivacyBackupSubScreen(
    onBack: () -> Unit,
    onExportClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onRunIntegrityCheck: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val scope = rememberCoroutineScope()
    var autoCfg by remember { mutableStateOf(AutoBackupManager.loadConfig(context)) }
    var runningAutoBackup by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            autoCfg = AutoBackupManager.updateSchedule(
                context = context,
                treeUri = uri.toString()
            )
            onShowMessage("Auto-backup folder saved.")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "SECURITY & DATA",
                title = "Privacy Locks & Backup",
                onBack = onBack,
                badge = "0% ADS"
            )
        }

        item {
            LockSettingsCard()
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.AutoMirrored.Rounded.ScheduleSend, title = "Scheduled Weekly Auto-Backup")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Automatically saves a full JSON backup every week and deletes the previous auto-backup file once the new one succeeds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                SettingsSwitchRow(
                    title = "Enable Weekly Auto-Backup",
                    subtitle = if (autoCfg.enabled) {
                        "Every ${AutoBackupManager.dayOfWeekShortLabel(autoCfg.dayOfWeek)} at " +
                            String.format(Locale.US, "%02d:%02d", autoCfg.hour, autoCfg.minute)
                    } else "Off — turn on for automatic weekly backups",
                    checked = autoCfg.enabled,
                    onCheckedChange = { enabled ->
                        autoCfg = AutoBackupManager.updateSchedule(
                            context = context,
                            enabled = enabled
                        )
                        onShowMessage(if (enabled) "Weekly auto-backup scheduled." else "Weekly auto-backup paused.")
                    }
                )

                Spacer(Modifier.height(8.dp))
                Text("Backup Day", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                val weekDays = listOf(
                    Calendar.SUNDAY,
                    Calendar.MONDAY,
                    Calendar.TUESDAY,
                    Calendar.WEDNESDAY,
                    Calendar.THURSDAY,
                    Calendar.FRIDAY,
                    Calendar.SATURDAY
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(weekDays) { dow ->
                        LumaFilterPill(
                            label = AutoBackupManager.dayOfWeekShortLabel(dow),
                            selected = autoCfg.dayOfWeek == dow,
                            onClick = {
                                autoCfg = AutoBackupManager.updateSchedule(
                                    context = context,
                                    dayOfWeek = dow
                                )
                            }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, h, m ->
                                    autoCfg = AutoBackupManager.updateSchedule(
                                        context = context,
                                        hour = h,
                                        minute = m
                                    )
                                },
                                autoCfg.hour,
                                autoCfg.minute,
                                DateFormat.is24HourFormat(context)
                            ).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(String.format(Locale.US, "Time %02d:%02d", autoCfg.hour, autoCfg.minute))
                    }
                    OutlinedButton(
                        onClick = { folderPicker.launch(null) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (autoCfg.treeUri.isBlank()) "Pick Folder" else "Change Folder", maxLines = 1)
                    }
                }

                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        KeyValueMonoRow(
                            "Destination",
                            if (autoCfg.treeUri.isBlank()) "App Backups Folder" else "Custom Folder (SAF)"
                        )
                        KeyValueMonoRow(
                            "Retention",
                            "Latest 1 file (deletes previous)"
                        )
                        if (autoCfg.lastFileName.isNotBlank()) {
                            KeyValueMonoRow("Last File", autoCfg.lastFileName)
                        }
                        if (autoCfg.lastStatus.isNotBlank()) {
                            Text(
                                text = autoCfg.lastStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaTonalButton(
                        text = if (runningAutoBackup) "Backing up..." else "Run Auto-Backup Now",
                        icon = Icons.Rounded.Backup,
                        onClick = {
                            if (!runningAutoBackup) {
                                runningAutoBackup = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        AutoBackupManager.runAutoBackupNow(context)
                                    }
                                    autoCfg = AutoBackupManager.loadConfig(context)
                                    runningAutoBackup = false
                                    res.onSuccess { onShowMessage(it) }
                                        .onFailure { onShowMessage("Auto-backup failed: ${it.message}") }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (autoCfg.treeUri.isNotBlank()) {
                        TextButton(
                            onClick = {
                                autoCfg = AutoBackupManager.updateSchedule(
                                    context = context,
                                    treeUri = ""
                                )
                                onShowMessage("Reset to App Backups Folder.")
                            }
                        ) { Text("Reset Folder") }
                    }
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Save, title = "Manual Local JSON Backup & Integrity")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Export a complete local JSON snapshot of your events, college data, Study Vault, Exam Plans, reviews, series, top lists, and diary—or restore safely anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaPrimaryButton(
                        text = "Export JSON",
                        onClick = onExportClick,
                        icon = Icons.Rounded.UploadFile,
                        modifier = Modifier.weight(1f).testTag("settings_export_backup")
                    )
                    LumaTonalButton(
                        text = "Restore JSON",
                        onClick = onRestoreClick,
                        icon = Icons.Rounded.Restore,
                        modifier = Modifier.weight(1f).testTag("settings_restore_backup")
                    )
                }
                Spacer(Modifier.height(10.dp))
                LumaSecondaryButton(
                    text = "Run Data Integrity Check",
                    onClick = onRunIntegrityCheck,
                    icon = Icons.Rounded.VerifiedUser,
                    modifier = Modifier.fillMaxWidth().testTag("settings_integrity_check")
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Verified, title = "Ad-Free & Offline Guarantee")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Luma contains zero advertisements, zero analytics SDKs, and zero cloud tracking. Your schedule and diary never leave your device unless you explicitly export a backup file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 12. Help, Permissions & Diagnostics

@Composable
internal fun HelpDiagnosticsSubScreen(
    onBack: () -> Unit,
    onRunIntegrityCheck: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var crashReport by remember(refreshTick) { mutableStateOf(CrashReporter.peekLatestCrashReport(context)) }

    val notifGranted = remember(refreshTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val exactAlarmGranted = remember(refreshTick) {
        val mgr = context.getSystemService(AlarmManager::class.java)
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || mgr?.canScheduleExactAlarms() == true
    }
    val overlayGranted = remember(refreshTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
    }
    val batteryUnrestricted = remember(refreshTick) {
        val pm = context.getSystemService(PowerManager::class.java)
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    val allGood = notifGranted && exactAlarmGranted && overlayGranted && batteryUnrestricted

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "SYSTEM HEALTH",
                title = "Help, Permissions & Diagnostics",
                onBack = onBack,
                badge = if (allGood) "ALL READY" else "CHECK"
            )
        }

        item {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SettingsSectionHeading(icon = Icons.Rounded.AdminPanelSettings, title = "Permission Status")
                    TextButton(onClick = { refreshTick++ }) { Text("Recheck") }
                }
                Spacer(Modifier.height(8.dp))

                PermissionStatusRow(
                    title = "Notifications",
                    subtitle = "Required for reminders, alarms & daily digest",
                    granted = notifGranted,
                    onFix = {
                        runCatching {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            context.startActivity(intent)
                        }
                    }
                )
                LumaDivider()
                PermissionStatusRow(
                    title = "Exact Alarms",
                    subtitle = "Ensures reminders fire at the exact scheduled minute",
                    granted = exactAlarmGranted,
                    onFix = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                                )
                            }
                        }
                    }
                )
                LumaDivider()
                PermissionStatusRow(
                    title = "Display Over Other Apps",
                    subtitle = "Allows full-screen Flash Interruptions to appear over apps",
                    granted = overlayGranted,
                    onFix = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            )
                        }
                    }
                )
                LumaDivider()
                PermissionStatusRow(
                    title = "Unrestricted Battery",
                    subtitle = "Prevents Android OEMs from delaying widgets & alarms",
                    granted = batteryUnrestricted,
                    onFix = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }.onFailure {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                )
                            }
                        }
                    }
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.PhoneAndroid, title = "Android Reliability Guide")
                Spacer(Modifier.height(8.dp))
                val tips = listOf(
                    "Samsung / OneUI: Set Battery to \"Unrestricted\" and remove Luma from Deep Sleeping Apps so alarms & widgets stay punctual.",
                    "Xiaomi / MIUI / HyperOS: Enable \"Autostart\" and allow \"Display pop-up windows while running in background\" for Flash Interruptions.",
                    "OnePlus / Oppo / Vivo: Lock Luma in Recents if widgets pause overnight, and allow Exact Alarms."
                )
                tips.forEach { tip ->
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Text(tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(10.dp))
                LumaSecondaryButton(
                    text = "Run Database Integrity Check",
                    onClick = onRunIntegrityCheck,
                    icon = Icons.Rounded.VerifiedUser,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.BugReport, title = "Local Crash Reports")
                Spacer(Modifier.height(6.dp))
                if (crashReport == null) {
                    Text(
                        text = "No uncaught crash reports saved on this device. Everything is running cleanly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.cardSoftBg,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = crashReport!!.take(700),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        LumaPrimaryButton(
                            text = "Share Report",
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Luma crash report")
                                    putExtra(Intent.EXTRA_TEXT, crashReport)
                                    clipData = ClipData.newPlainText("Luma crash report", crashReport)
                                }
                                context.startActivity(Intent.createChooser(send, "Share crash report"))
                            },
                            icon = Icons.Rounded.Share,
                            modifier = Modifier.weight(1f)
                        )
                        LumaSecondaryButton(
                            text = "Clear",
                            onClick = {
                                CrashReporter.clearCrashReport(context)
                                crashReport = null
                                onShowMessage("Saved crash report cleared.")
                            },
                            icon = Icons.Rounded.DeleteOutline
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onFix: () -> Unit
) {
    val ext = LocalLumaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            LumaPillBadge(
                label = "GRANTED",
                color = ext.success
            )
        } else {
            LumaTonalButton(text = "Allow", onClick = onFix)
        }
    }
}

// ------------------------------------------------------------------ 13. About LUMA

@Composable
internal fun AboutLumaSubScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onOpenRulebook: () -> Unit
) {
    val ext = LocalLumaColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "ECOSYSTEM",
                title = "About LUMA",
                onBack = onBack,
                badge = "v${BuildConfig.VERSION_NAME}"
            )
        }

        item {
            LumaCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    LumaMascotImage(
                        expression = state.mascotExpression,
                        size = 72.dp,
                        interactive = true
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("LUMA", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} • Offline Personal Ecosystem",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Zero accounts. Zero ads. Pure local architecture.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Storage, title = "Local Database Snapshot")
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        KeyValueMonoRow("Calendar Events", "${state.events.size}")
                        KeyValueMonoRow("Freestyle Logs", "${state.freestyleLogs.size}")
                        KeyValueMonoRow("College Semesters", "${state.semesters.size}")
                        KeyValueMonoRow("Active Subjects / Lectures", "${state.activeSubjects.size} / ${state.activeLectures.size}")
                        KeyValueMonoRow("Diary Entries", "${state.diaryEntries.size}")
                        KeyValueMonoRow("Reviews (Media & Academic)", "${state.reviews.size}")
                        KeyValueMonoRow("Bytewise Completed", "${state.bytewise.completedSessions} / ${state.bytewise.totalSessions}")
                    }
                }
            }
        }

        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.Architecture, title = "Local-First Commitment")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Built with Jetpack Compose, Material 3, Room SQLite, and Preferences DataStore. Every scoring rule, threshold, and home-screen widget operates deterministically offline on your device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                LumaTonalButton(
                    text = "Open 15-Chapter Rulebook",
                    onClick = onOpenRulebook,
                    icon = Icons.Rounded.MenuBook,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
internal fun KeyValueMonoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

internal fun formatHourShort(hour24: Int, use24h: Boolean): String {
    val h = hour24.coerceIn(0, 23)
    if (use24h) return String.format(Locale.US, "%02d:00", h)
    val amPm = if (h < 12) "AM" else "PM"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$h12 $amPm"
}

/** Android 12+ can delay alarms unless exact alarms are allowed. Shows a button only when denied. */
@Composable
internal fun ExactAlarmPermissionRow() {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val alarmManager = context.getSystemService(AlarmManager::class.java)
    val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        alarmManager?.canScheduleExactAlarms() == true
    if (!exactAllowed) {
        OutlinedButton(
            onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.9.dp, ext.cardBorder)
        ) {
            Text("Allow exact alarm timing (on-time notifications)", maxLines = 2)
        }
        Spacer(Modifier.height(8.dp))
    }
}
