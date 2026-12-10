package io.github.impostor343.luma.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.impostor343.luma.domain.AutoBackupManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Triggered weekly by AlarmManager to run local JSON auto-backup and delete the previous backup file.
 */
class AutoBackupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AutoBackupManager.runAutoBackupNow(context)
            } finally {
                pending.finish()
            }
        }
    }
}
