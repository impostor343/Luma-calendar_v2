package io.github.impostor343.luma.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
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
import io.github.impostor343.luma.BuildConfig
import io.github.impostor343.luma.data.db.ReminderRuleEntity
import io.github.impostor343.luma.data.model.*
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.reminders.AlarmPlayer
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.LumaMotion
import io.github.impostor343.luma.ui.components.rememberReducedMotion
import io.github.impostor343.luma.ui.screens.calendar.AlarmSoundPickerDialog
import io.github.impostor343.luma.ui.screens.calendar.alarmChoiceLabel
import io.github.impostor343.luma.ui.screens.calendar.reminderTimingText
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.categoryColor
import io.github.impostor343.luma.ui.theme.parseHexColor
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

enum class SettingsSection {
    APPEARANCE,
    MASCOT,
    CATEGORIES_LABELS,
    CUSTOMIZE_RULES,
    SLEEP_REST,
    FREESTYLE_QUOTES,
    CALENDAR_TIME,
    COLLEGE_MODULE,
    JOURNAL_REVIEWS,
    ALARMS_FLASH,
    WIDGETS,
    RULEBOOK,
    PRIVACY_BACKUP,
    HELP_DIAGNOSTICS,
    ABOUT
}

private data class SettingsCategoryEntry(
    val section: SettingsSection,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val keywords: String
)

@Composable
fun SettingsScreen(
    state: LumaUiState,
    onBack: () -> Unit = {},
    onSetThemeMode: (ThemeMode) -> Unit,
    onStartSleep: () -> Unit = {},
    onSetAccent: (AccentPreset) -> Unit,
    onSetFontScale: (FontScalePreset) -> Unit,
    onSetFontScaleMultiplier: (Float) -> Unit = {},
    onSetAutoFontScaling: (Boolean) -> Unit = {},
    onSetFontStyle: (FontStylePreset) -> Unit = {},
    onSetColorMix: (ColorMixPreset) -> Unit = {},
    onSetReducedMotion: (Boolean) -> Unit = {},
    onSetCategoryColor: (EventCategory, String) -> Unit,
    onResetCategoryColors: () -> Unit,
    onUpdateMascot: (Boolean?, Boolean?, Boolean?, MascotExpression?) -> Unit,
    onUpdateNotifications: (Boolean?, Boolean?, Boolean?, Boolean?, Boolean?, Int?, Int?) -> Unit,
    onUpdateCalendarTime: (Boolean?, Boolean?, Int?, Int?) -> Unit = { _, _, _, _ -> },
    onUpdateModuleSettings: (Boolean?, String?, Boolean?, Boolean?, Boolean?) -> Unit = { _, _, _, _, _ -> },
    onUpdateWidgetSettings: (
        Int?, Boolean?, String?,
        Boolean?, Boolean?, Int?,
        String?, Boolean?, Boolean?, Boolean?, Boolean?, Boolean?, Int?, Int?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onRefreshWidgets: () -> Unit = {},
    onTestFlash: () -> Unit = {},
    onSaveDefaultReminder: (ReminderRuleEntity) -> Unit,
    onDeleteReminderRule: (String) -> Unit,
    onOpenBytewise: () -> Unit,
    onSyncBytewise: () -> Unit,
    onUpdateBytewiseDefaults: (
        Boolean?, Int?, Int?, Boolean?, Int?, Boolean?, Boolean?, Boolean?, Boolean?, Boolean?, String?, String?, Int?
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onApplyBytewiseDefaultsToUpcoming: () -> Unit = {},
    onExportBackup: suspend () -> String,
    onRestoreBackup: (String) -> Unit,
    onRunIntegrityCheck: () -> Unit,
    onDismissIntegrity: () -> Unit,
    onShowMessage: (String) -> Unit,
    onCustomizationChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = state.settings
    val ext = LocalLumaColors.current
    val reducedMotion = rememberReducedMotion()

    var activeSection by remember { mutableStateOf<SettingsSection?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var rulebookInitialQuery by remember { mutableStateOf("") }

    var showCategoryColorsDialog by remember { mutableStateOf(false) }
    var showReminderDefaultsDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = activeSection != null) {
        activeSection = null
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = onExportBackup()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                }.onSuccess {
                    onShowMessage("Local backup exported safely.")
                }.onFailure {
                    onShowMessage("Export failed: ${it.message}")
                }
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { text ->
                if (!text.isNullOrBlank()) onRestoreBackup(text)
            }.onFailure {
                onShowMessage("Could not read backup file: ${it.message}")
            }
        }
    }

    val categories = remember(settings, state.sleepActive, state.mascotExpression) {
        listOf(
            SettingsCategoryEntry(
                section = SettingsSection.APPEARANCE,
                title = "Appearance & Display",
                subtitle = "${settings.themeMode.label} theme, ${settings.accentPreset.label}, ${settings.fontStylePreset.label}, reduced motion",
                icon = Icons.Outlined.Palette,
                keywords = "theme dark light obsidian porcelain accent color colour mix font style size typography motion animation"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.MASCOT,
                title = "Mascot & Companion",
                subtitle = "Live mood engine (${state.mascotExpression.label}), manual expression & deadline badge",
                icon = Icons.Outlined.Mood,
                keywords = "mascot companion anime face expression mood celebrating happy sad panic deadline badge"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.CATEGORIES_LABELS,
                title = "Categories & Subcategories",
                subtitle = "Category colours, custom display labels & default reminder rules",
                icon = Icons.Outlined.Category,
                keywords = "category categories labels colors colours sub-categories reminders default"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.CUSTOMIZE_RULES,
                title = "Customize Points & Rules",
                subtitle = "Per-hour points, mascot thresholds & PIN-guarded rule overrides",
                icon = Icons.Outlined.Tune,
                keywords = "customize points scoring hourly rate blank skipped oversleep thresholds pin power"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.SLEEP_REST,
                title = "Sleep & Rest",
                subtitle = if (state.sleepActive) "Sleep Mode active (locked until Wake up on Home)" else "Sleep mode, 35% block head-start & 8h cap rules",
                icon = Icons.Outlined.Bedtime,
                keywords = "sleep rest bedtime wake head start 35% oversleep dark"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.FREESTYLE_QUOTES,
                title = "Freestyle & Quotes",
                subtitle = "Hourly check-ins, motivational lines, custom notes & quote card",
                icon = Icons.Outlined.Timer,
                keywords = "freestyle timer stopwatch hourly check-in quotes motivational lines notes"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.CALENDAR_TIME,
                title = "Calendar & Time",
                subtitle = "${if (settings.use24HourTime) "24h" else "12h"} format, ${if (settings.weekStartsMonday) "Monday" else "Sunday"} week start, visible timeline hours",
                icon = Icons.Outlined.CalendarMonth,
                keywords = "calendar time 12h 24h format timezone week start monday sunday timeline hours"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.COLLEGE_MODULE,
                title = "College Module",
                subtitle = "Show/hide module, custom label (${settings.collegeCustomLabel}), attendance & Bytewise sync",
                icon = Icons.Outlined.School,
                keywords = "college university module tab label attendance gtu results semester timetable bytewise sync"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.JOURNAL_REVIEWS,
                title = "Journal & Reviews",
                subtitle = "Diary preferences, calendar markers, 0–10 media & review prompts",
                icon = Icons.Outlined.Book,
                keywords = "journal diary reviews ratings movies series 10 stars books exams prompts markers"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.ALARMS_FLASH,
                title = "Alarms, Flash & Quiet Hours",
                subtitle = "Flash interruption test, screen-off respect, quiet hours, digest",
                icon = Icons.Outlined.Alarm,
                keywords = "alarm flash interruption test screen-off quiet hours do not disturb digest sound vibrate exact"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.WIDGETS,
                title = "Widgets",
                subtitle = "Companion, Calendar & configurable Agenda widget sections",
                icon = Icons.Outlined.Widgets,
                keywords = "widget widgets home screen pin mascot calendar agenda lectures horizon chips"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.RULEBOOK,
                title = "Rules & Rulebook",
                subtitle = "Interactive 15-chapter Rulebook matching your live rules",
                icon = Icons.Outlined.MenuBook,
                keywords = "rule rules rulebook manual guide formula blocks scoring 35% attendance spi cpi cgpa"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.PRIVACY_BACKUP,
                title = "Privacy Locks & Backup",
                subtitle = "Independent Luma PIN & Power PIN, JSON backup/restore & integrity",
                icon = Icons.Outlined.Lock,
                keywords = "privacy lock pin power biometric diary backup export restore json integrity offline ad-free"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.HELP_DIAGNOSTICS,
                title = "Help, Permissions & Diagnostics",
                subtitle = "Permission status, Android reliability guide & crash reports",
                icon = Icons.Outlined.HelpOutline,
                keywords = "help permission notifications exact alarm overlay battery optimization crash report diagnostics"
            ),
            SettingsCategoryEntry(
                section = SettingsSection.ABOUT,
                title = "About LUMA",
                subtitle = "v${BuildConfig.VERSION_NAME}, local-first commitment & storage overview",
                icon = Icons.Outlined.Info,
                keywords = "about luma version local-first offline architecture database counts"
            )
        )
    }

    AnimatedContent(
        targetState = activeSection,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                fadeIn(tween(LumaMotion.TAB_ENTER_MS, easing = LumaMotion.EasingGentle)) togetherWith
                    fadeOut(tween(LumaMotion.TAB_EXIT_MS))
            }
        },
        label = "settings_section_nav"
    ) { section ->
        when (section) {
            null -> {
                SettingsHubContent(
                    categories = categories,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onBack = onBack,
                    onOpenSection = { target ->
                        if (target == SettingsSection.RULEBOOK && searchQuery.isNotBlank()) {
                            rulebookInitialQuery = searchQuery
                        } else {
                            rulebookInitialQuery = ""
                        }
                        activeSection = target
                    },
                    onOpenRulebookWithQuery = { q ->
                        rulebookInitialQuery = q
                        activeSection = SettingsSection.RULEBOOK
                    }
                )
            }

            SettingsSection.APPEARANCE -> AppearanceSubScreen(
                state = state,
                onBack = { activeSection = null },
                onSetThemeMode = onSetThemeMode,
                onSetAccent = onSetAccent,
                onSetFontScale = onSetFontScale,
                onSetFontScaleMultiplier = onSetFontScaleMultiplier,
                onSetAutoFontScaling = onSetAutoFontScaling,
                onSetFontStyle = onSetFontStyle,
                onSetColorMix = onSetColorMix,
                onSetReducedMotion = onSetReducedMotion
            )

            SettingsSection.MASCOT -> MascotSubScreen(
                state = state,
                onBack = { activeSection = null },
                onUpdateMascot = onUpdateMascot,
                onOpenWidgets = { activeSection = SettingsSection.WIDGETS },
                onOpenRulebook = {
                    rulebookInitialQuery = "mascot"
                    activeSection = SettingsSection.RULEBOOK
                }
            )

            SettingsSection.CATEGORIES_LABELS -> CategoriesSubScreen(
                state = state,
                onBack = { activeSection = null },
                onOpenCategoryColors = { showCategoryColorsDialog = true },
                onOpenReminderDefaults = { showReminderDefaultsDialog = true },
                onOpenCustomize = { activeSection = SettingsSection.CUSTOMIZE_RULES }
            )

            SettingsSection.CUSTOMIZE_RULES -> CustomizeRulesSubScreen(
                state = state,
                onBack = { activeSection = null },
                onCustomizationChanged = onCustomizationChanged,
                onOpenRulebook = {
                    rulebookInitialQuery = "scoring"
                    activeSection = SettingsSection.RULEBOOK
                }
            )

            SettingsSection.SLEEP_REST -> SleepRestSubScreen(
                state = state,
                onBack = { activeSection = null },
                onStartSleep = onStartSleep,
                onOpenRulebook = {
                    rulebookInitialQuery = "sleep"
                    activeSection = SettingsSection.RULEBOOK
                }
            )

            SettingsSection.FREESTYLE_QUOTES -> FreestyleQuotesSubScreen(
                state = state,
                onBack = { activeSection = null },
                onUpdateModuleSettings = onUpdateModuleSettings,
                onCustomizationChanged = onCustomizationChanged,
                onOpenCustomize = { activeSection = SettingsSection.CUSTOMIZE_RULES }
            )

            SettingsSection.CALENDAR_TIME -> CalendarTimeSubScreen(
                state = state,
                onBack = { activeSection = null },
                onUpdateCalendarTime = onUpdateCalendarTime,
                onUpdateModuleSettings = onUpdateModuleSettings
            )

            SettingsSection.COLLEGE_MODULE -> CollegeModuleSubScreen(
                state = state,
                onBack = { activeSection = null },
                onUpdateModuleSettings = onUpdateModuleSettings,
                onOpenBytewise = onOpenBytewise,
                onSyncBytewise = onSyncBytewise,
                onUpdateBytewiseDefaults = onUpdateBytewiseDefaults,
                onApplyBytewiseDefaultsToUpcoming = onApplyBytewiseDefaultsToUpcoming,
                onShowMessage = onShowMessage
            )

            SettingsSection.JOURNAL_REVIEWS -> JournalReviewsSubScreen(
                state = state,
                onBack = { activeSection = null },
                onUpdateModuleSettings = onUpdateModuleSettings,
                onOpenPrivacy = { activeSection = SettingsSection.PRIVACY_BACKUP }
            )

            SettingsSection.ALARMS_FLASH -> AlarmsFlashSubScreen(
                state = state,
                onBack = { activeSection = null },
                onUpdateNotifications = onUpdateNotifications,
                onOpenReminderDefaults = { showReminderDefaultsDialog = true },
                onTestFlash = onTestFlash
            )

            SettingsSection.WIDGETS -> SettingsWidgetsScreen(
                state = state,
                onBack = { activeSection = null },
                onUpdateMascot = onUpdateMascot,
                onUpdateCalendarTime = onUpdateCalendarTime,
                onUpdateWidgetSettings = onUpdateWidgetSettings,
                onRefreshWidgets = onRefreshWidgets,
                onShowMessage = onShowMessage
            )

            SettingsSection.RULEBOOK -> LumaRulebookScreen(
                state = state,
                initialQuery = rulebookInitialQuery,
                onBack = { activeSection = null },
                onJumpToSection = { target -> activeSection = target }
            )

            SettingsSection.PRIVACY_BACKUP -> PrivacyBackupSubScreen(
                onBack = { activeSection = null },
                onExportClick = {
                    exportLauncher.launch("luma-backup-${LocalDate.now(LumaTime.zone())}.json")
                },
                onRestoreClick = {
                    restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                onRunIntegrityCheck = onRunIntegrityCheck,
                onShowMessage = onShowMessage
            )

            SettingsSection.HELP_DIAGNOSTICS -> HelpDiagnosticsSubScreen(
                onBack = { activeSection = null },
                onRunIntegrityCheck = onRunIntegrityCheck,
                onShowMessage = onShowMessage
            )

            SettingsSection.ABOUT -> AboutLumaSubScreen(
                state = state,
                onBack = { activeSection = null },
                onOpenRulebook = {
                    rulebookInitialQuery = ""
                    activeSection = SettingsSection.RULEBOOK
                }
            )
        }
    }

    if (showCategoryColorsDialog) {
        CategoryColorsDialog(
            customColors = settings.customCategoryColors,
            onSetColor = onSetCategoryColor,
            onReset = onResetCategoryColors,
            onDismiss = { showCategoryColorsDialog = false }
        )
    }

    if (showReminderDefaultsDialog) {
        CategoryReminderDefaultsDialog(
            allRules = state.reminders.filter { it.eventId == null },
            onAddRule = onSaveDefaultReminder,
            onDeleteRule = onDeleteReminderRule,
            onDismiss = { showReminderDefaultsDialog = false }
        )
    }

    state.integrityReport?.let { report ->
        AlertDialog(
            onDismissRequest = onDismissIntegrity,
            shape = RoundedCornerShape(28.dp),
            containerColor = ext.cardBg,
            title = { Text("Data Integrity Report", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        report.summary,
                        fontWeight = FontWeight.SemiBold,
                        color = if (report.isHealthy) ext.success else ext.warning
                    )
                    Text("Events: ${report.totalEvents} • Semesters: ${report.totalSemesters}", style = MaterialTheme.typography.bodySmall)
                    Text("Lectures: ${report.totalLectures} • Attendance: ${report.totalAttendanceRecords}", style = MaterialTheme.typography.bodySmall)
                    Text("Reviews: ${report.totalReviews} • Bytewise: ${report.totalBytewiseRecords}", style = MaterialTheme.typography.bodySmall)
                    Text("Duplicate attendance issues: ${report.duplicateAttendanceIssues}", style = MaterialTheme.typography.bodySmall)
                    Text("Orphaned lecture issues: ${report.orphanedLectureIssues}", style = MaterialTheme.typography.bodySmall)
                    Text("Duplicate subject issues: ${report.duplicateSubjectIssues}", style = MaterialTheme.typography.bodySmall)
                    Text("Orphaned result issues: ${report.orphanedResultIssues}", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = onDismissIntegrity, shape = RoundedCornerShape(14.dp)) { Text("OK") }
            }
        )
    }
}

@Composable
private fun SettingsHubContent(
    categories: List<SettingsCategoryEntry>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenSection: (SettingsSection) -> Unit,
    onOpenRulebookWithQuery: (String) -> Unit
) {
    val q = searchQuery.trim().lowercase(Locale.US)
    val filtered = remember(categories, q) {
        if (q.isEmpty()) categories
        else categories.filter {
            it.title.lowercase(Locale.US).contains(q) ||
                it.subtitle.lowercase(Locale.US).contains(q) ||
                it.keywords.lowercase(Locale.US).contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Architectural Top Bar matching the reference screenshot
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                        text = "PREFERENCES",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Architectural Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        text = "Search settings, rules, or features...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_search_field")
            )
        }

        // Category Cards
        if (filtered.isEmpty()) {
            item {
                LumaCard {
                    Text(
                        text = "No matching settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "No settings category matched \"$searchQuery\". You can also search inside the 15-chapter Rulebook.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { onOpenRulebookWithQuery(searchQuery) },
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Search \"$searchQuery\" in Rulebook")
                    }
                }
            }
        } else {
            items(filtered, key = { it.section.name }) { entry ->
                SettingsCategoryCard(
                    entry = entry,
                    onClick = { onOpenSection(entry.section) }
                )
            }
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    entry: SettingsCategoryEntry,
    onClick: () -> Unit
) {
    LumaCard(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        modifier = Modifier.testTag("settings_cat_${entry.section.name.lowercase(Locale.US)}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = entry.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(21.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open ${entry.title}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CategoryColorsDialog(
    customColors: Map<String, String>,
    onSetColor: (EventCategory, String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalLumaColors.current
    val palette = listOf(
        "#6FB1EC", "#4B86E8", "#7FB78A", "#9B8AF2", "#EE9B54",
        "#DF6B76", "#D97B93", "#4DA6A9", "#E5B45B", "#78909C"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text("Category Colours", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EventCategory.entries.forEach { cat ->
                    val current = categoryColor(cat.name, customColors)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(current))
                            Text(cat.label, style = MaterialTheme.typography.labelLarge)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(palette) { hex ->
                                val c = parseHexColor(hex)
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(c)
                                        .border(
                                            width = if (c == current) 2.5.dp else 0.dp,
                                            color = if (c == current) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { onSetColor(cat, hex) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = RoundedCornerShape(14.dp)) { Text("Done") }
        },
        dismissButton = {
            TextButton(onClick = onReset) { Text("Reset Defaults") }
        }
    )
}

@Composable
private fun CategoryReminderDefaultsDialog(
    allRules: List<ReminderRuleEntity>,
    onAddRule: (ReminderRuleEntity) -> Unit,
    onDeleteRule: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val tones = remember { AlarmPlayer.listTones(context) }

    var selectedCategory by remember { mutableStateOf(EventCategory.COLLEGE_EXAM) }
    var valueText by remember { mutableStateOf("2") }
    var unit by remember { mutableStateOf(ReminderUnit.DAYS) }
    var before by remember { mutableStateOf(true) }
    var useFlash by remember { mutableStateOf(false) }
    var alarmMode by remember { mutableStateOf(AlarmPlayer.MODE_NONE) }
    var toneUri by remember { mutableStateOf("") }
    var toneTitle by remember { mutableStateOf("") }
    var showAlarmPicker by remember { mutableStateOf(false) }

    val groupRules = allRules
        .filter { it.categoryGroup == categoryDefaultKey(selectedCategory) }
        .sortedByDescending { it.offsetMinutes }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text("Category Default Reminders", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "These are added automatically to every new event in that category, including its alarm sound. Existing events are not changed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                MainCategory.entries.forEach { main ->
                    Text(main.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(EventCategory.inMain(main)) { cat ->
                            LumaFilterPill(
                                label = cat.label,
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat }
                            )
                        }
                    }
                }

                Text(
                    "Defaults for ${selectedCategory.main.label}: ${selectedCategory.label}",
                    style = MaterialTheme.typography.labelLarge
                )
                if (groupRules.isEmpty()) {
                    Text(
                        "No default reminders yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    groupRules.forEach { r ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.cardSoftBg,
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ruleSummary(r),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { onDeleteRule(r.id) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove default", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                LumaDivider()
                Text("Add a default reminder", style = MaterialTheme.typography.labelLarge)

                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text("Amount") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    ReminderUnit.entries.forEach { u ->
                        LumaFilterPill(
                            label = u.label,
                            selected = unit == u,
                            onClick = { unit = u },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaFilterPill(
                        label = "Before start",
                        selected = before,
                        onClick = { before = true },
                        modifier = Modifier.weight(1f)
                    )
                    LumaFilterPill(
                        label = "After start",
                        selected = !before,
                        onClick = { before = false },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaFilterPill(
                        label = "At start time",
                        selected = valueText == "0",
                        onClick = { valueText = "0"; unit = ReminderUnit.MINUTES },
                        modifier = Modifier.weight(1f)
                    )
                    LumaFilterPill(
                        label = "Flash",
                        selected = useFlash,
                        onClick = { useFlash = !useFlash },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedButton(
                    onClick = { showAlarmPicker = true },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Alarm: " + alarmChoiceLabel(alarmMode, toneTitle), maxLines = 1)
                }

                if (showAlarmPicker) {
                    AlarmSoundPickerDialog(
                        tones = tones,
                        selectedMode = alarmMode,
                        selectedToneUri = toneUri,
                        onPick = { mode, uri, title ->
                            alarmMode = mode
                            toneUri = uri
                            toneTitle = title
                            showAlarmPicker = false
                        },
                        onDismiss = { showAlarmPicker = false }
                    )
                }

                FilledTonalButton(
                    onClick = {
                        val v = valueText.toIntOrNull()?.coerceAtLeast(0) ?: 15
                        onAddRule(
                            ReminderRuleEntity(
                                id = "def_${UUID.randomUUID().toString().take(8)}",
                                eventId = null,
                                categoryGroup = categoryDefaultKey(selectedCategory),
                                offsetValue = v,
                                offsetUnit = unit.name,
                                offsetMinutes = (if (before) v else -v) * unit.minutesMultiplier,
                                useNotification = true,
                                useFlashInterruption = useFlash,
                                alarmMode = alarmMode,
                                alarmSoundUri = if (alarmMode == AlarmPlayer.MODE_TONE) toneUri.ifBlank { null } else null
                            )
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("+ Add default") }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = RoundedCornerShape(14.dp)) { Text("Done") }
        }
    )
}

private fun ruleSummary(r: ReminderRuleEntity): String {
    val timing = reminderTimingText(r.offsetValue, r.offsetUnit, r.offsetMinutes)
    val flash = if (r.useFlashInterruption) " • Flash" else ""
    val alarm = when (r.alarmMode) {
        AlarmPlayer.MODE_READ_ALOUD -> " • Read aloud"
        AlarmPlayer.MODE_VIBRATE_ONLY -> " • Vibrate only"
        AlarmPlayer.MODE_TONE -> " • Alarm tone"
        else -> ""
    }
    return timing + flash + alarm
}

/** Defaults set for one sub-category are stored under this key, separate from the old group-level defaults. */
fun categoryDefaultKey(category: EventCategory): String = "CAT_${category.name}"
