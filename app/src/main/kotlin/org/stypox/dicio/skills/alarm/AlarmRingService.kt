package org.stypox.dicio.skills.alarm

import androidx.core.content.ContextCompat
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.stypox.dicio.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Fork: rings an alarm: the alarm sound (looping, on the alarm volume), vibration, and a
 * notification that opens [AlarmRingActivity] full screen, with "Schlummern" and "Aus". After
 * [RING_MINUTES] minutes without an answer the alarm stops and is removed.
 */
class AlarmRingService : Service() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable {
        AlarmRepository.ringing.value?.let { AlarmScheduler.dismiss(this, it) } ?: stopRinging()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "onStartCommand ${intent?.action} ${intent?.getIntExtra(AlarmScheduler.EXTRA_ID, -1)}")
        if (intent?.action == ACTION_STOP) {
            stopRinging()
            return START_NOT_STICKY
        }
        val id = intent?.getIntExtra(AlarmScheduler.EXTRA_ID, -1) ?: -1
        val entry = AlarmRepository.get(this, id)
        if (entry == null) {
            stopRinging()
            return START_NOT_STICKY
        }

        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(entry),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        AlarmRepository.ringing.value = id
        startSound()
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, RING_MINUTES * 60_000)
        return START_NOT_STICKY
    }

    private fun buildNotification(entry: AlarmEntry): Notification {
        val manager = ContextCompat.getSystemService(this, NotificationManager::class.java)!!
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, getString(R.string.skill_alarm_channel),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    setSound(null, null) // the service plays the sound itself
                    enableVibration(false)
                }
            )
        }
        val fullScreen = PendingIntent.getActivity(
            this, entry.id,
            Intent(this, AlarmRingActivity::class.java)
                .putExtra(AlarmScheduler.EXTRA_ID, entry.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val time = Instant.ofEpochMilli(entry.epochMillis).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm_white)
            .setContentTitle(entry.label ?: getString(
                if (entry.reminder) R.string.skill_alarm_reminder_name
                else R.string.skill_alarm_default_name
            ))
            .setContentText(time)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .addAction(0, getString(R.string.skill_alarm_snooze), receiverIntent(AlarmReceiver.ACTION_SNOOZE, entry.id))
            .addAction(0, getString(R.string.skill_alarm_off), receiverIntent(AlarmReceiver.ACTION_OFF, entry.id))
            .build()
    }

    private fun receiverIntent(action: String, id: Int): PendingIntent = PendingIntent.getBroadcast(
        this, id * 10 + action.length,
        Intent(this, AlarmReceiver::class.java).setAction(action).putExtra(AlarmScheduler.EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun startSound() {
        stopSound()
        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmRingService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Can't play the alarm sound", e)
        }
        @Suppress("DEPRECATION")
        vibrator = (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.also {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                it.vibrate(VibrationEffect.createWaveform(VIBRATION, 0))
            } else {
                it.vibrate(VIBRATION, 0)
            }
        }
    }

    private fun stopSound() {
        player?.runCatching { stop(); release() }
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun stopRinging() {
        Log.i(TAG, "Stopping ringing")
        handler.removeCallbacks(timeout)
        stopSound()
        AlarmRepository.ringing.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        stopSound()
        AlarmRepository.ringing.value = null
        super.onDestroy()
    }

    companion object {
        private val TAG = AlarmRingService::class.simpleName
        private const val CHANNEL_ID = "alarm_ring"
        private const val NOTIFICATION_ID = 7301
        private const val RING_MINUTES = 10L
        private const val ACTION_STOP = "org.stypox.dicio.skills.alarm.STOP_RINGING"
        private val VIBRATION = longArrayOf(0, 800, 600)

        fun stop(context: Context) {
            if (AlarmRepository.ringing.value == null) return
            try {
                context.startService(
                    Intent(context, AlarmRingService::class.java).setAction(ACTION_STOP)
                )
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Can't stop the ringing service", e)
                AlarmRepository.ringing.value = null
            }
        }
    }
}
