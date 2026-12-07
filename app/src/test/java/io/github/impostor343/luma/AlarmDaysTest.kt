package io.github.impostor343.luma

import io.github.impostor343.luma.alarms.AlarmScheduler
import io.github.impostor343.luma.data.db.AlarmDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmDaysTest {

    @Test
    fun parseAndSerialiseRoundTrip() {
        assertEquals(setOf(1, 3, 5), AlarmDays.parse("5,1,3"))
        assertEquals("1,3,5", AlarmDays.toCsv(setOf(5, 1, 3)))
    }

    @Test
    fun invalidValuesAreIgnored() {
        assertEquals(setOf(2), AlarmDays.parse("0,2,9,abc"))
        assertTrue(AlarmDays.parse("").isEmpty())
    }

    @Test
    fun summaryNamesThePresets() {
        assertEquals("Once", AlarmDays.summary(""))
        assertEquals("Every day", AlarmDays.summary("1,2,3,4,5,6,7"))
        assertEquals("Weekdays", AlarmDays.summary("1,2,3,4,5"))
        assertEquals("Weekends", AlarmDays.summary("6,7"))
        assertEquals("Mon, Wed, Fri", AlarmDays.summary("1,3,5"))
    }

    @Test
    fun skipNextOccurrenceAdvancesToFollowingWeekday() {
        val now = 1_700_000_000_000L
        val first = AlarmScheduler.nextTriggerMillis(hour = 7, minute = 0, days = AlarmDays.ALL, nowMillis = now)
        val skipped = AlarmScheduler.nextTriggerMillis(
            hour = 7,
            minute = 0,
            days = AlarmDays.ALL,
            afterMillis = first + 1_000L,
            nowMillis = now
        )
        assertTrue(skipped > first)
        assertEquals(24 * 60 * 60_000L, skipped - first)
    }

    @Test
    fun formatTimeUntilFormatsHumanReadableDurations() {
        val base = 1_700_000_000_000L
        assertEquals("less than a minute", AlarmScheduler.formatTimeUntil(base + 20_000L, base))
        assertEquals("45 minutes", AlarmScheduler.formatTimeUntil(base + 45 * 60_000L, base))
        assertEquals("7 hours and 14 minutes", AlarmScheduler.formatTimeUntil(base + (7 * 60 + 14) * 60_000L, base))
        assertEquals("2 days and 3 hours", AlarmScheduler.formatTimeUntil(base + (2 * 24 + 3) * 3_600_000L, base))
    }
}
