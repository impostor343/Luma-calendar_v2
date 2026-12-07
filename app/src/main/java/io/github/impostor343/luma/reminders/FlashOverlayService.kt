package io.github.impostor343.luma.reminders

import io.github.impostor343.luma.data.model.EventCategory
import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.Toast
import io.github.impostor343.luma.data.db.FreestyleLogEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.model.FreestyleActivityType
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.impostor343.luma.R
import io.github.impostor343.luma.MainActivity


/** Small, dismissible system overlay for scheduled Flash interruptions. */
class FlashOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlay: android.view.View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val hideOverlay = Runnable { removeOverlay(); stopSelf() }

    companion object {
        const val EXTRA_TASK_END = "luma_task_end_overlay"
        const val EXTRA_FREESTYLE_CHECKIN = "luma_freestyle_checkin_overlay"

        /** True when Luma may draw over other apps. Without it, the normal notification is used instead. */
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
            snoozeMinutes: Int = 10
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
        startForeground(824620, NotificationCompat.Builder(this, "luma_overlay_service")
            .setSmallIcon(R.drawable.ic_luma_notification)
            .setContentTitle("Luma Flash is active")
            .setContentText("A scheduled interruption is ready")
            .setOngoing(true).build())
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
        val eventId = source.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID).orEmpty()
        val title = source.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty().ifBlank { "Scheduled task" }
        val category = source.getStringExtra(ReminderScheduler.EXTRA_CATEGORY).orEmpty()
        val useFlash = source.getBooleanExtra(ReminderScheduler.EXTRA_USE_FLASH, true)
        val taskEnd = source.getBooleanExtra(EXTRA_TASK_END, false)
        val timeText = source.getStringExtra(ReminderScheduler.EXTRA_TIME_TEXT).orEmpty()
        val notifId = source.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 10001)
        val snoozeMinutes = source.getIntExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, 10).coerceIn(1, 60)
        val isBytewise = category == EventCategory.BYTEWISE.name || eventId.startsWith("bw_plan_")
        val categoryLabel = EventCategory.fromNameOrDefault(category).label
        val pad = if (taskEnd) 64 else 28

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(if (taskEnd) Color.argb(248, 14, 22, 30) else Color.rgb(28, 39, 49))
            elevation = 18f
            gravity = if (taskEnd) Gravity.CENTER else Gravity.START
        }
        card.addView(TextView(this).apply {
            text = when {
                isBytewise && taskEnd -> "LUMA • BYTEWISE SESSION CHECK"
                isBytewise -> "LUMA • BYTEWISE SESSION"
                taskEnd -> "LUMA • TASK CHECK"
                else -> "LUMA • TASK REMINDER"
            }
            setTextColor(Color.rgb(160, 220, 190)); textSize = 12f
            setTypeface(null, Typeface.BOLD)
        })
        card.addView(TextView(this).apply {
            text = title; setTextColor(Color.WHITE)
            textSize = if (taskEnd) 26f else 21f
            setTypeface(null, Typeface.BOLD); setPadding(0, 8, 0, 8)
        })
        val details = listOf(categoryLabel, timeText).filter { it.isNotBlank() }.joinToString("  •  ")
        if (details.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = details; setTextColor(Color.rgb(200, 210, 220)); textSize = 14f
            })
        }
        card.addView(TextView(this).apply {
            text = when {
                isBytewise && taskEnd -> "Session time limit reached. Mark Completed (review & notes next), Not Completed (-5 pts), or Snooze."
                taskEnd -> "The task time is over. Did you finish it?"
                isBytewise -> "Time for your planned Bytewise session. Tap Done when finished, or Dismiss to start studying."
                else -> "Time to start this task. Tap Done when finished, or Dismiss just to acknowledge it."
            }
            setTextColor(Color.LTGRAY); textSize = 14f; setPadding(0, 12, 0, 12)
        })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        fun action(label: String, action: String) {
            actions.addView(Button(this).apply {
                text = label
                setOnClickListener {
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
            })
        }
        if (taskEnd) {
            action("Completed", ReminderScheduler.ACTION_TASK_YES)
            action("Not Completed", ReminderScheduler.ACTION_TASK_NO)
            action("Snooze", ReminderScheduler.ACTION_TASK_SNOOZE)
        } else {
            action("Done", ReminderScheduler.ACTION_MARK_DONE)
            action("Dismiss", ReminderScheduler.ACTION_DISMISS)
        }
        card.addView(actions)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        // Task end covers the whole screen; task start is a card at the top.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            if (taskEnd) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = if (taskEnd) Gravity.CENTER else Gravity.TOP
            y = if (taskEnd) 0 else 56
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlay = card
        val added = runCatching { windowManager?.addView(card, params); true }.getOrDefault(false)
        // No timeout: the card stays until the person taps Done or Dismiss.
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
        manager.notify(notifId, NotificationCompat.Builder(this, ReminderScheduler.CHANNEL_FLASH)
            .setSmallIcon(R.drawable.ic_luma_notification)
            .setContentTitle(if (taskEnd) "Did you complete $title?" else "Luma reminder: $title")
            .setContentText("Tap to open the task interruption in Luma.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build())
    }

    private data class FreestyleInputRow(
        val type: Spinner,
        val title: EditText,
        val minutes: EditText,
        val container: LinearLayout
    )

    private fun showFreestyleOverlay(): Boolean {
        removeOverlay()
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(Color.rgb(22, 31, 42))
            elevation = 22f
        }
        outer.addView(TextView(this).apply {
            text = "LUMA • HOURLY CHECK-IN"
            setTextColor(Color.rgb(160, 220, 190)); textSize = 12f
            setTypeface(null, Typeface.BOLD)
        })
        outer.addView(TextView(this).apply {
            text = "What did you do in the last hour?"
            setTextColor(Color.WHITE); textSize = 22f
            setTypeface(null, Typeface.BOLD); setPadding(0, 8, 0, 8)
        })
        outer.addView(TextView(this).apply {
            text = "Add each activity separately. Luma saves every row to its own category and Daily Entries."
            setTextColor(Color.LTGRAY); textSize = 13f; setPadding(0, 0, 0, 12)
        })

        val scroll = ScrollView(this)
        val rowsHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(rowsHost)
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val rows = mutableListOf<FreestyleInputRow>()
        val labels = FreestyleActivityType.entries.map { it.label }

        fun addRow(defaultType: FreestyleActivityType = FreestyleActivityType.LEARNING, defaultMinutes: String = "0") {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12, 12, 12, 12)
                setBackgroundColor(Color.rgb(37, 49, 63))
            }
            val spinner = Spinner(this).apply {
                adapter = ArrayAdapter(this@FlashOverlayService, android.R.layout.simple_spinner_item, labels).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
                setSelection(FreestyleActivityType.entries.indexOf(defaultType).coerceAtLeast(0))
            }
            val title = EditText(this).apply {
                hint = "Activity name (optional)"
                setSingleLine(true); setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
                setPadding(8, 8, 8, 8)
            }
            val minutes = EditText(this).apply {
                hint = "Minutes"
                setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setText(defaultMinutes); setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
                setPadding(8, 8, 8, 8)
            }
            card.addView(spinner)
            card.addView(title)
            card.addView(minutes)
            rowsHost.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
            rows.add(FreestyleInputRow(spinner, title, minutes, card))
        }
        addRow(defaultMinutes = "60")
        val add = Button(this).apply {
            text = "+ Add another activity"
            setOnClickListener {
                if (rows.size < 8) addRow(FreestyleActivityType.SOCIAL_MEDIA, "0")
                else Toast.makeText(this@FlashOverlayService, "You can add up to 8 activities per check-in.", Toast.LENGTH_SHORT).show()
            }
        }
        outer.addView(add)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        val save = Button(this).apply { text = "Save hour" }
        val dismiss = Button(this).apply { text = "Dismiss" }
        actions.addView(dismiss)
        actions.addView(save)
        outer.addView(actions)
        dismiss.setOnClickListener { stopSelf() }
        save.setOnClickListener {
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
                return@setOnClickListener
            }
            save.isEnabled = false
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
                        Toast.makeText(this@FlashOverlayService, "Freestyle activities saved to Daily Entries.", Toast.LENGTH_SHORT).show()
                        stopSelf()
                    } else {
                        save.isEnabled = true
                        Toast.makeText(this@FlashOverlayService, "Could not save this check-in. Please try again.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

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
            dimAmount = 0.72f
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlay = outer
        val added = runCatching { windowManager?.addView(outer, params); true }.getOrDefault(false)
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
        manager.notify(824611, NotificationCompat.Builder(this, ReminderScheduler.CHANNEL_FLASH)
            .setSmallIcon(R.drawable.ic_luma_notification)
            .setContentTitle("Luma • Hourly Freestyle check-in")
            .setContentText("Tap to record what you did in the last hour.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build())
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
