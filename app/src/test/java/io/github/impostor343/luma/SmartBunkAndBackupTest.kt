package io.github.impostor343.luma

import io.github.impostor343.luma.data.db.AttendanceRecordEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.AttendanceStatus
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.AutoBackupManager
import io.github.impostor343.luma.ui.screens.college.parsePlanTags
import io.github.impostor343.luma.ui.screens.college.togglePlanTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

class SmartBunkAndBackupTest {

    private fun record(
        dateIso: String,
        status: AttendanceStatus,
        subjectId: String,
        lectureId: String = "lec_1"
    ) = AttendanceRecordEntity(
        id = "${subjectId}_${lectureId}_$dateIso",
        semesterId = "sem_1",
        subjectId = subjectId,
        lectureId = lectureId,
        dateIso = dateIso,
        status = status.name
    )

    @Test
    fun `manual baseline adds to logged attendance and updates smart bunk`() {
        val os = SubjectEntity(
            id = "sub_os",
            semesterId = "sem_1",
            code = "CS301",
            name = "Operating Systems",
            manualAttended = 8,
            manualAbsent = 2,
            manualOverride = false
        )
        val records = listOf(
            record("2026-09-01", AttendanceStatus.ATTENDED, "sub_os"),
            record("2026-09-02", AttendanceStatus.ATTENDED, "sub_os")
        )
        val summary = AttendanceCalculator.calculateForSubject(os, records, thresholdPercent = 75, todayIso = "2026-09-10")
        // 8 + 2 attended = 10, 2 absent -> total 12 -> 83.33% -> maxTotal = 1000/75 = 13 -> can skip 1
        assertEquals(10, summary.attended)
        assertEquals(2, summary.absent)
        assertEquals(12, summary.totalConducted)
        assertEquals(1, summary.skippableLectures)
        assertFalse(summary.isBelowThreshold)
        assertEquals("83.3% • Skip 1", AttendanceCalculator.smartBunkBadge(summary))
    }

    @Test
    fun `manual override replaces logged attendance cleanly`() {
        val dbms = SubjectEntity(
            id = "sub_dbms",
            semesterId = "sem_1",
            code = "CS302",
            name = "DBMS",
            manualAttended = 6,
            manualAbsent = 4,
            manualOverride = true
        )
        val records = (1..5).map { record("2026-09-0$it", AttendanceStatus.ATTENDED, "sub_dbms") }
        val summary = AttendanceCalculator.calculateForSubject(dbms, records, thresholdPercent = 75, todayIso = "2026-09-10")
        assertEquals(6, summary.attended)
        assertEquals(4, summary.absent)
        assertEquals(10, summary.totalConducted)
        assertTrue(summary.isBelowThreshold)
        assertEquals(6, summary.lecturesNeededToRecover)
        assertEquals("60.0% • Attend 6", AttendanceCalculator.smartBunkBadge(summary))
    }

    @Test
    fun `overall attendance incorporates manual counts across subjects`() {
        val sub1 = SubjectEntity("s1", "sem_1", "CS1", "Math", manualAttended = 9, manualAbsent = 1, manualOverride = true)
        val sub2 = SubjectEntity("s2", "sem_1", "CS2", "DSA", manualAttended = 5, manualAbsent = 1, manualOverride = false)
        val records = listOf(
            record("2026-09-01", AttendanceStatus.ATTENDED, "s2"),
            record("2026-09-02", AttendanceStatus.ABSENT, "s2")
        )
        val overall = AttendanceCalculator.calculateOverall(listOf(sub1, sub2), records, thresholdPercent = 75, todayIso = "2026-09-10")
        // s1: 9/10; s2: (5+1)/(6+2) = 6/8 -> overall: 15/18 = 83.33% -> skippable = (1500/75) - 18 = 2
        assertEquals(15, overall.attended)
        assertEquals(3, overall.absent)
        assertEquals(18, overall.totalConducted)
        assertEquals(2, overall.skippableLectures)
    }

    @Test
    fun `simulate skip day accurately flags unsafe subject drops`() {
        val safeSub = SubjectEntity("s1", "sem_1", "CS1", "DBMS", manualAttended = 9, manualAbsent = 1, manualOverride = true)
        val tightSub = SubjectEntity("s2", "sem_1", "CS2", "OS", manualAttended = 3, manualAbsent = 1, manualOverride = true)
        val lectures = listOf(
            TimetableLectureEntity("l1", "sem_1", "s1", dayOfWeek = 2, lectureNumber = 1, startTimeMinutes = 540, endTimeMinutes = 600),
            TimetableLectureEntity("l2", "sem_1", "s2", dayOfWeek = 2, lectureNumber = 2, startTimeMinutes = 600, endTimeMinutes = 660)
        )
        // 2026-09-08 is a Tuesday (dayOfWeek = 2)
        val today = LocalDate.of(2026, 9, 7)
        val tomorrow = LocalDate.of(2026, 9, 8)
        val plan = AttendanceCalculator.simulateSkipDay(
            subjects = listOf(safeSub, tightSub),
            records = emptyList(),
            lectures = lectures,
            thresholdPercent = 75,
            today = today,
            targetDate = tomorrow
        )
        assertEquals(2, plan.totalScheduledLectures)
        assertEquals(2, plan.subjectImpacts.size)
        val dbmsImpact = plan.subjectImpacts.first { it.subject.id == "s1" }
        val osImpact = plan.subjectImpacts.first { it.subject.id == "s2" }
        assertFalse(dbmsImpact.after.isBelowThreshold) // 9/11 = 81.8% >= 75%
        assertTrue(osImpact.after.isBelowThreshold)   // 3/5 = 60.0% < 75%
        assertFalse(plan.isSafeToSkipAll)
    }

    @Test
    fun `weekly auto backup rotation deletes previous auto backup and preserves manual files`() {
        val tempDir = Files.createTempDirectory("luma_autobackup_test").toFile()
        try {
            val manualFile = File(tempDir, "luma-manual-export.json").apply { writeText("""{"manual":true}""") }

            // Week 1 auto-backup
            val (file1, deleted1) = AutoBackupManager.rotateLocalBackupFile(
                dir = tempDir,
                jsonContent = """{"week":1}""",
                fileName = "luma-auto-backup-2026-12-01_020000.json",
                previousFilePath = null
            )
            assertTrue(file1.exists())
            assertEquals(0, deleted1)

            // Week 2 auto-backup must write file2 and delete file1
            val (file2, deleted2) = AutoBackupManager.rotateLocalBackupFile(
                dir = tempDir,
                jsonContent = """{"week":2}""",
                fileName = "luma-auto-backup-2026-12-08_020000.json",
                previousFilePath = file1.absolutePath
            )
            assertTrue(file2.exists())
            assertFalse(file1.exists())
            assertEquals(1, deleted2)
            assertEquals("""{"week":2}""", file2.readText())
            assertTrue("Manual backup must never be deleted", manualFile.exists())

            // Week 3 auto-backup must delete file2 and leave strictly 1 auto-backup
            val (file3, deleted3) = AutoBackupManager.rotateLocalBackupFile(
                dir = tempDir,
                jsonContent = """{"week":3}""",
                fileName = "luma-auto-backup-2026-12-15_020000.json",
                previousFilePath = file2.absolutePath
            )
            assertTrue(file3.exists())
            assertFalse(file2.exists())
            assertEquals(1, deleted3)

            val remainingAuto = tempDir.listFiles()?.filter { it.name.startsWith(AutoBackupManager.FILE_PREFIX) }.orEmpty()
            assertEquals(1, remainingAuto.size)
            assertEquals(file3.name, remainingAuto.first().name)
            assertTrue(manualFile.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `exam planner tag helpers toggle and parse cleanly`() {
        val initial = "Practice, Revision"
        assertEquals(listOf("Practice", "Revision"), parsePlanTags(initial))
        val added = togglePlanTag(initial, "Important")
        assertEquals(listOf("Practice", "Revision", "Important"), parsePlanTags(added))
        val removed = togglePlanTag(added, "practice")
        assertEquals(listOf("Revision", "Important"), parsePlanTags(removed))
    }
}
