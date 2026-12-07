package io.github.impostor343.luma.ui.screens.customize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.impostor343.luma.data.model.CustomNames
import io.github.impostor343.luma.data.model.DiaryCategory
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.data.model.MainCategory
import io.github.impostor343.luma.data.model.ReminderCategoryGroup
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.data.prefs.CustomLine
import io.github.impostor343.luma.data.prefs.CustomStore
import io.github.impostor343.luma.data.prefs.QuoteMode
import io.github.impostor343.luma.scoring.MascotRules
import io.github.impostor343.luma.scoring.MascotThresholds
import io.github.impostor343.luma.scoring.PointOverrides
import io.github.impostor343.luma.scoring.PointRules
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaSegmentedControl
import io.github.impostor343.luma.ui.security.PinDialog
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.widgets.LumaWidgetUpdater

/**
 * Settings > Customize. Change motivational lines, points, category names and mascot percentages
 * from inside the app. Opening it needs two locks: the Luma PIN first, then the Power PIN.
 */
@Composable
fun CustomizeCard(onChanged: () -> Unit) {
    val ext = LocalLumaColors.current
    var open by remember { mutableStateOf(false) }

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
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Customize",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Your own motivational lines, points for every category, category names and mascot percentages. " +
                    "Protected by your Luma PIN and your Power PIN.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { open = true },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Open Customize") }
        }
    }

    if (open) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                CustomizeGate(onClose = { open = false }, onChanged = onChanged)
            }
        }
    }
}

@Composable
private fun CustomizeGate(onClose: () -> Unit, onChanged: () -> Unit) {
    val startSession = remember { AppLockManager.customizeSession.intValue }
    val currentSession = AppLockManager.customizeSession.intValue
    LaunchedEffect(currentSession) {
        if (currentSession != startSession) onClose()
    }

    var stage by remember { mutableStateOf(0) } // 0 = Luma PIN, 1 = Power PIN, 2 = open

    if (!AppLockManager.hasPin() || !AppLockManager.hasPowerPin()) {
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LumaCard {
                Text("Customize is locked", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Set both locks first in Settings > Privacy Lock: create the lock PIN, then set the Power PIN. " +
                        "Customize needs both.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onClose, shape = RoundedCornerShape(12.dp)) { Text("Close") }
            }
        }
        return
    }

    when (stage) {
        0 -> {
            Box(Modifier.fillMaxSize())
            key("lock1") {
                PinDialog(
                    title = "Lock 1 of 2: Luma PIN",
                    message = "Enter your Luma PIN to open Customize.",
                    confirmText = "Next",
                    onDismiss = onClose,
                    onBiometricSuccess = { stage = 1 },
                    onSubmit = { entered ->
                        if (AppLockManager.verifyPin(entered)) {
                            stage = 1
                            null
                        } else {
                            "Wrong PIN."
                        }
                    }
                )
            }
        }
        1 -> {
            Box(Modifier.fillMaxSize())
            key("lock2") {
                PinDialog(
                    title = "Lock 2 of 2: Power PIN",
                    message = "Enter your Power PIN. This one must be typed.",
                    confirmText = "Unlock",
                    onDismiss = onClose,
                    onSubmit = { entered ->
                        if (AppLockManager.verifyPowerPin(entered)) {
                            stage = 2
                            null
                        } else {
                            "Wrong Power PIN."
                        }
                    }
                )
            }
        }
        else -> CustomizeContent(onClose = onClose, onChanged = onChanged)
    }
}

private enum class CustomizeTab(val label: String) {
    LINES("Lines"), POINTS("Points"), NAMES("Names"), MASCOT("Mascot")
}

@Composable
private fun CustomizeContent(onClose: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(CustomizeTab.LINES) }
    val notify: () -> Unit = {
        runCatching { LumaWidgetUpdater.refreshAll(context) }
        onChanged()
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Customize",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClose) { Text("Done") }
        }
        LumaSegmentedControl(
            items = CustomizeTab.entries,
            selected = tab,
            labelFor = { it.label },
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
        )
        when (tab) {
            CustomizeTab.LINES -> LinesTab(notify)
            CustomizeTab.POINTS -> PointsTab(notify)
            CustomizeTab.NAMES -> NamesTab(notify)
            CustomizeTab.MASCOT -> MascotTab(notify)
        }
    }
}

// ------------------------------------------------------------------ Lines

@Composable
private fun LinesTab(notify: () -> Unit) {
    val ext = LocalLumaColors.current
    val mode = CustomStore.quoteMode.value
    val lines = CustomStore.customLines.value
    var newText by remember { mutableStateOf("") }
    var newSpeaker by remember { mutableStateOf("") }
    var editIndex by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LumaCard {
                Text("Motivational card on Home", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                QuoteMode.entries.forEach { m ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                            CustomStore.setQuoteMode(m)
                            notify()
                        }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = mode == m, onClick = null)
                        Spacer(Modifier.width(10.dp))
                        Text(m.label)
                    }
                }
                if (mode == QuoteMode.MINE && lines.isEmpty()) {
                    Text(
                        "You have no lines yet, so the built-in lines are shown until you add one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            LumaCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add a line", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = newText,
                        onValueChange = { newText = it.take(CustomStore.MAX_LINE_LENGTH) },
                        label = { Text("Your motivational line") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newSpeaker,
                        onValueChange = { newSpeaker = it.take(CustomStore.MAX_NAME_LENGTH) },
                        label = { Text("Who said it (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            if (lines.size >= CustomStore.MAX_LINES) {
                                message = "You can keep up to ${CustomStore.MAX_LINES} lines."
                            } else {
                                CustomStore.setLines(listOf(CustomLine(newText, newSpeaker)) + lines)
                                newText = ""
                                newSpeaker = ""
                                message = "Line added."
                                notify()
                            }
                        },
                        enabled = newText.isNotBlank()
                    ) { Text("Add line") }
                    message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                }
            }
        }
        item {
            Text("My lines (${lines.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        itemsIndexed(lines) { index, line ->
            LumaCard(contentPadding = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("\u201C${line.text}\u201D", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        line.speaker.ifBlank { "Me" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row {
                        TextButton(onClick = { editIndex = index }) { Text("Edit") }
                        TextButton(onClick = {
                            CustomStore.setLines(lines.filterIndexed { i, _ -> i != index })
                            notify()
                        }) { Text("Delete") }
                    }
                }
            }
        }
    }

    editIndex?.let { index ->
        val original = lines.getOrNull(index)
        if (original == null) {
            editIndex = null
        } else {
            var text by remember(index) { mutableStateOf(original.text) }
            var speaker by remember(index) { mutableStateOf(original.speaker) }
            AlertDialog(
                onDismissRequest = { editIndex = null },
                shape = RoundedCornerShape(28.dp),
                containerColor = ext.cardBg,
                title = { Text("Edit line", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it.take(CustomStore.MAX_LINE_LENGTH) },
                            label = { Text("Line") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = speaker,
                            onValueChange = { speaker = it.take(CustomStore.MAX_NAME_LENGTH) },
                            label = { Text("Who said it (optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            CustomStore.setLines(
                                lines.mapIndexed { i, l -> if (i == index) CustomLine(text, speaker) else l }
                            )
                            editIndex = null
                            notify()
                        },
                        enabled = text.isNotBlank()
                    ) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { editIndex = null }) { Text("Cancel") } }
            )
        }
    }
}

// ------------------------------------------------------------------ Points

private class PointRow(val key: String, val title: String, val subtitle: String?, val default: Double)

private fun fmt(d: Double): String = if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()

@Composable
private fun PointsTab(notify: () -> Unit) {
    val ext = LocalLumaColors.current
    val general = listOf(
        PointRow(PointRules.KEY_BLANK, "Blank hour", "Each waking hour with nothing recorded", PointRules.DEFAULT_BLANK),
        PointRow(PointRules.KEY_SKIPPED, "Skipped plan", "Planned item not completed after its end time", PointRules.DEFAULT_SKIPPED),
        PointRow(PointRules.KEY_BYTEWISE, "Bytewise session", "Completed study sessions from Bytewise (per hour)", PointRules.DEFAULT_BYTEWISE),
        PointRow(PointRules.KEY_BYTEWISE_MISSED, "Missed Bytewise session", "Planned Bytewise session not completed (flat penalty)", PointRules.DEFAULT_BYTEWISE_MISSED),
        PointRow(PointRules.KEY_OVERSLEEP, "Oversleep", "Each hour of sleep beyond 8 hours", PointRules.DEFAULT_OVERSLEEP)
    )
    val planned = PointRules.defaultPlanned
        .filterKeys { it != EventCategory.BYTEWISE }
        .map { (c, d) ->
            PointRow(PointRules.plannedKey(c), c.label, c.main.label, d)
        }
    val free = PointRules.freeEditable.map { t ->
        PointRow(PointRules.freeKey(t), t.label, null, PointRules.defaultFree(t))
    }
    val all = general + planned + free

    val edits = remember {
        mutableStateMapOf<String, String>().also { m ->
            all.forEach { m[it.key] = fmt(PointOverrides.get(it.key, it.default)) }
        }
    }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun save() {
        val out = mutableMapOf<String, Double>()
        for (row in all) {
            val v = edits[row.key]?.trim()?.toDoubleOrNull()
            if (v == null || v < -100.0 || v > 100.0) {
                isError = true
                message = "\"${row.title}\" needs a number from -100 to 100."
                return
            }
            if (v != row.default) out[row.key] = v
        }
        CustomStore.setPoints(out)
        isError = false
        message = "Points saved. Scores and the mascot are recalculated."
        notify()
    }

    fun reset() {
        CustomStore.setPoints(emptyMap())
        all.forEach { edits[it.key] = fmt(it.default) }
        isError = false
        message = "Points are back to the defaults."
        notify()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Points per hour", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(
                "Every value is points per hour of the activity. 30 minutes at 30 points per hour earns 15 points. " +
                    "Scores are calculated live, so a change also re-scores past days.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item { Text("General rules", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        items(general) { row -> PointRowView(row, edits) }
        item { Text("Planned items (when completed)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        items(planned) { row -> PointRowView(row, edits) }
        item { Text("Unplanned activities (Freestyle and manual logs)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
        items(free) { row -> PointRowView(row, edits) }
        item {
            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { save() }, shape = RoundedCornerShape(12.dp)) { Text("Save points") }
                OutlinedButton(
                    onClick = { reset() },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ext.cardBorder)
                ) { Text("Reset to defaults") }
            }
        }
    }
}

@Composable
private fun PointRowView(row: PointRow, edits: MutableMap<String, String>) {
    LumaCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(row.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                row.subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "Default ${fmt(row.default)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedTextField(
                value = edits[row.key].orEmpty(),
                onValueChange = { v -> if (v.all { it.isDigit() || it == '.' || it == '-' }) edits[row.key] = v.take(7) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(88.dp)
            )
            TextButton(onClick = {
                val t = edits[row.key].orEmpty()
                edits[row.key] = if (t.startsWith("-")) t.removePrefix("-") else "-$t"
            }) { Text("+/-") }
        }
    }
}

// ------------------------------------------------------------------ Names

private class NameRow(val group: String, val name: String, val default: String, val subtitle: String?) {
    val key: String get() = CustomNames.key(group, name)
}

@Composable
private fun NamesTab(notify: () -> Unit) {
    val ext = LocalLumaColors.current
    val sections: List<Pair<String, List<NameRow>>> = listOf(
        "Main groups" to MainCategory.entries.map { NameRow("MainCategory", it.name, it.defaultLabel, null) },
        "Categories" to EventCategory.entries.filter { it != EventCategory.DIARY }
            .map { NameRow("EventCategory", it.name, it.defaultLabel, it.main.defaultLabel) },
        "Activities (Freestyle and manual logs)" to FreestyleActivityType.entries
            .map { NameRow("FreestyleActivityType", it.name, it.defaultLabel, null) },
        "Review sections" to ReviewCategory.entries.map { NameRow("ReviewCategory", it.name, it.defaultLabel, null) },
        "Diary types" to DiaryCategory.entries.map { NameRow("DiaryCategory", it.name, it.defaultLabel, null) },
        "Reminder groups" to ReminderCategoryGroup.entries
            .map { NameRow("ReminderCategoryGroup", it.name, it.defaultLabel, null) }
    )
    val allRows = sections.flatMap { it.second }

    val edits = remember {
        mutableStateMapOf<String, String>().also { m ->
            allRows.forEach { m[it.key] = CustomNames.custom(it.group, it.name) }
        }
    }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Rename categories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(
                "Type a new name to rename. Leave a box empty to keep the original name. " +
                    "Only the name on screen changes; your events, reviews and scores stay exactly as they are.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        sections.forEach { (title, rows) ->
            item { Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
            items(rows) { row ->
                OutlinedTextField(
                    value = edits[row.key].orEmpty(),
                    onValueChange = { edits[row.key] = it.take(CustomStore.MAX_NAME_LENGTH) },
                    label = { Text(if (row.subtitle != null) "${row.default} (${row.subtitle})" else row.default) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        val out = mutableMapOf<String, String>()
                        allRows.forEach { row ->
                            val v = edits[row.key].orEmpty().trim()
                            if (v.isNotEmpty() && v != row.default) out[row.key] = v
                        }
                        CustomStore.setNames(out)
                        message = "Names saved."
                        notify()
                    }
                ) { Text("Save names") }
                OutlinedButton(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    onClick = {
                        CustomStore.setNames(emptyMap())
                        allRows.forEach { edits[it.key] = "" }
                        message = "Names are back to the originals."
                        notify()
                    }
                ) { Text("Reset all names") }
            }
        }
    }
}

// ------------------------------------------------------------------ Mascot

@Composable
private fun MascotTab(notify: () -> Unit) {
    val ext = LocalLumaColors.current
    val cur = MascotRules.current
    var celebrate by remember { mutableStateOf(cur.celebrate.toString()) }
    var happy by remember { mutableStateOf(cur.happy.toString()) }
    var neutral by remember { mutableStateOf(cur.neutral.toString()) }
    var sad by remember { mutableStateOf(cur.sad.toString()) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val parsed: MascotThresholds? = run {
        val c = celebrate.toIntOrNull()
        val h = happy.toIntOrNull()
        val n = neutral.toIntOrNull()
        val s = sad.toIntOrNull()
        if (c == null || h == null || n == null || s == null) null else MascotThresholds(c, h, n, s)
    }
    val valid = parsed != null && MascotRules.isValid(parsed)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Mascot faces by percentage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(
                "The mascot score is the average of today's percentage and this month's percentage. " +
                    "Set where each face starts. Each number must be lower than the one above it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item { PercentField("Celebrating at or above (%)", celebrate) { celebrate = it } }
        item { PercentField("Happy at or above (%)", happy) { happy = it } }
        item { PercentField("Neutral at or above (%)", neutral) { neutral = it } }
        item { PercentField("Sad at or above (%)", sad) { sad = it } }
        item {
            val preview = if (parsed != null && valid) {
                "Celebrating ${parsed.celebrate}% and up\n" +
                    "Happy ${parsed.happy}% to ${parsed.celebrate - 1}%\n" +
                    "Neutral ${parsed.neutral}% to ${parsed.happy - 1}%\n" +
                    "Sad ${parsed.sad}% to ${parsed.neutral - 1}%\n" +
                    "Crying below ${parsed.sad}%"
            } else {
                "Numbers must be whole percentages from 1 to 100, each lower than the one above."
            }
            LumaCard(containerColor = if (valid) ext.heroSageBg else ext.cardSoftBg) {
                Text(
                    preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (valid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                )
            }
        }
        item {
            LumaCard(containerColor = ext.cardSoftBg) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Fixed rules (not editable)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Panicked: an exam is 0 to 3 days away and the score is below 60%. " +
                            "On exam day the mascot is panicked until the exam ends, then goes back to normal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Sleepy: while a sleep is running (angry after 8 hours).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Two or more overdue deadlines keep the mascot at Sad at best.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        if (parsed != null && CustomStore.setMascot(parsed)) {
                            isError = false
                            message = "Mascot percentages saved."
                            notify()
                        } else {
                            isError = true
                            message = "Those numbers are not valid."
                        }
                    },
                    enabled = valid
                ) { Text("Save") }
                OutlinedButton(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    onClick = {
                        val d = MascotRules.DEFAULTS
                        CustomStore.setMascot(d)
                        celebrate = d.celebrate.toString()
                        happy = d.happy.toString()
                        neutral = d.neutral.toString()
                        sad = d.sad.toString()
                        isError = false
                        message = "Back to the defaults."
                        notify()
                    }
                ) { Text("Reset to defaults") }
            }
        }
    }
}

@Composable
private fun PercentField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 3) onChange(v) },
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth()
    )
}
