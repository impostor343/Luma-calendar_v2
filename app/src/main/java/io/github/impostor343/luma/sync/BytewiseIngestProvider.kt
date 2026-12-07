package io.github.impostor343.luma.sync

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import io.github.impostor343.luma.data.db.BytewiseCompletionEntity
import io.github.impostor343.luma.data.db.BytewiseSyncEventLogEntity
import io.github.impostor343.luma.data.db.BytewiseSyncMetaEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/**
 * Exported signature-verified ContentProvider for bidirectional offline IPC with Bytewise.
 * Authority: io.github.impostor343.luma.bytewiseingest
 *
 * - call("ingestEvent"): receives push events from Bytewise (completions, reopens, plans, reviews/notes)
 * - query("/outbound"): exposes pending Luma -> Bytewise outbound events for pull catch-up
 * - call("ackOutbound"): marks pulled outbound event IDs as acknowledged by Bytewise
 */
class BytewiseIngestProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: return ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "no_context")
        BytewiseSyncAuth.enforceTrustedBytewiseCaller(ctx)

        val db = LumaDatabase.getInstance(ctx)
        val dao = db.bytewiseSyncDao()

        if (method == BytewiseSyncContract.METHOD_ACK_OUTBOUND) {
            val ids = parseEventIds(extras)
            if (ids.isEmpty()) return ackBundle(BytewiseSyncContract.ACK_OK)
            return runBlocking {
                dao.markOutboundEventsSynced(ids, System.currentTimeMillis())
                ackBundle(BytewiseSyncContract.ACK_OK)
            }
        }

        if (method != BytewiseSyncContract.METHOD_INGEST_EVENT) {
            return ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "unsupported_method")
        }
        if (extras == null) {
            return ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "missing_extras")
        }

        val schemaVersion = extras.getInt(BytewiseSyncContract.KEY_SCHEMA_VERSION, -1)
        val sourceApp = extras.getString(BytewiseSyncContract.KEY_SOURCE_APP).orEmpty()
        val sourceEpoch = extras.getString(BytewiseSyncContract.KEY_SOURCE_EPOCH).orEmpty()
        val eventId = extras.getString(BytewiseSyncContract.KEY_EVENT_ID).orEmpty()
        val seq = extras.getLong(BytewiseSyncContract.KEY_SEQ, 0L)
        val eventType = extras.getString(BytewiseSyncContract.KEY_EVENT_TYPE).orEmpty()
        val payloadJson = extras.getString(BytewiseSyncContract.KEY_PAYLOAD_JSON).orEmpty()

        if (schemaVersion !in BytewiseSyncContract.SCHEMA_VERSION..BytewiseSyncContract.SCHEMA_VERSION_V2 ||
            sourceApp != BytewiseSyncContract.BYTEWISE_PACKAGE ||
            eventId.isBlank() ||
            sourceEpoch.isBlank()
        ) {
            return ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "invalid_envelope")
        }

        return runBlocking {
            // 1. Idempotency check by permanent eventId
            val existing = dao.findEventById(eventId)
            if (existing != null) {
                return@runBlocking ackBundle(BytewiseSyncContract.ACK_DUPLICATE, appliedSeq = seq)
            }

            val currentEpoch = dao.getMetaValue("source_epoch").orEmpty()
            val nowIso = Instant.now().toString()
            val syncManager = BytewiseSyncManager(ctx)

            // 2. Apply PLANS_UPDATED push event (supports immediate inline replacement + truncated pull recovery)
            if (eventType == BytewiseSyncContract.EVENT_PLANS_UPDATED) {
                val parsedPlans = runCatching {
                    BytewisePlansParser.parsePayload(payloadJson, sourceEpoch)
                }.getOrElse {
                    return@runBlocking ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "malformed_plans_payload")
                }

                val epochChanged = currentEpoch.isNotBlank() && currentEpoch != sourceEpoch
                if (parsedPlans.truncated) {
                    dao.insertEventLog(
                        BytewiseSyncEventLogEntity(
                            eventId = eventId,
                            seq = seq,
                            sourceEpoch = sourceEpoch,
                            eventType = eventType,
                            completionId = 0L,
                            day = 0,
                            status = "PLANS_PULL_TRIGGERED"
                        )
                    )
                    if (epochChanged) {
                        syncManager.reconcileInBackground()
                    } else {
                        syncManager.reconcilePlansInBackground()
                    }
                    return@runBlocking ackBundle(BytewiseSyncContract.ACK_OK, appliedSeq = seq)
                }

                dao.replacePlannedLecturesAtomically(
                    records = parsedPlans.items,
                    plansHash = parsedPlans.plansHash,
                    plansUpdatedAt = parsedPlans.updatedAt.ifBlank { nowIso },
                    plansReason = parsedPlans.reason,
                    moduleCount = parsedPlans.moduleCount,
                    epoch = sourceEpoch,
                    syncedAtIso = nowIso
                )
                syncManager.materializePlannedLecturesToSchedule()
                dao.insertEventLog(
                    BytewiseSyncEventLogEntity(
                        eventId = eventId,
                        seq = seq,
                        sourceEpoch = sourceEpoch,
                        eventType = eventType,
                        completionId = 0L,
                        day = 0,
                        status = "APPLIED"
                    )
                )

                val prevSeq = dao.getMetaValue("last_applied_seq")?.toLongOrNull() ?: 0L
                if (seq > prevSeq) {
                    dao.putMeta(BytewiseSyncMetaEntity("last_applied_seq", seq.toString()))
                }
                if (epochChanged) {
                    syncManager.reconcileInBackground()
                }
                LumaWidgetUpdater.refreshAll(ctx)
                return@runBlocking ackBundle(BytewiseSyncContract.ACK_OK, appliedSeq = seq)
            }

            // 3. Apply inbound SESSION_REVIEW_UPDATED / SESSION_NOTE_UPDATED from Bytewise (v2)
            if (eventType == BytewiseSyncContract.EVENT_SESSION_REVIEW_UPDATED ||
                eventType == BytewiseSyncContract.EVENT_SESSION_NOTE_UPDATED
            ) {
                val applied = runCatching {
                    val obj = JSONObject(payloadJson)
                    val day = obj.optInt("day", 0)
                    val sessionId = obj.optString("sessionId", if (day > 0) "D${day.toString().padStart(4, '0')}" else "")
                    val planItemId = obj.optString("planItemId", "")
                    val sourceEventId = if (planItemId.isNotBlank()) BytewiseSyncManager.eventIdForPlan(planItemId) else "bw_day_$day"
                    val reviewId = obj.optString("reviewId").ifBlank { "rev_bw_${sessionId.ifBlank { day.toString() }}" }
                    val existingReview = db.reviewDao().getBySourceEventId(sourceEventId)
                        ?: db.reviewDao().getAllSnapshot().firstOrNull { it.id == reviewId }

                    val title = obj.optString("title").ifBlank {
                        existingReview?.title ?: if (day > 0) "Bytewise Day $day" else "Bytewise Session"
                    }
                    val dateIso = BytewisePlansParser.normalizeDateIso(obj.optString("dateIso"))
                        ?: existingReview?.dateIso
                        ?: LocalDate.now(LumaTime.zone()).toString()
                    val rating = obj.optDouble("rating", existingReview?.rating?.toDouble() ?: 4.0).toFloat().coerceIn(0f, 5f)
                    val understanding = obj.optInt("understandingRating", existingReview?.understandingRating ?: 4).coerceIn(0, 5)
                    val now = System.currentTimeMillis()

                    val entity = ReviewEntity(
                        id = existingReview?.id ?: reviewId,
                        title = title,
                        category = ReviewCategory.BYTEWISE.name,
                        dateIso = dateIso,
                        rating = rating,
                        writtenReview = obj.optString("writtenReview", existingReview?.writtenReview.orEmpty()),
                        goodThings = obj.optString("goodThings", existingReview?.goodThings.orEmpty()),
                        badThings = obj.optString("badThings", existingReview?.badThings.orEmpty()),
                        tagsCsv = obj.optString("tagsCsv", existingReview?.tagsCsv ?: listOfNotNull(sessionId.ifBlank { null }, "Bytewise").joinToString(", ")),
                        personalNotes = obj.optString("personalNotes", obj.optString("notes", existingReview?.personalNotes.orEmpty())),
                        understandingRating = understanding,
                        difficulty = obj.optString("difficulty", existingReview?.difficulty.orEmpty()),
                        keyTakeaways = obj.optString("keyTakeaways", existingReview?.keyTakeaways.orEmpty()),
                        whatWasLearned = obj.optString("whatWasLearned", existingReview?.whatWasLearned.orEmpty()),
                        needsRevision = obj.optBoolean("needsRevision", existingReview?.needsRevision ?: false),
                        sourceEventId = sourceEventId,
                        createdAt = existingReview?.createdAt ?: now,
                        updatedAt = now
                    )
                    db.reviewDao().upsert(entity)
                    dao.insertEventLog(
                        BytewiseSyncEventLogEntity(
                            eventId = eventId,
                            seq = seq,
                            sourceEpoch = sourceEpoch,
                            eventType = eventType,
                            completionId = 0L,
                            day = day,
                            status = "APPLIED"
                        )
                    )
                    true
                }.getOrDefault(false)

                return@runBlocking if (applied) {
                    val prevSeq = dao.getMetaValue("last_applied_seq")?.toLongOrNull() ?: 0L
                    if (seq > prevSeq) dao.putMeta(BytewiseSyncMetaEntity("last_applied_seq", seq.toString()))
                    ackBundle(BytewiseSyncContract.ACK_OK, appliedSeq = seq)
                } else {
                    ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "malformed_review_payload")
                }
            }

            // 4. Epoch reset / full snapshot triggers
            if (eventType == BytewiseSyncContract.EVENT_SNAPSHOT_RESET ||
                eventType == BytewiseSyncContract.EVENT_SNAPSHOT_READY ||
                (currentEpoch.isNotBlank() && currentEpoch != sourceEpoch)
            ) {
                dao.insertEventLog(
                    BytewiseSyncEventLogEntity(
                        eventId = eventId,
                        seq = seq,
                        sourceEpoch = sourceEpoch,
                        eventType = eventType,
                        completionId = 0L,
                        day = 0,
                        status = "FULL_SYNC_TRIGGERED"
                    )
                )
                syncManager.reconcileInBackground()
                return@runBlocking ackBundle(BytewiseSyncContract.ACK_OK, appliedSeq = seq)
            }

            // 5. Apply delta completion or reopen event
            if (eventType == BytewiseSyncContract.EVENT_SESSION_COMPLETED ||
                eventType == BytewiseSyncContract.EVENT_SESSION_REOPENED
            ) {
                val parsed = runCatching { parseRecordFromJson(payloadJson, sourceEpoch, eventType) }
                    .getOrElse {
                        return@runBlocking ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "malformed_payload")
                    }

                // Never overwrite newer records with older sync data
                val currentAll = dao.getAllCompletionsSnapshot()
                val existingRecord = currentAll.firstOrNull { it.completionId == parsed.completionId }
                val shouldApply = if (existingRecord == null) {
                    true
                } else {
                    val existingTs = existingRecord.reopenedAt ?: existingRecord.completedAt
                    val incomingTs = parsed.reopenedAt ?: parsed.completedAt
                    incomingTs >= existingTs
                }

                if (shouldApply) {
                    dao.upsertCompletion(parsed)
                    syncManager.reconcileCompletionsToLinkedEvents()
                }

                dao.insertEventLog(
                    BytewiseSyncEventLogEntity(
                        eventId = eventId,
                        seq = seq,
                        sourceEpoch = sourceEpoch,
                        eventType = eventType,
                        completionId = parsed.completionId,
                        day = parsed.day,
                        status = "APPLIED"
                    )
                )

                val prevSeq = dao.getMetaValue("last_applied_seq")?.toLongOrNull() ?: 0L
                dao.putMeta(BytewiseSyncMetaEntity("source_epoch", sourceEpoch))
                if (seq > prevSeq) {
                    dao.putMeta(BytewiseSyncMetaEntity("last_applied_seq", seq.toString()))
                }
                dao.putMeta(BytewiseSyncMetaEntity("last_sync_at", nowIso))
                dao.putMeta(BytewiseSyncMetaEntity("last_error", ""))
                dao.putMeta(BytewiseSyncMetaEntity("connection_status", "Connected & Synced"))

                LumaWidgetUpdater.refreshAll(ctx)
                return@runBlocking ackBundle(BytewiseSyncContract.ACK_OK, appliedSeq = seq)
            }

            ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "unknown_event_type")
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val ctx = context ?: return null
        BytewiseSyncAuth.enforceTrustedBytewiseCaller(ctx)
        if (uri.path != "/outbound") return null

        val dao = LumaDatabase.getInstance(ctx).bytewiseSyncDao()
        val pending = runBlocking { dao.getPendingOutboundEvents() }
        val cursor = MatrixCursor(
            arrayOf("event_id", "event_type", "day", "session_id", "plan_item_id", "payload_json", "created_at")
        )
        pending.forEach { evt ->
            cursor.addRow(
                arrayOf<Any>(
                    evt.eventId,
                    evt.eventType,
                    evt.day,
                    evt.sessionId,
                    evt.planItemId,
                    evt.payloadJson,
                    evt.createdAt
                )
            )
        }
        return cursor
    }

    private fun parseEventIds(extras: Bundle?): List<String> {
        if (extras == null) return emptyList()
        extras.getStringArrayList(BytewiseSyncContract.KEY_EVENT_IDS)?.let { list ->
            return list.filter { it.isNotBlank() }
        }
        val raw = extras.getString(BytewiseSyncContract.KEY_EVENT_IDS).orEmpty().trim()
        if (raw.isBlank()) {
            val single = extras.getString(BytewiseSyncContract.KEY_EVENT_ID).orEmpty().trim()
            return if (single.isBlank()) emptyList() else listOf(single)
        }
        if (raw.startsWith("[")) {
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            }.getOrDefault(emptyList())
        }
        return raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
    }

    private fun parseRecordFromJson(
        payloadJson: String,
        sourceEpoch: String,
        eventType: String
    ): BytewiseCompletionEntity {
        val obj = JSONObject(payloadJson)
        val completionId = obj.getLong("completionId")
        val day = obj.getInt("day")
        val reopenedAt = obj.optString("reopenedAt", "").ifBlank { null }
        val isActive = if (eventType == BytewiseSyncContract.EVENT_SESSION_REOPENED) {
            false
        } else {
            reopenedAt == null && obj.optBoolean("isActive", true)
        }
        return BytewiseCompletionEntity(
            completionId = completionId,
            day = day,
            sessionId = obj.optString("sessionId", "D${day.toString().padStart(4, '0')}"),
            moduleId = obj.optString("moduleId", ""),
            moduleName = obj.optString("moduleName", ""),
            topicId = obj.optString("topicId", ""),
            topicName = obj.optString("topicName", ""),
            title = obj.optString("title", "Day $day"),
            phase = obj.optString("phase", ""),
            completedAt = obj.optString("completedAt", Instant.now().toString()),
            localDate = obj.optString("localDate", ""),
            localTime = obj.optString("localTime", ""),
            reopenedAt = reopenedAt,
            isActive = isActive,
            sourceEpoch = sourceEpoch,
            syncedAt = System.currentTimeMillis()
        )
    }

    private fun ackBundle(status: String, appliedSeq: Long? = null, reason: String? = null): Bundle {
        return Bundle().apply {
            putString(BytewiseSyncContract.KEY_STATUS, status)
            if (appliedSeq != null) putLong(BytewiseSyncContract.KEY_APPLIED_SEQ, appliedSeq)
            if (!reason.isNullOrBlank()) putString(BytewiseSyncContract.KEY_REASON, reason)
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
