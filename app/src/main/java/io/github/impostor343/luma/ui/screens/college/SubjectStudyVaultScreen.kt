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
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import io.github.impostor343.luma.domain.SubjectInitials
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.parseHexColor
import java.util.Locale
import java.util.UUID

enum class SubjectVaultTab(val label: String) {
    CHAPTERS("Chapters"),
    QBANK("Q-Bank"),
    MATERIALS("Materials")
}

private data class MaterialTypeOption(val code: String, val label: String)

private val CHAPTER_MATERIAL_TYPES = listOf(
    MaterialTypeOption("NOTES", "Notes"),
    MaterialTypeOption("CHEATSHEET", "Cheatsheet"),
    MaterialTypeOption("PAST_PAPER", "Past Paper"),
    MaterialTypeOption("SLIDES", "Slides / PPT"),
    MaterialTypeOption("FORMULA_SHEET", "Formula Sheet"),
    MaterialTypeOption("ASSIGNMENT", "Assignment"),
    MaterialTypeOption("IMAGE", "Diagram / Image"),
    MaterialTypeOption("PDF", "Other PDF / File")
)

private val ALL_MATERIAL_TYPES = listOf(
    MaterialTypeOption("NOTES", "Notes"),
    MaterialTypeOption("QUESTION_BANK", "Question Bank"),
    MaterialTypeOption("PAST_PAPER", "Past Paper"),
    MaterialTypeOption("CHEATSHEET", "Cheatsheet"),
    MaterialTypeOption("SYLLABUS", "Syllabus"),
    MaterialTypeOption("SLIDES", "Slides / PPT"),
    MaterialTypeOption("FORMULA_SHEET", "Formula Sheet"),
    MaterialTypeOption("ASSIGNMENT", "Assignment"),
    MaterialTypeOption("REFERENCE", "Reference"),
    MaterialTypeOption("IMAGE", "Diagram / Image"),
    MaterialTypeOption("LINK", "Web / Drive Link"),
    MaterialTypeOption("TEXT_NOTE", "Written Note"),
    MaterialTypeOption("PDF", "Other File")
)

private fun materialTypeLabel(type: String): String = when (type.uppercase(Locale.US)) {
    "QUESTION_BANK" -> "Question Bank"
    "PAST_PAPER" -> "Past Paper"
    "CHEATSHEET" -> "Cheatsheet"
    "NOTES" -> "Notes"
    "SYLLABUS" -> "Syllabus"
    "SLIDES" -> "Slides / PPT"
    "FORMULA_SHEET" -> "Formula Sheet"
    "ASSIGNMENT" -> "Assignment"
    "REFERENCE" -> "Reference"
    "IMAGE" -> "Diagram / Image"
    "LINK" -> "Link"
    "TEXT_NOTE" -> "Written Note"
    else -> "File / PDF"
}

private fun materialTypeIcon(type: String): ImageVector = when (type.uppercase(Locale.US)) {
    "LINK" -> Icons.Rounded.Link
    "SLIDES" -> Icons.Rounded.Slideshow
    "QUESTION_BANK" -> Icons.Rounded.Quiz
    "IMAGE" -> Icons.Rounded.Image
    "TEXT_NOTE" -> Icons.AutoMirrored.Rounded.StickyNote2
    "FORMULA_SHEET" -> Icons.Rounded.Functions
    "ASSIGNMENT" -> Icons.AutoMirrored.Rounded.Assignment
    else -> Icons.Rounded.PictureAsPdf
}

internal fun resolveDocumentDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Document.pdf"
}

internal fun openAttachedPdf(context: Context, uriString: String, onError: (String) -> Unit) {
    val trimmed = uriString.trim()
    if (trimmed.isBlank()) {
        onError("No file or link attached yet.")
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

private fun persistAndBuildMaterials(
    context: Context,
    uris: List<Uri>,
    subjectId: String,
    chapterId: String?,
    materialType: String
): List<ChapterMaterialEntity> {
    val now = System.currentTimeMillis()
    return uris.mapIndexed { idx, uri ->
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val rawName = resolveDocumentDisplayName(context, uri)
        val cleanTitle = rawName
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .ifBlank { "Document ${idx + 1}" }
        ChapterMaterialEntity(
            id = "mat_${UUID.randomUUID().toString().take(10)}",
            subjectId = subjectId,
            chapterId = chapterId,
            title = cleanTitle,
            materialType = materialType,
            uri = uri.toString(),
            contentText = "",
            createdAt = now + idx
        )
    }
}

private fun priorityRank(priority: String): Int = when (priority.lowercase(Locale.US)) {
    "high" -> 0
    "medium" -> 1
    else -> 2
}

private data class QuestionSectionGroup(
    val key: String,
    val chapterId: String?,
    val title: String,
    val subtitle: String,
    val questions: List<SubjectQuestionEntity>
)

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
    onSaveMaterials: (List<ChapterMaterialEntity>) -> Unit = { list -> list.forEach(onSaveMaterial) },
    onDeleteMaterial: (String) -> Unit,
    onSaveQuestion: (SubjectQuestionEntity) -> Unit,
    onImportQuestionBank: (List<SubjectChapterEntity>, List<SubjectQuestionEntity>) -> Unit = { chs, qs ->
        chs.forEach(onSaveChapter)
        qs.forEach(onSaveQuestion)
    },
    onDeleteQuestion: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    initialTab: SubjectVaultTab = SubjectVaultTab.CHAPTERS,
    initialChapterIdFilter: String? = null
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val subjectColor = parseHexColor(subject.colorHex)
    val initials = remember(subject.name, subject.initials) { SubjectInitials.resolve(subject) }

    var activeTab by remember(subject.id, initialTab) { mutableStateOf(initialTab) }
    var showManualAttendanceDialog by remember { mutableStateOf(false) }

    var editingChapter by remember { mutableStateOf<SubjectChapterEntity?>(null) }
    var showChapterDialog by remember { mutableStateOf(false) }

    // Chapter multi-file quick upload dialog
    var uploadTargetChapter by remember { mutableStateOf<SubjectChapterEntity?>(null) }
    var chapterUploadType by remember { mutableStateOf("NOTES") }

    // Individual upload / link / note dialog (works for whole-subject, chapter, or QB PDF)
    var showMaterialDialog by remember { mutableStateOf(false) }
    var materialDialogInitialChapterId by remember { mutableStateOf<String?>(null) }
    var materialDialogInitialType by remember { mutableStateOf("NOTES") }
    var materialDialogTitle by remember { mutableStateOf("Individual Upload / Link / Note") }

    // Materials tab filters
    var materialScopeFilter by remember { mutableStateOf("ALL") } // ALL, SUBJECT, CHAPTERS
    var subjectMaterialTypeFilter by remember { mutableStateOf("ALL") }
    var subjectBulkUploadType by remember { mutableStateOf("PAST_PAPER") }

    // Question Bank state (chapter filter + priority filter + AI import)
    var editingQuestion by remember { mutableStateOf<SubjectQuestionEntity?>(null) }
    var defaultQuestionChapterId by remember { mutableStateOf<String?>(null) }
    var showQuestionDialog by remember { mutableStateOf(false) }
    var showQbAiImportDialog by remember { mutableStateOf(false) }
    var selectedQbChapterFilter by remember(subject.id, initialChapterIdFilter) {
        mutableStateOf(initialChapterIdFilter ?: "ALL") // "ALL", "WHOLE_SUBJECT", or chapterId
    }
    var questionFilterMode by remember { mutableStateOf("ALL") } // ALL, HIGH, MEDIUM, LOW, IMPORTANT, UNREVISED
    var expandedQuestionIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Multi-PDF picker for whole-subject Question Bank (normal clean PDF upload)
    val qBankMultiPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val created = persistAndBuildMaterials(
                context = context,
                uris = uris,
                subjectId = subject.id,
                chapterId = null,
                materialType = "QUESTION_BANK"
            )
            onSaveMaterials(created)
        }
    }

    // Multi-PDF / Multi-File picker for chapter attachments
    val chapterMultiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val chap = uploadTargetChapter
        if (uris.isNotEmpty() && chap != null) {
            val created = persistAndBuildMaterials(
                context = context,
                uris = uris,
                subjectId = subject.id,
                chapterId = chap.id,
                materialType = chapterUploadType
            )
            onSaveMaterials(created)
            uploadTargetChapter = null
        }
    }

    // Bulk multi-PDF / multi-file picker for Materials tab
    val subjectBulkFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val created = persistAndBuildMaterials(
                context = context,
                uris = uris,
                subjectId = subject.id,
                chapterId = null,
                materialType = subjectBulkUploadType
            )
            onSaveMaterials(created)
        }
    }

    val sortedChapters = remember(chapters) {
        chapters.sortedWith(compareBy({ it.chapterNumber }, { it.title.lowercase(Locale.US) }))
    }
    val chaptersById = remember(sortedChapters) { sortedChapters.associateBy { it.id } }

    val materialsByChapter = remember(materials) {
        materials.filter { !it.chapterId.isNullOrBlank() }.groupBy { it.chapterId!! }
    }
    val questionsByChapter = remember(questions) {
        questions.filter { !it.chapterId.isNullOrBlank() }.groupBy { it.chapterId!! }
    }

    val qBankPdfs = remember(materials) {
        materials.filter { it.materialType.equals("QUESTION_BANK", ignoreCase = true) }
    }

    val filteredMaterials = remember(materials, materialScopeFilter, subjectMaterialTypeFilter) {
        materials.filter { mat ->
            val scopeOk = when (materialScopeFilter) {
                "SUBJECT" -> mat.chapterId.isNullOrBlank()
                "CHAPTERS" -> !mat.chapterId.isNullOrBlank()
                else -> true
            }
            val typeOk = subjectMaterialTypeFilter == "ALL" ||
                mat.materialType.equals(subjectMaterialTypeFilter, ignoreCase = true)
            scopeOk && typeOk
        }
    }

    val totalFilesCount = remember(materials, sortedChapters) {
        materials.size + sortedChapters.count { it.pdfUri.isNotBlank() }
    }
    val revisedChaptersCount = sortedChapters.count { it.isRevised }
    val highPriorityCount = questions.count { it.priority.equals("High", ignoreCase = true) }
    val importantQuestionsCount = questions.count { it.isImportant }

    val filteredQuestions = remember(questions, selectedQbChapterFilter, questionFilterMode) {
        questions
            .filter { q ->
                val chapterOk = when (selectedQbChapterFilter) {
                    "ALL" -> true
                    "WHOLE_SUBJECT" -> q.chapterId.isNullOrBlank()
                    else -> q.chapterId == selectedQbChapterFilter
                }
                val statusOk = when (questionFilterMode) {
                    "HIGH" -> q.priority.equals("High", ignoreCase = true)
                    "MEDIUM" -> q.priority.equals("Medium", ignoreCase = true)
                    "LOW" -> q.priority.equals("Low", ignoreCase = true)
                    "IMPORTANT" -> q.isImportant
                    "UNREVISED" -> !q.isRevised
                    else -> true
                }
                chapterOk && statusOk
            }
            .sortedWith(
                compareBy<SubjectQuestionEntity>({ priorityRank(it.priority) }, { !it.isImportant }, { it.isRevised }, { -it.createdAt })
            )
    }

    val questionSections = remember(filteredQuestions, sortedChapters, chaptersById) {
        val grouped = filteredQuestions.groupBy { it.chapterId }
        val sections = mutableListOf<QuestionSectionGroup>()

        // Ordered chapter sections first
        sortedChapters.forEach { chap ->
            val list = grouped[chap.id].orEmpty()
            if (list.isNotEmpty()) {
                val highCount = list.count { it.priority.equals("High", ignoreCase = true) }
                val sub = buildList {
                    add("${list.size} Q${if (list.size == 1) "" else "s"}")
                    if (highCount > 0) add("$highCount High Priority")
                }.joinToString(" • ")
                sections.add(
                    QuestionSectionGroup(
                        key = "sec_${chap.id}",
                        chapterId = chap.id,
                        title = "Ch ${chap.chapterNumber}: ${chap.title}",
                        subtitle = sub,
                        questions = list
                    )
                )
            }
        }

        // Whole-subject / unlinked questions section
        val wholeSubjectQs = grouped[null].orEmpty() +
            grouped.entries
                .filter { (cid, _) -> cid != null && cid !in chaptersById }
                .flatMap { it.value }
        if (wholeSubjectQs.isNotEmpty()) {
            val highCount = wholeSubjectQs.count { it.priority.equals("High", ignoreCase = true) }
            val sub = buildList {
                add("${wholeSubjectQs.size} Q${if (wholeSubjectQs.size == 1) "" else "s"}")
                if (highCount > 0) add("$highCount High Priority")
            }.joinToString(" • ")
            sections.add(
                QuestionSectionGroup(
                    key = "sec_whole_subject",
                    chapterId = null,
                    title = "Whole Subject / General",
                    subtitle = sub,
                    questions = wholeSubjectQs
                )
            )
        }
        sections
    }

    val barColor = when {
        attendanceSummary.totalConducted == 0 -> MaterialTheme.colorScheme.primary
        attendanceSummary.isBelowThreshold -> ext.danger
        attendanceSummary.isNearThreshold -> ext.warning
        else -> ext.success
    }

    fun openIndividualUpload(
        chapterId: String? = null,
        initialType: String = "NOTES",
        dialogTitle: String = "Individual Upload / Link / Note"
    ) {
        materialDialogInitialChapterId = chapterId
        materialDialogInitialType = initialType
        materialDialogTitle = dialogTitle
        showMaterialDialog = true
    }

    val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp + navBottomInset),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header with Subject Icon/Initials badge + full name
        item(key = "vault_header") {
            val iconOpt = remember(subject.iconKey) {
                io.github.impostor343.luma.domain.SubjectVisuals.optionForKey(subject.iconKey)
            }
            val onBadge = remember(subject.iconColorHex, subjectColor) {
                io.github.impostor343.luma.domain.SubjectVisuals.resolveIconTint(subject.iconColorHex, subjectColor)
            }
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
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(subjectColor),
                    contentAlignment = Alignment.Center
                ) {
                    if (iconOpt.icon != null) {
                        Icon(
                            imageVector = iconOpt.icon,
                            contentDescription = initials,
                            tint = onBadge,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        Text(
                            text = initials,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = onBadge,
                            maxLines = 1
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = listOf(subject.code.takeIf { it.isNotBlank() }, "SUBJECT").filterNotNull().joinToString(" • ").uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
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

        // Syllabus & Files Summary
        item(key = "vault_stats_strip") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VaultMetricTile("Chapters", "${sortedChapters.size}", "$revisedChaptersCount revised", Modifier.weight(1f))
                VaultMetricTile("Files & Notes", "$totalFilesCount", "Multi & Single", Modifier.weight(1f))
                val qbSub = if (highPriorityCount > 0) {
                    "$highPriorityCount High · ${qBankPdfs.size} PDF"
                } else {
                    "${qBankPdfs.size} PDF${if (qBankPdfs.size == 1) "" else "s"}"
                }
                VaultMetricTile("Q-Bank", "${questions.size}", qbSub, Modifier.weight(1f))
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
                        title = "Chapters",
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
                            subtitle = "Break ${subject.name} into chapters and attach multiple PDFs, cheatsheets, slides, past papers, images, links, or written notes directly inside each chapter.",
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
                        val chapFiles = materialsByChapter[chap.id].orEmpty()
                        val chapQuestions = questionsByChapter[chap.id].orEmpty()
                        val totalChapFiles = chapFiles.size + if (chap.pdfUri.isNotBlank()) 1 else 0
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
                                        add("$totalChapFiles item${if (totalChapFiles == 1) "" else "s"}")
                                        if (chapQuestions.isNotEmpty()) add("${chapQuestions.size} QB Q${if (chapQuestions.size == 1) "" else "s"}")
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

                            // Legacy primary PDF + all multi-PDF/file/link/note attachments inside this chapter
                            if (chap.pdfUri.isNotBlank() || chapFiles.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (chap.pdfUri.isNotBlank()) {
                                        MaterialAttachmentRow(
                                            title = chap.pdfTitle.ifBlank { "Chapter Notes PDF" },
                                            typeLabel = "Notes",
                                            icon = Icons.Rounded.PictureAsPdf,
                                            contentPreview = "",
                                            hasOpenableUri = true,
                                            onOpen = { openAttachedPdf(context, chap.pdfUri, onShowMessage) },
                                            onDelete = {
                                                onSaveChapter(chap.copy(pdfUri = "", pdfTitle = ""))
                                            }
                                        )
                                    }
                                    chapFiles.forEach { file ->
                                        MaterialAttachmentRow(
                                            title = file.title,
                                            typeLabel = materialTypeLabel(file.materialType),
                                            icon = materialTypeIcon(file.materialType),
                                            contentPreview = file.contentText,
                                            hasOpenableUri = file.uri.isNotBlank(),
                                            onOpen = {
                                                if (file.uri.isNotBlank()) openAttachedPdf(context, file.uri, onShowMessage)
                                            },
                                            onDelete = { onDeleteMaterial(file.id) }
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        chapterUploadType = "NOTES"
                                        uploadTargetChapter = chap
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("+ PDFs", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        openIndividualUpload(
                                            chapterId = chap.id,
                                            initialType = "NOTES",
                                            dialogTitle = "Add to Ch ${chap.chapterNumber}: ${chap.title}"
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("File / Link", maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = {
                                        selectedQbChapterFilter = chap.id
                                        activeTab = SubjectVaultTab.QBANK
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Text("QB (${chapQuestions.size})", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    // Always-visible bottom CTA to add Chapter 2, 3, ... cleanly without hunting
                    item(key = "add_next_chapter_footer") {
                        val nextNum = (sortedChapters.maxOfOrNull { it.chapterNumber } ?: 0) + 1
                        FilledTonalButton(
                            onClick = {
                                editingChapter = null
                                showChapterDialog = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Add Next Chapter (Ch $nextNum)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            SubjectVaultTab.QBANK -> {
                // 1. Normal Question Bank PDF Upload Card (Whole-subject Multi-PDF + Separate Individual PDF)
                item(key = "qbank_pdf_section") {
                    LumaCard {
                        Text(
                            text = "QUESTION BANK PDFs",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Normal PDF Upload (${qBankPdfs.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Upload one or multiple Question Bank PDFs directly for ${subject.name}, or attach an individual PDF with a custom title.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LumaPrimaryButton(
                                text = "Upload QB PDFs (Multi-PDF)",
                                onClick = { qBankMultiPdfPicker.launch(arrayOf("application/pdf")) },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    openIndividualUpload(
                                        chapterId = selectedQbChapterFilter.takeIf { it != "ALL" && it != "WHOLE_SUBJECT" },
                                        initialType = "QUESTION_BANK",
                                        dialogTitle = "Upload Individual QB PDF"
                                    )
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Single")
                            }
                        }

                        if (qBankPdfs.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                qBankPdfs.forEach { pdf ->
                                    val scopeBadge = pdf.chapterId?.let { cid ->
                                        chaptersById[cid]?.let { "Ch ${it.chapterNumber}: ${it.title}" }
                                    } ?: "Whole Subject"
                                    MaterialAttachmentRow(
                                        title = pdf.title,
                                        typeLabel = "Question Bank • $scopeBadge",
                                        icon = Icons.Rounded.Quiz,
                                        contentPreview = pdf.contentText,
                                        hasOpenableUri = pdf.uri.isNotBlank(),
                                        onOpen = {
                                            if (pdf.uri.isNotBlank()) openAttachedPdf(context, pdf.uri, onShowMessage)
                                        },
                                        onDelete = { onDeleteMaterial(pdf.id) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. AI Import Question Bank (Chapter-wise with Priority & Marks) + Add Q&A
                item(key = "qbank_ai_and_actions") {
                    LumaCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "CHAPTER-WISE QUESTION BANK",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "AI Import & Priority Q&A (${questions.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Import chapter-grouped questions with High/Medium/Low priority and marks via AI JSON, or add manually.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LumaPrimaryButton(
                                text = "AI Import QB",
                                onClick = { showQbAiImportDialog = true },
                                modifier = Modifier.weight(1f)
                            )
                            LumaTonalButton(
                                text = "+ Add Q&A",
                                icon = Icons.Rounded.Add,
                                onClick = {
                                    editingQuestion = null
                                    defaultQuestionChapterId = selectedQbChapterFilter.takeIf { it != "ALL" && it != "WHOLE_SUBJECT" }
                                    showQuestionDialog = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 3. Chapter Section Filter Bar in QB
                if (sortedChapters.isNotEmpty() || questions.isNotEmpty()) {
                    item(key = "qbank_chapter_filters") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                LumaFilterPill(
                                    label = "All Chapters (${questions.size})",
                                    selected = selectedQbChapterFilter == "ALL",
                                    onClick = { selectedQbChapterFilter = "ALL" }
                                )
                            }
                            val wholeCount = questions.count { it.chapterId.isNullOrBlank() }
                            if (wholeCount > 0 || sortedChapters.isNotEmpty()) {
                                item {
                                    LumaFilterPill(
                                        label = "Whole Subject ($wholeCount)",
                                        selected = selectedQbChapterFilter == "WHOLE_SUBJECT",
                                        onClick = { selectedQbChapterFilter = "WHOLE_SUBJECT" }
                                    )
                                }
                            }
                            items(sortedChapters, key = { "qb_chap_${it.id}" }) { chap ->
                                val count = questionsByChapter[chap.id]?.size ?: 0
                                LumaFilterPill(
                                    label = "Ch ${chap.chapterNumber} ($count)",
                                    selected = selectedQbChapterFilter == chap.id,
                                    onClick = {
                                        selectedQbChapterFilter = if (selectedQbChapterFilter == chap.id) "ALL" else chap.id
                                    }
                                )
                            }
                        }
                    }
                }

                // 4. Priority & Status Filter Bar
                if (questions.isNotEmpty()) {
                    item(key = "qbank_priority_filters") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                LumaFilterPill(
                                    label = "All",
                                    selected = questionFilterMode == "ALL",
                                    onClick = { questionFilterMode = "ALL" }
                                )
                            }
                            item {
                                LumaFilterPill(
                                    label = "High Priority ($highPriorityCount)",
                                    selected = questionFilterMode == "HIGH",
                                    onClick = { questionFilterMode = if (questionFilterMode == "HIGH") "ALL" else "HIGH" }
                                )
                            }
                            item {
                                LumaFilterPill(
                                    label = "Medium (${questions.count { it.priority.equals("Medium", ignoreCase = true) }})",
                                    selected = questionFilterMode == "MEDIUM",
                                    onClick = { questionFilterMode = if (questionFilterMode == "MEDIUM") "ALL" else "MEDIUM" }
                                )
                            }
                            item {
                                LumaFilterPill(
                                    label = "Low (${questions.count { it.priority.equals("Low", ignoreCase = true) }})",
                                    selected = questionFilterMode == "LOW",
                                    onClick = { questionFilterMode = if (questionFilterMode == "LOW") "ALL" else "LOW" }
                                )
                            }
                            item {
                                LumaFilterPill(
                                    label = "Important ($importantQuestionsCount)",
                                    selected = questionFilterMode == "IMPORTANT",
                                    onClick = { questionFilterMode = if (questionFilterMode == "IMPORTANT") "ALL" else "IMPORTANT" }
                                )
                            }
                            item {
                                LumaFilterPill(
                                    label = "Unrevised (${questions.count { !it.isRevised }})",
                                    selected = questionFilterMode == "UNREVISED",
                                    onClick = { questionFilterMode = if (questionFilterMode == "UNREVISED") "ALL" else "UNREVISED" }
                                )
                            }
                        }
                    }
                }

                // 5. Chapter-grouped Question Sections
                if (questionSections.isEmpty()) {
                    item(key = "qbank_empty") {
                        LumaCard(contentPadding = PaddingValues(16.dp)) {
                            Text(
                                text = if (questions.isEmpty()) {
                                    "Use \"AI Import QB\" above to import chapter-wise questions with High/Medium/Low priority from your PDF or notes, upload QB PDFs directly, or add Q&As manually."
                                } else {
                                    "No questions match the current chapter or priority filter."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    questionSections.forEach { section ->
                        item(key = section.key) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = section.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = section.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        editingQuestion = null
                                        defaultQuestionChapterId = section.chapterId
                                        showQuestionDialog = true
                                    }
                                ) {
                                    Text("+ Add Q")
                                }
                            }
                        }

                        items(section.questions, key = { it.id }) { q ->
                            val expanded = q.id in expandedQuestionIds
                            val priorityColor = when (q.priority.lowercase(Locale.US)) {
                                "high" -> ext.danger
                                "low" -> ext.success
                                else -> ext.warning
                            }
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
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            item {
                                                LumaPillBadge(
                                                    label = "${q.priority.uppercase(Locale.US)} PRIORITY",
                                                    color = priorityColor
                                                )
                                            }
                                            if (q.marks.isNotBlank()) {
                                                item {
                                                    LumaPillBadge(label = q.marks, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                            item {
                                                LumaPillBadge(label = q.difficulty, color = diffColor)
                                            }
                                            if (q.isRevised) {
                                                item {
                                                    LumaPillBadge(label = "Revised", color = ext.success)
                                                }
                                            }
                                        }
                                        Text(
                                            text = q.question,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (q.tagsCsv.isNotBlank()) {
                                            Text(
                                                text = q.tagsCsv,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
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
                                                defaultQuestionChapterId = q.chapterId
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

            SubjectVaultTab.MATERIALS -> {
                item(key = "subject_materials_upload_card") {
                    LumaCard {
                        Text(
                            text = "MULTI-PDF & INDIVIDUAL MATERIALS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Upload multiple PDFs or files at once, or add a separate individual file, link, or note for ${subject.name} or any specific chapter.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(ALL_MATERIAL_TYPES.filter { it.code != "LINK" && it.code != "TEXT_NOTE" }) { opt ->
                                LumaFilterPill(
                                    label = opt.label,
                                    selected = subjectBulkUploadType == opt.code,
                                    onClick = { subjectBulkUploadType = opt.code }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LumaPrimaryButton(
                                text = "Multi-PDF (${materialTypeLabel(subjectBulkUploadType)})",
                                onClick = { subjectBulkFilePicker.launch(arrayOf("application/pdf")) },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { subjectBulkFilePicker.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.PermMedia, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Any")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LumaTonalButton(
                            text = "+ Separate Individual Upload (File, Link, or Note)",
                            icon = Icons.Rounded.PostAdd,
                            onClick = {
                                openIndividualUpload(
                                    chapterId = null,
                                    initialType = subjectBulkUploadType,
                                    dialogTitle = "Individual Upload / Link / Note"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Scope filter (All / Whole Subject / Chapter Files)
                item(key = "subject_materials_scope_row") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "All (${materials.size})",
                                selected = materialScopeFilter == "ALL",
                                onClick = { materialScopeFilter = "ALL" }
                            )
                        }
                        item {
                            LumaFilterPill(
                                label = "Whole Subject (${materials.count { it.chapterId.isNullOrBlank() }})",
                                selected = materialScopeFilter == "SUBJECT",
                                onClick = { materialScopeFilter = "SUBJECT" }
                            )
                        }
                        item {
                            LumaFilterPill(
                                label = "Chapter Files (${materials.count { !it.chapterId.isNullOrBlank() }})",
                                selected = materialScopeFilter == "CHAPTERS",
                                onClick = { materialScopeFilter = "CHAPTERS" }
                            )
                        }
                    }
                }

                // Category filter row
                item(key = "subject_materials_type_row") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "All Types",
                                selected = subjectMaterialTypeFilter == "ALL",
                                onClick = { subjectMaterialTypeFilter = "ALL" }
                            )
                        }
                        items(ALL_MATERIAL_TYPES) { opt ->
                            val count = materials.count { it.materialType.equals(opt.code, ignoreCase = true) }
                            if (count > 0) {
                                LumaFilterPill(
                                    label = "${opt.label} ($count)",
                                    selected = subjectMaterialTypeFilter == opt.code,
                                    onClick = {
                                        subjectMaterialTypeFilter = if (subjectMaterialTypeFilter == opt.code) "ALL" else opt.code
                                    }
                                )
                            }
                        }
                    }
                }

                if (filteredMaterials.isEmpty()) {
                    item(key = "materials_empty") {
                        LumaEmptyState(
                            title = "No materials yet",
                            subtitle = "Upload multiple PDFs or files above, or use Separate Individual Upload to add a custom-titled file, web link, or note.",
                            actionLabel = "Individual Upload",
                            onAction = {
                                openIndividualUpload(
                                    chapterId = null,
                                    initialType = "NOTES",
                                    dialogTitle = "Individual Upload / Link / Note"
                                )
                            },
                            icon = Icons.Rounded.FolderOpen
                        )
                    }
                } else {
                    items(filteredMaterials, key = { it.id }) { mat ->
                        val chapterLabel = mat.chapterId?.let { cid ->
                            chaptersById[cid]?.let { "Ch ${it.chapterNumber}: ${it.title}" }
                        } ?: "Whole Subject"
                        LumaCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = mat.uri.isNotBlank()) {
                                        openAttachedPdf(context, mat.uri, onShowMessage)
                                    },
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
                                        imageVector = materialTypeIcon(mat.materialType),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mat.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${materialTypeLabel(mat.materialType)} • $chapterLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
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
        }
    }

    // Quick Multi-PDF / Multi-File picker sheet for adding Notes / Cheatsheets / Slides / Images / Past Papers directly into a Chapter
    uploadTargetChapter?.let { targetChap ->
        AlertDialog(
            onDismissRequest = { uploadTargetChapter = null },
            shape = RoundedCornerShape(26.dp),
            containerColor = ext.cardBg,
            title = {
                Column {
                    Text("Multi-Upload to Ch ${targetChap.chapterNumber}", fontWeight = FontWeight.Bold)
                    Text(targetChap.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Choose material type, then pick multiple PDFs or any files/images:", style = MaterialTheme.typography.bodySmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(CHAPTER_MATERIAL_TYPES) { opt ->
                            LumaFilterPill(
                                label = opt.label,
                                selected = chapterUploadType == opt.code,
                                onClick = { chapterUploadType = opt.code }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { chapterMultiFilePicker.launch(arrayOf("application/pdf")) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pick PDFs")
                        }
                        FilledTonalButton(
                            onClick = { chapterMultiFilePicker.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Any Files")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val chap = targetChap
                        uploadTargetChapter = null
                        openIndividualUpload(
                            chapterId = chap.id,
                            initialType = chapterUploadType,
                            dialogTitle = "Individual Item for Ch ${chap.chapterNumber}"
                        )
                    }
                ) {
                    Text("Individual / Link instead")
                }
            },
            dismissButton = {
                TextButton(onClick = { uploadTargetChapter = null }) { Text("Cancel") }
            }
        )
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
            onSave = { chap, extraMaterials ->
                onSaveChapter(chap)
                if (extraMaterials.isNotEmpty()) {
                    onSaveMaterials(extraMaterials.map { it.copy(chapterId = chap.id) })
                }
                showChapterDialog = false
            }
        )
    }

    if (showMaterialDialog) {
        MaterialEditorDialog(
            subjectId = subject.id,
            chapters = sortedChapters,
            initialChapterId = materialDialogInitialChapterId,
            initialType = materialDialogInitialType,
            dialogTitle = materialDialogTitle,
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
            defaultChapterId = defaultQuestionChapterId,
            initial = editingQuestion,
            onDismiss = { showQuestionDialog = false },
            onSave = { q ->
                onSaveQuestion(q)
                showQuestionDialog = false
            }
        )
    }

    if (showQbAiImportDialog) {
        QuestionBankAiImportDialog(
            subject = subject,
            existingChapters = sortedChapters,
            existingQuestions = questions,
            onDismiss = { showQbAiImportDialog = false },
            onConfirmImport = { newChaps, importedQs ->
                onImportQuestionBank(newChaps, importedQs)
                showQbAiImportDialog = false
            }
        )
    }
}

@Composable
private fun MaterialAttachmentRow(
    title: String,
    typeLabel: String,
    icon: ImageVector,
    contentPreview: String,
    hasOpenableUri: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalLumaColors.current
    Surface(
        onClick = { if (hasOpenableUri) onOpen() },
        enabled = hasOpenableUri,
        shape = RoundedCornerShape(12.dp),
        color = ext.cardSoftBg,
        border = BorderStroke(0.85.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = typeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasOpenableUri) {
                    IconButton(onClick = onOpen, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (contentPreview.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = contentPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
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
    onSave: (SubjectChapterEntity, List<ChapterMaterialEntity>) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var numberText by remember { mutableStateOf((initial?.chapterNumber ?: nextChapterNumber).toString()) }
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var isRevised by remember { mutableStateOf(initial?.isRevised ?: false) }
    var uploadType by remember { mutableStateOf("NOTES") }
    val pendingFiles = remember { mutableStateListOf<ChapterMaterialEntity>() }

    val multiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingFiles.addAll(
                persistAndBuildMaterials(
                    context = context,
                    uris = uris,
                    subjectId = subjectId,
                    chapterId = initial?.id,
                    materialType = uploadType
                )
            )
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
                    text = if (initial == null) "Add Chapter & Materials" else "Edit Chapter",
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

                // Multi-PDF / Multi-File attachment section
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Attach Multi-PDFs, Slides, Images, or Cheatsheets",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(CHAPTER_MATERIAL_TYPES) { opt ->
                                LumaFilterPill(
                                    label = opt.label,
                                    selected = uploadType == opt.code,
                                    onClick = { uploadType = opt.code }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { multiFilePicker.launch(arrayOf("application/pdf")) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Pick PDF(s)")
                            }
                            OutlinedButton(
                                onClick = { multiFilePicker.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Any File(s)")
                            }
                        }
                        if (pendingFiles.isNotEmpty()) {
                            pendingFiles.forEach { pending ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(materialTypeIcon(pending.materialType), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "${pending.title} (${materialTypeLabel(pending.materialType)})",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { pendingFiles.remove(pending) }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }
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
                            val chap = SubjectChapterEntity(
                                id = initial?.id ?: "chap_${UUID.randomUUID().toString().take(10)}",
                                subjectId = subjectId,
                                chapterNumber = numberText.toIntOrNull()?.coerceAtLeast(1) ?: nextChapterNumber,
                                title = title.trim(),
                                notes = notes.trim(),
                                pdfUri = initial?.pdfUri.orEmpty(),
                                pdfTitle = initial?.pdfTitle.orEmpty(),
                                isCompleted = isRevised || (initial?.isCompleted ?: false),
                                isRevised = isRevised,
                                revisionCount = if (isRevised && initial?.isRevised != true) (initial?.revisionCount ?: 0) + 1 else (initial?.revisionCount ?: 0),
                                lastRevisedAt = if (isRevised) System.currentTimeMillis() else (initial?.lastRevisedAt ?: 0L)
                            )
                            onSave(chap, pendingFiles.toList())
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
    initialChapterId: String?,
    initialType: String,
    dialogTitle: String,
    onDismiss: () -> Unit,
    onSave: (ChapterMaterialEntity) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var title by remember { mutableStateOf("") }
    var materialType by remember { mutableStateOf(initialType) }
    var selectedChapterId by remember { mutableStateOf(initialChapterId) }
    var uriText by remember { mutableStateOf("") }
    var attachedFileName by remember { mutableStateOf("") }
    var contentText by remember { mutableStateOf("") }

    val singleFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            uriText = uri.toString()
            val display = resolveDocumentDisplayName(context, uri)
            attachedFileName = display
            if (title.isBlank()) {
                title = display.removeSuffix(".pdf").removeSuffix(".PDF")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = ext.cardBg,
        title = { Text(dialogTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    placeholder = { Text("e.g., Unit 2 Formula Sheet / Drive Link") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (chapters.isNotEmpty()) {
                    Text("Attach To", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "Whole Subject",
                                selected = selectedChapterId == null,
                                onClick = { selectedChapterId = null }
                            )
                        }
                        items(chapters, key = { "mat_chap_${it.id}" }) { chap ->
                            LumaFilterPill(
                                label = "Ch ${chap.chapterNumber}",
                                selected = selectedChapterId == chap.id,
                                onClick = { selectedChapterId = chap.id }
                            )
                        }
                    }
                }

                Text("Type", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ALL_MATERIAL_TYPES) { opt ->
                        LumaFilterPill(
                            label = opt.label,
                            selected = materialType == opt.code,
                            onClick = { materialType = opt.code }
                        )
                    }
                }

                when (materialType) {
                    "LINK" -> {
                        OutlinedTextField(
                            value = uriText,
                            onValueChange = { uriText = it },
                            label = { Text("URL / Drive / YouTube Link") },
                            placeholder = { Text("https://...") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "TEXT_NOTE" -> {
                        // Pure written note — no file required
                    }
                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LumaTonalButton(
                                text = if (uriText.isBlank()) "Pick PDF" else "Change PDF",
                                icon = Icons.Rounded.PictureAsPdf,
                                onClick = { singleFilePicker.launch(arrayOf("application/pdf")) },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { singleFilePicker.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Any File")
                            }
                        }
                        if (attachedFileName.isNotBlank()) {
                            Text(
                                text = "Attached: $attachedFileName",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.success,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = contentText,
                    onValueChange = { contentText = it },
                    label = {
                        Text(if (materialType == "TEXT_NOTE") "Note / Formulas / Summary" else "Notes / Summary (optional)")
                    },
                    minLines = if (materialType == "TEXT_NOTE") 4 else 2,
                    maxLines = 6,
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
                            uri = if (materialType == "TEXT_NOTE") "" else uriText.trim(),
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
    defaultChapterId: String?,
    initial: SubjectQuestionEntity?,
    onDismiss: () -> Unit,
    onSave: (SubjectQuestionEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    var questionText by remember { mutableStateOf(initial?.question.orEmpty()) }
    var answerText by remember { mutableStateOf(initial?.answer.orEmpty()) }
    var chapterId by remember { mutableStateOf(initial?.chapterId ?: defaultChapterId) }
    var priority by remember { mutableStateOf(initial?.priority ?: "Medium") }
    var marks by remember { mutableStateOf(initial?.marks.orEmpty()) }
    var difficulty by remember { mutableStateOf(initial?.difficulty ?: "Medium") }
    var tagsCsv by remember { mutableStateOf(initial?.tagsCsv.orEmpty()) }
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
                if (chapters.isNotEmpty()) {
                    Text("Chapter Section", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "Whole Subject",
                                selected = chapterId == null,
                                onClick = { chapterId = null }
                            )
                        }
                        items(chapters, key = { "q_chap_${it.id}" }) { chap ->
                            LumaFilterPill(
                                label = "Ch ${chap.chapterNumber}",
                                selected = chapterId == chap.id,
                                onClick = { chapterId = chap.id }
                            )
                        }
                    }
                }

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
                    label = { Text("Answer / Key Points (optional)") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Priority", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("High", "Medium", "Low").forEach { p ->
                        LumaFilterPill(
                            label = p,
                            selected = priority.equals(p, ignoreCase = true),
                            onClick = {
                                priority = p
                                if (p == "High") isImportant = true
                            }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = marks,
                        onValueChange = { marks = it.take(16) },
                        label = { Text("Marks (optional)") },
                        placeholder = { Text("e.g., 7 Marks") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = tagsCsv,
                        onValueChange = { tagsCsv = it.take(60) },
                        label = { Text("Tags (optional)") },
                        placeholder = { Text("IMP, Diagram") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Star as Important", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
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
                            chapterId = chapterId,
                            question = questionText.trim(),
                            answer = answerText.trim(),
                            priority = priority,
                            marks = marks.trim(),
                            difficulty = difficulty,
                            isImportant = isImportant,
                            isRevised = initial?.isRevised ?: false,
                            tagsCsv = tagsCsv.trim(),
                            createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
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
