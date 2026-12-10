package io.github.impostor343.luma.domain

import kotlin.math.roundToInt

/**
 * Marks, bonus, SPI/CPI/CGPA maths.
 *
 * Internal marks: two mid-sems of 60 each (total 120). Internal = total / 4, so out of 30.
 * Bonus: one semester-wide bonus (max 19) = attendance (15 at 100%, linear) + 4 if every lecture on the
 * first 4 class days was attended. It is added to each subject's internal, only while below 30.
 * It lifts the mark to 26 first.
 */
object MarksCalculator {
    const val MID_MAX = 60.0
    const val INTERNAL_MAX = 30.0
    const val INTERNAL_PASS_TARGET = 26.0
    const val ATTENDANCE_BONUS_MAX = 15.0
    const val FIRST_DAYS_BONUS = 4.0
    const val BONUS_MAX = 19.0

    /** GTU grade scale. */
    val gradePoints: Map<String, Double> = mapOf(
        "AA" to 10.0, "AB" to 9.0, "BB" to 8.0, "BC" to 7.0,
        "CC" to 6.0, "CD" to 5.0, "DD" to 4.0, "FF" to 0.0
    )

    fun gradePointFor(grade: String): Double? = gradePoints[grade.trim().uppercase()]

    /** Linear, then rounded to the nearest whole mark: 100% = 15, 50% = 7.5 rounds to 8. */
    fun attendanceBonus(percent: Double): Double {
        val safePercent = percent.takeIf { it.isFinite() } ?: 0.0
        return (ATTENDANCE_BONUS_MAX * safePercent.coerceIn(0.0, 100.0) / 100.0)
            .roundToInt().toDouble()
    }

    /** One bonus for the whole semester (max 19): overall attendance plus 4 for the first 4 class days. */
    fun semesterBonus(attendancePercent: Double, firstFourAttended: Boolean): Double {
        val four = if (firstFourAttended) FIRST_DAYS_BONUS else 0.0
        return (attendanceBonus(attendancePercent) + four).coerceAtMost(BONUS_MAX)
    }

    /**
     * Per-semester bonus pool including user-entered extra bonus marks.
     * Attendance (0..15) + First 4 days (0 or 4) + Extra bonus (>= 0).
     */
    fun semesterBonus(attendancePercent: Double, firstFourAttended: Boolean, extraBonus: Double): Double {
        val base = semesterBonus(attendancePercent, firstFourAttended)
        val extra = (extraBonus.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 100.0)
        return base + extra
    }

    data class Internal(
        val rawMarks: Double,
        val bonusUsed: Double,
        val total: Double,
        val reachedTarget: Boolean
    )

    fun internal(mid1: Double, mid2: Double, bonus: Double): Internal {
        val safeMid1 = (mid1.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, MID_MAX)
        val safeMid2 = (mid2.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, MID_MAX)
        val safeBonus = (bonus.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, INTERNAL_MAX)
        val raw = (safeMid1 + safeMid2) / 4.0
        val room = (INTERNAL_MAX - raw).coerceAtLeast(0.0)
        val used = safeBonus.coerceAtMost(room)
        val total = raw + used
        return Internal(raw, used, total, total >= INTERNAL_PASS_TARGET)
    }

    data class SemesterRow(val globalSemester: Int, val spi: Double?, val credits: Double)

    data class SubjectGradeRow(val credits: Double, val gradePoint: Double)

    /** SPI = sum(credits * gradePoint) / sum(credits) over subjects with valid positive credits. */
    fun spiFromSubjects(subjects: List<SubjectGradeRow>): Double? {
        val valid = subjects.filter {
            it.credits.isFinite() && it.credits > 0.0 && it.gradePoint.isFinite() && it.gradePoint in 0.0..10.0
        }
        val totalCredits = valid.sumOf { it.credits }
        if (!totalCredits.isFinite() || totalCredits <= 0.0) return null
        val weighted = valid.sumOf { it.credits * it.gradePoint }
        if (!weighted.isFinite()) return null
        return (weighted / totalCredits).coerceIn(0.0, 10.0)
    }

    /** CPI = sum(SPI x credits) / sum(credits), over semesters that have an SPI entered. */
    fun cpi(rows: List<SemesterRow>): Double? {
        val valid = rows.filter {
            it.spi != null && it.spi.isFinite() && it.spi in 0.0..10.0 &&
                it.credits.isFinite() && it.credits > 0.0
        }
        val totalCredits = valid.sumOf { it.credits }
        if (!totalCredits.isFinite() || totalCredits <= 0.0) return null
        val weightedTotal = valid.sumOf { (it.spi ?: 0.0) * it.credits }
        if (!weightedTotal.isFinite()) return null
        return weightedTotal / totalCredits
    }

    /** CPI up to and including [maxGlobalSemester] (1..8). */
    fun cpiUpTo(rows: List<SemesterRow>, maxGlobalSemester: Int): Double? =
        cpi(rows.filter { it.globalSemester in 1..maxGlobalSemester })

    /** CGPA for GTU 8-semester B.E./B.Tech: strictly semesters 5 to 8 only. */
    fun cgpa(rows: List<SemesterRow>): Double? = cpi(rows.filter { it.globalSemester in 5..8 })

    /** CGPA for a configurable set of eligible semesters (e.g., Sem 5..8 for B.E./B.Tech, Sem 5..6 for Diploma). */
    fun cgpaForSemesters(rows: List<SemesterRow>, cgpaSemesters: Collection<Int>): Double? =
        cpi(rows.filter { it.globalSemester in cgpaSemesters })

    /**
     * GTU official percentage conversion for applicable CPI or CGPA:
     * Percentage = (CPI or CGPA - 0.5) * 10.
     * Never pass SPI here unless an official programme rule explicitly permits it.
     */
    fun gtuPercentageOrNull(cgpaOrCpi: Double?): Double? {
        val v = cgpaOrCpi?.takeIf { it.isFinite() } ?: return null
        return ((v - 0.5) * 10.0).coerceIn(0.0, 100.0)
    }

    /**
     * GTU official percentage conversion: % = (CPI or CGPA - 0.5) * 10.
     * Returns 0.0 when no valid CGPA/CPI >= 0.5 is available.
     */
    fun gtuPercentage(cgpaOrCpi: Double?): Double = gtuPercentageOrNull(cgpaOrCpi) ?: 0.0

    /**
     * Official GTU class classification for applicable CPI or CGPA:
     * - Below 5.50: Pass Class
     * - 5.50 to below 6.50: Second Class
     * - 6.50 to below 7.10: First Class
     * - 7.10 and above: First Class with Distinction
     */
    fun gtuClassClassification(cgpaOrCpi: Double?): String? {
        val v = cgpaOrCpi?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
        return when {
            v >= 7.10 -> "First Class with Distinction"
            v >= 6.50 -> "First Class"
            v >= 5.50 -> "Second Class"
            else -> "Pass Class"
        }
    }

    /** Human-readable GTU standing label including backlog state. */
    fun gtuStandingLabel(cgpaOrCpi: Double?, hasAnyGrades: Boolean, backlogs: Int): String {
        if (!hasAnyGrades) return "No Grades Yet"
        if (backlogs > 0) return if (backlogs == 1) "1 Backlog" else "$backlogs Backlogs"
        return gtuClassClassification(cgpaOrCpi) ?: "No Grades Yet"
    }
}
