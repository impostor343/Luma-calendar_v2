package io.github.impostor343.luma.ui.screens.college

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.impostor343.luma.data.db.ChapterMaterialEntity
import io.github.impostor343.luma.data.db.SubjectChapterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.SubjectQuestionEntity
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.AttendanceSummary
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.parseHexColor
import java.util.Locale
import java.util.UUID

enum class SubjectVaultTab(val label: String) {
    CHAPTERS("Chapters & PDFs"),
    MATERIALS("Materials"),
    QBANK("Question Bank")
}

internal fun resolveDocumentDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Notes.pdf"
}

internal fun openAttachedPdf(context: Context, uriString: String, onError: (String) -> Unit) {
    val trimmed = uriString.trim()
    if (trimmed.isBlank()) {
        onError("No PDF or link attached yet.")
        return
    }
    val uri = Uri.parse(trimmed)
    val isWebUrl = uri.scheme.equals("http", ignoreCase = true) || uri.scheme.equals("https", ignoreCase = true)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        if (isWebUrl) {
            data = uri
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            val mime = context.contentResolver.getType(uri) ?: "application/pdf"
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    runCatching { context.startActivity(intent) }.onFailure {
        val fallback = Intent(Intent.ACTION_VIEW).apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }.onFailure {
            onError("No app found to open this file or link.")
        }
    }
}

@Composable
fun SubjectStudyVaultScreen(
    subject: SubjectEntity,
    attendanceSummary: AttendanceSummary,
    loggedAttended: Int,
    loggedAbsent: Int,
    chapters: List<SubjectChapterEntity>,
    materials: List<ChapterMaterialEntity>,
    questions: List<SubjectQuestionEntity>,
    onBack: () -> Unit,
    onUpdateManualAttendance: (SubjectEntity, Int, Int, Boolean) -> Unit,
    onQuickAdjustAttendance: (SubjectEntity, Int, Int) -> Unit,
    onSaveChapter: (SubjectChapterEntity) -> Unit,
    onToggleChapterRevised: (SubjectChapterEntity) -> Unit,
    onDeleteChapter: (String) -> Unit,
    onSaveMaterial: (ChapterMaterialEntity) -> Unit,
    onDeleteMaterial: (String) -> Unit,
    onSaveQuestion: (SubjectQuestionEntity) -> Unit,
    onDeleteQuestion: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    initialTab: SubjectVaultTab = SubjectVaultTab.CHAPTERS,
    initialChapterIdFilter: String? = null
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val subjectColor = parseHexColor(subject.colorHex)

    var activeTab by remember(subject.id, initialTab) { mutableStateOf(initialTab) }
    var showManualAttendanceDialog by remember { mutableStateOf(false) }

    var editingChapter by remember { mutableStateOf<SubjectChapterEntity?>(null) }
    var showChapterDialog by remember { mutableStateOf(false) }

    var showMaterialDialog by remember { mutableStateOf(false) }
    var materialChapterId by remember { mutableStateOf<String?>(null) }

    var editingQuestion by remember { mutableStateOf<SubjectQuestionEntity?>(null) }
    var showQuestionDialog by remember { mutableStateOf(false) }
    var questionChapterFilter by remember(subject.id, initialChapterIdFilter) { mutableStateOf(initialChapterIdFilter) }
    var questionFilterMode by remember { mutableStateOf("ALL") } // ALL, IMPORTANT, UNREVISED
    var expandedQuestionIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val sortedChapters = remember(chapters) {
        chapters.sortedWith(compareBy({ it.chapterNumber }, { it.title.lowercase(Locale.US) }))
    }
    val chaptersById = remember(sortedChapters) { sortedChapters.associateBy { it.id } }
    val revisedChaptersCount = sortedChapters.count { it.isRevised }
    val importantQuestionsCount = questions.count { it.isImportant }

    val filteredQuestions = remember(questions, questionChapterFilter, questionFilterMode) {
        questions.filter { q ->
            val matchChap = questionChapterFilter == null || q.chapterId == questionChapterFilter
            val matchMode = when (questionFilterMode) {
                "IMPORTANT" -> q.isImportant
                "UNREVISED" -> !q.isRevised
                else -> true
            }
            matchChap && matchMode
        }
    }

    val barColor = when {
        attendanceSummary.totalConducted == 0 -> MaterialTheme.colorScheme.primary
        attendanceSummary.isBelowThreshold -> ext.danger
        attendanceSummary.isNearThreshold -> ext.warning
        else -> ext.success
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item(key = "vault_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(subjectColor)
                        )
                        Text(
                            text = subject.code.ifBlank { "SUBJECT VAULT" }.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Attendance + Manual Entry + Smart Bunk Card
        item(key = "vault_attendance_card") {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ATTENDANCE & SMART BUNK",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (attendanceSummary.totalConducted == 0) "--%" else String.format(Locale.US, "%.1f%%", attendanceSummary.percentage),
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = barColor
                        )
                        Text(
                            text = "${attendanceSummary.attended} attended / ${attendanceSummary.totalConducted} total • Target ${attendanceSummary.thresholdPercent}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LumaTonalButton(
                        text = "Manual Att.",
                        icon = Icons.Rounded.EditCalendar,
                        onClick = { showManualAttendanceDialog = true }
                    )
                }

                Spacer(Modifier.height(8.dp))
                LumaAnimatedProgressBar(
                    progress = if (attendanceSummary.totalConducted == 0) 0f else (attendanceSummary.percentage / 100.0).toFloat(),
                    color = barColor,
                    trackColor = barColor.copy(alpha = 0.16f),
                    height = 7.dp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = AttendanceCalculator.smartBunkActionText(attendanceSummary),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = barColor
                )

                if (subject.manualAttended > 0 || subject.manualAbsent > 0 || subject.manualOverride) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (subject.manualOverride) {
                            "Manual override active (${subject.manualAttended}/${subject.manualAttended + subject.manualAbsent})"
                        } else {
                            "Includes manual baseline (+${subject.manualAttended} attended, +${subject.manualAbsent} absent)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onQuickAdjustAttendance(subject, 1, 0) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.success.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = ext.success, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("+1 Attended", color = ext.success, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { onQuickAdjustAttendance(subject, 0, 1) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ext.danger.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = null, tint = ext.danger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("+1 Absent", color = ext.danger, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Syllabus & Study Vault Summary
        item(key = "vault_stats_strip") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultMetricTile("Chapters", "${sortedChapters.size}", "$revisedChaptersCount revised", Modifier.weight(1f))
                VaultMetricTile("Materials", "${materials.size + sortedChapters.count { it.pdfUri.isNotBlank() }}", "PDFs & notes", Modifier.weight(1f))
                VaultMetricTile("Q-Bank", "${questions.size}", "$importantQuestionsCount imp.", Modifier.weight(1f))
            }
        }

        // Sub-tab Switcher
        item(key = "vault_tabs") {
            LumaSegmentedControl(
                items = SubjectVaultTab.entries,
                selected = activeTab,
                labelFor = { it.label },
                onSelect = { activeTab = it }
            )
        }

        when (activeTab) {
            SubjectVaultTab.CHAPTERS -> {
                item(key = "chapters_header") {
                    SectionHeader(
                        title = "Chapters & Direct PDF Notes",
                        actionLabel = "+ Add Chapter",
                        onAction = {
                            editingChapter = null
                            showChapterDialog = true
                        }
                    )
                }
                if (sortedChapters.isEmpty()) {
                    item(key = "chapters_empty") {
                        LumaEmptyState(
                            title = "No chapters added yet",
                            subtitle = "Break ${subject.name} into chapters, attach PDF notes directly to each chapter, and track revision progress for exams.",
                            actionLabel = "Add First Chapter",
                            onAction = {
                                editingChapter = null
                                showChapterDialog = true
                            },
                            icon = Icons.AutoMirrored.Rounded.MenuBook
                        )
                    }
                } else {
                    items(sortedChapters, key = { it.id }) { chap ->
                        val chapQCount = questions.count { it.chapterId == chap.id }
                        val chapMatCount = materials.count { it.chapterId == chap.id }
                        LumaCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    onClick = { onToggleChapterRevised(chap) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (chap.isRevised) ext.success.copy(alpha = 0.16f) else ext.cardSoftBg,
                                    border = BorderStroke(
                                        1.dp,
                                        if (chap.isRevised) ext.success else ext.cardBorder
                                    ),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (chap.isRevised) {
                                            Icon(Icons.Rounded.Check, contentDescription = "Revised", tint = ext.success, modifier = Modifier.size(20.dp))
                                        } else {
                                            Text(
                                                "Ch${chap.chapterNumber}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "Ch ${chap.chapterNumber}: ${chap.title}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val statusText = buildList {
                                        add(if (chap.isRevised) "Revised (${chap.revisionCount}x)" else "Pending revision")
                                        if (chapQCount > 0) add("$chapQCount Qs")
                                        if (chapMatCount > 0) add("$chapMatCount files")
                                    }.joinToString(" • ")
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (chap.isRevised) ext.success else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = {
                                            editingChapter = chap
                                            showChapterDialog = true
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit chapter", modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(
                                        onClick = { onDeleteChapter(chap.id) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete chapter",
                                            modifier = Modifier.size(17.dp),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }

                            if (chap.notes.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ext.cardSoftBg,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = chap.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (chap.pdfUri.isNotBlank()) {
                                    LumaTonalButton(
                                        text = chap.pdfTitle.ifBlank { "Open Chapter PDF" }.take(22),
                                        icon = Icons.Rounded.PictureAsPdf,
                                        onClick = { openAttachedPdf(context, chap.pdfUri, onShowMessage) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            editingChapter = chap
                                            showChapterDialog = true
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Attach PDF Notes", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onToggleChapterRevised(chap) },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(if (chap.isRevised) "Unmark" else "Mark Revised")
                                }
                            }
                        }
                    }
                }
            }

            SubjectVaultTab.MATERIALS -> {
                item(key = "materials_header") {
                    SectionHeader(
                        title = "Study Materials & Reference PDFs",
                        actionLabel = "+ Add Material",
                        onAction = {
                            materialChapterId = null
                            showMaterialDialog = true
                        }
                    )
                }
                if (materials.isEmpty()) {
                    item(key = "materials_empty") {
                        LumaEmptyState(
                            title = "No extra materials yet",
                            subtitle = "Attach slides, formula sheets, lab manuals, or chapter PDFs for quick offline access.",
                            actionLabel = "Add Material",
                            onAction = {
                                materialChapterId = null
                                showMaterialDialog = true
                            },
                            icon = Icons.Rounded.FolderOpen
                        )
                    }
                } else {
                    items(materials, key = { it.id }) { mat ->
                        val linkedChap = mat.chapterId?.let { chaptersById[it] }
                        LumaCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when (mat.materialType) {
                                            "PDF" -> Icons.Rounded.PictureAsPdf
                                            "SLIDES" -> Icons.Rounded.Slideshow
                                            "LINK" -> Icons.Rounded.Link
                                            else -> Icons.Rounded.Description
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mat.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = listOfNotNull(
                                            mat.materialType,
                                            linkedChap?.let { "Ch ${it.chapterNumber}: ${it.title}" }
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (mat.uri.isNotBlank()) {
                                    IconButton(onClick = { openAttachedPdf(context, mat.uri, onShowMessage) }) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open file", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                IconButton(onClick = { onDeleteMaterial(mat.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (mat.contentText.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = mat.contentText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            SubjectVaultTab.QBANK -> {
                item(key = "qbank_header") {
                    SectionHeader(
                        title = "Question Bank & Viva Prep",
                        actionLabel = "+ Add Question",
                        onAction = {
                            editingQuestion = null
                            showQuestionDialog = true
                        }
                    )
                }

                item(key = "qbank_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                LumaFilterPill(
                                    label = "All (${questions.size})",
                                    selected = questionFilterMode == "ALL",
                                    onClick = { questionFilterMode = "ALL" }
                                )
                            }
                            item {
                                LumaFilterPill(
                                    label = "Important ($importantQuestionsCount)",
                                    selected = questionFilterMode == "IMPORTANT",
                                    onClick = { questionFilterMode = "IMPORTANT" }
                                )
                            }
                            item {
                                LumaFilterPill(
                                    label = "Unrevised (${questions.count { !it.isRevised }})",
                                    selected = questionFilterMode == "UNREVISED",
                                    onClick = { questionFilterMode = "UNREVISED" }
                                )
                            }
                        }
                        if (sortedChapters.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    LumaFilterPill(
                                        label = "All Chapters",
                                        selected = questionChapterFilter == null,
                                        onClick = { questionChapterFilter = null }
                                    )
                                }
                                items(sortedChapters, key = { it.id }) { ch ->
                                    LumaFilterPill(
                                        label = "Ch ${ch.chapterNumber}",
                                        selected = questionChapterFilter == ch.id,
                                        onClick = {
                                            questionChapterFilter = if (questionChapterFilter == ch.id) null else ch.id
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredQuestions.isEmpty()) {
                    item(key = "qbank_empty") {
                        LumaEmptyState(
                            title = "No questions in bank yet",
                            subtitle = "Save GTU exam questions, past-paper numericals, and viva Q&As linked to chapters for rapid revision.",
                            actionLabel = "Add Question",
                            onAction = {
                                editingQuestion = null
                                showQuestionDialog = true
                            },
                            icon = Icons.Rounded.Quiz
                        )
                    }
                } else {
                    items(filteredQuestions, key = { it.id }) { q ->
                        val expanded = q.id in expandedQuestionIds
                        val chap = q.chapterId?.let { chaptersById[it] }
                        val diffColor = when (q.difficulty) {
                            "Hard" -> ext.danger
                            "Easy" -> ext.success
                            else -> ext.warning
                        }
                        LumaCard(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    expandedQuestionIds = if (expanded) expandedQuestionIds - q.id else expandedQuestionIds + q.id
                                },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        LumaPillBadge(label = q.difficulty, color = diffColor)
                                        if (chap != null) {
                                            LumaPillBadge(label = "Ch ${chap.chapterNumber}", color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (q.isRevised) {
                                            LumaPillBadge(label = "Revised", color = ext.success)
                                        }
                                    }
                                    Text(
                                        text = q.question,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                IconButton(
                                    onClick = { onSaveQuestion(q.copy(isImportant = !q.isImportant)) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = if (q.isImportant) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "Mark important",
                                        tint = if (q.isImportant) ext.starGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            if (expanded) {
                                Spacer(Modifier.height(8.dp))
                                LumaDivider()
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = q.answer.ifBlank { "No answer written yet. Tap Edit to add solution or key points." },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (q.answer.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(onClick = { onSaveQuestion(q.copy(isRevised = !q.isRevised)) }) {
                                        Text(if (q.isRevised) "Mark Unrevised" else "Mark Revised")
                                    }
                                    Row {
                                        TextButton(onClick = {
                                            editingQuestion = q
                                            showQuestionDialog = true
                                        }) { Text("Edit") }
                                        TextButton(onClick = { onDeleteQuestion(q.id) }) {
                                            Text("Delete", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (q.answer.isNotBlank()) "Tap to reveal answer" else "Tap to add answer or edit",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showManualAttendanceDialog) {
        ManualSubjectAttendanceDialog(
            subject = subject,
            loggedAttended = loggedAttended,
            loggedAbsent = loggedAbsent,
            thresholdPercent = attendanceSummary.thresholdPercent,
            onDismiss = { showManualAttendanceDialog = false },
            onSave = { att, abs, overrideMode ->
                onUpdateManualAttendance(subject, att, abs, overrideMode)
                showManualAttendanceDialog = false
            }
        )
    }

    if (showChapterDialog) {
        ChapterEditorDialog(
            subjectId = subject.id,
            nextChapterNumber = (sortedChapters.maxOfOrNull { it.chapterNumber } ?: 0) + 1,
            initial = editingChapter,
            onDismiss = { showChapterDialog = false },
            onSave = { chap ->
                onSaveChapter(chap)
                showChapterDialog = false
            }
        )
    }

    if (showMaterialDialog) {
        MaterialEditorDialog(
            subjectId = subject.id,
            chapters = sortedChapters,
            defaultChapterId = materialChapterId,
            onDismiss = { showMaterialDialog = false },
            onSave = { mat ->
                onSaveMaterial(mat)
                showMaterialDialog = false
            }
        )
    }

    if (showQuestionDialog) {
        QuestionEditorDialog(
            subjectId = subject.id,
            chapters = sortedChapters,
            initial = editingQuestion,
            onDismiss = { showQuestionDialog = false },
            onSave = { q ->
                onSaveQuestion(q)
                showQuestionDialog = false
            }
        )
    }
}

@Composable
private fun VaultMetricTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    val ext = LocalLumaColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ext.cardBg,
        border = BorderStroke(0.9.dp, ext.cardBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily), fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ManualSubjectAttendanceDialog(
    subject: SubjectEntity,
    loggedAttended: Int,
    loggedAbsent: Int,
    thresholdPercent: Int,
    onDismiss: () -> Unit,
    onSave: (attended: Int, absent: Int, manualOverride: Boolean) -> Unit
) {
    val ext = LocalLumaColors.current
    var overrideMode by remember { mutableStateOf(subject.manualOverride) }
    var attendedText by remember { mutableStateOf(subject.manualAttended.toString()) }
    var totalText by remember { mutableStateOf((subject.manualAttended + subject.manualAbsent).toString()) }

    val parsedAtt = attendedText.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val parsedTotal = totalText.toIntOrNull()?.coerceAtLeast(parsedAtt) ?: parsedAtt
    val parsedAbs = (parsedTotal - parsedAtt).coerceAtLeast(0)

    val preview = remember(parsedAtt, parsedAbs, overrideMode, loggedAttended, loggedAbsent, thresholdPercent) {
        if (overrideMode) {
            AttendanceCalculator.calculateCounts(parsedAtt, parsedAbs, 0, thresholdPercent)
        } else {
            AttendanceCalculator.calculateCounts(loggedAttended + parsedAtt, loggedAbsent + parsedAbs, 0, thresholdPercent)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = {
            Column {
                Text("Manual Attendance", fontWeight = FontWeight.Bold)
                Text(subject.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LumaSegmentedControl(
                    items = listOf(false, true),
                    selected = overrideMode,
                    labelFor = { if (it) "Replace Total" else "Add to Logged" },
                    onSelect = { overrideMode = it }
                )
                Text(
                    text = if (overrideMode) {
                        "Directly sets exact total attended & conducted lectures for ${subject.name} (ignores ${loggedAttended + loggedAbsent} timetable log entries)."
                    } else {
                        "Adds manual baseline lectures on top of your ${loggedAttended}/${loggedAttended + loggedAbsent} timetable-logged lectures."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = attendedText,
                        onValueChange = { next ->
                            val clean = next.filter { it.isDigit() }.take(4)
                            attendedText = clean
                            val a = clean.toIntOrNull() ?: 0
                            val t = totalText.toIntOrNull() ?: 0
                            if (a > t) totalText = a.toString()
                        },
                        label = { Text("Attended") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { next ->
                            totalText = next.filter { it.isDigit() }.take(4)
                        },
                        label = { Text("Total Conducted") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Live Smart Bunk Preview
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("LIVE SMART BUNK PREVIEW", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (preview.totalConducted == 0) "--% (0/0)" else String.format(Locale.US, "%.1f%% (%d / %d)", preview.percentage, preview.attended, preview.totalConducted),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = AttendanceCalculator.smartBunkActionText(preview),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (preview.isBelowThreshold) ext.danger else ext.success,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(parsedAtt, parsedAbs, overrideMode) },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (subject.manualAttended > 0 || subject.manualAbsent > 0 || subject.manualOverride) {
                    TextButton(onClick = { onSave(0, 0, false) }) { Text("Reset") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun ChapterEditorDialog(
    subjectId: String,
    nextChapterNumber: Int,
    initial: SubjectChapterEntity?,
    onDismiss: () -> Unit,
    onSave: (SubjectChapterEntity) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var numberText by remember { mutableStateOf((initial?.chapterNumber ?: nextChapterNumber).toString()) }
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var pdfUri by remember { mutableStateOf(initial?.pdfUri.orEmpty()) }
    var pdfTitle by remember { mutableStateOf(initial?.pdfTitle.orEmpty()) }
    var isRevised by remember { mutableStateOf(initial?.isRevised ?: false) }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            pdfUri = uri.toString()
            pdfTitle = resolveDocumentDisplayName(context, uri)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .imePadding(),
            shape = RoundedCornerShape(26.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (initial == null) "Add Chapter & PDF Notes" else "Edit Chapter",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = numberText,
                        onValueChange = { numberText = it.filter { c -> c.isDigit() }.take(3) },
                        label = { Text("Ch #") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.width(86.dp)
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Chapter Title") },
                        placeholder = { Text("e.g., Trees & Graphs") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Direct PDF attachment for this chapter
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (pdfUri.isBlank()) "No PDF Notes Attached" else pdfTitle.ifBlank { "Attached PDF" },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Attach chapter notes directly as a PDF",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pdfUri.isNotBlank()) {
                            IconButton(onClick = { pdfUri = ""; pdfTitle = "" }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove PDF", modifier = Modifier.size(18.dp))
                            }
                        }
                        FilledTonalButton(
                            onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text(if (pdfUri.isBlank()) "Pick PDF" else "Change") }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Quick Notes / Formulas (optional)") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Marked as Revised", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Switch(checked = isRevised, onCheckedChange = { isRevised = it })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = title.isNotBlank(),
                        onClick = {
                            onSave(
                                SubjectChapterEntity(
                                    id = initial?.id ?: "chap_${UUID.randomUUID().toString().take(10)}",
                                    subjectId = subjectId,
                                    chapterNumber = numberText.toIntOrNull()?.coerceAtLeast(1) ?: nextChapterNumber,
                                    title = title.trim(),
                                    notes = notes.trim(),
                                    pdfUri = pdfUri,
                                    pdfTitle = pdfTitle,
                                    isCompleted = isRevised || (initial?.isCompleted ?: false),
                                    isRevised = isRevised,
                                    revisionCount = if (isRevised && initial?.isRevised != true) (initial?.revisionCount ?: 0) + 1 else (initial?.revisionCount ?: 0),
                                    lastRevisedAt = if (isRevised) System.currentTimeMillis() else (initial?.lastRevisedAt ?: 0L)
                                )
                            )
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Save Chapter") }
                }
            }
        }
    }
}

@Composable
private fun MaterialEditorDialog(
    subjectId: String,
    chapters: List<SubjectChapterEntity>,
    defaultChapterId: String?,
    onDismiss: () -> Unit,
    onSave: (ChapterMaterialEntity) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var title by remember { mutableStateOf("") }
    var materialType by remember { mutableStateOf("PDF") }
    var selectedChapterId by remember { mutableStateOf(defaultChapterId) }
    var uriText by remember { mutableStateOf("") }
    var contentText by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            uriText = uri.toString()
            if (title.isBlank()) {
                title = resolveDocumentDisplayName(context, uri).removeSuffix(".pdf")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = ext.cardBg,
        title = { Text("Add Study Material", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    placeholder = { Text("e.g., Unit 2 Formula Sheet") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("PDF", "NOTES", "SLIDES", "LINK")) { t ->
                        LumaFilterPill(
                            label = t,
                            selected = materialType == t,
                            onClick = { materialType = t }
                        )
                    }
                }
                if (chapters.isNotEmpty()) {
                    Text("Link to Chapter (optional)", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "All Subject",
                                selected = selectedChapterId == null,
                                onClick = { selectedChapterId = null }
                            )
                        }
                        items(chapters, key = { it.id }) { ch ->
                            LumaFilterPill(
                                label = "Ch ${ch.chapterNumber}",
                                selected = selectedChapterId == ch.id,
                                onClick = { selectedChapterId = ch.id }
                            )
                        }
                    }
                }
                if (materialType == "PDF" || materialType == "SLIDES") {
                    LumaTonalButton(
                        text = if (uriText.isBlank()) "Pick PDF / Document" else "File Attached ✓ (Change)",
                        icon = Icons.Rounded.AttachFile,
                        onClick = { filePicker.launch(arrayOf("application/pdf", "*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (materialType == "LINK") {
                    OutlinedTextField(
                        value = uriText,
                        onValueChange = { uriText = it },
                        label = { Text("URL / Resource Link") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = contentText,
                    onValueChange = { contentText = it },
                    label = { Text("Notes / Summary (optional)") },
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    onSave(
                        ChapterMaterialEntity(
                            id = "mat_${UUID.randomUUID().toString().take(10)}",
                            subjectId = subjectId,
                            chapterId = selectedChapterId,
                            title = title.trim(),
                            materialType = materialType,
                            uri = uriText.trim(),
                            contentText = contentText.trim()
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun QuestionEditorDialog(
    subjectId: String,
    chapters: List<SubjectChapterEntity>,
    initial: SubjectQuestionEntity?,
    onDismiss: () -> Unit,
    onSave: (SubjectQuestionEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    var questionText by remember { mutableStateOf(initial?.question.orEmpty()) }
    var answerText by remember { mutableStateOf(initial?.answer.orEmpty()) }
    var difficulty by remember { mutableStateOf(initial?.difficulty ?: "Medium") }
    var selectedChapterId by remember { mutableStateOf(initial?.chapterId) }
    var isImportant by remember { mutableStateOf(initial?.isImportant ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = ext.cardBg,
        title = { Text(if (initial == null) "Add Question" else "Edit Question", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = questionText,
                    onValueChange = { questionText = it },
                    label = { Text("Question / Viva Prompt") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = answerText,
                    onValueChange = { answerText = it },
                    label = { Text("Answer / Key Points") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Difficulty", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Easy", "Medium", "Hard").forEach { d ->
                        LumaFilterPill(
                            label = d,
                            selected = difficulty == d,
                            onClick = { difficulty = d }
                        )
                    }
                }
                if (chapters.isNotEmpty()) {
                    Text("Chapter (optional)", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "General",
                                selected = selectedChapterId == null,
                                onClick = { selectedChapterId = null }
                            )
                        }
                        items(chapters, key = { it.id }) { ch ->
                            LumaFilterPill(
                                label = "Ch ${ch.chapterNumber}",
                                selected = selectedChapterId == ch.id,
                                onClick = { selectedChapterId = ch.id }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mark as Important (Exam Priority)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isImportant, onCheckedChange = { isImportant = it })
                }
            }
        },
        confirmButton = {
            Button(
                enabled = questionText.isNotBlank(),
                onClick = {
                    onSave(
                        SubjectQuestionEntity(
                            id = initial?.id ?: "q_${UUID.randomUUID().toString().take(10)}",
                            subjectId = subjectId,
                            chapterId = selectedChapterId,
                            question = questionText.trim(),
                            answer = answerText.trim(),
                            difficulty = difficulty,
                            isImportant = isImportant,
                            isRevised = initial?.isRevised ?: false,
                            createdAt = initial?.createdAt ?: System.currentTimeMillis()
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp)
            ) { Text("Save Question") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
