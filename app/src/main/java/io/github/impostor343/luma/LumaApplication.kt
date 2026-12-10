package io.github.impostor343.luma

import android.app.Application
import io.github.impostor343.luma.data.LumaRepository
import io.github.impostor343.luma.diagnostics.CrashReporter
import io.github.impostor343.luma.reminders.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LumaApplication : Application() {
    lateinit var repository: LumaRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        io.github.impostor343.luma.data.prefs.CustomStore.init(this)
        repository = LumaRepository(this)
        ReminderScheduler.ensureChannels(this)
        io.github.impostor343.luma.reminders.PostLectureAttendanceManager.ensureChannel(this)
        io.github.impostor343.luma.reminders.FlashExcuse.init(this)
        io.github.impostor343.luma.domain.AutoBackupManager.scheduleIfEnabled(this)
        appScope.launch {
            repository.ensureDefaultCategoryReminders()
            repository.syncBytewiseNow()
            io.github.impostor343.luma.domain.AutoBackupManager.runIfOverdue(this@LumaApplication)
            io.github.impostor343.luma.reminders.PostLectureAttendanceManager.rescheduleAll(this@LumaApplication)
        }
    }
}
