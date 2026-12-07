package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.SeriesEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.domain.CollegeImportParser
import io.github.impostor343.luma.domain.ExamMood
import io.github.impostor343.luma.ui.screens.reviews.buildAiMediaPrompt
import io.github.impostor343.luma.ui.screens.reviews.buildAiMoviePrompt
import io.github.impostor343.luma.ui.screens.reviews.parseMediaImport
import io.github.impostor343.luma.ui.screens.reviews.parseMovieImport
import io.github.impostor343.luma.ui.screens.reviews.parseTenPointRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiImportHardeningTest {

    @Test
    fun `college import extracts JSON wrapped in prose and trailing commas`() {
        val messyAiReply = """
            Sure! Here is your extracted Luma college JSON:
            ```json
            {
              "schemaVersion": 1,
              "semester": {
                "name": "Semester 4",
                "semesterNumber": 4,
                "startDate": "2026-01-10",
                "endDate": "2026-05-20",
                "attendanceThresholdPercent": 75,
              },
              "subjects": [
                { "id": "CS401", "code": "CS401", "name": "Computer Networks", "teacher": "null", "room": "N/A" },
              ],
              "timetable": [
                { "weekday": "Monday", "lectureNumber": 1, "subjectId": "CS401", "subjectName": "Computer Networks", "startTime": "9:00 a.m.", "endTime": "10:00 A.M." },
                { "weekday": "Monday", "lectureNumber": 1, "subjectId": "CS401", "subjectName": "Computer Networks", "startTime": "9:00 AM", "endTime": "10:00 AM" },
              ],
              "regularTeachingDays": [
                { "date": "2026-01-12", "type": "REGULAR_TEACHING", "title": "Regular teaching" },
                { "date": "2026-01-26", "type": "HOLIDAY", "title": "Republic Day" },
              ],
              "items": [
                { "name": "Midterm Project", "category": "Task", "subCategory": "Projects", "date": "2026-03-10", "startTime": "2 PM", "endTime": "1 PM" },
              ],
            }
            ```
            Let me know if you need any edits!
        """.trimIndent()

        val preview = CollegeImportParser.parseAndValidate(
            rawInput = messyAiReply,
            existingSubjects = emptyList(),
            existingLectures = emptyList(),
            existingEvents = emptyList()
        ).getOrThrow()

        assertEquals(1, preview.subjectCount)
        assertEquals(2, preview.lectureCount)
        assertEquals(1, preview.holidayCount)
        assertEquals(1, preview.assignmentCount) // Midterm Project counted from items
        assertEquals(1, preview.academicEventCount) // Regular teaching day counted
        assertTrue(preview.duplicateWarnings.any { it.contains("Computer Networks") })
        assertTrue(preview.warnings.any { it.contains("endTime") })

        val materialized = CollegeImportParser.materialize(
            payload = preview.payload,
            targetSemester = SemesterEntity("sem_4", "Semester 4", 4, "2026-01-10", "2026-05-20"),
            existingSubjects = emptyList(),
            existingLectures = emptyList(),
            existingEvents = emptyList()
        )
        // Duplicate lecture is skipped; literal "null"/"N/A" cleaned to empty strings
        assertEquals(1, materialized.lecturesToInsert.size)
        assertEquals("", materialized.subjectsToUpsert.single().teacher)
        assertEquals("", materialized.subjectsToUpsert.single().defaultRoom)
        // Inverted endTime on Midterm Project is dropped instead of saved corrupted
        val projectEvent = materialized.eventsToInsert.first { it.title == "Midterm Project" }
        assertEquals(14 * 60, projectEvent.startTimeMinutes)
        assertNull(projectEvent.endTimeMinutes)
    }

    @Test
    fun `college import accepts regularTeachingDays only payload`() {
        val json = """
            {
              "schemaVersion": 1,
              "regularTeachingDays": [
                { "date": "2026-08-03", "type": "REGULAR_TEACHING", "title": "Day 1" }
              ]
            }
        """.trimIndent()
        val preview = CollegeImportParser.parseAndValidate(
            rawInput = json,
            existingSubjects = emptyList(),
            existingLectures = emptyList(),
            existingEvents = emptyList()
        ).getOrThrow()
        assertEquals(1, preview.academicEventCount)
        assertTrue(preview.isValidToImport)
    }

    @Test
    fun `ten point rating parser handles fractions commas and unrated markers`() {
        assertEquals(8.7f, parseTenPointRating("8.7"))
        assertEquals(8.7f, parseTenPointRating("8,7"))
        assertEquals(8.6f, parseTenPointRating("4.3/5"))
        assertEquals(8.7f, parseTenPointRating("87/100"))
        assertEquals(9.0f, parseTenPointRating("9 / 10"))
        assertEquals(8.5f, parseTenPointRating("8.5 out of 10"))
        assertEquals(0f, parseTenPointRating("unrated"))
        assertEquals(0f, parseTenPointRating(""))
        assertNull(parseTenPointRating("great"))
    }

    @Test
    fun `movie import handles JsonNull fields code fences trailing commas and tags array`() {
        val aiOutput = """
            Here you go:
            ```json
            {
              "version": 2,
              "movies": [
                {
                  "title": "Inception",
                  "dateIso": null,
                  "rating": "8.8/10",
                  "ratingSource": "imdb",
                  "genre": "Sci-Fi",
                  "tagsCsv": ["Mind-bending", "Thriller"],
                  "personalNotes": null,
                },
                {
                  "title": "Parasite",
                  "dateIso": "2026-05-01",
                  "rating": "4.5/5",
                  "ratingSource": "manual",
                },
                {
                  "title": "inception",
                  "rating": 9.0,
                }
              ],
              "series": null
            }
            ```
        """.trimIndent()

        val result = parseMovieImport(aiOutput, existingTitles = emptySet(), todayIso = "2026-06-15")
        assertEquals(2, result.movies.size)
        assertEquals(1, result.skipped.size)
        val inception = result.movies.first { it.title == "Inception" }
        assertEquals(8.8f, inception.rating)
        assertEquals("2026-06-15", inception.dateIso)
        assertTrue(inception.tagsCsv.contains("IMDb"))
        assertTrue(inception.tagsCsv.contains("Mind-bending"))
        val parasite = result.movies.first { it.title == "Parasite" }
        assertEquals(9.0f, parasite.rating)
        assertEquals("2026-05-01", parasite.dateIso)
    }

    @Test
    fun `media import handles JsonNull preserves existing series metadata and does not shrink seasons`() {
        val existing = SeriesEntity(
            id = "123456",
            title = "Breaking Bad",
            coverText = "BB",
            seasonEpisodesCsv = "7,13,13,13,16",
            coverUri = "file:///covers/bb.jpg",
            genre = "Crime",
            releaseYear = "2008",
            description = "Chemistry teacher"
        )
        val aiOutput = """
            ```json
            {
              "version": 2,
              "movies": null,
              "series": [
                {
                  "seriesId": "123456",
                  "title": "Breaking Bad",
                  "seasonEpisodesCsv": [7, 13],
                  "episodes": [
                    { "season": 1, "episode": 1, "rating": "9.1/10", "dateIso": null, "writtenReview": "Pilot" },
                    { "season": 1, "episode": 1, "rating": "9.1/10", "dateIso": "2026-02-01" }
                  ]
                }
              ]
            }
            ```
        """.trimIndent()

        val payload = parseMediaImport(aiOutput, listOf(existing), todayIso = "2026-06-15")
        assertEquals(1, payload.series.size)
        assertEquals("file:///covers/bb.jpg", payload.series.single().coverUri)
        assertEquals("7,13,13,13,16", payload.series.single().seasonEpisodesCsv)
        assertEquals("Crime", payload.series.single().genre)
        // Duplicate S01E01 skipped cleanly
        assertEquals(1, payload.reviews.size)
        assertEquals("123456S01E01", payload.reviews.single().episodeRef)
        assertEquals("123456", payload.reviews.single().seriesId)
        assertEquals(9.1f, payload.reviews.single().rating)
        assertEquals("2026-06-15", payload.reviews.single().dateIso)
    }

    @Test
    fun `all AI prompts enforce out-of-10 media scale and anti-error JSON rules`() {
        assertTrue(buildAiMediaPrompt().contains("0.0 to 10.0"))
        assertTrue(buildAiMediaPrompt().contains("no trailing commas"))
        assertTrue(buildAiMoviePrompt().contains("0.0 to 10.0"))
        assertTrue(buildAiMoviePrompt().contains("no trailing commas"))
        assertTrue(CollegeImportParser.generateChatGptPrompt("Semester 3").contains("no trailing commas"))
        assertTrue(CollegeImportParser.generateChatGptPrompt("Semester 3").contains("ONLY ONE place"))
    }

    @Test
    fun `exam mood ignores malformed event dates without crashing`() {
        val events = listOf(
            CalendarEventEntity(id = "e1", title = "Broken Exam", category = EventCategory.COLLEGE_EXAM.name, dateIso = "not-a-date"),
            CalendarEventEntity(id = "e2", title = "Real Exam", category = EventCategory.COLLEGE_EXAM.name, dateIso = "2026-06-20")
        )
        val info = ExamMood.evaluate(events, todayIso = "2026-06-15", nowMinute = 600)
        assertEquals(5, info.daysToNextExam)
        assertEquals(false, info.examDayActive)
    }
}
