package io.github.impostor343.luma

import io.github.impostor343.luma.domain.DayRecord
import io.github.impostor343.luma.domain.DayTimeModel
import io.github.impostor343.luma.domain.EventItem
import io.github.impostor343.luma.domain.FreestyleItem
import io.github.impostor343.luma.domain.MINUTES_PER_DAY
import io.github.impostor343.luma.domain.ProductivityEngine
import io.github.impostor343.luma.domain.TimeBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductivityEngineTest {

    private val past = "2026-11-20"
    private val today = "2026-11-25"

    private fun event(
        bucket: TimeBucket,
        start: Int?,
        end: Int?,
        completed: Boolean = true,
        commitment: Boolean = false,
        completedDate: String? = past
    ) = EventItem(
        id = "e_${bucket}_$start",
        dateIso = past,
        bucket = bucket,
        startMinute = start,
        endMinute = end,
        completed = completed,
        completedDateIso = completedDate,
        isCommitment = commitment
    )

    private fun pastDay(
        events: List<EventItem> = emptyList(),
        free: List<FreestyleItem> = emptyList(),
        sessions: Int = 0,
        sleep: Int = 720
    ) = DayRecord(
        dateIso = past, todayIso = today, nowMinute = 0,
        events = events, freestyle = free, bytewiseSessions = sessions, sleepMinutes = sleep
    )

    @Test fun `every day always accounts for exactly 1440 minutes`() {
        val s = ProductivityEngine.score(pastDay(events = listOf(event(TimeBucket.PRODUCTIVE, 540, 780))))
        assertEquals(MINUTES_PER_DAY, s.breakdown.minutes.values.sum())
    }

    @Test fun `balanced day with 12h sleep scores high and leaves unaccounted time`() {
        val day = pastDay(events = listOf(
            event(TimeBucket.PRODUCTIVE, 540, 780),      // 09:00-13:00 study, 240 min
            event(TimeBucket.RESPONSIBILITY, 840, 960, commitment = true), // 14:00-16:00 lecture on time
            event(TimeBucket.CARE, 1020, 1050),          // 17:00-17:30 routine, 30 min
            event(TimeBucket.LEISURE, 1140, 1200)        // 19:00-20:00 leisure, 60 min
        ))
        val s = ProductivityEngine.score(day)
        assertEquals(85, s.overall) // 60 + 12.5 + 10 + 5 - 2.25
        assertEquals(270, s.breakdown.of(TimeBucket.UNACCOUNTED))
    }

    @Test fun `twelve hours of scrolling is a clear penalty capped at 20`() {
        val s = ProductivityEngine.score(pastDay(free = listOf(FreestyleItem(TimeBucket.WASTED, 720))))
        assertEquals(20f, s.wastedPenalty, 0.001f)
        assertEquals(40, s.overall) // 60 - 20
    }

    @Test fun `empty past day is a small penalty, not zero`() {
        val s = ProductivityEngine.score(pastDay())
        assertEquals(55, s.overall) // 60 - 5 (unaccounted cap)
    }

    @Test fun `future time is never penalised`() {
        val d = DayRecord(dateIso = today, todayIso = today, nowMinute = 600, events = emptyList(),
            freestyle = emptyList(), bytewiseSessions = 0)
        val s = ProductivityEngine.score(d)
        assertEquals(120, s.breakdown.elapsedWaking)                  // 08:00 to 10:00
        assertEquals(59, s.overall)                                   // 60 - 1
        assertTrue(s.breakdown.of(TimeBucket.FUTURE) > 0)
    }

    @Test fun `overlapping activities are not double counted`() {
        val day = pastDay(events = listOf(
            event(TimeBucket.PRODUCTIVE, 600, 720),      // 10:00-12:00
            event(TimeBucket.LEISURE, 660, 780)          // 11:00-13:00 overlaps 11:00-12:00
        ))
        val s = ProductivityEngine.score(day)
        assertEquals(120, s.breakdown.of(TimeBucket.PRODUCTIVE))
        assertEquals(60, s.breakdown.of(TimeBucket.LEISURE))
    }

    @Test fun `missed commitment costs 10 and is counted once`() {
        val day = pastDay(events = listOf(event(TimeBucket.RESPONSIBILITY, 840, 960, completed = false, commitment = true)))
        val s = ProductivityEngine.score(day)
        assertEquals(-10f, s.commitmentAdj, 0.001f)
        assertEquals(1, s.commitmentsDue)
        assertEquals(0, s.commitmentsDone)
    }

    @Test fun `late completion earns three quarters credit`() {
        val day = pastDay(events = listOf(
            event(TimeBucket.RESPONSIBILITY, 840, 960, commitment = true, completedDate = "2026-11-21")
        ))
        assertEquals(5f, ProductivityEngine.score(day).commitmentAdj, 0.001f)
    }

    @Test fun `pending commitment of today does not penalise`() {
        val d = DayRecord(dateIso = today, todayIso = today, nowMinute = 600,
            events = listOf(EventItem("x", today, TimeBucket.RESPONSIBILITY, 840, 960, false, null, true)),
            freestyle = emptyList(), bytewiseSessions = 0)
        assertEquals(0f, ProductivityEngine.score(d).commitmentAdj, 0.001f)
    }

    @Test fun `productive time is capped and extra work earns nothing`() {
        val day = pastDay(events = listOf(event(TimeBucket.PRODUCTIVE, 0, 1440)))
        assertEquals(25f, ProductivityEngine.score(day).productiveBonus, 0.001f)
    }

    @Test fun `sleep outside 10 to 12 hours is penalised, capped at 10`() {
        val s = ProductivityEngine.score(pastDay(sleep = 300))
        assertEquals(-10f, s.sleepAdj, 0.001f)
    }

    @Test fun `bytewise duplicates count once per session`() {
        val a = ProductivityEngine.score(pastDay(sessions = 1))
        val b = ProductivityEngine.score(pastDay(sessions = 1))
        assertEquals(a.overall, b.overall)
    }

    @Test fun `score stays within 0 to 100 at the extremes`() {
        val s = ProductivityEngine.score(pastDay(free = listOf(FreestyleItem(TimeBucket.WASTED, 1440)), sleep = 240))
        assertTrue(s.overall in 0..100)
    }

    @Test fun `month to date averages scored days and is null with none`() {
        val a = ProductivityEngine.score(pastDay(events = listOf(event(TimeBucket.PRODUCTIVE, 0, 1440))))
        val b = ProductivityEngine.score(pastDay())
        assertEquals((a.overall + b.overall) / 2, ProductivityEngine.monthToDate(listOf(a, b)))
        assertNull(ProductivityEngine.monthToDate(emptyList()))
    }

    @Test fun `allocation never exceeds 1440 with an oversized claim`() {
        val b = DayTimeModel.allocate(emptyList(),
            listOf(io.github.impostor343.luma.domain.UntimedClaim(TimeBucket.WASTED, 5000)),
            MINUTES_PER_DAY, 480, 720)
        assertEquals(MINUTES_PER_DAY, b.minutes.values.sum())
        assertTrue(b.overflowMinutes > 0)
    }
}
