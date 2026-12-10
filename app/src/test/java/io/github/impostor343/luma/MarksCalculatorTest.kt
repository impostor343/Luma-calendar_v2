package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.InternalMarksEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.domain.MarksCalculator
import io.github.impostor343.luma.ui.screens.college.allocateSemesterBonus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarksCalculatorTest {

    @Test
    fun semesterBonus_includesAttendanceFirstFourAndExtraBonus() {
        // 80% attendance -> 12, first 4 days -> +4, extra -> +6 => 22
        assertEquals(22.0, MarksCalculator.semesterBonus(80.0, true, 6.0), 0.001)
        // 100% attendance -> 15, no first 4 days -> 0, extra -> 12 => 27
        assertEquals(27.0, MarksCalculator.semesterBonus(100.0, false, 12.0), 0.001)
        // Negative or NaN extra bonus safely clamped to 0
        assertEquals(15.0, MarksCalculator.semesterBonus(100.0, false, -5.0), 0.001)
        assertEquals(19.0, MarksCalculator.semesterBonus(100.0, true, Double.NaN), 0.001)
        // Independent two-arg overload still caps at 19
        assertEquals(19.0, MarksCalculator.semesterBonus(100.0, true), 0.001)
    }

    @Test
    fun internalMarks_capsStrictlyAtThirtyEvenWithLargeExtraBonus() {
        // mid1=48, mid2=48 -> raw = 24.0; bonus = 15 -> only 6 used -> total 30.0
        val res = MarksCalculator.internal(48.0, 48.0, 15.0)
        assertEquals(24.0, res.rawMarks, 0.001)
        assertEquals(6.0, res.bonusUsed, 0.001)
        assertEquals(30.0, res.total, 0.001)
        assertTrue(res.reachedTarget)

        // Low raw marks + small bonus -> below 26 target
        val low = MarksCalculator.internal(20.0, 20.0, 5.0)
        assertEquals(10.0, low.rawMarks, 0.001)
        assertEquals(5.0, low.bonusUsed, 0.001)
        assertEquals(15.0, low.total, 0.001)
        assertFalse(low.reachedTarget)
    }

    @Test
    fun allocateSemesterBonus_respectsStage1To26AndStage2To30WithExtraPool() {
        val s1 = SubjectEntity(id = "sub1", semesterId = "sem3", name = "DSA")
        val s2 = SubjectEntity(id = "sub2", semesterId = "sem3", name = "DBMS")
        val s3 = SubjectEntity(id = "sub3", semesterId = "sem3", name = "OS")
        // raw marks: DSA = 20 (needs 6 to hit 26), DBMS = 22 (needs 4 to hit 26), OS = 27 (above 26, room 3 to hit 30)
        val internals = listOf(
            InternalMarksEntity(id = "im_sub1", subjectId = "sub1", mid1 = 40.0, mid2 = 40.0),
            InternalMarksEntity(id = "im_sub2", subjectId = "sub2", mid1 = 44.0, mid2 = 44.0),
            InternalMarksEntity(id = "im_sub3", subjectId = "sub3", mid1 = 54.0, mid2 = 54.0)
        )

        // Pool of 12 (enough for Stage 1 = 10, leaving 2 for OS -> 29)
        val alloc12 = allocateSemesterBonus(listOf(s1, s2, s3), internals, 12.0)
        assertEquals(6.0, alloc12["sub1"] ?: 0.0, 0.001)
        assertEquals(4.0, alloc12["sub2"] ?: 0.0, 0.001)
        assertEquals(2.0, alloc12["sub3"] ?: 0.0, 0.001)

        // Larger pool with Extra Bonus (e.g. 24 marks): fills Stage 1 (10) + Stage 2 OS to 30 (+3), never exceeds 30
        val alloc24 = allocateSemesterBonus(listOf(s1, s2, s3), internals, 24.0)
        assertEquals(6.0, alloc24["sub1"] ?: 0.0, 0.001)
        assertEquals(4.0, alloc24["sub2"] ?: 0.0, 0.001)
        assertEquals(3.0, alloc24["sub3"] ?: 0.0, 0.001)

        // Short pool (5 marks vs 10 needed): proportional split (6/10 * 5 = 3.0, 4/10 * 5 = 2.0), OS gets 0
        val allocShort = allocateSemesterBonus(listOf(s1, s2, s3), internals, 5.0)
        assertEquals(3.0, allocShort["sub1"] ?: 0.0, 0.001)
        assertEquals(2.0, allocShort["sub2"] ?: 0.0, 0.001)
        assertEquals(0.0, allocShort["sub3"] ?: 0.0, 0.001)
    }

    @Test
    fun gtuSpiCpiCgpaAndPercentage_computeAccurately() {
        val sem1Spi = MarksCalculator.spiFromSubjects(
            listOf(
                MarksCalculator.SubjectGradeRow(credits = 4.0, gradePoint = 10.0), // AA -> 40
                MarksCalculator.SubjectGradeRow(credits = 4.0, gradePoint = 8.0),  // BB -> 32
                MarksCalculator.SubjectGradeRow(credits = 2.0, gradePoint = 9.0)   // AB -> 18
            )
        )
        // (40 + 32 + 18) / 10 = 9.00
        assertEquals(9.0, sem1Spi ?: -1.0, 0.0001)
        assertNull(MarksCalculator.spiFromSubjects(emptyList()))

        val rows = listOf(
            MarksCalculator.SemesterRow(1, 9.0, 20.0),
            MarksCalculator.SemesterRow(2, 8.0, 20.0),
            MarksCalculator.SemesterRow(5, 8.5, 24.0),
            MarksCalculator.SemesterRow(6, 9.5, 24.0)
        )
        // CPI up to Sem 2 = (9*20 + 8*20)/40 = 8.50
        assertEquals(8.5, MarksCalculator.cpiUpTo(rows, 2) ?: -1.0, 0.0001)
        // CGPA (Sem 5-8 only) = (8.5*24 + 9.5*24)/48 = 9.00
        assertEquals(9.0, MarksCalculator.cgpa(rows) ?: -1.0, 0.0001)
        // GTU % = (9.0 - 0.5) * 10 = 85.0%
        assertEquals(85.0, MarksCalculator.gtuPercentage(9.0), 0.0001)
        assertEquals(0.0, MarksCalculator.gtuPercentage(null), 0.0001)
        assertEquals(0.0, MarksCalculator.gtuPercentage(0.4), 0.0001)
    }

    @Test
    fun gtuStandingLabel_classifiesCorrectly() {
        assertEquals("No Grades Yet", MarksCalculator.gtuStandingLabel(null, false, 0))
        assertEquals("First Class with Distinction", MarksCalculator.gtuStandingLabel(8.2, true, 0))
        assertEquals("First Class with Distinction", MarksCalculator.gtuStandingLabel(7.10, true, 0))
        assertEquals("First Class", MarksCalculator.gtuStandingLabel(7.09, true, 0))
        assertEquals("First Class", MarksCalculator.gtuStandingLabel(6.50, true, 0))
        assertEquals("Second Class", MarksCalculator.gtuStandingLabel(6.49, true, 0))
        assertEquals("Second Class", MarksCalculator.gtuStandingLabel(5.50, true, 0))
        assertEquals("Pass Class", MarksCalculator.gtuStandingLabel(5.49, true, 0))
        assertEquals("Pass Class", MarksCalculator.gtuStandingLabel(4.5, true, 0))
        assertEquals("1 Backlog", MarksCalculator.gtuStandingLabel(7.9, true, 1))
        assertEquals("3 Backlogs", MarksCalculator.gtuStandingLabel(6.1, true, 3))

        // Direct gtuClassClassification boundaries
        assertNull(MarksCalculator.gtuClassClassification(null))
        assertEquals("Pass Class", MarksCalculator.gtuClassClassification(5.499))
        assertEquals("Second Class", MarksCalculator.gtuClassClassification(5.50))
        assertEquals("Second Class", MarksCalculator.gtuClassClassification(6.499))
        assertEquals("First Class", MarksCalculator.gtuClassClassification(6.50))
        assertEquals("First Class", MarksCalculator.gtuClassClassification(7.099))
        assertEquals("First Class with Distinction", MarksCalculator.gtuClassClassification(7.10))
    }
}
