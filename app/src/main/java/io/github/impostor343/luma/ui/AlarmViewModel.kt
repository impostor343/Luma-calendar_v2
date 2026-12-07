package io.github.impostor343.luma.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.impostor343.luma.LumaApplication
import io.github.impostor343.luma.alarms.AlarmScheduler
import io.github.impostor343.luma.data.db.AlarmEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AlarmViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val dao = (application as LumaApplication).repository.db.alarmDao()

    val alarms: StateFlow<List<AlarmEntity>> = dao.observeAlarms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun save(alarm: AlarmEntity) {
        viewModelScope.launch {
            dao.upsert(alarm)
            AlarmScheduler.schedule(app, alarm)
        }
    }

    fun delete(alarm: AlarmEntity) {
        viewModelScope.launch {
            AlarmScheduler.cancel(app, alarm.id)
            dao.delete(alarm.id)
        }
    }
}
