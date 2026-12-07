package io.github.impostor343.luma.sync

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.os.Bundle
import io.github.impostor343.luma.data.db.BytewiseCompletionEntity
import io.github.impostor343.luma.data.db.BytewiseOutboundEventEntity
import io.github.impostor343.luma.data.db.BytewisePlannedLectureEntity
import io.github.impostor343.luma.data.db.BytewiseSessionLinkEntity
import io.github.impostor343.luma.data.db.BytewiseSyncEventLogEntity
import io.github.impostor343.luma.data.db.BytewiseSyncMetaEntity
import io.github.impostor343.luma.data.db.CalendarEventEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.db.ReminderRuleEntity
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.ReminderCategoryGroup
import io.github.impostor343.luma.data.prefs.LumaPreferences
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.reminders.ReminderScheduler
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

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
 * Offline bidirectional sync & scheduling engine for Bytewise <-> Luma.
 * Handles:
 * - Automatic startup/resume sync
 * - Incremental delta catch-up (/events, including PLANS_UPDATED)
 * - Full-history reconciliation (/snapshot + /plans)
 * - Auto-materializing Bytewise planned sessions into first-class Luma CalendarEventEntity + ReminderRuleEntity + End-Time Flash Checks
 * - Outbound two-way queue & immediate signature-verified push to Bytewise (completions, reopens, planned timing, reviews/notes, missed status)
 */
class BytewiseSyncManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val db = LumaDatabase.getInstance(appContext)
    private val dao = db.bytewiseSyncDao()
    private val prefs = LumaPreferences(appContext)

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
                materializePlannedLecturesToSchedule()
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
            // First try flushing any pending Luma -> Bytewise two-way updates
            val pushedCount = pushOutboundEventsToBytewise()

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
                    recordsSynced = pushedCount,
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
                // Preserve any unsynced local Luma completions that haven't been acknowledged by Bytewise yet
                val mergedSnapshot = mergeWithPendingLocalCompletions(snapshotList)
                dao.replaceSnapshotAtomically(
                    records = mergedSnapshot,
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
                materializePlannedLecturesToSchedule()
                reconcileCompletionsToLinkedEvents()
                LumaWidgetUpdater.refreshAll(appContext)
                return@withContext BytewiseSyncResult(
                    connected = true,
                    installed = true,
                    trustedSignature = true,
                    mode = "full_snapshot",
                    recordsSynced = mergedSnapshot.size + pushedCount,
                    pendingOutboxCount = remotePending,
                    message = "Full history synchronized (${mergedSnapshot.size} records)."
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

            materializePlannedLecturesToSchedule()
            reconcileCompletionsToLinkedEvents()

            dao.putMeta(BytewiseSyncMetaEntity("last_applied_seq", highestSeq.toString()))
            dao.putMeta(BytewiseSyncMetaEntity("snapshot_hash", remoteHash))
            dao.putMeta(BytewiseSyncMetaEntity("last_sync_at", nowIso))
            dao.putMeta(BytewiseSyncMetaEntity("last_error", ""))
            dao.putMeta(BytewiseSyncMetaEntity("connection_status", "Connected & Synced"))
            if (appliedCount > 0 || pushedCount > 0) {
                LumaWidgetUpdater.refreshAll(appContext)
            }

            BytewiseSyncResult(
                connected = true,
                installed = true,
                trustedSignature = true,
                mode = if (appliedCount > 0 || pushedCount > 0) "incremental" else "up_to_date",
                recordsSynced = appliedCount + pushedCount,
                pendingOutboxCount = remotePending,
                message = when {
                    appliedCount > 0 && pushedCount > 0 -> "Synced $appliedCount from Bytewise & pushed $pushedCount to Bytewise."
                    appliedCount > 0 -> "Synced $appliedCount new update(s) from Bytewise."
                    pushedCount > 0 -> "Pushed $pushedCount update(s) to Bytewise."
                    else -> "Bytewise progress is up to date."
                }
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
     * Converts synced Bytewise planned lectures into first-class Luma CalendarEventEntity + ReminderRuleEntity +
     * end-time flash checks, while preserving any user-customized timings and reminder settings.
     */
    suspend fun materializePlannedLecturesToSchedule(
        forceApplyDefaultsToUpcomingUncustomized: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val defaults = prefs.getBytewiseSessionDefaultsSync()
        val planned = dao.getAllPlannedLecturesSnapshot()
        val existingLinks = dao.getAllSessionLinksSnapshot().associateBy { it.planItemId }
        val allEvents = db.calendarEventDao().getAllSnapshot().associateBy { it.id }
        val activeCompletions = dao.getAllCompletionsSnapshot().filter { it.isActive }
        val activeDays = activeCompletions.map { it.day }.toSet()
        val activeSessionIds = activeCompletions.mapNotNull { it.sessionId.ifBlank { null } }.toSet()
        val todayIso = LocalDate.now(LumaTime.zone()).toString()

        val activePlanIds = planned.map { it.planItemId }.toSet()
        val byDate = planned.groupBy { it.scheduledDate }

        byDate.forEach { (dateIso, dayPlans) ->
            var cursorStart = defaults.defaultStartMinutes
            dayPlans.sortedWith(compareBy({ it.orderInDay }, { it.day }, { it.planItemId })).forEach { plan ->
                val eventId = eventIdForPlan(plan.planItemId)
                val existingLink = existingLinks[plan.planItemId]
                val existingEvent = allEvents[eventId]
                val completed = BytewisePlansParser.isCompleted(plan, activeDays, activeSessionIds)

                if (!defaults.autoSchedulePlanned && existingLink == null && existingEvent == null) {
                    return@forEach
                }

                val keepCustom = existingLink != null &&
                    (existingLink.userCustomizedTiming || (!forceApplyDefaultsToUpcomingUncustomized && existingEvent != null))

                val link: BytewiseSessionLinkEntity = if (keepCustom && existingLink != null) {
                    val effectiveDate = if (!completed && plan.scheduledDate != existingLink.scheduledDate && !existingLink.userCustomizedTiming) {
                        plan.scheduledDate
                    } else {
                        existingLink.scheduledDate
                    }
                    existingLink.copy(
                        day = plan.day,
                        sessionId = plan.sessionId,
                        scheduledDate = effectiveDate
                    )
                } else {
                    val duration = if (defaults.useEstimatedDuration) {
                        BytewisePlansParser.parseEstimatedMinutes(plan.estimatedTime, defaults.defaultDurationMinutes)
                    } else {
                        defaults.defaultDurationMinutes
                    }
                    val startMins = cursorStart.coerceIn(0, 23 * 60 + 30)
                    val endMins = (startMins + duration).coerceAtMost(24 * 60 - 1)
                    cursorStart = (endMins + 15).coerceAtMost(23 * 60)

                    BytewiseSessionLinkEntity(
                        planItemId = plan.planItemId,
                        calendarEventId = eventId,
                        day = plan.day,
                        sessionId = plan.sessionId,
                        scheduledDate = dateIso,
                        startTimeMinutes = startMins,
                        endTimeMinutes = endMins,
                        durationLimitMinutes = (endMins - startMins).coerceAtLeast(15),
                        remindBeforeMinutes = defaults.remindBeforeMinutes,
                        useNotification = defaults.useNotification,
                        useFlashStart = defaults.useFlashStart,
                        useFlashEnd = defaults.useFlashEnd,
                        soundEnabled = defaults.soundEnabled,
                        vibrateEnabled = defaults.vibrateEnabled,
                        alarmMode = defaults.alarmMode,
                        alarmSoundUri = defaults.alarmToneUri.ifBlank { null },
                        snoozeMinutes = defaults.snoozeMinutes,
                        linkedReviewId = existingLink?.linkedReviewId,
                        userCustomizedTiming = false,
                        updatedAt = System.currentTimeMillis()
                    )
                }

                val effectiveCompleted = completed || (existingEvent?.isCompleted == true)
                val title = if (plan.day > 0) "Day ${plan.day}: ${plan.title}" else plan.title
                val descParts = listOf(
                    plan.moduleName.takeIf { it.isNotBlank() }?.let { "Module: $it" },
                    plan.topicName.takeIf { it.isNotBlank() }?.let { "Topic: $it" },
                    plan.phase.takeIf { it.isNotBlank() },
                    plan.dayFocus.takeIf { it.isNotBlank() }?.let { "Focus: $it" }
                ).filterNotNull()

                val event = CalendarEventEntity(
                    id = eventId,
                    title = title,
                    description = descParts.joinToString("\n"),
                    category = EventCategory.BYTEWISE.name,
                    dateIso = link.scheduledDate,
                    startTimeMinutes = link.startTimeMinutes,
                    endTimeMinutes = link.endTimeMinutes,
                    location = plan.moduleId.ifBlank { "Bytewise" },
                    isCompleted = effectiveCompleted,
                    completedAt = existingEvent?.completedAt ?: if (effectiveCompleted) System.currentTimeMillis() else null,
                    isDeadline = false,
                    isRoutine = false,
                    earlyFinishEnabled = true,
                    colorHexOverride = existingEvent?.colorHexOverride,
                    createdAt = existingEvent?.createdAt ?: System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )

                dao.upsertSessionLink(link)
                db.calendarEventDao().upsert(event)

                val rules = buildRulesForLink(eventId, link)
                db.reminderRuleDao().deleteForEvent(eventId)
                if (rules.isNotEmpty()) db.reminderRuleDao().upsertAll(rules)

                if (effectiveCompleted || link.scheduledDate < todayIso) {
                    ReminderScheduler.cancelForEvent(appContext, eventId, rules)
                } else {
                    ReminderScheduler.scheduleForEvent(
                        context = appContext,
                        event = event,
                        rules = rules,
                        useFlashEnd = link.useFlashEnd,
                        snoozeMinutes = link.snoozeMinutes
                    )
                }
            }
        }

        // Remove stale auto-generated uncompleted plans that Bytewise cleared
        existingLinks.values.forEach { link ->
            if (!link.planItemId.startsWith("manual:") && link.planItemId !in activePlanIds) {
                val evt = allEvents[link.calendarEventId]
                if (evt != null && !evt.isCompleted && !link.userCustomizedTiming) {
                    val rules = db.reminderRuleDao().getForEvent(evt.id)
                    ReminderScheduler.cancelForEvent(appContext, evt.id, rules)
                    db.reminderRuleDao().deleteForEvent(evt.id)
                    db.calendarEventDao().deleteById(evt.id)
                    dao.deleteSessionLink(link.planItemId)
                }
            }
        }
    }

    /**
     * Ensures every Bytewise-linked CalendarEventEntity reflects the latest active completion state.
     */
    suspend fun reconcileCompletionsToLinkedEvents() = withContext(Dispatchers.IO) {
        val links = dao.getAllSessionLinksSnapshot()
        if (links.isEmpty()) return@withContext
        val activeCompletions = dao.getAllCompletionsSnapshot().filter { it.isActive }
        val activeDays = activeCompletions.map { it.day }.toSet()
        val activeSessionIds = activeCompletions.mapNotNull { it.sessionId.ifBlank { null } }.toSet()
        val now = System.currentTimeMillis()

        links.forEach { link ->
            val evt = db.calendarEventDao().getById(link.calendarEventId) ?: return@forEach
            val completedInBytewise = (link.day > 0 && link.day in activeDays) ||
                (link.sessionId.isNotBlank() && link.sessionId in activeSessionIds)
            if (completedInBytewise && !evt.isCompleted) {
                db.calendarEventDao().setCompleted(evt.id, true, now, now)
                ReminderScheduler.cancelForEvent(appContext, evt.id, db.reminderRuleDao().getForEvent(evt.id))
            }
        }
    }

    /**
     * User plans or updates timing, time limit, reminders, and flash interruption settings for any Bytewise session.
     */
    suspend fun saveBytewiseSessionPlan(
        planItemId: String,
        day: Int,
        sessionId: String,
        title: String,
        moduleName: String,
        topicName: String,
        phase: String,
        dayFocus: String,
        dateIso: String,
        startTimeMinutes: Int,
        endTimeMinutes: Int,
        remindBeforeMinutes: Int,
        useNotification: Boolean,
        useFlashStart: Boolean,
        useFlashEnd: Boolean,
        soundEnabled: Boolean,
        vibrateEnabled: Boolean,
        alarmMode: String,
        alarmSoundUri: String?,
        snoozeMinutes: Int,
        isCompleted: Boolean
    ): BytewiseSessionLinkEntity = withContext(Dispatchers.IO) {
        val safeStart = startTimeMinutes.coerceIn(0, 23 * 60 + 45)
        val safeEnd = endTimeMinutes.coerceIn(safeStart + 15, 24 * 60 - 1)
        val durationLimit = (safeEnd - safeStart).coerceAtLeast(15)
        val eventId = eventIdForPlan(planItemId)
        val existingLink = dao.getSessionLinkByPlanId(planItemId)
        val existingEvent = db.calendarEventDao().getById(eventId)
        val now = System.currentTimeMillis()

        val link = BytewiseSessionLinkEntity(
            planItemId = planItemId,
            calendarEventId = eventId,
            day = day,
            sessionId = sessionId,
            scheduledDate = dateIso,
            startTimeMinutes = safeStart,
            endTimeMinutes = safeEnd,
            durationLimitMinutes = durationLimit,
            remindBeforeMinutes = remindBeforeMinutes.coerceIn(0, 1440),
            useNotification = useNotification,
            useFlashStart = useFlashStart,
            useFlashEnd = useFlashEnd,
            soundEnabled = soundEnabled,
            vibrateEnabled = vibrateEnabled,
            alarmMode = alarmMode,
            alarmSoundUri = alarmSoundUri?.ifBlank { null },
            snoozeMinutes = snoozeMinutes.coerceIn(1, 60),
            linkedReviewId = existingLink?.linkedReviewId,
            userCustomizedTiming = true,
            updatedAt = now
        )

        val displayTitle = if (day > 0 && !title.startsWith("Day $day")) "Day $day: $title" else title
        val desc = listOf(
            moduleName.takeIf { it.isNotBlank() }?.let { "Module: $it" },
            topicName.takeIf { it.isNotBlank() }?.let { "Topic: $it" },
            phase.takeIf { it.isNotBlank() },
            dayFocus.takeIf { it.isNotBlank() }?.let { "Focus: $it" }
        ).filterNotNull().joinToString("\n")

        val event = CalendarEventEntity(
            id = eventId,
            title = displayTitle,
            description = desc,
            category = EventCategory.BYTEWISE.name,
            dateIso = dateIso,
            startTimeMinutes = safeStart,
            endTimeMinutes = safeEnd,
            location = "Bytewise",
            isCompleted = isCompleted,
            completedAt = if (isCompleted) (existingEvent?.completedAt ?: now) else null,
            earlyFinishEnabled = true,
            colorHexOverride = existingEvent?.colorHexOverride,
            createdAt = existingEvent?.createdAt ?: now,
            updatedAt = now
        )

        dao.upsertSessionLink(link)
        db.calendarEventDao().upsert(event)

        val rules = buildRulesForLink(eventId, link)
        db.reminderRuleDao().deleteForEvent(eventId)
        if (rules.isNotEmpty()) db.reminderRuleDao().upsertAll(rules)

        ReminderScheduler.cancelForEvent(appContext, eventId, rules)
        if (!isCompleted) {
            ReminderScheduler.scheduleForEvent(
                context = appContext,
                event = event,
                rules = rules,
                useFlashEnd = link.useFlashEnd,
                snoozeMinutes = link.snoozeMinutes
            )
        }

        val payload = JSONObject().apply {
            put("planItemId", planItemId)
            put("day", day)
            put("sessionId", sessionId)
            put("scheduledDate", dateIso)
            put("startTimeMinutes", safeStart)
            put("endTimeMinutes", safeEnd)
            put("durationLimitMinutes", durationLimit)
            put("remindBeforeMinutes", link.remindBeforeMinutes)
            put("useFlashStart", link.useFlashStart)
            put("useFlashEnd", link.useFlashEnd)
            put("alarmMode", link.alarmMode)
            put("updatedAt", Instant.ofEpochMilli(now).toString())
        }.toString()

        enqueueAndPushOutbound(
            eventType = BytewiseSyncContract.EVENT_LUMA_SESSION_SCHEDULED,
            day = day,
            sessionId = sessionId,
            planItemId = planItemId,
            payloadJson = payload
        )

        LumaWidgetUpdater.refreshAll(appContext)
        link
    }

    /**
     * Marks a Bytewise session completed or reopened from anywhere in Luma (Bytewise tab, Home, Calendar, or End-Time Flash).
     */
    suspend fun setBytewiseSessionCompleted(
        planItemId: String,
        day: Int,
        sessionId: String,
        title: String,
        moduleId: String = "",
        moduleName: String = "",
        topicId: String = "",
        topicName: String = "",
        phase: String = "",
        completed: Boolean
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val nowIso = Instant.ofEpochMilli(now).toString()
        val zone = LumaTime.zone()
        val todayDate = LocalDate.now(zone).toString()
        val localTimeStr = LocalTime.now(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
        val resolvedSessionId = sessionId.ifBlank { if (day > 0) "D${day.toString().padStart(4, '0')}" else planItemId }

        // 1. Update linked CalendarEventEntity(ies)
        val linksToUpdate = buildList {
            dao.getSessionLinkByPlanId(planItemId)?.let { add(it) }
            if (day > 0) addAll(dao.getSessionLinksForDay(day))
        }.distinctBy { it.planItemId }

        linksToUpdate.forEach { link ->
            db.calendarEventDao().setCompleted(link.calendarEventId, completed, if (completed) now else null, now)
            val evt = db.calendarEventDao().getById(link.calendarEventId)
            val rules = db.reminderRuleDao().getForEvent(link.calendarEventId)
            if (completed) {
                ReminderScheduler.cancelForEvent(appContext, link.calendarEventId, rules)
            } else if (evt != null) {
                ReminderScheduler.scheduleForEvent(
                    context = appContext,
                    event = evt,
                    rules = rules,
                    useFlashEnd = link.useFlashEnd,
                    snoozeMinutes = link.snoozeMinutes
                )
            }
        }

        // 2. Update local bytewise_completions replica immediately so UI & scoring reflect it right away
        val existingCompletion = (if (day > 0) dao.findCompletionByDay(day) else null)
            ?: dao.findCompletionBySessionId(resolvedSessionId)
        val localCompletionId = existingCompletion?.completionId
            ?: if (day > 0) -(day.toLong() * 1000L + 1L) else -(Math.abs(resolvedSessionId.hashCode()).toLong() + 10_000_000L)

        val updatedCompletion = BytewiseCompletionEntity(
            completionId = localCompletionId,
            day = day,
            sessionId = resolvedSessionId,
            moduleId = moduleId.ifBlank { existingCompletion?.moduleId.orEmpty() },
            moduleName = moduleName.ifBlank { existingCompletion?.moduleName.orEmpty() },
            topicId = topicId.ifBlank { existingCompletion?.topicId.orEmpty() },
            topicName = topicName.ifBlank { existingCompletion?.topicName.orEmpty() },
            title = title.ifBlank { existingCompletion?.title ?: "Day $day" },
            phase = phase.ifBlank { existingCompletion?.phase.orEmpty() },
            completedAt = if (completed) nowIso else (existingCompletion?.completedAt ?: nowIso),
            localDate = if (completed) todayDate else (existingCompletion?.localDate ?: todayDate),
            localTime = if (completed) localTimeStr else (existingCompletion?.localTime ?: localTimeStr),
            reopenedAt = if (completed) null else nowIso,
            isActive = completed,
            sourceEpoch = existingCompletion?.sourceEpoch ?: dao.getMetaValue("source_epoch").orEmpty(),
            syncedAt = now
        )
        dao.upsertCompletion(updatedCompletion)

        // 3. Enqueue two-way outbound event & push to Bytewise
        val payload = JSONObject().apply {
            put("planItemId", planItemId)
            put("day", day)
            put("sessionId", resolvedSessionId)
            put("title", updatedCompletion.title)
            put("completed", completed)
            put("completedAt", updatedCompletion.completedAt)
            put("localDate", updatedCompletion.localDate)
            put("localTime", updatedCompletion.localTime)
            if (!completed) put("reopenedAt", nowIso)
            put("sourceApp", BytewiseSyncContract.LUMA_PACKAGE)
        }.toString()

        enqueueAndPushOutbound(
            eventType = if (completed) BytewiseSyncContract.EVENT_LUMA_SESSION_COMPLETED else BytewiseSyncContract.EVENT_LUMA_SESSION_REOPENED,
            day = day,
            sessionId = resolvedSessionId,
            planItemId = planItemId,
            payloadJson = payload
        )
        LumaWidgetUpdater.refreshAll(appContext)
    }

    /**
     * Called from ReminderReceiver or Home/Calendar toggle when a CalendarEventEntity is marked done/undone.
     */
    suspend fun recordLumaCompletionForEvent(eventId: String, completed: Boolean) = withContext(Dispatchers.IO) {
        val link = dao.getSessionLinkByEventId(eventId) ?: return@withContext
        val plan = dao.getAllPlannedLecturesSnapshot().firstOrNull { it.planItemId == link.planItemId }
        val evt = db.calendarEventDao().getById(eventId)
        setBytewiseSessionCompleted(
            planItemId = link.planItemId,
            day = link.day,
            sessionId = link.sessionId,
            title = plan?.title ?: evt?.title.orEmpty(),
            moduleId = plan?.moduleId.orEmpty(),
            moduleName = plan?.moduleName.orEmpty(),
            topicId = plan?.topicId.orEmpty(),
            topicName = plan?.topicName.orEmpty(),
            phase = plan?.phase.orEmpty(),
            completed = completed
        )
    }

    /**
     * Called when user taps "Not Completed" on an end-of-session flash interruption for a Bytewise session.
     */
    suspend fun recordLumaMissedForEvent(eventId: String) = withContext(Dispatchers.IO) {
        val link = dao.getSessionLinkByEventId(eventId) ?: return@withContext
        val now = System.currentTimeMillis()
        val payload = JSONObject().apply {
            put("planItemId", link.planItemId)
            put("day", link.day)
            put("sessionId", link.sessionId)
            put("scheduledDate", link.scheduledDate)
            put("missedAt", Instant.ofEpochMilli(now).toString())
            put("penaltyPoints", -5)
        }.toString()
        enqueueAndPushOutbound(
            eventType = BytewiseSyncContract.EVENT_LUMA_SESSION_MISSED,
            day = link.day,
            sessionId = link.sessionId,
            planItemId = link.planItemId,
            payloadJson = payload
        )
        LumaWidgetUpdater.refreshAll(appContext)
    }

    /**
     * Saves a review/notes reference on the session link and queues a two-way LUMA_SESSION_REVIEW_SAVED event to Bytewise.
     */
    suspend fun recordBytewiseSessionReview(
        planItemId: String,
        day: Int,
        sessionId: String,
        review: ReviewEntity
    ) = withContext(Dispatchers.IO) {
        dao.getSessionLinkByPlanId(planItemId)?.let { link ->
            dao.upsertSessionLink(link.copy(linkedReviewId = review.id, updatedAt = System.currentTimeMillis()))
        }
        val resolvedSessionId = sessionId.ifBlank { if (day > 0) "D${day.toString().padStart(4, '0')}" else planItemId }
        val payload = JSONObject().apply {
            put("reviewId", review.id)
            put("planItemId", planItemId)
            put("day", day)
            put("sessionId", resolvedSessionId)
            put("title", review.title)
            put("dateIso", review.dateIso)
            put("rating", review.rating.toDouble())
            put("understandingRating", review.understandingRating)
            put("difficulty", review.difficulty)
            put("writtenReview", review.writtenReview)
            put("keyTakeaways", review.keyTakeaways)
            put("whatWasLearned", review.whatWasLearned)
            put("needsRevision", review.needsRevision)
            put("personalNotes", review.personalNotes)
            put("goodThings", review.goodThings)
            put("badThings", review.badThings)
            put("tagsCsv", review.tagsCsv)
            put("updatedAt", Instant.ofEpochMilli(review.updatedAt).toString())
        }.toString()

        enqueueAndPushOutbound(
            eventType = BytewiseSyncContract.EVENT_LUMA_SESSION_REVIEW_SAVED,
            day = day,
            sessionId = resolvedSessionId,
            planItemId = planItemId,
            payloadJson = payload
        )
    }

    private suspend fun enqueueAndPushOutbound(
        eventType: String,
        day: Int,
        sessionId: String,
        planItemId: String,
        payloadJson: String
    ) {
        val evt = BytewiseOutboundEventEntity(
            eventId = "luma_${UUID.randomUUID()}",
            eventType = eventType,
            day = day,
            sessionId = sessionId,
            planItemId = planItemId,
            payloadJson = payloadJson,
            createdAt = System.currentTimeMillis(),
            syncedToBytewise = false
        )
        dao.upsertOutboundEvent(evt)
        runCatching { pushOutboundEventsToBytewise() }
    }

    /**
     * Attempts immediate signature-verified push of all pending Luma -> Bytewise outbound events.
     * Gracefully keeps events queued if installed Bytewise is still v1 (without ingestLumaEvent).
     */
    suspend fun pushOutboundEventsToBytewise(): Int = withContext(Dispatchers.IO) {
        if (!BytewiseSyncAuth.isBytewiseInstalled(appContext) ||
            !BytewiseSyncAuth.isTrustedBytewiseInstalled(appContext)
        ) {
            return@withContext 0
        }
        val pending = dao.getPendingOutboundEvents()
        if (pending.isEmpty()) return@withContext 0

        val resolver = appContext.contentResolver
        var pushed = 0
        val now = System.currentTimeMillis()
        for (evt in pending) {
            val extras = Bundle().apply {
                putInt(BytewiseSyncContract.KEY_SCHEMA_VERSION, BytewiseSyncContract.SCHEMA_VERSION_V2)
                putString(BytewiseSyncContract.KEY_SOURCE_APP, BytewiseSyncContract.LUMA_PACKAGE)
                putString(BytewiseSyncContract.KEY_EVENT_ID, evt.eventId)
                putString(BytewiseSyncContract.KEY_EVENT_TYPE, evt.eventType)
                putLong(BytewiseSyncContract.KEY_CREATED_AT, evt.createdAt)
                putString(BytewiseSyncContract.KEY_PAYLOAD_JSON, evt.payloadJson)
            }
            val resp = runCatching {
                resolver.call(
                    BytewiseSyncContract.BYTEWISE_BASE_URI,
                    BytewiseSyncContract.METHOD_INGEST_LUMA_EVENT,
                    null,
                    extras
                )
            }.getOrNull() ?: break // Bytewise v1 or unavailable — stop trying this round cleanly

            val status = resp.getString(BytewiseSyncContract.KEY_STATUS).orEmpty()
            if (status == BytewiseSyncContract.ACK_OK || status == BytewiseSyncContract.ACK_DUPLICATE) {
                dao.markOutboundSynced(evt.eventId, now)
                pushed++
            } else if (resp.getString(BytewiseSyncContract.KEY_REASON) == "unsupported_method") {
                break // Bytewise v1 does not support v2 push yet; keep queued
            }
        }
        pushed
    }

    private suspend fun mergeWithPendingLocalCompletions(
        remoteSnapshot: List<BytewiseCompletionEntity>
    ): List<BytewiseCompletionEntity> {
        val pending = dao.getPendingOutboundEvents().filter {
            it.eventType == BytewiseSyncContract.EVENT_LUMA_SESSION_COMPLETED ||
                it.eventType == BytewiseSyncContract.EVENT_LUMA_SESSION_REOPENED
        }
        if (pending.isEmpty()) return remoteSnapshot
        val localExisting = dao.getAllCompletionsSnapshot()
        val out = remoteSnapshot.toMutableList()
        for (evt in pending) {
            val localMatch = localExisting.firstOrNull {
                (evt.day > 0 && it.day == evt.day) || (evt.sessionId.isNotBlank() && it.sessionId == evt.sessionId)
            } ?: continue
            val idx = out.indexOfFirst {
                (evt.day > 0 && it.day == evt.day) || (evt.sessionId.isNotBlank() && it.sessionId == evt.sessionId)
            }
            if (idx >= 0) {
                out[idx] = out[idx].copy(
                    isActive = localMatch.isActive,
                    reopenedAt = localMatch.reopenedAt,
                    completedAt = localMatch.completedAt,
                    localDate = localMatch.localDate,
                    localTime = localMatch.localTime
                )
            } else if (localMatch.isActive) {
                out.add(localMatch)
            }
        }
        return out
    }

    private fun buildRulesForLink(eventId: String, link: BytewiseSessionLinkEntity): List<ReminderRuleEntity> {
        val list = mutableListOf<ReminderRuleEntity>()
        if (link.remindBeforeMinutes > 0) {
            list.add(
                ReminderRuleEntity(
                    id = "${eventId}_before_${link.remindBeforeMinutes}",
                    eventId = eventId,
                    categoryGroup = ReminderCategoryGroup.BYTEWISE_SESSIONS.name,
                    offsetValue = link.remindBeforeMinutes,
                    offsetUnit = "MINUTES",
                    offsetMinutes = link.remindBeforeMinutes,
                    useNotification = link.useNotification,
                    useFlashInterruption = link.useFlashStart,
                    soundEnabled = link.soundEnabled,
                    vibrateEnabled = link.vibrateEnabled,
                    enabled = true,
                    alarmMode = link.alarmMode,
                    alarmSoundUri = link.alarmSoundUri
                )
            )
        }
        list.add(
            ReminderRuleEntity(
                id = "${eventId}_at_start",
                eventId = eventId,
                categoryGroup = ReminderCategoryGroup.BYTEWISE_SESSIONS.name,
                offsetValue = 0,
                offsetUnit = "MINUTES",
                offsetMinutes = 0,
                useNotification = link.useNotification,
                useFlashInterruption = link.useFlashStart,
                soundEnabled = link.soundEnabled,
                vibrateEnabled = link.vibrateEnabled,
                enabled = true,
                alarmMode = link.alarmMode,
                alarmSoundUri = link.alarmSoundUri
            )
        )
        return list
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

        fun eventIdForPlan(planItemId: String): String = "bw_plan_$planItemId"
    }
}
