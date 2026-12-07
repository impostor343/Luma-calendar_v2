package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.AttendanceRecordEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.domain.AttendanceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttendanceCalculatorTest {

    private fun record(
        dateIso: String,
        status: AttendanceStatus,
        subjectId: String = "sub_1",
        lectureId: String = "lec_1"
    ) = AttendanceRecordEntity(
        id = "${subjectId}_${lectureId}_${dateIso}",
        semesterId = "sem_1",
        subjectId = subjectId,
        lectureId = lectureId,
        dateIso = dateIso,
        status = status.name
    )

    @Test
    fun `skippable lectures use integer-safe threshold math`() {
        // 8 attended out of 10 total at 70%:
        // 100 * 8 = 800; maxTotal = 800 / 70 = 11 -> skippable = 11 - 10 = 1
        val records = (1..8).map { record("2026-09-0$it", AttendanceStatus.ATTENDED) } +
            listOf(
                record("2026-09-09", AttendanceStatus.ABSENT),
                record("2026-09-10", AttendanceStatus.ABSENT)
            )
        val result = AttendanceCalculator.calculate(
            records = records,
            thresholdPercent = 70,
            todayIso = "2026-09-15"
        )
        assertEquals(8, result.attended)
        assertEquals(2, result.absent)
        assertEquals(10, result.totalConducted)
        assertEquals(80.0, result.percentage, 0.001)
        assertFalse(result.isBelowThreshold)
        assertEquals(1, result.skippableLectures)
        assertEquals(0, result.lecturesNeededToRecover)
    }

    @Test
    fun `below threshold computes exact consecutive lectures needed to recover`() {
        // 6 attended out of 10 at 75% threshold:
        // 100*(6+Y) >= 75*(10+Y) => 25Y >= 150 => Y = 6
        val records = (1..6).map { record("2026-09-0$it", AttendanceStatus.ATTENDED) } +
            (7..10).map { record("2026-09-${it.toString().padStart(2, '0')}", AttendanceStatus.ABSENT) }

        val result = AttendanceCalculator.calculate(
            records = records,
            thresholdPercent = 75,
            todayIso = "2026-09-20"
        )
        assertTrue(result.isBelowThreshold)
        assertEquals(0, result.skippableLectures)
        assertEquals(6, result.lecturesNeededToRecover)
    }

    @Test
    fun `future dates cancelled and holidays are excluded from conducted denominator`() {
        val records = listOf(
            record("2026-09-01", AttendanceStatus.ATTENDED),
            record("2026-09-02", AttendanceStatus.ATTENDED),
            record("2026-09-03", AttendanceStatus.ATTENDED),
            record("2026-09-04", AttendanceStatus.CANCELLED),
            record("2026-09-05", AttendanceStatus.HOLIDAY),
            record("2026-09-12", AttendanceStatus.ABSENT), // future date
            record("2026-09-13", AttendanceStatus.ABSENT)  // future date
        )
        val result = AttendanceCalculator.calculate(
            records = records,
            thresholdPercent = 75,
            todayIso = "2026-09-10"
        )
        assertEquals(3, result.attended)
        assertEquals(0, result.absent)
        assertEquals(2, result.cancelledOrHoliday)
        assertEquals(3, result.totalConducted)
        assertEquals(100.0, result.percentage, 0.001)
        assertEquals(1, result.skippableLectures) // 3 / 4 = 75%
    }

    @Test
    fun `subject breakdown calculates independently per subject`() {
        val dbms = SubjectEntity("sub_dbms", "sem_1", "CS301", "DBMS", "Dr. Rao", "B201", "Block B", "#6FB1EC")
        val os = SubjectEntity("sub_os", "sem_1", "CS302", "Operating Systems", "Dr. Nair", "B202", "Block B", "#54A994")

        val records = listOf(
            record("2026-09-01", AttendanceStatus.ATTENDED, subjectId = "sub_dbms"),
            record("2026-09-02", AttendanceStatus.ATTENDED, subjectId = "sub_dbms"),
            record("2026-09-01", AttendanceStatus.ABSENT, subjectId = "sub_os"),
            record("2026-09-02", AttendanceStatus.ATTENDED, subjectId = "sub_os")
        )

        val bySubject = AttendanceCalculator.calculateBySubject(
            subjects = listOf(dbms, os),
            records = records,
            thresholdPercent = 75,
            todayIso = "2026-09-10"
        )
        assertEquals(2, bySubject.size)
        val dbmsSummary = bySubject.first { it.subject.id == "sub_dbms" }.summary
        val osSummary = bySubject.first { it.subject.id == "sub_os" }.summary
        assertEquals(100.0, dbmsSummary.percentage, 0.001)
        assertFalse(dbmsSummary.isBelowThreshold)
        assertEquals(50.0, osSummary.percentage, 0.001)
        assertTrue(osSummary.isBelowThreshold)
        assertEquals(2, osSummary.lecturesNeededToRecover)
    }
}
