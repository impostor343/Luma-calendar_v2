package io.github.impostor343.luma.ui.screens.college

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.domain.CollegeImportParser
import io.github.impostor343.luma.domain.ImportValidationPreview
import io.github.impostor343.luma.domain.ImportedSemesterPayload
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.theme.LocalLumaColors

/**
 * Offline College AI File Import Assistant (Section 8).
 * Generates a schema-v1 ChatGPT prompt, supports pasting JSON/CSV/tables or importing files via SAF,
 * validates & previews everything before saving without duplicating existing semester records.
 */
@Composable
fun AiImportAssistantSection(
    semesters: List<SemesterEntity>,
    activeSemester: SemesterEntity?,
    existingSubjects: List<SubjectEntity>,
    existingLectures: List<TimetableLectureEntity>,
    existingEvents: List<CalendarEventEntity>,
    onConfirmImport: (ImportedSemesterPayload, SemesterEntity?) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current

    var selectedTargetSemesterId by remember(activeSemester) {
        mutableStateOf(activeSemester?.id) // null = create new semester from imported JSON
    }
    var generatedPrompt by remember { mutableStateOf<String?>(null) }
    var promptCopiedNotice by remember { mutableStateOf(false) }
    var rawInput by remember { mutableStateOf("") }
    var validationPreview by remember { mutableStateOf<ImportValidationPreview?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val selectedSemester = semesters.firstOrNull { it.id == selectedTargetSemesterId }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { text ->
                if (!text.isNullOrBlank()) {
                    rawInput = text
                    validationPreview = null
                    validationError = null
                } else {
                    validationError = "Selected file was empty or binary. For PDFs/images, copy the prompt below and extract JSON with ChatGPT first."
                }
            }.onFailure {
                validationError = "Could not read selected file: ${it.message}"
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Intro & Target Semester
        LumaCard {
            Text(
                text = "AI Import Assistant",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Works 100% offline. Generate a structured prompt for ChatGPT or any AI assistant, attach your college timetable/PDF there, paste the JSON result below, review the preview, and import safely.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))
            Text("Target Semester", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    LumaFilterPill(
                        label = "New Semester",
                        selected = selectedTargetSemesterId == null,
                        onClick = { selectedTargetSemesterId = null }
                    )
                }
                items(semesters, key = { it.id }) { sem ->
                    LumaFilterPill(
                        label = sem.name,
                        selected = selectedTargetSemesterId == sem.id,
                        onClick = { selectedTargetSemesterId = sem.id }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    val prompt = CollegeImportParser.generateChatGptPrompt(selectedSemester?.name)
                    generatedPrompt = prompt
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("Luma College Import Prompt", prompt))
                    promptCopiedNotice = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("ai_import_generate_prompt"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Generate ChatGPT Import Prompt")
            }

            if (promptCopiedNotice) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Prompt copied to clipboard. Paste it into ChatGPT along with your timetable/calendar files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.success,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (generatedPrompt != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.cardSoftBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = generatedPrompt!!.take(520) + "\n… (full schema copied)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        // Paste / Import File Card
        LumaCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Paste AI Output or Import File",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = {
                        filePicker.launch(arrayOf("application/json", "text/csv", "text/plain", "text/*"))
                    },
                    modifier = Modifier.testTag("ai_import_file_btn")
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Import File")
                }
            }

            OutlinedTextField(
                value = rawInput,
                onValueChange = {
                    rawInput = it
                    validationPreview = null
                    validationError = null
                },
                label = { Text("Paste JSON from ChatGPT, CSV, or table rows") },
                minLines = 5,
                maxLines = 10,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_import_paste_box")
            )

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val result = CollegeImportParser.parseAndValidate(
                        rawInput = rawInput,
                        existingSubjects = existingSubjects,
                        existingLectures = existingLectures,
                        existingEvents = existingEvents
                    )
                    result.onSuccess { preview ->
                        validationPreview = preview
                        validationError = null
                    }.onFailure { err ->
                        validationPreview = null
                        validationError = err.message
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("ai_import_validate_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Validate & Preview Import")
            }

            if (validationError != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = validationError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.danger
                )
            }
        }

        // Validation Preview Card (mandatory before import)
        validationPreview?.let { preview ->
            LumaCard {
                Text(
                    text = "Import Preview & Validation",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Semesters: ${preview.semesterCount} • Subjects: ${preview.subjectCount} • Lectures: ${preview.lectureCount}\n" +
                        "Holidays: ${preview.holidayCount} • Exams: ${preview.examCount} • Assignments: ${preview.assignmentCount} • Events: ${preview.academicEventCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )

                if (preview.warnings.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Validation Warnings (${preview.warnings.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = ext.warning
                    )
                    preview.warnings.take(8).forEach { w ->
                        Text("• $w", style = MaterialTheme.typography.bodySmall, color = ext.warning)
                    }
                }

                if (preview.duplicateWarnings.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Duplicate Protection (${preview.duplicateWarnings.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    preview.duplicateWarnings.take(6).forEach { d ->
                        Text("• $d", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (preview.payload.timetable.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Detected Lectures", style = MaterialTheme.typography.labelLarge)
                    preview.payload.timetable.take(6).forEach { lec ->
                        Text(
                            text = "• ${lec.weekday ?: "?"} L${lec.lectureNumber ?: "?"}: ${lec.subjectName ?: "?"} (${lec.startTime ?: "?"}–${lec.endTime ?: "?"}) ${lec.room.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (preview.payload.timetable.size > 6) {
                        Text(
                            text = "+ ${preview.payload.timetable.size - 6} more lectures",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        onConfirmImport(preview.payload, selectedSemester)
                        rawInput = ""
                        validationPreview = null
                    },
                    enabled = preview.isValidToImport,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("ai_import_confirm_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Confirm & Save to Semester")
                }
            }
        }
    }
}
