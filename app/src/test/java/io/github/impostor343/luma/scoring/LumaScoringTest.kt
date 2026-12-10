package io.github.impostor343.luma.scoring

import io.github.impostor343.luma.data.db.BytewiseCompletionEntity
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.model.MascotExpression
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class LumaScoringTest {

    private val past = "2026-11-20"
    private val today = "2026-12-01"
    private val utc = ZoneId.of("UTC")

    private fun m(h: Int, min: Int = 0) = h * 60 + min

    private fun at(date: String, h: Int, min: Int = 0): Long =
        ZonedDateTime.of(LocalDate.parse(date), LocalTime.of(h, min), utc).toInstant().toEpochMilli()

    private fun event(category: String, completed: Boolean, startH: Int, endH: Int, date: String = past) =
        CalendarEventEntity(
            id = "e$startH$category",
            title = "Item",
            category = category,
            dateIso = date,
            startTimeMinutes = m(startH),
            endTimeMinutes = m(endH),
            isCompleted = completed
        )

    // ---- Head start ----

    @Test fun wakeAtTenGivesFullHeadStartToFirstThreeBlocks() {
        val s = LumaScoring.scoreDay(past, emptyList(), today, 0, sleeps = listOf(0 to m(10)))!!
        assertEquals(35.0, s.blocks[0].points, 0.001)
        assertEquals(35.0, s.blocks[2].points, 0.001)
        assertEquals(35.0 / 3, s.blocks[3].points, 0.01)
    }

    @Test fun sleepUntilElevenGivesTwoThirdsInNineToTwelve() {
        val s = LumaScoring.scoreDay(past, emptyList(), today, 0, sleeps = listOf(0 to m(11)))!!
        assertEquals(35.0 * 2 / 3, s.blocks[3].points, 0.01)
    }

    @Test fun noSleepMeansNoHeadStart() {
        val s = LumaScoring.scoreDay(past, emptyList(), today, 0)!!
        assertEquals(0.0, s.blocks[0].points, 0.001)
    }

    // ---- Points per minute, per hour rate ----

    @Test fun thirtyMinutesAtThirtyPerHourEarnFifteen() {
        val items = listOf(ScoreItem(m(18), m(18, 30), 30.0, "Study"))
        val s = LumaScoring.scoreDay(past, items, today, 0)!!
        assertEquals(15.0, s.pointsBySource["Study"]!!, 0.001)
    }

    @Test fun itemCrossingABlockBoundarySplitsByMinute() {
        // 2-4 PM at 10 points per hour: 1 hour in block 12-3 PM and 1 hour in block 3-6 PM.
        val items = listOf(ScoreItem(m(14), m(16), 10.0, "Lecture"))
        val s = LumaScoring.scoreDay(past, items, today, 0)!!
        assertEquals(10.0, s.blocks[4].points, 0.001)
        assertEquals(10.0, s.blocks[5].points, 0.001)
    }

    @Test fun blockIsCappedAtOneHundredAndFlooredAtZero() {
        assertEquals(100.0, LumaScoring.scoreDay(past, listOf(ScoreItem(m(18), m(19), 300.0, "a")), today, 0)!!.blocks[6].points, 0.001)
        assertEquals(0.0, LumaScoring.scoreDay(past, listOf(ScoreItem(m(18), m(19), -300.0, "a")), today, 0)!!.blocks[6].points, 0.001)
    }

    @Test fun itemsAfterNowDoNotCountYet() {
        val items = listOf(ScoreItem(m(18), m(19), 30.0, "Study"))
        val s = LumaScoring.scoreDay(today, items, today, m(17))!!
        assertTrue(s.blocks.none { it.index == 6 })
    }

    @Test fun beforeMidnightNothingIsScored() {
        val s = LumaScoring.scoreDay(today, emptyList(), today, 0)!!
        assertNull(s.percent)
        assertTrue(s.blocks.isEmpty())
    }

    @Test fun futureDayIsNotScored() {
        assertNull(LumaScoring.scoreDay("2026-12-02", emptyList(), today, 0))
    }

    // ---- Sleep ----

    @Test fun minutesAsleepDoNotCount() {
        // Asleep 0:00-10:00. Activity 8:00-12:00 at 60 per hour counts only from 10:00 to 12:00.
        val items = listOf(ScoreItem(m(8), m(12), 60.0, "Study"))
        val s = LumaScoring.scoreDay(past, items, today, 0, sleeps = listOf(0 to m(10)))!!
        assertEquals(120.0, s.pointsBySource["Study"]!!, 0.001)
    }

    @Test fun oversleepPenaltyStillApplies() {
        val items = listOf(ScoreItem(m(8), m(9), -2.0, "Oversleep", appliesWhileAsleep = true))
        val s = LumaScoring.scoreDay(past, items, today, 0, sleeps = listOf(0 to m(10)))!!
        assertEquals(-2.0, s.pointsBySource["Oversleep"]!!, 0.001)
    }

    @Test fun completedItemWhileAsleepIsRecordedButNotScored() {
        val sleep = SleepRecord(startMs = at(past, 17), wakeMs = at(past, 21))
        val s = LumaScoringInput.dayScore(
            past, today, 0, listOf(event("COLLEGE_LECTURE", true, 18, 20)), emptyList(), emptyList(), utc,
            sleeps = listOf(sleep)
        )!!
        assertFalse(s.pointsBySource.containsKey("Planned: Lectures"))
    }

    @Test fun oversleepCostsTwoPointsPerHourAfterEightHours() {
        // Slept 23:00 on 19 Nov, woke 10:00 on 20 Nov (11 hours): penalties at 08:00, 09:00, 10:00.
        val sleep = SleepRecord(startMs = at("2026-11-19", 23), wakeMs = at("2026-11-20", 10))
        val s = LumaScoringInput.dayScore(
            "2026-11-20", today, 0, emptyList(), emptyList(), emptyList(), utc, sleeps = listOf(sleep)
        )!!
        assertEquals(-6.0, s.pointsBySource["Oversleep"]!!, 0.001)
    }

    @Test fun sleepMinutesWhileSleeping() {
        val sleep = SleepRecord(startMs = at("2026-11-19", 23), wakeMs = null)
        assertEquals(180, LumaScoringInput.sleepMinutes(listOf(sleep), at("2026-11-20", 2)))
        assertNull(LumaScoringInput.sleepMinutes(emptyList(), at("2026-11-20", 2)))
    }

    // ---- Adapter rules ----

    @Test fun completedLectureEarnsItsRateForItsHours() {
        // Lecture 6-8 PM at 10 per hour = 20 points.
        val s = LumaScoringInput.dayScore(past, today, 0, listOf(event("COLLEGE_LECTURE", true, 18, 20)), emptyList(), emptyList(), utc)!!
        assertEquals(20.0, s.pointsBySource["Planned: Lectures"]!!, 0.001)
    }

    @Test fun assignmentEarnsItsRateForItsHours() {
        // Assignment 6-7 PM at 25 per hour = 25 points.
        val s = LumaScoringInput.dayScore(past, today, 0, listOf(event("ASSIGNMENT", true, 18, 19)), emptyList(), emptyList(), utc)!!
        assertEquals(25.0, s.pointsBySource["Planned: Assignments"]!!, 0.001)
    }

    @Test fun uncompletedPlannedItemLosesFivePerHourOnce() {
        val s = LumaScoringInput.dayScore(past, today, 0, listOf(event("COLLEGE_LECTURE", false, 9, 10)), emptyList(), emptyList(), utc)!!
        assertEquals(-5.0, s.pointsBySource["Skipped plan"]!!, 0.001)
    }

    @Test fun blankHoursCostFivePointsEach() {
        // A full past day with nothing recorded: 24 blank hours x -5 = -120.
        val s = LumaScoringInput.dayScore(past, today, 0, emptyList(), emptyList(), emptyList(), utc)!!
        assertEquals(-120.0, s.pointsBySource["Blank time"]!!, 0.001)
    }

    @Test fun reminderDoesNotStopAnHourBeingBlank() {
        // A reminder at 6 PM has no points, so the 6 PM hour is still blank.
        val s = LumaScoringInput.dayScore(past, today, 0, listOf(event("REMINDER_PERSONAL", false, 18, 19)), emptyList(), emptyList(), utc)!!
        assertEquals(-120.0, s.pointsBySource["Blank time"]!!, 0.001)
    }

    @Test fun workingDayGivesNoPoints() {
        val withDay = LumaScoringInput.dayScore(past, today, 0, listOf(event("WORKING_DAY", true, 0, 0)), emptyList(), emptyList(), utc)!!
        val blank = LumaScoringInput.dayScore(past, today, 0, emptyList(), emptyList(), emptyList(), utc)!!
        assertEquals(blank.percent, withDay.percent)
    }

    @Test fun countsForProgressOnlyForPointItems() {
        assertTrue(LumaScoringInput.countsForProgress("COLLEGE_LECTURE"))
        assertTrue(LumaScoringInput.countsForProgress("ASSIGNMENT"))
        assertFalse(LumaScoringInput.countsForProgress("WORKING_DAY"))
        assertFalse(LumaScoringInput.countsForProgress("DIARY"))
    }

    // ---- Mascot ----

    @Test fun sleepingShowsSleepyRegardlessOfPercent() {
        val r = LumaScoring.mascot(sleepMinutes = 120, dayPercent = 95, monthPercent = 95, overdueDeadlines = 0, daysToExam = null)
        assertEquals(Face.SLEEPY, r.face)
    }

    @Test fun afterEightHoursSleepingShowsAngry() {
        val r = LumaScoring.mascot(sleepMinutes = 500, dayPercent = 95, monthPercent = 95, overdueDeadlines = 0, daysToExam = null)
        assertEquals(Face.ANGRY, r.face)
        assertEquals(MascotExpression.ANGRY, LumaScoring.expressionFor(r.face))
    }

    @Test fun awakeFaceFollowsAverageOfDayAndMonth() {
        val r = LumaScoring.mascot(sleepMinutes = null, dayPercent = 80, monthPercent = 60, overdueDeadlines = 0, daysToExam = null)
        assertEquals(70, r.percent)
        assertEquals(Face.HAPPY, r.face)
    }

    @Test fun noSleepMeansNoSleepyFaceAtAnyHour() {
        val r = LumaScoring.mascot(sleepMinutes = null, dayPercent = 90, monthPercent = 90, overdueDeadlines = 0, daysToExam = null)
        assertEquals(Face.CELEBRATE, r.face)
    }

    @Test fun twoOverdueDeadlinesCapAtSad() {
        assertEquals(Face.SAD, LumaScoring.mascot(null, 95, 95, 2, null).face)
    }

    @Test fun amPmLabels() {
        assertEquals("12:00 AM", LumaScoring.formatClock(0))
        assertEquals("9:00 AM", LumaScoring.formatClock(540))
        assertEquals("12:00 PM", LumaScoring.formatClock(720))
        assertEquals("11:00 PM", LumaScoring.formatClock(1380))
    }

    // ---- Bytewise scoring ----

    @Test fun completedPlannedBytewiseEarnsThirtyPerHourWithoutDoubleCountingCompletion() {
        val bwEvent = CalendarEventEntity(
            id = "bw_plan_M01:$past:1",
            title = "Day 1: Intro",
            category = "BYTEWISE",
            dateIso = past,
            startTimeMinutes = m(18),
            endTimeMinutes = m(19),
            isCompleted = true
        )
        val completion = BytewiseCompletionEntity(
            completionId = 1L,
            day = 1,
            sessionId = "D0001",
            moduleId = "M01",
            moduleName = "Module 1",
            topicId = "T1",
            topicName = "Topic 1",
            title = "Intro",
            phase = "Phase 1",
            completedAt = "${past}T18:45:00Z",
            localDate = past,
            localTime = "18:45",
            reopenedAt = null,
            isActive = true,
            sourceEpoch = "ep1",
            syncedAt = 1L
        )
        val s = LumaScoringInput.dayScore(
            past, today, 0,
            events = listOf(bwEvent),
            freestyle = emptyList(),
            completions = listOf(completion),
            zone = utc
        )!!
        assertEquals(30.0, s.pointsBySource["Planned: Bytewise"]!!, 0.001)
        assertFalse(s.pointsBySource.containsKey("Bytewise (unplanned)"))
    }

    @Test fun missedTimedBytewiseSessionDeductsFlatFiveRegardlessOfDuration() {
        val thirtyMin = CalendarEventEntity(
            id = "bw_plan_short",
            title = "Day 2: Short",
            category = "BYTEWISE",
            dateIso = past,
            startTimeMinutes = m(10),
            endTimeMinutes = m(10, 30),
            isCompleted = false
        )
        val ninetyMin = CalendarEventEntity(
            id = "bw_plan_long",
            title = "Day 3: Long",
            category = "BYTEWISE",
            dateIso = past,
            startTimeMinutes = m(14),
            endTimeMinutes = m(15, 30),
            isCompleted = false
        )
        val s1 = LumaScoringInput.dayScore(past, today, 0, listOf(thirtyMin), emptyList(), emptyList(), utc)!!
        val s2 = LumaScoringInput.dayScore(past, today, 0, listOf(ninetyMin), emptyList(), emptyList(), utc)!!
        assertEquals(-5.0, s1.pointsBySource["Missed Bytewise"]!!, 0.01)
        assertEquals(-5.0, s2.pointsBySource["Missed Bytewise"]!!, 0.01)
    }

    @Test fun pastDueUnscheduledPlannedBytewiseLectureDeductsFlatFive() {
        val plan = BytewisePlannedLectureEntity(
            planItemId = "M01:$past:4",
            moduleId = "M01",
            moduleName = "Module 1",
            scheduledDate = past,
            day = 4,
            sessionId = "D0004",
            topicId = "T4",
            topicName = "Topic 4",
            title = "Unscheduled Plan",
            phase = "Phase 1",
            estimatedTime = "45 min",
            dayFocus = "",
            orderInDay = 0,
            sessionsInDay = 1,
            planReason = "",
            planUpdatedAt = "",
            sourceEpoch = "ep1",
            syncedAt = 1L
        )
        val s = LumaScoringInput.dayScore(
            past, today, 0,
            events = emptyList(),
            freestyle = emptyList(),
            completions = emptyList(),
            zone = utc,
            plannedLectures = listOf(plan)
        )!!
        assertEquals(-5.0, s.pointsBySource["Missed Bytewise"]!!, 0.01)
    }

    // ---- Monthly Wrap analytics ----

    @Test fun monthlyWrapSplitsEarnedAndSpentPointsWithMinutesAndImprovementCards() {
        val studyEvent = CalendarEventEntity(
            id = "e_study",
            title = "OS Revision",
            category = "READING",
            dateIso = past,
            startTimeMinutes = m(9),
            endTimeMinutes = m(11),
            isCompleted = true,
            createdAt = at(past, 8)
        )
        val skippedEvent = CalendarEventEntity(
            id = "e_skip",
            title = "Skipped Lab",
            category = "COLLEGE_LECTURE",
            dateIso = past,
            startTimeMinutes = m(14),
            endTimeMinutes = m(16),
            isCompleted = false,
            createdAt = at(past, 8)
        )
        val wraps = LumaScoringInput.allMonths(
            todayIso = past,
            nowMinute = m(23, 59),
            events = listOf(studyEvent, skippedEvent),
            freestyle = emptyList(),
            completions = emptyList(),
            zone = utc
        )
        assertEquals(1, wraps.size)
        val wrap = wraps.first()
        assertEquals("2026-11", wrap.yearMonth)
        assertTrue("Earned sources should contain Planned: Study", wrap.earnedSources.any { it.source == "Planned: Study" && it.minutes == 120 && it.points > 0 })
        assertTrue("Spent sources should contain Skipped plan", wrap.spentSources.any { it.source == "Skipped plan" && it.minutes == 120 && it.points < 0 })
        assertTrue("Spent sources should contain Blank time", wrap.spentSources.any { it.source == "Blank time" && it.points < 0 })
        assertTrue(wrap.totalEarnedPoints > 0.0)
        assertTrue(wrap.totalSpentPoints > 0.0)
        assertEquals(1, wrap.dailyScores.size)
        assertTrue(wrap.blockBreakdown.isNotEmpty())
        assertTrue("Improvement cards should include actionable missions", wrap.improvementCards.isNotEmpty())
        assertTrue(wrap.personaTitle.isNotBlank())
    }
}
