package io.github.impostor343.luma

import android.Manifest
import android.content.Intent
import android.content.ClipData
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.diagnostics.CrashReporter
import androidx.activity.compose.setContent
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.dp
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import io.github.impostor343.luma.ui.LaunchDeepLink
import io.github.impostor343.luma.ui.LumaApp
import io.github.impostor343.luma.ui.LumaViewModel

class MainActivity : FragmentActivity() {

    private val viewModel: LumaViewModel by viewModels()
    private val pendingDeepLink = mutableStateOf<LaunchDeepLink?>(null)
    private val pendingCrashReport = mutableStateOf<String?>(null)

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Gracefully respect user choice */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingCrashReport.value = CrashReporter.consumePendingCrashReport(this)
        AppLockManager.init(this)
        enableEdgeToEdge()
        parseIntent(intent)
        requestNotificationPermissionIfNeeded()
        requestOverlayPermissionOnce()

        setContent {
            LumaApp(
                viewModel = viewModel,
                deepLink = pendingDeepLink.value,
                onDeepLinkConsumed = { pendingDeepLink.value = null }
            )
            pendingCrashReport.value?.let { report ->
                AlertDialog(
                    onDismissRequest = { pendingCrashReport.value = null },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                    title = { Text("Luma recovered from a crash") },
                    text = {
                        Text(
                            "Luma closed unexpectedly last time. A diagnostic report was saved on this device. " +
                                "Share it so the problem can be identified.\n\n" +
                                report.take(2200) +
                                if (report.length > 2200) "\n\n…Full report is included when you share it." else ""
                        )
                    },
                    confirmButton = {
                        Button(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Luma crash report")
                                    putExtra(Intent.EXTRA_TEXT, report)
                                    clipData = ClipData.newPlainText("Luma crash report", report)
                                }
                                startActivity(Intent.createChooser(send, "Share crash report"))
                                pendingCrashReport.value = null
                            }
                        ) { Text("Share report") }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingCrashReport.value = null }) { Text("Close") }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        AppLockManager.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        AppLockManager.onAppBackgrounded()
    }

    override fun onResume() {
        super.onResume()
        // Automatically reconcile Bytewise offline updates whenever Luma becomes active
        (application as LumaApplication).repository.syncManager.reconcileInBackground()
    }

    private fun parseIntent(intent: Intent?) {
        if (intent == null) return
        intent.getStringExtra(EXTRA_REVIEW_EVENT_ID)?.let { viewModel.openReviewForEvent(it) }
        val tab = intent.getStringExtra(EXTRA_OPEN_TAB)
        val dateIso = intent.getStringExtra(EXTRA_OPEN_DATE_ISO)
        val addEvent = intent.getBooleanExtra(EXTRA_OPEN_ADD_EVENT, false)
        val eventId = intent.getStringExtra(EXTRA_OPEN_EVENT_ID)
        val flashId = intent.getStringExtra(EXTRA_FLASH_EVENT_ID)
        val lecId = intent.getStringExtra(EXTRA_OPEN_LECTURE_ID)
        val lecDate = intent.getStringExtra(EXTRA_OPEN_LECTURE_DATE)
        val subjectId = intent.getStringExtra(EXTRA_OPEN_SUBJECT_ID)
        val freestyleCheckIn = intent.getBooleanExtra(EXTRA_FREESTYLE_CHECKIN, false)

        if (tab != null || dateIso != null || addEvent || eventId != null || flashId != null || lecId != null || subjectId != null || freestyleCheckIn) {
            pendingDeepLink.value = LaunchDeepLink(
                openTab = tab,
                openDateIso = dateIso,
                openAddEvent = addEvent,
                openEventId = eventId,
                flashEventId = flashId,
                openLectureId = lecId,
                openLectureDateIso = lecDate,
                openSubjectId = subjectId,
                openFreestyleCheckIn = freestyleCheckIn
            )
        }
    }

    private fun requestOverlayPermissionOnce() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val prefs = getSharedPreferences("luma_permission_prompts", MODE_PRIVATE)
            if (!prefs.getBoolean("overlay_prompted", false)) {
                prefs.edit().putBoolean("overlay_prompted", true).apply()
                window.decorView.postDelayed({
                    runCatching {
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")))
                    }
                }, 900)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "luma_open_tab"
        const val EXTRA_OPEN_DATE_ISO = "luma_open_date_iso"
        const val EXTRA_OPEN_ADD_EVENT = "luma_open_add_event"
        const val EXTRA_OPEN_EVENT_ID = "luma_open_event_id"
        const val EXTRA_FLASH_EVENT_ID = "luma_flash_event_id"
        const val EXTRA_REVIEW_EVENT_ID = "luma_review_event_id"
        const val EXTRA_OPEN_LECTURE_ID = "luma_open_lecture_id"
        const val EXTRA_OPEN_LECTURE_DATE = "luma_open_lecture_date"
        const val EXTRA_OPEN_SUBJECT_ID = "luma_open_subject_id"
        const val EXTRA_FREESTYLE_CHECKIN = "luma_open_freestyle_checkin"
    }
}
