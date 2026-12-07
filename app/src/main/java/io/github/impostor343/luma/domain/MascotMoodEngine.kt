package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.model.MascotExpression
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * dailyScore ............ today's overall score (0..100), null when today has no data
 * monthToDateScore ...... average of this month's scored days (0..100), null when none
 * overdueDeadlines ...... count of overdue deadlines (expression only, never the score)
 * attendanceBelowThreshold  expression only: stops CELEBRATE/HAPPY
 * ignoredAlarmsToday .... expression only: 3 or more stops CELEBRATE/HAPPY
 * daysUntilNextExam ..... expression only: PANIC when an exam is 0 to 3 days away and score is low
 * currentHour ........... expression only: SLEEPY late at night
 */
data class MascotMoodInput(
    val dailyScore: Int?,
    val monthToDateScore: Int?,
    val overdueDeadlines: Int = 0,
    val attendanceBelowThreshold: Boolean = false,
    val daysUntilNextExam: Int? = null,
    val ignoredAlarmsToday: Int = 0,
    val incompleteTrackedReviewsToday: Int = 0,
    val currentHour: Int = LocalTime.now().hour
)

/** score is the rounded mascot score; null when there is no data at all. */
data class MascotMoodResult(
    val score: Int?,
    val expression: MascotExpression
)

/**
 * Mascot rules.
 *
 *  1. Score = (dailyScore + monthToDateScore) / 2, exactly. If only one of them exists,
 *     that one is used. If neither exists, the score is null and the mascot is NEUTRAL.
 *  2. No other factor is added to the score. Overdue deadlines, exams, alarms and attendance
 *     only influence the expression, never the number.
 *  3. Expression by percentage (seven expressions in total):
 *       85 and above .... CELEBRATE
 *       70 to 84 ........ HAPPY
 *       55 to 69 ........ NEUTRAL
 *       35 to 54 ........ SAD
 *       below 35 ........ CRYING
 *  4. Context overrides, checked in this order:
 *       2 or more overdue deadlines ........................ CRYING
 *       exam 0 to 3 days away and score below 60 ........... PANIC
 *       23:00 to 04:59 ..................................... SLEEPY
 *       attendance below target, or 3+ ignored alarms ...... CELEBRATE and HAPPY drop to NEUTRAL
 */
object MascotMoodEngine {

    fun evaluate(input: MascotMoodInput): MascotMoodResult {
        val daily = input.dailyScore
        val month = input.monthToDateScore

        val exact: Double? = when {
            daily != null && month != null -> (daily + month) / 2.0
            daily != null -> daily.toDouble()
            month != null -> month.toDouble()
            else -> null
        }
        if (exact == null) return MascotMoodResult(score = null, expression = MascotExpression.NEUTRAL)

        val band = when {
            exact >= 85.0 -> MascotExpression.CELEBRATE
            exact >= 70.0 -> MascotExpression.HAPPY
            exact >= 55.0 -> MascotExpression.NEUTRAL
            exact >= 35.0 -> MascotExpression.SAD
            else -> MascotExpression.CRYING
        }

        // Tracked incomplete reviews affect expression only, never the numeric score.
        // A day with one or more incomplete tracked reviews moves the expression down one band.
        val reviewAdjustedBand = if (input.incompleteTrackedReviewsToday > 0) {
            when (band) {
                MascotExpression.CELEBRATE -> MascotExpression.HAPPY
                MascotExpression.HAPPY -> MascotExpression.NEUTRAL
                MascotExpression.NEUTRAL -> MascotExpression.SAD
                MascotExpression.SAD -> MascotExpression.CRYING
                else -> band
            }
        } else band

        val cappedBand = if (
            (input.attendanceBelowThreshold || input.ignoredAlarmsToday >= 3) &&
            (reviewAdjustedBand == MascotExpression.CELEBRATE || reviewAdjustedBand == MascotExpression.HAPPY)
        ) MascotExpression.NEUTRAL else reviewAdjustedBand

        val expression = when {
            input.overdueDeadlines >= 2 -> MascotExpression.CRYING
            input.daysUntilNextExam != null && input.daysUntilNextExam in 0..3 && exact < 60.0 ->
                MascotExpression.PANIC
            input.currentHour >= 23 || input.currentHour < 5 -> MascotExpression.SLEEPY
            else -> cappedBand
        }

        return MascotMoodResult(score = exact.roundToInt(), expression = expression)
    }
}
