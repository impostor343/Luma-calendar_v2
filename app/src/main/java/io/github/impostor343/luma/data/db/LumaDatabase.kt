package io.github.impostor343.luma.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CalendarEventEntity::class,
        ReminderRuleEntity::class,
        FreestyleLogEntity::class,
        SemesterEntity::class,
        SubjectEntity::class,
        TimetableLectureEntity::class,
        AttendanceRecordEntity::class,
        AttendanceHistoryEntity::class,
        ReviewEntity::class,
        SeriesEntity::class,
        MascotDailyStateEntity::class,
        BytewiseCompletionEntity::class,
        ResultSemesterEntity::class,
        ResultSubjectEntity::class,
        InternalMarksEntity::class,
        BytewiseSyncEventLogEntity::class,
        BytewiseSyncMetaEntity::class,
        BytewisePlannedLectureEntity::class,
        BytewiseSessionLinkEntity::class,
        BytewiseOutboundEventEntity::class,
        DiaryEntryEntity::class,
        AlarmEntity::class,
        AlarmOutcomeEntity::class,
        SubjectChapterEntity::class,
        ChapterMaterialEntity::class,
        SubjectQuestionEntity::class,
        RevisionSessionEntity::class,
        PersonalTopListEntity::class,
        PersonalTopListItemEntity::class,
        ExamPlanEntity::class,
        ExamPlanItemEntity::class
    ],
    version = 22,
    exportSchema = false
)
abstract class LumaDatabase : RoomDatabase() {
    abstract fun calendarEventDao(): CalendarEventDao
    abstract fun reminderRuleDao(): ReminderRuleDao
    abstract fun freestyleLogDao(): FreestyleLogDao
    abstract fun collegeDao(): CollegeDao
    abstract fun reviewDao(): ReviewDao
    abstract fun seriesDao(): SeriesDao
    abstract fun mascotStateDao(): MascotStateDao
    abstract fun bytewiseSyncDao(): BytewiseSyncDao
    abstract fun diaryDao(): DiaryDao
    abstract fun alarmDao(): AlarmDao
    abstract fun resultsDao(): ResultsDao
    abstract fun studyVaultDao(): StudyVaultDao
    abstract fun personalTopListDao(): PersonalTopListDao
    abstract fun examPlanDao(): ExamPlanDao

    companion object {
        @Volatile
        private var INSTANCE: LumaDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `diary_entries` (
                        `id` TEXT NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `timeMinutes` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `mood` TEXT NOT NULL,
                        `tagsCsv` TEXT NOT NULL,
                        `linkedCalendarEventId` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_diary_entries_dateIso` ON `diary_entries` (`dateIso`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reminder_rules` ADD COLUMN `alarmMode` TEXT")
                db.execSQL("ALTER TABLE `reminder_rules` ADD COLUMN `alarmSoundUri` TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `alarms` (`id` TEXT NOT NULL, `hour` INTEGER NOT NULL, `minute` INTEGER NOT NULL, `label` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `soundMode` TEXT NOT NULL, `soundUri` TEXT, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `alarm_outcomes` (`id` TEXT NOT NULL, `alarmId` TEXT NOT NULL, `dateIso` TEXT NOT NULL, `outcome` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reviews` ADD COLUMN `goodThings` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `reviews` ADD COLUMN `badThings` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `diary_entries` ADD COLUMN `category` TEXT NOT NULL DEFAULT 'PERSONAL'")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `earlyFinishEnabled` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `result_semesters` (`id` TEXT NOT NULL, `yearNumber` INTEGER NOT NULL, `semesterNumber` INTEGER NOT NULL, `spi` REAL, `pdfUri` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_result_semesters_yearNumber_semesterNumber` ON `result_semesters` (`yearNumber`, `semesterNumber`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `result_subjects` (`id` TEXT NOT NULL, `resultSemesterId` TEXT NOT NULL, `name` TEXT NOT NULL, `credits` REAL NOT NULL, `grade` TEXT NOT NULL, `gradePoint` REAL NOT NULL, `passed` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_result_subjects_resultSemesterId` ON `result_subjects` (`resultSemesterId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `internal_marks` (`id` TEXT NOT NULL, `subjectId` TEXT NOT NULL, `mid1` REAL, `mid2` REAL, `manualAttendancePercent` REAL, `firstFourDaysAttended` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_internal_marks_subjectId` ON `internal_marks` (`subjectId`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `reviews` ADD COLUMN `trackCompletion` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `reviews` ADD COLUMN `isCompleted` INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Existing alarms repeated every day, so they keep repeating every day.
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `repeatDays` TEXT NOT NULL DEFAULT '1,2,3,4,5,6,7'")
            }
        }

        /** Adds the series table and the episode reference on reviews. */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `series` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `coverText` TEXT NOT NULL, `seasonEpisodesCsv` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("ALTER TABLE `reviews` ADD COLUMN `episodeRef` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Regular teaching/Holiday became Working day; Routines became Personal (Schedule group). */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE calendar_events SET category = 'WORKING_DAY' WHERE category = 'REGULAR_TEACHING_HOLIDAY'")
                db.execSQL("UPDATE calendar_events SET category = 'PERSONAL_TASK' WHERE category = 'ROUTINE'")
            }
        }

        /** Media reviews now use a 0..10 rating scale; convert existing 0..5 values without losing their meaning. */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE reviews SET rating = rating * 2 WHERE category IN ('MOVIES', 'SERIES')")
            }
        }


        /** Give every legacy series a permanent six-digit numeric ID and link its existing episode reviews. */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val cursor = db.query("SELECT id, title FROM series")
                val allSeries = mutableListOf<Pair<String, String>>()
                cursor.use {
                    while (it.moveToNext()) allSeries += it.getString(0) to it.getString(1)
                }
                val random = java.security.SecureRandom()
                allSeries.forEach { (oldId, title) ->
                    val newId = if (oldId.matches(Regex("\\d{6}"))) oldId else {
                        var candidate: String
                        do {
                            candidate = (100000 + random.nextInt(900000)).toString()
                            val check = db.query("SELECT COUNT(*) FROM series WHERE id = ?", arrayOf(candidate))
                            val exists = check.use { it.moveToFirst() && it.getInt(0) > 0 }
                        } while (exists)
                        db.execSQL("UPDATE series SET id = ? WHERE id = ?", arrayOf(candidate, oldId))
                        candidate
                    }
                    // Also attach any legacy title-only episode rows to the permanent ID.
                    db.execSQL(
                        "UPDATE reviews SET episodeRef = ? || episodeRef WHERE category = 'SERIES' AND title = ? AND episodeRef NOT LIKE ?",
                        arrayOf(newId, title, "$newId%")
                    )
                }
            }
        }

        /** Adds read-only local table for Planned Bytewise Lectures synced via offline IPC. */
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bytewise_planned_lectures` (
                        `planItemId` TEXT NOT NULL,
                        `moduleId` TEXT NOT NULL,
                        `moduleName` TEXT NOT NULL,
                        `scheduledDate` TEXT NOT NULL,
                        `day` INTEGER NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `topicId` TEXT NOT NULL,
                        `topicName` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `phase` TEXT NOT NULL,
                        `estimatedTime` TEXT NOT NULL,
                        `dayFocus` TEXT NOT NULL,
                        `orderInDay` INTEGER NOT NULL,
                        `sessionsInDay` INTEGER NOT NULL,
                        `planReason` TEXT NOT NULL,
                        `planUpdatedAt` TEXT NOT NULL,
                        `sourceEpoch` TEXT NOT NULL,
                        `syncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`planItemId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_planned_lectures_scheduledDate` ON `bytewise_planned_lectures` (`scheduledDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_planned_lectures_moduleId` ON `bytewise_planned_lectures` (`moduleId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_planned_lectures_day` ON `bytewise_planned_lectures` (`day`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_planned_lectures_sessionId` ON `bytewise_planned_lectures` (`sessionId`)")
            }
        }

        /** Adds interactive Bytewise session schedule links and two-way outbound sync queue. */
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bytewise_session_links` (
                        `planItemId` TEXT NOT NULL,
                        `calendarEventId` TEXT NOT NULL,
                        `day` INTEGER NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `scheduledDate` TEXT NOT NULL,
                        `startTimeMinutes` INTEGER NOT NULL,
                        `endTimeMinutes` INTEGER NOT NULL,
                        `durationLimitMinutes` INTEGER NOT NULL,
                        `remindBeforeMinutes` INTEGER NOT NULL,
                        `useNotification` INTEGER NOT NULL,
                        `useFlashStart` INTEGER NOT NULL,
                        `useFlashEnd` INTEGER NOT NULL,
                        `soundEnabled` INTEGER NOT NULL,
                        `vibrateEnabled` INTEGER NOT NULL,
                        `alarmMode` TEXT NOT NULL,
                        `alarmSoundUri` TEXT,
                        `snoozeMinutes` INTEGER NOT NULL,
                        `linkedReviewId` TEXT,
                        `userCustomizedTiming` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`planItemId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_session_links_calendarEventId` ON `bytewise_session_links` (`calendarEventId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_session_links_day` ON `bytewise_session_links` (`day`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_session_links_sessionId` ON `bytewise_session_links` (`sessionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_session_links_scheduledDate` ON `bytewise_session_links` (`scheduledDate`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bytewise_outbound_events` (
                        `eventId` TEXT NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `day` INTEGER NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `planItemId` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `syncedToBytewise` INTEGER NOT NULL,
                        `syncedAt` INTEGER,
                        PRIMARY KEY(`eventId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_outbound_events_syncedToBytewise` ON `bytewise_outbound_events` (`syncedToBytewise`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_outbound_events_createdAt` ON `bytewise_outbound_events` (`createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bytewise_outbound_events_day` ON `bytewise_outbound_events` (`day`)")
            }
        }

        /** Adds standard alarm options (vibrate, snooze duration, gradual volume, skip next occurrence). */
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `vibrate` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `snoozeMinutes` INTEGER NOT NULL DEFAULT 10")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `gradualVolume` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `alarms` ADD COLUMN `skipUntilMillis` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Adds official semester credits, completion flag, and subject attempt tracking for GTU calculation rules. */
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `result_semesters` ADD COLUMN `officialCredits` REAL")
                db.execSQL("ALTER TABLE `result_semesters` ADD COLUMN `isResultComplete` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `result_subjects` ADD COLUMN `subjectCode` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `result_subjects` ADD COLUMN `attemptNumber` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `result_subjects` ADD COLUMN `attemptType` TEXT NOT NULL DEFAULT 'REGULAR'")
                db.execSQL("ALTER TABLE `result_subjects` ADD COLUMN `recordedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Adds manual subject-wise attendance columns, Study Vault (chapters/materials/Q-bank/revision), and Personal Top Lists. */
        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `manualAttended` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `manualAbsent` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `manualOverride` INTEGER NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subject_chapters` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `chapterNumber` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `pdfUri` TEXT NOT NULL,
                        `pdfTitle` TEXT NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `isRevised` INTEGER NOT NULL,
                        `revisionCount` INTEGER NOT NULL,
                        `lastRevisedAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_chapters_subjectId` ON `subject_chapters` (`subjectId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chapter_materials` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `chapterId` TEXT,
                        `title` TEXT NOT NULL,
                        `materialType` TEXT NOT NULL,
                        `uri` TEXT NOT NULL,
                        `contentText` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapter_materials_subjectId` ON `chapter_materials` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapter_materials_chapterId` ON `chapter_materials` (`chapterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subject_questions` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT NOT NULL,
                        `chapterId` TEXT,
                        `question` TEXT NOT NULL,
                        `answer` TEXT NOT NULL,
                        `difficulty` TEXT NOT NULL,
                        `isImportant` INTEGER NOT NULL,
                        `isRevised` INTEGER NOT NULL,
                        `tagsCsv` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_questions_subjectId` ON `subject_questions` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subject_questions_chapterId` ON `subject_questions` (`chapterId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `revision_sessions` (
                        `id` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `examEventId` TEXT,
                        `chapterId` TEXT,
                        `durationMinutes` INTEGER NOT NULL,
                        `dateIso` TEXT NOT NULL,
                        `completedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_revision_sessions_subjectId` ON `revision_sessions` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_revision_sessions_examEventId` ON `revision_sessions` (`examEventId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_revision_sessions_dateIso` ON `revision_sessions` (`dateIso`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `personal_top_lists` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `categoryScope` TEXT NOT NULL,
                        `moodTag` TEXT NOT NULL,
                        `accentHex` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `personal_top_list_items` (
                        `id` TEXT NOT NULL,
                        `listId` TEXT NOT NULL,
                        `rankOrder` INTEGER NOT NULL,
                        `itemType` TEXT NOT NULL,
                        `refId` TEXT,
                        `title` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `rating` REAL NOT NULL,
                        `coverUri` TEXT,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_personal_top_list_items_listId` ON `personal_top_list_items` (`listId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `exam_plans` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `examDateIso` TEXT,
                        `timeLimitLabel` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_plans_subjectId` ON `exam_plans` (`subjectId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `exam_plan_items` (
                        `id` TEXT NOT NULL,
                        `planId` TEXT NOT NULL,
                        `itemType` TEXT NOT NULL,
                        `subjectId` TEXT,
                        `chapterId` TEXT,
                        `title` TEXT NOT NULL,
                        `isChecked` INTEGER NOT NULL,
                        `tagsCsv` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_plan_items_planId` ON `exam_plan_items` (`planId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_plan_items_subjectId` ON `exam_plan_items` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_plan_items_chapterId` ON `exam_plan_items` (`chapterId`)")
            }
        }

        /** Adds subject initials, lecture floor & custom tag, and event custom tag. */
        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `initials` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `timetable_lectures` ADD COLUMN `floor` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `timetable_lectures` ADD COLUMN `tag` TEXT NOT NULL DEFAULT 'Lecture'")
                db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `customTag` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Adds priority and marks columns to subject_questions for chapter-wise Question Bank & AI import. */
        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subject_questions` ADD COLUMN `priority` TEXT NOT NULL DEFAULT 'Medium'")
                db.execSQL("ALTER TABLE `subject_questions` ADD COLUMN `marks` TEXT NOT NULL DEFAULT ''")
            }
        }

        /** Adds subject icon customization (iconKey, iconColorHex) and calendar event snoozeCount tracking. */
        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `iconKey` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `iconColorHex` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `calendar_events` ADD COLUMN `snoozeCount` INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): LumaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LumaDatabase::class.java,
                    "luma_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
