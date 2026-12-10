package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.SubjectChapterEntity
import io.github.impostor343.luma.data.db.SubjectQuestionEntity
import io.github.impostor343.luma.domain.QuestionBankAiImportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionBankAiImportParserTest {

    private val existingCh1 = SubjectChapterEntity(
        id = "chap_1",
        subjectId = "sub_os",
        chapterNumber = 1,
        title = "Process Management"
    )

    @Test
    fun generatePrompt_includesSubjectAndExistingChapters() {
        val prompt = QuestionBankAiImportParser.generatePrompt(
            subjectName = "Operating Systems",
            subjectCode = "3140702",
            existingChapters = listOf(existingCh1)
        )
        assertTrue(prompt.contains("Operating Systems (3140702)"))
        assertTrue(prompt.contains("Chapter 1: Process Management"))
        assertTrue(prompt.contains("\"priority\""))
        assertTrue(prompt.contains("\"chapters\""))
    }

    @Test
    fun parseAndPreview_matchesExistingChaptersCreatesNewChaptersAndNormalizesPriority() {
        val rawAiOutput = """
            Here is your Question Bank JSON:
            ```json
            {
              "version": 1,
              "subject": "Operating Systems",
              "chapters": [
                {
                  "chapterNumber": 1,
                  "chapterTitle": "Process Management",
                  "questions": [
                    {
                      "question": "Explain process state diagram.",
                      "answer": "New -> Ready -> Running -> Waiting -> Terminated.",
                      "priority": "Critical",
                      "marks": "7 Marks",
                      "difficulty": "Medium",
                      "tags": ["GTU IMP", "Diagram"],
                    },
                    {
                      "question": "Already existing duplicate question",
                      "priority": "Low"
                    }
                  ]
                },
                {
                  "chapterNumber": 2,
                  "chapterTitle": "Memory Management",
                  "questions": [
                    {
                      "question": "Compare paging and segmentation.",
                      "priority": "Medium",
                      "marks": "4 Marks",
                      "difficulty": "Easy",
                      "isImportant": false
                    }
                  ]
                },
                {
                  "chapterNumber": 0,
                  "chapterTitle": "Whole Subject",
                  "questions": [
                    {
                      "question": "List common OS system calls.",
                      "priority": "Low",
                      "difficulty": "Easy"
                    }
                  ]
                }
              ]
            }
            ```
        """.trimIndent()

        val existingQ = SubjectQuestionEntity(
            id = "q_existing",
            subjectId = "sub_os",
            chapterId = existingCh1.id,
            question = "Already existing duplicate question"
        )

        val result = QuestionBankAiImportParser.parseAndPreview(
            rawInput = rawAiOutput,
            subjectId = "sub_os",
            existingChapters = listOf(existingCh1),
            existingQuestions = listOf(existingQ)
        )

        assertTrue(result.isSuccess)
        val preview = result.getOrThrow()

        // 1 existing matched (Ch 1), 1 new chapter auto-created (Ch 2), 1 duplicate skipped
        assertEquals(1, preview.matchedExistingChapterCount)
        assertEquals(1, preview.newChapters.size)
        assertEquals(2, preview.newChapters.first().chapterNumber)
        assertEquals("Memory Management", preview.newChapters.first().title)
        assertEquals(1, preview.skippedDuplicates)

        // 3 new questions inserted with exact priority distribution
        assertEquals(3, preview.questionsToInsert.size)
        assertEquals(1, preview.highPriorityCount)
        assertEquals(1, preview.mediumPriorityCount)
        assertEquals(1, preview.lowPriorityCount)

        val q1 = preview.questionsToInsert[0]
        assertEquals(existingCh1.id, q1.chapterId)
        assertEquals("High", q1.priority)
        assertEquals("7 Marks", q1.marks)
        assertTrue(q1.isImportant)
        assertEquals("GTU IMP, Diagram", q1.tagsCsv)

        val q2 = preview.questionsToInsert[1]
        assertEquals(preview.newChapters.first().id, q2.chapterId)
        assertEquals("Medium", q2.priority)

        val q3 = preview.questionsToInsert[2]
        assertNull(q3.chapterId)
        assertEquals("Low", q3.priority)
    }

    @Test
    fun parseAndPreview_supportsFlatQuestionArrayFormat() {
        val rawFlat = """
            [
              {
                "chapterNumber": 1,
                "question": "Define deadlock and its four necessary conditions.",
                "priority": "High",
                "marks": "7M",
                "difficulty": "Hard"
              }
            ]
        """.trimIndent()

        val preview = QuestionBankAiImportParser.parseAndPreview(
            rawInput = rawFlat,
            subjectId = "sub_os",
            existingChapters = listOf(existingCh1),
            existingQuestions = emptyList()
        ).getOrThrow()

        assertEquals(0, preview.newChapters.size)
        assertEquals(1, preview.questionsToInsert.size)
        assertEquals(existingCh1.id, preview.questionsToInsert.first().chapterId)
        assertEquals("High", preview.questionsToInsert.first().priority)
        assertEquals("Hard", preview.questionsToInsert.first().difficulty)
    }
}
