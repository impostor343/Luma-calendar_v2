package io.github.impostor343.luma.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.impostor343.luma.data.db.AlarmDays
import io.github.impostor343.luma.data.db.LumaDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Fires when an alarm time arrives, then starts the ringing service. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID) ?: return
        val isDailyFire = intent.action == AlarmScheduler.ACTION_ALARM_FIRE
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = LumaDatabase.getInstance(context).alarmDao()
                val alarm = dao.getById(alarmId)
                if (alarm != null && alarm.enabled) {
                    val now = System.currentTimeMillis()
                    if (isDailyFire) {
                        if (alarm.skipUntilMillis > now) {
                            // Safety guard: this occurrence was skipped; reschedule cleanly for the next eligible slot.
                            AlarmScheduler.schedule(context, alarm)
                            return@launch
                        }
                        if (AlarmDays.parse(alarm.repeatDays).isEmpty()) {
                            // One-time alarm: it has rung, so switch it off like a normal clock alarm.
                            dao.upsert(alarm.copy(enabled = false, skipUntilMillis = 0L))
                        } else {
                            // Repeating alarm: clear any consumed skip window and schedule the next weekday.
                            val cleaned = if (alarm.skipUntilMillis != 0L) alarm.copy(skipUntilMillis = 0L) else alarm
                            if (cleaned !== alarm) dao.upsert(cleaned)
                            AlarmScheduler.schedule(context, cleaned)
                        }
                    }
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, AlarmRingService::class.java).apply {
                            action = AlarmRingService.ACTION_RING
                            putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                        }
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}
