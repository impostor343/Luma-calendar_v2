package io.github.impostor343.luma.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.impostor343.luma.LumaApplication
import io.github.impostor343.luma.alarms.AlarmScheduler
import io.github.impostor343.luma.data.db.AlarmEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class AlarmViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val dao = (application as LumaApplication).repository.db.alarmDao()

    val alarms: StateFlow<List<AlarmEntity>> = dao.observeAlarms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun save(alarm: AlarmEntity, announceNext: Boolean = true) {
        viewModelScope.launch {
            val cleaned = if (!alarm.enabled) alarm.copy(skipUntilMillis = 0L) else alarm
            dao.upsert(cleaned)
            AlarmScheduler.schedule(app, cleaned)
            if (announceNext && cleaned.enabled) {
                val trigger = AlarmScheduler.nextTriggerMillis(cleaned)
                _statusBanner.value = "Alarm set for ${AlarmScheduler.formatTimeUntil(trigger)} from now"
            }
        }
    }

    fun toggleEnabled(alarm: AlarmEntity, enabled: Boolean) {
        save(alarm.copy(enabled = enabled, skipUntilMillis = 0L), announceNext = enabled)
    }

    /** Google Clock–style "Dismiss upcoming": skips the next occurrence without turning off a repeating alarm. */
    fun skipNextOccurrence(alarm: AlarmEntity) {
        viewModelScope.launch {
            val next = AlarmScheduler.nextTriggerMillis(alarm)
            val updated = alarm.copy(skipUntilMillis = next + 1_000L)
            dao.upsert(updated)
            AlarmScheduler.schedule(app, updated)
            val following = AlarmScheduler.nextTriggerMillis(updated)
            _statusBanner.value = "Skipped next alarm • Next in ${AlarmScheduler.formatTimeUntil(following)}"
        }
    }

    fun cancelSkip(alarm: AlarmEntity) {
        save(alarm.copy(skipUntilMillis = 0L), announceNext = true)
    }

    fun duplicate(alarm: AlarmEntity) {
        val copy = alarm.copy(
            id = UUID.randomUUID().toString(),
            enabled = true,
            skipUntilMillis = 0L
        )
        save(copy, announceNext = true)
    }

    fun delete(alarm: AlarmEntity) {
        viewModelScope.launch {
            AlarmScheduler.cancel(app, alarm.id)
            dao.delete(alarm.id)
        }
    }

    fun restore(alarm: AlarmEntity) {
        save(alarm, announceNext = alarm.enabled)
    }
}
