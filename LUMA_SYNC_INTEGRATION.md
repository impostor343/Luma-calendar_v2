# Bytewise <-> Luma Offline Local Synchronization (v1 & v2 Two-Way IPC)

Bytewise (`io.github.impostor343.cseroadmap`) owns the canonical curriculum (1,179 sessions, 42 modules, 344 topics, IndexedDB `java-roadmap`) and Luma (`io.github.impostor343.luma`) turns planned Bytewise sessions into first-class scheduled sessions with time limits, reminders, flash interruptions, scoring (+30/hr completed, -5 missed), and session reviews/notes. All communication happens completely offline via mutually signature-verified local Android IPC.

v2 is fully backward-compatible with v1 Bytewise installs: if Bytewise has not implemented `ingestLumaEvent` yet, Luma queues outbound events in Room (`bytewise_outbound_events`) and retries automatically.

---

## IPC Contract

### 1. Permissions & Package Visibility
- **Bytewise declares**: `io.github.impostor343.cseroadmap.permission.BYTEWISE_SYNC_READ` (`android:protectionLevel="signature"`).
- **Luma declares**: `io.github.impostor343.luma.permission.LUMA_SYNC_INGEST` (`android:protectionLevel="signature"`), and requests `<uses-permission android:name="io.github.impostor343.cseroadmap.permission.BYTEWISE_SYNC_READ" />`.
- **Both apps must be signed with the exact same keystore** (shared debug keystore for debug builds, shared release keystore for release builds). Both sides verify `Binder.getCallingUid()`, package name, `PackageManager.SIGNATURE_MATCH`, and SHA-256 certificate equality.

### 2. Immediate Event Push (Bytewise -> Luma)
Bytewise calls Luma's exported `ContentProvider`:
- **Authority**: `io.github.impostor343.luma.bytewiseingest`
- **Method**: `ingestEvent` via `ContentResolver.call(uri, "ingestEvent", null, extras)`
- **Extras Bundle**:
  - `schemaVersion` (`int`): `1` or `2`
  - `sourceApp` (`String`): `"io.github.impostor343.cseroadmap"`
  - `sourceEpoch` (`String`): UUID rotated on backup restore
  - `eventId` (`String`): UUID v4 (idempotency key)
  - `seq` (`long`): monotonic sequence number
  - `eventType` (`String`):
    - `"SESSION_COMPLETED"` | `"SESSION_REOPENED"` | `"SNAPSHOT_RESET"` | `"SNAPSHOT_READY"` | `"PLANS_UPDATED"` (v1 & v2)
    - `"SESSION_REVIEW_UPDATED"` | `"SESSION_NOTE_UPDATED"` (v2)
  - `createdAt` (`String`): UTC ISO-8601
  - `payloadJson` (`String`):
    - For completion events: JSON record preserving permanent `completionId`, `day`, `sessionId`, `moduleId`, `moduleName`, `topicId`, `topicName`, `title`, `phase`, `completedAt`, `localDate`, `localTime`, `reopenedAt`, `isActive`
    - For `"PLANS_UPDATED"`: JSON object containing `plansSchemaVersion` (`1`), `reason`, `plannedCount`, `moduleCount`, `plansHash`, `updatedAt`, `truncated` (`boolean`), and `items` array (`planItemId`, `moduleId`, `moduleName`, `scheduledDate`, `day`, `sessionId`, `topicId`, `topicName`, `title`, `phase`, `estimatedTime`, `dayFocus`, `orderInDay`, `sessionsInDay`, `planReason`, `planUpdatedAt`). When `truncated` is `false`, Luma replaces `bytewise_planned_lectures` atomically and auto-materializes scheduled sessions; when `truncated` is `true`, Luma acknowledges and triggers a background pull from `/plans`.
    - For `"SESSION_REVIEW_UPDATED"` / `"SESSION_NOTE_UPDATED"` (v2): JSON object with `day`, `sessionId`, `planItemId` (optional), `reviewId` (optional), `title`, `dateIso`, `rating` (0..5), `understandingRating` (0..5), `difficulty`, `writtenReview`, `keyTakeaways`, `whatWasLearned`, `needsRevision` (`boolean`), `personalNotes` (or `notes`), `goodThings`, `badThings`, `tagsCsv`.
- **Expected ACK Bundle returned by Luma**:
  - `status`: `"ACK"` | `"ACK_DUPLICATE"` | `"NEED_FULL_SYNC"` | `"REJECTED"`
  - `appliedSeq` (`long`, optional)
  - `reason` (`String`, optional)

### 3. Pull & Full-History Recovery (Luma -> Bytewise)
Bytewise serves `BytewiseSyncProvider` (authority `io.github.impostor343.cseroadmap.lumasync`, protected by `BYTEWISE_SYNC_READ`):
- `content://io.github.impostor343.cseroadmap.lumasync/meta` — `schema_version`, `source_app`, `ready`, `source_epoch`, `latest_seq`, `active_count`, `total_records`, `pending_outbox_count`, `snapshot_hash`, `updated_at`
- `content://io.github.impostor343.cseroadmap.lumasync/events?sinceSeq=0&epoch=<UUID>&limit=500` — incremental delta events ordered by `seq ASC`
- `content://io.github.impostor343.cseroadmap.lumasync/snapshot` — complete canonical completion history (active + reopened) ordered by `completion_id ASC`
- `content://io.github.impostor343.cseroadmap.lumasync/plans` — complete canonical list of planned Bytewise lectures

### 4. Immediate Event Push (Luma -> Bytewise, v2 Two-Way)
Luma calls Bytewise's `BytewiseSyncProvider` via `ContentResolver.call`:
- **URI**: `content://io.github.impostor343.cseroadmap.lumasync`
- **Method**: `"ingestLumaEvent"`
- **Extras Bundle**:
  - `schemaVersion` (`int`): `2`
  - `sourceApp` (`String`): `"io.github.impostor343.luma"`
  - `eventId` (`String`): unique idempotency key (e.g., `"luma_<uuid>"`)
  - `eventType` (`String`):
    1. `"LUMA_SESSION_COMPLETED"`: `{ planItemId, day, sessionId, title, completed: true, completedAt, localDate, localTime, sourceApp }`
    2. `"LUMA_SESSION_REOPENED"`: `{ planItemId, day, sessionId, title, completed: false, completedAt, localDate, localTime, reopenedAt, sourceApp }`
    3. `"LUMA_SESSION_SCHEDULED"`: `{ planItemId, day, sessionId, scheduledDate, startTimeMinutes, endTimeMinutes, durationLimitMinutes, remindBeforeMinutes, useFlashStart, useFlashEnd, alarmMode, updatedAt }`
    4. `"LUMA_SESSION_REVIEW_SAVED"`: `{ reviewId, planItemId, day, sessionId, title, dateIso, rating, understandingRating, difficulty, writtenReview, keyTakeaways, whatWasLearned, needsRevision, personalNotes, goodThings, badThings, tagsCsv, updatedAt }`
    5. `"LUMA_SESSION_MISSED"`: `{ planItemId, day, sessionId, scheduledDate, missedAt, penaltyPoints: -5 }`
  - `createdAt` (`long`): epoch millis
  - `payloadJson` (`String`): JSON payload above
- **Expected ACK Bundle returned by Bytewise**:
  - `status`: `"ACK"` | `"ACK_DUPLICATE"` | `"REJECTED"`
  - `reason` (`String`, optional — e.g. `"unsupported_method"` on v1 installs)

### 5. Pull Catch-Up Fallback (Bytewise -> Luma, v2 Two-Way)
If Bytewise was inactive or updated later, Bytewise can pull pending Luma outbound events from Luma's `BytewiseIngestProvider`:
- **Query**: `content://io.github.impostor343.luma.bytewiseingest/outbound`
  - Columns: `event_id`, `event_type`, `day`, `session_id`, `plan_item_id`, `payload_json`, `created_at`
- **Acknowledge**: `ContentResolver.call(Uri.parse("content://io.github.impostor343.luma.bytewiseingest"), "ackOutbound", null, extras)`
  - `extras`: `eventIds` (`ArrayList<String>` or JSON array string or comma-separated string) or single `eventId` (`String`)
  - Returns Bundle with `status = "ACK"`

---

## Building the Shared Release Keystore & Release APK

Never commit your private release keystore or passwords to GitHub.

### Step 1: Generate one shared release keystore locally (use for BOTH Bytewise and Luma)
```bash
keytool -genkeypair -v \
  -keystore bytewise-luma-shared-release.jks \
  -alias bytewise-luma \
  -keyalg RSA -keysize 4096 -validity 10000
```
Store `bytewise-luma-shared-release.jks` in a safe offline backup (password manager / encrypted drive).

### Step 2A: Build Release APK via GitHub Actions (Recommended)
1. Base64-encode the keystore locally:
   ```bash
   base64 -w 0 bytewise-luma-shared-release.jks > keystore.b64
   ```
2. Add these four repository **Actions Secrets** (Settings -> Secrets and variables -> Actions) in BOTH the Bytewise repo and the Luma repo:
   - `SHARED_RELEASE_KEYSTORE_B64` (contents of `keystore.b64`)
   - `SHARED_RELEASE_KEYSTORE_PASSWORD`
   - `SHARED_RELEASE_KEY_ALIAS` (e.g. `bytewise-luma`)
   - `SHARED_RELEASE_KEY_PASSWORD`
3. Delete local `keystore.b64`.
4. Go to **Actions -> Build Android APK -> Run workflow -> `build_type: release`**.
