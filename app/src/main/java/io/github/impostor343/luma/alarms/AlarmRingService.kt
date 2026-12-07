package io.github.impostor343.luma.alarms

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.AlarmEntity
import io.github.impostor343.luma.data.db.AlarmOutcomeEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.reminders.AlarmPlayer
import io.github.impostor343.luma.widgets.LumaWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/**
 * Foreground service that rings an alarm until it is stopped, snoozed, or 5 minutes pass.
 * Running as a foreground service (media playback type) keeps the sound alive with the screen off.
 */
class AlarmRingService : Service() {

    companion object {
        const val ACTION_RING = "io.github.impostor343.luma.ACTION_ALARM_RING"
        const val ACTION_STOP = "io.github.impostor343.luma.ACTION_ALARM_STOP"
        const val ACTION_SNOOZE = "io.github.impostor343.luma.ACTION_ALARM_SNOOZE"
        const val EXTRA_LABEL = "extra_alarm_label"
        const val CHANNEL_ID = "luma_alarms"
        const val NOTIFICATION_ID = 4411
        const val RING_MS = 5 * 60_000L
        private const val SPEAK_EVERY_MS = 8_000L
        const val OUTCOME_STOPPED = "STOPPED"
        const val OUTCOME_SNOOZED = "SNOOZED"
        const val OUTCOME_IGNORED = "IGNORED"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private var alarmId: String? = null
    private var label: String = "Alarm"
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var vibrator: Vibrator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RING -> {
                val id = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID)
                if (id != null) startRinging(id)
            }
            ACTION_STOP -> finishWith(OUTCOME_STOPPED)
            ACTION_SNOOZE -> finishWith(OUTCOME_SNOOZED)
        }
        return START_NOT_STICKY
    }

    private fun startRinging(id: String) {
        if (alarmId != null) return // already ringing
        alarmId = id
        ensureChannel()
        goForeground(buildNotification("Alarm", id))

        scope.launch {
            val alarm = LumaDatabase.getInstance(applicationContext).alarmDao().getById(id)
            handler.post {
                if (alarm == null) {
                    finishWith(null)
                    return@post
                }
                label = alarm.label.ifBlank { "Alarm" }
                notifyUpdate(buildNotification(label, id))
                startSound(alarm)
                handler.postDelayed({ finishWith(OUTCOME_IGNORED) }, RING_MS)
            }
        }
    }

    private fun startSound(alarm: AlarmEntity) {
        when (alarm.soundMode) {
            AlarmPlayer.MODE_VIBRATE_ONLY -> startVibration()
            AlarmPlayer.MODE_READ_ALOUD -> startSpeaking()
            else -> startTone(alarm.soundUri)
        }
    }

    private fun startTone(uriString: String?) {
        val uri: Uri = if (!uriString.isNullOrBlank()) Uri.parse(uriString)
        else RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(applicationContext, uri)
                isLooping = true
                prepare()
                start()
            }
        }.onFailure {
            // Fall back to the default alarm tone if the chosen tone cannot be played.
            if (uriString != null) startTone(null)
        }
    }

    private fun startSpeaking() {
        tts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                speakAndRepeat()
            }
        }
    }

    private fun speakAndRepeat() {
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_ALARM)
        }
        tts?.speak("Alarm. $label", TextToSpeech.QUEUE_FLUSH, params, "luma_alarm")
        handler.postDelayed({ speakAndRepeat() }, SPEAK_EVERY_MS)
    }

    private fun startVibration() {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        // Repeat from index 0 until cancelled
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
    }

    /** Stops every sound and vibration, records the outcome, and removes the service. */
    private fun finishWith(outcome: String?) {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        val id = alarmId
        alarmId = null
        if (id != null && outcome != null) {
            if (outcome == OUTCOME_SNOOZED) AlarmScheduler.scheduleSnooze(applicationContext, id)
            val app = applicationContext
            scope.launch {
                LumaDatabase.getInstance(app).alarmDao().insertOutcome(
                    AlarmOutcomeEntity(
                        id = UUID.randomUUID().toString(),
                        alarmId = id,
                        dateIso = LocalDate.now(LumaTime.zone()).toString(),
                        outcome = outcome,
                        createdAt = System.currentTimeMillis()
                    )
                )
                LumaWidgetUpdater.refreshAll(app)
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopSound() {
        runCatching { player?.stop() }
        player?.release()
        player = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun goForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notifyUpdate(notification: Notification) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alarms that ring at a set time"
            setSound(null, null) // sound is played by the alarm itself
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, id: String): Notification {
        val fullScreen = PendingIntent.getActivity(
            this,
            1,
            Intent(this, AlarmRingActivity::class.java).apply {
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
                putExtra(EXTRA_LABEL, title)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 2,
            Intent(this, AlarmRingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val snoozePi = PendingIntent.getService(
            this, 3,
            Intent(this, AlarmRingService::class.java).apply { action = ACTION_SNOOZE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_luma_notification)
            .setContentTitle("Alarm: $title")
            .setContentText("Stop or snooze the alarm")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setFullScreenIntent(fullScreen, true)
            .addAction(0, "Snooze", snoozePi)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        super.onDestroy()
    }
}
