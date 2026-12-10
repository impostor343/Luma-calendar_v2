package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.AttendanceRecordEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.data.db.TimetableLectureEntity
import io.github.impostor343.luma.data.model.EventCategory
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Represents the single chronologically next upcoming (or currently live) College item:
 * either a Timetable Lecture or a College Exam / Submission / Custom-tagged Event.
 */
sealed class NextUpItem {
    abstract val initials: String
    abstract val fullTitle: String
    abstract val tagLabel: String
    abstract val dateIso: String
    abstract val startEpochMillis: Long
    abstract val endEpochMillis: Long
    abstract val isOngoing: Boolean
    abstract val locationLine: String
    abstract val timeRangeText: String
    abstract val subject: SubjectEntity?
    abstract val accentHex: String

    data class LectureItem(
        val lecture: TimetableLectureEntity,
        override val subject: SubjectEntity?,
        override val initials: String,
        override val fullTitle: String,
        override val tagLabel: String,
        override val dateIso: String,
        override val startEpochMillis: Long,
        override val endEpochMillis: Long,
        override val isOngoing: Boolean,
        override val locationLine: String,
        override val timeRangeText: String,
        override val accentHex: String
    ) : NextUpItem()

    data class EventItem(
        val event: CalendarEventEntity,
        override val subject: SubjectEntity?,
        override val initials: String,
        override val fullTitle: String,
        override val tagLabel: String,
        override val dateIso: String,
        override val startEpochMillis: Long,
        override val endEpochMillis: Long,
        override val isOngoing: Boolean,
        override val locationLine: String,
        override val timeRangeText: String,
        override val accentHex: String
    ) : NextUpItem()
}

/**
 * Pure, deterministic selector that finds the single next College lecture, exam, submission,
 * or custom-tagged event so the Next Up widget shows strictly ONE item at a time and
 * seamlessly advances as lectures are marked or finish.
 */
object NextUpSelector {

    fun findNextSingleItem(
        lectures: List<TimetableLectureEntity>,
        subjects: List<SubjectEntity>,
        attendanceRecords: List<AttendanceRecordEntity>,
        events: List<CalendarEventEntity>,
        now: ZonedDateTime,
        use24h: Boolean = false
    ): NextUpItem? {
        val zone: ZoneId = now.zone
        val today: LocalDate = now.toLocalDate()
        val todayIso: String = today.toString()
        val nowMillis: Long = now.toInstant().toEpochMilli()
        val nowMinutes: Int = now.hour * 60 + now.minute

        val subjectsById = subjects.associateBy { it.id }
        val markedKeys = attendanceRecords.map { "${it.lectureId}|${it.dateIso}" }.toSet()

        val candidates = mutableListOf<NextUpItem>()

        // 1. Timetable Lectures across today + next 7 days (skip already-marked or already-ended lectures)
        val byDow = lectures.groupBy { it.dayOfWeek }
            .mapValues { (_, list) -> list.sortedWith(compareBy({ it.startTimeMinutes }, { it.lectureNumber })) }

        for (offset in 0..7) {
            val date = today.plusDays(offset.toLong())
            val dateIso = date.toString()
            val dow = date.dayOfWeek.value
            val dayList = byDow[dow].orEmpty()

            for (lec in dayList) {
                // Skip if attendance was already marked for this lecture on this date
                if ("${lec.id}|$dateIso" in markedKeys) continue

                val startZdt = date.atTime(LocalTime.of((lec.startTimeMinutes / 60).coerceIn(0, 23), (lec.startTimeMinutes % 60).coerceIn(0, 59))).atZone(zone)
                val endZdt = date.atTime(LocalTime.of((lec.endTimeMinutes / 60).coerceIn(0, 23), (lec.endTimeMinutes % 60).coerceIn(0, 59))).atZone(zone)
                val startMs = startZdt.toInstant().toEpochMilli()
                val endMs = endZdt.toInstant().toEpochMilli().coerceAtLeast(startMs + 60_000L)

                // Skip lectures that have already ended
                if (endMs <= nowMillis) continue

                val isOngoing = nowMillis in startMs until endMs
                val sub = subjectsById[lec.subjectId]
                val initials = if (sub != null) SubjectInitials.resolve(sub) else "L${lec.lectureNumber}"
                val fullTitle = sub?.name ?: "Lecture ${lec.lectureNumber}"
                val tag = lec.tag.trim().ifBlank { "Lecture" }.uppercase(Locale.US)
                val locParts = buildList {
                    val r = lec.room.trim().ifBlank { sub?.defaultRoom?.trim().orEmpty() }
                    val f = lec.floor.trim()
                    val b = lec.building.trim().ifBlank { sub?.defaultBuilding?.trim().orEmpty() }
                    if (r.isNotBlank()) add(r)
                    if (f.isNotBlank()) add(f)
                    if (b.isNotBlank() && !b.equals(f, ignoreCase = true)) add(b)
                }
                val locLine = locParts.joinToString(" • ")
                val timeRange = "${formatMinutes(lec.startTimeMinutes, use24h)} – ${formatMinutes(lec.endTimeMinutes, use24h)}"

                candidates.add(
                    NextUpItem.LectureItem(
                        lecture = lec,
                        subject = sub,
                        initials = initials,
                        fullTitle = fullTitle,
                        tagLabel = tag,
                        dateIso = dateIso,
                        startEpochMillis = startMs,
                        endEpochMillis = endMs,
                        isOngoing = isOngoing,
                        locationLine = locLine,
                        timeRangeText = timeRange,
                        accentHex = sub?.colorHex ?: "#4A8CE2"
                    )
                )
            }
        }

        // 2. Upcoming College Exams, Submissions, Assignments, or Custom-Tagged College Events
        val collegeEvents = events.filter { evt ->
            if (evt.isCompleted) return@filter false
            if (evt.dateIso < todayIso) return@filter false
            val cat = EventCategory.fromNameOrDefault(evt.category)
            cat.isCollegeRelated || evt.customTag.isNotBlank() || cat == EventCategory.DEADLINE
        }

        for (evt in collegeEvents) {
            val evtDate = runCatching { LocalDate.parse(evt.dateIso) }.getOrNull() ?: continue
            val startMin = evt.startTimeMinutes ?: (9 * 60)
            val endMin = evt.endTimeMinutes ?: (startMin + 60).coerceAtMost(23 * 60 + 59)
            val startZdt = evtDate.atTime(LocalTime.of((startMin / 60).coerceIn(0, 23), (startMin % 60).coerceIn(0, 59))).atZone(zone)
            val endZdt = evtDate.atTime(LocalTime.of((endMin / 60).coerceIn(0, 23), (endMin % 60).coerceIn(0, 59))).atZone(zone)
            val startMs = startZdt.toInstant().toEpochMilli()
            val endMs = if (evt.startTimeMinutes == null) {
                // All-day exam/submission stays relevant until end of that day
                evtDate.atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
            } else {
                endZdt.toInstant().toEpochMilli().coerceAtLeast(startMs + 60_000L)
            }

            if (endMs <= nowMillis) continue

            val isOngoing = evt.startTimeMinutes != null && nowMillis in startMs until endMs
            val linkedSub = resolveSubjectForEvent(evt, subjects, subjectsById)
            val initials = SubjectInitials.resolveForEvent(evt.title, linkedSub)
            val tag = resolveTagForEvent(evt)
            val loc = evt.location.trim().ifBlank {
                listOf(linkedSub?.defaultRoom.orEmpty(), linkedSub?.defaultBuilding.orEmpty())
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
            }
            val timeRange = when {
                evt.startTimeMinutes != null && evt.endTimeMinutes != null ->
                    "${formatMinutes(evt.startTimeMinutes, use24h)} – ${formatMinutes(evt.endTimeMinutes, use24h)}"
                evt.startTimeMinutes != null -> formatMinutes(evt.startTimeMinutes, use24h)
                else -> evt.dateIso
            }

            candidates.add(
                NextUpItem.EventItem(
                    event = evt,
                    subject = linkedSub,
                    initials = initials,
                    fullTitle = evt.title,
                    tagLabel = tag,
                    dateIso = evt.dateIso,
                    startEpochMillis = if (evt.startTimeMinutes == null && evt.dateIso == todayIso && nowMinutes > startMin) nowMillis else startMs,
                    endEpochMillis = endMs,
                    isOngoing = isOngoing,
                    locationLine = loc,
                    timeRangeText = timeRange,
                    accentHex = evt.colorHexOverride ?: linkedSub?.colorHex ?: "#D97706"
                )
            )
        }

        // Ongoing items come first, then earliest start timestamp
        return candidates.minWithOrNull(
            compareByDescending<NextUpItem> { it.isOngoing }
                .thenBy { it.startEpochMillis }
        )
    }

    fun resolveTagForEvent(evt: CalendarEventEntity): String {
        val custom = evt.customTag.trim()
        if (custom.isNotEmpty()) return custom.uppercase(Locale.US)
        return when (EventCategory.fromNameOrDefault(evt.category)) {
            EventCategory.COLLEGE_EXAM -> "EXAM"
            EventCategory.ASSIGNMENT, EventCategory.DEADLINE -> "SUBMISSION"
            EventCategory.COLLEGE_LECTURE -> "LECTURE"
            else -> EventCategory.fromNameOrDefault(evt.category).label.uppercase(Locale.US)
        }
    }

    private fun resolveSubjectForEvent(
        evt: CalendarEventEntity,
        subjects: List<SubjectEntity>,
        subjectsById: Map<String, SubjectEntity>
    ): SubjectEntity? {
        evt.subjectId?.let { id -> subjectsById[id]?.let { return it } }
        val lower = evt.title.lowercase(Locale.US)
        return subjects.firstOrNull { sub ->
            val n = sub.name.trim().lowercase(Locale.US)
            val c = sub.code.trim().lowercase(Locale.US)
            val i = SubjectInitials.resolve(sub).lowercase(Locale.US)
            (n.length >= 3 && lower.contains(n)) ||
                (c.length >= 2 && lower.contains(c)) ||
                (i.length >= 2 && Regex("\\b${Regex.escape(i)}\\b").containsMatchIn(lower))
        }
    }

    fun formatMinutes(mins: Int, use24h: Boolean): String {
        val h24 = (mins / 60).coerceIn(0, 23)
        val m = (mins % 60).coerceIn(0, 59)
        if (use24h) return String.format(Locale.US, "%02d:%02d", h24, m)
        val amPm = if (h24 >= 12) "PM" else "AM"
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        return String.format(Locale.US, "%d:%02d %s", h12, m, amPm)
    }
}
