package io.github.impostor343.luma.ui.screens.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.model.MascotExpression
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.LumaMascotImage
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.components.LumaPrimaryButton
import io.github.impostor343.luma.ui.components.LumaSecondaryButton
import io.github.impostor343.luma.ui.components.LumaSegmentedControl
import io.github.impostor343.luma.ui.components.LumaTonalButton
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.widgets.AgendaWidgetProvider
import io.github.impostor343.luma.widgets.MascotWidgetProvider
import io.github.impostor343.luma.widgets.MonthlyCalendarWidgetProvider

@Composable
fun SettingsWidgetsScreen(
    state: LumaUiState,
    onBack: () -> Unit,
    onUpdateMascot: (Boolean?, Boolean?, Boolean?, MascotExpression?) -> Unit,
    onUpdateCalendarTime: (Boolean?, Boolean?, Int?, Int?) -> Unit,
    onUpdateWidgetSettings: (
        mascotDeadlineDays: Int?,
        mascotIncludeExams: Boolean?,
        mascotTapAction: String?,
        calendarShowEvents: Boolean?,
        calendarHideCompleted: Boolean?,
        calendarMaxChips: Int?,
        agendaDefaultSection: String?,
        agendaShowAttendanceBanner: Boolean?,
        agendaShowLectures: Boolean?,
        agendaShowCollegeEvents: Boolean?,
        agendaShowPersonalEvents: Boolean?,
        agendaShowCompleted: Boolean?,
        agendaHorizonDays: Int?,
        agendaMaxItems: Int?
    ) -> Unit,
    onRefreshWidgets: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val settings = state.settings
    val appWidgetMgr = remember { AppWidgetManager.getInstance(context) }

    val mascotCount = remember(state.settings) {
        runCatching {
            appWidgetMgr.getAppWidgetIds(ComponentName(context, MascotWidgetProvider::class.java)).size
        }.getOrDefault(0)
    }
    val calCount = remember(state.settings) {
        runCatching {
            appWidgetMgr.getAppWidgetIds(ComponentName(context, MonthlyCalendarWidgetProvider::class.java)).size
        }.getOrDefault(0)
    }
    val agendaCount = remember(state.settings) {
        runCatching {
            appWidgetMgr.getAppWidgetIds(ComponentName(context, AgendaWidgetProvider::class.java)).size
        }.getOrDefault(0)
    }
    val totalPinned = mascotCount + calCount + agendaCount

    fun pinWidget(providerClass: Class<*>, label: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appWidgetMgr.isRequestPinAppWidgetSupported) {
            val ok = runCatching {
                appWidgetMgr.requestPinAppWidget(ComponentName(context, providerClass), null, null)
            }.getOrDefault(false)
            if (ok) {
                onShowMessage("Follow the launcher prompt to place the $label widget.")
            } else {
                onShowMessage("Long-press your home screen → Widgets → Luma to add $label.")
            }
        } else {
            onShowMessage("Long-press your home screen → Widgets → Luma to add $label.")
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSubHeader(
                eyebrow = "HOME SCREEN",
                title = "Widgets",
                onBack = onBack,
                badge = "$totalPinned PINNED"
            )
        }

        // Overview & Force Refresh Card
        item {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Live Widget Sync",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Every toggle below writes directly to Luma's widget store and redraws all home-screen widgets immediately.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WidgetCountTile("Companion", mascotCount, Modifier.weight(1f))
                    WidgetCountTile("Calendar", calCount, Modifier.weight(1f))
                    WidgetCountTile("Agenda", agendaCount, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                LumaPrimaryButton(
                    text = "Refresh All Widgets Now",
                    onClick = onRefreshWidgets,
                    icon = Icons.Rounded.Refresh,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 1. Companion / Mascot Widget
        item {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box {
                        LumaMascotImage(
                            expression = state.mascotExpression,
                            size = 56.dp,
                            interactive = true
                        )
                        if (settings.mascotShowDeadlineNumber && state.upcomingDeadlinesCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = state.upcomingDeadlinesCount.coerceAtMost(99).toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onError
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Companion Mascot Widget", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Transparent face widget with live mood & optional deadline counter.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                LumaDivider()
                Spacer(Modifier.height(4.dp))

                SettingsSwitchRow(
                    title = "Enable Mascot Widget Updates",
                    subtitle = "Sync mascot mood changes from Home & Sleep mode",
                    checked = settings.mascotWidgetEnabled,
                    onCheckedChange = { onUpdateMascot(it, null, null, null) }
                )
                SettingsSwitchRow(
                    title = "Show Deadline Badge",
                    subtitle = "Displays upcoming due count in top-right corner",
                    checked = settings.mascotShowDeadlineNumber,
                    onCheckedChange = { onUpdateMascot(null, it, null, null) }
                )
                if (settings.mascotShowDeadlineNumber) {
                    Spacer(Modifier.height(6.dp))
                    Text("Deadline Badge Window", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 3, 7, 14).forEach { days ->
                            LumaFilterPill(
                                label = "${days}d",
                                selected = settings.widgetMascotDeadlineDays == days,
                                onClick = {
                                    onUpdateWidgetSettings(days, null, null, null, null, null, null, null, null, null, null, null, null, null)
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    SettingsSwitchRow(
                        title = "Include College Exams in Badge",
                        subtitle = "Count upcoming exams alongside assignments & deadlines",
                        checked = settings.widgetMascotIncludeExams,
                        onCheckedChange = {
                            onUpdateWidgetSettings(null, it, null, null, null, null, null, null, null, null, null, null, null, null)
                        }
                    )
                }

                SettingsSwitchRow(
                    title = "Automatic Mood Expression",
                    subtitle = "Reflects daily + monthly score, sleep & exams",
                    checked = settings.mascotAutoExpression,
                    onCheckedChange = { onUpdateMascot(null, null, it, null) }
                )

                if (!settings.mascotAutoExpression) {
                    Spacer(Modifier.height(6.dp))
                    Text("Manual Widget Expression", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MascotExpression.entries) { expr ->
                            LumaFilterPill(
                                label = expr.label,
                                selected = settings.mascotManualExpression == expr,
                                onClick = { onUpdateMascot(null, null, null, expr) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Widget Tap Action", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                val tapOptions = listOf(
                    "home" to "Home",
                    "calendar" to "Calendar",
                    "add_event" to "Quick Add",
                    "freestyle" to "Freestyle"
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tapOptions) { (key, label) ->
                        LumaFilterPill(
                            label = label,
                            selected = settings.widgetMascotTapAction == key,
                            onClick = {
                                onUpdateWidgetSettings(null, null, key, null, null, null, null, null, null, null, null, null, null, null)
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                LumaTonalButton(
                    text = "Pin Companion Widget to Home",
                    onClick = { pinWidget(MascotWidgetProvider::class.java, "Companion Mascot") },
                    icon = Icons.Rounded.AddToHomeScreen,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 2. Monthly Calendar Widget
        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.CalendarMonth, title = "Monthly Calendar Widget")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Full-month grid with category-coloured event chips, quick + add button, and month navigation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LumaDivider()
                Spacer(Modifier.height(4.dp))

                SettingsSwitchRow(
                    title = "Show Event Title Chips",
                    subtitle = "Display coloured task & lecture titles inside date cells",
                    checked = settings.widgetCalendarShowEvents,
                    onCheckedChange = {
                        onUpdateWidgetSettings(null, null, null, it, null, null, null, null, null, null, null, null, null, null)
                    }
                )
                if (settings.widgetCalendarShowEvents) {
                    SettingsSwitchRow(
                        title = "Hide Completed Events",
                        subtitle = "Keep calendar cells focused only on open items",
                        checked = settings.widgetCalendarHideCompleted,
                        onCheckedChange = {
                            onUpdateWidgetSettings(null, null, null, null, it, null, null, null, null, null, null, null, null, null)
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Max Event Chips per Day Cell", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    LumaSegmentedControl(
                        items = listOf(1, 2),
                        selected = settings.widgetCalendarMaxChips,
                        labelFor = { if (it == 1) "1 Chip (Clean)" else "2 Chips (Detailed)" },
                        onSelect = { max ->
                            onUpdateWidgetSettings(null, null, null, null, null, max, null, null, null, null, null, null, null, null)
                        }
                    )
                }

                Spacer(Modifier.height(12.dp))
                Text("Week Starts On (Synced with Calendar)", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LumaSegmentedControl(
                    items = listOf(false, true),
                    selected = settings.weekStartsMonday,
                    labelFor = { if (it) "Monday (M–S)" else "Sunday (S–S)" },
                    onSelect = { mon -> onUpdateCalendarTime(null, mon, null, null) }
                )

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaSecondaryButton(
                        text = "Jump to Today",
                        onClick = {
                            LumaPreferences(context).setWidgetPrefInt("calendar_widget_month_offset", 0)
                            onRefreshWidgets()
                        },
                        icon = Icons.Rounded.Today,
                        modifier = Modifier.weight(1f)
                    )
                    LumaTonalButton(
                        text = "Pin Widget",
                        onClick = { pinWidget(MonthlyCalendarWidgetProvider::class.java, "Monthly Calendar") },
                        icon = Icons.Rounded.AddToHomeScreen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Configurable Agenda Widget
        item {
            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.ViewAgenda, title = "Configurable Agenda Widget")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Dual-tab College & Personal agenda widget. Toggle individual sections, upcoming horizon, and item density.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LumaDivider()
                Spacer(Modifier.height(10.dp))

                Text("Active / Default Tab", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LumaSegmentedControl(
                    items = listOf(AgendaWidgetProvider.SECTION_COLLEGE, AgendaWidgetProvider.SECTION_PERSONAL),
                    selected = settings.widgetAgendaDefaultSection,
                    labelFor = { if (it == AgendaWidgetProvider.SECTION_COLLEGE) "College Tab" else "Personal Tab" },
                    onSelect = { sec ->
                        onUpdateWidgetSettings(null, null, null, null, null, null, sec, null, null, null, null, null, null, null)
                    }
                )

                Spacer(Modifier.height(10.dp))
                Text("Visible Agenda Sections", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))

                SettingsSwitchRow(
                    title = "Attendance Summary Banner",
                    subtitle = "Show semester attendance %, safe skips & recovery alert",
                    checked = settings.widgetAgendaShowAttendanceBanner,
                    onCheckedChange = {
                        onUpdateWidgetSettings(null, null, null, null, null, null, null, it, null, null, null, null, null, null)
                    }
                )
                SettingsSwitchRow(
                    title = "Today's Timetable Lectures",
                    subtitle = "List today's scheduled classes with live attendance status",
                    checked = settings.widgetAgendaShowLectures,
                    onCheckedChange = {
                        onUpdateWidgetSettings(null, null, null, null, null, null, null, null, it, null, null, null, null, null)
                    }
                )
                SettingsSwitchRow(
                    title = "Upcoming College Events & Exams",
                    subtitle = "Show exams, assignments & academic deadlines in College tab",
                    checked = settings.widgetAgendaShowCollegeEvents,
                    onCheckedChange = {
                        onUpdateWidgetSettings(null, null, null, null, null, null, null, null, null, it, null, null, null, null)
                    }
                )
                SettingsSwitchRow(
                    title = "Personal Tasks & Events",
                    subtitle = "Show tasks, projects, reading & custom items in Personal tab",
                    checked = settings.widgetAgendaShowPersonalEvents,
                    onCheckedChange = {
                        onUpdateWidgetSettings(null, null, null, null, null, null, null, null, null, null, it, null, null, null)
                    }
                )
                SettingsSwitchRow(
                    title = "Include Completed Items",
                    subtitle = "Display finished tasks with strikethrough instead of hiding",
                    checked = settings.widgetAgendaShowCompleted,
                    onCheckedChange = {
                        onUpdateWidgetSettings(null, null, null, null, null, null, null, null, null, null, null, it, null, null)
                    }
                )

                Spacer(Modifier.height(10.dp))
                Text("Upcoming Horizon", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 3, 7, 14).forEach { days ->
                        LumaFilterPill(
                            label = if (days == 1) "Today" else "${days} Days",
                            selected = settings.widgetAgendaHorizonDays == days,
                            onClick = {
                                onUpdateWidgetSettings(null, null, null, null, null, null, null, null, null, null, null, null, days, null)
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Maximum Items Listed", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 25).forEach { cap ->
                        LumaFilterPill(
                            label = "$cap",
                            selected = settings.widgetAgendaMaxItems == cap,
                            onClick = {
                                onUpdateWidgetSettings(null, null, null, null, null, null, null, null, null, null, null, null, null, cap)
                            }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                LumaTonalButton(
                    text = "Pin Agenda Widget to Home",
                    onClick = { pinWidget(AgendaWidgetProvider::class.java, "College & Personal Agenda") },
                    icon = Icons.Rounded.AddToHomeScreen,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun WidgetCountTile(label: String, count: Int, modifier: Modifier = Modifier) {
    val ext = LocalLumaColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ext.cardSoftBg,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                fontWeight = FontWeight.Bold,
                color = if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
