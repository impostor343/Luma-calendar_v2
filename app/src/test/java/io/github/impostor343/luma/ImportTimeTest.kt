package io.github.impostor343.luma

import io.github.impostor343.luma.domain.CollegeImportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportTimeTest {

    @Test fun amAndPmAreConverted() {
        assertEquals(540, CollegeImportParser.parseTimeMinutes("9:00 AM"))
        assertEquals(0, CollegeImportParser.parseTimeMinutes("12:00 AM"))
        assertEquals(720, CollegeImportParser.parseTimeMinutes("12:00 PM"))
        assertEquals(810, CollegeImportParser.parseTimeMinutes("1:30 PM"))
    }

    @Test fun twentyFourHourStillAccepted() {
        assertEquals(780, CollegeImportParser.parseTimeMinutes("13:00"))
        assertEquals(540, CollegeImportParser.parseTimeMinutes("09:00"))
    }

    @Test fun unclearSingleDigitHourIsRejected() {
        assertNull(CollegeImportParser.parseTimeMinutes("1:00"))
        assertNull(CollegeImportParser.parseTimeMinutes("9:30"))
    }
}
