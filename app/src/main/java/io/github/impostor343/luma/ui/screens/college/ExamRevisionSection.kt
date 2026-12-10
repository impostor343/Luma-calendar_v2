package io.github.impostor343.luma.ui.screens.college

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.RevisionSessionEntity
import io.github.impostor343.luma.data.db.SubjectChapterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.SubjectQuestionEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

internal fun resolveSubjectForExam(exam: CalendarEventEntity, subjects: List<SubjectEntity>): SubjectEntity? {
    if (!exam.subjectId.isNullOrBlank()) {
        subjects.firstOrNull { it.id == exam.subjectId }?.let { return it }
    }
    val lower = exam.title.lowercase(Locale.US)
    return subjects.firstOrNull { sub ->
        val n = sub.name.trim().lowercase(Locale.US)
        val c = sub.code.trim().lowercase(Locale.US)
        (n.length >= 3 && lower.contains(n)) || (c.length >= 2 && lower.contains(c))
    }
}

@Composable
fun ExamCountdownCard(
    exam: CalendarEventEntity,
    todayIso: String,
    subjects: List<SubjectEntity>,
    chapters: List<SubjectChapterEntity>,
    questions: List<SubjectQuestionEntity>,
    revisionSessions: List<RevisionSessionEntity>,
    onOpenExam: () -> Unit,
    onStartRevision: (SubjectEntity?) -> Unit
) {
    val ext = LocalLumaColors.current
    val today = remember(todayIso) { LocalDate.parse(todayIso) }
    val examDate = remember(exam.dateIso) { runCatching { LocalDate.parse(exam.dateIso) }.getOrNull() }
    val daysLeft = remember(today, examDate) {
        if (examDate != null) ChronoUnit.DAYS.between(today, examDate).toInt() else 0
    }
    val matchedSubject = remember(exam, subjects) { resolveSubjectForExam(exam, subjects) }
    val subChapters = remember(chapters, matchedSubject) {
        if (matchedSubject == null) emptyList() else chapters.filter { it.subjectId == matchedSubject.id }
    }
    val subQuestions = remember(questions, matchedSubject) {
        if (matchedSubject == null) emptyList() else questions.filter { it.subjectId == matchedSubject.id }
    }
    val revisedCount = subChapters.count { it.isRevised }
    val totalFocusMins = remember(revisionSessions, exam.id, matchedSubject) {
        revisionSessions.filter {
            it.examEventId == exam.id || (matchedSubject != null && it.subjectId == matchedSubject.id)
        }.sumOf { it.durationMinutes }
    }

    val urgencyColor = when {
        exam.isCompleted -> ext.success
        daysLeft <= 1 -> ext.danger
        daysLeft <= 5 -> ext.warning
        else -> MaterialTheme.colorScheme.primary
    }
    val badgeLabel = when {
        exam.isCompleted -> "DONE"
        daysLeft < 0 -> "${-daysLeft}d AGO"
        daysLeft == 0 -> "TODAY"
        daysLeft == 1 -> "TOMORROW"
        else -> "D-$daysLeft"
    }

    LumaCard(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenExam),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = urgencyColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, urgencyColor.copy(alpha = 0.45f)),
                modifier = Modifier.widthIn(min = 66.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = urgencyColor
                    )
                    Text(
                        text = exam.dateIso.takeLast(5),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = exam.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildList {
                        matchedSubject?.let { add(it.name) }
                        if (exam.startTimeMinutes != null) add(formatTimeRange(exam.startTimeMinutes, exam.endTimeMinutes))
                        if (totalFocusMins > 0) add("${totalFocusMins}m revised")
                    }.joinToString(" • ").ifBlank { exam.dateIso },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (subChapters.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            val ratio = revisedCount.toFloat() / subChapters.size.toFloat()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Syllabus: $revisedCount / ${subChapters.size} chapters revised",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${(ratio * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = urgencyColor
                )
            }
            Spacer(Modifier.height(5.dp))
            LumaAnimatedProgressBar(
                progress = ratio,
                color = urgencyColor,
                trackColor = urgencyColor.copy(alpha = 0.16f),
                height = 6.dp
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (subQuestions.isNotEmpty()) "${subQuestions.size} Q-Bank cards ready" else "Focus timer & chapter checklist",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LumaTonalButton(
                text = "Revision Mode",
                icon = Icons.Rounded.Timer,
                onClick = { onStartRevision(matchedSubject) }
            )
        }
    }
}

@Composable
fun ExamRevisionModeDialog(
    exam: CalendarEventEntity?,
    initialSubject: SubjectEntity?,
    subjects: List<SubjectEntity>,
    allChapters: List<SubjectChapterEntity>,
    allQuestions: List<SubjectQuestionEntity>,
    onDismiss: () -> Unit,
    onToggleChapterRevised: (SubjectChapterEntity) -> Unit,
    onToggleQuestionRevised: (SubjectQuestionEntity) -> Unit,
    onLogRevisionSession: (subjectId: String?, examEventId: String?, chapterId: String?, durationMinutes: Int, title: String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current

    var selectedSubjectId by remember { mutableStateOf(initialSubject?.id ?: subjects.firstOrNull()?.id) }
    val selectedSubject = remember(subjects, selectedSubjectId) { subjects.firstOrNull { it.id == selectedSubjectId } }
    val chapters = remember(allChapters, selectedSubjectId) {
        allChapters.filter { it.subjectId == selectedSubjectId }
            .sortedWith(compareBy({ it.chapterNumber }, { it.title.lowercase(Locale.US) }))
    }
    val questions = remember(allQuestions, selectedSubjectId) {
        allQuestions.filter { it.subjectId == selectedSubjectId }
            .sortedWith(compareByDescending<SubjectQuestionEntity> { it.isImportant }.thenBy { it.isRevised })
    }

    // Pomodoro / Deep Focus Timer
    var presetMinutes by remember { mutableIntStateOf(25) }
    var remainingSeconds by remember { mutableIntStateOf(25 * 60) }
    var isRunning by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    // Flashcard quiz index
    var quizIndex by remember { mutableIntStateOf(0) }
    var showAnswer by remember { mutableStateOf(false) }

    LaunchedEffect(isRunning) {
        while (isRunning && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds -= 1
            elapsedSeconds += 1
        }
        if (isRunning && remainingSeconds == 0) {
            isRunning = false
            val loggedMins = (elapsedSeconds / 60).coerceAtLeast(presetMinutes)
            onLogRevisionSession(
                selectedSubject?.id,
                exam?.id,
                chapters.firstOrNull { !it.isRevised }?.id,
                loggedMins,
                "Revision: ${exam?.title ?: selectedSubject?.name ?: "Exam Prep"}"
            )
            elapsedSeconds = 0
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(28.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "EXAM REVISION MODE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = exam?.title ?: selectedSubject?.name ?: "Focused Revision",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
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
                    // Subject picker (if multiple subjects exist)
                    if (subjects.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(subjects, key = { it.id }) { sub ->
                                LumaFilterPill(
                                    label = sub.code.ifBlank { sub.name.take(14) },
                                    selected = selectedSubjectId == sub.id,
                                    onClick = {
                                        selectedSubjectId = sub.id
                                        quizIndex = 0
                                        showAnswer = false
                                    }
                                )
                            }
                        }
                    }

                    // Focus Timer Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = ext.cardSoftBg,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = String.format(Locale.US, "%02d:%02d", remainingSeconds / 60, remainingSeconds % 60),
                                style = MaterialTheme.typography.displayMedium.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(15, 25, 45, 60).forEach { mins ->
                                    LumaFilterPill(
                                        label = "${mins}m",
                                        selected = presetMinutes == mins,
                                        onClick = {
                                            isRunning = false
                                            presetMinutes = mins
                                            remainingSeconds = mins * 60
                                            elapsedSeconds = 0
                                        }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LumaPrimaryButton(
                                    text = if (isRunning) "Pause" else "Start Focus",
                                    icon = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    onClick = { isRunning = !isRunning },
                                    modifier = Modifier.weight(1f)
                                )
                                LumaSecondaryButton(
                                    text = "Log Now",
                                    icon = Icons.Rounded.Check,
                                    onClick = {
                                        isRunning = false
                                        val minsToLog = (elapsedSeconds / 60).coerceAtLeast(1)
                                        onLogRevisionSession(
                                            selectedSubject?.id,
                                            exam?.id,
                                            chapters.firstOrNull { !it.isRevised }?.id,
                                            minsToLog,
                                            "Revision: ${exam?.title ?: selectedSubject?.name ?: "Exam Prep"}"
                                        )
                                        elapsedSeconds = 0
                                        remainingSeconds = presetMinutes * 60
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Chapter Revision Checklist + One-Tap Chapter PDFs
                    Text(
                        text = "Chapter Checklist (${chapters.count { it.isRevised }}/${chapters.size} revised)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (chapters.isEmpty()) {
                        Text(
                            text = "No chapters added for ${selectedSubject?.name ?: "this subject"} yet. Open the subject in Attendance → Study Vault to add chapters & PDF notes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        chapters.forEach { chap ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (chap.isRevised) ext.success.copy(alpha = 0.08f) else ext.cardSoftBg,
                                border = BorderStroke(1.dp, if (chap.isRevised) ext.success.copy(alpha = 0.35f) else ext.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = chap.isRevised,
                                        onCheckedChange = { onToggleChapterRevised(chap) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Ch ${chap.chapterNumber}: ${chap.title}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (chap.notes.isNotBlank()) {
                                            Text(
                                                text = chap.notes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (chap.pdfUri.isNotBlank()) {
                                        IconButton(onClick = { openAttachedPdf(context, chap.pdfUri, onShowMessage) }) {
                                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Open PDF", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Quick Question Bank Flashcard Drill
                    if (questions.isNotEmpty()) {
                        LumaDivider()
                        val safeIdx = quizIndex.coerceIn(0, questions.lastIndex)
                        val currentQ = questions[safeIdx]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Q-Bank Flashcards", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "${safeIdx + 1} / ${questions.size}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = ext.cardSoftBg,
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showAnswer = !showAnswer }
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    LumaPillBadge(label = currentQ.difficulty, color = MaterialTheme.colorScheme.primary)
                                    if (currentQ.isImportant) LumaPillBadge(label = "Important", color = ext.warning)
                                    if (currentQ.isRevised) LumaPillBadge(label = "Revised", color = ext.success)
                                }
                                Text(currentQ.question, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (showAnswer) {
                                    LumaDivider()
                                    Text(
                                        text = currentQ.answer.ifBlank { "No answer saved yet." },
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                } else {
                                    Text(
                                        text = "Tap card to reveal answer",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                enabled = safeIdx > 0,
                                onClick = { quizIndex = (safeIdx - 1).coerceAtLeast(0); showAnswer = false }
                            ) { Text("Prev") }
                            LumaTonalButton(
                                text = if (currentQ.isRevised) "Revised ✓" else "Mark Revised",
                                onClick = { onToggleQuestionRevised(currentQ) }
                            )
                            TextButton(
                                enabled = safeIdx < questions.lastIndex,
                                onClick = { quizIndex = (safeIdx + 1).coerceAtMost(questions.lastIndex); showAnswer = false }
                            ) { Text("Next") }
                        }
                    }
                }
            }
        }
    }
}
