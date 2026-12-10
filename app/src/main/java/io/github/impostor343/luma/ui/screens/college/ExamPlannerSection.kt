package io.github.impostor343.luma.ui.screens.college

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.impostor343.luma.data.db.ChapterMaterialEntity
import io.github.impostor343.luma.data.db.ExamPlanEntity
import io.github.impostor343.luma.data.db.ExamPlanItemEntity
import io.github.impostor343.luma.data.db.SubjectChapterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.SubjectQuestionEntity
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

internal val EXAM_PLANNER_TAGS = listOf(
    "Practice",
    "Revision",
    "Important",
    "Numericals",
    "Viva",
    "Theory",
    "Weak Area"
)

internal fun parsePlanTags(csv: String): List<String> =
    csv.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()

internal fun togglePlanTag(csv: String, tag: String): String {
    val current = parsePlanTags(csv).toMutableList()
    val idx = current.indexOfFirst { it.equals(tag, ignoreCase = true) }
    if (idx >= 0) current.removeAt(idx) else current.add(tag)
    return current.joinToString(", ")
}

@Composable
internal fun ExamPlanOverviewCard(
    plan: ExamPlanEntity,
    items: List<ExamPlanItemEntity>,
    todayIso: String,
    subjectsById: Map<String, SubjectEntity>,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalLumaColors.current
    val doneCount = items.count { it.isChecked }
    val totalCount = items.size
    val ratio = if (totalCount == 0) 0f else doneCount.toFloat() / totalCount.toFloat()
    val linkedSubject = plan.subjectId?.let { subjectsById[it] }

    val daysBadge: Pair<String, Color>? = remember(plan.examDateIso, todayIso) {
        val raw = plan.examDateIso?.takeIf { it.isNotBlank() } ?: return@remember null
        val target = runCatching { LocalDate.parse(raw) }.getOrNull() ?: return@remember null
        val today = runCatching { LocalDate.parse(todayIso) }.getOrNull() ?: return@remember null
        val days = ChronoUnit.DAYS.between(today, target).toInt()
        when {
            days < 0 -> "${-days}d ago" to ext.danger
            days == 0 -> "TODAY" to ext.danger
            days == 1 -> "TOMORROW" to ext.warning
            days <= 5 -> "D-$days" to ext.warning
            else -> "D-$days" to ext.success
        }
    }

    val allTags = remember(items) {
        items.flatMap { parsePlanTags(it.tagsCsv) }.distinct().take(4)
    }

    LumaCard(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (daysBadge != null) {
                        LumaPillBadge(label = daysBadge.first, color = daysBadge.second)
                    }
                    if (plan.timeLimitLabel.isNotBlank()) {
                        LumaPillBadge(label = plan.timeLimitLabel, color = MaterialTheme.colorScheme.primary)
                    }
                    if (daysBadge == null && plan.timeLimitLabel.isBlank()) {
                        LumaPillBadge(label = "Flexible Plan", color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(
                    text = plan.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    linkedSubject?.let { add(it.name) }
                    plan.examDateIso?.takeIf { it.isNotBlank() }?.let { add(it) }
                    add("$doneCount / $totalCount completed")
                }.joinToString(" • ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row {
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit plan", modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete plan",
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (totalCount > 0) {
            Spacer(Modifier.height(10.dp))
            LumaAnimatedProgressBar(
                progress = ratio,
                color = if (doneCount == totalCount) ext.success else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                height = 6.dp
            )
        }

        if (allTags.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(allTags) { tag ->
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = ext.heroSageBg
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExamPlanDetailScreen(
    plan: ExamPlanEntity,
    planItems: List<ExamPlanItemEntity>,
    todayIso: String,
    subjects: List<SubjectEntity>,
    allChapters: List<SubjectChapterEntity>,
    allMaterials: List<ChapterMaterialEntity>,
    allQuestions: List<SubjectQuestionEntity>,
    onBack: () -> Unit,
    onEditPlan: () -> Unit,
    onSavePlanItem: (ExamPlanItemEntity) -> Unit,
    onSavePlanItems: (List<ExamPlanItemEntity>) -> Unit,
    onDeletePlanItem: (String) -> Unit,
    onSetAllChecked: (String, Boolean) -> Unit,
    onOpenSubjectVault: (subjectId: String, tab: SubjectVaultTab, chapterId: String?) -> Unit,
    onSaveQuestion: (SubjectQuestionEntity) -> Unit,
    onStartRevision: (SubjectEntity?) -> Unit,
    onShowMessage: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }
    val chaptersById = remember(allChapters) { allChapters.associateBy { it.id } }
    val linkedSubject = plan.subjectId?.let { subjectsById[it] }

    var statusFilter by remember { mutableStateOf("ALL") } // ALL, PENDING, DONE
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var showAddChaptersDialog by remember { mutableStateOf(false) }
    var showTopicEditor by remember { mutableStateOf(false) }
    var editingTopicItem by remember { mutableStateOf<ExamPlanItemEntity?>(null) }
    var activeStudyItem by remember { mutableStateOf<ExamPlanItemEntity?>(null) }

    val sortedItems = remember(planItems) {
        planItems.sortedWith(compareBy<ExamPlanItemEntity> { it.isChecked }.thenBy { it.sortOrder }.thenBy { it.title.lowercase(Locale.US) })
    }
    val filteredItems = remember(sortedItems, statusFilter, tagFilter) {
        sortedItems.filter { item ->
            val matchStatus = when (statusFilter) {
                "PENDING" -> !item.isChecked
                "DONE" -> item.isChecked
                else -> true
            }
            val matchTag = tagFilter == null || parsePlanTags(item.tagsCsv).any { it.equals(tagFilter, ignoreCase = true) }
            matchStatus && matchTag
        }
    }

    val doneCount = planItems.count { it.isChecked }
    val totalCount = planItems.size
    val progress = if (totalCount == 0) 0f else doneCount.toFloat() / totalCount.toFloat()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item(key = "plan_detail_header") {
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
                    Text(
                        text = "EXAM PLANNER",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = plan.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onEditPlan) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit exam plan")
                }
            }
        }

        // Progress & Meta Summary Card
        item(key = "plan_summary_card") {
            LumaCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (totalCount == 0) "0% Ready" else "${(progress * 100).toInt()}% Ready",
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = if (totalCount > 0 && doneCount == totalCount) ext.success else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = buildList {
                                add("$doneCount of $totalCount checked")
                                linkedSubject?.let { add(it.name) }
                                plan.examDateIso?.takeIf { it.isNotBlank() }?.let { d ->
                                    val days = runCatching {
                                        ChronoUnit.DAYS.between(LocalDate.parse(todayIso), LocalDate.parse(d)).toInt()
                                    }.getOrNull()
                                    add(if (days != null && days >= 0) "$d (D-$days)" else d)
                                }
                                if (plan.timeLimitLabel.isNotBlank()) add("Limit: ${plan.timeLimitLabel}")
                            }.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LumaTonalButton(
                        text = "Revise",
                        icon = Icons.Rounded.Timer,
                        onClick = { onStartRevision(linkedSubject) }
                    )
                }

                Spacer(Modifier.height(10.dp))
                LumaAnimatedProgressBar(
                    progress = progress,
                    color = if (totalCount > 0 && doneCount == totalCount) ext.success else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    height = 8.dp
                )

                if (plan.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = plan.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(12.dp))
                // Quick Add & Select All / Clear buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LumaPrimaryButton(
                        text = "+ Chapters",
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        onClick = { showAddChaptersDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                    LumaTonalButton(
                        text = "+ Topic",
                        icon = Icons.Rounded.AddTask,
                        onClick = {
                            editingTopicItem = null
                            showTopicEditor = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (totalCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSetAllChecked(plan.id, true) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Check All", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onSetAllChecked(plan.id, false) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.RemoveDone, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Uncheck All", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Status + Practice/Revision Tag Filters
        item(key = "plan_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        LumaFilterPill(
                            label = "All ($totalCount)",
                            selected = statusFilter == "ALL",
                            onClick = { statusFilter = "ALL" }
                        )
                    }
                    item {
                        LumaFilterPill(
                            label = "Pending (${totalCount - doneCount})",
                            selected = statusFilter == "PENDING",
                            onClick = { statusFilter = "PENDING" }
                        )
                    }
                    item {
                        LumaFilterPill(
                            label = "Done ($doneCount)",
                            selected = statusFilter == "DONE",
                            onClick = { statusFilter = "DONE" }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        LumaFilterPill(
                            label = "All Tags",
                            selected = tagFilter == null,
                            onClick = { tagFilter = null }
                        )
                    }
                    items(EXAM_PLANNER_TAGS) { tag ->
                        LumaFilterPill(
                            label = tag,
                            selected = tagFilter == tag,
                            onClick = { tagFilter = if (tagFilter == tag) null else tag }
                        )
                    }
                }
            }
        }

        // Checklist Items
        if (filteredItems.isEmpty()) {
            item(key = "plan_items_empty") {
                LumaEmptyState(
                    title = if (planItems.isEmpty()) "No chapters or topics yet" else "No items match this filter",
                    subtitle = "Tap + Chapters to select all or pick chapters manually, or tap + Topic to add practice & revision items. Tapping any item opens its Notes & Question Bank.",
                    actionLabel = if (planItems.isEmpty()) "Add Chapters" else "Clear Filters",
                    onAction = {
                        if (planItems.isEmpty()) showAddChaptersDialog = true
                        else {
                            statusFilter = "ALL"
                            tagFilter = null
                        }
                    },
                    icon = Icons.Rounded.Checklist
                )
            }
        } else {
            items(filteredItems, key = { it.id }) { item ->
                val chap = item.chapterId?.let { chaptersById[it] }
                val sub = (item.subjectId ?: chap?.subjectId)?.let { subjectsById[it] }
                val itemQuestionsCount = remember(allQuestions, item.chapterId, sub?.id) {
                    when {
                        item.chapterId != null -> allQuestions.count { it.chapterId == item.chapterId }
                        sub != null -> allQuestions.count { it.subjectId == sub.id }
                        else -> 0
                    }
                }
                val itemHasPdf = !chap?.pdfUri.isNullOrBlank() || allMaterials.any {
                    (item.chapterId != null && it.chapterId == item.chapterId && it.uri.isNotBlank()) ||
                        (item.chapterId == null && sub != null && it.subjectId == sub.id && it.uri.isNotBlank())
                }
                val tags = remember(item.tagsCsv) { parsePlanTags(item.tagsCsv) }

                LumaCard(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { activeStudyItem = item },
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = item.isChecked,
                            onCheckedChange = { checked ->
                                onSavePlanItem(item.copy(isChecked = checked))
                            }
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (item.itemType == "CHAPTER") {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    } else {
                                        ext.warning.copy(alpha = 0.16f)
                                    }
                                ) {
                                    Text(
                                        text = if (item.itemType == "CHAPTER") "CHAPTER" else "TOPIC",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (item.itemType == "CHAPTER") MaterialTheme.colorScheme.primary else ext.warning,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                if (sub != null) {
                                    Text(
                                        text = sub.code.ifBlank { sub.name },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                color = if (item.isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )

                            if (item.notes.isNotBlank()) {
                                Text(
                                    text = item.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Tags + Notes/Q-Bank quick indicators
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (itemHasPdf) {
                                    item {
                                        Surface(
                                            shape = RoundedCornerShape(7.dp),
                                            color = ext.success.copy(alpha = 0.14f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = ext.success, modifier = Modifier.size(12.dp))
                                                Text("PDF Notes", style = MaterialTheme.typography.labelSmall, color = ext.success, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                                if (itemQuestionsCount > 0) {
                                    item {
                                        Surface(
                                            shape = RoundedCornerShape(7.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
                                        ) {
                                            Text(
                                                text = "Q-Bank ($itemQuestionsCount)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                items(tags) { tag ->
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = ext.heroSageBg
                                    ) {
                                        Text(
                                            text = "#$tag",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Tap to open Notes & Question Bank",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            IconButton(
                                onClick = {
                                    editingTopicItem = item
                                    showTopicEditor = true
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit item", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { onDeletePlanItem(item.id) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove item",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddChaptersDialog) {
        AddChaptersToPlanDialog(
            plan = plan,
            existingChapterIds = planItems.mapNotNull { it.chapterId }.toSet(),
            existingCount = planItems.size,
            subjects = subjects,
            allChapters = allChapters,
            allQuestions = allQuestions,
            onDismiss = { showAddChaptersDialog = false },
            onAddItems = { itemsToAdd ->
                onSavePlanItems(itemsToAdd)
                showAddChaptersDialog = false
            }
        )
    }

    if (showTopicEditor) {
        ExamPlanTopicEditorDialog(
            plan = plan,
            initial = editingTopicItem,
            nextSortOrder = (planItems.maxOfOrNull { it.sortOrder } ?: 0) + 1,
            subjects = subjects,
            allChapters = allChapters,
            onDismiss = { showTopicEditor = false },
            onSave = { item ->
                onSavePlanItem(item)
                showTopicEditor = false
            }
        )
    }

    activeStudyItem?.let { tapped ->
        val freshItem = planItems.firstOrNull { it.id == tapped.id } ?: tapped
        val linkedChapter = freshItem.chapterId?.let { chaptersById[it] }
        val resolvedSubjectId = freshItem.subjectId ?: linkedChapter?.subjectId ?: plan.subjectId
        val resolvedSubject = resolvedSubjectId?.let { subjectsById[it] }
        ExamPlanItemStudySheet(
            item = freshItem,
            subject = resolvedSubject,
            chapter = linkedChapter,
            materials = allMaterials.filter { mat ->
                when {
                    linkedChapter != null -> mat.chapterId == linkedChapter.id || (mat.chapterId == null && mat.subjectId == linkedChapter.subjectId)
                    resolvedSubject != null -> mat.subjectId == resolvedSubject.id
                    else -> false
                }
            },
            questions = allQuestions.filter { q ->
                when {
                    linkedChapter != null -> q.chapterId == linkedChapter.id
                    resolvedSubject != null -> q.subjectId == resolvedSubject.id
                    else -> false
                }
            },
            onDismiss = { activeStudyItem = null },
            onUpdateItem = onSavePlanItem,
            onToggleQuestionRevised = { q -> onSaveQuestion(q.copy(isRevised = !q.isRevised)) },
            onToggleQuestionImportant = { q -> onSaveQuestion(q.copy(isImportant = !q.isImportant)) },
            onOpenPdf = { uri -> openAttachedPdf(context, uri, onShowMessage) },
            onOpenVaultNotes = {
                activeStudyItem = null
                resolvedSubject?.let { sub ->
                    onOpenSubjectVault(sub.id, SubjectVaultTab.CHAPTERS, linkedChapter?.id)
                }
            },
            onOpenVaultQBank = {
                activeStudyItem = null
                resolvedSubject?.let { sub ->
                    onOpenSubjectVault(sub.id, SubjectVaultTab.QBANK, linkedChapter?.id)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExamPlanEditorDialog(
    initial: ExamPlanEntity?,
    todayIso: String,
    subjects: List<SubjectEntity>,
    allChapters: List<SubjectChapterEntity>,
    onDismiss: () -> Unit,
    onSave: (ExamPlanEntity, List<ExamPlanItemEntity>?) -> Unit
) {
    val ext = LocalLumaColors.current
    val today = remember(todayIso) { runCatching { LocalDate.parse(todayIso) }.getOrElse { LocalDate.now() } }

    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var selectedSubjectId by remember { mutableStateOf(initial?.subjectId) }
    var examDateIso by remember { mutableStateOf(initial?.examDateIso.orEmpty()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var timeLimitLabel by remember { mutableStateOf(initial?.timeLimitLabel.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    // Chapter selection when creating a new exam plan (Select All vs Select Manually)
    val availableChapters = remember(allChapters, selectedSubjectId) {
        val base = if (selectedSubjectId != null) allChapters.filter { it.subjectId == selectedSubjectId } else allChapters
        base.sortedWith(compareBy({ it.subjectId }, { it.chapterNumber }, { it.title.lowercase(Locale.US) }))
    }
    var selectAllMode by remember(availableChapters) { mutableStateOf(true) }
    var selectedChapterIds by remember(availableChapters) {
        mutableStateOf(availableChapters.map { it.id }.toSet())
    }
    var defaultTagsCsv by remember { mutableStateOf("Revision") }

    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(28.dp),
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
                        text = if (initial == null) "New Exam Plan" else "Edit Exam Plan",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                LumaDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Exam Title *") },
                        placeholder = { Text("e.g., Mid-Sem 1, OS Viva, GTU Final") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (subjects.isNotEmpty()) {
                        Text("Subject Scope (optional)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                LumaFilterPill(
                                    label = "All Subjects",
                                    selected = selectedSubjectId == null,
                                    onClick = { selectedSubjectId = null }
                                )
                            }
                            items(subjects, key = { it.id }) { sub ->
                                LumaFilterPill(
                                    label = sub.code.ifBlank { sub.name.take(16) },
                                    selected = selectedSubjectId == sub.id,
                                    onClick = { selectedSubjectId = sub.id }
                                )
                            }
                        }
                    }

                    // Optional Exam Date (Material 3 DatePickerDialog + quick presets)
                    Text("Exam Date (optional)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val quickDates = listOf(
                            "No Date" to "",
                            "Tomorrow" to today.plusDays(1).toString(),
                            "+3 Days" to today.plusDays(3).toString(),
                            "+7 Days" to today.plusDays(7).toString(),
                            "+14 Days" to today.plusDays(14).toString()
                        )
                        items(quickDates) { (label, iso) ->
                            LumaFilterPill(
                                label = label,
                                selected = examDateIso == iso,
                                onClick = { examDateIso = iso }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { showDatePicker = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (examDateIso.isBlank()) "Pick Exam Date (optional)" else "Date: $examDateIso",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (examDateIso.isNotBlank()) {
                            IconButton(onClick = { examDateIso = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear date")
                            }
                        }
                    }

                    // Optional Time Limit
                    Text("Time Limit / Target (optional)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("", "2 hrs", "1 day", "3 days", "1 week").forEach { preset ->
                            item {
                                LumaFilterPill(
                                    label = preset.ifBlank { "No Limit" },
                                    selected = timeLimitLabel == preset,
                                    onClick = { timeLimitLabel = preset }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = timeLimitLabel,
                        onValueChange = { timeLimitLabel = it },
                        label = { Text("Custom Time Limit (optional)") },
                        placeholder = { Text("e.g., 4 hours, Weekend sprint") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Plan Notes / Strategy (optional)") },
                        minLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Initial chapter checklist picker (only when creating a new plan)
                    if (initial == null && availableChapters.isNotEmpty()) {
                        LumaDivider()
                        Text(
                            text = "Chapters Checklist (${selectedChapterIds.size}/${availableChapters.size} selected)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        LumaSegmentedControl(
                            items = listOf(true, false),
                            selected = selectAllMode,
                            labelFor = { if (it) "Select All" else "Select Manually" },
                            onSelect = { all ->
                                selectAllMode = all
                                selectedChapterIds = if (all) availableChapters.map { it.id }.toSet() else emptySet()
                            }
                        )
                        Text("Default Tags for Selected Chapters", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(EXAM_PLANNER_TAGS) { tag ->
                                val active = parsePlanTags(defaultTagsCsv).any { it.equals(tag, ignoreCase = true) }
                                LumaFilterPill(
                                    label = tag,
                                    selected = active,
                                    onClick = { defaultTagsCsv = togglePlanTag(defaultTagsCsv, tag) }
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            availableChapters.forEach { ch ->
                                val checked = ch.id in selectedChapterIds
                                val subName = subjectsById[ch.subjectId]?.code?.ifBlank { subjectsById[ch.subjectId]?.name }.orEmpty()
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else ext.cardSoftBg,
                                    border = BorderStroke(
                                        1.dp,
                                        if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else ext.cardBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectAllMode = false
                                            selectedChapterIds = if (checked) selectedChapterIds - ch.id else selectedChapterIds + ch.id
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { isChecked ->
                                                selectAllMode = false
                                                selectedChapterIds = if (isChecked) selectedChapterIds + ch.id else selectedChapterIds - ch.id
                                            }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Ch ${ch.chapterNumber}: ${ch.title}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (subName.isNotBlank() || ch.pdfUri.isNotBlank()) {
                                                Text(
                                                    text = listOfNotNull(
                                                        subName.takeIf { it.isNotBlank() },
                                                        if (ch.pdfUri.isNotBlank()) "PDF attached" else null
                                                    ).joinToString(" • "),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                LumaDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = title.trim().isNotEmpty(),
                        onClick = {
                            val planId = initial?.id ?: "eplan_${UUID.randomUUID().toString().take(10)}"
                            val plan = ExamPlanEntity(
                                id = planId,
                                title = title.trim(),
                                subjectId = selectedSubjectId,
                                examDateIso = examDateIso.trim().ifBlank { null },
                                timeLimitLabel = timeLimitLabel.trim(),
                                notes = notes.trim(),
                                createdAt = initial?.createdAt ?: System.currentTimeMillis()
                            )
                            val initialItems = if (initial == null) {
                                availableChapters.filter { it.id in selectedChapterIds }.mapIndexed { idx, ch ->
                                    ExamPlanItemEntity(
                                        id = "epitem_${UUID.randomUUID().toString().take(10)}",
                                        planId = planId,
                                        itemType = "CHAPTER",
                                        subjectId = ch.subjectId,
                                        chapterId = ch.id,
                                        title = "Ch ${ch.chapterNumber}: ${ch.title}",
                                        isChecked = false,
                                        tagsCsv = defaultTagsCsv,
                                        sortOrder = idx + 1
                                    )
                                }
                            } else null
                            onSave(plan, initialItems)
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (initial == null) "Create Plan" else "Save Plan")
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = remember(examDateIso, today) {
            val parsed = runCatching { LocalDate.parse(examDateIso) }.getOrNull() ?: today
            parsed.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            examDateIso = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        }
                        showDatePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun AddChaptersToPlanDialog(
    plan: ExamPlanEntity,
    existingChapterIds: Set<String>,
    existingCount: Int,
    subjects: List<SubjectEntity>,
    allChapters: List<SubjectChapterEntity>,
    allQuestions: List<SubjectQuestionEntity>,
    onDismiss: () -> Unit,
    onAddItems: (List<ExamPlanItemEntity>) -> Unit
) {
    val ext = LocalLumaColors.current
    var filterSubjectId by remember { mutableStateOf(plan.subjectId) }
    val candidates = remember(allChapters, existingChapterIds, filterSubjectId) {
        allChapters
            .filter { it.id !in existingChapterIds && (filterSubjectId == null || it.subjectId == filterSubjectId) }
            .sortedWith(compareBy({ it.subjectId }, { it.chapterNumber }, { it.title.lowercase(Locale.US) }))
    }
    var selectedIds by remember(candidates) { mutableStateOf<Set<String>>(emptySet()) }
    var tagsCsv by remember { mutableStateOf("Revision") }
    val subjectsById = remember(subjects) { subjects.associateBy { it.id } }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text("Add Chapters to Plan", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (subjects.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "All Subjects",
                                selected = filterSubjectId == null,
                                onClick = { filterSubjectId = null }
                            )
                        }
                        items(subjects, key = { it.id }) { sub ->
                            LumaFilterPill(
                                label = sub.code.ifBlank { sub.name.take(14) },
                                selected = filterSubjectId == sub.id,
                                onClick = { filterSubjectId = sub.id }
                            )
                        }
                    }
                }

                if (candidates.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LumaTonalButton(
                            text = "Select All (${candidates.size})",
                            onClick = { selectedIds = candidates.map { it.id }.toSet() },
                            modifier = Modifier.weight(1f)
                        )
                        LumaSecondaryButton(
                            text = "Clear",
                            onClick = { selectedIds = emptySet() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text("Tags for added chapters", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(EXAM_PLANNER_TAGS) { tag ->
                            val active = parsePlanTags(tagsCsv).any { it.equals(tag, ignoreCase = true) }
                            LumaFilterPill(
                                label = tag,
                                selected = active,
                                onClick = { tagsCsv = togglePlanTag(tagsCsv, tag) }
                            )
                        }
                    }
                    candidates.forEach { ch ->
                        val checked = ch.id in selectedIds
                        val qCount = allQuestions.count { it.chapterId == ch.id }
                        val subLabel = subjectsById[ch.subjectId]?.code?.ifBlank { subjectsById[ch.subjectId]?.name }.orEmpty()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else ext.cardSoftBg,
                            border = BorderStroke(1.dp, if (checked) MaterialTheme.colorScheme.primary else ext.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedIds = if (checked) selectedIds - ch.id else selectedIds + ch.id
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedIds = if (isChecked) selectedIds + ch.id else selectedIds - ch.id
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Ch ${ch.chapterNumber}: ${ch.title}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = listOfNotNull(
                                            subLabel.takeIf { it.isNotBlank() },
                                            if (ch.pdfUri.isNotBlank()) "PDF" else null,
                                            if (qCount > 0) "$qCount Qs" else null
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "All chapters for this subject are already in this plan, or no chapters have been added yet. Open any subject in Attendance → Study Vault to create chapters.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedIds.isNotEmpty(),
                onClick = {
                    val items = candidates.filter { it.id in selectedIds }.mapIndexed { idx, ch ->
                        ExamPlanItemEntity(
                            id = "epitem_${UUID.randomUUID().toString().take(10)}",
                            planId = plan.id,
                            itemType = "CHAPTER",
                            subjectId = ch.subjectId,
                            chapterId = ch.id,
                            title = "Ch ${ch.chapterNumber}: ${ch.title}",
                            isChecked = false,
                            tagsCsv = tagsCsv,
                            sortOrder = existingCount + idx + 1
                        )
                    }
                    onAddItems(items)
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Add (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ExamPlanTopicEditorDialog(
    plan: ExamPlanEntity,
    initial: ExamPlanItemEntity?,
    nextSortOrder: Int,
    subjects: List<SubjectEntity>,
    allChapters: List<SubjectChapterEntity>,
    onDismiss: () -> Unit,
    onSave: (ExamPlanItemEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var subjectId by remember { mutableStateOf(initial?.subjectId ?: plan.subjectId) }
    var chapterId by remember { mutableStateOf(initial?.chapterId) }
    var tagsCsv by remember { mutableStateOf(initial?.tagsCsv ?: "Practice") }
    var customTagInput by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    val subjectChapters = remember(allChapters, subjectId) {
        if (subjectId == null) emptyList()
        else allChapters.filter { it.subjectId == subjectId }.sortedBy { it.chapterNumber }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text(if (initial == null) "Add Topic to Plan" else "Edit Plan Item", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Topic / Chapter Title *") },
                    placeholder = { Text("e.g., Banker's Algorithm Numericals") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Practice & Revision Tags", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(EXAM_PLANNER_TAGS) { tag ->
                        val active = parsePlanTags(tagsCsv).any { it.equals(tag, ignoreCase = true) }
                        LumaFilterPill(
                            label = tag,
                            selected = active,
                            onClick = { tagsCsv = togglePlanTag(tagsCsv, tag) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = customTagInput,
                        onValueChange = { customTagInput = it },
                        label = { Text("Custom tag") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    LumaTonalButton(
                        text = "Add",
                        onClick = {
                            val clean = customTagInput.trim()
                            if (clean.isNotBlank()) {
                                val current = parsePlanTags(tagsCsv)
                                if (current.none { it.equals(clean, ignoreCase = true) }) {
                                    tagsCsv = (current + clean).joinToString(", ")
                                }
                                customTagInput = ""
                            }
                        }
                    )
                }

                if (subjects.isNotEmpty()) {
                    Text("Link Subject (for Notes & Q-Bank)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "None",
                                selected = subjectId == null,
                                onClick = { subjectId = null; chapterId = null }
                            )
                        }
                        items(subjects, key = { it.id }) { sub ->
                            LumaFilterPill(
                                label = sub.code.ifBlank { sub.name.take(14) },
                                selected = subjectId == sub.id,
                                onClick = {
                                    subjectId = sub.id
                                    if (allChapters.none { it.id == chapterId && it.subjectId == sub.id }) chapterId = null
                                }
                            )
                        }
                    }
                }

                if (subjectChapters.isNotEmpty()) {
                    Text("Link Chapter (optional)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            LumaFilterPill(
                                label = "All Subject",
                                selected = chapterId == null,
                                onClick = { chapterId = null }
                            )
                        }
                        items(subjectChapters, key = { it.id }) { ch ->
                            LumaFilterPill(
                                label = "Ch ${ch.chapterNumber}",
                                selected = chapterId == ch.id,
                                onClick = { chapterId = ch.id }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Quick Notes / Formulas (optional)") },
                    minLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.trim().isNotEmpty(),
                onClick = {
                    onSave(
                        ExamPlanItemEntity(
                            id = initial?.id ?: "epitem_${UUID.randomUUID().toString().take(10)}",
                            planId = plan.id,
                            itemType = initial?.itemType ?: "TOPIC",
                            subjectId = subjectId,
                            chapterId = chapterId,
                            title = title.trim(),
                            isChecked = initial?.isChecked ?: false,
                            tagsCsv = tagsCsv,
                            notes = notes.trim(),
                            sortOrder = initial?.sortOrder ?: nextSortOrder
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Opened directly when tapping any chapter or topic in an Exam Plan.
 * Official Material 3 ModalBottomSheet showing PDF notes, inline notes, materials,
 * Question Bank cards, and quick Practice/Revision tags.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamPlanItemStudySheet(
    item: ExamPlanItemEntity,
    subject: SubjectEntity?,
    chapter: SubjectChapterEntity?,
    materials: List<ChapterMaterialEntity>,
    questions: List<SubjectQuestionEntity>,
    onDismiss: () -> Unit,
    onUpdateItem: (ExamPlanItemEntity) -> Unit,
    onToggleQuestionRevised: (SubjectQuestionEntity) -> Unit,
    onToggleQuestionImportant: (SubjectQuestionEntity) -> Unit,
    onOpenPdf: (String) -> Unit,
    onOpenVaultNotes: () -> Unit,
    onOpenVaultQBank: () -> Unit
) {
    val ext = LocalLumaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var expandedQIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val activeTags = remember(item.tagsCsv) { parsePlanTags(item.tagsCsv) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ext.cardBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = listOfNotNull(
                            subject?.name,
                            if (item.itemType == "CHAPTER") "CHAPTER NOTES & Q-BANK" else "TOPIC NOTES & Q-BANK"
                        ).joinToString(" • ").uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }
            LumaDivider()

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Completion & Quick Tags Row
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (item.isChecked) ext.success.copy(alpha = 0.08f) else ext.cardSoftBg,
                    border = BorderStroke(1.dp, if (item.isChecked) ext.success.copy(alpha = 0.4f) else ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (item.isChecked) "Marked Done in Exam Plan" else "Pending in Exam Plan",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (item.isChecked) ext.success else MaterialTheme.colorScheme.onSurface
                            )
                            LumaTonalButton(
                                text = if (item.isChecked) "Uncheck" else "Mark Done",
                                icon = if (item.isChecked) Icons.AutoMirrored.Rounded.Undo else Icons.Rounded.Check,
                                onClick = { onUpdateItem(item.copy(isChecked = !item.isChecked)) }
                            )
                        }
                        Text("Tags (tap to toggle)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(EXAM_PLANNER_TAGS) { tag ->
                                val selected = activeTags.any { it.equals(tag, ignoreCase = true) }
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateItem(item.copy(tagsCsv = togglePlanTag(item.tagsCsv, tag)))
                                    },
                                    label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                    }
                }

                // Section 1: Chapter / Topic Notes & PDFs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notes & PDF Materials", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (subject != null) {
                        TextButton(onClick = onOpenVaultNotes) {
                            Text("Open Vault Notes")
                        }
                    }
                }

                if (chapter != null && chapter.pdfUri.isNotBlank()) {
                    LumaPrimaryButton(
                        text = chapter.pdfTitle.ifBlank { "Open Chapter PDF Notes" },
                        icon = Icons.Rounded.PictureAsPdf,
                        onClick = { onOpenPdf(chapter.pdfUri) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val combinedNotes = listOfNotNull(
                    item.notes.takeIf { it.isNotBlank() },
                    chapter?.notes?.takeIf { it.isNotBlank() }
                ).distinct().joinToString("\n\n")

                if (combinedNotes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.cardSoftBg,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = combinedNotes,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (materials.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        materials.forEach { mat ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ext.cardSoftBg,
                                border = BorderStroke(1.dp, ext.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = mat.uri.isNotBlank()) { onOpenPdf(mat.uri) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(mat.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text(mat.materialType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (mat.uri.isNotBlank()) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                } else if (chapter?.pdfUri.isNullOrBlank() && combinedNotes.isBlank()) {
                    Text(
                        text = if (subject != null) "No notes or PDF attached yet. Tap \"Open Vault Notes\" to attach a PDF or write chapter notes."
                        else "Link this topic to a subject & chapter to view its PDF notes and materials here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Section 2: Question Bank for this Chapter / Subject
                LumaDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Question Bank (${questions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (subject != null) {
                        TextButton(onClick = onOpenVaultQBank) {
                            Text("Open Full Q-Bank")
                        }
                    }
                }

                if (questions.isEmpty()) {
                    Text(
                        text = if (subject != null) "No questions linked to this chapter yet. Tap \"Open Full Q-Bank\" to add exam & viva questions."
                        else "Link this item to a subject or chapter to load its Question Bank here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    questions.forEach { q ->
                        val expanded = q.id in expandedQIds
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ext.cardSoftBg,
                            border = BorderStroke(1.dp, if (q.isRevised) ext.success.copy(alpha = 0.4f) else ext.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    expandedQIds = if (expanded) expandedQIds - q.id else expandedQIds + q.id
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            LumaPillBadge(label = q.difficulty, color = MaterialTheme.colorScheme.primary)
                                            if (q.isRevised) LumaPillBadge(label = "Revised", color = ext.success)
                                        }
                                        Text(q.question, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    }
                                    IconButton(
                                        onClick = { onToggleQuestionImportant(q) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (q.isImportant) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                            contentDescription = "Important",
                                            tint = if (q.isImportant) ext.starGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (expanded) {
                                    LumaDivider()
                                    Text(
                                        text = q.answer.ifBlank { "No answer saved yet." },
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { onToggleQuestionRevised(q) }) {
                                            Text(if (q.isRevised) "Mark Unrevised" else "Mark Revised")
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Tap to reveal answer",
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
    }
}
