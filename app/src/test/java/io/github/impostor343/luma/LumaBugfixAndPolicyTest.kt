package io.github.impostor343.luma

import androidx.compose.ui.graphics.Color
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.model.AccentPreset
import io.github.impostor343.luma.data.model.ColorMixPreset
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FontStylePreset
import io.github.impostor343.luma.domain.DayViewHelpers
import io.github.impostor343.luma.domain.SnoozePolicy
import io.github.impostor343.luma.domain.SubjectVisuals
import io.github.impostor343.luma.scoring.LumaScoringInput
import io.github.impostor343.luma.scoring.PointRules
import io.github.impostor343.luma.ui.theme.refinedAccentTriple
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class LumaBugfixAndPolicyTest {

    @Test
    fun snoozePolicy_shiftsBothStartAndEndAndIncrementsCount() {
        val original = CalendarEventEntity(
            id = "evt_1",
            title = "OS Revision",
            category = EventCategory.READING.name,
            dateIso = "2026-12-11",
            startTimeMinutes = 9 * 60, // 09:00
            endTimeMinutes = 10 * 60,  // 10:00
            snoozeCount = 0
        )

        val snoozedOnce = SnoozePolicy.applySnoozeToEvent(original, nowMillis = 1000L)
        assertEquals(9 * 60 + 5, snoozedOnce.startTimeMinutes)
        assertEquals(10 * 60 + 5, snoozedOnce.endTimeMinutes)
        assertEquals(1, snoozedOnce.snoozeCount)

        val snoozedTwice = SnoozePolicy.applySnoozeToEvent(snoozedOnce, nowMillis = 2000L)
        assertEquals(9 * 60 + 10, snoozedTwice.startTimeMinutes)
        assertEquals(10 * 60 + 10, snoozedTwice.endTimeMinutes)
        assertEquals(2, snoozedTwice.snoozeCount)
    }

    @Test
    fun snoozePolicy_startOnlyReminderShiftsStartAndKeepsEndNull() {
        val reminder = CalendarEventEntity(
            id = "rem_1",
            title = "Submit assignment",
            category = EventCategory.REMINDER_COLLEGE.name,
            dateIso = "2026-12-11",
            startTimeMinutes = 18 * 60,
            endTimeMinutes = null,
            snoozeCount = 0
        )

        val snoozed = SnoozePolicy.applySnoozeToEvent(reminder, nowMillis = 5000L)
        assertEquals(18 * 60 + 5, snoozed.startTimeMinutes)
        assertNull(snoozed.endTimeMinutes)
        assertEquals(1, snoozed.snoozeCount)
    }

    @Test
    fun snoozePolicy_clampsNearMidnightPreservingBounds() {
        val late = CalendarEventEntity(
            id = "evt_late",
            title = "Late study",
            category = EventCategory.READING.name,
            dateIso = "2026-12-11",
            startTimeMinutes = 23 * 60 + 50,
            endTimeMinutes = 23 * 60 + 58,
            snoozeCount = 0
        )

        val snoozed = SnoozePolicy.applySnoozeToEvent(late, snoozeMinutes = 5)
        assertTrue((snoozed.endTimeMinutes ?: 0) <= SnoozePolicy.MAX_DAY_MINUTE)
        assertTrue((snoozed.startTimeMinutes ?: 0) < (snoozed.endTimeMinutes ?: 0))
        assertEquals(1, snoozed.snoozeCount)
    }

    @Test
    fun snoozePolicy_staleAlarmValidationRejectsEditedOrCompletedEvents() {
        val live = CalendarEventEntity(
            id = "evt_edit",
            title = "DBMS Lecture",
            category = EventCategory.COLLEGE_LECTURE.name,
            dateIso = "2026-12-11",
            startTimeMinutes = 11 * 60, // Edited from 10:00 -> 11:00
            endTimeMinutes = 12 * 60,
            isCompleted = false
        )

        // Old 10:00 alarm must be rejected so edited time is NEVER read/fired twice
        assertFalse(
            SnoozePolicy.isAlarmStillValid(
                liveEvent = live,
                scheduledDateIso = "2026-12-11",
                scheduledStartMin = 10 * 60,
                scheduledEndMin = 11 * 60,
                isTaskEnd = false
            )
        )

        // Matching 11:00 alarm is valid
        assertTrue(
            SnoozePolicy.isAlarmStillValid(
                liveEvent = live,
                scheduledDateIso = "2026-12-11",
                scheduledStartMin = 11 * 60,
                scheduledEndMin = 12 * 60,
                isTaskEnd = false
            )
        )

        // Matching end-of-task alarm is valid; old end time is rejected
        assertTrue(
            SnoozePolicy.isAlarmStillValid(
                liveEvent = live,
                scheduledDateIso = "2026-12-11",
                scheduledStartMin = 11 * 60,
                scheduledEndMin = 12 * 60,
                isTaskEnd = true
            )
        )
        assertFalse(
            SnoozePolicy.isAlarmStillValid(
                liveEvent = live,
                scheduledDateIso = "2026-12-11",
                scheduledStartMin = 11 * 60,
                scheduledEndMin = 11 * 60 + 30,
                isTaskEnd = true
            )
        )

        // Completed or deleted events are rejected
        assertFalse(
            SnoozePolicy.isAlarmStillValid(
                liveEvent = live.copy(isCompleted = true),
                scheduledDateIso = "2026-12-11",
                scheduledStartMin = 11 * 60,
                scheduledEndMin = 12 * 60,
                isTaskEnd = false
            )
        )
        assertFalse(
            SnoozePolicy.isAlarmStillValid(
                liveEvent = null,
                scheduledDateIso = "2026-12-11",
                scheduledStartMin = 11 * 60,
                scheduledEndMin = 12 * 60,
                isTaskEnd = false
            )
        )
    }

    @Test
    fun scoring_deductsExactlyTwoPointsPerSnooze() {
        assertEquals(-2.0, PointRules.SNOOZE_PENALTY_POINTS, 0.001)
        val zone = ZoneId.of("UTC")
        val dateIso = "2026-12-11"
        val evt = CalendarEventEntity(
            id = "evt_snoozed",
            title = "Deep Work",
            category = EventCategory.PERSONAL_TASK.name,
            dateIso = dateIso,
            startTimeMinutes = 9 * 60,
            endTimeMinutes = 10 * 60,
            isCompleted = true,
            snoozeCount = 3
        )

        val score = LumaScoringInput.dayScore(
            dateIso = dateIso,
            todayIso = dateIso,
            nowMinute = 11 * 60,
            events = listOf(evt),
            freestyle = emptyList(),
            completions = emptyList(),
            zone = zone,
            sleeps = emptyList()
        )
        assertNotNull(score)
        assertEquals(-6.0, score!!.pointsBySource["Snoozed reminders"] ?: 0.0, 0.01)
    }

    @Test
    fun dayViewHelpers_filtersDiaryMarkersAndFormatsSeriesTitles() {
        val dateIso = "2026-12-11"
        val diaryMarkerByCat = CalendarEventEntity(
            id = "ev_diary_1",
            title = "Evening Reflection",
            category = EventCategory.DIARY.name,
            dateIso = dateIso,
            startTimeMinutes = 20 * 60
        )
        val diaryMarkerById = CalendarEventEntity(
            id = "diary_cal_abc123",
            title = "Evening Reflection",
            category = EventCategory.CUSTOM.name,
            dateIso = dateIso,
            startTimeMinutes = 20 * 60
        )
        val realEvent = CalendarEventEntity(
            id = "evt_real",
            title = "Breaking Bad • S02E05",
            category = EventCategory.SERIES.name,
            dateIso = dateIso,
            startTimeMinutes = 21 * 60,
            endTimeMinutes = 22 * 60
        )

        val filtered = DayViewHelpers.filterCalendarEventsWithoutDiaryMarkers(
            events = listOf(diaryMarkerByCat, diaryMarkerById, realEvent),
            dateIso = dateIso
        )
        assertEquals(1, filtered.size)
        assertEquals("evt_real", filtered.first().id)

        assertEquals(
            "Breaking Bad • S02E05",
            DayViewHelpers.formatSeriesPlanTitle("Breaking Bad", "123456S02E05")
        )
        assertEquals(
            "Dark • S01E03",
            DayViewHelpers.formatSeriesPlanTitle("Dark", "S1E3")
        )
        assertEquals(
            "Severance",
            DayViewHelpers.formatSeriesPlanTitle("Severance", "")
        )
    }

    @Test
    fun subjectVisuals_andExpandedThemePresetsResolveCleanly() {
        assertEquals("", SubjectVisuals.optionForKey("nonexistent").key)
        assertEquals("code", SubjectVisuals.optionForKey("CODE").key)
        assertEquals(Color.White, SubjectVisuals.resolveIconTint("", Color(0xFF1E293B)))
        assertEquals(Color(0xFF111318), SubjectVisuals.resolveIconTint("", Color(0xFFFEF08A)))
        assertEquals(Color(0xFFFEF08A), SubjectVisuals.resolveIconTint("#FEF08A", Color(0xFF1E293B)))

        assertTrue(AccentPreset.entries.size >= 12)
        assertTrue(FontStylePreset.entries.size >= 13)
        assertTrue(ColorMixPreset.entries.size >= 22)
        AccentPreset.entries.forEach { preset ->
            assertNotNull(refinedAccentTriple(preset, isDark = false))
            assertNotNull(refinedAccentTriple(preset, isDark = true))
        }
    }
}
