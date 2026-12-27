package com.infinitealarm.app.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            return null
        }

        val alarmPendingIntent = buildAlarmPendingIntent(batch)
        val showIntent = buildShowIntent()

        try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(batch.triggerMillis, showIntent),
                alarmPendingIntent
            )
        } catch (_: SecurityException) {
            return null
        }

        return batch
    }

    fun cancelScheduled() {
        val alarmPendingIntent = buildAlarmPendingIntent(batch = null)
        alarmManager.cancel(alarmPendingIntent)
        alarmPendingIntent.cancel()
    }

    private fun buildAlarmPendingIntent(batch: NextTriggerBatch?): PendingIntent {
        val triggerIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_TRIGGER
            if (batch != null) {
                putExtra(AlarmReceiver.EXTRA_TRIGGER_MILLIS, batch.triggerMillis)
                putExtra(AlarmReceiver.EXTRA_ALARM_IDS, batch.alarmIds.toLongArray())
            }
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_TRIGGER,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildShowIntent(): PendingIntent {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE_SHOW,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val REQUEST_CODE_TRIGGER = 1001
        private const val REQUEST_CODE_SHOW = 1002
    }
}
