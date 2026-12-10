package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.AttendanceRecordEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.NextUpItem
import io.github.impostor343.luma.domain.NextUpSelector
import io.github.impostor343.luma.domain.SubjectInitials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class SubjectInitialsAndNextUpTest {

    private val zone = ZoneId.of("UTC")

    private fun subject(
        id: String,
        name: String,
        initials: String = "",
        defaultRoom: String = "",
        defaultBuilding: String = "",
        manualAttended: Int = 0,
        manualAbsent: Int = 0,
        manualOverride: Boolean = false
    ) = SubjectEntity(
        id = id,
        semesterId = "sem5",
        name = name,
        code = "",
        initials = initials,
        defaultRoom = defaultRoom,
        defaultBuilding = defaultBuilding,
        manualAttended = manualAttended,
        manualAbsent = manualAbsent,
        manualOverride = manualOverride
    )

    @Test
    fun autoInitials_detectsMultiWordStopWordsAndAcronyms() {
        assertEquals("OS", SubjectInitials.autoInitials("Operating Systems"))
        assertEquals("DSA", SubjectInitials.autoInitials("Data Structures and Algorithms"))
        assertEquals("CN", SubjectInitials.autoInitials("Computer Networks"))
        assertEquals("DBMS", SubjectInitials.autoInitials("DBMS"))
        assertEquals("AI", SubjectInitials.autoInitials("AI"))
        assertEquals("M", SubjectInitials.autoInitials("Mathematics"))
        assertEquals("?", SubjectInitials.autoInitials("   "))
    }

    @Test
    fun resolve_prefersCustomInitialsOverAutoDetected() {
        val os = subject(id = "s1", name = "Operating Systems", initials = "ops")
        assertEquals("OPS", SubjectInitials.resolve(os))

        val autoOnly = subject(id = "s2", name = "Software Engineering", initials = "")
        assertEquals("SE", SubjectInitials.resolve(autoOnly))

        assertEquals("OPS", SubjectInitials.resolveForEvent("Midsem Exam", os))
        assertEquals("ME", SubjectInitials.resolveForEvent("Midsem Exam", null))
    }

    @Test
    fun nextUpSelector_returnsSingleNextLectureAndAdvancesWhenMarked() {
        // 2026-12-07 is a Monday (dayOfWeek = 1)
        val monday = LocalDate.of(2026, 12, 7)
        val now = ZonedDateTime.of(2026, 12, 7, 8, 30, 0, 0, zone)

        val os = subject(id = "s_os", name = "Operating Systems")
        val cn = subject(id = "s_cn", name = "Computer Networks", initials = "CNW")

        val lec1 = TimetableLectureEntity(
            id = "l1",
            semesterId = "sem5",
            dayOfWeek = monday.dayOfWeek.value,
            lectureNumber = 1,
            subjectId = os.id,
            startTimeMinutes = 9 * 60,
            endTimeMinutes = 10 * 60,
            room = "Room 304",
            floor = "3rd Floor",
            building = "Block B",
            tag = "Lecture"
        )
        val lec2 = TimetableLectureEntity(
            id = "l2",
            semesterId = "sem5",
            dayOfWeek = monday.dayOfWeek.value,
            lectureNumber = 2,
            subjectId = cn.id,
            startTimeMinutes = 10 * 60 + 15,
            endTimeMinutes = 11 * 60 + 15,
            room = "Lab 2",
            floor = "2nd Floor",
            tag = "Lab"
        )

        // Before marking anything: picks lec1 (OS)
        val first = NextUpSelector.findNextSingleItem(
            lectures = listOf(lec2, lec1),
            subjects = listOf(os, cn),
            attendanceRecords = emptyList(),
            events = emptyList(),
            now = now
        )
        assertTrue(first is NextUpItem.LectureItem)
        val firstLec = first as NextUpItem.LectureItem
        assertEquals("l1", firstLec.lecture.id)
        assertEquals("OS", firstLec.initials)
        assertEquals("LECTURE", firstLec.tagLabel)
        assertEquals("Room 304 • 3rd Floor • Block B", firstLec.locationLine)
        assertFalse(firstLec.isOngoing)

        // After marking lec1 as ATTENDED today, widget immediately advances to lec2 (CNW)
        val markedLec1 = AttendanceRecordEntity(
            id = "att1",
            semesterId = "sem5",
            subjectId = os.id,
            lectureId = lec1.id,
            dateIso = monday.toString(),
            status = AttendanceStatus.ATTENDED.name
        )
        val second = NextUpSelector.findNextSingleItem(
            lectures = listOf(lec2, lec1),
            subjects = listOf(os, cn),
            attendanceRecords = listOf(markedLec1),
            events = emptyList(),
            now = now
        )
        assertTrue(second is NextUpItem.LectureItem)
        val secondLec = second as NextUpItem.LectureItem
        assertEquals("l2", secondLec.lecture.id)
        assertEquals("CNW", secondLec.initials)
        assertEquals("LAB", secondLec.tagLabel)
        assertEquals("Lab 2 • 2nd Floor", secondLec.locationLine)
    }

    @Test
    fun nextUpSelector_prioritizesOngoingItemAndSupportsExamsSubmissionsAndCustomTags() {
        val monday = LocalDate.of(2026, 12, 7)
        val now = ZonedDateTime.of(2026, 12, 7, 9, 20, 0, 0, zone)

        val dbms = subject(id = "s_dbms", name = "Database Management Systems", initials = "DBMS")

        val ongoingLec = TimetableLectureEntity(
            id = "l_live",
            semesterId = "sem5",
            dayOfWeek = monday.dayOfWeek.value,
            lectureNumber = 1,
            subjectId = dbms.id,
            startTimeMinutes = 9 * 60,
            endTimeMinutes = 10 * 60,
            room = "A-101",
            floor = "1st Floor"
        )
        val examEvent = CalendarEventEntity(
            id = "e_exam",
            title = "DBMS Viva",
            dateIso = monday.toString(),
            startTimeMinutes = 11 * 60,
            endTimeMinutes = 12 * 60,
            category = EventCategory.COLLEGE_EXAM.name,
            subjectId = dbms.id,
            location = "Seminar Hall • 4th Floor",
            customTag = "Viva"
        )

        // While lecture is live (9:20), live lecture is picked first
        val live = NextUpSelector.findNextSingleItem(
            lectures = listOf(ongoingLec),
            subjects = listOf(dbms),
            attendanceRecords = emptyList(),
            events = listOf(examEvent),
            now = now
        )
        assertNotNull(live)
        assertTrue(live!!.isOngoing)
        assertTrue(live is NextUpItem.LectureItem)

        // At 10:05 (after lecture ends), automatically advances to the Viva exam with custom tag
        val afterLecture = ZonedDateTime.of(2026, 12, 7, 10, 5, 0, 0, zone)
        val next = NextUpSelector.findNextSingleItem(
            lectures = listOf(ongoingLec),
            subjects = listOf(dbms),
            attendanceRecords = emptyList(),
            events = listOf(examEvent),
            now = afterLecture
        )
        assertTrue(next is NextUpItem.EventItem)
        val nextEvt = next as NextUpItem.EventItem
        assertEquals("DBMS", nextEvt.initials)
        assertEquals("VIVA", nextEvt.tagLabel)
        assertEquals("Seminar Hall • 4th Floor", nextEvt.locationLine)

        // Once completed, event is no longer selected
        val afterCompleted = NextUpSelector.findNextSingleItem(
            lectures = emptyList(),
            subjects = listOf(dbms),
            attendanceRecords = emptyList(),
            events = listOf(examEvent.copy(isCompleted = true)),
            now = afterLecture
        )
        assertNull(afterCompleted)
    }

    @Test
    fun attendanceSync_overallAndSubjectCalculationsHonorManualCountsConsistently() {
        val os = subject(
            id = "s_os",
            name = "Operating Systems",
            manualAttended = 8,
            manualAbsent = 2,
            manualOverride = false
        )
        val cn = subject(
            id = "s_cn",
            name = "Computer Networks",
            manualAttended = 10,
            manualAbsent = 0,
            manualOverride = true
        )

        val records = listOf(
            AttendanceRecordEntity(
                id = "r1",
                semesterId = "sem5",
                subjectId = os.id,
                lectureId = "l1",
                dateIso = "2026-12-07",
                status = AttendanceStatus.ATTENDED.name
            ),
            // CN has manualOverride = true, so logged record must not alter CN manual totals
            AttendanceRecordEntity(
                id = "r2",
                semesterId = "sem5",
                subjectId = cn.id,
                lectureId = "l2",
                dateIso = "2026-12-07",
                status = AttendanceStatus.ABSENT.name
            )
        )

        val todayIso = "2026-12-07"
        val osSummary = AttendanceCalculator.calculateForSubject(
            subject = os,
            subjectRecords = records.filter { it.subjectId == os.id },
            thresholdPercent = 75,
            todayIso = todayIso
        )
        val cnSummary = AttendanceCalculator.calculateForSubject(
            subject = cn,
            subjectRecords = records.filter { it.subjectId == cn.id },
            thresholdPercent = 75,
            todayIso = todayIso
        )
        val overall = AttendanceCalculator.calculateOverall(
            subjects = listOf(os, cn),
            records = records,
            thresholdPercent = 75,
            todayIso = todayIso
        )

        // OS: baseline 8+1=9 attended, 2 absent => 11 total
        assertEquals(9, osSummary.attended)
        assertEquals(2, osSummary.absent)
        assertEquals(11, osSummary.totalConducted)

        // CN: manual override 10 attended, 0 absent => 10 total
        assertEquals(10, cnSummary.attended)
        assertEquals(0, cnSummary.absent)
        assertEquals(10, cnSummary.totalConducted)

        // Overall must equal exact sum across subjects (19 attended, 2 absent, 21 total)
        assertEquals(osSummary.attended + cnSummary.attended, overall.attended)
        assertEquals(osSummary.absent + cnSummary.absent, overall.absent)
        assertEquals(osSummary.totalConducted + cnSummary.totalConducted, overall.totalConducted)
        assertTrue(overall.skippableLectures > 0)
    }
}
