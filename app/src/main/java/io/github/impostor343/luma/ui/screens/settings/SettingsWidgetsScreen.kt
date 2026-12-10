package io.github.impostor343.luma.ui.screens.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.model.MascotExpression
import io.github.impostor343.luma.data.prefs.CustomStore
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.data.prefs.QuoteMode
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
import io.github.impostor343.luma.widgets.NextClassExamWidgetProvider
import io.github.impostor343.luma.widgets.SubjectsGridWidgetProvider
import io.github.impostor343.luma.widgets.QuoteBlendPalette
import io.github.impostor343.luma.widgets.QuoteFontStyle
import io.github.impostor343.luma.widgets.QuoteLayoutStyle
import io.github.impostor343.luma.widgets.QuoteOutlineStyle
import io.github.impostor343.luma.widgets.QuoteTextSize
import io.github.impostor343.luma.widgets.QuoteWidgetProvider
import io.github.impostor343.luma.widgets.QuoteWidgetRenderer
import io.github.impostor343.luma.widgets.QuoteWidgetStyle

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
    val quoteCount = remember(state.settings) {
        runCatching {
            appWidgetMgr.getAppWidgetIds(ComponentName(context, QuoteWidgetProvider::class.java)).size
        }.getOrDefault(0)
    }
    val nextClassCount = remember(state.settings) {
        runCatching {
            appWidgetMgr.getAppWidgetIds(ComponentName(context, NextClassExamWidgetProvider::class.java)).size
        }.getOrDefault(0)
    }
    val subjectsGridCount = remember(state.settings) {
        runCatching {
            appWidgetMgr.getAppWidgetIds(ComponentName(context, SubjectsGridWidgetProvider::class.java)).size
        }.getOrDefault(0)
    }
    val totalPinned = mascotCount + calCount + agendaCount + quoteCount + nextClassCount + subjectsGridCount

    var quoteStyle by remember { mutableStateOf(QuoteWidgetRenderer.loadStyle(context)) }
    var previewQuote by remember { mutableStateOf(QuoteWidgetProvider.resolveCurrentQuote(context)) }
    var previewBackdrop by remember { mutableStateOf("sunset") }

    fun updateQuoteStyle(next: QuoteWidgetStyle) {
        quoteStyle = next
        QuoteWidgetRenderer.saveStyle(context, next)
        onRefreshWidgets()
    }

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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WidgetCountTile("Mascot", mascotCount, Modifier.weight(1f))
                    WidgetCountTile("Cal", calCount, Modifier.weight(1f))
                    WidgetCountTile("Agenda", agendaCount, Modifier.weight(1f))
                    WidgetCountTile("Quotes", quoteCount, Modifier.weight(1f))
                    WidgetCountTile("Next", nextClassCount, Modifier.weight(1f))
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

        // 4. Transparent Wallpaper Quotes Widget
        item {
            val density = LocalDensity.current.density
            val quoteMode = CustomStore.quoteMode.value
            val customLineCount = CustomStore.customLines.value.size
            val sourceSummary = when (quoteMode) {
                QuoteMode.BUILT_IN -> "Source: Built-in quotes (from Customize)"
                QuoteMode.BOTH -> "Source: Built-in + $customLineCount of your lines"
                QuoteMode.MINE -> if (customLineCount > 0) "Source: Your $customLineCount custom lines" else "Source: My lines (add lines in Customize)"
                QuoteMode.OFF -> if (customLineCount > 0) "Home card hidden · widget uses your $customLineCount lines" else "Home card hidden · widget uses built-in lines"
            }

            val previewBitmap = remember(previewQuote.text, quoteStyle, density) {
                QuoteWidgetRenderer.renderQuoteBitmap(
                    quoteText = previewQuote.text,
                    style = quoteStyle,
                    widthPx = (320 * density).toInt().coerceIn(480, 960),
                    heightPx = (180 * density).toInt().coerceIn(270, 540),
                    density = density
                )
            }

            val backdropBrush = remember(previewBackdrop) {
                when (previewBackdrop) {
                    "bright" -> Brush.linearGradient(
                        listOf(Color(0xFFE0F2FE), Color(0xFFFEF3C7), Color(0xFFFCE7F3))
                    )
                    "night" -> Brush.linearGradient(
                        listOf(Color(0xFF0F172A), Color(0xFF1E1B4B), Color(0xFF312E81))
                    )
                    else -> Brush.linearGradient(
                        listOf(Color(0xFF3B1D5E), Color(0xFF9D3C72), Color(0xFFE88D67))
                    )
                }
            }

            LumaCard {
                SettingsSectionHeading(icon = Icons.Rounded.FormatQuote, title = "Wallpaper Quotes Widget")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Transparent home-screen quotes with crisp text outlines, spacious poetic rhythm, and multi-color blends. Follows your quote source in Settings → Customize.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                LumaPillBadge(
                    label = sourceSummary,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(Modifier.height(12.dp))

                // Live transparent widget preview over switchable wallpaper backdrops
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(188.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(backdropBrush)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Quotes widget preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Test wallpaper:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    listOf("bright" to "Bright", "sunset" to "Colorful", "night" to "Dark").forEach { (key, label) ->
                        LumaFilterPill(
                            label = label,
                            selected = previewBackdrop == key,
                            onClick = { previewBackdrop = key }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                LumaDivider()
                Spacer(Modifier.height(10.dp))

                Text("Color Blend Palettes (${QuoteBlendPalette.entries.size})", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(QuoteBlendPalette.entries) { palette ->
                        val selected = !quoteStyle.useCustomBlend && quoteStyle.palette == palette
                        val swatchColors = palette.colors.map { Color(it) }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else ext.cardSoftBg,
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    updateQuoteStyle(quoteStyle.copy(palette = palette, useCustomBlend = false))
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(96.dp)
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Brush.horizontalGradient(swatchColors))
                                        .border(1.dp, Color(palette.darkOutline).copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                )
                                Text(
                                    text = palette.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                SettingsSwitchRow(
                    title = "Custom 2-Color Blend",
                    subtitle = "Mix your own top-to-bottom color gradient",
                    checked = quoteStyle.useCustomBlend,
                    onCheckedChange = { updateQuoteStyle(quoteStyle.copy(useCustomBlend = it)) }
                )
                if (quoteStyle.useCustomBlend) {
                    Spacer(Modifier.height(4.dp))
                    Text("Top Blend Color", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(QuoteWidgetRenderer.CUSTOM_COLOR_SWATCHES) { (_, argb) ->
                            val selected = quoteStyle.customStartColor == argb
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        updateQuoteStyle(quoteStyle.copy(customStartColor = argb, useCustomBlend = true))
                                    }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Bottom Blend Color", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(QuoteWidgetRenderer.CUSTOM_COLOR_SWATCHES) { (_, argb) ->
                            val selected = quoteStyle.customEndColor == argb
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        updateQuoteStyle(quoteStyle.copy(customEndColor = argb, useCustomBlend = true))
                                    }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Text Outline", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(QuoteOutlineStyle.entries) { outline ->
                        LumaFilterPill(
                            label = outline.label,
                            selected = quoteStyle.outline == outline,
                            onClick = { updateQuoteStyle(quoteStyle.copy(outline = outline)) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Outline Thickness: ${(quoteStyle.outlineWidthScale * 100f).toInt()}%",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = quoteStyle.outlineWidthScale,
                    onValueChange = { raw ->
                        val snapped = (kotlin.math.round(raw * 20f) / 20f).coerceIn(0.60f, 1.80f)
                        updateQuoteStyle(quoteStyle.copy(outlineWidthScale = snapped))
                    },
                    valueRange = 0.60f..1.80f
                )

                Spacer(Modifier.height(10.dp))
                Text("Spacious Layout", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LumaSegmentedControl(
                    items = QuoteLayoutStyle.entries,
                    selected = quoteStyle.layout,
                    labelFor = {
                        when (it) {
                            QuoteLayoutStyle.STAGGERED -> "Staggered"
                            QuoteLayoutStyle.CENTERED -> "Centered"
                            QuoteLayoutStyle.LEFT_EDITORIAL -> "Editorial"
                        }
                    },
                    onSelect = { updateQuoteStyle(quoteStyle.copy(layout = it)) }
                )

                Spacer(Modifier.height(12.dp))
                Text("Typography", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LumaSegmentedControl(
                    items = QuoteFontStyle.entries,
                    selected = quoteStyle.font,
                    labelFor = { it.label },
                    onSelect = { updateQuoteStyle(quoteStyle.copy(font = it)) }
                )

                Spacer(Modifier.height(12.dp))
                Text("Text Size Preset", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(QuoteTextSize.entries) { sz ->
                        LumaFilterPill(
                            label = sz.label,
                            selected = quoteStyle.textSize == sz,
                            onClick = { updateQuoteStyle(quoteStyle.copy(textSize = sz)) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Quote Scale: ${(quoteStyle.textScale * 100f).toInt()}%",
                        style = MaterialTheme.typography.labelLarge
                    )
                    if ((quoteStyle.textScale * 100f).toInt() != 100) {
                        TextButton(
                            onClick = { updateQuoteStyle(quoteStyle.copy(textScale = 1.0f)) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("Reset", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Slider(
                    value = quoteStyle.textScale,
                    onValueChange = { raw ->
                        val snapped = (kotlin.math.round(raw * 20f) / 20f).coerceIn(0.60f, 1.80f)
                        updateQuoteStyle(quoteStyle.copy(textScale = snapped))
                    },
                    valueRange = 0.60f..1.80f
                )

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Line Spacing: ${(quoteStyle.lineSpacingScale * 100f).toInt()}%",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = quoteStyle.lineSpacingScale,
                    onValueChange = { raw ->
                        val snapped = (kotlin.math.round(raw * 20f) / 20f).coerceIn(0.85f, 1.45f)
                        updateQuoteStyle(quoteStyle.copy(lineSpacingScale = snapped))
                    },
                    valueRange = 0.85f..1.45f
                )

                Spacer(Modifier.height(10.dp))
                Text("Tap Action", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LumaSegmentedControl(
                    items = listOf(QuoteWidgetStyle.TAP_SHUFFLE, QuoteWidgetStyle.TAP_HOME),
                    selected = quoteStyle.tapAction,
                    labelFor = { if (it == QuoteWidgetStyle.TAP_SHUFFLE) "Next Quote" else "Open Luma" },
                    onSelect = { updateQuoteStyle(quoteStyle.copy(tapAction = it)) }
                )

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LumaSecondaryButton(
                        text = "Next Quote",
                        onClick = {
                            previewQuote = QuoteWidgetProvider.shuffleAndRefresh(context)
                        },
                        icon = Icons.Rounded.Shuffle,
                        modifier = Modifier.weight(1f)
                    )
                    LumaTonalButton(
                        text = "Pin Widget",
                        onClick = { pinWidget(QuoteWidgetProvider::class.java, "Wallpaper Quotes") },
                        icon = Icons.Rounded.AddToHomeScreen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 5. Next Up Single-Item Widget (4×4)
        item {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SettingsSectionHeading(icon = Icons.Rounded.School, title = "Next Up: Lecture / Exam (4×4)")
                    LumaPillBadge(label = "4×4", color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Shows only the single next lecture, exam, submission, or custom-tagged item with big subject initials, live countdown timer, class & floor, and direct 1-tap Attended / Skipped buttons synced to your attendance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                LumaDivider()
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LumaSecondaryButton(
                        text = "Refresh",
                        onClick = onRefreshWidgets,
                        icon = Icons.Rounded.Refresh,
                        modifier = Modifier.weight(1f)
                    )
                    LumaTonalButton(
                        text = "Pin 4×4 Widget",
                        onClick = { pinWidget(NextClassExamWidgetProvider::class.java, "Next Up (4×4)") },
                        icon = Icons.Rounded.AddToHomeScreen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 6. Subjects Quick-Access Icon Grid Widget (4×4, up to 10 icons)
        item {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SettingsSectionHeading(icon = Icons.Rounded.Apps, title = "Subjects Quick Access (4×4)")
                    LumaPillBadge(label = "4×4 • Up to 10", color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Displays up to 10 rounded subject initial icons with live attendance %. Tap any icon to jump straight to that subject's attendance and uploaded PDFs (chapters, notes, cheatsheets & question bank).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                LumaDivider()
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LumaSecondaryButton(
                        text = "Refresh",
                        onClick = onRefreshWidgets,
                        icon = Icons.Rounded.Refresh,
                        modifier = Modifier.weight(1f)
                    )
                    LumaTonalButton(
                        text = "Pin 4×4 Widget",
                        onClick = { pinWidget(SubjectsGridWidgetProvider::class.java, "Subjects Quick Access (4×4)") },
                        icon = Icons.Rounded.AddToHomeScreen,
                        modifier = Modifier.weight(1f)
                    )
                }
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
