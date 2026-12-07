package io.github.impostor343.luma.diagnostics

import android.content.Context
import android.os.Build
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the most recent uncaught crash report privately in app storage.
 * The report is shown on the next launch; nothing is uploaded automatically.
 */
object CrashReporter {
    private const val PREFS = "luma_crash_reports"
    private const val KEY_PENDING = "pending_crash"
    private const val REPORT_FILE = "latest-crash-report.txt"

    @Volatile
    private var installed = false

    @Synchronized
    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeReport(appContext, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun writeReport(context: Context, thread: Thread, error: Throwable) {
        val packageInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionName = packageInfo?.versionName ?: "unknown"
        val versionCode = packageInfo?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode.toString()
            else it.versionCode.toString()
        } ?: "unknown"
        val stack = StringWriter().also { writer ->
            error.printStackTrace(PrintWriter(writer))
        }.toString()
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
        val report = buildString {
            appendLine("LUMA CRASH REPORT")
            appendLine("Time: $timestamp")
            appendLine("App: $versionName ($versionCode)")
            appendLine("Package: ${context.packageName}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread.name}")
            appendLine()
            appendLine("ERROR")
            appendLine(stack)
        }
        val target = java.io.File(context.filesDir, REPORT_FILE)
        val temporary = java.io.File(context.filesDir, "$REPORT_FILE.tmp")
        temporary.writeText(report)
        if (!temporary.renameTo(target)) {
            target.writeText(report)
            temporary.delete()
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PENDING, true).commit()
    }

    /** Returns the report once after a crash so the app can show its dialog on relaunch. */
    fun consumePendingCrashReport(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_PENDING, false)) return null
        val reportFile = java.io.File(context.filesDir, REPORT_FILE)
        val report = runCatching { reportFile.takeIf { it.exists() }?.readText() }.getOrNull()
        prefs.edit().putBoolean(KEY_PENDING, false).apply()
        return report
    }

    /** Non-destructively reads the latest saved crash report for Settings > Diagnostics. */
    fun peekLatestCrashReport(context: Context): String? {
        val reportFile = java.io.File(context.filesDir, REPORT_FILE)
        return runCatching { reportFile.takeIf { it.exists() }?.readText() }.getOrNull()
    }

    /** Deletes the stored crash report file on user request. */
    fun clearCrashReport(context: Context) {
        runCatching { java.io.File(context.filesDir, REPORT_FILE).delete() }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PENDING, false).apply()
    }
}
