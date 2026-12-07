package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.domain.CollegeImportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollegeImportParserTest {

    @Test
    fun `generated ChatGPT prompt contains schemaVersion 1 and strict anti-hallucination rules`() {
        val prompt = CollegeImportParser.generateChatGptPrompt("Semester 5")
        assertTrue(prompt.contains("\"schemaVersion\": 1"))
        assertTrue(prompt.contains("Semester 5"))
        assertTrue(prompt.contains("NEVER invent or guess"))
        assertTrue(prompt.contains("\"holidays\""))
        assertTrue(prompt.contains("\"examinations\""))
        assertTrue(prompt.contains("\"assignments\""))
        assertTrue(prompt.contains("\"academicEvents\""))
    }

    @Test
    fun `parses fenced JSON detects duplicates and materializes entities`() {
        val fencedJson = """
            ```json
            {
              "schemaVersion": 1,
              "source": "college-timetable-and-calendar",
              "semester": {
                "name": "Semester 5",
                "semesterNumber": 5,
                "startDate": "2026-08-01",
                "endDate": "2026-12-20",
                "attendanceThresholdPercent": 75
              },
              "subjects": [
                { "id": "CS501", "code": "CS501", "name": "Database Management Systems", "teacher": "Dr. Mehta", "room": "B-204", "building": "Block B" },
                { "id": "CS502", "code": "CS502", "name": "Operating Systems", "teacher": "Prof. Sen", "room": "B-206", "building": "Block B" }
              ],
              "timetable": [
                { "weekday": "Monday", "lectureNumber": 1, "subjectId": "CS501", "subjectName": "Database Management Systems", "startTime": "09:00", "endTime": "10:00", "room": "B-204" },
                { "weekday": "Tuesday", "lectureNumber": 2, "subjectId": "CS502", "subjectName": "Operating Systems", "startTime": "10:15", "endTime": "11:15", "room": "B-206" }
              ],
              "holidays": [
                { "title": "Diwali Break", "date": "2026-11-05" }
              ],
              "examinations": [
                { "title": "MSE-2 (DBMS)", "date": "2026-11-23", "startTime": "09:00", "endTime": "11:00", "subjectName": "Database Management Systems" }
              ],
              "assignments": [
                { "title": "ER Diagram Submission", "date": "2026-10-15", "startTime": "23:59", "subjectName": "Database Management Systems" }
              ],
              "academicEvents": [
                { "title": "Department Seminar", "date": "2026-09-18", "startTime": "14:00", "endTime": "16:00" }
              ]
            }
            ```
        """.trimIndent()

        val existingSubjects = listOf(
            SubjectEntity("sub_existing", "sem_5", "CS501", "Database Management Systems", "Dr. Mehta", "B-204", "Block B", "#6FB1EC")
        )
        val existingLectures = listOf(
            TimetableLectureEntity("lec_existing", "sem_5", "sub_existing", 1, 1, 540, 600, "B-204", "Block B", "Dr. Mehta", "")
        )
        val existingEvents = listOf(
            CalendarEventEntity(
                id = "evt_existing",
                title = "Diwali Break",
                category = EventCategory.HOLIDAY.name,
                dateIso = "2026-11-05"
            )
        )

        val previewResult = CollegeImportParser.parseAndValidate(
            rawInput = fencedJson,
            existingSubjects = existingSubjects,
            existingLectures = existingLectures,
            existingEvents = existingEvents
        )

        assertTrue(previewResult.isSuccess)
        val preview = previewResult.getOrThrow()
        assertEquals(2, preview.subjectCount)
        assertEquals(2, preview.lectureCount)
        assertEquals(1, preview.holidayCount)
        assertEquals(1, preview.examCount)
        assertEquals(1, preview.assignmentCount)
        assertEquals(1, preview.academicEventCount)
        assertTrue(preview.warnings.isEmpty())
        assertEquals(3, preview.duplicateWarnings.size)

        val materialized = CollegeImportParser.materialize(
            payload = preview.payload,
            targetSemester = SemesterEntity(
                id = "sem_5",
                name = "Semester 5",
                semesterNumber = 5,
                startDateIso = "2026-08-01",
                endDateIso = "2026-12-20"
            ),
            existingSubjects = existingSubjects,
            existingLectures = existingLectures,
            existingEvents = existingEvents
        )

        // Existing subject, lecture, and holiday are skipped; new ones are created
        assertEquals(1, materialized.subjectsToUpsert.size)
        assertEquals("Operating Systems", materialized.subjectsToUpsert.first().name)
        assertEquals(1, materialized.lecturesToInsert.size)
        assertEquals(2, materialized.lecturesToInsert.first().dayOfWeek)
        assertEquals(3, materialized.eventsToInsert.size)
        assertTrue(materialized.eventsToInsert.any { it.category == EventCategory.COLLEGE_EXAM.name && it.isDeadline })
        assertTrue(materialized.eventsToInsert.any { it.category == EventCategory.ASSIGNMENT.name && it.isDeadline })
    }

    @Test
    fun `parses CSV timetable fallback and reports invalid dates or times`() {
        val csv = """
            Day,Lecture,Subject,Start,End,Room,Teacher
            Monday,1,Data Structures,09:00,10:00,A-101,Dr. Roy
            Funday,2,Bad Entry,25:99,08:00,A-102,Dr. X
        """.trimIndent()

        val result = CollegeImportParser.parseAndValidate(
            rawInput = csv,
            existingSubjects = emptyList(),
            existingLectures = emptyList(),
            existingEvents = emptyList()
        )
        assertTrue(result.isSuccess)
        val preview = result.getOrThrow()
        assertEquals(2, preview.lectureCount)
        assertTrue(preview.warnings.any { it.contains("invalid weekday") })
        assertTrue(preview.warnings.any { it.contains("startTime") })
    }

    @Test
    fun `same named subject in another semester is not reused during import`() {
        val payload = io.github.impostor343.luma.domain.ImportedSemesterPayload(
            subjects = listOf(
                io.github.impostor343.luma.domain.ImportedSubject(id = "CS501", name = "Database Systems")
            ),
            timetable = listOf(
                io.github.impostor343.luma.domain.ImportedLecture(
                    weekday = "Monday",
                    lectureNumber = 1,
                    subjectId = "CS501",
                    subjectName = "Database Systems",
                    startTime = "09:00",
                    endTime = "10:00"
                )
            )
        )
        val otherSemesterSubject = SubjectEntity(
            id = "old_subject",
            semesterId = "semester_4",
            code = "CS401",
            name = "Database Systems"
        )
        val target = io.github.impostor343.luma.data.db.SemesterEntity(
            id = "semester_5",
            name = "Semester 5",
            semesterNumber = 5,
            startDateIso = "2026-08-01",
            endDateIso = "2026-12-20"
        )

        val result = CollegeImportParser.materialize(
            payload = payload,
            targetSemester = target,
            existingSubjects = listOf(otherSemesterSubject),
            existingLectures = emptyList(),
            existingEvents = emptyList()
        )

        assertEquals(1, result.subjectsToUpsert.size)
        assertEquals("semester_5", result.subjectsToUpsert.single().semesterId)
        assertEquals(result.subjectsToUpsert.single().id, result.lecturesToInsert.single().subjectId)
        assertTrue(result.lecturesToInsert.single().subjectId != otherSemesterSubject.id)
    }

    @Test
    fun `duplicate subject names inside one import are reported and merged`() {
        val json = """
            {
              "schemaVersion": 1,
              "subjects": [
                { "id": "A", "name": "Database Systems" },
                { "id": "B", "name": "  database   systems " }
              ]
            }
        """.trimIndent()
        val preview = CollegeImportParser.parseAndValidate(
            rawInput = json,
            existingSubjects = emptyList(),
            existingLectures = emptyList(),
            existingEvents = emptyList()
        ).getOrThrow()

        assertEquals(1, preview.duplicateWarnings.size)
    }

}
