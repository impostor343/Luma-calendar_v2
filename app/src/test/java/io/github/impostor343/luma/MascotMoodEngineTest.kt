package io.github.impostor343.luma

import io.github.impostor343.luma.data.model.MascotExpression
import io.github.impostor343.luma.domain.MascotMoodEngine
import io.github.impostor343.luma.domain.MascotMoodInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MascotMoodEngineTest {

    private fun input(
        daily: Int?,
        month: Int? = null,
        overdue: Int = 0,
        examDays: Int? = null,
        hour: Int = 14,
        attendanceBelow: Boolean = false,
        ignoredAlarms: Int = 0,
        incompleteReviews: Int = 0
    ) = MascotMoodInput(
        dailyScore = daily,
        monthToDateScore = month,
        overdueDeadlines = overdue,
        daysUntilNextExam = examDays,
        currentHour = hour,
        attendanceBelowThreshold = attendanceBelow,
        ignoredAlarmsToday = ignoredAlarms,
        incompleteTrackedReviewsToday = incompleteReviews
    )

    @Test fun `score is exactly the average of today and month-to-date`() {
        assertEquals(70, MascotMoodEngine.evaluate(input(daily = 80, month = 60)).score)
        assertEquals(75, MascotMoodEngine.evaluate(input(daily = 90, month = 60)).score)
    }

    @Test fun `overdue deadlines and alarms do not change the score`() {
        val clean = MascotMoodEngine.evaluate(input(daily = 80, month = 60))
        val penalised = MascotMoodEngine.evaluate(input(daily = 80, month = 60, overdue = 1, ignoredAlarms = 2))
        assertEquals(clean.score, penalised.score)
    }

    @Test fun `only one available score is used`() {
        assertEquals(80, MascotMoodEngine.evaluate(input(daily = 80, month = null)).score)
        assertEquals(60, MascotMoodEngine.evaluate(input(daily = null, month = 60)).score)
    }

    @Test fun `no data gives NEUTRAL with no score`() {
        val r = MascotMoodEngine.evaluate(input(daily = null, month = null))
        assertNull(r.score)
        assertEquals(MascotExpression.NEUTRAL, r.expression)
    }

    @Test fun `percentage bands use all five mood expressions`() {
        assertEquals(MascotExpression.CELEBRATE, MascotMoodEngine.evaluate(input(90, 90)).expression)
        assertEquals(MascotExpression.HAPPY, MascotMoodEngine.evaluate(input(75, 75)).expression)
        assertEquals(MascotExpression.NEUTRAL, MascotMoodEngine.evaluate(input(60, 60)).expression)
        assertEquals(MascotExpression.SAD, MascotMoodEngine.evaluate(input(40, 40)).expression)
        assertEquals(MascotExpression.CRYING, MascotMoodEngine.evaluate(input(10, 10)).expression)
    }

    @Test fun `two or more overdue deadlines trigger CRYING`() {
        assertEquals(MascotExpression.CRYING, MascotMoodEngine.evaluate(input(90, 90, overdue = 2)).expression)
    }

    @Test fun `exam within three days and low score triggers PANIC`() {
        assertEquals(MascotExpression.PANIC, MascotMoodEngine.evaluate(input(50, 50, examDays = 2)).expression)
    }

    @Test fun `exam far away does not trigger PANIC`() {
        assertEquals(MascotExpression.NEUTRAL, MascotMoodEngine.evaluate(input(60, 60, examDays = 10)).expression)
    }

    @Test fun `late night triggers SLEEPY`() {
        assertEquals(MascotExpression.SLEEPY, MascotMoodEngine.evaluate(input(90, 90, hour = 23)).expression)
        assertEquals(MascotExpression.SLEEPY, MascotMoodEngine.evaluate(input(90, 90, hour = 3)).expression)
    }

    @Test fun `low attendance stops CELEBRATE and HAPPY`() {
        assertEquals(MascotExpression.NEUTRAL, MascotMoodEngine.evaluate(input(90, 90, attendanceBelow = true)).expression)
        assertEquals(MascotExpression.NEUTRAL, MascotMoodEngine.evaluate(input(75, 75, ignoredAlarms = 3)).expression)
    }

    @Test fun `incomplete tracked review lowers expression but never numeric score`() {
        val normal = MascotMoodEngine.evaluate(input(90, 90))
        val withReview = MascotMoodEngine.evaluate(input(90, 90, incompleteReviews = 1))
        assertEquals(90, withReview.score)
        assertEquals(MascotExpression.CELEBRATE, normal.expression)
        assertEquals(MascotExpression.HAPPY, withReview.expression)
    }
}
