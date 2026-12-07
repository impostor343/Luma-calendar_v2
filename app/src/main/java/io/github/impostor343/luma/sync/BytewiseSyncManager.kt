package io.github.impostor343.luma.sync

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import io.github.impostor343.luma.data.db.BytewiseCompletionEntity
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.BytewiseSyncEventLogEntity
import io.github.impostor343.luma.data.db.BytewiseSyncMetaEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant

data class BytewiseSyncResult(
    val connected: Boolean,
    val installed: Boolean,
    val trustedSignature: Boolean,
    val mode: String,
    val recordsSynced: Int,
    val pendingOutboxCount: Long,
    val message: String
)

/**
 * Offline read-only pull & reconciliation client for BytewiseSyncProvider.
 * Handles:
 * - Automatic startup/resume sync
 * - Incremental delta catch-up (/events, including PLANS_UPDATED)
 * - Full-history reconciliation (/snapshot + /plans) after missed events or backup restore epoch change
 * - Safe recovery after restarts/reboots with zero internet or cloud dependencies
 */
class BytewiseSyncManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val db = LumaDatabase.getInstance(appContext)
    private val dao = db.bytewiseSyncDao()

    fun reconcileInBackground() {
        syncScope.launch {
            reconcileNow()
        }
    }

    fun reconcilePlansInBackground() {
        syncScope.launch {
            reconcilePlansOnly()
        }
    }

    suspend fun reconcilePlansOnly(): Boolean = withContext(Dispatchers.IO) {
        if (!BytewiseSyncAuth.isBytewiseInstalled(appContext) ||
            !BytewiseSyncAuth.isTrustedBytewiseInstalled(appContext)
        ) {
            return@withContext false
        }
        runCatching {
            val resolver = appContext.contentResolver
            var remoteEpoch = dao.getMetaValue("source_epoch").orEmpty()
            var remotePlansHash = ""
            var remotePlansUpdatedAt = ""
            resolver.query(BytewiseSyncContract.BYTEWISE_META_URI, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    remoteEpoch = c.optStr("source_epoch", default = remoteEpoch)
                    remotePlansHash = c.optStr("plans_hash", "plansHash")
                    remotePlansUpdatedAt = c.optStr("plans_updated_at", "plansUpdatedAt", "updated_at")
                }
            }
            val pulled = pullPlansFromProvider(
                resolver = resolver,
                remoteEpoch = remoteEpoch,
                remotePlansHash = remotePlansHash,
                remotePlansUpdatedAt = remotePlansUpdatedAt,
                nowIso = Instant.now().toString()
            )
            if (pulled) {
                LumaWidgetUpdater.refreshAll(appContext)
            }
            pulled
        }.getOrDefault(false)
    }

    suspend fun reconcileNow(): BytewiseSyncResult = withContext(Dispatchers.IO) {
        val installed = BytewiseSyncAuth.isBytewiseInstalled(appContext)
        if (!installed) {
            dao.putMeta(BytewiseSyncMetaEntity("connection_status", "Bytewise not installed"))
            dao.putMeta(BytewiseSyncMetaEntity("pending_outbox_count", "0"))
            return@withContext BytewiseSyncResult(
                connected = false,
                installed = false,
                trustedSignature = false,
                mode = "not_installed",
                recordsSynced = 0,
                pendingOutboxCount = 0L,
                message = "Bytewise is not installed on this device. Install Bytewise signed with the shared keystore to sync learning progress automatically."
            )
        }

        val trusted = BytewiseSyncAuth.isTrustedBytewiseInstalled(appContext)
        if (!trusted) {
            dao.putMeta(BytewiseSyncMetaEntity("connection_status", "Signature mismatch"))
            dao.putMeta(BytewiseSyncMetaEntity("last_error", "Bytewise and Luma must share the same signing certificate"))
            return@withContext BytewiseSyncResult(
                connected = false,
                installed = true,
                trustedSignature = false,
                mode = "untrusted_signature",
                recordsSynced = 0,
                pendingOutboxCount = 0L,
                message = "Bytewise is installed, but signing certificates do not match. Sign both apps with the same keystore to enable offline sync."
            )
        }

        try {
            val resolver = appContext.contentResolver
            var remoteReady = false
            var remoteEpoch = ""
            var remoteLatestSeq = 0L
            var remotePending = 0L
            var remoteHash = ""
            var remotePlansHash = ""
            var remotePlansUpdatedAt = ""
            var remotePlannedCount: Int? = null

            resolver.query(BytewiseSyncContract.BYTEWISE_META_URI, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    remoteReady = c.getInt(c.getColumnIndexOrThrow("ready")) == 1
                    remoteEpoch = c.getString(c.getColumnIndexOrThrow("source_epoch")).orEmpty()
                    remoteLatestSeq = c.getLong(c.getColumnIndexOrThrow("latest_seq"))
                    remotePending = c.getLong(c.getColumnIndexOrThrow("pending_outbox_count"))
                    remoteHash = c.getString(c.getColumnIndexOrThrow("snapshot_hash")).orEmpty()
                    remotePlansHash = c.optStr("plans_hash", "plansHash")
                    remotePlansUpdatedAt = c.optStr("plans_updated_at", "plansUpdatedAt", "updated_at")
                    remotePlannedCount = c.optIntOrNull("planned_count", "plannedCount")
                }
            }

            dao.putMeta(BytewiseSyncMetaEntity("pending_outbox_count", remotePending.toString()))

            if (!remoteReady || remoteEpoch.isBlank()) {
                dao.putMeta(BytewiseSyncMetaEntity("connection_status", "Connected (waiting for Bytewise)"))
                return@withContext BytewiseSyncResult(
                    connected = true,
                    installed = true,
                    trustedSignature = true,
                    mode = "waiting",
                    recordsSynced = 0,
                    pendingOutboxCount = remotePending,
                    message = "Connected to Bytewise. Open Bytewise once to initialize its offline sync mirror."
                )
            }

            val localEpoch = dao.getMetaValue("source_epoch").orEmpty()
            val localHash = dao.getMetaValue("snapshot_hash").orEmpty()
            val localPlansHash = dao.getMetaValue("plans_hash").orEmpty()
            val localSeq = dao.getMetaValue("last_applied_seq")?.toLongOrNull() ?: 0L
            val nowIso = Instant.now().toString()

            val needsFullSnapshot = localEpoch.isBlank() ||
                localEpoch != remoteEpoch ||
                (remoteLatestSeq > localSeq && localSeq == 0L) ||
                (remoteHash.isNotBlank() && localHash.isNotBlank() && remoteHash != localHash && remoteLatestSeq == localSeq)

            if (needsFullSnapshot) {
                val snapshotList = mutableListOf<BytewiseCompletionEntity>()
                resolver.query(BytewiseSyncContract.BYTEWISE_SNAPSHOT_URI, null, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        snapshotList.add(
                            BytewiseCompletionEntity(
                                completionId = c.getLong(c.getColumnIndexOrThrow("completion_id")),
                                day = c.getInt(c.getColumnIndexOrThrow("day")),
                                sessionId = c.getString(c.getColumnIndexOrThrow("session_id")).orEmpty(),
                                moduleId = c.getString(c.getColumnIndexOrThrow("module_id")).orEmpty(),
                                moduleName = c.getString(c.getColumnIndexOrThrow("module_name")).orEmpty(),
                                topicId = c.getString(c.getColumnIndexOrThrow("topic_id")).orEmpty(),
                                topicName = c.getString(c.getColumnIndexOrThrow("topic_name")).orEmpty(),
                                title = c.getString(c.getColumnIndexOrThrow("title")).orEmpty(),
                                phase = c.getString(c.getColumnIndexOrThrow("phase")).orEmpty(),
                                completedAt = c.getString(c.getColumnIndexOrThrow("completed_at")).orEmpty(),
                                localDate = c.getString(c.getColumnIndexOrThrow("local_date")).orEmpty(),
                                localTime = c.getString(c.getColumnIndexOrThrow("local_time")).orEmpty(),
                                reopenedAt = c.getString(c.getColumnIndexOrThrow("reopened_at")),
                                isActive = c.getInt(c.getColumnIndexOrThrow("is_active")) == 1,
                                sourceEpoch = remoteEpoch,
                                syncedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
                dao.replaceSnapshotAtomically(
                    records = snapshotList,
                    epoch = remoteEpoch,
                    latestSeq = remoteLatestSeq,
                    snapshotHash = remoteHash,
                    syncedAtIso = nowIso
                )
                pullPlansFromProvider(
                    resolver = resolver,
                    remoteEpoch = remoteEpoch,
                    remotePlansHash = remotePlansHash,
                    remotePlansUpdatedAt = remotePlansUpdatedAt,
                    nowIso = nowIso
                )
                LumaWidgetUpdater.refreshAll(appContext)
                return@withContext BytewiseSyncResult(
                    connected = true,
                    installed = true,
                    trustedSignature = true,
                    mode = "full_snapshot",
                    recordsSynced = snapshotList.size,
                    pendingOutboxCount = remotePending,
                    message = "Full history synchronized (${snapshotList.size} records)."
                )
            }

            // Incremental delta catch-up
            var appliedCount = 0
            var highestSeq = localSeq
            var needsPlansPull = (remotePlansHash.isNotBlank() && remotePlansHash != localPlansHash) ||
                (remotePlannedCount != null && remotePlannedCount != dao.getAllPlannedLecturesSnapshot().size)

            if (remoteLatestSeq > localSeq) {
                val deltaUri = BytewiseSyncContract.BYTEWISE_EVENTS_URI.buildUpon()
                    .appendQueryParameter("sinceSeq", localSeq.toString())
                    .appendQueryParameter("epoch", remoteEpoch)
                    .appendQueryParameter("limit", "500")
                    .build()

                resolver.query(deltaUri, null, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val seq = c.getLong(c.getColumnIndexOrThrow("seq"))
                        val eventId = c.getString(c.getColumnIndexOrThrow("event_id")).orEmpty()
                        val eventType = c.getString(c.getColumnIndexOrThrow("event_type")).orEmpty()
                        val payloadJson = c.getString(c.getColumnIndexOrThrow("payload_json")).orEmpty()
                        if (eventId.isBlank() || dao.findEventById(eventId) != null) {
                            if (seq > highestSeq) highestSeq = seq
                            continue
                        }
                        if (eventType == BytewiseSyncContract.EVENT_PLANS_UPDATED) {
                            val parsedPlans = runCatching {
                                BytewisePlansParser.parsePayload(payloadJson, remoteEpoch)
                            }.getOrNull()
                            if (parsedPlans != null) {
                                if (parsedPlans.truncated) {
                                    needsPlansPull = true
                                } else {
                                    dao.replacePlannedLecturesAtomically(
                                        records = parsedPlans.items,
                                        plansHash = parsedPlans.plansHash,
                                        plansUpdatedAt = parsedPlans.updatedAt.ifBlank { nowIso },
                                        plansReason = parsedPlans.reason,
                                        moduleCount = parsedPlans.moduleCount,
                                        epoch = remoteEpoch,
                                        syncedAtIso = nowIso
                                    )
                                    needsPlansPull = false
                                }
                                dao.insertEventLog(
                                    BytewiseSyncEventLogEntity(
                                        eventId = eventId,
                                        seq = seq,
                                        sourceEpoch = remoteEpoch,
                                        eventType = eventType,
                                        completionId = 0L,
                                        day = 0,
                                        status = if (parsedPlans.truncated) "PLANS_PULL_QUEUED" else "PULLED"
                                    )
                                )
                                appliedCount++
                            }
                        } else if (eventType == BytewiseSyncContract.EVENT_SESSION_COMPLETED ||
                            eventType == BytewiseSyncContract.EVENT_SESSION_REOPENED
                        ) {
                            val obj = JSONObject(payloadJson)
                            val reopenedAt = obj.optString("reopenedAt", "").ifBlank { null }
                            val entity = BytewiseCompletionEntity(
                                completionId = obj.getLong("completionId"),
                                day = obj.getInt("day"),
                                sessionId = obj.optString("sessionId", ""),
                                moduleId = obj.optString("moduleId", ""),
                                moduleName = obj.optString("moduleName", ""),
                                topicId = obj.optString("topicId", ""),
                                topicName = obj.optString("topicName", ""),
                                title = obj.optString("title", ""),
                                phase = obj.optString("phase", ""),
                                completedAt = obj.optString("completedAt", nowIso),
                                localDate = obj.optString("localDate", ""),
                                localTime = obj.optString("localTime", ""),
                                reopenedAt = reopenedAt,
                                isActive = eventType != BytewiseSyncContract.EVENT_SESSION_REOPENED && reopenedAt == null,
                                sourceEpoch = remoteEpoch,
                                syncedAt = System.currentTimeMillis()
                            )
                            dao.upsertCompletion(entity)
                            dao.insertEventLog(
                                BytewiseSyncEventLogEntity(
                                    eventId = eventId,
                                    seq = seq,
                                    sourceEpoch = remoteEpoch,
                                    eventType = eventType,
                                    completionId = entity.completionId,
                                    day = entity.day,
                                    status = "PULLED"
                                )
                            )
                            appliedCount++
                        }
                        if (seq > highestSeq) highestSeq = seq
                    }
                }
            }

            if (needsPlansPull) {
                val pulled = pullPlansFromProvider(
                    resolver = resolver,
                    remoteEpoch = remoteEpoch,
                    remotePlansHash = remotePlansHash,
                    remotePlansUpdatedAt = remotePlansUpdatedAt,
                    nowIso = nowIso
                )
                if (pulled) appliedCount++
            }

            dao.putMeta(BytewiseSyncMetaEntity("last_applied_seq", highestSeq.toString()))
            dao.putMeta(BytewiseSyncMetaEntity("snapshot_hash", remoteHash))
            dao.putMeta(BytewiseSyncMetaEntity("last_sync_at", nowIso))
            dao.putMeta(BytewiseSyncMetaEntity("last_error", ""))
            dao.putMeta(BytewiseSyncMetaEntity("connection_status", "Connected & Synced"))
            if (appliedCount > 0) {
                LumaWidgetUpdater.refreshAll(appContext)
            }

            BytewiseSyncResult(
                connected = true,
                installed = true,
                trustedSignature = true,
                mode = if (appliedCount > 0) "incremental" else "up_to_date",
                recordsSynced = appliedCount,
                pendingOutboxCount = remotePending,
                message = if (appliedCount > 0) "Synced $appliedCount new update(s) from Bytewise." else "Bytewise progress is up to date."
            )
        } catch (ex: SecurityException) {
            dao.putMeta(BytewiseSyncMetaEntity("connection_status", "Permission denied"))
            dao.putMeta(BytewiseSyncMetaEntity("last_error", ex.message ?: "Signature authorization failed"))
            BytewiseSyncResult(
                connected = false,
                installed = true,
                trustedSignature = false,
                mode = "security_error",
                recordsSynced = 0,
                pendingOutboxCount = 0L,
                message = "Sync blocked by signature check. Ensure both apps are signed with the same keystore."
            )
        } catch (ex: Exception) {
            dao.putMeta(BytewiseSyncMetaEntity("connection_status", "Temporarily unavailable"))
            dao.putMeta(BytewiseSyncMetaEntity("last_error", ex.message ?: ex.javaClass.simpleName))
            BytewiseSyncResult(
                connected = false,
                installed = true,
                trustedSignature = true,
                mode = "error",
                recordsSynced = 0,
                pendingOutboxCount = 0L,
                message = "Sync paused (${ex.javaClass.simpleName}). Will retry automatically."
            )
        }
    }

    /**
     * Pulls the complete Planned Bytewise Lectures table from BytewiseSyncProvider's /plans endpoint
     * when available. Gracefully returns false if the installed Bytewise build does not expose /plans.
     */
    private suspend fun pullPlansFromProvider(
        resolver: ContentResolver,
        remoteEpoch: String,
        remotePlansHash: String,
        remotePlansUpdatedAt: String,
        nowIso: String
    ): Boolean {
        val cursor = runCatching {
            resolver.query(BytewiseSyncContract.BYTEWISE_PLANS_URI, null, null, null, null)
        }.getOrNull() ?: return false

        val items = LinkedHashMap<String, BytewisePlannedLectureEntity>()
        val nowMs = System.currentTimeMillis()
        var reason = ""
        cursor.use { c ->
            var idx = 0
            while (c.moveToNext()) {
                val rawDate = c.optStr("scheduled_date", "scheduledDate")
                val dateIso = BytewisePlansParser.normalizeDateIso(rawDate) ?: continue
                val moduleId = c.optStr("module_id", "moduleId")
                val day = c.optInt("day", default = 0).coerceAtLeast(0)
                val fallbackId = "$moduleId:$dateIso:${if (day > 0) day else idx}"
                val planItemId = c.optStr("plan_item_id", "planItemId").ifBlank { fallbackId }
                val sessionId = c.optStr("session_id", "sessionId").ifBlank {
                    if (day > 0) "D${day.toString().padStart(4, '0')}" else ""
                }
                val title = c.optStr("title").ifBlank {
                    if (day > 0) "Day $day Session" else "Planned Lecture"
                }
                val itemReason = c.optStr("plan_reason", "planReason")
                if (reason.isBlank() && itemReason.isNotBlank()) reason = itemReason

                items[planItemId] = BytewisePlannedLectureEntity(
                    planItemId = planItemId,
                    moduleId = moduleId,
                    moduleName = c.optStr("module_name", "moduleName"),
                    scheduledDate = dateIso,
                    day = day,
                    sessionId = sessionId,
                    topicId = c.optStr("topic_id", "topicId"),
                    topicName = c.optStr("topic_name", "topicName"),
                    title = title,
                    phase = c.optStr("phase"),
                    estimatedTime = c.optStr("estimated_time", "estimatedTime"),
                    dayFocus = c.optStr("day_focus", "dayFocus"),
                    orderInDay = c.optInt("order_in_day", "orderInDay", default = idx).coerceAtLeast(0),
                    sessionsInDay = c.optInt("sessions_in_day", "sessionsInDay", default = 1).coerceAtLeast(1),
                    planReason = itemReason,
                    planUpdatedAt = c.optStr("plan_updated_at", "planUpdatedAt").ifBlank { remotePlansUpdatedAt },
                    sourceEpoch = remoteEpoch,
                    syncedAt = nowMs
                )
                idx++
            }
        }

        val sorted = items.values.sortedWith(
            compareBy<BytewisePlannedLectureEntity> { it.scheduledDate }
                .thenBy { it.orderInDay }
                .thenBy { it.day }
                .thenBy { it.planItemId }
        )
        val moduleCount = sorted.mapNotNull { it.moduleId.ifBlank { null } }.distinct().size
        dao.replacePlannedLecturesAtomically(
            records = sorted,
            plansHash = remotePlansHash,
            plansUpdatedAt = remotePlansUpdatedAt.ifBlank { nowIso },
            plansReason = reason.ifBlank { "pulled" },
            moduleCount = moduleCount,
            epoch = remoteEpoch,
            syncedAtIso = nowIso
        )
        return true
    }

    private fun Cursor.optStr(vararg names: String, default: String = ""): String {
        for (name in names) {
            val idx = getColumnIndex(name)
            if (idx >= 0 && !isNull(idx)) {
                return getString(idx)?.trim().orEmpty()
            }
        }
        return default
    }

    private fun Cursor.optInt(vararg names: String, default: Int = 0): Int {
        for (name in names) {
            val idx = getColumnIndex(name)
            if (idx >= 0 && !isNull(idx)) {
                return getInt(idx)
            }
        }
        return default
    }

    private fun Cursor.optIntOrNull(vararg names: String): Int? {
        for (name in names) {
            val idx = getColumnIndex(name)
            if (idx >= 0 && !isNull(idx)) {
                return getInt(idx)
            }
        }
        return null
    }

    fun launchBytewiseApp(): Boolean {
        val intent = appContext.packageManager.getLaunchIntentForPackage(BytewiseSyncContract.BYTEWISE_PACKAGE)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
        return true
    }

    companion object {
        private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
