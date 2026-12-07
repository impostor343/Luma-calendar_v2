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
                val alarm = LumaDatabase.getInstance(context).alarmDao().getById(alarmId)
                if (alarm != null && alarm.enabled) {
                    if (isDailyFire) {
                        if (AlarmDays.parse(alarm.repeatDays).isEmpty()) {
                            // One-time alarm: it has rung, so switch it off like a normal clock alarm.
                            LumaDatabase.getInstance(context).alarmDao().upsert(alarm.copy(enabled = false))
                        } else {
                            // Repeating alarm: schedule the next ring on one of its weekdays.
                            AlarmScheduler.schedule(context, alarm)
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
