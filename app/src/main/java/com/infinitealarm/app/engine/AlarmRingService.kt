package com.infinitealarm.app.engine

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
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.infinitealarm.app.InfiniteAlarmApp
import com.infinitealarm.app.R
import com.infinitealarm.app.data.AlarmPreferences
import com.infinitealarm.app.ui.AlarmRingActivity
import com.infinitealarm.app.ui.formatTime
import java.time.LocalTime

class AlarmRingService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var activeLabel: String = "Alarm"
    private var activeRingtoneUri: String? = null
    private var activeVibrate: Boolean = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                activeLabel = intent.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() } ?: "Alarm"
                activeVibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true)
                activeRingtoneUri = intent.getStringExtra(EXTRA_RINGTONE_URI)?.takeIf { it.isNotBlank() }

                ensureNotificationChannel()
                val notification = buildAlarmNotification(
                    label = activeLabel,
                    ringtoneUri = activeRingtoneUri,
                    vibrate = activeVibrate
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }

                startAlarmAudio(activeRingtoneUri)
                if (activeVibrate) {
                    startVibration()
                }
                launchRingActivity(
                    label = activeLabel,
                    ringtoneUri = activeRingtoneUri,
                    vibrate = activeVibrate
                )
            }

            ACTION_DISMISS -> {
                stopPlaybackAndVibration()
                val app = applicationContext as InfiniteAlarmApp
                app.container.alarmScheduler.cancelUniversalSnooze()
                notifyActivityStopped()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            ACTION_SNOOZE -> {
                val label = intent.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() } ?: activeLabel
                val ringtoneUri = intent.getStringExtra(EXTRA_RINGTONE_URI)?.takeIf { it.isNotBlank() }
                    ?: activeRingtoneUri
                val vibrate = if (intent.hasExtra(EXTRA_VIBRATE)) {
                    intent.getBooleanExtra(EXTRA_VIBRATE, true)
                } else {
                    activeVibrate
                }
                val snoozeMinutes = intent.getIntExtra(
                    EXTRA_SNOOZE_MINUTES,
                    AlarmScheduler.DEFAULT_SNOOZE_MINUTES
                )

                stopPlaybackAndVibration()
                val app = applicationContext as InfiniteAlarmApp
                app.container.alarmScheduler.scheduleUniversalSnooze(
                    label = label,
                    ringtoneUri = ringtoneUri,
                    vibrate = vibrate,
                    snoozeMinutes = snoozeMinutes
                )
                notifyActivityStopped()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopPlaybackAndVibration()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Active Alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Full-screen alarm alerts"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildAlarmNotification(
        label: String,
        ringtoneUri: String?,
        vibrate: Boolean
    ): Notification {
        val fullScreenIntent = Intent(this, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_LABEL, label)
            putExtra(EXTRA_RINGTONE_URI, ringtoneUri)
            putExtra(EXTRA_VIBRATE, vibrate)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_FULL_SCREEN,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(this, AlarmRingService::class.java).apply {
            action = ACTION_DISMISS
        }
        val dismissPendingIntent = PendingIntent.getService(
            this,
            REQUEST_CODE_DISMISS,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(this, AlarmRingService::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_LABEL, label)
            putExtra(EXTRA_RINGTONE_URI, ringtoneUri)
            putExtra(EXTRA_VIBRATE, vibrate)
            putExtra(EXTRA_SNOOZE_MINUTES, AlarmScheduler.DEFAULT_SNOOZE_MINUTES)
        }
        val snoozePendingIntent = PendingIntent.getService(
            this,
            REQUEST_CODE_SNOOZE,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val currentTime = formatTime(this, LocalTime.now())

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(label)
            .setContentText("Alarm is ringing • $currentTime")
            .setContentIntent(fullScreenPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(0, "Snooze (${AlarmScheduler.DEFAULT_SNOOZE_MINUTES}m)", snoozePendingIntent)
            .addAction(0, "Dismiss", dismissPendingIntent)
            .build()
    }

    private fun launchRingActivity(
        label: String,
        ringtoneUri: String?,
        vibrate: Boolean
    ) {
        val activityIntent = Intent(this, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_LABEL, label)
            putExtra(EXTRA_RINGTONE_URI, ringtoneUri)
            putExtra(EXTRA_VIBRATE, vibrate)
        }
        runCatching {
            startActivity(activityIntent)
        }
    }

    private fun startAlarmAudio(ringtoneUriString: String?) {
        stopAudioOnly()

        val defaultSavedUri = AlarmPreferences(this).defaultRingtoneUri
        val uriCandidates = listOfNotNull(
            ringtoneUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
            defaultSavedUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        )

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        for (uri in uriCandidates) {
            val player = MediaPlayer()
            val started = runCatching {
                player.setAudioAttributes(audioAttributes)
                player.setDataSource(this, uri)
                player.isLooping = true
                player.prepare()
                player.start()
                true
            }.getOrDefault(false)

            if (started) {
                mediaPlayer = player
                return
            } else {
                runCatching { player.release() }
            }
        }
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = v
        val pattern = longArrayOf(0L, 600L, 400L, 600L, 800L)
        v.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }

    private fun stopAudioOnly() {
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
        mediaPlayer = null
    }

    private fun stopPlaybackAndVibration() {
        stopAudioOnly()
        vibrator?.let { v ->
            runCatching { v.cancel() }
        }
        vibrator = null
    }

    private fun notifyActivityStopped() {
        sendBroadcast(
            Intent(ACTION_ALARM_STOPPED).setPackage(packageName)
        )
    }

    companion object {
        const val ACTION_START = "com.infinitealarm.app.action.RING_START"
        const val ACTION_DISMISS = "com.infinitealarm.app.action.RING_DISMISS"
        const val ACTION_SNOOZE = "com.infinitealarm.app.action.RING_SNOOZE"
        const val ACTION_ALARM_STOPPED = "com.infinitealarm.app.action.RING_STOPPED"

        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_VIBRATE = "extra_vibrate"
        const val EXTRA_RINGTONE_URI = "extra_ringtone_uri"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"

        const val DEFAULT_SNOOZE_MINUTES = AlarmScheduler.DEFAULT_SNOOZE_MINUTES

        private const val LEGACY_CHANNEL_ID = "infinite_alarm_ring_channel"
        private const val CHANNEL_ID = "infinite_alarm_ring_v2"
        private const val NOTIFICATION_ID = 2001
        private const val REQUEST_CODE_FULL_SCREEN = 2002
        private const val REQUEST_CODE_DISMISS = 2003
        private const val REQUEST_CODE_SNOOZE = 2004
    }
}
