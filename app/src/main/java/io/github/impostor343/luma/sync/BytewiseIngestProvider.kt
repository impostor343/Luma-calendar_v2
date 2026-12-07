package io.github.impostor343.luma.sync

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import io.github.impostor343.luma.data.db.BytewiseCompletionEntity
import io.github.impostor343.luma.data.db.BytewiseSyncEventLogEntity
import io.github.impostor343.luma.data.db.BytewiseSyncMetaEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.time.Instant

/**
 * Exported signature-verified ContentProvider receiving immediate push events from Bytewise.
 * Authority: io.github.impostor343.luma.bytewiseingest
 */
class BytewiseIngestProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx = context ?: return ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "no_context")
        BytewiseSyncAuth.enforceTrustedBytewiseCaller(ctx)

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

        if (schemaVersion != BytewiseSyncContract.SCHEMA_VERSION ||
            sourceApp != BytewiseSyncContract.BYTEWISE_PACKAGE ||
            eventId.isBlank() ||
            sourceEpoch.isBlank()
        ) {
            return ackBundle(BytewiseSyncContract.ACK_REJECTED, reason = "invalid_envelope")
        }

        val db = LumaDatabase.getInstance(ctx)
        val dao = db.bytewiseSyncDao()

        return runBlocking {
            // 1. Idempotency check by permanent eventId
            val existing = dao.findEventById(eventId)
            if (existing != null) {
                return@runBlocking ackBundle(BytewiseSyncContract.ACK_DUPLICATE, appliedSeq = seq)
            }

            val currentEpoch = dao.getMetaValue("source_epoch").orEmpty()
            val nowIso = Instant.now().toString()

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
                        BytewiseSyncManager(ctx).reconcileInBackground()
                    } else {
                        BytewiseSyncManager(ctx).reconcilePlansInBackground()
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
                    BytewiseSyncManager(ctx).reconcileInBackground()
                }
                LumaWidgetUpdater.refreshAll(ctx)
                return@runBlocking ackBundle(BytewiseSyncContract.ACK_OK, appliedSeq = seq)
            }

            // 3. Epoch reset / full snapshot triggers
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
                BytewiseSyncManager(ctx).reconcileInBackground()
                return@runBlocking ackBundle(BytewiseSyncContract.ACK_OK, appliedSeq = seq)
            }

            // 4. Apply delta completion or reopen event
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

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
