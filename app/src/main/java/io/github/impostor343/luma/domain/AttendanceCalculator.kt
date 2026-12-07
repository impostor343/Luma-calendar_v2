package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.AttendanceRecordEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.model.AttendanceStatus
import java.time.LocalDate

data class AttendanceSummary(
    val attended: Int,
    val absent: Int,
    val cancelledOrHoliday: Int,
    val totalConducted: Int,
    val percentage: Double,
    val thresholdPercent: Int,
    val skippableLectures: Int,
    val lecturesNeededToRecover: Int,
    val isBelowThreshold: Boolean,
    val isNearThreshold: Boolean,
    val explanation: String
)

data class SubjectAttendanceSummary(
    val subject: SubjectEntity,
    val summary: AttendanceSummary
)

object AttendanceCalculator {

    /**
     * Integer-safe attendance and skippable-lecture calculator.
     * Rules:
     * 1. Future records (dateIso > todayIso) are strictly excluded from the denominator.
     * 2. CANCELLED and HOLIDAY records are excluded from absences and total conducted lectures.
     * 3. Skippable X satisfies 100 * A >= P * (T + X).
     * 4. Recovery Y satisfies 100 * (A + Y) >= P * (T + Y).
     */
    fun calculate(
        records: List<AttendanceRecordEntity>,
        thresholdPercent: Int,
        todayIso: String = LocalDate.now(LumaTime.zone()).toString()
    ): AttendanceSummary {
        val threshold = thresholdPercent.coerceIn(1, 100)
        var attended = 0
        var absent = 0
        var excluded = 0

        for (r in records) {
            if (r.dateIso > todayIso) continue
            when (r.status) {
                AttendanceStatus.ATTENDED.name -> attended++
                AttendanceStatus.ABSENT.name -> absent++
                AttendanceStatus.CANCELLED.name, AttendanceStatus.HOLIDAY.name -> excluded++
            }
        }

        val total = attended + absent
        if (total == 0) {
            return AttendanceSummary(
                attended = 0,
                absent = 0,
                cancelledOrHoliday = excluded,
                totalConducted = 0,
                percentage = 0.0,
                thresholdPercent = threshold,
                skippableLectures = 0,
                lecturesNeededToRecover = 0,
                isBelowThreshold = false,
                isNearThreshold = false,
                explanation = "No conducted lectures marked yet. Target: $threshold%."
            )
        }

        val pct = (attended.toDouble() / total.toDouble()) * 100.0
        val lhs = 100L * attended.toLong()
        val rhs = threshold.toLong() * total.toLong()

        val skippable: Int
        val neededToRecover: Int
        val isBelow: Boolean

        if (lhs >= rhs) {
            isBelow = false
            val maxTotal = lhs / threshold.toLong()
            skippable = (maxTotal - total.toLong()).coerceAtLeast(0L).toInt()
            neededToRecover = 0
        } else {
            isBelow = true
            skippable = 0
            neededToRecover = if (threshold >= 100) {
                Int.MAX_VALUE
            } else {
                val deficit = rhs - lhs
                val step = (100 - threshold).toLong()
                ((deficit + step - 1L) / step).toInt()
            }
        }

        val isNear = !isBelow && (skippable <= 1 || pct < threshold + 5.0)
        val explanation = when {
            isBelow && neededToRecover == Int.MAX_VALUE ->
                "100% target cannot be recovered after an absence."
            isBelow ->
                "Below $threshold% target. Attend the next $neededToRecover lecture${if (neededToRecover == 1) "" else "s"} in a row to recover."
            skippable == 0 ->
                "Right at your $threshold% target. Do not skip the next lecture."
            else ->
                "You can safely skip $skippable more lecture${if (skippable == 1) "" else "s"} and stay at or above $threshold%."
        }

        return AttendanceSummary(
            attended = attended,
            absent = absent,
            cancelledOrHoliday = excluded,
            totalConducted = total,
            percentage = pct,
            thresholdPercent = threshold,
            skippableLectures = skippable,
            lecturesNeededToRecover = neededToRecover,
            isBelowThreshold = isBelow,
            isNearThreshold = isNear,
            explanation = explanation
        )
    }

    fun calculateBySubject(
        subjects: List<SubjectEntity>,
        records: List<AttendanceRecordEntity>,
        thresholdPercent: Int,
        todayIso: String = LocalDate.now(LumaTime.zone()).toString()
    ): List<SubjectAttendanceSummary> {
        val grouped = records.groupBy { it.subjectId }
        return subjects.map { subject ->
            val subRecords = grouped[subject.id].orEmpty()
            SubjectAttendanceSummary(
                subject = subject,
                summary = calculate(subRecords, thresholdPercent, todayIso)
            )
        }
    }
}
