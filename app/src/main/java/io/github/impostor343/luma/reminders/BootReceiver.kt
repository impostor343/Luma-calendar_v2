package io.github.impostor343.luma.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.sync.BytewiseSyncManager
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Reschedules all pending reminders without duplicates, refreshes widgets, and reconciles Bytewise after reboot or update.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DailyDigest.schedule(context)
        io.github.impostor343.luma.domain.AutoBackupManager.scheduleIfEnabled(context)
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = LumaDatabase.getInstance(context)
                val events = db.calendarEventDao().getAllSnapshot()
                val allRules = db.reminderRuleDao().getAllSnapshot().groupBy { it.eventId }
                val bwLinks = db.bytewiseSyncDao().getAllSessionLinksSnapshot().associateBy { it.calendarEventId }
                for (event in events) {
                    if (!event.isCompleted) {
                        val link = bwLinks[event.id]
                        ReminderScheduler.scheduleForEvent(
                            context = context,
                            event = event,
                            rules = allRules[event.id].orEmpty(),
                            useFlashEnd = link?.useFlashEnd ?: true,
                            snoozeMinutes = link?.snoozeMinutes ?: 10
                        )
                    }
                }
                val prefs = io.github.impostor343.luma.data.prefs.LumaPreferences(context)
                if (prefs.getWidgetPrefString("freestyle_state", "OFF") == "ON") {
                    ReminderScheduler.scheduleFreestyleCheckIn(context)
                } else {
                    ReminderScheduler.cancelFreestyleCheckIn(context)
                }
                PostLectureAttendanceManager.rescheduleAll(context)
                LumaWidgetUpdater.refreshAll(context)
                BytewiseSyncManager(context).reconcileNow()
            } finally {
                pending.finish()
            }
        }
    }
}
