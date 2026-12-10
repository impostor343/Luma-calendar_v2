package io.github.impostor343.luma.domain

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.reminders.AutoBackupReceiver
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class AutoBackupConfig(
    val enabled: Boolean = false,
    val dayOfWeek: Int = Calendar.SUNDAY, // Calendar.SUNDAY (1) .. Calendar.SATURDAY (7)
    val hour: Int = 2,
    val minute: Int = 0,
    val treeUri: String = "",
    val lastFileUri: String = "",
    val lastFileName: String = "",
    val lastBackupMs: Long = 0L,
    val lastStatus: String = ""
)

object AutoBackupManager {
    private const val PREFS = "luma_auto_backup"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DAY_OF_WEEK = "day_of_week"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_TREE_URI = "tree_uri"
    private const val KEY_LAST_FILE_URI = "last_file_uri"
    private const val KEY_LAST_FILE_NAME = "last_file_name"
    private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
    private const val KEY_LAST_STATUS = "last_status"

    private const val REQ_CODE = 88421
    private const val WEEK_MS = 7L * 24L * 60L * 60L * 1000L
    const val FILE_PREFIX = "luma-auto-backup-"
    const val FILE_SUFFIX = ".json"

    fun loadConfig(context: Context): AutoBackupConfig {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AutoBackupConfig(
            enabled = p.getBoolean(KEY_ENABLED, false),
            dayOfWeek = p.getInt(KEY_DAY_OF_WEEK, Calendar.SUNDAY).coerceIn(Calendar.SUNDAY, Calendar.SATURDAY),
            hour = p.getInt(KEY_HOUR, 2).coerceIn(0, 23),
            minute = p.getInt(KEY_MINUTE, 0).coerceIn(0, 59),
            treeUri = p.getString(KEY_TREE_URI, "").orEmpty(),
            lastFileUri = p.getString(KEY_LAST_FILE_URI, "").orEmpty(),
            lastFileName = p.getString(KEY_LAST_FILE_NAME, "").orEmpty(),
            lastBackupMs = p.getLong(KEY_LAST_BACKUP_MS, 0L),
            lastStatus = p.getString(KEY_LAST_STATUS, "").orEmpty()
        )
    }

    fun updateSchedule(
        context: Context,
        enabled: Boolean? = null,
        dayOfWeek: Int? = null,
        hour: Int? = null,
        minute: Int? = null,
        treeUri: String? = null
    ): AutoBackupConfig {
        val app = context.applicationContext
        val current = loadConfig(app)
        val next = current.copy(
            enabled = enabled ?: current.enabled,
            dayOfWeek = (dayOfWeek ?: current.dayOfWeek).coerceIn(Calendar.SUNDAY, Calendar.SATURDAY),
            hour = (hour ?: current.hour).coerceIn(0, 23),
            minute = (minute ?: current.minute).coerceIn(0, 59),
            treeUri = treeUri ?: current.treeUri
        )
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, next.enabled)
            .putInt(KEY_DAY_OF_WEEK, next.dayOfWeek)
            .putInt(KEY_HOUR, next.hour)
            .putInt(KEY_MINUTE, next.minute)
            .putString(KEY_TREE_URI, next.treeUri)
            .apply()

        if (next.enabled) schedule(app) else cancel(app)
        return next
    }

    fun defaultBackupDir(context: Context): File {
        val app = context.applicationContext
        return app.getExternalFilesDir("backups") ?: File(app.filesDir, "backups")
    }

    fun buildBackupFileName(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US)
        return "$FILE_PREFIX${fmt.format(Date(nowMs))}$FILE_SUFFIX"
    }

    /**
     * Pure, deterministic single-file rotation helper for local filesystem backups:
     * 1. Writes the new backup JSON completely first.
     * 2. Only after the new file exists and is non-empty, deletes [previousFilePath] and
     *    any older `luma-auto-backup-*.json` files in [dir].
     * Never deletes non-auto-backup files.
     */
    fun rotateLocalBackupFile(
        dir: File,
        jsonContent: String,
        fileName: String,
        previousFilePath: String? = null
    ): Pair<File, Int> {
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, fileName)
        val temp = File(dir, "$fileName.tmp")
        temp.writeText(jsonContent, Charsets.UTF_8)
        if (target.exists()) target.delete()
        val moved = temp.renameTo(target)
        if (!moved) {
            target.writeText(jsonContent, Charsets.UTF_8)
            temp.delete()
        }
        check(target.exists() && target.length() > 0L) { "Failed to write backup file." }

        var deletedCount = 0
        if (!previousFilePath.isNullOrBlank()) {
            val prev = File(previousFilePath)
            if (prev.exists() && prev.canonicalPath != target.canonicalPath) {
                if (prev.delete()) deletedCount++
            }
        }
        dir.listFiles()?.forEach { f ->
            if (f.isFile &&
                f.name.startsWith(FILE_PREFIX) &&
                f.name.endsWith(FILE_SUFFIX) &&
                f.canonicalPath != target.canonicalPath
            ) {
                if (f.delete()) deletedCount++
            }
        }
        return target to deletedCount
    }

    private fun writeAndRotateSafBackup(
        context: Context,
        treeUriString: String,
        jsonContent: String,
        fileName: String,
        previousDocUri: String
    ): Pair<String, Int> {
        val cr = context.contentResolver
        val treeUri = Uri.parse(treeUriString)
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)

        val createdUri = DocumentsContract.createDocument(cr, parentDocUri, "application/json", fileName)
            ?: throw IllegalStateException("Could not create backup file in selected folder.")

        cr.openOutputStream(createdUri, "wt")?.use { out ->
            out.write(jsonContent.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: throw IllegalStateException("Could not write to selected backup folder.")

        var deleted = 0
        val createdUriStr = createdUri.toString()

        // Delete explicitly tracked previous file first
        if (previousDocUri.isNotBlank() && previousDocUri != createdUriStr && previousDocUri.startsWith("content://")) {
            runCatching {
                if (DocumentsContract.deleteDocument(cr, Uri.parse(previousDocUri))) deleted++
            }
        }

        // Also clean up any older luma-auto-backup-*.json files in the same folder
        runCatching {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            cr.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    if (name.startsWith(FILE_PREFIX) && name.endsWith(FILE_SUFFIX)) {
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        if (childUri.toString() != createdUriStr) {
                            runCatching {
                                if (DocumentsContract.deleteDocument(cr, childUri)) deleted++
                            }
                        }
                    }
                }
            }
        }
        return createdUriStr to deleted
    }

    suspend fun runAutoBackupNow(context: Context): Result<String> {
        val app = context.applicationContext
        val cfg = loadConfig(app)
        val nowMs = System.currentTimeMillis()
        val fileName = buildBackupFileName(nowMs)

        return runCatching {
            val db = LumaDatabase.getInstance(app)
            val manager = BackupManager(db, File(app.filesDir, "covers"))
            val json = manager.exportJson()

            val (savedUri, deletedOld, locationLabel) = if (cfg.treeUri.isNotBlank()) {
                runCatching {
                    val (uriStr, delCount) = writeAndRotateSafBackup(
                        context = app,
                        treeUriString = cfg.treeUri,
                        jsonContent = json,
                        fileName = fileName,
                        previousDocUri = cfg.lastFileUri
                    )
                    Triple(uriStr, delCount, "selected folder")
                }.getOrElse {
                    // Fallback to app storage if SAF folder access was revoked
                    val (file, delCount) = rotateLocalBackupFile(
                        dir = defaultBackupDir(app),
                        jsonContent = json,
                        fileName = fileName,
                        previousFilePath = cfg.lastFileUri.takeIf { !it.startsWith("content://") }
                    )
                    Triple(file.absolutePath, delCount, "app backup storage")
                }
            } else {
                val (file, delCount) = rotateLocalBackupFile(
                    dir = defaultBackupDir(app),
                    jsonContent = json,
                    fileName = fileName,
                    previousFilePath = cfg.lastFileUri.takeIf { !it.startsWith("content://") }
                )
                Triple(file.absolutePath, delCount, "app backup storage")
            }

            val statusMsg = buildString {
                append("Saved $fileName to $locationLabel")
                if (deletedOld > 0) append(" (deleted $deletedOld previous backup)")
            }

            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_FILE_URI, savedUri)
                .putString(KEY_LAST_FILE_NAME, fileName)
                .putLong(KEY_LAST_BACKUP_MS, nowMs)
                .putString(KEY_LAST_STATUS, statusMsg)
                .apply()

            if (cfg.enabled) schedule(app)
            statusMsg
        }.onFailure { err ->
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_STATUS, "Auto-backup failed: ${err.message ?: "unknown error"}")
                .apply()
            if (cfg.enabled) schedule(app)
        }
    }

    suspend fun runIfOverdue(context: Context) {
        val cfg = loadConfig(context)
        if (!cfg.enabled) return
        val now = System.currentTimeMillis()
        if (cfg.lastBackupMs > 0L && now - cfg.lastBackupMs >= WEEK_MS) {
            runAutoBackupNow(context)
        }
    }

    fun nextTriggerMillis(dayOfWeek: Int, hour: Int, minute: Int, nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            val currentDow = get(Calendar.DAY_OF_WEEK)
            var deltaDays = (dayOfWeek - currentDow + 7) % 7
            if (deltaDays == 0 && timeInMillis <= nowMs + 30_000L) {
                deltaDays = 7
            }
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return cal.timeInMillis
    }

    fun scheduleIfEnabled(context: Context) {
        if (loadConfig(context).enabled) schedule(context) else cancel(context)
    }

    fun schedule(context: Context) {
        val app = context.applicationContext
        val cfg = loadConfig(app)
        if (!cfg.enabled) {
            cancel(app)
            return
        }
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(app)
        val triggerAt = nextTriggerMillis(cfg.dayOfWeek, cfg.hour, cfg.minute)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }.onFailure {
            runCatching { am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(pendingIntent(app))
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AutoBackupReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun dayOfWeekShortLabel(calDow: Int): String = when (calDow) {
        Calendar.SUNDAY -> "Sun"
        Calendar.MONDAY -> "Mon"
        Calendar.TUESDAY -> "Tue"
        Calendar.WEDNESDAY -> "Wed"
        Calendar.THURSDAY -> "Thu"
        Calendar.FRIDAY -> "Fri"
        Calendar.SATURDAY -> "Sat"
        else -> "Sun"
    }
}
