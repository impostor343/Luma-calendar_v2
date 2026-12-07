package io.github.impostor343.luma.reminders

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.MainCategory
import io.github.impostor343.luma.domain.LumaTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Fires at the chosen daily time. Shows one line for tomorrow with its Event-group entries:
 * "Event category • Event name", then schedules the next one. No counts, no tasks.
 */
class DailyDigestReceiver : BroadcastReceiver() {

    companion object {
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DailyDigest.ACTION_DAILY_DIGEST) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val tomorrowIso = LocalDate.now(LumaTime.zone()).plusDays(1).toString()
                // Event group only: Working day and Holiday, each with its name.
                // Tasks, schedule items and reminders are not shown.
                val eventDays = LumaDatabase.getInstance(context).calendarEventDao().getAllSnapshot()
                    .filter {
                        it.dateIso == tomorrowIso &&
                            EventCategory.fromNameOrDefault(it.category).main == MainCategory.EVENT
                    }
                    .sortedBy { it.startTimeMinutes ?: Int.MAX_VALUE }

                // One line: "Working day • Monday Lecture Day • Holiday • Diwali"
                val line = if (eventDays.isEmpty()) {
                    "No event tomorrow"
                } else {
                    eventDays.joinToString(" • ") { e ->
                        "${EventCategory.fromNameOrDefault(e.category).label} • ${e.title}"
                    }
                }
                val header = line
                val body = line

                DailyDigest.ensureChannel(context)
                val openApp = PendingIntent.getActivity(
                    context, DailyDigest.NOTIFICATION_ID,
                    android.content.Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(context, DailyDigest.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_luma_notification)
                    .setContentTitle("Tomorrow in Luma")
                    .setContentText(header)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(openApp)
                    .setAutoCancel(false)
                    .build()
                try {
                    NotificationManagerCompat.from(context).notify(DailyDigest.NOTIFICATION_ID, notification)
                } catch (e: SecurityException) {
                    // Notification permission not granted; nothing to show.
                }
            } finally {
                DailyDigest.schedule(context)
                pending.finish()
            }
        }
    }
}
