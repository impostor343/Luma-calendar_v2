package io.github.impostor343.luma.ui.screens.calendar

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.DiaryEntryEntity
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.categoryColor
import io.github.impostor343.luma.ui.theme.parseHexColor
import io.github.impostor343.luma.ui.theme.readableOnColor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private val HOUR_HEIGHT = 64.dp
private val LABEL_WIDTH = 56.dp
private val VIEWPORT_HEIGHT = 480.dp
private const val SLOT_MIN = 30

private data class TimeBlock(
    val key: String,
    val title: String,
    val startMin: Int,
    val endMin: Int,
    val color: Color,
    val struck: Boolean,
    val onClick: (() -> Unit)?
)

private data class AnytimeLine(
    val key: String,
    val title: String,
    val struck: Boolean,
    val onClick: (() -> Unit)?
)

/**
 * Day view: scrollable hour grid. Tap a half-hour to set the start,
 * tap a later one to set the end, then Add. Diary entries show only "Diary entry".
 */
@Composable
fun DayHourlyPanel(
    state: LumaUiState,
    date: LocalDate,
    onOpenEvent: (CalendarEventEntity) -> Unit,
    onOpenDiaryEntry: (DiaryEntryEntity) -> Unit,
    onAddRange: (Int, Int) -> Unit,
    onOpenPlannedLecture: (BytewisePlannedLectureEntity) -> Unit = {}
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val prefs = remember { context.getSharedPreferences("day_view", Context.MODE_PRIVATE) }
    var startHour by remember { mutableStateOf(prefs.getInt("start_hour", 0)) }
    var endHour by remember { mutableStateOf(prefs.getInt("end_hour", 24)) }
    var showHours by remember { mutableStateOf(false) }
    var selStart by remember(date) { mutableStateOf<Int?>(null) }
    var selEnd by remember(date) { mutableStateOf<Int?>(null) }

    val iso = date.toString()
    val zone = ZoneId.systemDefault()
    val customColors = state.settings.customCategoryColors
    val freestyleColor = ext.dustyBlue
    val diaryColor = ext.subtleLavender

    val (anytime, blocks) = remember(
        iso,
        state.events,
        state.bytewise.plannedLectures,
        state.bytewise.activeCompletedDays,
        state.bytewise.activeCompletedSessionIds,
        state.freestyleLogs,
        state.diaryEntries,
        state.reviews,
        customColors,
        freestyleColor,
        diaryColor
    ) {
        val anyList = mutableListOf<AnytimeLine>()
        val blockList = mutableListOf<TimeBlock>()
        state.events.filter { it.dateIso == iso }.forEach { e ->
            val s = e.startTimeMinutes
            if (s == null) {
                anyList.add(AnytimeLine("e_${e.id}", e.title, e.isCompleted) { onOpenEvent(e) })
            } else {
                val end = e.endTimeMinutes ?: (s + SLOT_MIN)
                blockList.add(
                    TimeBlock(
                        key = "e_${e.id}",
                        title = "${e.title} • ${formatMin(s)}",
                        startMin = s,
                        endMin = max(end, s + SLOT_MIN),
                        color = colorOf(e, customColors),
                        struck = e.isCompleted,
                        onClick = { onOpenEvent(e) }
                    )
                )
            }
        }
        state.bytewise.plannedForDate(iso).forEach { plan ->
            val done = state.bytewise.isPlanCompleted(plan)
            val label = buildString {
                append(if (plan.day > 0) "Study • Bytewise Day ${plan.day}: ${plan.title}" else "Study • Bytewise: ${plan.title}")
                if (plan.estimatedTime.isNotBlank()) append(" (${plan.estimatedTime})")
            }
            anyList.add(AnytimeLine("bw_${plan.planItemId}", label, done) { onOpenPlannedLecture(plan) })
        }
        state.freestyleLogs.filter { it.dateIso == iso }.forEach { f ->
            val lt = Instant.ofEpochMilli(f.startedAt).atZone(zone).toLocalTime()
            val s = lt.hour * 60 + lt.minute
            blockList.add(
                TimeBlock(
                    key = "f_${f.id}",
                    title = "Freestyle: ${f.title}",
                    startMin = s,
                    endMin = s + max(f.durationMinutes, SLOT_MIN),
                    color = freestyleColor,
                    struck = false,
                    onClick = null
                )
            )
        }
        state.diaryEntries.filter { it.dateIso == iso }.forEach { d ->
            blockList.add(
                TimeBlock(
                    key = "d_${d.id}",
                    title = "Diary entry",
                    startMin = d.timeMinutes,
                    endMin = d.timeMinutes + SLOT_MIN,
                    color = diaryColor,
                    struck = false,
                    onClick = { onOpenDiaryEntry(d) }
                )
            )
        }
        state.reviews.filter { it.dateIso == iso }.forEach { r ->
            anyList.add(AnytimeLine("r_${r.id}", "Review: ${r.title}", false, null))
        }
        Pair(anyList.toList(), blockList.toList())
    }

    val rangeStart = startHour * 60
    val rangeEnd = endHour * 60
    val totalHours = (endHour - startHour).coerceAtLeast(1)
    val gridHeight = HOUR_HEIGHT * totalHours.toFloat()
    fun yOf(min: Int): Dp = HOUR_HEIGHT * ((min - rangeStart) / 60f)

    fun tapSlot(m: Int) {
        val s = selStart
        if (s == null || selEnd != null || m < s) {
            selStart = m
            selEnd = null
        } else {
            selEnd = m + SLOT_MIN
        }
    }

    val scroll = rememberScrollState()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val endLabel = if (endHour == 24) "midnight" else fmtHour(endHour)
            Text(
                text = "${fmtHour(startHour)} – $endLabel",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showHours = true },
                shape = RoundedCornerShape(10.dp),
                color = ext.stoneButtonBg,
                border = BorderStroke(1.dp, ext.cardBorder)
            ) {
                Text(
                    "Hours",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        if (anytime.isNotEmpty()) {
            LumaCard(contentPadding = PaddingValues(12.dp)) {
                Text(
                    "Anytime",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                anytime.forEach { a ->
                    val click = a.onClick
                    Text(
                        text = a.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = if (a.struck) TextDecoration.LineThrough else TextDecoration.None,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (click != null) Modifier.clickable { click() } else Modifier)
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }

        val s0 = selStart
        if (s0 != null) {
            val e0 = selEnd
            LumaCard(
                containerColor = ext.heroSageBg,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (e0 == null) "Tap another time to set the end" else "${formatMin(s0)} – ${formatMin(e0)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { selStart = null; selEnd = null }) { Text("Cancel") }
                    if (e0 != null) {
                        Button(
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                onAddRange(s0, e0)
                                selStart = null
                                selEnd = null
                            }
                        ) { Text("Add") }
                    }
                }
            }
        }

        LumaCard(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(VIEWPORT_HEIGHT)
                    .verticalScroll(scroll)
            ) {
                Row(modifier = Modifier.fillMaxWidth().height(gridHeight)) {
                    Box(modifier = Modifier.width(LABEL_WIDTH).height(gridHeight)) {
                        (0 until totalHours).forEach { i ->
                            Text(
                                text = fmtHour(startHour + i),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .offset(y = (HOUR_HEIGHT * i.toFloat() - 7.dp).coerceAtLeast(0.dp))
                                    .padding(end = 6.dp)
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f).height(gridHeight)) {
                        (0..totalHours).forEach { i ->
                            Box(
                                modifier = Modifier
                                    .offset(y = HOUR_HEIGHT * i.toFloat())
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(ext.divider)
                            )
                        }
                        (0 until totalHours * 2).forEach { k ->
                            val m = rangeStart + k * SLOT_MIN
                            Box(
                                modifier = Modifier
                                    .offset(y = HOUR_HEIGHT * (k * 0.5f))
                                    .fillMaxWidth()
                                    .height(HOUR_HEIGHT / 2f)
                                    .clickable { tapSlot(m) }
                            )
                        }
                        val sStart = selStart
                        if (sStart != null) {
                            val sEnd = selEnd ?: (sStart + SLOT_MIN)
                            Box(
                                modifier = Modifier
                                    .offset(y = yOf(sStart))
                                    .fillMaxWidth()
                                    .height(HOUR_HEIGHT * ((sEnd - sStart) / 60f))
                                    .padding(horizontal = 4.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                            )
                        }
                        blocks.forEach { b ->
                            val bs = max(b.startMin, rangeStart)
                            val be = min(b.endMin, rangeEnd)
                            if (be > bs) {
                                val click = b.onClick
                                val textColor = readableOnColor(b.color)
                                Box(
                                    modifier = Modifier
                                        .offset(y = yOf(bs))
                                        .fillMaxWidth()
                                        .height(HOUR_HEIGHT * ((be - bs) / 60f))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(b.color)
                                        .then(if (click != null) Modifier.clickable { click() } else Modifier)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = b.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = textColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textDecoration = if (b.struck) TextDecoration.LineThrough else TextDecoration.None
                                    )
                                }
                            }
                        }
                        if (iso == state.todayIso) {
                            val now = LocalTime.now()
                            val nm = now.hour * 60 + now.minute
                            if (nm in rangeStart..rangeEnd) {
                                Box(
                                    modifier = Modifier
                                        .offset(y = yOf(nm) - 1.dp)
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(ext.danger)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHours) {
        HourRangeDialog(
            startHour = startHour,
            endHour = endHour,
            onDismiss = { showHours = false },
            onSave = { s, e ->
                prefs.edit().putInt("start_hour", s).putInt("end_hour", e).apply()
                startHour = s
                endHour = e
                selStart = null
                selEnd = null
                showHours = false
            }
        )
    }
}

@Composable
private fun HourRangeDialog(
    startHour: Int,
    endHour: Int,
    onDismiss: () -> Unit,
    onSave: (Int, Int) -> Unit
) {
    var s by remember { mutableStateOf(startHour.toFloat()) }
    var e by remember { mutableStateOf(endHour.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Visible hours", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Start: ${fmtHour(s.toInt())}", style = MaterialTheme.typography.labelLarge)
                Slider(value = s, onValueChange = { s = it }, valueRange = 0f..23f, steps = 22)
                Text(
                    "End: ${if (e.toInt() == 24) "midnight" else fmtHour(e.toInt())}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(value = e, onValueChange = { e = it }, valueRange = 1f..24f, steps = 22)
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    val sh = s.toInt()
                    val eh = max(e.toInt(), sh + 1)
                    onSave(sh, eh)
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun colorOf(e: CalendarEventEntity, customColors: Map<String, String>): Color {
    return e.colorHexOverride?.ifBlank { null }?.let { parseHexColor(it) }
        ?: categoryColor(e.category, customColors)
}

private fun fmtHour(h: Int): String =
    LocalTime.of(h % 24, 0).format(DateTimeFormatter.ofPattern("h a", Locale.getDefault()))

private fun formatMin(m: Int): String =
    LocalTime.of((m / 60) % 24, m % 60).format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
