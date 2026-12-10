package io.github.impostor343.luma

import io.github.impostor343.luma.reminders.PostLectureAttendanceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class PostLectureAttendanceTest {

    private val zone = ZoneId.of("Asia/Kolkata")

    @Test
    fun sameDayFutureLectureSchedulesToday() {
        // Wednesday 2026-08-05 09:30 -> Wednesday lecture ending at 11:00 (0m delay)
        val now = ZonedDateTime.of(2026, 8, 5, 9, 30, 0, 0, zone)
        val triggerMs = PostLectureAttendanceManager.nextLectureEndMillis(
            dayOfWeek = 3, // Wednesday
            endTimeMinutes = 11 * 60,
            delayMinutes = 0,
            now = now
        )
        val trigger = Instant.ofEpochMilli(triggerMs).atZone(zone)
        assertEquals(2026, trigger.year)
        assertEquals(8, trigger.monthValue)
        assertEquals(5, trigger.dayOfMonth)
        assertEquals(11, trigger.hour)
        assertEquals(0, trigger.minute)
    }

    @Test
    fun sameDayPastLectureRollsOverToNextWeek() {
        // Wednesday 2026-08-05 11:00 -> Wednesday lecture ending at 11:00 (already ended / within 15s guard)
        val now = ZonedDateTime.of(2026, 8, 5, 11, 0, 0, 0, zone)
        val triggerMs = PostLectureAttendanceManager.nextLectureEndMillis(
            dayOfWeek = 3,
            endTimeMinutes = 11 * 60,
            delayMinutes = 0,
            now = now
        )
        val trigger = Instant.ofEpochMilli(triggerMs).atZone(zone)
        assertEquals(2026, trigger.year)
        assertEquals(8, trigger.monthValue)
        assertEquals(12, trigger.dayOfMonth) // +7 days
        assertEquals(11, trigger.hour)
        assertEquals(0, trigger.minute)
    }

    @Test
    fun laterWeekdaySchedulesWithinSameWeek() {
        // Monday 2026-08-03 16:00 -> Friday lecture ending at 10:30 with +5m delay
        val now = ZonedDateTime.of(2026, 8, 3, 16, 0, 0, 0, zone)
        val triggerMs = PostLectureAttendanceManager.nextLectureEndMillis(
            dayOfWeek = 5, // Friday
            endTimeMinutes = 10 * 60 + 30,
            delayMinutes = 5,
            now = now
        )
        val trigger = Instant.ofEpochMilli(triggerMs).atZone(zone)
        assertEquals(2026, trigger.year)
        assertEquals(8, trigger.monthValue)
        assertEquals(7, trigger.dayOfMonth)
        assertEquals(10, trigger.hour)
        assertEquals(35, trigger.minute)
    }

    @Test
    fun earlierWeekdaySchedulesNextWeek() {
        // Friday 2026-08-07 08:00 -> Monday lecture ending at 13:00 with +10m delay
        val now = ZonedDateTime.of(2026, 8, 7, 8, 0, 0, 0, zone)
        val triggerMs = PostLectureAttendanceManager.nextLectureEndMillis(
            dayOfWeek = 1, // Monday
            endTimeMinutes = 13 * 60,
            delayMinutes = 10,
            now = now
        )
        val trigger = Instant.ofEpochMilli(triggerMs).atZone(zone)
        assertEquals(2026, trigger.year)
        assertEquals(8, trigger.monthValue)
        assertEquals(10, trigger.dayOfMonth)
        assertEquals(13, trigger.hour)
        assertEquals(10, trigger.minute)
    }

    @Test
    fun delayPushesSameDayJustEndedLectureIntoFuture() {
        // Wednesday 11:01 with lecture ending 11:00 and +5m delay -> fires today at 11:05
        val now = ZonedDateTime.of(2026, 8, 5, 11, 1, 0, 0, zone)
        val triggerMs = PostLectureAttendanceManager.nextLectureEndMillis(
            dayOfWeek = 3,
            endTimeMinutes = 11 * 60,
            delayMinutes = 5,
            now = now
        )
        val trigger = Instant.ofEpochMilli(triggerMs).atZone(zone)
        assertEquals(5, trigger.dayOfMonth)
        assertEquals(11, trigger.hour)
        assertEquals(5, trigger.minute)
    }

    @Test
    fun idsAreDeterministicNonCollidingAndInDedicatedRange() {
        val alarmA1 = PostLectureAttendanceManager.alarmRequestCode("lec_os_mon")
        val alarmA2 = PostLectureAttendanceManager.alarmRequestCode("lec_os_mon")
        val alarmB = PostLectureAttendanceManager.alarmRequestCode("lec_dbms_tue")
        assertEquals(alarmA1, alarmA2)
        assertNotEquals(alarmA1, alarmB)
        assertTrue(alarmA1 in 2_100_000 until 2_500_000)

        val notifDay1 = PostLectureAttendanceManager.notificationIdFor("lec_os_mon", "2026-08-03")
        val notifDay2 = PostLectureAttendanceManager.notificationIdFor("lec_os_mon", "2026-08-10")
        assertNotEquals(notifDay1, notifDay2)
        assertTrue(notifDay1 in 2_600_000 until 3_000_000)
        assertTrue(notifDay2 in 2_600_000 until 3_000_000)
    }

    @Test
    fun formatMinutesFormats12hAnd24hProperly() {
        assertEquals("9:05 AM", PostLectureAttendanceManager.formatMinutes(9 * 60 + 5, use24h = false))
        assertEquals("12:00 PM", PostLectureAttendanceManager.formatMinutes(12 * 60, use24h = false))
        assertEquals("1:30 PM", PostLectureAttendanceManager.formatMinutes(13 * 60 + 30, use24h = false))
        assertEquals("13:30", PostLectureAttendanceManager.formatMinutes(13 * 60 + 30, use24h = true))
    }
}
