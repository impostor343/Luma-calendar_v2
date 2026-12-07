package io.github.impostor343.luma.reminders

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.data.model.EventCategory

/**
 * Full-screen flash used when the screen is OFF (or locked). It wakes the screen and shows over the
 * lock screen, then closes by itself after 5 seconds. Closing without an action leaves the task
 * incomplete, which the productivity score counts as a penalty. The notification stays in the panel.
 */
class FlashPopupActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private val autoHide = Runnable {
        // No answer in 5 seconds (e.g. non-phone work): record it as excused, so no penalty is scored.
        FlashExcuse.markUnanswered(this, intent.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID).orEmpty())
        finish()
    }

    companion object {
        const val AUTO_HIDE_MS = 5_000L
        const val EXTRA_TASK_END = "luma_popup_task_end"

        fun pendingIntent(
            context: Context,
            eventId: String,
            title: String,
            category: String,
            timeText: String,
            notifId: Int,
            taskEnd: Boolean,
            snoozeMinutes: Int = 10
        ): PendingIntent {
            val intent = Intent(context, FlashPopupActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                putExtra(ReminderScheduler.EXTRA_TITLE, title)
                putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                putExtra(ReminderScheduler.EXTRA_TIME_TEXT, timeText)
                putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                putExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                putExtra(EXTRA_TASK_END, taskEnd)
            }
            return PendingIntent.getActivity(
                context, notifId + 5, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        val eventId = intent.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID).orEmpty()
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty().ifBlank { "Scheduled task" }
        val category = intent.getStringExtra(ReminderScheduler.EXTRA_CATEGORY).orEmpty()
        val timeText = intent.getStringExtra(ReminderScheduler.EXTRA_TIME_TEXT).orEmpty()
        val notifId = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 10001)
        val snoozeMinutes = intent.getIntExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, 10).coerceIn(1, 60)
        val taskEnd = intent.getBooleanExtra(EXTRA_TASK_END, false)
        val isBytewise = category == EventCategory.BYTEWISE.name || eventId.startsWith("bw_plan_")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(56, 56, 56, 56)
            setBackgroundColor(Color.argb(245, 14, 22, 30))
            setOnClickListener { openLuma(eventId, taskEnd) }
        }
        root.addView(TextView(this).apply {
            text = when {
                isBytewise && taskEnd -> "LUMA • BYTEWISE SESSION CHECK"
                isBytewise -> "LUMA • BYTEWISE SESSION"
                taskEnd -> "LUMA • TASK CHECK"
                else -> "LUMA • TASK REMINDER"
            }
            setTextColor(Color.rgb(160, 220, 190)); textSize = 13f
            setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = title; setTextColor(Color.WHITE); textSize = 26f
            setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(0, 16, 0, 16)
        })
        val details = listOf(EventCategory.fromNameOrDefault(category).label, timeText)
            .filter { it.isNotBlank() }.joinToString("  •  ")
        if (details.isNotBlank()) {
            root.addView(TextView(this).apply {
                text = details; setTextColor(Color.rgb(200, 210, 220)); textSize = 16f
                gravity = Gravity.CENTER
            })
        }
        root.addView(TextView(this).apply {
            text = when {
                isBytewise && taskEnd -> "Session time limit reached. Mark Completed, Not Completed (-5 pts), or Snooze."
                taskEnd -> "The task time is over. Did you finish it?"
                else -> "Time to start this task. Choose an action below, or tap the card to open Luma."
            }
            setTextColor(Color.LTGRAY); textSize = 14f; gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun action(label: String, action: String) {
            actions.addView(Button(this).apply {
                text = label
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(6, 0, 6, 0) }
                setOnClickListener {
                    sendBroadcast(Intent(this@FlashPopupActivity, ReminderReceiver::class.java).apply {
                        this.action = action
                        putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
                        putExtra(ReminderScheduler.EXTRA_TITLE, title)
                        putExtra(ReminderScheduler.EXTRA_CATEGORY, category)
                        putExtra(ReminderScheduler.EXTRA_TIME_TEXT, timeText)
                        putExtra(ReminderScheduler.EXTRA_USE_FLASH, true)
                        putExtra(ReminderScheduler.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                        putExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                    })
                    finish()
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
        root.addView(actions)
        setContentView(root)
        handler.postDelayed(autoHide, AUTO_HIDE_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoHide)
        super.onDestroy()
    }

    private fun openLuma(eventId: String, taskEnd: Boolean) {
        startActivity(Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_EVENT_ID, eventId)
            if (taskEnd) putExtra(MainActivity.EXTRA_FLASH_EVENT_ID, eventId)
        })
        finish()
    }
}
