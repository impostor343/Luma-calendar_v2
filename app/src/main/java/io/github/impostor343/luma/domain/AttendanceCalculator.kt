package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.AttendanceRecordEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.AttendanceStatus
import java.time.LocalDate
import java.util.Locale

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

data class SkipSimulationResult(
    val subject: SubjectEntity,
    val lecturesSkipped: Int,
    val before: AttendanceSummary,
    val after: AttendanceSummary
)

data class TomorrowSkipPlan(
    val targetDateIso: String,
    val dayOfWeek: Int,
    val totalScheduledLectures: Int,
    val overallBefore: AttendanceSummary,
    val overallAfter: AttendanceSummary,
    val subjectImpacts: List<SkipSimulationResult>
) {
    val isSafeToSkipAll: Boolean
        get() = !overallAfter.isBelowThreshold && subjectImpacts.none { it.after.isBelowThreshold }
}

object AttendanceCalculator {

    /**
     * Core integer-safe attendance and Smart Bunk calculator from raw counts.
     * Rules:
     * 1. Skippable X satisfies 100 * A >= P * (T + X).
     * 2. Recovery Y satisfies 100 * (A + Y) >= P * (T + Y).
     */
    fun calculateCounts(
        attended: Int,
        absent: Int,
        cancelledOrHoliday: Int = 0,
        thresholdPercent: Int
    ): AttendanceSummary {
        val threshold = thresholdPercent.coerceIn(1, 100)
        val safeAttended = attended.coerceAtLeast(0)
        val safeAbsent = absent.coerceAtLeast(0)
        val safeExcluded = cancelledOrHoliday.coerceAtLeast(0)
        val total = safeAttended + safeAbsent

        if (total == 0) {
            return AttendanceSummary(
                attended = 0,
                absent = 0,
                cancelledOrHoliday = safeExcluded,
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

        val pct = (safeAttended.toDouble() / total.toDouble()) * 100.0
        val lhs = 100L * safeAttended.toLong()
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
            attended = safeAttended,
            absent = safeAbsent,
            cancelledOrHoliday = safeExcluded,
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

    /**
     * Integer-safe attendance and skippable-lecture calculator from logged records.
     * Rules:
     * 1. Future records (dateIso > todayIso) are strictly excluded from the denominator.
     * 2. CANCELLED and HOLIDAY records are excluded from absences and total conducted lectures.
     */
    fun calculate(
        records: List<AttendanceRecordEntity>,
        thresholdPercent: Int,
        todayIso: String = LocalDate.now(LumaTime.zone()).toString()
    ): AttendanceSummary {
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
        return calculateCounts(attended, absent, excluded, thresholdPercent)
    }

    /**
     * Calculates a single subject's attendance combining logged records with optional
     * manual subject-wise attendance counts:
     * - When [SubjectEntity.manualOverride] is true, exact manual counts replace logged counts.
     * - Otherwise, manual counts act as an additive baseline (e.g. lectures conducted before using Luma).
     */
    fun calculateForSubject(
        subject: SubjectEntity,
        subjectRecords: List<AttendanceRecordEntity>,
        thresholdPercent: Int,
        todayIso: String = LocalDate.now(LumaTime.zone()).toString()
    ): AttendanceSummary {
        val logged = calculate(subjectRecords, thresholdPercent, todayIso)
        val mAtt = subject.manualAttended.coerceAtLeast(0)
        val mAbs = subject.manualAbsent.coerceAtLeast(0)
        if (subject.manualOverride) {
            return calculateCounts(
                attended = mAtt,
                absent = mAbs,
                cancelledOrHoliday = logged.cancelledOrHoliday,
                thresholdPercent = thresholdPercent
            )
        }
        return calculateCounts(
            attended = logged.attended + mAtt,
            absent = logged.absent + mAbs,
            cancelledOrHoliday = logged.cancelledOrHoliday,
            thresholdPercent = thresholdPercent
        )
    }

    /**
     * Calculates overall semester attendance across all subjects (including manual subject-wise counts
     * and any records whose subjectId isn't in [subjects]).
     */
    fun calculateOverall(
        subjects: List<SubjectEntity>,
        records: List<AttendanceRecordEntity>,
        thresholdPercent: Int,
        todayIso: String = LocalDate.now(LumaTime.zone()).toString()
    ): AttendanceSummary {
        if (subjects.isEmpty()) {
            return calculate(records, thresholdPercent, todayIso)
        }
        val grouped = records.groupBy { it.subjectId }
        val subjectIds = subjects.map { it.id }.toSet()
        var totalAttended = 0
        var totalAbsent = 0
        var totalExcluded = 0

        for (sub in subjects) {
            val s = calculateForSubject(sub, grouped[sub.id].orEmpty(), thresholdPercent, todayIso)
            totalAttended += s.attended
            totalAbsent += s.absent
            totalExcluded += s.cancelledOrHoliday
        }
        // Include any orphan records gracefully
        val extraRecords = records.filter { it.subjectId !in subjectIds }
        if (extraRecords.isNotEmpty()) {
            val extra = calculate(extraRecords, thresholdPercent, todayIso)
            totalAttended += extra.attended
            totalAbsent += extra.absent
            totalExcluded += extra.cancelledOrHoliday
        }
        return calculateCounts(totalAttended, totalAbsent, totalExcluded, thresholdPercent)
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
                summary = calculateForSubject(subject, subRecords, thresholdPercent, todayIso)
            )
        }
    }

    /**
     * Smart Bunk Simulator: "What if I skip all scheduled lectures on [targetDate] (e.g. tomorrow)?"
     */
    fun simulateSkipDay(
        subjects: List<SubjectEntity>,
        records: List<AttendanceRecordEntity>,
        lectures: List<TimetableLectureEntity>,
        thresholdPercent: Int,
        today: LocalDate = LocalDate.now(LumaTime.zone()),
        targetDate: LocalDate = today.plusDays(1)
    ): TomorrowSkipPlan {
        val todayIso = today.toString()
        val dow = targetDate.dayOfWeek.value
        val dayLectures = lectures.filter { it.dayOfWeek == dow }
        val grouped = records.groupBy { it.subjectId }
        val subjectsById = subjects.associateBy { it.id }

        val overallBefore = calculateOverall(subjects, records, thresholdPercent, todayIso)
        val skippedBySubject = dayLectures.groupingBy { it.subjectId }.eachCount()

        val impacts = skippedBySubject.entries.mapNotNull { (subId, count) ->
            val subject = subjectsById[subId] ?: return@mapNotNull null
            val before = calculateForSubject(subject, grouped[subId].orEmpty(), thresholdPercent, todayIso)
            val after = calculateCounts(
                attended = before.attended,
                absent = before.absent + count,
                cancelledOrHoliday = before.cancelledOrHoliday,
                thresholdPercent = thresholdPercent
            )
            SkipSimulationResult(
                subject = subject,
                lecturesSkipped = count,
                before = before,
                after = after
            )
        }.sortedBy { it.after.percentage }

        val totalSkipped = impacts.sumOf { it.lecturesSkipped }
        val overallAfter = calculateCounts(
            attended = overallBefore.attended,
            absent = overallBefore.absent + totalSkipped,
            cancelledOrHoliday = overallBefore.cancelledOrHoliday,
            thresholdPercent = thresholdPercent
        )

        return TomorrowSkipPlan(
            targetDateIso = targetDate.toString(),
            dayOfWeek = dow,
            totalScheduledLectures = totalSkipped,
            overallBefore = overallBefore,
            overallAfter = overallAfter,
            subjectImpacts = impacts
        )
    }

    /** Compact Smart Bunk badge for widgets & subject pills (e.g., "82.4% • Skip 2", "68.0% • Need 3"). */
    fun smartBunkBadge(summary: AttendanceSummary): String {
        if (summary.totalConducted == 0) return "--% • No data"
        val pct = String.format(Locale.US, "%.1f%%", summary.percentage)
        val bunk = when {
            summary.isBelowThreshold && summary.lecturesNeededToRecover == Int.MAX_VALUE -> "Recover N/A"
            summary.isBelowThreshold -> "Attend ${summary.lecturesNeededToRecover}"
            summary.skippableLectures == 0 -> "0 skips"
            else -> "Skip ${summary.skippableLectures}"
        }
        return "$pct • $bunk"
    }

    fun smartBunkActionText(summary: AttendanceSummary): String {
        if (summary.totalConducted == 0) return "No classes logged"
        return when {
            summary.isBelowThreshold && summary.lecturesNeededToRecover == Int.MAX_VALUE ->
                "100% target missed"
            summary.isBelowThreshold ->
                "Attend next ${summary.lecturesNeededToRecover} to hit ${summary.thresholdPercent}%"
            summary.skippableLectures == 0 ->
                "On the edge (${summary.thresholdPercent}%) · Don't skip"
            else ->
                "Can safely skip ${summary.skippableLectures} lecture${if (summary.skippableLectures == 1) "" else "s"}"
        }
    }
}
