package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.ResultSemesterEntity
import io.github.impostor343.luma.data.db.ResultSubjectEntity
import io.github.impostor343.luma.domain.AcademicProgrammeProfile
import io.github.impostor343.luma.domain.CgpaStatus
import io.github.impostor343.luma.domain.GtuAcademicEngine
import io.github.impostor343.luma.domain.MarksCalculator
import io.github.impostor343.luma.domain.ProjectedSemesterInput
import io.github.impostor343.luma.domain.SemesterCompletionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated verification suite for GTU SPI, CPI & Strict Semester 5–8 CGPA rules.
 */
class GtuAcademicEngineTest {

    private var idCounter = 1

    private fun semEntity(
        globalSem: Int,
        spi: Double? = null,
        officialCredits: Double? = null,
        isComplete: Boolean = true
    ): ResultSemesterEntity = ResultSemesterEntity(
        id = GtuAcademicEngine.resultSemesterId(globalSem),
        yearNumber = GtuAcademicEngine.yearOfGlobalSem(globalSem),
        semesterNumber = GtuAcademicEngine.semInYearOfGlobalSem(globalSem),
        spi = spi,
        officialCredits = officialCredits,
        isResultComplete = isComplete
    )

    private fun sub(
        globalSem: Int,
        name: String,
        credits: Double,
        grade: String,
        code: String = "",
        attemptNumber: Int = 1,
        attemptType: String = "REGULAR",
        recordedAt: Long = attemptNumber.toLong() * 1000L
    ): ResultSubjectEntity {
        val gp = MarksCalculator.gradePointFor(grade) ?: 0.0
        val passed = !grade.equals("FF", ignoreCase = true) && gp > 0.0
        return ResultSubjectEntity(
            id = "sub_${idCounter++}",
            resultSemesterId = GtuAcademicEngine.resultSemesterId(globalSem),
            name = name,
            subjectCode = code,
            credits = credits,
            grade = grade,
            gradePoint = gp,
            passed = passed,
            attemptNumber = attemptNumber,
            attemptType = attemptType,
            recordedAt = recordedAt
        )
    }

    /**
     * Creates a baseline 8-semester BE/BTech dataset where every semester has explicit subjects.
     * Sem 1..4: 20 credits each (BB=8, BC=7, BB=8, AB=9)
     * Sem 5..8: 20 credits each (BC=7, BB=8, AB=9, AA=10) -> baseline CGPA = 8.50
     */
    private fun baselineEightSemSubjects(): MutableList<ResultSubjectEntity> {
        val gradeBySem = mapOf(
            1 to "BB", // 8
            2 to "BC", // 7
            3 to "BB", // 8
            4 to "AB", // 9
            5 to "BC", // 7
            6 to "BB", // 8
            7 to "AB", // 9
            8 to "AA"  // 10
        )
        val list = mutableListOf<ResultSubjectEntity>()
        for (sem in 1..8) {
            val grade = gradeBySem.getValue(sem)
            list += sub(sem, "Core A S$sem", credits = 12.0, grade = grade, code = "31${sem}0701")
            list += sub(sem, "Core B S$sem", credits = 8.0, grade = grade, code = "31${sem}0702")
        }
        return list
    }

    // -------------------------------------------------------------------------
    // 1. SPI — Independent, Credit-Weighted, Full Internal Precision
    // -------------------------------------------------------------------------

    @Test
    fun spi_usesActualCreditsNotSimpleAverageAndPreservesFullPrecision() {
        val subjects = listOf(
            sub(1, "Mathematics I", credits = 5.0, grade = "AA"), // 5 * 10 = 50
            sub(1, "Workshop", credits = 1.0, grade = "CC"),      // 1 * 6  = 6
            sub(1, "Physics", credits = 3.0, grade = "AB")        // 3 * 9  = 27
        )
        // Weighted SPI = (50 + 6 + 27) / (5 + 1 + 3) = 83 / 9 = 9.2222222222...
        // Simple average would have been (10 + 6 + 9) / 3 = 8.3333...
        val report = GtuAcademicEngine.evaluate(emptyList(), subjects)
        val sem1 = report.semester(1)

        assertNotNull(sem1.effectiveSpi)
        assertEquals(83.0 / 9.0, sem1.effectiveSpi!!, 1e-12)
        assertNotEquals((10.0 + 6.0 + 9.0) / 3.0, sem1.effectiveSpi!!, 0.1)
        assertEquals("9.22", GtuAcademicEngine.formatTwoDecimals(sem1.effectiveSpi))
    }

    // -------------------------------------------------------------------------
    // 2. Strict Semester 5–8 CGPA Rule: Changing Sem 1, 2, 3, or 4 NEVER affects CGPA
    // -------------------------------------------------------------------------

    @Test
    fun changingSemester1Grades_affectsCpiButNeverCgpa() {
        val baseSubs = baselineEightSemSubjects()
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), baseSubs)

        val mutated = baseSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(1)) {
                it.copy(grade = "DD", gradePoint = 4.0, passed = true)
            } else it
        }
        val mutatedReport = GtuAcademicEngine.evaluate(emptyList(), mutated)

        assertNotEquals(baseReport.overallCpi.value!!, mutatedReport.overallCpi.value!!, 1e-6)
        assertEquals(baseReport.degreeCgpa.value!!, mutatedReport.degreeCgpa.value!!, 1e-12)
        assertEquals(baseReport.degreeCgpa.totalApplicableCredits, mutatedReport.degreeCgpa.totalApplicableCredits, 1e-12)
        assertEquals(baseReport.degreeCgpa.totalCreditPoints, mutatedReport.degreeCgpa.totalCreditPoints, 1e-12)
    }

    @Test
    fun changingSemester2Grades_affectsCpiButNeverCgpa() {
        val baseSubs = baselineEightSemSubjects()
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), baseSubs)

        val mutated = baseSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(2)) {
                it.copy(grade = "AA", gradePoint = 10.0, passed = true)
            } else it
        }
        val mutatedReport = GtuAcademicEngine.evaluate(emptyList(), mutated)

        assertNotEquals(baseReport.overallCpi.value!!, mutatedReport.overallCpi.value!!, 1e-6)
        assertEquals(baseReport.degreeCgpa.value!!, mutatedReport.degreeCgpa.value!!, 1e-12)
    }

    @Test
    fun changingSemester3Grades_affectsCpiButNeverCgpa() {
        val baseSubs = baselineEightSemSubjects()
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), baseSubs)

        val mutated = baseSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(3)) {
                it.copy(grade = "CD", gradePoint = 5.0, passed = true)
            } else it
        }
        val mutatedReport = GtuAcademicEngine.evaluate(emptyList(), mutated)

        assertNotEquals(baseReport.overallCpi.value!!, mutatedReport.overallCpi.value!!, 1e-6)
        assertEquals(baseReport.degreeCgpa.value!!, mutatedReport.degreeCgpa.value!!, 1e-12)
    }

    @Test
    fun changingSemester4Grades_affectsCpiButNeverCgpa() {
        val baseSubs = baselineEightSemSubjects()
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), baseSubs)

        val mutated = baseSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(4)) {
                it.copy(grade = "FF", gradePoint = 0.0, passed = false)
            } else it
        }
        val mutatedReport = GtuAcademicEngine.evaluate(emptyList(), mutated)

        assertNotEquals(baseReport.overallCpi.value!!, mutatedReport.overallCpi.value!!, 1e-6)
        assertEquals(baseReport.degreeCgpa.value!!, mutatedReport.degreeCgpa.value!!, 1e-12)
        // Even with Sem 4 failure, Sem 5–8 CGPA value itself does not shift!
        assertEquals(CgpaStatus.FINAL, mutatedReport.degreeCgpa.status)
        // Independent degree eligibility MUST flag the Sem 4 backlog!
        assertFalse(mutatedReport.degreeEligibility.isEligible)
        assertTrue(4 in mutatedReport.degreeEligibility.backlogSemesters)
    }

    // -------------------------------------------------------------------------
    // 3. Strict Semester 5–8 CGPA Rule: Changing Sem 5, 6, 7, or 8 affects BOTH CPI & CGPA
    // -------------------------------------------------------------------------

    @Test
    fun changingSemester5Grades_affectsBothCpiAndCgpa() {
        val baseSubs = baselineEightSemSubjects()
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), baseSubs)

        val mutated = baseSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(5)) {
                it.copy(grade = "AA", gradePoint = 10.0, passed = true)
            } else it
        }
        val mutatedReport = GtuAcademicEngine.evaluate(emptyList(), mutated)

        assertNotEquals(baseReport.overallCpi.value!!, mutatedReport.overallCpi.value!!, 1e-6)
        assertNotEquals(baseReport.degreeCgpa.value!!, mutatedReport.degreeCgpa.value!!, 1e-6)
    }

    @Test
    fun changingSemester6Grades_affectsBothCpiAndCgpa() {
        val baseSubs = baselineEightSemSubjects()
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), baseSubs)

        val mutated = baseSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(6)) {
                it.copy(grade = "CC", gradePoint = 6.0, passed = true)
            } else it
        }
        val mutatedReport = GtuAcademicEngine.evaluate(emptyList(), mutated)

        assertNotEquals(baseReport.overallCpi.value!!, mutatedReport.overallCpi.value!!, 1e-6)
        assertNotEquals(baseReport.degreeCgpa.value!!, mutatedReport.degreeCgpa.value!!, 1e-6)
    }

    @Test
    fun changingSemester7Grades_affectsBothCpiAndCgpa() {
        val baseSubs = baselineEightSemSubjects()
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), baseSubs)

        val mutated = baseSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(7)) {
                it.copy(grade = "CD", gradePoint = 5.0, passed = true)
            } else it
        }
        val mutatedReport = GtuAcademicEngine.evaluate(emptyList(), mutated)

        assertNotEquals(baseReport.overallCpi.value!!, mutatedReport.overallCpi.value!!, 1e-6)
        assertNotEquals(baseReport.degreeCgpa.value!!, mutatedReport.degreeCgpa.value!!, 1e-6)
    }

    @Test
    fun changingSemester8Grades_affectsBothCpiAndCgpa() {
        val baseSubs = baselineEightSemSubjects()
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), baseSubs)

        val mutated = baseSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(8)) {
                it.copy(grade = "BC", gradePoint = 7.0, passed = true)
            } else it
        }
        val mutatedReport = GtuAcademicEngine.evaluate(emptyList(), mutated)

        assertNotEquals(baseReport.overallCpi.value!!, mutatedReport.overallCpi.value!!, 1e-6)
        assertNotEquals(baseReport.degreeCgpa.value!!, mutatedReport.degreeCgpa.value!!, 1e-6)
    }

    @Test
    fun onlySemesters1To4Entered_cgpaIsNotAvailableAndNeverFallsBackToCpi() {
        val subjects = listOf(
            sub(1, "Math 1", 20.0, "AA"),
            sub(2, "Math 2", 20.0, "AB"),
            sub(3, "DSA", 22.0, "BB"),
            sub(4, "OS", 22.0, "AA")
        )
        val report = GtuAcademicEngine.evaluate(emptyList(), subjects)

        assertNotNull(report.overallCpi.value)
        assertNull(report.degreeCgpa.value)
        assertEquals(CgpaStatus.NOT_AVAILABLE, report.degreeCgpa.status)
        assertNull(report.degreeCgpa.equivalentPercentage)
        assertNull(report.degreeCgpa.classification)
        assertEquals(0.0, report.degreeCgpa.totalApplicableCredits, 1e-12)
        assertEquals(listOf(5, 6, 7, 8), report.degreeCgpa.eligibleSemesters)
        assertEquals(listOf(1, 2, 3, 4), report.degreeCgpa.excludedSemesters)
    }

    // -------------------------------------------------------------------------
    // 4. Credit Weighting Across Unequal Semesters (CPI & CGPA)
    // -------------------------------------------------------------------------

    @Test
    fun unequalSemesterCreditTotals_areWeightedByCreditsNotSimpleSpiAverage() {
        val subjects = listOf(
            // Sem 1–4 (must be excluded from CGPA, included in CPI)
            sub(1, "S1", credits = 18.0, grade = "CC"), // 6 * 18 = 108
            sub(2, "S2", credits = 20.0, grade = "BC"), // 7 * 20 = 140
            sub(3, "S3", credits = 22.0, grade = "CC"), // 6 * 22 = 132
            sub(4, "S4", credits = 20.0, grade = "CC"), // 6 * 20 = 120
            // Sem 5–8 with deliberately unequal credits
            sub(5, "S5", credits = 24.0, grade = "AA"), // 10 * 24 = 240
            sub(6, "S6", credits = 26.0, grade = "AB"), //  9 * 26 = 234
            sub(7, "S7", credits = 20.0, grade = "CC"), //  6 * 20 = 120
            sub(8, "S8", credits = 12.0, grade = "DD")  //  4 * 12 = 48
        )
        val report = GtuAcademicEngine.evaluate(emptyList(), subjects)

        // Sem 5–8 totals: credits = 24 + 26 + 20 + 12 = 82; points = 240 + 234 + 120 + 48 = 642
        val expectedCgpa = 642.0 / 82.0
        val simpleAvgSem5To8 = (10.0 + 9.0 + 6.0 + 4.0) / 4.0 // 7.25

        assertEquals(82.0, report.degreeCgpa.totalApplicableCredits, 1e-12)
        assertEquals(642.0, report.degreeCgpa.totalCreditPoints, 1e-12)
        assertEquals(expectedCgpa, report.degreeCgpa.value!!, 1e-12)
        assertNotEquals(simpleAvgSem5To8, report.degreeCgpa.value!!, 0.1)

        // CPI totals: credits = 80 + 82 = 162; points = 500 + 642 = 1142
        val expectedCpi = 1142.0 / 162.0
        assertEquals(162.0, report.overallCpi.totalApplicableCredits, 1e-12)
        assertEquals(1142.0, report.overallCpi.totalCreditPoints, 1e-12)
        assertEquals(expectedCpi, report.overallCpi.value!!, 1e-12)
    }

    // -------------------------------------------------------------------------
    // 5. Provisional vs Final CGPA Status
    // -------------------------------------------------------------------------

    @Test
    fun missingSemestersIn5To8_produceProvisionalCgpaWithoutTreatingMissingAsZero() {
        val subjects = listOf(
            sub(5, "ADA", credits = 24.0, grade = "AB"), // 9 * 24 = 216
            sub(6, "SE", credits = 24.0, grade = "AA")   // 10 * 24 = 240
            // Sem 7 and Sem 8 not entered yet
        )
        val report = GtuAcademicEngine.evaluate(emptyList(), subjects)

        // CGPA = (216 + 240) / 48 = 9.50 (NOT divided by 96 / not treating Sem 7–8 as 0!)
        assertEquals(9.5, report.degreeCgpa.value!!, 1e-12)
        assertEquals(CgpaStatus.PROVISIONAL, report.degreeCgpa.status)
        assertTrue(report.degreeCgpa.provisionalReasons.any { it.contains("7") && it.contains("8") })
        assertEquals(SemesterCompletionStatus.NOT_ENTERED, report.degreeCgpa.contributions.first { it.globalSemester == 7 }.status)
        assertEquals(SemesterCompletionStatus.NOT_ENTERED, report.degreeCgpa.contributions.first { it.globalSemester == 8 }.status)
    }

    @Test
    fun incompleteOrBacklogInSem5To8_marksCgpaProvisional() {
        // Case A: Sem 8 explicitly marked incomplete
        val allSubs = baselineEightSemSubjects()
        val sem8Incomplete = listOf(semEntity(globalSem = 8, isComplete = false))
        val incompleteReport = GtuAcademicEngine.evaluate(sem8Incomplete, allSubs)
        assertEquals(CgpaStatus.PROVISIONAL, incompleteReport.degreeCgpa.status)
        assertTrue(incompleteReport.degreeCgpa.provisionalReasons.any { it.contains("Incomplete") && it.contains("8") })

        // Case B: Sem 6 has unresolved FF backlog
        val withBacklog = allSubs.map {
            if (it.resultSemesterId == GtuAcademicEngine.resultSemesterId(6) && it.name.startsWith("Core B")) {
                it.copy(grade = "FF", gradePoint = 0.0, passed = false)
            } else it
        }
        val backlogReport = GtuAcademicEngine.evaluate(emptyList(), withBacklog)
        assertEquals(CgpaStatus.PROVISIONAL, backlogReport.degreeCgpa.status)
        assertTrue(backlogReport.degreeCgpa.provisionalReasons.any { it.contains("backlog", ignoreCase = true) && it.contains("6") })

        // Case C: All Sem 5–8 complete with zero backlogs -> FINAL
        val finalReport = GtuAcademicEngine.evaluate(emptyList(), allSubs)
        assertEquals(CgpaStatus.FINAL, finalReport.degreeCgpa.status)
        assertTrue(finalReport.degreeCgpa.provisionalReasons.isEmpty())
        assertTrue(finalReport.degreeEligibility.isEligible)
    }

    // -------------------------------------------------------------------------
    // 6. Historical Attempts Preserved & No Duplicate Subjects Counted
    // -------------------------------------------------------------------------

    @Test
    fun historicalAttemptsPreserved_forBacklogClearanceAndGradeImprovement() {
        val subjects = listOf(
            // Subject 1: Failed in Regular Attempt #1, cleared in Remedial Attempt #2
            sub(5, "Computer Networks", credits = 4.0, grade = "FF", code = "3150710", attemptNumber = 1, attemptType = "REGULAR"),
            sub(5, "Computer Networks", credits = 4.0, grade = "BB", code = "3150710", attemptNumber = 2, attemptType = "REMEDIAL"),
            // Subject 2: Passed with CC in Attempt #1, improved to AB in Attempt #2, worse BC in Attempt #3
            sub(5, "ADA", credits = 4.0, grade = "CC", code = "3150703", attemptNumber = 1, attemptType = "REGULAR"),
            sub(5, "ADA", credits = 4.0, grade = "AB", code = "3150703", attemptNumber = 2, attemptType = "IMPROVEMENT"),
            sub(5, "ADA", credits = 4.0, grade = "BC", code = "3150703", attemptNumber = 3, attemptType = "IMPROVEMENT")
        )

        val report = GtuAcademicEngine.evaluate(emptyList(), subjects)
        val sem5 = report.semester(5)

        // All 5 historical attempts are preserved!
        assertEquals(5, sem5.rawAttempts.size)
        assertEquals(5, report.totalHistoricalAttemptsAll)
        // Only 2 unique subjects are counted!
        assertEquals(2, sem5.resolvedSubjects.size)
        assertEquals(8.0, sem5.applicableCredits, 1e-12)
        // Effective grade points: CN -> BB (8.0), ADA -> AB (9.0) => (32 + 36) / 8 = 8.50
        assertEquals(68.0, sem5.applicableCreditPoints, 1e-12)
        assertEquals(8.5, sem5.effectiveSpi!!, 1e-12)
        assertEquals(0, sem5.unresolvedBacklogs)
        assertEquals(1, sem5.clearedBacklogs)

        val cn = sem5.resolvedSubjects.first { it.effective.subjectCode == "3150710" }
        assertEquals(2, cn.historicalAttemptCount)
        assertTrue(cn.wasBacklogCleared)
        assertFalse(cn.hasUnresolvedBacklog)
        assertEquals("BB", cn.effective.grade)

        val ada = sem5.resolvedSubjects.first { it.effective.subjectCode == "3150703" }
        assertEquals(3, ada.historicalAttemptCount)
        assertTrue(ada.wasGradeImproved)
        assertEquals("AB", ada.effective.grade)
    }

    @Test
    fun duplicateSubjectsInSameSemester_areNeverDoubleCounted() {
        val subjects = listOf(
            // Duplicate by subject code (different casing/spacing)
            sub(6, "Software Engineering", credits = 4.0, grade = "BB", code = "3160715", attemptNumber = 1),
            sub(6, "Software  Engg", credits = 4.0, grade = "BB", code = " 3160715 ", attemptNumber = 2),
            // Duplicate by normalized name (no subject code)
            sub(6, "  Web   Programming ", credits = 4.0, grade = "AA", code = "", attemptNumber = 1),
            sub(6, "web programming", credits = 4.0, grade = "AA", code = "", attemptNumber = 2),
            // Distinct subject
            sub(6, "Machine Learning", credits = 4.0, grade = "CC", code = "3160720", attemptNumber = 1)
        )

        val report = GtuAcademicEngine.evaluate(emptyList(), subjects)
        val sem6 = report.semester(6)

        // 5 raw entries -> 3 unique subjects (12 credits total, NOT 20 credits!)
        assertEquals(5, sem6.rawAttempts.size)
        assertEquals(3, sem6.resolvedSubjects.size)
        assertEquals(12.0, sem6.applicableCredits, 1e-12)
        // Points = 4*8 + 4*10 + 4*6 = 96 -> SPI = 8.00
        assertEquals(96.0, sem6.applicableCreditPoints, 1e-12)
        assertEquals(8.0, sem6.effectiveSpi!!, 1e-12)
    }

    // -------------------------------------------------------------------------
    // 7. Percentage Conversion & Separate CPI vs CGPA Classification
    // -------------------------------------------------------------------------

    @Test
    fun percentageAndClassification_computedSeparatelyForCpiAndCgpa() {
        val subjects = listOf(
            // Sem 1–4: all CD (5.0) -> 80 credits * 5 = 400 pts
            sub(1, "S1", 20.0, "CD"),
            sub(2, "S2", 20.0, "CD"),
            sub(3, "S3", 20.0, "CD"),
            sub(4, "S4", 20.0, "CD"),
            // Sem 5–8: all BB (8.0) -> 80 credits * 8 = 640 pts
            sub(5, "S5", 20.0, "BB"),
            sub(6, "S6", 20.0, "BB"),
            sub(7, "S7", 20.0, "BB"),
            sub(8, "S8", 20.0, "BB")
        )
        val report = GtuAcademicEngine.evaluate(emptyList(), subjects)

        // Overall CPI = (400 + 640) / 160 = 6.50 -> (6.50 - 0.5) * 10 = 60.0% -> First Class
        assertEquals(6.5, report.overallCpi.value!!, 1e-12)
        assertEquals(60.0, report.overallCpi.equivalentPercentage!!, 1e-12)
        assertEquals("First Class", report.overallCpi.classification)

        // Degree CGPA (Sem 5–8 only) = 640 / 80 = 8.00 -> (8.00 - 0.5) * 10 = 75.0% -> First Class with Distinction
        assertEquals(8.0, report.degreeCgpa.value!!, 1e-12)
        assertEquals(75.0, report.degreeCgpa.equivalentPercentage!!, 1e-12)
        assertEquals("First Class with Distinction", report.degreeCgpa.classification)
    }

    // -------------------------------------------------------------------------
    // 8. Programme Profile Isolation & Projection Calculator Consistency
    // -------------------------------------------------------------------------

    @Test
    fun otherProgrammeProfiles_doNotBlindlyEnforceSem5To8Rule() {
        val pgSubjects = listOf(
            sub(1, "PG1", 20.0, "AA"),
            sub(2, "PG2", 20.0, "AB"),
            sub(3, "PG3", 20.0, "BB"),
            sub(4, "PG4", 20.0, "AA")
        )
        val pgReport = GtuAcademicEngine.evaluate(
            emptyList(),
            pgSubjects,
            profile = AcademicProgrammeProfile.GTU_PG_4_SEM
        )
        assertEquals(CgpaStatus.FINAL, pgReport.degreeCgpa.status)
        assertEquals(9.25, pgReport.degreeCgpa.value!!, 1e-12)
        assertEquals(listOf(1, 2, 3, 4), pgReport.degreeCgpa.eligibleSemesters)

        val diplomaSubjects = listOf(
            sub(1, "D1", 20.0, "DD"), // 4.0 (excluded from Diploma Sem 5–6 CGPA)
            sub(5, "D5", 20.0, "AB"), // 9.0
            sub(6, "D6", 20.0, "AA")  // 10.0
        )
        val diplomaReport = GtuAcademicEngine.evaluate(
            emptyList(),
            diplomaSubjects,
            profile = AcademicProgrammeProfile.GTU_DIPLOMA_6_SEM
        )
        assertEquals(CgpaStatus.FINAL, diplomaReport.degreeCgpa.status)
        assertEquals(9.5, diplomaReport.degreeCgpa.value!!, 1e-12)
    }

    @Test
    fun projectionCalculator_enforcesStrictSem5To8CgpaRule() {
        // Sem 1–5 completed; Sem 6–8 remaining
        val subjects = listOf(
            sub(1, "S1", 20.0, "CC"), // 6
            sub(2, "S2", 20.0, "CC"), // 6
            sub(3, "S3", 20.0, "CC"), // 6
            sub(4, "S4", 20.0, "CC"), // 6
            sub(5, "S5", 20.0, "BB")  // 8 (160 pts)
        )
        val baseReport = GtuAcademicEngine.evaluate(emptyList(), subjects)
        assertEquals(8.0, baseReport.degreeCgpa.value!!, 1e-12)
        assertEquals(CgpaStatus.PROVISIONAL, baseReport.degreeCgpa.status)

        // Projecting changes to Sem 1–4 MUST update Projected CPI ONLY, NEVER Projected CGPA
        val projSem1Only = GtuAcademicEngine.projectPerformance(
            baseReport,
            listOf(ProjectedSemesterInput(globalSemester = 1, expectedSpi = 10.0, expectedCredits = 20.0))
        )
        assertNotEquals(baseReport.overallCpi.value!!, projSem1Only.projectedCpi.value!!, 1e-6)
        assertEquals(baseReport.degreeCgpa.value!!, projSem1Only.projectedCgpa.value!!, 1e-12)

        // Target CGPA 8.75 with planned Sem 6=20cr, Sem 7=20cr, Sem 8=20cr (remaining 60cr):
        // Total Sem 5–8 credits = 80; needed total points = 8.75 * 80 = 700
        // Actual Sem 5 points = 160; remaining needed = 540 / 60 = 9.00 SPI
        val req = GtuAcademicEngine.requiredSpiForTargetCgpa(
            report = baseReport,
            targetCgpa = 8.75,
            plannedRemainingCreditsBySem = mapOf(6 to 20.0, 7 to 20.0, 8 to 20.0)
        )
        assertTrue(req.isAchievable)
        assertFalse(req.isAlreadyAchieved)
        assertEquals(60.0, req.remainingCgpaCredits, 1e-12)
        assertEquals(9.0, req.requiredAverageSpi!!, 1e-12)

        // Confirm projecting those exact Sem 6–8 values achieves 8.75 FINAL CGPA
        val projSem6To8 = GtuAcademicEngine.projectPerformance(
            baseReport,
            listOf(
                ProjectedSemesterInput(6, 9.0, 20.0),
                ProjectedSemesterInput(7, 9.0, 20.0),
                ProjectedSemesterInput(8, 9.0, 20.0)
            )
        )
        assertEquals(8.75, projSem6To8.projectedCgpa.value!!, 1e-12)
        assertEquals(CgpaStatus.FINAL, projSem6To8.projectedCgpa.status)
    }
}
