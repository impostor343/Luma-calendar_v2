package io.github.impostor343.luma.ui.screens.diary

import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import io.github.impostor343.luma.data.db.DiaryEntryEntity
import io.github.impostor343.luma.data.model.DiaryCategory
import io.github.impostor343.luma.data.model.DiaryMood
import io.github.impostor343.luma.domain.CollegeImportParser
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@Composable
fun DiaryEditorDialog(
    initial: DiaryEntryEntity?,
    initialDateIso: String,
    onDismiss: () -> Unit,
    onSave: (DiaryEntryEntity) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    val ext = LocalLumaColors.current
    val nowTime = remember { LocalTime.now() }
    val defaultTimeMinutes = initial?.timeMinutes ?: (nowTime.hour * 60 + nowTime.minute)

    var dateIso by remember { mutableStateOf(initial?.dateIso ?: initialDateIso) }
    var timeText by remember { mutableStateOf(formatHHmm(defaultTimeMinutes)) }
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var category by remember {
        mutableStateOf(DiaryCategory.entries.firstOrNull { it.name == initial?.category } ?: DiaryCategory.PERSONAL)
    }
    var powerHint by remember { mutableStateOf(false) }
    var body by remember { mutableStateOf(initial?.body.orEmpty()) }
    var showBodyPage by remember { mutableStateOf(false) }
    var mood by remember {
        mutableStateOf(
            DiaryMood.entries.firstOrNull { it.name.equals(initial?.mood, ignoreCase = true) } ?: DiaryMood.CALM
        )
    }
    var tagsCsv by remember { mutableStateOf(initial?.tagsCsv.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    if (showBodyPage) {
        val bodyScrollState = rememberScrollState()
        val density = LocalDensity.current
        var bodyValue by remember { mutableStateOf(TextFieldValue(body, TextRange(body.length))) }
        var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
        var viewportHeightPx by remember { mutableIntStateOf(0) }
        val imeBottomPx = WindowInsets.ime.getBottom(density)
        val bodyPaddingPx = with(density) { 16.dp.roundToPx() }
        val cursorBufferPx = with(density) { 56.dp.roundToPx() }

        // Automatically keep the active cursor line comfortably visible above the keyboard
        LaunchedEffect(bodyValue.text, bodyValue.selection, imeBottomPx, viewportHeightPx, textLayoutResult) {
            val layout = textLayoutResult ?: return@LaunchedEffect
            if (viewportHeightPx <= 0) return@LaunchedEffect
            val cursorIdx = bodyValue.selection.end.coerceIn(0, bodyValue.text.length)
            val cursorRect = runCatching { layout.getCursorRect(cursorIdx) }.getOrNull() ?: return@LaunchedEffect
            val cursorTopInScroll = (cursorRect.top + bodyPaddingPx).toInt()
            val cursorBottomInScroll = (cursorRect.bottom + bodyPaddingPx).toInt()
            val targetBottom = cursorBottomInScroll + cursorBufferPx
            val visibleTop = bodyScrollState.value
            val visibleBottom = visibleTop + viewportHeightPx
            when {
                targetBottom > visibleBottom -> {
                    val dest = (targetBottom - viewportHeightPx).coerceIn(0, bodyScrollState.maxValue)
                    bodyScrollState.animateScrollTo(dest)
                }
                cursorTopInScroll < visibleTop + bodyPaddingPx -> {
                    val dest = (cursorTopInScroll - bodyPaddingPx).coerceIn(0, bodyScrollState.maxValue)
                    bodyScrollState.animateScrollTo(dest)
                }
            }
        }

        val wordCount = remember(bodyValue.text) {
            bodyValue.text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        }

        Dialog(
            onDismissRequest = {
                body = bodyValue.text
                showBodyPage = false
            },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            val bodyDialogView = LocalView.current
            SideEffect {
                (bodyDialogView.parent as? DialogWindowProvider)?.window?.let { w ->
                    WindowCompat.setDecorFitsSystemWindows(w, false)
                    @Suppress("DEPRECATION")
                    w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                }
            }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title.ifBlank { "Diary entry" },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$wordCount ${if (wordCount == 1) "word" else "words"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                body = bodyValue.text
                                showBodyPage = false
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Done") }
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        color = ext.cardBg,
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { viewportHeightPx = it.height }
                                .verticalScroll(bodyScrollState)
                                .padding(16.dp)
                        ) {
                            BasicTextField(
                                value = bodyValue,
                                onValueChange = { next ->
                                    bodyValue = next
                                    body = next.text
                                    errorMsg = null
                                },
                                onTextLayout = { layout ->
                                    textLayoutResult = layout
                                },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                decorationBox = { innerTextField ->
                                    Box(modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 280.dp)) {
                                        if (bodyValue.text.isEmpty()) {
                                            Text(
                                                text = "Write here...",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                            )
                                        }
                                        innerTextField()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("diary_editor_body")
                            )
                        }
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val mainDialogView = LocalView.current
        SideEffect {
            (mainDialogView.parent as? DialogWindowProvider)?.window?.let { w ->
                WindowCompat.setDecorFitsSystemWindows(w, false)
                @Suppress("DEPRECATION")
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            shape = RoundedCornerShape(24.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (initial == null) "New Diary Entry" else "Diary Entry",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (initial != null && onDelete != null) {
                            IconButton(
                                onClick = { onDelete(initial.id) },
                                modifier = Modifier.testTag("diary_editor_delete")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete diary entry",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close")
                        }
                    }
                }
                LumaDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = dateIso,
                            onValueChange = { dateIso = it; errorMsg = null },
                            label = { Text("Date (YYYY-MM-DD)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.2f)
                        )
                        OutlinedTextField(
                            value = timeText,
                            onValueChange = { timeText = it; errorMsg = null },
                            label = { Text("Time (e.g. 9:00 AM)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        val t = LocalTime.now()
                                        timeText = formatHHmm(t.hour * 60 + t.minute)
                                    }
                                ) {
                                    Icon(Icons.Rounded.Schedule, contentDescription = "Use current time")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text("Section", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(DiaryCategory.entries) { c ->
                            LumaFilterPill(
                                label = c.label,
                                selected = category == c,
                                onClick = {
                                    if (c == DiaryCategory.POWER && !AppLockManager.hasPowerPin()) {
                                        powerHint = true
                                    } else {
                                        category = c
                                        powerHint = false
                                    }
                                }
                            )
                        }
                    }
                    if (powerHint) {
                        Text(
                            "Set a Power PIN in Settings first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Text("Mood", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(DiaryMood.entries) { m ->
                            LumaFilterPill(
                                label = m.label,
                                selected = mood == m,
                                onClick = { mood = m }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Heading (optional — stays private in Diary)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("diary_editor_title")
                    )

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showBodyPage = true }
                            .testTag("diary_open_description"),
                        shape = RoundedCornerShape(14.dp),
                        color = ext.cardSoftBg,
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Description", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (body.isBlank()) "Tap to write your thoughts" else body.trim(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedTextField(
                        value = tagsCsv,
                        onValueChange = { tagsCsv = it },
                        label = { Text("Tags (comma separated, optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Calendar will only show \"Diary entry\" at this time — never your paragraphs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                LumaDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (body.isBlank()) {
                                errorMsg = "Write something in your diary entry first."
                                return@Button
                            }
                            if (!CollegeImportParser.isValidIsoDate(dateIso.trim())) {
                                errorMsg = "Enter a valid date in YYYY-MM-DD format."
                                return@Button
                            }
                            val parsedTime = CollegeImportParser.parseTimeMinutes(timeText)
                            if (parsedTime == null) {
                                errorMsg = "Enter a valid time (e.g. 09:30 or 21:45)."
                                return@Button
                            }
                            val id = initial?.id ?: "diary_${UUID.randomUUID().toString().take(10)}"
                            onSave(
                                DiaryEntryEntity(
                                    id = id,
                                    dateIso = dateIso.trim().ifBlank { LocalDate.now(LumaTime.zone()).toString() },
                                    timeMinutes = parsedTime,
                                    title = title.trim(),
                                    body = body.trim(),
                                    mood = mood.name,
                                    tagsCsv = tagsCsv.trim(),
                                    linkedCalendarEventId = initial?.linkedCalendarEventId,
                                    category = category.name,
                                    createdAt = initial?.createdAt ?: System.currentTimeMillis()
                                )
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 46.dp)
                            .testTag("diary_editor_save"),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Text("Save Entry", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun formatHHmm(minutes: Int): String {
    val h = (minutes / 60).coerceIn(0, 23)
    val m = (minutes % 60).coerceIn(0, 59)
    return io.github.impostor343.luma.scoring.LumaScoring.formatClock(h * 60 + m)
}
