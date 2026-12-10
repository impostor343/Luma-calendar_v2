package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.SubjectChapterEntity
import io.github.impostor343.luma.data.db.SubjectQuestionEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.util.Locale
import java.util.UUID

data class QuestionBankImportPreview(
    val newChapters: List<SubjectChapterEntity>,
    val questionsToInsert: List<SubjectQuestionEntity>,
    val matchedExistingChapterCount: Int,
    val skippedDuplicates: Int,
    val highPriorityCount: Int,
    val mediumPriorityCount: Int,
    val lowPriorityCount: Int,
    val chapterBreakdown: List<Pair<String, Int>>,
    val warnings: List<String>
)

/**
 * Offline AI Import parser and prompt generator for Subject Question Banks.
 * Supports chapter-grouped JSON as well as flat question arrays with priority, marks,
 * difficulty, important flags, answers, and chapter mapping.
 */
object QuestionBankAiImportParser {

    private val lenientJson = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    fun generatePrompt(
        subjectName: String,
        subjectCode: String = "",
        existingChapters: List<SubjectChapterEntity> = emptyList()
    ): String {
        val sortedChapters = existingChapters.sortedWith(compareBy({ it.chapterNumber }, { it.title }))
        val chapterContext = if (sortedChapters.isNotEmpty()) {
            val list = sortedChapters.joinToString("\n") { "- Chapter ${it.chapterNumber}: ${it.title}" }
            """
Existing chapters in LUMA for this subject (map questions to these exact chapter numbers and titles whenever possible; you may add new chapter numbers if my PDF/notes contain extra chapters):
$list
""".trimIndent()
        } else {
            "Organize all questions into clear chapters (chapterNumber 1, 2, 3...) based on the syllabus, PDF, or notes I provide."
        }

        val subjectHeader = if (subjectCode.isNotBlank()) "$subjectName ($subjectCode)" else subjectName

        return """
Extract and organize a chapter-wise Question Bank for my LUMA app for the subject: $subjectHeader.
Use ONLY the PDF, question bank, syllabus, past papers, or notes I attach/paste after this prompt.

$chapterContext

Return ONLY valid JSON (no Markdown fences, no trailing commas, no commentary before or after) using this exact structure:
{
  "version": 1,
  "subject": "$subjectName",
  "chapters": [
    {
      "chapterNumber": 1,
      "chapterTitle": "Process Management",
      "questions": [
        {
          "question": "Explain process state transition diagram with neat sketch.",
          "answer": "Key points: New, Ready, Running, Waiting/Blocked, Terminated states and transitions...",
          "priority": "High",
          "marks": "7 Marks",
          "difficulty": "Medium",
          "isImportant": true,
          "tags": ["GTU IMP", "Diagram", "Theory"]
        }
      ]
    }
  ]
}

RULES:
- Group questions by chapter inside "chapters". For general/whole-subject questions that don't fit a chapter, set "chapterNumber": 0 and "chapterTitle": "Whole Subject".
- "priority" MUST be one of: "High", "Medium", "Low" (use "High" for frequently asked, GTU IMP, or exam-critical questions).
- "difficulty" MUST be one of: "Easy", "Medium", "Hard".
- "marks" is an optional short string such as "3 Marks", "4 Marks", "7 Marks", or "" if unknown.
- "isImportant" should be true for high-weightage / must-prepare questions.
- "answer" can contain concise revision bullet points or "" if I only asked for questions.
- "tags" is an array of short strings (e.g. ["IMP", "Numerical", "Viva", "Derivation"]), or [].
- Never invent empty questions. Return valid JSON only.
""".trimIndent()
    }

    fun parseAndPreview(
        rawInput: String,
        subjectId: String,
        existingChapters: List<SubjectChapterEntity>,
        existingQuestions: List<SubjectQuestionEntity>
    ): Result<QuestionBankImportPreview> = runCatching {
        val root = extractJsonObject(rawInput)
        val warnings = mutableListOf<String>()

        val chaptersByNumber = existingChapters.associateBy { it.chapterNumber }.toMutableMap()
        val chaptersByTitle = existingChapters.associateBy { normalizeKey(it.title) }.toMutableMap()
        val newChapters = mutableListOf<SubjectChapterEntity>()
        val matchedExistingIds = mutableSetOf<String>()
        val createdByNumber = mutableMapOf<Int, SubjectChapterEntity>()
        val createdByTitle = mutableMapOf<String, SubjectChapterEntity>()

        val existingQuestionKeys = existingQuestions
            .map { normalizeKey(it.question) }
            .toMutableSet()

        val questionsToInsert = mutableListOf<SubjectQuestionEntity>()
        val countsBySection = linkedMapOf<String, Int>()
        var skippedDuplicates = 0
        val now = System.currentTimeMillis()

        fun resolveOrCreateChapter(rawNumber: Int?, rawTitle: String?): Pair<String?, String> {
            val cleanTitle = rawTitle?.trim().orEmpty()
            val num = rawNumber?.takeIf { it > 0 }
            if (num == null && (cleanTitle.isBlank() || cleanTitle.equals("whole subject", ignoreCase = true) || cleanTitle.equals("general", ignoreCase = true))) {
                return null to "Whole Subject"
            }

            // 1. Match existing by chapter number
            if (num != null) {
                chaptersByNumber[num]?.let { existing ->
                    matchedExistingIds.add(existing.id)
                    return existing.id to "Ch ${existing.chapterNumber}: ${existing.title}"
                }
                createdByNumber[num]?.let { created ->
                    return created.id to "Ch ${created.chapterNumber}: ${created.title}"
                }
            }

            // 2. Match existing by title
            val titleKey = normalizeKey(cleanTitle)
            if (titleKey.isNotBlank()) {
                chaptersByTitle[titleKey]?.let { existing ->
                    matchedExistingIds.add(existing.id)
                    return existing.id to "Ch ${existing.chapterNumber}: ${existing.title}"
                }
                createdByTitle[titleKey]?.let { created ->
                    return created.id to "Ch ${created.chapterNumber}: ${created.title}"
                }
            }

            // 3. Auto-create missing chapter cleanly
            val nextNum = num ?: ((existingChapters.maxOfOrNull { it.chapterNumber } ?: 0) + newChapters.size + 1)
            val resolvedTitle = cleanTitle.ifBlank { "Chapter $nextNum" }
            val created = SubjectChapterEntity(
                id = "chap_${UUID.randomUUID().toString().take(10)}",
                subjectId = subjectId,
                chapterNumber = nextNum,
                title = resolvedTitle,
                updatedAt = now
            )
            newChapters.add(created)
            createdByNumber[nextNum] = created
            createdByTitle[normalizeKey(resolvedTitle)] = created
            return created.id to "Ch ${created.chapterNumber}: ${created.title} (New)"
        }

        fun consumeQuestionObject(
            qObj: JsonObject,
            fallbackChapterNumber: Int?,
            fallbackChapterTitle: String?
        ) {
            val questionText = str(qObj, "question", "q", "prompt", "title")
            if (questionText.isBlank()) {
                warnings.add("Skipped an entry with an empty question.")
                return
            }

            val dedupKey = normalizeKey(questionText)
            if (dedupKey in existingQuestionKeys) {
                skippedDuplicates++
                return
            }

            val qChapNum = intField(qObj, "chapterNumber", "chapter_number", "chapterNo", "unit", "unitNumber")
                ?: parseChapterNumberFromString(str(qObj, "chapter"))
                ?: fallbackChapterNumber
            val qChapTitle = str(qObj, "chapterTitle", "chapter_title", "chapterName", "unitTitle")
                .ifBlank {
                    val rawChap = str(qObj, "chapter")
                    if (rawChap.isNotBlank() && rawChap.toIntOrNull() == null) rawChap else fallbackChapterTitle.orEmpty()
                }

            val (chapterId, sectionLabel) = resolveOrCreateChapter(qChapNum, qChapTitle)

            val rawPriority = str(qObj, "priority", "importance", "weightage")
            val isImportantFlag = boolField(qObj, "isImportant", "important", "imp")
            val priority = normalizePriority(rawPriority, isImportantFlag)
            val isImportant = isImportantFlag ?: (priority == "High")
            val difficulty = normalizeDifficulty(str(qObj, "difficulty", "level"))
            val marks = str(qObj, "marks", "mark", "weight")
            val answer = str(qObj, "answer", "solution", "notes", "keyPoints", "hint")
            val tagsCsv = tagsField(qObj, "tags", "tagsCsv", "keywords")

            existingQuestionKeys.add(dedupKey)
            val entity = SubjectQuestionEntity(
                id = "q_${UUID.randomUUID().toString().take(10)}",
                subjectId = subjectId,
                chapterId = chapterId,
                question = questionText,
                answer = answer,
                priority = priority,
                marks = marks,
                difficulty = difficulty,
                isImportant = isImportant,
                isRevised = false,
                tagsCsv = tagsCsv,
                createdAt = now + questionsToInsert.size,
                updatedAt = now + questionsToInsert.size
            )
            questionsToInsert.add(entity)
            countsBySection[sectionLabel] = (countsBySection[sectionLabel] ?: 0) + 1
        }

        // Format A: { "chapters": [ { "chapterNumber": 1, "chapterTitle": "...", "questions": [...] } ] }
        val chaptersArr = arrayField(root, "chapters", "units", "sections")
        for (chapEl in chaptersArr) {
            val chapObj = chapEl as? JsonObject ?: continue
            val chapNum = intField(chapObj, "chapterNumber", "chapter_number", "number", "chapterNo", "unit", "unitNumber")
            val chapTitle = str(chapObj, "chapterTitle", "chapter_title", "title", "name", "unitTitle")
            val qs = arrayField(chapObj, "questions", "items", "qa", "questionBank")
            for (qEl in qs) {
                when (qEl) {
                    is JsonObject -> consumeQuestionObject(qEl, chapNum, chapTitle)
                    is JsonPrimitive -> {
                        val txt = qEl.contentOrNull?.trim().orEmpty()
                        if (txt.isNotBlank()) {
                            consumeQuestionObject(JsonObject(mapOf("question" to JsonPrimitive(txt))), chapNum, chapTitle)
                        }
                    }
                    else -> Unit
                }
            }
        }

        // Format B: top-level { "questions": [ ... ] } (can coexist with chapters for whole-subject questions)
        val flatQuestions = arrayField(root, "questions", "questionBank", "items", "qa")
        for (qEl in flatQuestions) {
            when (qEl) {
                is JsonObject -> consumeQuestionObject(qEl, null, null)
                is JsonPrimitive -> {
                    val txt = qEl.contentOrNull?.trim().orEmpty()
                    if (txt.isNotBlank()) {
                        consumeQuestionObject(JsonObject(mapOf("question" to JsonPrimitive(txt))), null, null)
                    }
                }
                else -> Unit
            }
        }

        if (questionsToInsert.isEmpty() && skippedDuplicates == 0) {
            error("No questions found in the JSON. Make sure it includes a \"chapters\" or \"questions\" array.")
        }

        QuestionBankImportPreview(
            newChapters = newChapters,
            questionsToInsert = questionsToInsert,
            matchedExistingChapterCount = matchedExistingIds.size,
            skippedDuplicates = skippedDuplicates,
            highPriorityCount = questionsToInsert.count { it.priority == "High" },
            mediumPriorityCount = questionsToInsert.count { it.priority == "Medium" },
            lowPriorityCount = questionsToInsert.count { it.priority == "Low" },
            chapterBreakdown = countsBySection.entries.map { it.key to it.value },
            warnings = warnings
        )
    }

    fun normalizePriority(raw: String, isImportantFallback: Boolean? = null): String {
        return when (raw.trim().lowercase(Locale.US)) {
            "high", "critical", "urgent", "must", "must do", "must-do", "imp", "important", "p1", "1", "very high" -> "High"
            "low", "optional", "p3", "3", "minor" -> "Low"
            "medium", "med", "normal", "moderate", "p2", "2" -> "Medium"
            "" -> if (isImportantFallback == true) "High" else "Medium"
            else -> "Medium"
        }
    }

    fun normalizeDifficulty(raw: String): String {
        return when (raw.trim().lowercase(Locale.US)) {
            "easy", "basic", "beginner", "simple" -> "Easy"
            "hard", "tough", "difficult", "advanced", "challenging" -> "Hard"
            else -> "Medium"
        }
    }

    private fun extractJsonObject(raw: String): JsonObject {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) error("Paste JSON from your AI assistant or import a .json file first.")

        // Support top-level array by wrapping into { "questions": [...] }
        val firstObj = trimmed.indexOf('{')
        val firstArr = trimmed.indexOf('[')
        val candidate = if (firstArr >= 0 && (firstObj < 0 || firstArr < firstObj)) {
            val endArr = trimmed.lastIndexOf(']')
            if (endArr <= firstArr) error("Incomplete JSON array. Copy the full JSON reply and try again.")
            """{"questions": ${trimmed.substring(firstArr, endArr + 1)}}"""
        } else {
            val endObj = trimmed.lastIndexOf('}')
            if (firstObj < 0 || endObj <= firstObj) {
                error("No JSON object found. Copy the AI's JSON output or pick a valid .json file.")
            }
            trimmed.substring(firstObj, endObj + 1)
        }
            .replace("\uFEFF", "")
            .replace(Regex(",\\s*([}\\]])"), "$1")
            .trim()

        val parsed = runCatching { lenientJson.parseToJsonElement(candidate) }
            .recoverCatching {
                val normalized = candidate
                    .replace('\u201C', '"')
                    .replace('\u201D', '"')
                    .replace('\u2018', '\'')
                    .replace('\u2019', '\'')
                lenientJson.parseToJsonElement(normalized)
            }
            .getOrElse {
                error("Invalid JSON format. Ask the AI to return valid JSON only (no trailing commas) and try again.")
            }
        return parsed as? JsonObject ?: error("Top-level JSON must be an object or array.")
    }

    private fun arrayField(obj: JsonObject, vararg keys: String): List<JsonElement> {
        for (k in keys) {
            val el = obj[k] ?: continue
            if (el is JsonArray) return el
        }
        return emptyList()
    }

    private fun str(obj: JsonObject, vararg keys: String): String {
        for (k in keys) {
            val el = obj[k] ?: continue
            if (el is JsonNull) continue
            if (el is JsonPrimitive) {
                val v = el.contentOrNull?.trim().orEmpty()
                if (v.isNotEmpty() && !v.equals("null", ignoreCase = true)) return v
            }
        }
        return ""
    }

    private fun intField(obj: JsonObject, vararg keys: String): Int? {
        for (k in keys) {
            val el = obj[k] ?: continue
            if (el is JsonPrimitive) {
                el.intOrNull?.let { return it }
                el.contentOrNull?.trim()?.let { parseChapterNumberFromString(it) }?.let { return it }
            }
        }
        return null
    }

    private fun boolField(obj: JsonObject, vararg keys: String): Boolean? {
        for (k in keys) {
            val el = obj[k] ?: continue
            if (el is JsonPrimitive) {
                el.booleanOrNull?.let { return it }
                when (el.contentOrNull?.trim()?.lowercase(Locale.US)) {
                    "true", "yes", "1" -> return true
                    "false", "no", "0" -> return false
                }
            }
        }
        return null
    }

    private fun tagsField(obj: JsonObject, vararg keys: String): String {
        for (k in keys) {
            val el = obj[k] ?: continue
            if (el is JsonNull) continue
            when (el) {
                is JsonArray -> {
                    val joined = el.mapNotNull { item ->
                        (item as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                    }.distinct().joinToString(", ")
                    if (joined.isNotBlank()) return joined
                }
                is JsonPrimitive -> {
                    val v = el.contentOrNull?.trim().orEmpty()
                    if (v.isNotBlank() && !v.equals("null", ignoreCase = true)) return v
                }
                else -> Unit
            }
        }
        return ""
    }

    private fun parseChapterNumberFromString(raw: String): Int? {
        val m = Regex("\\d+").find(raw) ?: return null
        return m.value.toIntOrNull()
    }

    private fun normalizeKey(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
}
