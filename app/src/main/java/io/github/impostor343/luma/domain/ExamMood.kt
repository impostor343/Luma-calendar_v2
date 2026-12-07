package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.model.EventCategory
import java.time.LocalDate

/**
 * daysToNextExam: days until the next exam that has not ended yet (null when none).
 * examDayActive: an exam is today and has not ended, so the mascot is panicked.
 */
data class ExamMoodInfo(val daysToNextExam: Int?, val examDayActive: Boolean)

object ExamMood {
    /** Used when an exam has a start time but no end time. */
    private const val DEFAULT_EXAM_MINUTES = 180

    /**
     * An exam that is today counts as active until its end time (or until it is marked completed).
     * Once it has ended, it no longer counts, so the mascot goes back to normal.
     * An all-day exam with no times stays active until it is marked completed.
     */
    fun evaluate(events: List<CalendarEventEntity>, todayIso: String, nowMinute: Int): ExamMoodInfo {
        val today = runCatching { LocalDate.parse(todayIso) }.getOrNull() ?: return ExamMoodInfo(null, false)
        var active = false
        val days = mutableListOf<Int>()
        for (e in events) {
            if (e.category != EventCategory.COLLEGE_EXAM.name || e.isCompleted || e.dateIso < todayIso) continue
            val eventDate = runCatching { LocalDate.parse(e.dateIso) }.getOrNull() ?: continue
            val d = (eventDate.toEpochDay() - today.toEpochDay()).toInt()
            if (d == 0) {
                val endMinute: Int? = e.endTimeMinutes ?: e.startTimeMinutes?.let { it + DEFAULT_EXAM_MINUTES }
                if (endMinute != null && nowMinute >= endMinute) continue
                active = true
            }
            days += d
        }
        return ExamMoodInfo(days.minOrNull(), active)
    }
}
