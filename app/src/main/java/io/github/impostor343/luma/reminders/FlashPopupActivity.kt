package io.github.impostor343.luma.reminders

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.domain.SnoozePolicy

/**
 * Minimalist app-themed full-screen flash used when the screen is OFF or locked.
 * Matches LUMA's Porcelain Light / OLED Obsidian Dark aesthetic with user's active accent.
 */
class FlashPopupActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private val autoHide = Runnable {
        FlashExcuse.markUnanswered(this, intent.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID).orEmpty())
        finish()
    }

    companion object {
        const val AUTO_HIDE_MS = 8_000L
        const val EXTRA_TASK_END = "luma_popup_task_end"

        fun pendingIntent(
            context: Context,
            eventId: String,
            title: String,
            category: String,
            timeText: String,
            notifId: Int,
            taskEnd: Boolean,
            snoozeMinutes: Int = SnoozePolicy.DEFAULT_SNOOZE_MINUTES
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

        val palette = FlashThemeHelper.resolve(this)
        val dp = { v: Int -> FlashThemeHelper.dp(this, v) }

        val eventId = intent.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID).orEmpty()
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE).orEmpty().ifBlank { "Scheduled task" }
        val category = intent.getStringExtra(ReminderScheduler.EXTRA_CATEGORY).orEmpty()
        val timeText = intent.getStringExtra(ReminderScheduler.EXTRA_TIME_TEXT).orEmpty()
        val notifId = intent.getIntExtra(ReminderScheduler.EXTRA_NOTIFICATION_ID, 10001)
        val snoozeMinutes = intent.getIntExtra(
            ReminderScheduler.EXTRA_SNOOZE_MINUTES,
            SnoozePolicy.DEFAULT_SNOOZE_MINUTES
        ).coerceIn(1, 60)
        val taskEnd = intent.getBooleanExtra(EXTRA_TASK_END, false)
        val isBytewise = category == EventCategory.BYTEWISE.name || eventId.startsWith("bw_plan_")
        val categoryLabel = EventCategory.fromNameOrDefault(category).label

        val scrim = FrameLayout(this).apply {
            setBackgroundColor(palette.scrimArgb)
            setPadding(dp(20), dp(48), dp(20), dp(48))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(22), dp(22), dp(22))
            background = FlashThemeHelper.roundedDrawable(
                fillArgb = palette.cardBgArgb,
                cornerRadiusPx = dp(26).toFloat(),
                strokeArgb = palette.borderArgb,
                strokeWidthPx = dp(1).coerceAtLeast(1)
            )
            elevation = dp(14).toFloat()
            setOnClickListener { openLuma(eventId, taskEnd) }
        }

        card.addView(TextView(this).apply {
            text = when {
                isBytewise && taskEnd -> "BYTEWISE SESSION CHECK"
                isBytewise -> "BYTEWISE SESSION"
                taskEnd -> "SESSION CHECK"
                else -> categoryLabel.uppercase()
            }
            textSize = 11f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentArgb)
            background = FlashThemeHelper.roundedDrawable(palette.accentSoftBgArgb, dp(10).toFloat())
            setPadding(dp(12), dp(5), dp(12), dp(5))
        })

        card.addView(TextView(this).apply {
            text = title
            setTextColor(palette.primaryTextArgb)
            textSize = 24f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(6))
        })

        if (timeText.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = timeText
                setTextColor(palette.secondaryTextArgb)
                textSize = 14f
                typeface = Typeface.MONOSPACE
                gravity = Gravity.CENTER
            })
        }

        card.addView(TextView(this).apply {
            text = when {
                isBytewise && taskEnd -> "Session time limit reached. Mark Completed, Missed (-5 pts), or Snooze +${snoozeMinutes}m (-2 pts)."
                taskEnd -> "Time is up. Did you complete this block?"
                else -> "Starting now. Tap an action below, or tap the card to open Luma."
            }
            setTextColor(palette.secondaryTextArgb)
            textSize = 13.5f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(16))
        })

        card.addView(View(this).apply {
            setBackgroundColor(palette.borderArgb)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1)).apply {
                bottomMargin = dp(16)
            }
        })

        fun sendAction(action: String) {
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

        val primaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        if (taskEnd) {
            val btnCompleted = FlashThemeHelper.createMinimalButton(
                this, palette, "Completed", FlashThemeHelper.ButtonStyle.PRIMARY
            ) { sendAction(ReminderScheduler.ACTION_TASK_YES) }
            val btnNotDone = FlashThemeHelper.createMinimalButton(
                this, palette, "Not Done", FlashThemeHelper.ButtonStyle.OUTLINE
            ) { sendAction(ReminderScheduler.ACTION_TASK_NO) }
            primaryRow.addView(btnCompleted, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
            primaryRow.addView(btnNotDone, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(primaryRow)

            val btnSnooze = FlashThemeHelper.createMinimalButton(
                this, palette, "Snooze ${snoozeMinutes}m (-2 pts)", FlashThemeHelper.ButtonStyle.TONAL
            ) { sendAction(ReminderScheduler.ACTION_TASK_SNOOZE) }
            card.addView(btnSnooze, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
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
                topMargin = dp(10)
            })
        }

        scrim.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        setContentView(scrim)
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
