package io.github.impostor343.luma.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.impostor343.luma.data.db.LumaDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Alarms are cleared when the phone restarts, so set them again after boot. */
class AlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                LumaDatabase.getInstance(context).alarmDao().getAllSnapshot()
                    .forEach { AlarmScheduler.schedule(context, it) }
            } finally {
                pending.finish()
            }
        }
    }
}
