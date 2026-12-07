package io.github.impostor343.luma

import io.github.impostor343.luma.sync.BytewisePlansParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BytewisePlansParserTest {

    @Test
    fun parsesFullCanonicalPlansUpdatedPayload() {
        val payload = """
            {
              "plansSchemaVersion": 1,
              "reason": "plan-saved",
              "plannedCount": 14,
              "moduleCount": 1,
              "plansHash": "abc123sha256",
              "updatedAt": "2026-12-07T12:00:00.000Z",
              "truncated": false,
              "items": [
                {
                  "planItemId": "M01:2026-12-07:2",
                  "moduleId": "M01",
                  "moduleName": "Git, GitHub and developer workflow",
                  "scheduledDate": "2026-12-07",
                  "day": 2,
                  "sessionId": "D0002",
                  "topicId": "TOP0002",
                  "topicName": "Branching and merges",
                  "title": "Second session",
                  "phase": "Phase 1 — Internship Preparation",
                  "estimatedTime": "45 min",
                  "dayFocus": "Short focus note for that date",
                  "orderInDay": 1,
                  "sessionsInDay": 2,
                  "planReason": "Short AI plan summary",
                  "planUpdatedAt": "2026-12-07T12:00:00.000Z"
                },
                {
                  "planItemId": "M01:2026-12-07:1",
                  "moduleId": "M01",
                  "moduleName": "Git, GitHub and developer workflow",
                  "scheduledDate": "2026-12-07",
                  "day": 1,
                  "sessionId": "D0001",
                  "topicId": "TOP0001",
                  "topicName": "Repository basics",
                  "title": "Session title",
                  "phase": "Phase 1 — Internship Preparation",
                  "estimatedTime": "45 min",
                  "dayFocus": "Short focus note for that date",
                  "orderInDay": 0,
                  "sessionsInDay": 2,
                  "planReason": "Short AI plan summary",
                  "planUpdatedAt": "2026-12-07T12:00:00.000Z"
                }
              ]
            }
        """.trimIndent()

        val parsed = BytewisePlansParser.parsePayload(
            payloadJson = payload,
            sourceEpoch = "epoch-1",
            nowMs = 1700000000000L
        )

        assertEquals(1, parsed.plansSchemaVersion)
        assertEquals("plan-saved", parsed.reason)
        assertEquals(14, parsed.plannedCount)
        assertEquals(1, parsed.moduleCount)
        assertEquals("abc123sha256", parsed.plansHash)
        assertEquals("2026-12-07T12:00:00.000Z", parsed.updatedAt)
        assertFalse(parsed.truncated)
        assertEquals(2, parsed.items.size)

        // Ordered by (scheduledDate, orderInDay, day)
        val first = parsed.items[0]
        assertEquals("M01:2026-12-07:1", first.planItemId)
        assertEquals("M01", first.moduleId)
        assertEquals("Git, GitHub and developer workflow", first.moduleName)
        assertEquals("2026-12-07", first.scheduledDate)
        assertEquals(1, first.day)
        assertEquals("D0001", first.sessionId)
        assertEquals("TOP0001", first.topicId)
        assertEquals("Repository basics", first.topicName)
        assertEquals("Session title", first.title)
        assertEquals("Phase 1 — Internship Preparation", first.phase)
        assertEquals("45 min", first.estimatedTime)
        assertEquals("Short focus note for that date", first.dayFocus)
        assertEquals(0, first.orderInDay)
        assertEquals(2, first.sessionsInDay)
        assertEquals("Short AI plan summary", first.planReason)
        assertEquals("epoch-1", first.sourceEpoch)
        assertEquals(1700000000000L, first.syncedAt)

        assertEquals("M01:2026-12-07:2", parsed.items[1].planItemId)
    }

    @Test
    fun handlesTruncatedAndEmptyAndInvalidDatesSafely() {
        val truncatedPayload = """
            {
              "plansSchemaVersion": 1,
              "reason": "plan-saved",
              "plannedCount": 250,
              "moduleCount": 4,
              "truncated": true,
              "items": []
            }
        """.trimIndent()
        val parsedTruncated = BytewisePlansParser.parsePayload(truncatedPayload, "ep-2")
        assertTrue(parsedTruncated.truncated)
        assertEquals(250, parsedTruncated.plannedCount)
        assertEquals(4, parsedTruncated.moduleCount)
        assertTrue(parsedTruncated.items.isEmpty())

        val mixedPayload = """
            {
              "plansSchemaVersion": 1,
              "reason": "plan-cleared",
              "truncated": false,
              "items": [
                {
                  "planItemId": "bad-date",
                  "scheduledDate": "not-a-date",
                  "day": 5,
                  "title": "Invalid"
                },
                {
                  "planItemId": "M02:2026-12-09:10",
                  "moduleId": "M02",
                  "scheduledDate": "2026-12-09T00:00:00Z",
                  "day": 10,
                  "title": "First copy"
                },
                {
                  "planItemId": "M02:2026-12-09:10",
                  "moduleId": "M02",
                  "scheduledDate": "2026-12-09",
                  "day": 10,
                  "title": "Latest copy"
                }
              ]
            }
        """.trimIndent()
        val parsedMixed = BytewisePlansParser.parsePayload(mixedPayload, "ep-2")
        assertEquals(1, parsedMixed.items.size)
        assertEquals("2026-12-09", parsedMixed.items[0].scheduledDate)
        assertEquals("Latest copy", parsedMixed.items[0].title)
        assertEquals("D0010", parsedMixed.items[0].sessionId)
        assertNull(BytewisePlansParser.normalizeDateIso("2026-99-99"))
    }

    @Test
    fun derivesLiveCompletionFromActiveCompletionsOnly() {
        val payload = """
            {
              "items": [
                { "planItemId": "p1", "scheduledDate": "2026-12-07", "day": 1, "sessionId": "D0001", "title": "A" },
                { "planItemId": "p2", "scheduledDate": "2026-12-07", "day": 2, "sessionId": "D0002", "title": "B" },
                { "planItemId": "p3", "scheduledDate": "2026-12-08", "day": 0, "sessionId": "CUSTOM_9", "title": "C" }
              ]
            }
        """.trimIndent()
        val items = BytewisePlansParser.parsePayload(payload, "ep").items

        assertTrue(BytewisePlansParser.isCompleted(items[0], setOf(1), emptySet()))
        assertFalse(BytewisePlansParser.isCompleted(items[1], setOf(1), setOf("D0001")))
        assertTrue(BytewisePlansParser.isCompleted(items[2], emptySet(), setOf("CUSTOM_9")))
        assertFalse(BytewisePlansParser.isCompleted(items[2], emptySet(), emptySet()))
    }

    @Test
    fun parsesEstimatedDurationStringsWithSafeFallback() {
        assertEquals(45, BytewisePlansParser.parseEstimatedMinutes("45 min"))
        assertEquals(90, BytewisePlansParser.parseEstimatedMinutes("1.5h"))
        assertEquals(90, BytewisePlansParser.parseEstimatedMinutes("1 hr 30 min"))
        assertEquals(45, BytewisePlansParser.parseEstimatedMinutes("30-45m"))
        assertEquals(120, BytewisePlansParser.parseEstimatedMinutes("2 hours"))
        assertEquals(60, BytewisePlansParser.parseEstimatedMinutes("", fallbackMinutes = 60))
        assertEquals(50, BytewisePlansParser.parseEstimatedMinutes("unparseable", fallbackMinutes = 50))
    }
}
