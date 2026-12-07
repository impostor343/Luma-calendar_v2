package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.MainCategory
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

@Serializable
data class ImportedSemesterPayload(
    val schemaVersion: Int = 1,
    val source: String? = null,
    val semester: ImportedSemesterMeta? = null,
    val subjects: List<ImportedSubject> = emptyList(),
    val timetable: List<ImportedLecture> = emptyList(),
    val holidays: List<ImportedAcademicItem> = emptyList(),
    val examinations: List<ImportedAcademicItem> = emptyList(),
    val assignments: List<ImportedAcademicItem> = emptyList(),
    val academicEvents: List<ImportedAcademicItem> = emptyList(),
    val regularTeachingDays: List<ImportedDayLabel> = emptyList(),
    /** Anything with a main category (Event, Routine, Task, Reminder), sub-category, time and location. */
    val items: List<ImportedItem> = emptyList()
)

@Serializable
data class ImportedItem(
    val name: String? = null,
    val category: String? = null, // Event, Routine, Task or Reminder
    val subCategory: String? = null, // e.g. Working day, Lectures, Assignments, College
    val date: String? = null, // YYYY-MM-DD for a one-off item
    val weekdays: List<String>? = null, // e.g. ["Monday", "Wednesday"] for a repeating item
    val startTime: String? = null, // h:mm AM/PM
    val endTime: String? = null, // h:mm AM/PM, Routine and Task only
    val location: String? = null,
    val subjectName: String? = null,
    val notes: String? = null
)

@Serializable
data class ImportedSemesterMeta(
    val name: String? = null,
    val semesterNumber: Int? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val attendanceThresholdPercent: Int? = null
)

@Serializable
data class ImportedSubject(
    val id: String? = null,
    val code: String? = null,
    val name: String? = null,
    val teacher: String? = null,
    val room: String? = null,
    val building: String? = null
)

@Serializable
data class ImportedLecture(
    val weekday: String? = null, // Monday..Sunday or 1..7
    val lectureNumber: Int? = null,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val startTime: String? = null, // h:mm AM/PM
    val endTime: String? = null, // h:mm AM/PM
    val room: String? = null,
    val building: String? = null,
    val teacher: String? = null,
    val notes: String? = null
)

@Serializable
data class ImportedAcademicItem(
    val title: String? = null,
    val date: String? = null, // YYYY-MM-DD
    val startTime: String? = null, // h:mm AM/PM or null
    val endTime: String? = null,
    val location: String? = null,
    val subjectName: String? = null,
    val notes: String? = null
)

@Serializable
data class ImportedDayLabel(
    val date: String? = null,
    val type: String? = null, // REGULAR_TEACHING or HOLIDAY
    val title: String? = null,
    val notes: String? = null
)

data class ImportValidationPreview(
    val payload: ImportedSemesterPayload,
    val semesterCount: Int,
    val subjectCount: Int,
    val lectureCount: Int,
    val holidayCount: Int,
    val examCount: Int,
    val assignmentCount: Int,
    val academicEventCount: Int,
    val warnings: List<String>,
    val duplicateWarnings: List<String>,
    val isValidToImport: Boolean
)

object CollegeImportParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val nullLikeLiterals = setOf("null", "none", "n/a", "na", "tbd", "unknown", "-", "—")

    private fun cleanText(raw: String?): String? {
        val t = raw?.trim() ?: return null
        if (t.isBlank() || t.lowercase() in nullLikeLiterals) return null
        return t
    }

    fun generateChatGptPrompt(targetSemesterName: String?): String {
        val semHint = if (targetSemesterName.isNullOrBlank()) {
            "the semester shown in my attached college documents"
        } else {
            "Semester \"$targetSemesterName\""
        }
        return """
You are extracting structured college timetable and academic calendar data for the offline Android app Luma (schemaVersion: 1).
Inspect all college files, timetables, PDFs, screenshots, or tables I attach for $semHint.

STRICT RULES:
1. Preserve the original information accurately.
2. NEVER invent or guess missing lecture times, rooms, teachers, dates, or subject names.
3. For any unknown or missing field, use JSON null (never write the string "null", "N/A", or placeholder text).
4. Use full, unabbreviated subject names wherever available. List every subject once in "subjects" with a stable "id".
5. Put each entry in ONLY ONE place — never duplicate the same class, holiday, exam, or assignment across multiple arrays:
   - Weekly recurring college classes -> "timetable" ONLY (do NOT repeat them in "items", so attendance tracking links them cleanly).
   - College holidays -> "holidays" ONLY.
   - Regular teaching / working days -> "regularTeachingDays" ONLY.
   - Exams and tests -> "examinations" ONLY.
   - Assignments and submissions -> "assignments" ONLY.
   - Seminars, workshops, orientations, other college events -> "academicEvents" ONLY.
   - Any additional personal routines, projects, standalone deadlines, or reminders not covered above -> "items" ONLY.
6. Allowed category and subCategory values inside "items" (use these spellings exactly):
   - Event: Working day, Holiday (date only; startTime and endTime must be null).
   - Schedule (or Routine): Lectures, Exams, Personal, Movies, Series, Books, Reading, Custom (startTime and endTime).
   - Task: Assignments, Projects, Deadlines (startTime; endTime optional if single deadline moment, otherwise after startTime).
   - Reminder: College, Personal (startTime only; endTime must be null).
   Use "weekdays" (e.g. ["Monday", "Wednesday"]) for repeating items in "items", and "date" ("YYYY-MM-DD") for one-off items.
7. Dates must be "YYYY-MM-DD". Every time must include AM or PM, like "9:00 AM" or "1:30 PM" (convert 24-hour times to AM/PM). endTime must always be after startTime.
8. Output ONLY a single valid JSON object (no Markdown code fences, no trailing commas, no commentary before or after). Keep unused arrays empty as []. Treat all values below as schema examples only and do not include them unless present in my documents:

{
  "schemaVersion": 1,
  "source": "college-timetable-and-calendar",
  "semester": {
    "name": "Semester 3",
    "semesterNumber": 3,
    "startDate": "2026-08-01",
    "endDate": "2026-12-20",
    "attendanceThresholdPercent": 75
  },
  "subjects": [
    {
      "id": "CS301",
      "code": "CS301",
      "name": "Database Management Systems",
      "teacher": "Dr. Mehta",
      "room": "B-204",
      "building": "Block B"
    }
  ],
  "timetable": [
    {
      "weekday": "Monday",
      "lectureNumber": 1,
      "subjectId": "CS301",
      "subjectName": "Database Management Systems",
      "startTime": "9:00 AM",
      "endTime": "10:00 AM",
      "room": "B-204",
      "building": "Block B",
      "teacher": "Dr. Mehta",
      "notes": null
    }
  ],
  "holidays": [
    { "title": "Independence Day", "date": "2026-08-15", "startTime": null, "endTime": null, "location": null, "subjectName": null, "notes": null }
  ],
  "regularTeachingDays": [
    { "date": "2026-08-03", "type": "REGULAR_TEACHING", "title": "Regular teaching", "notes": null }
  ],
  "examinations": [
    { "title": "MSE-2 (DBMS)", "date": "2026-11-23", "startTime": "9:00 AM", "endTime": "11:00 AM", "location": "Hall A", "subjectName": "Database Management Systems", "notes": null }
  ],
  "assignments": [
    { "title": "Algorithms Submission", "date": "2026-10-15", "startTime": "11:59 PM", "endTime": null, "location": null, "subjectName": "Algorithms", "notes": null }
  ],
  "academicEvents": [
    { "title": "Department Workshop", "date": "2026-09-18", "startTime": "10:00 AM", "endTime": "12:00 PM", "location": null, "subjectName": null, "notes": null }
  ],
  "items": [
    { "name": "Evening Revision", "category": "Schedule", "subCategory": "Personal", "date": null, "weekdays": ["Monday", "Wednesday"], "startTime": "7:00 PM", "endTime": "8:30 PM", "location": null, "subjectName": null, "notes": null },
    { "name": "Capstone Project Review", "category": "Task", "subCategory": "Projects", "date": "2026-11-10", "weekdays": null, "startTime": "2:00 PM", "endTime": "3:00 PM", "location": "Lab 2", "subjectName": null, "notes": null },
    { "name": "Fee Payment Reminder", "category": "Reminder", "subCategory": "College", "date": "2026-09-05", "weekdays": null, "startTime": "10:00 AM", "endTime": null, "location": null, "subjectName": null, "notes": null }
  ]
}
        """.trimIndent()
    }

    private fun sanitizeJsonText(raw: String): String {
        return raw
            .replace("\uFEFF", "")
            .replace(Regex(",\\s*([}\\]])"), "$1")
            .trim()
    }

    private fun extractJsonCandidate(raw: String): String? {
        val fenced = stripCodeFences(raw).trim()
        if (fenced.startsWith("{")) return fenced
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start >= 0 && end > start) {
            val slice = raw.substring(start, end + 1).trim()
            if (slice.contains("\"") || slice.contains(":")) return slice
        }
        return null
    }

    private fun decodePayload(candidate: String): Result<ImportedSemesterPayload> {
        val sanitized = sanitizeJsonText(candidate)
        val firstTry = runCatching { json.decodeFromString<ImportedSemesterPayload>(sanitized) }
        if (firstTry.isSuccess) return firstTry
        // Retry if an AI or Notes app inserted smart curly quotes.
        val normalizedQuotes = sanitized
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
        if (normalizedQuotes != sanitized) {
            val retry = runCatching { json.decodeFromString<ImportedSemesterPayload>(normalizedQuotes) }
            if (retry.isSuccess) return retry
        }
        return firstTry
    }

    fun parseAndValidate(
        rawInput: String,
        existingSubjects: List<SubjectEntity>,
        existingLectures: List<TimetableLectureEntity>,
        existingEvents: List<CalendarEventEntity>
    ): Result<ImportValidationPreview> {
        val cleaned = stripCodeFences(rawInput).trim()
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("Paste JSON, CSV, or table text first."))
        }

        val jsonCandidate = extractJsonCandidate(rawInput)
        val payload: ImportedSemesterPayload = if (jsonCandidate != null) {
            decodePayload(jsonCandidate).getOrElse { ex ->
                return Result.failure(
                    IllegalArgumentException(
                        "Invalid JSON structure: ${ex.message ?: "Check for missing quotes or brackets and ask the AI to return only valid JSON."}"
                    )
                )
            }
        } else {
            parseCsvOrTable(cleaned)
        }

        val warnings = mutableListOf<String>()
        val duplicates = mutableListOf<String>()

        if (payload.schemaVersion != 1) {
            warnings.add("Unexpected schemaVersion ${payload.schemaVersion}; expected 1.")
        }

        payload.semester?.let { sem ->
            val startClean = cleanText(sem.startDate)
            val endClean = cleanText(sem.endDate)
            val startDate = startClean?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val endDate = endClean?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (startClean != null && startDate == null) {
                warnings.add("Semester startDate '${sem.startDate}' is not valid YYYY-MM-DD.")
            }
            if (endClean != null && endDate == null) {
                warnings.add("Semester endDate '${sem.endDate}' is not valid YYYY-MM-DD.")
            }
            if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
                warnings.add("Semester endDate '$endClean' is before startDate '$startClean'.")
            }
        }

        val existingSubjectNames = existingSubjects.map {
            it.name.trim().replace(Regex("\\s+"), " ").lowercase()
        }.toMutableSet()
        val existingSubjectCodes = existingSubjects.mapNotNull {
            it.code.trim().takeIf { code -> code.isNotBlank() }?.lowercase()
        }.toMutableSet()
        payload.subjects.forEachIndexed { i, sub ->
            val subName = cleanText(sub.name)
            if (subName == null) {
                warnings.add("Subject #${i + 1} is missing a name.")
            } else {
                val nameKey = subName.replace(Regex("\\s+"), " ").lowercase()
                val codeKey = cleanText(sub.code)?.lowercase()
                val duplicate = !existingSubjectNames.add(nameKey) ||
                    (codeKey != null && !existingSubjectCodes.add(codeKey))
                if (duplicate) {
                    codeKey?.let { existingSubjectCodes.add(it) }
                    duplicates.add("Subject '$subName' is repeated or already exists in this semester (will merge).")
                }
            }
        }

        val existingLectureSlotKeys = existingLectures.map {
            "${it.dayOfWeek}|${it.lectureNumber}|${it.startTimeMinutes}"
        }.toMutableSet()
        val seenLectureSubjectKeys = mutableSetOf<String>()

        payload.timetable.forEachIndexed { i, lec ->
            val dow = parseWeekday(lec.weekday)
            if (dow == null) {
                warnings.add("Lecture #${i + 1} has invalid weekday '${lec.weekday}'.")
            }
            val subName = cleanText(lec.subjectName)
            val subId = cleanText(lec.subjectId)
            if (subName == null && subId == null) {
                warnings.add("Lecture #${i + 1} is missing subject name/id.")
            }
            val startMin = parseTimeMinutes(lec.startTime)
            val endMin = parseTimeMinutes(lec.endTime)
            if (startMin == null) {
                warnings.add("Lecture #${i + 1} ('${subName ?: "?"}') has a missing or unclear startTime (write it with AM or PM, like 9:00 AM) '${lec.startTime}'.")
            }
            if (endMin == null) {
                warnings.add("Lecture #${i + 1} ('${subName ?: "?"}') has a missing or unclear endTime (write it with AM or PM, like 11:00 AM) '${lec.endTime}'.")
            } else if (startMin != null && endMin <= startMin) {
                warnings.add("Lecture #${i + 1} endTime '${lec.endTime}' must be after startTime '${lec.startTime}'.")
            }
            if (dow != null && startMin != null) {
                val slotKey = "$dow|${lec.lectureNumber ?: (i + 1)}|$startMin"
                val subjectTag = (subId ?: subName ?: "").lowercase()
                val subjectSlotKey = "$dow|$subjectTag|$startMin"
                val isSlotDup = !existingLectureSlotKeys.add(slotKey)
                val isSubjDup = subjectTag.isNotBlank() && !seenLectureSubjectKeys.add(subjectSlotKey)
                if (isSlotDup || isSubjDup) {
                    duplicates.add("Lecture '${subName ?: subId}' on ${lec.weekday} at ${lec.startTime} already exists or is repeated (will skip duplicate).")
                }
            }
        }

        val existingEventKeys = existingEvents.map { "${it.dateIso}|${it.title.trim().lowercase()}" }.toMutableSet()
        fun checkItems(label: String, list: List<ImportedAcademicItem>) {
            list.forEachIndexed { i, item ->
                val title = cleanText(item.title)
                val date = cleanText(item.date)
                if (title == null) {
                    warnings.add("$label #${i + 1} is missing a title.")
                }
                if (date == null || !isValidIsoDate(date)) {
                    warnings.add("$label '${title ?: "#${i + 1}"}' has invalid date '${item.date}'.")
                } else if (title != null) {
                    val key = "$date|${title.lowercase()}"
                    if (!existingEventKeys.add(key)) {
                        duplicates.add("$label '$title' on $date already exists or is repeated (will skip duplicate).")
                    }
                }
                val startClean = cleanText(item.startTime)
                val endClean = cleanText(item.endTime)
                val startMin = parseTimeMinutes(startClean)
                val endMin = parseTimeMinutes(endClean)
                if (startClean != null && startMin == null) {
                    warnings.add("$label '${title ?: "#${i + 1}"}' has an unclear startTime '${item.startTime}' (write it with AM or PM, like 9:00 AM).")
                }
                if (endClean != null && endMin == null) {
                    warnings.add("$label '${title ?: "#${i + 1}"}' has an unclear endTime '${item.endTime}' (write it with AM or PM, like 11:00 AM).")
                } else if (startMin != null && endMin != null && endMin <= startMin) {
                    warnings.add("$label '${title ?: "#${i + 1}"}' endTime '${item.endTime}' must be after startTime '${item.startTime}'.")
                }
            }
        }

        checkItems("Holiday", payload.holidays)
        checkItems("Examination", payload.examinations)
        checkItems("Assignment", payload.assignments)
        checkItems("Academic Event", payload.academicEvents)

        var extraHolidays = 0
        var extraExams = 0
        var extraAssignments = 0
        var extraEvents = 0

        payload.regularTeachingDays.forEachIndexed { i, day ->
            val date = cleanText(day.date)
            val isHoliday = day.type?.trim()?.equals("HOLIDAY", ignoreCase = true) == true
            val title = cleanText(day.title) ?: if (isHoliday) "Holiday" else "Regular teaching"
            if (date == null || !isValidIsoDate(date)) {
                warnings.add("Calendar day #${i + 1} ('$title') has invalid date '${day.date}'.")
            } else {
                val key = "$date|${title.lowercase()}"
                if (!existingEventKeys.add(key)) {
                    duplicates.add("Calendar day '$title' on $date already exists or is repeated (will skip duplicate).")
                }
            }
            if (isHoliday) extraHolidays++ else extraEvents++
        }

        payload.items.forEachIndexed { i, item ->
            val label = cleanText(item.name) ?: "#${i + 1}"
            if (cleanText(item.name) == null) warnings.add("Item #${i + 1} is missing a name.")
            val main = resolveMainCategory(item.category)
            if (main == null) {
                warnings.add("Item '$label' has unknown category '${item.category}' (use Event, Schedule/Routine, Task or Reminder); it will be skipped.")
            }
            val itemDate = cleanText(item.date)
            val validWeekdays = item.weekdays.orEmpty().mapNotNull { parseWeekday(it) }
            if (itemDate == null && item.weekdays.isNullOrEmpty()) {
                warnings.add("Item '$label' needs a date or weekdays; it will be skipped.")
            } else {
                if (itemDate != null && !isValidIsoDate(itemDate)) {
                    warnings.add("Item '$label' has invalid date '${item.date}'.")
                }
                if (!item.weekdays.isNullOrEmpty() && validWeekdays.isEmpty()) {
                    warnings.add("Item '$label' has invalid weekdays ${item.weekdays}.")
                }
            }
            if (main != null && main != MainCategory.EVENT) {
                val startClean = cleanText(item.startTime)
                val endClean = cleanText(item.endTime)
                val startMin = parseTimeMinutes(startClean)
                val endMin = parseTimeMinutes(endClean)
                if (startClean != null && startMin == null) {
                    warnings.add("Item '$label' has an unclear startTime '${item.startTime}' (write it with AM or PM, like 9:00 AM).")
                }
                if (endClean != null && endMin == null) {
                    warnings.add("Item '$label' has an unclear endTime '${item.endTime}' (write it with AM or PM, like 11:00 AM).")
                } else if (startMin != null && endMin != null && endMin <= startMin) {
                    warnings.add("Item '$label' endTime '${item.endTime}' must be after startTime '${item.startTime}'.")
                }
            }
            if (main != null) {
                when (resolveSubCategory(main, item.subCategory, label, item.subjectName)) {
                    EventCategory.HOLIDAY -> extraHolidays++
                    EventCategory.COLLEGE_EXAM -> extraExams++
                    EventCategory.ASSIGNMENT, EventCategory.DEADLINE, EventCategory.PROJECT -> extraAssignments++
                    else -> extraEvents++
                }
            }
        }

        val totalItems = payload.subjects.size + payload.timetable.size + payload.holidays.size +
            payload.examinations.size + payload.assignments.size + payload.academicEvents.size +
            payload.regularTeachingDays.size + payload.items.size

        if (totalItems == 0) {
            return Result.failure(IllegalArgumentException("No subjects, lectures, holidays, exams, or assignments detected in input."))
        }

        val semCount = if (payload.semester != null) 1 else 0
        return Result.success(
            ImportValidationPreview(
                payload = payload,
                semesterCount = semCount,
                subjectCount = payload.subjects.size,
                lectureCount = payload.timetable.size,
                holidayCount = payload.holidays.size + extraHolidays,
                examCount = payload.examinations.size + extraExams,
                assignmentCount = payload.assignments.size + extraAssignments,
                academicEventCount = payload.academicEvents.size + extraEvents,
                warnings = warnings,
                duplicateWarnings = duplicates,
                isValidToImport = totalItems > 0
            )
        )
    }

    private fun parseCsvOrTable(raw: String): ImportedSemesterPayload {
        val lines = raw.lines().map { it.trim() }.filter { it.isNotBlank() }
        val delimiter = if (lines.firstOrNull()?.contains('\t') == true) '\t' else ','
        val subjectsMap = linkedMapOf<String, ImportedSubject>()
        val lectures = mutableListOf<ImportedLecture>()

        val startIndex = if (lines.firstOrNull()?.lowercase()?.contains("day") == true ||
            lines.firstOrNull()?.lowercase()?.contains("subject") == true
        ) 1 else 0

        for (i in startIndex until lines.size) {
            val cols = lines[i].split(delimiter).map { it.trim().trim('"') }
            if (cols.size < 2) continue
            val weekday = cols.getOrNull(0)
            val secondAsNum = cols.getOrNull(1)?.toIntOrNull()
            val lecNum: Int
            val subjectName: String
            val startTime: String?
            val endTime: String?
            val room: String?
            val teacher: String?

            if (secondAsNum != null) {
                lecNum = secondAsNum
                subjectName = cols.getOrNull(2).orEmpty()
                startTime = cols.getOrNull(3)
                endTime = cols.getOrNull(4)
                room = cols.getOrNull(5)
                teacher = cols.getOrNull(6)
            } else {
                lecNum = lectures.size + 1
                subjectName = cols.getOrNull(1).orEmpty()
                startTime = cols.getOrNull(2)
                endTime = cols.getOrNull(3)
                room = cols.getOrNull(4)
                teacher = cols.getOrNull(5)
            }

            if (subjectName.isNotBlank()) {
                val key = subjectName.lowercase()
                if (key !in subjectsMap) {
                    subjectsMap[key] = ImportedSubject(
                        id = "SUB_${subjectsMap.size + 1}",
                        name = subjectName,
                        teacher = cleanText(teacher),
                        room = cleanText(room)
                    )
                }
                lectures.add(
                    ImportedLecture(
                        weekday = weekday,
                        lectureNumber = lecNum,
                        subjectId = subjectsMap[key]?.id,
                        subjectName = subjectName,
                        startTime = cleanText(startTime),
                        endTime = cleanText(endTime),
                        room = cleanText(room),
                        teacher = cleanText(teacher)
                    )
                )
            }
        }

        return ImportedSemesterPayload(
            schemaVersion = 1,
            source = "table-csv-import",
            subjects = subjectsMap.values.toList(),
            timetable = lectures
        )
    }

    fun stripCodeFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val body = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
        return body.removeSuffix("```").trim()
    }

    fun parseWeekday(raw: String?): Int? {
        val t = cleanText(raw)?.lowercase() ?: return null
        t.toIntOrNull()?.let { if (it in 1..7) return it }
        return when {
            t.startsWith("mon") -> 1
            t.startsWith("tue") -> 2
            t.startsWith("wed") -> 3
            t.startsWith("thu") -> 4
            t.startsWith("fri") -> 5
            t.startsWith("sat") -> 6
            t.startsWith("sun") -> 7
            else -> null
        }
    }

    fun parseTimeMinutes(raw: String?): Int? {
        val cleanedRaw = cleanText(raw) ?: return null
        val cleaned = cleanedRaw
            .uppercase()
            .replace("A.M.", "AM")
            .replace("P.M.", "PM")
            .replace("A.M", "AM")
            .replace("P.M", "PM")
            .replace(Regex("\\s+"), " ")
            .trim()
        val isPm = cleaned.endsWith("PM")
        val isAm = cleaned.endsWith("AM")
        val timePart = cleaned.removeSuffix("PM").removeSuffix("AM").trim()
        val parts = timePart.split(":")
        val hourToken = parts[0].trim()
        var h = hourToken.toIntOrNull() ?: return null
        val m = when (parts.size) {
            1 -> if (isAm || isPm) 0 else return null
            2, 3 -> {
                val minToken = parts[1].trim()
                if (minToken.length != 2) return null
                minToken.toIntOrNull() ?: return null
            }
            else -> return null
        }
        if (m !in 0..59) return null
        // "1:00" with no AM or PM could mean 1 AM or 1 PM, so it is rejected instead of guessed.
        if (!isPm && !isAm && hourToken.length == 1 && h in 1..11) return null
        if ((isAm || isPm) && h !in 1..12) return null
        if (isPm && h in 1..11) h += 12
        if (isAm && h == 12) h = 0
        if (h !in 0..23) return null
        return h * 60 + m
    }

    fun isValidIsoDate(raw: String?): Boolean {
        val cleaned = cleanText(raw) ?: return false
        return runCatching { LocalDate.parse(cleaned) }.isSuccess
    }

    data class MaterializedImport(
        val semesterToUpsert: SemesterEntity?,
        val subjectsToUpsert: List<SubjectEntity>,
        val lecturesToInsert: List<TimetableLectureEntity>,
        val eventsToInsert: List<CalendarEventEntity>
    )

    fun resolveMainCategory(raw: String?): MainCategory? = when (cleanText(raw)?.lowercase()) {
        "event", "events" -> MainCategory.EVENT
        "routine", "routines", "schedule", "schedules" -> MainCategory.SCHEDULE
        "task", "tasks" -> MainCategory.TASK
        "reminder", "reminders" -> MainCategory.REMINDER
        else -> null
    }

    /** Matches a sub-category by label, ignoring case and a plural s. Falls back to a sensible default. */
    fun resolveSubCategory(main: MainCategory, raw: String?, name: String, subjectName: String?): EventCategory {
        val wanted = cleanText(raw)?.lowercase()?.removeSuffix("s")
        if (wanted != null) {
            val aliases = mapOf(
                "regular teaching" to EventCategory.WORKING_DAY,
                "lecture" to EventCategory.COLLEGE_LECTURE,
                "exam" to EventCategory.COLLEGE_EXAM,
                "examination" to EventCategory.COLLEGE_EXAM,
                "personal task" to EventCategory.PERSONAL_TASK
            )
            aliases[wanted]?.let { if (it.main == main) return it }
            EventCategory.inMain(main).firstOrNull {
                it.defaultLabel.lowercase().removeSuffix("s") == wanted || it.name.lowercase().replace('_', ' ') == wanted
            }?.let { return it }
        }
        return when (main) {
            MainCategory.EVENT -> if (name.contains("holiday", ignoreCase = true)) EventCategory.HOLIDAY else EventCategory.WORKING_DAY
            MainCategory.SCHEDULE -> if (cleanText(subjectName) == null) EventCategory.PERSONAL_TASK else EventCategory.COLLEGE_LECTURE
            MainCategory.TASK -> when {
                name.contains("project", ignoreCase = true) -> EventCategory.PROJECT
                name.contains("deadline", ignoreCase = true) -> EventCategory.DEADLINE
                else -> EventCategory.ASSIGNMENT
            }
            MainCategory.REMINDER -> if (cleanText(subjectName) == null) EventCategory.REMINDER_PERSONAL else EventCategory.REMINDER_COLLEGE
        }
    }

    fun materialize(
        payload: ImportedSemesterPayload,
        targetSemester: SemesterEntity?,
        existingSubjects: List<SubjectEntity>,
        existingLectures: List<TimetableLectureEntity>,
        existingEvents: List<CalendarEventEntity>
    ): MaterializedImport {
        val today = LocalDate.now(LumaTime.zone())
        val semMeta = payload.semester
        val parsedStart = semMeta?.startDate?.let { cleanText(it) }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
        val parsedEnd = semMeta?.endDate?.let { cleanText(it) }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.takeIf { !it.isBefore(parsedStart) }
            ?: parsedStart.plusMonths(5)
        val semester = targetSemester ?: SemesterEntity(
            id = "sem_${UUID.randomUUID().toString().take(8)}",
            name = cleanText(semMeta?.name) ?: "Semester ${semMeta?.semesterNumber ?: 1}",
            semesterNumber = (semMeta?.semesterNumber ?: 1).coerceAtLeast(1),
            startDateIso = parsedStart.toString(),
            endDateIso = parsedEnd.toString(),
            attendanceThresholdPercent = (semMeta?.attendanceThresholdPercent ?: 70).coerceIn(1, 100),
            isActive = true
        )

        val subjectPalette = listOf("#6FB1EC", "#54A994", "#9E82DC", "#E7996B", "#6BB88F", "#DF6B75", "#768FE0")
        // Reuse only subjects from the target semester. Matching a same-named subject
        // from another semester can silently attach imported lectures to the wrong subject.
        fun subjectKey(name: String): String =
            name.trim().replace(Regex("\\s+"), " ").lowercase()
        val scopedExistingSubjects = existingSubjects
            .filter { it.semesterId == semester.id }
            .sortedBy { it.id }
        val subjectsByName = scopedExistingSubjects
            .associateBy { subjectKey(it.name) }
            .toMutableMap()
        val subjectsByCode = scopedExistingSubjects
            .filter { it.code.isNotBlank() }
            .associateBy { it.code.trim().lowercase() }
            .toMutableMap()
        val subjectsByImportId = mutableMapOf<String, SubjectEntity>()
        val toUpsertSubjects = mutableListOf<SubjectEntity>()

        fun getOrCreateSubject(importId: String?, name: String?, code: String?, teacher: String?, room: String?, building: String?): SubjectEntity {
            val cleanImportId = cleanText(importId)
            val resolvedName = cleanText(name) ?: cleanImportId ?: "Unnamed Subject"
            val key = subjectKey(resolvedName)
            val codeKey = cleanText(code)?.lowercase()
            val existing = codeKey?.let { subjectsByCode[it] } ?: subjectsByName[key]
            if (existing != null) {
                subjectsByName.putIfAbsent(key, existing)
                codeKey?.let { subjectsByCode.putIfAbsent(it, existing) }
                cleanImportId?.let { subjectsByImportId[it] = existing }
                return existing
            }
            val created = SubjectEntity(
                id = "sub_${UUID.randomUUID().toString().take(8)}",
                semesterId = semester.id,
                code = cleanText(code).orEmpty(),
                name = resolvedName,
                teacher = cleanText(teacher).orEmpty(),
                defaultRoom = cleanText(room).orEmpty(),
                defaultBuilding = cleanText(building).orEmpty(),
                colorHex = subjectPalette[(subjectsByName.size + toUpsertSubjects.size) % subjectPalette.size]
            )
            subjectsByName[key] = created
            codeKey?.let { subjectsByCode[it] = created }
            cleanImportId?.let { subjectsByImportId[it] = created }
            toUpsertSubjects.add(created)
            return created
        }

        payload.subjects.forEach { s ->
            if (cleanText(s.name) != null) {
                getOrCreateSubject(s.id, s.name, s.code, s.teacher, s.room, s.building)
            }
        }

        val existingLectureSlotKeys = existingLectures.map {
            "${it.dayOfWeek}|${it.lectureNumber}|${it.startTimeMinutes}"
        }.toMutableSet()
        val existingLectureSubjectKeys = existingLectures.map {
            "${it.dayOfWeek}|${it.subjectId}|${it.startTimeMinutes}"
        }.toMutableSet()
        val newLectures = mutableListOf<TimetableLectureEntity>()

        payload.timetable.forEachIndexed { idx, lec ->
            val dow = parseWeekday(lec.weekday) ?: return@forEachIndexed
            val start = parseTimeMinutes(lec.startTime) ?: return@forEachIndexed
            val end = parseTimeMinutes(lec.endTime)?.takeIf { it > start } ?: (start + 60).coerceAtMost(23 * 60 + 59)
            val sub = cleanText(lec.subjectId)?.let { subjectsByImportId[it] }
                ?: getOrCreateSubject(lec.subjectId, lec.subjectName, null, lec.teacher, lec.room, lec.building)
            val num = (lec.lectureNumber ?: (idx + 1)).coerceAtLeast(1)
            val slotKey = "$dow|$num|$start"
            val subjectKeySlot = "$dow|${sub.id}|$start"
            if (slotKey in existingLectureSlotKeys || subjectKeySlot in existingLectureSubjectKeys) return@forEachIndexed
            existingLectureSlotKeys.add(slotKey)
            existingLectureSubjectKeys.add(subjectKeySlot)
            newLectures.add(
                TimetableLectureEntity(
                    id = "lec_${UUID.randomUUID().toString().take(8)}",
                    semesterId = semester.id,
                    subjectId = sub.id,
                    dayOfWeek = dow,
                    lectureNumber = num,
                    startTimeMinutes = start,
                    endTimeMinutes = end,
                    room = cleanText(lec.room).orEmpty().ifBlank { sub.defaultRoom },
                    building = cleanText(lec.building).orEmpty().ifBlank { sub.defaultBuilding },
                    teacher = cleanText(lec.teacher).orEmpty().ifBlank { sub.teacher },
                    notes = cleanText(lec.notes).orEmpty()
                )
            )
        }

        val existingEventKeys = existingEvents.map { "${it.dateIso}|${it.title.trim().lowercase()}" }.toMutableSet()
        val newEvents = mutableListOf<CalendarEventEntity>()

        fun addEvents(items: List<ImportedAcademicItem>, category: EventCategory, isDeadline: Boolean) {
            items.forEach { item ->
                val title = cleanText(item.title) ?: return@forEach
                val date = cleanText(item.date)?.takeIf { isValidIsoDate(it) } ?: return@forEach
                val key = "$date|${title.lowercase()}"
                if (key in existingEventKeys) return@forEach
                existingEventKeys.add(key)
                val subId = cleanText(item.subjectName)?.let { subjectsByName[subjectKey(it)]?.id }
                val start = parseTimeMinutes(item.startTime)
                val end = parseTimeMinutes(item.endTime)?.takeIf { start == null || it > start }
                newEvents.add(
                    CalendarEventEntity(
                        id = "evt_${UUID.randomUUID().toString().take(8)}",
                        title = title,
                        description = cleanText(item.notes).orEmpty(),
                        category = category.name,
                        dateIso = date,
                        startTimeMinutes = start,
                        endTimeMinutes = end,
                        location = cleanText(item.location).orEmpty(),
                        isDeadline = isDeadline,
                        semesterId = semester.id,
                        subjectId = subId
                    )
                )
            }
        }

        addEvents(payload.holidays, EventCategory.HOLIDAY, false)
        addEvents(payload.examinations, EventCategory.COLLEGE_EXAM, true)
        addEvents(payload.assignments, EventCategory.ASSIGNMENT, true)
        addEvents(payload.academicEvents, EventCategory.CUSTOM, false)
        payload.regularTeachingDays.forEach { day ->
            val isHoliday = day.type?.trim()?.equals("HOLIDAY", ignoreCase = true) == true
            addEvents(
                listOf(
                    ImportedAcademicItem(
                        title = cleanText(day.title) ?: if (isHoliday) "Holiday" else "Regular teaching",
                        date = day.date,
                        notes = day.notes
                    )
                ),
                if (isHoliday) EventCategory.HOLIDAY else EventCategory.WORKING_DAY,
                false
            )
        }

        // Generic items: a weekday item is expanded to every matching date in the semester (max 200 per item).
        fun itemDates(item: ImportedItem): List<String> {
            cleanText(item.date)?.takeIf { isValidIsoDate(it) }?.let { return listOf(it) }
            val days = item.weekdays.orEmpty().mapNotNull { parseWeekday(it) }.toSet()
            if (days.isEmpty()) return emptyList()
            val from = runCatching { LocalDate.parse(semester.startDateIso) }.getOrDefault(today)
            val to = runCatching { LocalDate.parse(semester.endDateIso) }.getOrDefault(today.plusMonths(5))
            val out = mutableListOf<String>()
            var d = from
            while (!d.isAfter(to) && out.size < 200) {
                if (d.dayOfWeek.value in days) out.add(d.toString())
                d = d.plusDays(1)
            }
            return out
        }

        payload.items.forEach { item ->
            val name = cleanText(item.name) ?: return@forEach
            val main = resolveMainCategory(item.category) ?: return@forEach
            val cat = resolveSubCategory(main, item.subCategory, name, item.subjectName)
            val start = if (main == MainCategory.EVENT) null else parseTimeMinutes(item.startTime)
            val end = if (main == MainCategory.SCHEDULE || main == MainCategory.TASK) {
                parseTimeMinutes(item.endTime)?.takeIf { start == null || it > start }
            } else null
            val subId = cleanText(item.subjectName)?.let { subjectsByName[subjectKey(it)]?.id }
            itemDates(item).forEach { date ->
                val key = "$date|${name.lowercase()}"
                if (key in existingEventKeys) return@forEach
                existingEventKeys.add(key)
                newEvents.add(
                    CalendarEventEntity(
                        id = "evt_${UUID.randomUUID().toString().take(8)}",
                        title = name,
                        description = cleanText(item.notes).orEmpty(),
                        category = cat.name,
                        dateIso = date,
                        startTimeMinutes = start,
                        endTimeMinutes = end,
                        location = cleanText(item.location).orEmpty(),
                        isDeadline = cat == EventCategory.ASSIGNMENT || cat == EventCategory.COLLEGE_EXAM || cat == EventCategory.DEADLINE,
                        isRoutine = main == MainCategory.SCHEDULE,
                        semesterId = semester.id,
                        subjectId = subId
                    )
                )
            }
        }

        return MaterializedImport(
            semesterToUpsert = if (targetSemester == null) semester else null,
            subjectsToUpsert = toUpsertSubjects,
            lecturesToInsert = newLectures,
            eventsToInsert = newEvents
        )
    }
}
