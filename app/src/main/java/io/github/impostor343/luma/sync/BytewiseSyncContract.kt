package io.github.impostor343.luma.sync

import android.net.Uri

/**
 * Exact offline two-way IPC contract between Luma (io.github.impostor343.luma)
 * and Bytewise (io.github.impostor343.cseroadmap).
 * Backward-compatible with Bytewise v1 (read-only) and enhanced for v2 two-way sync.
 */
object BytewiseSyncContract {
    const val SCHEMA_VERSION = 1
    const val SCHEMA_VERSION_V2 = 2
    const val PLANS_SCHEMA_VERSION = 1

    const val BYTEWISE_PACKAGE = "io.github.impostor343.cseroadmap"
    const val LUMA_PACKAGE = "io.github.impostor343.luma"

    const val BYTEWISE_AUTHORITY = "$BYTEWISE_PACKAGE.lumasync"
    const val LUMA_INGEST_AUTHORITY = "$LUMA_PACKAGE.bytewiseingest"

    val BYTEWISE_BASE_URI: Uri = Uri.parse("content://$BYTEWISE_AUTHORITY")
    val BYTEWISE_META_URI: Uri = Uri.parse("content://$BYTEWISE_AUTHORITY/meta")
    val BYTEWISE_EVENTS_URI: Uri = Uri.parse("content://$BYTEWISE_AUTHORITY/events")
    val BYTEWISE_SNAPSHOT_URI: Uri = Uri.parse("content://$BYTEWISE_AUTHORITY/snapshot")
    val BYTEWISE_PLANS_URI: Uri = Uri.parse("content://$BYTEWISE_AUTHORITY/plans")

    val LUMA_OUTBOUND_URI: Uri = Uri.parse("content://$LUMA_INGEST_AUTHORITY/outbound")

    // Bytewise -> Luma
    const val METHOD_INGEST_EVENT = "ingestEvent"
    // Luma -> Bytewise (v2 two-way push)
    const val METHOD_INGEST_LUMA_EVENT = "ingestLumaEvent"
    // Bytewise -> Luma (v2 pull ack)
    const val METHOD_ACK_OUTBOUND = "ackOutbound"

    const val KEY_SCHEMA_VERSION = "schemaVersion"
    const val KEY_SOURCE_APP = "sourceApp"
    const val KEY_SOURCE_EPOCH = "sourceEpoch"
    const val KEY_EVENT_ID = "eventId"
    const val KEY_EVENT_IDS = "eventIds"
    const val KEY_SEQ = "seq"
    const val KEY_EVENT_TYPE = "eventType"
    const val KEY_CREATED_AT = "createdAt"
    const val KEY_PAYLOAD_JSON = "payloadJson"

    const val KEY_STATUS = "status"
    const val KEY_APPLIED_SEQ = "appliedSeq"
    const val KEY_REASON = "reason"

    // Inbound event types (Bytewise -> Luma)
    const val EVENT_SESSION_COMPLETED = "SESSION_COMPLETED"
    const val EVENT_SESSION_REOPENED = "SESSION_REOPENED"
    const val EVENT_SNAPSHOT_RESET = "SNAPSHOT_RESET"
    const val EVENT_SNAPSHOT_READY = "SNAPSHOT_READY"
    const val EVENT_PLANS_UPDATED = "PLANS_UPDATED"
    const val EVENT_SESSION_REVIEW_UPDATED = "SESSION_REVIEW_UPDATED"
    const val EVENT_SESSION_NOTE_UPDATED = "SESSION_NOTE_UPDATED"

    // Outbound event types (Luma -> Bytewise)
    const val EVENT_LUMA_SESSION_COMPLETED = "LUMA_SESSION_COMPLETED"
    const val EVENT_LUMA_SESSION_REOPENED = "LUMA_SESSION_REOPENED"
    const val EVENT_LUMA_SESSION_SCHEDULED = "LUMA_SESSION_SCHEDULED"
    const val EVENT_LUMA_SESSION_REVIEW_SAVED = "LUMA_SESSION_REVIEW_SAVED"
    const val EVENT_LUMA_SESSION_MISSED = "LUMA_SESSION_MISSED"

    const val ACK_OK = "ACK"
    const val ACK_DUPLICATE = "ACK_DUPLICATE"
    const val ACK_NEED_FULL_SYNC = "NEED_FULL_SYNC"
    const val ACK_REJECTED = "REJECTED"
}
