package com.infinitealarm.app.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.infinitealarm.app.MainActivity
import com.infinitealarm.app.data.AlarmDao
import com.infinitealarm.app.data.ExceptDateDao
import java.time.ZonedDateTime

class AlarmScheduler(
    private val context: Context,
    private val alarmDao: AlarmDao,
    private val exceptDateDao: ExceptDateDao
) {

    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    suspend fun scheduleNext(now: ZonedDateTime = ZonedDateTime.now()): NextTriggerBatch? {
        val enabledAlarms = alarmDao.getEnabledAlarms()
        val allExceptDates = exceptDateDao.getAll()
        val batch = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = enabledAlarms,
            allExceptDates = allExceptDates,
            now = now
        )

        if (batch == null) {
            cancelScheduled()
            return null
        }

        val triggerIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_TRIGGER
            putExtra(AlarmReceiver.EXTRA_TRIGGER_MILLIS, batch.triggerMillis)
            putExtra(AlarmReceiver.EXTRA_ALARM_IDS, batch.alarmIds.toLongArray())
        }

        val triggerPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_TRIGGER,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_SHOW,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(batch.triggerMillis, showIntent),
                triggerPendingIntent
            )
        } catch (_: SecurityException) {
            return null
        }

        return batch
    }

    fun cancelScheduled() {
        val triggerIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_TRIGGER
        }
        val existing = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_TRIGGER,
            triggerIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    companion object {
        private const val REQUEST_CODE_TRIGGER = 1001
        private const val REQUEST_CODE_SHOW = 1002
    }
}
