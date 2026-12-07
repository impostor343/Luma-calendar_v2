package io.github.impostor343.luma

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
}
