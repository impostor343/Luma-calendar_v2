package io.github.impostor343.luma.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.FreestyleLogEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.domain.SnoozePolicy
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** Minimalist app-themed system overlay for scheduled Flash interruptions. */
class FlashOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlay: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val hideOverlay = Runnable { removeOverlay(); stopSelf() }

    companion object {
        const val EXTRA_TASK_END = "luma_task_end_overlay"
        const val EXTRA_FREESTYLE_CHECKIN = "luma_freestyle_checkin_overlay"

        fun canShow(context: Context): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(context)

        fun showFreestyleCheckIn(context: Context) {
            val intent = Intent(context, FlashOverlayService::class.java).apply {
                putExtra(EXTRA_FREESTYLE_CHECKIN, true)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun show(
            context: Context,
            eventId: String,
            title: String,
            category: String,
            timeText: String,
            notifId: Int,
            useFlash: Boolean,
            taskEnd: Boolean,
            snoozeMinutes: Int = SnoozePolicy.DEFAULT_SNOOZE_MINUTES
        ) {
            val intent = Intent(context, FlashOverlayService::class.java).apply {
                putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                putExtra(ReminderScheduler.EXTRA_TITLE, title)
                putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                putExtra(ReminderScheduler.EXTRA_TIME_TEXT, timeText)
                putExtra(ReminderScheduler.EXTRA_USE_FLASH, useFlash)
                putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                putExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                putExtra(EXTRA_TASK_END, taskEnd)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !Settings.canDrawOverlays(this)) {
            stopSelf(); return START_NOT_STICKY
        }
        ensureChannel()
        val palette = FlashThemeHelper.resolve(this)
        startForeground(
            824620,
            NotificationCompat.Builder(this, "luma_overlay_service")
                .setSmallIcon(R.drawable.ic_luma_notification)
                .setColor(palette.accentArgb)
                .setContentTitle("Luma Flash")
                .setContentText("Scheduled alert active")
                .setOngoing(true)
                .build()
        )
        val source = intent ?: Intent()
        if (source.getBooleanExtra(EXTRA_FREESTYLE_CHECKIN, false)) {
            if (!showFreestyleOverlay()) {
                postFreestyleFallbackNotification()
                stopSelf(startId)
                return START_NOT_STICKY
            }
        } else {
            if (!showOverlay(source)) {
                postTaskFallbackNotification(source)
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun showOverlay(source: Intent): Boolean {
        removeOverlay()
        val palette = FlashThemeHelper.resolve(this)
        val dp = { v: Int -> FlashThemeHelper.dp(this, v) }

        val eventId = source.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID).orEmpty()
        val title = source.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty().ifBlank { "Scheduled task" }
        val category = source.getStringExtra(ReminderScheduler.EXTRA_CATEGORY).orEmpty()
        val useFlash = source.getBooleanExtra(ReminderScheduler.EXTRA_USE_FLASH, true)
        val taskEnd = source.getBooleanExtra(EXTRA_TASK_END, false)
        val timeText = source.getStringExtra(ReminderScheduler.EXTRA_TIME_TEXT).orEmpty()
        val notifId = source.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 10001)
        val snoozeMinutes = source.getIntExtra(
            ReminderScheduler.EXTRA_SNOOZE_MINUTES,
            SnoozePolicy.DEFAULT_SNOOZE_MINUTES
        ).coerceIn(1, 60)
        val isBytewise = category == EventCategory.BYTEWISE.name || eventId.startsWith("bw_plan_")
        val categoryLabel = EventCategory.fromNameOrDefault(category).label

        // Outer container provides crisp margins and full-screen scrim on task-end
        val root = FrameLayout(this).apply {
            if (taskEnd) {
                setBackgroundColor(palette.scrimArgb)
                setPadding(dp(18), dp(48), dp(18), dp(48))
            } else {
                setBackgroundColor(Color.TRANSPARENT)
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = FlashThemeHelper.roundedDrawable(
                fillArgb = palette.cardBgArgb,
                cornerRadiusPx = dp(24).toFloat(),
                strokeArgb = palette.borderArgb,
                strokeWidthPx = dp(1).coerceAtLeast(1)
            )
            elevation = dp(12).toFloat()
        }

        // Top eyebrow row: subtle accent pill + time badge
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val eyebrowPill = TextView(this).apply {
            text = when {
                isBytewise && taskEnd -> "BYTEWISE CHECK"
                isBytewise -> "BYTEWISE"
                taskEnd -> "SESSION CHECK"
                else -> categoryLabel.uppercase()
            }
            textSize = 11f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentArgb)
            background = FlashThemeHelper.roundedDrawable(palette.accentSoftBgArgb, dp(10).toFloat())
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        topRow.addView(eyebrowPill)

        if (timeText.isNotBlank()) {
            topRow.addView(TextView(this).apply {
                text = timeText
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(palette.secondaryTextArgb)
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        card.addView(topRow)

        // Minimalist bold title
        card.addView(TextView(this).apply {
            text = title
            setTextColor(palette.primaryTextArgb)
            textSize = if (taskEnd) 23f else 20f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
        })

        // Concise subtitle
        card.addView(TextView(this).apply {
            text = when {
                isBytewise && taskEnd -> "Time limit reached. Record Completed, Missed (-5 pts), or Snooze +${snoozeMinutes}m (-2 pts)."
                taskEnd -> "Time is up. Did you finish this block?"
                else -> "Starting now. Snooze shifts schedule +${snoozeMinutes}m (-2 pts)."
            }
            setTextColor(palette.secondaryTextArgb)
            textSize = 13.5f
            setPadding(0, dp(2), 0, dp(14))
        })

        // Subtle hairline divider
        card.addView(View(this).apply {
            setBackgroundColor(palette.borderArgb)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1)).apply {
                bottomMargin = dp(14)
            }
        })

        fun sendAction(action: String) {
            val broadcast = Intent(this@FlashOverlayService, ReminderReceiver::class.java).apply {
                this.action = action
                putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                putExtra(ReminderScheduler.EXTRA_TITLE, title)
                putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                putExtra(ReminderScheduler.EXTRA_TIME_TEXT, timeText)
                putExtra(ReminderScheduler.EXTRA_USE_FLASH, useFlash)
                putExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
            }
            sendBroadcast(broadcast)
            stopSelf()
        }

        // Primary row + secondary row for clean touch targets on Motorola Edge 50
        val primaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        if (taskEnd) {
            val btnCompleted = FlashThemeHelper.createMinimalButton(
                this, palette, "Completed", FlashThemeHelper.ButtonStyle.PRIMARY
            ) { sendAction(ReminderScheduler.ACTION_TASK_YES) }
            val btnNotCompleted = FlashThemeHelper.createMinimalButton(
                this, palette, "Not Done", FlashThemeHelper.ButtonStyle.OUTLINE
            ) { sendAction(ReminderScheduler.ACTION_TASK_NO) }
            primaryRow.addView(btnCompleted, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
            primaryRow.addView(btnNotCompleted, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(primaryRow)

            val btnSnooze = FlashThemeHelper.createMinimalButton(
                this, palette, "Snooze ${snoozeMinutes}m (-2 pts)", FlashThemeHelper.ButtonStyle.TONAL
            ) { sendAction(ReminderScheduler.ACTION_TASK_SNOOZE) }
            card.addView(btnSnooze, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            })
        } else {
            val btnDone = FlashThemeHelper.createMinimalButton(
                this, palette, "Done", FlashThemeHelper.ButtonStyle.PRIMARY
            ) { sendAction(ReminderScheduler.ACTION_MARK_DONE) }
            val btnDismiss = FlashThemeHelper.createMinimalButton(
                this, palette, "Dismiss", FlashThemeHelper.ButtonStyle.OUTLINE
            ) { sendAction(ReminderScheduler.ACTION_DISMISS) }
            primaryRow.addView(btnDone, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
            primaryRow.addView(btnDismiss, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(primaryRow)

            val btnSnooze = FlashThemeHelper.createMinimalButton(
                this, palette, "Snooze ${snoozeMinutes}m (-2 pts)", FlashThemeHelper.ButtonStyle.TONAL
            ) { sendAction(ReminderScheduler.ACTION_SNOOZE) }
            card.addView(btnSnooze, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            })
        }

        val cardLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            if (taskEnd) Gravity.CENTER else Gravity.TOP
        )
        root.addView(card, cardLp)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            if (taskEnd) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = if (taskEnd) Gravity.CENTER else Gravity.TOP
            y = if (taskEnd) 0 else dp(44)
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlay = root
        val added = runCatching { windowManager?.addView(root, params); true }.getOrDefault(false)
        if (!added) {
            overlay = null
            windowManager = null
        }
        return added
    }

    private fun postTaskFallbackNotification(source: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val palette = FlashThemeHelper.resolve(this)
        val eventId = source.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID).orEmpty()
        val title = source.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty().ifBlank { "Scheduled task" }
        val taskEnd = source.getBooleanExtra(EXTRA_TASK_END, false)
        ReminderScheduler.ensureChannels(this)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_EVENT_ID, eventId)
            putExtra(MainActivity.EXTRA_FLASH_EVENT_ID, eventId)
        }
        val notifId = source.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 824613)
        val openPi = PendingIntent.getActivity(
            this, notifId, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(
            notifId,
            NotificationCompat.Builder(this, ReminderScheduler.CHANNEL_FLASH)
                .setSmallIcon(R.drawable.ic_luma_notification)
                .setColor(palette.accentArgb)
                .setSubText(if (taskEnd) "Session Check" else "Reminder")
                .setContentTitle(title)
                .setContentText("Tap to open in Luma.")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build()
        )
    }

    private data class FreestyleInputRow(
        val type: Spinner,
        val title: EditText,
        val minutes: EditText,
        val container: LinearLayout
    )

    private fun showFreestyleOverlay(): Boolean {
        removeOverlay()
        val palette = FlashThemeHelper.resolve(this)
        val dp = { v: Int -> FlashThemeHelper.dp(this, v) }

        val scrim = FrameLayout(this).apply {
            setBackgroundColor(palette.scrimArgb)
            setPadding(dp(16), dp(46), dp(16), dp(46))
        }

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = FlashThemeHelper.roundedDrawable(
                fillArgb = palette.cardBgArgb,
                cornerRadiusPx = dp(24).toFloat(),
                strokeArgb = palette.borderArgb,
                strokeWidthPx = dp(1).coerceAtLeast(1)
            )
            elevation = dp(12).toFloat()
        }

        outer.addView(TextView(this).apply {
            text = "HOURLY CHECK-IN"
            textSize = 11f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentArgb)
        })
        outer.addView(TextView(this).apply {
            text = "What did you do in the last hour?"
            setTextColor(palette.primaryTextArgb)
            textSize = 21f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(0, dp(6), 0, dp(4))
        })
        outer.addView(TextView(this).apply {
            text = "Add each activity separately to save to Daily Entries."
            setTextColor(palette.secondaryTextArgb)
            textSize = 13f
            setPadding(0, 0, 0, dp(12))
        })

        val scroll = ScrollView(this)
        val rowsHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(rowsHost)
        outer.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val rows = mutableListOf<FreestyleInputRow>()
        val labels = FreestyleActivityType.entries.map { it.label }

        fun addRow(defaultType: FreestyleActivityType = FreestyleActivityType.LEARNING, defaultMinutes: String = "0") {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = FlashThemeHelper.roundedDrawable(
                    palette.cardSoftBgArgb, dp(14).toFloat(), palette.borderArgb, dp(1).coerceAtLeast(1)
                )
            }
            val spinner = Spinner(this).apply {
                adapter = ArrayAdapter(this@FlashOverlayService, android.R.layout.simple_spinner_item, labels).also {
                    it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                setSelection(FreestyleActivityType.entries.indexOf(defaultType).coerceAtLeast(0))
            }
            val titleInput = EditText(this).apply {
                hint = "Activity name (optional)"
                setSingleLine(true)
                setTextColor(palette.primaryTextArgb)
                setHintTextColor(palette.secondaryTextArgb)
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }
            val minutesInput = EditText(this).apply {
                hint = "Minutes"
                setSingleLine(true)
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setText(defaultMinutes)
                setTextColor(palette.primaryTextArgb)
                setHintTextColor(palette.secondaryTextArgb)
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }
            card.addView(spinner)
            card.addView(titleInput)
            card.addView(minutesInput)
            rowsHost.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            rows.add(FreestyleInputRow(spinner, titleInput, minutesInput, card))
        }
        addRow(defaultMinutes = "60")

        val addBtn = FlashThemeHelper.createMinimalButton(
            this, palette, "+ Add another activity", FlashThemeHelper.ButtonStyle.TONAL
        ) {
            if (rows.size < 8) addRow(FreestyleActivityType.SOCIAL_MEDIA, "0")
            else Toast.makeText(this@FlashOverlayService, "You can add up to 8 activities per check-in.", Toast.LENGTH_SHORT).show()
        }
        outer.addView(addBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
            bottomMargin = dp(10)
        })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        val dismissBtn = FlashThemeHelper.createMinimalButton(
            this, palette, "Dismiss", FlashThemeHelper.ButtonStyle.OUTLINE
        ) { stopSelf() }
        lateinit var saveBtn: android.widget.Button
        saveBtn = FlashThemeHelper.createMinimalButton(
            this, palette, "Save Hour", FlashThemeHelper.ButtonStyle.PRIMARY
        ) {
            val parsed = rows.mapNotNull { row ->
                val mins = row.minutes.text.toString().toIntOrNull() ?: 0
                if (mins <= 0) null else Triple(
                    FreestyleActivityType.entries.getOrElse(row.type.selectedItemPosition) { FreestyleActivityType.CUSTOM },
                    row.title.text.toString().trim(), mins
                )
            }
            val total = parsed.sumOf { it.third }
            if (parsed.isEmpty() || total > 60) {
                Toast.makeText(this, "Enter valid activity durations totalling no more than 60 minutes.", Toast.LENGTH_LONG).show()
                return@createMinimalButton
            }
            saveBtn.isEnabled = false
            val now = System.currentTimeMillis()
            var cursor = now - total.toLong() * 60_000L
            CoroutineScope(Dispatchers.IO).launch {
                val result = runCatching {
                    val dao = LumaDatabase.getInstance(this@FlashOverlayService).freestyleLogDao()
                    val logs = parsed.map { (type, title, mins) ->
                        val start = cursor
                        val end = start + mins * 60_000L
                        cursor = end
                        val date = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                        FreestyleLogEntity(
                            id = "free_${UUID.randomUUID().toString().take(12)}",
                            activityType = type.name,
                            title = title.ifBlank { type.label },
                            notes = "Hourly Freestyle check-in",
                            startedAt = start,
                            endedAt = end,
                            durationMinutes = mins,
                            dateIso = date
                        )
                    }
                    dao.upsertAll(logs)
                    LumaWidgetUpdater.refreshAll(this@FlashOverlayService)
                }
                Handler(Looper.getMainLooper()).post {
                    if (result.isSuccess) {
                        Toast.makeText(this@FlashOverlayService, "Freestyle activities saved.", Toast.LENGTH_SHORT).show()
                        stopSelf()
                    } else {
                        saveBtn.isEnabled = true
                        Toast.makeText(this@FlashOverlayService, "Could not save check-in. Please try again.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        actions.addView(dismissBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        actions.addView(saveBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        outer.addView(actions)

        scrim.addView(outer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            dimAmount = 0.65f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlay = scrim
        val added = runCatching { windowManager?.addView(scrim, params); true }.getOrDefault(false)
        if (!added) {
            overlay = null
            windowManager = null
        }
        return added
    }

    private fun postFreestyleFallbackNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val palette = FlashThemeHelper.resolve(this)
        ReminderScheduler.ensureChannels(this)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_FREESTYLE_CHECKIN, true)
        }
        val openPi = PendingIntent.getActivity(
            this, 824612, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(
            824611,
            NotificationCompat.Builder(this, ReminderScheduler.CHANNEL_FLASH)
                .setSmallIcon(R.drawable.ic_luma_notification)
                .setColor(palette.accentArgb)
                .setSubText("Freestyle")
                .setContentTitle("Hourly Check-In")
                .setContentText("Tap to log what you did in the last hour.")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .build()
        )
    }

    private fun removeOverlay() {
        handler.removeCallbacks(hideOverlay)
        overlay?.let { runCatching { windowManager?.removeView(it) } }
        overlay = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("luma_overlay_service", "Luma overlay", NotificationManager.IMPORTANCE_LOW))
        }
    }

    override fun onDestroy() {
        removeOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
