package io.github.impostor343.luma.ui.screens.college

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.impostor343.luma.data.db.SubjectChapterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.SubjectQuestionEntity
import io.github.impostor343.luma.domain.QuestionBankAiImportParser
import io.github.impostor343.luma.domain.QuestionBankImportPreview
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.theme.LocalLumaColors

/**
 * Offline AI Import dialog for Subject Question Banks.
 * Generates a chapter-aware JSON prompt with priority/marks/difficulty fields, accepts pasted
 * AI JSON or a .json file, validates & previews chapter/priority counts, and imports cleanly.
 */
@Composable
fun QuestionBankAiImportDialog(
    subject: SubjectEntity,
    existingChapters: List<SubjectChapterEntity>,
    existingQuestions: List<SubjectQuestionEntity>,
    onDismiss: () -> Unit,
    onConfirmImport: (List<SubjectChapterEntity>, List<SubjectQuestionEntity>) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current

    var rawInput by remember { mutableStateOf("") }
    var promptCopied by remember { mutableStateOf(false) }
    var showPromptPreview by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<QuestionBankImportPreview?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val promptText = remember(subject.id, subject.name, subject.code, existingChapters) {
        QuestionBankAiImportParser.generatePrompt(
            subjectName = subject.name,
            subjectCode = subject.code,
            existingChapters = existingChapters
        )
    }

    val jsonFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { text ->
                if (!text.isNullOrBlank()) {
                    rawInput = text
                    preview = null
                    errorMsg = null
                } else {
                    errorMsg = "Selected file was empty. For PDFs, copy the AI prompt above, attach your PDF in ChatGPT/Gemini, then paste the JSON reply here."
                }
            }.onFailure {
                errorMsg = "Could not read file: ${it.message}"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI IMPORT • QUESTION BANK",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = subject.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                Text(
                    text = "Copy the chapter-aware prompt below into ChatGPT, Gemini, or Claude along with your syllabus, past paper, or QB PDF. Paste the JSON response below to import chapter-wise questions with priority, marks, and answers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Step 1: Copy Prompt
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardSoftBg,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "1. Copy Prompt (${existingChapters.size} chapter${if (existingChapters.size == 1) "" else "s"} included)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            TextButton(
                                onClick = { showPromptPreview = !showPromptPreview },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(if (showPromptPreview) "Hide" else "Preview")
                            }
                        }

                        Button(
                            onClick = {
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cb.setPrimaryClip(ClipData.newPlainText("LUMA QB AI Prompt", promptText))
                                promptCopied = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (promptCopied) "Prompt Copied ✓ (Copy Again)" else "Copy Chapter-wise QB AI Prompt")
                        }

                        if (promptCopied) {
                            Text(
                                text = "Copied! Paste into your AI assistant with your QB/notes and ask for the JSON.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.success,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (showPromptPreview) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = promptText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }

                // Step 2: Paste JSON or pick file
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "2. Paste AI JSON Output",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(
                        onClick = { jsonFilePicker.launch(arrayOf("application/json", "text/plain", "text/*")) }
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import .json")
                    }
                }

                OutlinedTextField(
                    value = rawInput,
                    onValueChange = {
                        rawInput = it
                        preview = null
                        errorMsg = null
                    },
                    label = { Text("Paste JSON here") },
                    placeholder = { Text("{\"chapters\": [{\"chapterNumber\": 1, \"questions\": [...]}]}") },
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                FilledTonalButton(
                    enabled = rawInput.isNotBlank(),
                    onClick = {
                        QuestionBankAiImportParser.parseAndPreview(
                            rawInput = rawInput,
                            subjectId = subject.id,
                            existingChapters = existingChapters,
                            existingQuestions = existingQuestions
                        ).onSuccess {
                            preview = it
                            errorMsg = null
                        }.onFailure { err ->
                            preview = null
                            errorMsg = err.message ?: "Could not parse JSON."
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Validate & Preview Questions")
                }

                if (errorMsg != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ext.danger.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, ext.danger.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.danger,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Step 3: Preview Summary
                preview?.let { p ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ext.cardSoftBg,
                        border = BorderStroke(1.dp, ext.success.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "READY TO IMPORT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ext.success
                            )
                            Text(
                                text = "${p.questionsToInsert.size} new question${if (p.questionsToInsert.size == 1) "" else "s"}" +
                                    if (p.newChapters.isNotEmpty()) " • ${p.newChapters.size} new chapter${if (p.newChapters.size == 1) "" else "s"} will be created" else "",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (p.highPriorityCount > 0) {
                                    LumaPillBadge(label = "High: ${p.highPriorityCount}", color = ext.danger)
                                }
                                if (p.mediumPriorityCount > 0) {
                                    LumaPillBadge(label = "Med: ${p.mediumPriorityCount}", color = ext.warning)
                                }
                                if (p.lowPriorityCount > 0) {
                                    LumaPillBadge(label = "Low: ${p.lowPriorityCount}", color = ext.success)
                                }
                            }

                            if (p.chapterBreakdown.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    p.chapterBreakdown.forEach { (label, count) ->
                                        Text(
                                            text = "• $label — $count Q${if (count == 1) "" else "s"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            if (p.skippedDuplicates > 0) {
                                Text(
                                    text = "${p.skippedDuplicates} duplicate question${if (p.skippedDuplicates == 1) "" else "s"} already in your Question Bank will be skipped.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            p.warnings.take(3).forEach { w ->
                                Text(
                                    text = "Note: $w",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.warning
                                )
                            }
                        }
                    }
                }

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = preview != null && preview!!.questionsToInsert.isNotEmpty(),
                        onClick = {
                            val p = preview ?: return@Button
                            onConfirmImport(p.newChapters, p.questionsToInsert)
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import ${preview?.questionsToInsert?.size ?: 0} Qs")
                    }
                }
            }
        }
    }
}
